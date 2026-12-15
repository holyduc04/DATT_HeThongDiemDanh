import React, { useRef, useState, useEffect, useCallback } from 'react';
import { App as AntdApp } from 'antd';
import { Camera, CheckCircle2, AlertTriangle, XCircle, RefreshCw, MapPin, Clock } from 'lucide-react';
import { Client } from '@stomp/stompjs';
import SockJS from 'sockjs-client';
import { attendanceApi } from '../../api/attendanceApi';
import { useAuth } from '../../context/AuthContext';
import { getFaceVerificationJobStatusLabel, getFaceVerifyResultLabel } from '../../utils/displayLabels';
import { startBackgroundVerificationMonitor } from '../../utils/verificationMonitor';

const TERMINAL_JOB_STATUSES = new Set([
  'APPLIED',
  'MANUALLY_OVERRIDDEN',
  'FAILED_VERIFY',
  'SPOOF_REJECTED',
  'FAILED_SYSTEM',
]);

const createIdempotencyKey = () => {
  if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') {
    return crypto.randomUUID();
  }
  return `face-${Date.now()}-${Math.random().toString(16).slice(2, 10)}`;
};

const formatCapturedTime = (isoOrDate) => {
  if (!isoOrDate) return '';
  const d = new Date(isoOrDate);
  if (Number.isNaN(d.getTime())) return '';
  return d.toLocaleTimeString('vi-VN', { hour: '2-digit', minute: '2-digit', second: '2-digit' });
};

const buildAsyncVerdict = (jobStatus, mode) => {
  const status = jobStatus?.status;
  const resultCode = jobStatus?.verifyResultCode;
  const fallbackLabel = getFaceVerificationJobStatusLabel(status);
  const message = jobStatus?.message || fallbackLabel;

  if (status === 'APPLIED' || status === 'MANUALLY_OVERRIDDEN') {
    return {
      type: 'success',
      title: mode === 'check-in' ? 'Check-in Thành Công!' : 'Check-out Thành Công!',
      message,
    };
  }
  if (status === 'SPOOF_REJECTED') {
    return {
      type: 'error',
      title: 'Cảnh Báo Giả Mạo',
      message,
    };
  }
  if (status === 'FAILED_SYSTEM') {
    return {
      type: 'warning',
      title: 'Hệ Thống AI Tạm Gián Đoạn',
      message,
    };
  }
  const warningCodes = new Set(['OCCLUDED', 'NO_FACE', 'MULTI_FACE']);
  return {
    type: warningCodes.has(resultCode) ? 'warning' : 'error',
    title: resultCode ? getFaceVerifyResultLabel(resultCode) : fallbackLabel,
    message,
  };
};

export const FaceCamera = ({ mode = 'check-in', actionTitle, onSuccess, selectedShiftId }) => {
  const { user } = useAuth();
  const { notification } = AntdApp.useApp();
  const videoRef = useRef(null);
  const canvasRef = useRef(null);
  const activeMonitorCleanupRef = useRef(null);
  const mountedRef = useRef(true);
  const [stream, setStream] = useState(null);
  const [cameraError, setCameraError] = useState('');
  const [isProcessing, setIsProcessing] = useState(false);
  const [stepText, setStepText] = useState('');
  const [slowQueueNotice, setSlowQueueNotice] = useState(false);
  const [queuedMeta, setQueuedMeta] = useState(null);
  const [verdict, setVerdict] = useState(null); // { type: 'success'|'warning'|'error', title, message }
  const [gps, setGps] = useState(null);
  const [gpsStatus, setGpsStatus] = useState('Đang lấy vị trí GPS...');

  // 1. Khởi động Camera & Lấy GPS
  const startCamera = useCallback(async () => {
    setCameraError('');
    setVerdict(null);
    try {
      if (stream) {
        stream.getTracks().forEach((track) => track.stop());
      }
      const mediaStream = await navigator.mediaDevices.getUserMedia({
        video: { width: { ideal: 800 }, height: { ideal: 600 }, facingMode: 'user' },
        audio: false,
      });
      setStream(mediaStream);
      if (videoRef.current) {
        videoRef.current.srcObject = mediaStream;
      }
    } catch (err) {
      console.error('Camera error:', err);
      setCameraError('Không thể mở Webcam. Vui lòng cấp quyền truy cập Camera trong trình duyệt!');
    }
  }, [stream]);

  const fetchGps = useCallback(() => {
    if (!navigator.geolocation) {
      setGpsStatus('Trình duyệt không hỗ trợ GPS');
      return;
    }
    navigator.geolocation.getCurrentPosition(
      (pos) => {
        setGps({
          latitude: pos.coords.latitude,
          longitude: pos.coords.longitude,
        });
        setGpsStatus('Đã xác định vị trí GPS');
      },
      (err) => {
        console.warn('GPS error:', err);
        setGpsStatus('Chưa bật vị trí GPS');
      },
      { enableHighAccuracy: true, timeout: 10000 }
    );
  }, []);

  useEffect(() => {
    mountedRef.current = true;
    startCamera();
    fetchGps();
    return () => {
      mountedRef.current = false;
      if (activeMonitorCleanupRef.current) {
        activeMonitorCleanupRef.current();
        activeMonitorCleanupRef.current = null;
      }
      if (stream) {
        stream.getTracks().forEach((track) => track.stop());
      }
    };
  }, []);

  // 2. Bộ lọc chất lượng ảnh tiền kỳ tại Client (Client-side FIQA):
  // Đo độ sáng & độ nét trên ROI vùng mặt trung tâm (x:[40..120), y:[18..102)) để tránh đèn trần làm nhiễu
  const evaluateImageQuality = (canvas) => {
    try {
      const smallCanvas = document.createElement('canvas');
      smallCanvas.width = 160;
      smallCanvas.height = 120;
      const sCtx = smallCanvas.getContext('2d', { willReadFrequently: true });
      if (!sCtx) return { ok: true };

      sCtx.drawImage(canvas, 0, 0, 160, 120);
      const imgData = sCtx.getImageData(0, 0, 160, 120);
      const data = imgData.data;
      const w = 160;
      const h = 120;
      const gray = new Float32Array(w * h);

      let centerSum = 0;
      let centerCount = 0;
      let outerSum = 0;
      let outerCount = 0;
      for (let y = 0; y < h; y++) {
        for (let x = 0; x < w; x++) {
          const pIdx = y * w + x;
          const dIdx = pIdx * 4;
          const g = 0.299 * data[dIdx] + 0.587 * data[dIdx + 1] + 0.114 * data[dIdx + 2];
          gray[pIdx] = g;
          if (x >= 40 && x < 120 && y >= 18 && y < 102) {
            centerSum += g;
            centerCount++;
          } else {
            outerSum += g;
            outerCount++;
          }
        }
      }

      const centerBrightness = centerSum / Math.max(centerCount, 1);
      const outerBrightness = outerSum / Math.max(outerCount, 1);
      if (centerBrightness < 65 && outerBrightness > 170) {
        return {
          ok: false,
          reason: 'Đang bị ngược sáng mạnh! Vui lòng đổi góc hoặc tránh nguồn sáng phía sau lưng.',
        };
      }
      if (centerBrightness < 35) {
        return {
          ok: false,
          reason: 'Ánh sáng vùng mặt quá tối! Vui lòng tăng độ sáng hoặc hướng mặt về phía nguồn sáng.',
        };
      }
      if (centerBrightness > 230) {
        return {
          ok: false,
          reason: 'Ánh sáng quá chói hoặc lóa! Vui lòng tránh đèn rọi thẳng vào mặt.',
        };
      }

      // Laplacian kernel: [0, 1, 0; 1, -4, 1; 0, 1, 0] trên ROI vùng mặt trung tâm
      let lapSum = 0;
      let lapSqSum = 0;
      let count = 0;

      for (let y = 19; y < 101; y++) {
        for (let x = 41; x < 119; x++) {
          const idx = y * w + x;
          const lap = gray[idx - w] + gray[idx + w] + gray[idx - 1] + gray[idx + 1] - 4 * gray[idx];
          lapSum += lap;
          lapSqSum += lap * lap;
          count++;
        }
      }

      const mean = lapSum / count;
      const variance = lapSqSum / count - mean * mean;

      if (variance < 65.0) {
        return {
          ok: false,
          reason: `Ảnh bị nhòe/mờ (Độ sắc nét: ${Math.round(variance)}/65). Vui lòng giữ yên camera và khuôn mặt!`,
          variance,
        };
      }

      return { ok: true, brightness: centerBrightness, variance };
    } catch (e) {
      console.warn('FIQA error, fallback to pass:', e);
      return { ok: true };
    }
  };

  // 3. Chụp 1 frame từ video element (giới hạn tối đa 800x600 giữ đúng tỉ lệ, JPEG 0.88)
  const captureFrame = () => {
    if (!videoRef.current || !canvasRef.current) return null;
    const video = videoRef.current;
    const canvas = canvasRef.current;
    const srcW = video.videoWidth || 640;
    const srcH = video.videoHeight || 480;
    const scale = Math.min(1, 800 / srcW, 600 / srcH);
    canvas.width = Math.max(1, Math.round(srcW * scale));
    canvas.height = Math.max(1, Math.round(srcH * scale));
    const ctx = canvas.getContext('2d');
    ctx.drawImage(video, 0, 0, canvas.width, canvas.height);
    return {
      dataUrl: canvas.toDataURL('image/jpeg', 0.88),
      canvas,
    };
  };

  // Theo dõi tiến trình xác thực bất đồng bộ qua WebSocket STOMP + Polling fallback
  const waitForVerificationResult = (jobUuid) =>
    new Promise((resolve) => {
      if (activeMonitorCleanupRef.current) {
        activeMonitorCleanupRef.current();
      }
      let settled = false;
      let pollIntervalId = null;
      let slowTimerId = null;
      let stompClient = null;

      const cleanup = () => {
        if (pollIntervalId) {
          clearInterval(pollIntervalId);
          pollIntervalId = null;
        }
        if (slowTimerId) {
          clearTimeout(slowTimerId);
          slowTimerId = null;
        }
        if (stompClient) {
          try {
            stompClient.deactivate();
          } catch {
            // ignore disconnect errors
          }
          stompClient = null;
        }
        activeMonitorCleanupRef.current = null;
      };

      const handleUpdate = (dto) => {
        if (!dto || dto.jobUuid !== jobUuid || settled) return;
        if (mountedRef.current && dto.status) {
          setStepText(getFaceVerificationJobStatusLabel(dto.status));
        }
        if (TERMINAL_JOB_STATUSES.has(dto.status)) {
          settled = true;
          cleanup();
          resolve(dto);
        }
      };

      activeMonitorCleanupRef.current = () => {
        if (!settled) {
          settled = true;
          cleanup();
          resolve(null);
        }
      };

      slowTimerId = setTimeout(() => {
        if (!settled && mountedRef.current) {
          setSlowQueueNotice(true);
        }
      }, 5000);

      if (user?.id) {
        try {
          stompClient = new Client({
            webSocketFactory: () => new SockJS('/ws-attendance'),
            reconnectDelay: 3000,
            heartbeatIncoming: 4000,
            heartbeatOutgoing: 4000,
            onConnect: () => {
              stompClient?.subscribe(`/topic/attendance-verification/${user.id}`, (msg) => {
                if (!msg?.body) return;
                try {
                  handleUpdate(JSON.parse(msg.body));
                } catch {
                  // ignore malformed JSON
                }
              });
            },
          });
          stompClient.activate();
        } catch (wsErr) {
          console.warn('WebSocket setup skipped, using polling fallback:', wsErr);
        }
      }

      const pollOnce = async () => {
        if (settled) return;
        try {
          const statusDto = await attendanceApi.getVerificationJob(jobUuid);
          handleUpdate(statusDto);
        } catch {
          // keep retrying until terminal or unmount
        }
      };

      pollOnce();
      pollIntervalId = setInterval(pollOnce, 1000);
    });

  // 4. Thực hiện kiểm tra FIQA, chụp 3-frame buffer và gọi API
  const handleVerify = async () => {
    if (isProcessing) return;
    if (mode === 'check-in' && !selectedShiftId) {
      setVerdict({ type: 'warning', title: 'Chưa chọn ca', message: 'Vui lòng chọn ca được phân công trước khi chấm công.' });
      return;
    }
    setIsProcessing(true);
    setSlowQueueNotice(false);
    setQueuedMeta(null);
    setVerdict(null);

    try {
      // BƯỚC 1: Kiểm tra chất lượng ảnh tiền kỳ (Client FIQA)
      setStepText('Đang kiểm tra chất lượng hình ảnh (FIQA)...');
      const initialFrame = captureFrame();
      if (!initialFrame) {
        setVerdict({
          type: 'error',
          title: 'Lỗi Camera',
          message: 'Không thể chụp ảnh từ Camera. Vui lòng thử lại!',
        });
        return;
      }

      const quality = evaluateImageQuality(initialFrame.canvas);
      if (!quality.ok) {
        setVerdict({
          type: 'warning',
          title: 'Chất Lượng Ảnh Chưa Đạt',
          message: quality.reason,
        });
        return;
      }

      // BƯỚC 2: Thu thập 3 frame buffer cách nhau 100ms
      const frames = [initialFrame.dataUrl];
      for (let i = 2; i <= 3; i++) {
        setStepText(`Đang chụp ảnh mẫu (${i}/3)...`);
        await new Promise((r) => setTimeout(r, 100));
        const f = captureFrame();
        if (f) frames.push(f.dataUrl);
      }

      if (frames.length === 0) {
        setVerdict({
          type: 'error',
          title: 'Lỗi Camera',
          message: 'Không thể chụp ảnh từ Camera. Vui lòng thử lại!',
        });
        return;
      }

      setStepText('Đang gửi yêu cầu xác thực khuôn mặt...');

      const payload = {
        frames,
        shiftId: selectedShiftId,
        image_base64: frames[0],
        latitude: gps?.latitude || null,
        longitude: gps?.longitude || null,
      };
      const requestConfig = {
        headers: { 'X-Idempotency-Key': createIdempotencyKey() },
      };

      const res = mode === 'check-in'
        ? await attendanceApi.checkIn(payload, requestConfig)
        : await attendanceApi.checkOut(payload, requestConfig);

      if (res && typeof res === 'object' && res.jobUuid) {
        const timeStr = formatCapturedTime(res.capturedAt);
        const actionLabel = mode === 'check-in' ? 'vào ca' : 'ra ca';
        startBackgroundVerificationMonitor({
          jobUuid: res.jobUuid,
          userId: user?.id,
          mode,
          capturedAt: res.capturedAt,
          notificationApi: notification,
          onTerminal: (finalStatus) => {
            if (
              finalStatus &&
              (finalStatus.status === 'APPLIED' || finalStatus.status === 'MANUALLY_OVERRIDDEN') &&
              onSuccess
            ) {
              onSuccess();
            }
          },
        });
        setVerdict({
          type: 'success',
          title: timeStr ? `Đã tiếp nhận điểm danh lúc ${timeStr}` : 'Đã tiếp nhận yêu cầu điểm danh',
          message: `Đã chốt mốc giờ ${actionLabel}. Hệ thống đang xác thực khuôn mặt ở chế độ nền — bạn có thể tiếp tục sử dụng các chức năng khác, kết quả sẽ tự thông báo ở góc màn hình.`,
        });
        return;
      }

      setVerdict({
        type: 'success',
        title: mode === 'check-in' ? 'Check-in Thành Công!' : 'Check-out Thành Công!',
        message: typeof res === 'string' ? res : 'Ghi nhận chấm công thành công.',
      });

      if (onSuccess) onSuccess();
    } catch (err) {
      console.error('Verify error:', err);
      const data = err.response?.data;
      const status = err.response?.status;
      const code = data?.code || err.code;
      let msg = typeof data === 'string' ? data : data?.message || 'Xác thực thất bại!';

      // Phân loại thông điệp lỗi trực quan theo ErrorCode hoặc text match
      if (code === 'ATT_005' && (msg.includes('che') || msg.includes('khẩu trang') || msg.includes('OCCLUDED') || msg.includes('kính'))) {
        setVerdict({
          type: 'warning',
          title: 'Chưa Nhận Đủ Khuôn Mặt',
          message: 'Không đủ vùng mặt để xác thực. Vui lòng tháo khẩu trang hoặc kính che mắt, đưa mặt vào khung hình rồi thử lại.',
        });
      } else if (code === 'ATT_004' || msg.includes('giả mạo') || msg.includes('SPOOF')) {
        setVerdict({
          type: 'error',
          title: 'Cảnh Báo Giả Mạo',
          message: 'Phát hiện ảnh in hoặc màn hình video trước camera! Hành vi này đã bị ghi nhận.',
        });
      } else if (code === 'ATT_005' || msg.includes('Không tìm thấy khuôn mặt') || msg.includes('NO_FACE')) {
        setVerdict({
          type: 'warning',
          title: 'Không Tìm Thấy Mặt',
          message: 'Vui lòng đứng thẳng, đủ ánh sáng và đưa mặt vào giữa khung tròn.',
        });
      } else if (code === 'ATT_006' || msg.includes('Nhiều khuôn mặt') || msg.includes('MULTI_FACE')) {
        setVerdict({
          type: 'warning',
          title: 'Nhiều Người Trong Khung Hình',
          message: 'Vui lòng chỉ đứng 1 người trước camera khi thực hiện điểm danh.',
        });
      } else if (code === 'ATT_003' || msg.includes('không khớp') || msg.includes('MISMATCH')) {
        setVerdict({
          type: 'error',
          title: 'Khuôn Mặt Không Khớp',
          message: 'Khuôn mặt trước camera không khớp với hồ sơ nhân viên của tài khoản này!',
        });
      } else if (code === 'ATT_008' || code === 'ATT_009' || msg.includes('GPS') || msg.includes('vị trí') || msg.includes('bán kính')) {
        setVerdict({
          type: 'error',
          title: 'Vi Phạm Vị Trí Điểm Danh',
          message: msg || 'Bạn đang ở ngoài bán kính cho phép của công ty!',
        });
      } else if (code === 'ATT_007' || status === 503 || msg.includes('AI') || msg.includes('503')) {
        setVerdict({
          type: 'error',
          title: 'Dịch Vụ AI Tạm Gián Đoạn',
          message: 'Hệ thống nhận diện AI đang bận hoặc khởi động lại. Vui lòng thử lại sau 30 giây.',
        });
      } else {
        setVerdict({
          type: 'error',
          title: 'Chấm Công Thất Bại',
          message: msg,
        });
      }
    } finally {
      if (mountedRef.current) {
        setIsProcessing(false);
        setStepText('');
        setSlowQueueNotice(false);
      }
    }
  };

  return (
    <div className="bg-white rounded-2xl border border-slate-200 shadow-sm overflow-hidden p-5">
      {/* Header Info */}
      <div className="flex items-center justify-between mb-4">
        <div>
          <h3 className="text-base font-bold text-slate-800 flex items-center gap-2">
            <Camera className="text-indigo-600" size={20} />
            <span>{actionTitle || (mode === 'check-in' ? 'Xác thực Vào Ca (Check-in)' : 'Xác thực Tan Ca (Check-out)')}</span>
          </h3>
          <p className="text-xs text-slate-500 mt-0.5">
            Cơ chế xác thực bảo mật nhiều khung hình &amp; chống giả mạo
          </p>
        </div>

        <div className="flex items-center gap-1.5 text-xs text-slate-600 bg-slate-100 px-2.5 py-1 rounded-full border border-slate-200">
          <MapPin size={13} className={gps ? 'text-emerald-600' : 'text-amber-500'} />
          <span className="truncate max-w-[180px]">{gpsStatus}</span>
        </div>
      </div>

      {/* Camera Viewport với Biometric AI HUD */}
      <div className="relative aspect-4/3 max-w-lg mx-auto bg-slate-900 rounded-xl overflow-hidden shadow-inner border border-slate-700 flex items-center justify-center">
        {cameraError ? (
          <div className="p-6 text-center text-red-300 space-y-3">
            <AlertTriangle size={40} className="mx-auto text-red-400" />
            <p className="text-xs font-medium">{cameraError}</p>
            <button
              onClick={startCamera}
              className="inline-flex items-center gap-2 px-3 py-1.5 bg-slate-800 hover:bg-slate-700 text-white rounded-lg text-xs font-medium"
            >
              <RefreshCw size={14} /> Thử lại
            </button>
          </div>
        ) : (
          <>
            <video
              ref={videoRef}
              autoPlay
              playsInline
              muted
              className="w-full h-full object-cover mirror-mode"
              style={{ transform: 'scaleX(-1)' }}
            />
            <canvas ref={canvasRef} className="hidden" />

            {/* 4 Corner Brackets AI HUD */}
            <div className="absolute top-4 left-4 w-5 h-5 border-t-2 border-l-2 border-indigo-400/80 rounded-tl pointer-events-none" />
            <div className="absolute top-4 right-4 w-5 h-5 border-t-2 border-r-2 border-indigo-400/80 rounded-tr pointer-events-none" />
            <div className="absolute bottom-4 left-4 w-5 h-5 border-b-2 border-l-2 border-indigo-400/80 rounded-bl pointer-events-none" />
            <div className="absolute bottom-4 right-4 w-5 h-5 border-b-2 border-r-2 border-indigo-400/80 rounded-br pointer-events-none" />

            {/* Face Oval Overlay Guide */}
            <div className="absolute inset-0 pointer-events-none flex items-center justify-center">
              <div
                className={`w-48 h-64 sm:w-56 sm:h-72 rounded-[50%] border-2 transition-all duration-300 ${
                  isProcessing
                    ? 'border-indigo-400 shadow-[0_0_20px_rgba(99,102,241,0.5)] border-solid animate-pulse'
                    : 'border-white/60 border-dashed shadow-[0_0_15px_rgba(255,255,255,0.15)]'
                }`}
              />
            </div>

            {/* Processing Banner với Laser Scanner */}
            {isProcessing && (
              <div className="absolute inset-0 bg-slate-950/75 backdrop-blur-xs flex flex-col items-center justify-center text-white space-y-2.5 p-4">
                <div className="w-12 h-12 border-3 border-indigo-400 border-t-transparent rounded-full animate-spin" />
                <div className="text-sm font-semibold tracking-wide text-center">{stepText}</div>
                {queuedMeta?.capturedAt && (
                  <div className="inline-flex items-center gap-1.5 rounded-full bg-slate-800/90 px-3 py-1 text-xs text-indigo-200 border border-indigo-500/30">
                    <Clock size={12} />
                    <span>Đã chốt giờ bấm: {formatCapturedTime(queuedMeta.capturedAt)}</span>
                  </div>
                )}
                <div className="text-xs text-slate-300 text-center max-w-xs">
                  {slowQueueNotice
                    ? 'Hệ thống AI đang xử lý hàng đợi, kết quả sẽ tự động cập nhật theo đúng giờ bạn đã bấm.'
                    : 'Vui lòng giữ nguyên khuôn mặt trước camera'}
                </div>
              </div>
            )}
          </>
        )}
      </div>

      {/* Verdict Alert */}
      {verdict && (
        <div
          className={`mt-4 p-4 rounded-xl border flex items-start gap-3 transition-all ${
            verdict.type === 'success'
              ? 'bg-emerald-50 border-emerald-200 text-emerald-900'
              : verdict.type === 'warning'
              ? 'bg-amber-50 border-amber-200 text-amber-900'
              : 'bg-red-50 border-red-200 text-red-900'
          }`}
        >
          {verdict.type === 'success' ? (
            <CheckCircle2 size={20} className="text-emerald-600 shrink-0 mt-0.5" />
          ) : verdict.type === 'warning' ? (
            <AlertTriangle size={20} className="text-amber-600 shrink-0 mt-0.5" />
          ) : (
            <XCircle size={20} className="text-red-600 shrink-0 mt-0.5" />
          )}
          <div className="flex-1 text-xs">
            <div className="font-bold text-sm mb-0.5">{verdict.title}</div>
            <div>{verdict.message}</div>
          </div>
        </div>
      )}

      {/* Action Button */}
      <div className="mt-5 flex gap-3">
        <button
          onClick={handleVerify}
          disabled={isProcessing || Boolean(cameraError)}
          className="flex-1 py-3.5 px-4 rounded-xl font-semibold text-sm text-white bg-indigo-600 hover:bg-indigo-500 shadow-md shadow-indigo-600/25 transition flex items-center justify-center gap-2 disabled:opacity-50 disabled:cursor-not-allowed"
        >
          <Camera size={18} />
          <span>{actionTitle || (mode === 'check-in' ? 'Xác thực Vào Ca (Check-in)' : 'Xác thực Tan Ca (Check-out)')}</span>
        </button>

        <button
          onClick={startCamera}
          title="Làm mới Camera"
          className="p-3.5 border border-slate-300 hover:bg-slate-50 text-slate-700 rounded-xl transition"
        >
          <RefreshCw size={18} />
        </button>
      </div>
    </div>
  );
};

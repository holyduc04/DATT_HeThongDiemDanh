import React, { useRef, useState, useEffect, useCallback } from 'react';
import { Camera, CheckCircle2, AlertTriangle, XCircle, RefreshCw, MapPin } from 'lucide-react';
import { attendanceApi } from '../../api/attendanceApi';

export const FaceCamera = ({ mode = 'check-in', actionTitle, onSuccess, selectedShiftId }) => {
  const videoRef = useRef(null);
  const canvasRef = useRef(null);
  const [stream, setStream] = useState(null);
  const [cameraError, setCameraError] = useState('');
  const [isProcessing, setIsProcessing] = useState(false);
  const [stepText, setStepText] = useState('');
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
        video: { width: { ideal: 640 }, height: { ideal: 480 }, facingMode: 'user' },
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
    startCamera();
    fetchGps();
    return () => {
      if (stream) {
        stream.getTracks().forEach((track) => track.stop());
      }
    };
  }, []);

  // 2. Bộ lọc chất lượng ảnh tiền kỳ tại Client (Client-side FIQA):
  // Phân tích độ nét (Laplacian Variance) và độ sáng (Brightness) trên Canvas phụ 160x120 (< 5ms)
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

      let sum = 0;
      for (let i = 0; i < data.length; i += 4) {
        const g = 0.299 * data[i] + 0.587 * data[i + 1] + 0.114 * data[i + 2];
        gray[i / 4] = g;
        sum += g;
      }

      const avgBrightness = sum / (w * h);
      if (avgBrightness < 35) {
        return {
          ok: false,
          reason: 'Ánh sáng quá tối! Vui lòng tăng độ sáng hoặc hướng khuôn mặt về phía nguồn sáng.',
        };
      }
      if (avgBrightness > 225) {
        return {
          ok: false,
          reason: 'Ánh sáng quá chói hoặc ngược sáng! Vui lòng tránh đèn rọi thẳng vào camera.',
        };
      }

      // Laplacian kernel: [0, 1, 0; 1, -4, 1; 0, 1, 0]
      let lapSum = 0;
      let lapSqSum = 0;
      let count = 0;

      for (let y = 1; y < h - 1; y++) {
        for (let x = 1; x < w - 1; x++) {
          const idx = y * w + x;
          const lap = gray[idx - w] + gray[idx + w] + gray[idx - 1] + gray[idx + 1] - 4 * gray[idx];
          lapSum += lap;
          lapSqSum += lap * lap;
          count++;
        }
      }

      const mean = lapSum / count;
      const variance = lapSqSum / count - mean * mean;

      // Chuẩn Milestone 2: Ngưỡng phương sai Laplacian tối thiểu 80.0
      if (variance < 80.0) {
        return {
          ok: false,
          reason: `Ảnh bị nhòe/mờ (Độ sắc nét: ${Math.round(variance)}/80). Vui lòng giữ yên camera và khuôn mặt!`,
          variance,
        };
      }

      return { ok: true, brightness: avgBrightness, variance };
    } catch (e) {
      console.warn('FIQA error, fallback to pass:', e);
      return { ok: true };
    }
  };

  // 3. Chụp 1 frame từ video element
  const captureFrame = () => {
    if (!videoRef.current || !canvasRef.current) return null;
    const video = videoRef.current;
    const canvas = canvasRef.current;
    canvas.width = video.videoWidth || 640;
    canvas.height = video.videoHeight || 480;
    const ctx = canvas.getContext('2d');
    ctx.drawImage(video, 0, 0, canvas.width, canvas.height);
    return {
      dataUrl: canvas.toDataURL('image/jpeg', 0.85),
      canvas,
    };
  };

  // 4. Thực hiện kiểm tra FIQA, chụp 3-frame buffer và gọi API
  const handleVerify = async () => {
    if (isProcessing) return;
    if (mode === 'check-in' && !selectedShiftId) {
      setVerdict({ type: 'warning', title: 'Chưa chọn ca', message: 'Vui lòng chọn ca được phân công trước khi chấm công.' });
      return;
    }
    setIsProcessing(true);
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
        setIsProcessing(false);
        return;
      }

      const quality = evaluateImageQuality(initialFrame.canvas);
      if (!quality.ok) {
        setVerdict({
          type: 'warning',
          title: 'Chất Lượng Ảnh Chưa Đạt',
          message: quality.reason,
        });
        setIsProcessing(false);
        return;
      }

      // BƯỚC 2: Thu thập 3 frame buffer cách nhau 250ms
      const frames = [initialFrame.dataUrl];
      for (let i = 2; i <= 3; i++) {
        setStepText(`Đang chụp ảnh mẫu (${i}/3)...`);
        await new Promise((r) => setTimeout(r, 250));
        const f = captureFrame();
        if (f) frames.push(f.dataUrl);
      }

      if (frames.length === 0) {
        setVerdict({
          type: 'error',
          title: 'Lỗi Camera',
          message: 'Không thể chụp ảnh từ Camera. Vui lòng thử lại!',
        });
        setIsProcessing(false);
        return;
      }

      setStepText('Đang xác thực liveness & nhận diện khuôn mặt (Single-Pass)...');

      const payload = {
        frames,
        shiftId: selectedShiftId,
        image_base64: frames[0],
        latitude: gps?.latitude || null,
        longitude: gps?.longitude || null,
      };

      let res;
      if (mode === 'check-in') {
        res = await attendanceApi.checkIn(payload);
      } else {
        res = await attendanceApi.checkOut(payload);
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
          title: 'Cảnh Báo Giả Mạo (Anti-Spoofing)',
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
      setIsProcessing(false);
      setStepText('');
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
            Cơ chế xác thực bảo mật 3-frame buffer & Anti-spoofing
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
              <div className="absolute inset-0 bg-slate-950/70 backdrop-blur-xs flex flex-col items-center justify-center text-white space-y-3 p-4">
                <div className="w-12 h-12 border-3 border-indigo-400 border-t-transparent rounded-full animate-spin" />
                <div className="text-sm font-semibold tracking-wide text-center">{stepText}</div>
                <div className="text-xs text-slate-400">Vui lòng giữ nguyên khuôn mặt trước camera</div>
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

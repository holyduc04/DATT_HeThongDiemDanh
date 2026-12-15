import { Client } from '@stomp/stompjs';
import SockJS from 'sockjs-client';
import { attendanceApi } from '../api/attendanceApi';
import {
  getFaceVerificationJobStatusLabel,
  getFaceVerifyResultLabel,
} from './displayLabels';

const TERMINAL_JOB_STATUSES = new Set([
  'APPLIED',
  'MANUALLY_OVERRIDDEN',
  'FAILED_VERIFY',
  'SPOOF_REJECTED',
  'FAILED_SYSTEM',
]);

const formatCapturedTime = (isoOrDate) => {
  if (!isoOrDate) return '';
  const d = new Date(isoOrDate);
  if (Number.isNaN(d.getTime())) return '';
  return d.toLocaleTimeString('vi-VN', {
    hour: '2-digit',
    minute: '2-digit',
    second: '2-digit',
  });
};

const buildVerdict = (jobStatus, mode, capturedAt) => {
  const status = jobStatus?.status;
  const resultCode = jobStatus?.verifyResultCode;
  const fallbackLabel = getFaceVerificationJobStatusLabel(status);
  const timeText = formatCapturedTime(jobStatus?.capturedAt || capturedAt);
  const actionLabel = mode === 'check-in' ? 'vào ca' : 'ra ca';

  if (status === 'APPLIED' || status === 'MANUALLY_OVERRIDDEN') {
    return {
      type: 'success',
      title: mode === 'check-in' ? 'Điểm danh vào ca thành công' : 'Điểm danh ra ca thành công',
      message: timeText
        ? `Đã xác thực khuôn mặt và ghi nhận ${actionLabel} theo đúng mốc giờ ${timeText}.`
        : jobStatus?.message || `Đã ghi nhận ${actionLabel} thành công.`,
    };
  }
  if (status === 'SPOOF_REJECTED') {
    return {
      type: 'error',
      title: 'Cảnh báo giả mạo khuôn mặt',
      message: jobStatus?.message || 'Phát hiện dấu hiệu giả mạo! Yêu cầu điểm danh bị từ chối.',
    };
  }
  if (status === 'FAILED_SYSTEM') {
    return {
      type: 'warning',
      title: 'Hệ thống AI tạm gián đoạn',
      message: jobStatus?.message || 'Không thể hoàn tất xác thực tự động. Vui lòng thử lại hoặc báo quản trị viên.',
    };
  }
  const warningCodes = new Set(['OCCLUDED', 'NO_FACE', 'MULTI_FACE']);
  return {
    type: warningCodes.has(resultCode) ? 'warning' : 'error',
    title: resultCode ? getFaceVerifyResultLabel(resultCode) : fallbackLabel,
    message: jobStatus?.message || `${fallbackLabel}. Vui lòng thực hiện điểm danh lại.`,
  };
};

/**
 * Chạy nền hoàn toàn độc lập với vòng đời modal FaceCamera:
 * - Bắn thông báo tiếp nhận ngay lập tức (kèm giờ đã chốt capturedAt).
 * - Lắng nghe kết quả qua WebSocket STOMP + Polling fallback.
 * - Khi có trạng thái cuối: hiển thị thông báo kết quả (thành công / lỗi) và gọi onTerminal.
 */
export const startBackgroundVerificationMonitor = ({
  jobUuid,
  userId,
  mode,
  capturedAt,
  notificationApi,
  onTerminal,
}) => {
  if (!jobUuid) return;

  const actionLabel = mode === 'check-in' ? 'vào ca' : 'ra ca';
  const timeText = formatCapturedTime(capturedAt);
  const notifKey = `face-verify-${jobUuid}`;

  if (notificationApi?.info) {
    notificationApi.info({
      key: notifKey,
      message: 'Đã tiếp nhận yêu cầu điểm danh',
      description: timeText
        ? `Đã chốt giờ ${actionLabel} lúc ${timeText}. Hệ thống đang xác thực khuôn mặt ở chế độ nền, bạn có thể tiếp tục làm việc.`
        : `Hệ thống đã tiếp nhận yêu cầu ${actionLabel} và đang xác thực khuôn mặt ở chế độ nền.`,
      placement: 'topRight',
      duration: 5,
    });
  }

  let settled = false;
  let pollIntervalId = null;
  let timeoutId = null;
  let stompClient = null;

  const cleanup = () => {
    if (pollIntervalId) {
      clearInterval(pollIntervalId);
      pollIntervalId = null;
    }
    if (timeoutId) {
      clearTimeout(timeoutId);
      timeoutId = null;
    }
    if (stompClient) {
      try {
        stompClient.deactivate();
      } catch {
        // ignore disconnect errors
      }
      stompClient = null;
    }
  };

  const handleUpdate = (dto) => {
    if (!dto || dto.jobUuid !== jobUuid || settled) return;
    if (!TERMINAL_JOB_STATUSES.has(dto.status)) return;

    settled = true;
    cleanup();

    const verdict = buildVerdict(dto, mode, capturedAt);
    const notifyFn =
      verdict.type === 'success'
        ? notificationApi?.success
        : verdict.type === 'warning'
        ? notificationApi?.warning
        : notificationApi?.error;

    if (notifyFn) {
      notifyFn({
        key: notifKey,
        message: verdict.title,
        description: verdict.message,
        placement: 'topRight',
        duration: verdict.type === 'success' ? 6 : 8,
      });
    }

    if (typeof window !== 'undefined') {
      window.dispatchEvent(
        new CustomEvent('attendance:verification-completed', { detail: dto })
      );
    }
    if (typeof onTerminal === 'function') {
      try {
        onTerminal(dto);
      } catch {
        // ignore callback errors if caller already unmounted
      }
    }
  };

  if (userId) {
    try {
      stompClient = new Client({
        webSocketFactory: () => new SockJS('/ws-attendance'),
        reconnectDelay: 3000,
        heartbeatIncoming: 4000,
        heartbeatOutgoing: 4000,
        onConnect: () => {
          stompClient?.subscribe(`/topic/attendance-verification/${userId}`, (msg) => {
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
    } catch {
      // Fallback sang polling
    }
  }

  const pollOnce = async () => {
    if (settled) return;
    try {
      const statusDto = await attendanceApi.getVerificationJob(jobUuid);
      handleUpdate(statusDto);
    } catch {
      // keep polling
    }
  };

  pollIntervalId = setInterval(pollOnce, 1200);
  timeoutId = setTimeout(() => {
    if (settled) return;
    settled = true;
    cleanup();
    if (notificationApi?.warning) {
      notificationApi.warning({
        key: notifKey,
        message: 'Xác thực khuôn mặt đang mất nhiều thời gian',
        description:
          'Yêu cầu của bạn vẫn đang trong hàng đợi xử lý. Vui lòng kiểm tra lại kết quả trong Lịch sử chấm công sau ít phút.',
        placement: 'topRight',
        duration: 8,
      });
    }
  }, 90000);
};

import React, { useCallback, useEffect, useState } from 'react';
import { App as AntdApp, Input, Modal, Popconfirm, Select } from 'antd';
import { AlertTriangle, CheckCircle2, RefreshCw, RotateCcw, ShieldAlert, XCircle } from 'lucide-react';
import dayjs from 'dayjs';
import { attendanceApi } from '../../api/attendanceApi';
import { getErrorMessage, UI_MESSAGES } from '../../api/axiosClient';
import {
  getFaceEventTypeLabel,
  getFaceReviewActionLabel,
  getFaceVerificationJobStatusLabel,
  getFaceVerifyResultLabel,
} from '../../utils/displayLabels';

const STATUS_FILTER_OPTIONS = [
  { value: 'FAILED_SYSTEM,FAILED_VERIFY,SPOOF_REJECTED', label: 'Cần xử lý (Lỗi AI / Thất bại / Nghi giả mạo)' },
  { value: 'ALL', label: 'Tất cả trạng thái' },
  { value: 'PENDING_PUBLISH,QUEUED,PROCESSING,VERIFIED_MATCH', label: 'Đang chờ / Đang xử lý' },
  { value: 'APPLIED,MANUALLY_OVERRIDDEN', label: 'Đã ghi nhận / Đã xử lý thủ công' },
];

const STATUS_BADGE_CLASS = {
  APPLIED: 'bg-emerald-50 text-emerald-700 border-emerald-200',
  MANUALLY_OVERRIDDEN: 'bg-teal-50 text-teal-700 border-teal-200',
  SPOOF_REJECTED: 'bg-red-50 text-red-700 border-red-200',
  FAILED_VERIFY: 'bg-rose-50 text-rose-700 border-rose-200',
  FAILED_SYSTEM: 'bg-amber-50 text-amber-800 border-amber-200',
  PENDING_PUBLISH: 'bg-slate-100 text-slate-700 border-slate-200',
  QUEUED: 'bg-indigo-50 text-indigo-700 border-indigo-200',
  PROCESSING: 'bg-indigo-50 text-indigo-700 border-indigo-200',
  VERIFIED_MATCH: 'bg-sky-50 text-sky-700 border-sky-200',
};

const parseResultScores = (jsonText) => {
  if (!jsonText) return null;
  try {
    return JSON.parse(jsonText);
  } catch {
    return null;
  }
};

export const VerificationQueuePanel = ({ date, canReadQueue, canReviewQueue, onAttendanceMutated }) => {
  const { message } = AntdApp.useApp();
  const [statusFilter, setStatusFilter] = useState('FAILED_SYSTEM,FAILED_VERIFY,SPOOF_REJECTED');
  const [allDates, setAllDates] = useState(false);
  const [jobs, setJobs] = useState([]);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState('');
  const [submittingUuid, setSubmittingUuid] = useState(null);
  const [reviewModal, setReviewModal] = useState({ open: false, action: null, job: null, reason: '' });

  const loadJobs = useCallback(async () => {
    if (!canReadQueue) return;
    setLoading(true);
    setError('');
    try {
      const params = {};
      if (statusFilter !== 'ALL') {
        params.status = statusFilter;
      }
      if (!allDates && date) {
        params.date = date.format('YYYY-MM-DD');
      }
      const data = await attendanceApi.getAdminVerificationJobs(params);
      setJobs(Array.isArray(data) ? data : []);
    } catch (err) {
      setJobs([]);
      setError(getErrorMessage(err, UI_MESSAGES.attendance.loadQueueFailed));
    } finally {
      setLoading(false);
    }
  }, [canReadQueue, statusFilter, allDates, date]);

  useEffect(() => {
    loadJobs();
  }, [loadJobs]);

  if (!canReadQueue) return null;

  const handleRetry = async (jobUuid) => {
    setSubmittingUuid(jobUuid);
    try {
      await attendanceApi.retryVerificationJob(jobUuid);
      message.success('Đã xếp lại phiên xác thực vào hàng đợi AI.');
      await loadJobs();
    } catch (err) {
      message.error(getErrorMessage(err, UI_MESSAGES.attendance.retryQueueFailed));
    } finally {
      setSubmittingUuid(null);
    }
  };

  const openReviewModal = (action, job) => {
    setReviewModal({ open: true, action, job, reason: '' });
  };

  const closeReviewModal = () => {
    setReviewModal({ open: false, action: null, job: null, reason: '' });
  };

  const submitReview = async () => {
    const trimmedReason = reviewModal.reason.trim();
    if (!trimmedReason) {
      message.warning('Vui lòng nhập lý do xử lý.');
      return;
    }
    const { action, job } = reviewModal;
    if (!job) return;

    setSubmittingUuid(job.jobUuid);
    try {
      if (action === 'APPROVE') {
        await attendanceApi.manualApproveVerificationJob(job.jobUuid, trimmedReason);
        message.success('Đã duyệt thủ công bản ghi chấm công.');
      } else {
        await attendanceApi.manualRejectVerificationJob(job.jobUuid, trimmedReason);
        message.success('Đã đánh dấu từ chối phiên xác thực.');
      }
      closeReviewModal();
      await loadJobs();
      if (onAttendanceMutated) onAttendanceMutated();
    } catch (err) {
      message.error(getErrorMessage(err, UI_MESSAGES.attendance.reviewQueueFailed));
    } finally {
      setSubmittingUuid(null);
    }
  };

  return (
    <section className="rounded-2xl border border-slate-200 bg-white p-5">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h2 className="flex items-center gap-2 text-base font-semibold text-slate-800">
            <ShieldAlert size={18} className="text-indigo-600" />
            <span>Hàng đợi xác thực khuôn mặt ({jobs.length})</span>
          </h2>
          <p className="mt-0.5 text-xs text-slate-500">
            Theo dõi các phiên chấm công bất đồng bộ, chạy lại khi AI bận hoặc duyệt/từ chối thủ công theo giờ bấm gốc.
          </p>
        </div>
        <div className="flex flex-wrap items-center gap-2">
          <Select
            value={statusFilter}
            onChange={setStatusFilter}
            options={STATUS_FILTER_OPTIONS}
            className="min-w-[270px]"
            aria-label="Lọc trạng thái hàng đợi"
          />
          <label className="flex items-center gap-1.5 rounded-lg border border-slate-300 px-3 py-1.5 text-xs text-slate-700 cursor-pointer select-none">
            <input
              type="checkbox"
              checked={allDates}
              onChange={(e) => setAllDates(e.target.checked)}
              className="rounded border-slate-300"
            />
            <span>Tất cả ngày</span>
          </label>
          <button
            type="button"
            onClick={loadJobs}
            disabled={loading}
            className="inline-flex items-center gap-1 rounded-lg border border-slate-300 px-3 py-1.5 text-xs font-medium text-slate-700 hover:bg-slate-50 disabled:opacity-50"
          >
            <RefreshCw size={14} className={loading ? 'animate-spin' : ''} />
            <span>Làm mới</span>
          </button>
        </div>
      </div>

      {error && (
        <p role="alert" className="mt-3 text-sm text-red-700">
          {error}
        </p>
      )}

      {!error && !loading && jobs.length === 0 && (
        <p className="mt-4 text-sm text-slate-500">Không có phiên xác thực nào khớp bộ lọc hiện tại.</p>
      )}

      {jobs.length > 0 && (
        <div className="mt-4 space-y-3">
          {jobs.map((job) => {
            const scores = parseResultScores(job.resultPayloadJson);
            const badgeClass = STATUS_BADGE_CLASS[job.status] || 'bg-slate-100 text-slate-700 border-slate-200';
            const canRetry = ['FAILED_SYSTEM', 'FAILED_VERIFY', 'SPOOF_REJECTED'].includes(job.status);
            const canManualReview = !['APPLIED', 'MANUALLY_OVERRIDDEN'].includes(job.status);
            const isBusy = submittingUuid === job.jobUuid;
            const thumbs = Array.isArray(job.frameUrls) && job.frameUrls.length > 0
              ? job.frameUrls
              : (job.bestFrameUrl ? [job.bestFrameUrl] : []);

            return (
              <div
                key={job.jobUuid}
                className="flex flex-col gap-3 rounded-xl border border-slate-200 p-4 lg:flex-row lg:items-center lg:justify-between"
              >
                <div className="space-y-1.5 text-sm">
                  <div className="flex flex-wrap items-center gap-2">
                    <span className="font-semibold text-slate-800">{job.employeeName || 'Chưa xác định'}</span>
                    {job.shiftName && (
                      <span className="rounded bg-slate-100 px-2 py-0.5 text-xs text-slate-600">{job.shiftName}</span>
                    )}
                    <span className="rounded bg-indigo-50 px-2 py-0.5 text-xs font-medium text-indigo-700">
                      {getFaceEventTypeLabel(job.eventType)}
                    </span>
                    <span className={`rounded-full border px-2.5 py-0.5 text-xs font-medium ${badgeClass}`}>
                      {getFaceVerificationJobStatusLabel(job.status)}
                    </span>
                  </div>

                  <div className="flex flex-wrap gap-x-4 gap-y-1 text-xs text-slate-500">
                    <span>
                      Giờ bấm:{' '}
                      <strong className="text-slate-700">
                        {job.capturedAt ? dayjs(job.capturedAt).format('DD/MM/YYYY HH:mm:ss') : '—'}
                      </strong>
                    </span>
                    {job.verifyResultCode && (
                      <span>
                        Kết quả AI:{' '}
                        <strong className="text-slate-700">{getFaceVerifyResultLabel(job.verifyResultCode)}</strong>
                      </span>
                    )}
                    {typeof scores?.distance === 'number' && (
                      <span>Khoảng cách: {scores.distance.toFixed(3)}</span>
                    )}
                    {typeof scores?.minRfProba === 'number' && (
                      <span>Độ thật (Liveness): {scores.minRfProba.toFixed(2)}</span>
                    )}
                    <span>Thử lại: {job.retryCount ?? 0}</span>
                  </div>

                  {job.errorMessage && <p className="text-xs text-rose-700">{job.errorMessage}</p>}

                  {job.reviewAction && (
                    <p className="text-xs text-slate-600">
                      {getFaceReviewActionLabel(job.reviewAction)}
                      {job.reviewReason ? `: ${job.reviewReason}` : ''}
                    </p>
                  )}

                  {thumbs.length > 0 && (
                    <div className="flex flex-wrap gap-2 pt-1">
                      {thumbs.map((url, idx) => (
                        <a
                          key={`${job.jobUuid}-f-${idx}`}
                          href={url}
                          target="_blank"
                          rel="noreferrer"
                          title={`Ảnh khung hình ${idx + 1}`}
                          className="block h-14 w-18 overflow-hidden rounded-lg border border-slate-200 bg-slate-100 hover:border-indigo-400"
                        >
                          <img src={url} alt={`Khung hình ${idx + 1}`} className="h-full w-full object-cover" />
                        </a>
                      ))}
                    </div>
                  )}
                </div>

                {canReviewQueue && (
                  <div className="flex flex-wrap items-center gap-2 shrink-0">
                    {canRetry && (
                      <Popconfirm
                        title="Xếp lại phiên này vào hàng đợi AI?"
                        onConfirm={() => handleRetry(job.jobUuid)}
                      >
                        <button
                          type="button"
                          disabled={isBusy}
                          className="inline-flex items-center gap-1 rounded-lg border border-indigo-300 bg-indigo-50 px-3 py-1.5 text-xs font-medium text-indigo-700 hover:bg-indigo-100 disabled:opacity-50"
                        >
                          <RotateCcw size={13} />
                          <span>Chạy lại</span>
                        </button>
                      </Popconfirm>
                    )}
                    {canManualReview && (
                      <>
                        <button
                          type="button"
                          disabled={isBusy}
                          onClick={() => openReviewModal('APPROVE', job)}
                          className="inline-flex items-center gap-1 rounded-lg bg-emerald-600 px-3 py-1.5 text-xs font-medium text-white hover:bg-emerald-500 disabled:opacity-50"
                        >
                          <CheckCircle2 size={13} />
                          <span>Duyệt thủ công</span>
                        </button>
                        <button
                          type="button"
                          disabled={isBusy}
                          onClick={() => openReviewModal('REJECT', job)}
                          className="inline-flex items-center gap-1 rounded-lg border border-red-300 px-3 py-1.5 text-xs font-medium text-red-700 hover:bg-red-50 disabled:opacity-50"
                        >
                          <XCircle size={13} />
                          <span>Từ chối</span>
                        </button>
                      </>
                    )}
                  </div>
                )}
              </div>
            );
          })}
        </div>
      )}

      <Modal
        open={reviewModal.open}
        title={reviewModal.action === 'APPROVE' ? 'Xác nhận duyệt chấm công thủ công' : 'Xác nhận từ chối phiên xác thực'}
        onCancel={closeReviewModal}
        onOk={submitReview}
        okText={reviewModal.action === 'APPROVE' ? 'Xác nhận duyệt' : 'Xác nhận từ chối'}
        cancelText="Hủy"
        confirmLoading={Boolean(submittingUuid)}
        okButtonProps={{
          danger: reviewModal.action === 'REJECT' || reviewModal.job?.status === 'SPOOF_REJECTED',
        }}
      >
        <div className="space-y-3 text-sm">
          {reviewModal.job?.status === 'SPOOF_REJECTED' && reviewModal.action === 'APPROVE' && (
            <div className="flex items-start gap-2 rounded-lg border border-red-300 bg-red-50 p-3 text-xs text-red-800">
              <AlertTriangle size={16} className="shrink-0 text-red-600 mt-0.5" />
              <div>
                <div className="font-semibold">Cảnh báo gian lận từ hệ thống nhận diện</div>
                <div>
                  Phiên này bị AI đánh dấu giả mạo. Chỉ duyệt thủ công nếu bạn đã kiểm tra ảnh và xác nhận nhân viên có mặt thực tế.
                </div>
              </div>
            </div>
          )}

          <p className="text-slate-600">
            Nhân viên: <strong className="text-slate-800">{reviewModal.job?.employeeName}</strong> —{' '}
            {getFaceEventTypeLabel(reviewModal.job?.eventType)} lúc{' '}
            <strong>
              {reviewModal.job?.capturedAt ? dayjs(reviewModal.job.capturedAt).format('DD/MM/YYYY HH:mm:ss') : '—'}
            </strong>
          </p>

          <div>
            <label className="mb-1 block text-xs font-medium text-slate-700">Lý do xử lý (bắt buộc)</label>
            <Input.TextArea
              rows={3}
              value={reviewModal.reason}
              onChange={(e) => setReviewModal((prev) => ({ ...prev, reason: e.target.value }))}
              placeholder="Nhập lý do đối chiếu (ví dụ: Camera ngược sáng nhưng đã xác nhận qua ảnh/quản lý trực tiếp)..."
            />
          </div>
        </div>
      </Modal>
    </section>
  );
};

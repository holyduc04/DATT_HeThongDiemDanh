import React, { useState } from 'react';
import { chatbotApi } from '../../api/chatbotApi';
import { getErrorMessage, UI_MESSAGES } from '../../api/axiosClient';

const stripMarkdownBold = (text) => (typeof text === 'string' ? text.replace(/\*\*(.*?)\*\*/g, '$1') : text);

export const ActionDraftCard = ({ draft, onSubmitted, hideNote = false, jobUpdates = {} }) => {
  const [submitting, setSubmitting] = useState(false);
  const [result, setResult] = useState(null);
  const [submittedJobId, setSubmittedJobId] = useState(null);
  const [dismissed, setDismissed] = useState(false);

  if (!draft || dismissed) return null;

  const { title, actionType, status, payload, note, confirmButtonText, cancelButtonText, displayFields } = draft;

  const isNoAction = status === 'NO_ACTION_NEEDED';
  const isFatal = status === 'FATAL_GUARD_REJECTED';
  const isWarning = status === 'WARNING_EXCEED_BALANCE';
  const isPeerConsent = status === 'AWAITING_PEER_CONFIRMATION';

  const handleExecute = async () => {
    setSubmitting(true);
    setResult(null);
    try {
      const res = await chatbotApi.executeAction({
        actionType,
        payload: payload || {},
      });
      const data = res?.data || res;
      const jobId = data?.id || null;
      if (jobId) setSubmittedJobId(jobId);
      if (data?.status === 'COMPLETED') {
        setResult({
          state: 'COMPLETED',
          message: res?.message || data?.errorMessage || 'Đã thực hiện yêu cầu thành công.',
          trackingId: data?.trackingId || data?.id,
        });
      } else {
        setResult({
          state: 'PROCESSING',
          message: 'Đã tiếp nhận yêu cầu và đang xử lý...',
          trackingId: data?.trackingId || data?.id,
        });
      }
      if (onSubmitted) onSubmitted(data, draft);
    } catch (err) {
      setResult({
        state: 'FAILED',
        message: getErrorMessage(err, UI_MESSAGES.chatbot.draftExecuteFailed),
      });
    } finally {
      setSubmitting(false);
    }
  };

  const liveJobUpdate = submittedJobId ? jobUpdates?.[submittedJobId] : null;
  const isHandoffAction = actionType === 'CREATE_SUPPORT_HANDOFF'
    || (actionType === 'MANAGE_PROFILE_OR_SUPPORT' && payload?.executionKind === 'SUPPORT_HANDOFF');
  const isApprovalAction = [
    'CREATE_LEAVE_REQUEST',
    'CREATE_OVERTIME_REQUEST',
    'CREATE_SHIFT_CHANGE_REQUEST',
    'CREATE_ATTENDANCE_EXPLANATION',
    'CREATE_SALARY_ADVANCE_REQUEST',
  ].includes(actionType);
  const effectiveResult = (() => {
    if (!result) return null;
    if (liveJobUpdate?.status === 'COMPLETED') {
      return {
        state: 'COMPLETED',
        message: isHandoffAction
          ? 'Đã chuyển tới người phụ trách (đang chờ xử lý).'
          : isApprovalAction
            ? 'Đã gửi đơn thành công (đang chờ phê duyệt).'
            : 'Đã cập nhật thành công.',
        trackingId: result.trackingId,
      };
    }
    if (liveJobUpdate?.status === 'FAILED') {
      return {
        state: 'FAILED',
        message: liveJobUpdate.errorMessage || 'Yêu cầu chưa thể xử lý.',
        trackingId: result.trackingId,
      };
    }
    return result;
  })();

  const getBadge = () => {
    const base = 'shrink-0 whitespace-nowrap rounded-full px-2 py-0.5 text-[10px] font-semibold';
    if (isNoAction) {
      return <span className={`${base} bg-emerald-50 text-emerald-700`}>Không cần nộp</span>;
    }
    if (isFatal) {
      return <span className={`${base} bg-rose-50 text-rose-700`}>Bị từ chối</span>;
    }
    if (isWarning) {
      return <span className={`${base} bg-amber-50 text-amber-800`}>Cảnh báo</span>;
    }
    if (isPeerConsent) {
      return <span className={`${base} bg-purple-50 text-purple-700`}>Chờ xác nhận</span>;
    }
    return <span className={`${base} bg-slate-100 text-slate-700`}>Sẵn sàng</span>;
  };

  const normalizedRows = (() => {
    if (Array.isArray(displayFields) && displayFields.length > 0) {
      return displayFields
        .filter((f) => f && f.label && f.value != null && String(f.value).trim() !== '')
        .map((f) => ({ label: f.label, value: String(f.value) }));
    }
    if (actionType === 'CREATE_LEAVE_REQUEST' && payload) {
      const rows = [
        { label: 'Thời gian', value: `${payload.startDate} → ${payload.endDate}` },
        { label: 'Số ngày tính trừ', value: `${payload.actualDeductibleDays ?? payload.workingDays ?? payload.totalDays} ngày` },
      ];
      if (payload.reason) rows.push({ label: 'Lý do', value: payload.reason });
      return rows;
    }
    if (payload && typeof payload === 'object') {
      return Object.entries(payload)
        .filter(([, v]) => v != null && String(v).trim() !== '')
        .map(([k, v]) => ({ label: k, value: String(v) }));
    }
    return [];
  })();

  const confirmLabel = actionType === 'UPDATE_OWN_CONTACT'
    || (actionType === 'MANAGE_PROFILE_OR_SUPPORT' && payload?.executionKind === 'DIRECT_UPDATE')
    ? 'Xác nhận cập nhật'
    : actionType === 'CREATE_SUPPORT_HANDOFF'
      || (actionType === 'MANAGE_PROFILE_OR_SUPPORT' && payload?.executionKind === 'SUPPORT_HANDOFF')
      ? 'Gửi yêu cầu hỗ trợ'
      : (confirmButtonText || (isPeerConsent ? 'Gửi xác nhận' : 'Xác nhận gửi'));

  return (
    <div className="mt-2.5 w-full overflow-hidden rounded-xl border border-slate-200 bg-white shadow-xs whitespace-normal text-left">
      {/* Header phẳng, không icon thừa */}
      <div className="flex items-start justify-between gap-2 border-b border-slate-100 bg-slate-50/70 px-3 py-2">
        <span className="min-w-0 break-words text-xs font-semibold text-slate-800 leading-snug">
          {title || 'Tác vụ đề xuất'}
        </span>
        {getBadge()}
      </div>

      {/* Body 1 cột gọn gàng */}
      <div className="space-y-2.5 p-3 text-xs">
        {normalizedRows.length > 0 && (
          <dl className="divide-y divide-slate-100">
            {normalizedRows.map((row, idx) => (
              <div key={idx} className="py-1.5 first:pt-0 last:pb-0">
                <dt className="text-[11px] font-medium text-slate-500">{row.label}</dt>
                <dd className="mt-0.5 text-xs font-semibold text-slate-900 break-words leading-snug">
                  {row.value}
                </dd>
              </div>
            ))}
          </dl>
        )}

        {payload?.exemptExplanation && (
          <div className="rounded-lg bg-slate-50 border border-slate-200/80 p-2 text-[11px] text-slate-700 leading-relaxed break-words">
            <strong className="font-semibold text-slate-800">Ngày miễn trừ: </strong>
            {payload.exemptExplanation} (không tính trừ vào phép năm).
          </div>
        )}

        {note && !hideNote && !payload?.exemptExplanation && (
          <div
            className={`rounded-lg p-2 text-[11px] leading-relaxed border break-words ${
              isFatal
                ? 'bg-rose-50/70 border-rose-200 text-rose-800'
                : isWarning
                  ? 'bg-amber-50/70 border-amber-200 text-amber-800'
                  : 'bg-slate-50 border-slate-200/70 text-slate-600'
            }`}
          >
            {stripMarkdownBold(note)}
          </div>
        )}

        {effectiveResult && (
          <div
            className={`rounded-lg p-2.5 text-xs font-medium border ${
              effectiveResult.state === 'COMPLETED'
                ? 'bg-emerald-50/70 border-emerald-200 text-emerald-800'
                : effectiveResult.state === 'FAILED'
                  ? 'bg-rose-50/70 border-rose-200 text-rose-800'
                  : 'bg-slate-50 border-slate-200 text-slate-700'
            }`}
          >
            <p className="break-words leading-snug">{effectiveResult.message}</p>
            {effectiveResult.trackingId && (
              <p className="mt-1 text-[11px] font-mono opacity-80 break-all">
                Mã theo dõi: #{effectiveResult.trackingId}
              </p>
            )}
          </div>
        )}
      </div>

      {/* Footer / Actions */}
      {!result && !isNoAction && !isFatal && (
        <div className="flex items-center justify-end gap-2 border-t border-slate-100 bg-slate-50/50 px-3 py-2">
          <button
            type="button"
            onClick={() => setDismissed(true)}
            disabled={submitting}
            className="whitespace-nowrap rounded-lg border border-slate-200 bg-white px-2.5 py-1.5 text-xs font-medium text-slate-600 hover:bg-slate-50 transition disabled:opacity-50"
          >
            {cancelButtonText || 'Hủy bỏ'}
          </button>
          <button
            type="button"
            onClick={handleExecute}
            disabled={submitting}
            className="whitespace-nowrap rounded-lg bg-indigo-600 px-3 py-1.5 text-xs font-semibold text-white shadow-xs hover:bg-indigo-700 transition disabled:opacity-50"
          >
            {submitting ? 'Đang gửi...' : confirmLabel}
          </button>
        </div>
      )}
    </div>
  );
};

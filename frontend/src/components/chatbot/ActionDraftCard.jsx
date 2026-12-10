import React, { useState } from 'react';
import { Calendar, Clock, CheckCircle2, AlertTriangle, Users, Loader2, ArrowRight } from 'lucide-react';
import { chatbotApi } from '../../api/chatbotApi';
import { getErrorMessage, UI_MESSAGES } from '../../api/axiosClient';

export const ActionDraftCard = ({ draft, onSubmitted }) => {
  const [submitting, setSubmitting] = useState(false);
  const [result, setResult] = useState(null);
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
      setResult({
        success: true,
        message: 'Yêu cầu của bạn đã được ghi nhận và đẩy vào hệ thống xử lý.',
        trackingId: data?.trackingId || data?.id,
      });
      if (onSubmitted) onSubmitted(data);
    } catch (err) {
      setResult({
        success: false,
        message: getErrorMessage(err, UI_MESSAGES.chatbot.draftExecuteFailed),
      });
    } finally {
      setSubmitting(false);
    }
  };

  const getActionIcon = () => {
    if (actionType?.includes('APPOINTMENT') || actionType?.includes('SHIFT_CHANGE')) {
      return <Users className="h-4 w-4 text-indigo-600" />;
    }
    if (actionType?.includes('EXPLANATION') || actionType?.includes('OVERTIME')) {
      return <Clock className="h-4 w-4 text-emerald-600" />;
    }
    return <Calendar className="h-4 w-4 text-blue-600" />;
  };

  const getBadge = () => {
    if (isNoAction) {
      return <span className="rounded-full bg-emerald-100 px-2 py-0.5 text-[10px] font-semibold text-emerald-800">Không cần nộp</span>;
    }
    if (isFatal) {
      return <span className="rounded-full bg-rose-100 px-2 py-0.5 text-[10px] font-semibold text-rose-800">Bị từ chối</span>;
    }
    if (isWarning) {
      return <span className="rounded-full bg-amber-100 px-2 py-0.5 text-[10px] font-semibold text-amber-800">Cảnh báo số dư</span>;
    }
    if (isPeerConsent) {
      return <span className="rounded-full bg-purple-100 px-2 py-0.5 text-[10px] font-semibold text-purple-800">Chờ đối phương duyệt</span>;
    }
    return <span className="rounded-full bg-blue-100 px-2 py-0.5 text-[10px] font-semibold text-blue-800">Sẵn sàng gửi</span>;
  };

  return (
    <div className="mt-2.5 overflow-hidden rounded-xl border border-slate-200 bg-white shadow-xs">
      {/* Header */}
      <div className="flex items-center justify-between border-b border-slate-100 bg-slate-50/70 px-3 py-2">
        <div className="flex items-center gap-1.5 font-semibold text-xs text-slate-800">
          {getActionIcon()}
          <span>{title || 'Tác vụ đề xuất'}</span>
        </div>
        {getBadge()}
      </div>

      {/* Body */}
      <div className="space-y-2 p-3 text-xs">
        {/* Render động theo Schema displayFields từ Backend (Tổng quát cho mọi loại tác vụ) */}
        {Array.isArray(displayFields) && displayFields.length > 0 ? (
          <div className="grid grid-cols-2 gap-2 text-slate-700">
            {displayFields.map((field, idx) => (
              <div key={idx} className={displayFields.length % 2 === 1 && idx === displayFields.length - 1 ? 'col-span-2' : ''}>
                <span className="text-slate-400">{field.label}:</span>
                <p className="font-medium text-slate-900">{field.value}</p>
              </div>
            ))}
          </div>
        ) : (
          <>
            {/* Chi tiết dự phòng cho Đơn Nghỉ Phép */}
            {actionType === 'CREATE_LEAVE_REQUEST' && payload && (
              <div className="grid grid-cols-2 gap-2 text-slate-700">
                <div>
                  <span className="text-slate-400">Thời gian:</span>
                  <p className="font-medium text-slate-900">{payload.startDate} → {payload.endDate}</p>
                </div>
                <div>
                  <span className="text-slate-400">Số ngày tính trừ:</span>
                  <p className="font-medium text-indigo-700">{payload.actualDeductibleDays ?? payload.workingDays ?? payload.totalDays} ngày</p>
                </div>
                {payload.reason && (
                  <div className="col-span-2">
                    <span className="text-slate-400">Lý do:</span>
                    <p className="italic text-slate-600">{payload.reason}</p>
                  </div>
                )}
              </div>
            )}

            {/* Chi tiết dự phòng cho Đặt Lịch Hẹn */}
            {actionType === 'BOOK_APPOINTMENT_REQUEST' && payload && (
              <div className="grid grid-cols-2 gap-2 text-slate-700">
                <div className="col-span-2">
                  <span className="text-slate-400">Người hẹn gặp:</span>
                  <p className="font-semibold text-indigo-800">{payload.targetPersonName}</p>
                </div>
                <div>
                  <span className="text-slate-400">Ngày:</span>
                  <p className="font-medium text-slate-900">{payload.appointmentDate}</p>
                </div>
                <div>
                  <span className="text-slate-400">Thời gian:</span>
                  <p className="font-medium text-slate-900">{payload.startTime} - {payload.endTime}</p>
                </div>
                {payload.purpose && (
                  <div className="col-span-2">
                    <span className="text-slate-400">Nội dung:</span>
                    <p className="italic text-slate-600">{payload.purpose}</p>
                  </div>
                )}
              </div>
            )}

            {/* Chi tiết dự phòng cho các loại khác */}
            {!['CREATE_LEAVE_REQUEST', 'BOOK_APPOINTMENT_REQUEST'].includes(actionType) && payload && (
              <div className="space-y-1 text-slate-700">
                {Object.entries(payload).map(([k, v]) => (
                  <div key={k} className="flex justify-between">
                    <span className="text-slate-400 capitalize">{k}:</span>
                    <span className="font-medium text-slate-800">{String(v)}</span>
                  </div>
                ))}
              </div>
            )}
          </>
        )}

        {/* Banner Đục lỗ (Hole-punching) */}
        {payload?.exemptExplanation && (
          <div className="rounded-lg bg-amber-50/80 border border-amber-200/80 p-2 text-[11px] text-amber-900 leading-relaxed">
            <span className="font-semibold">🕳️ Đục lỗ miễn trừ: </span>
            {payload.exemptExplanation} (Không tính trừ vào phép năm).
          </div>
        )}

        {/* Note / Warning từ Guard */}
        {note && !payload?.exemptExplanation && (
          <div className={`rounded-lg p-2 text-[11px] leading-relaxed border ${
            isFatal ? 'bg-rose-50 border-rose-200 text-rose-800' :
            isWarning ? 'bg-amber-50 border-amber-200 text-amber-800' :
            'bg-slate-50 border-slate-100 text-slate-600'
          }`}>
            {note}
          </div>
        )}

        {/* Thông báo kết quả thực thi */}
        {result && (
          <div className={`rounded-lg p-2.5 text-xs font-medium border flex items-start gap-2 ${
            result.success ? 'bg-emerald-50 border-emerald-200 text-emerald-800' : 'bg-rose-50 border-rose-200 text-rose-800'
          }`}>
            {result.success ? <CheckCircle2 className="h-4 w-4 shrink-0 text-emerald-600 mt-0.5" /> : <AlertTriangle className="h-4 w-4 shrink-0 text-rose-600 mt-0.5" />}
            <div>
              <p>{result.message}</p>
              {result.trackingId && (
                <p className="mt-1 text-[11px] font-mono text-emerald-700">Mã theo dõi: #{result.trackingId}</p>
              )}
            </div>
          </div>
        )}
      </div>

      {/* Footer / Buttons */}
      {!result && !isNoAction && !isFatal && (
        <div className="flex items-center justify-end gap-1.5 border-t border-slate-100 bg-slate-50/50 p-2">
          <button
            type="button"
            onClick={() => setDismissed(true)}
            disabled={submitting}
            className="rounded-lg px-2.5 py-1 text-xs text-slate-500 hover:bg-slate-200/60 transition disabled:opacity-50"
          >
            {cancelButtonText || 'Hủy bỏ'}
          </button>
          <button
            type="button"
            onClick={handleExecute}
            disabled={submitting}
            className="flex items-center gap-1 rounded-lg bg-indigo-600 px-3 py-1 text-xs font-medium text-white shadow-xs hover:bg-indigo-700 transition disabled:opacity-50"
          >
            {submitting ? (
              <>
                <Loader2 className="h-3.5 w-3.5 animate-spin" />
                <span>Đang gửi...</span>
              </>
            ) : (
              <>
                <span>{confirmButtonText || (isPeerConsent ? 'Gửi yêu cầu hẹn' : 'Xác nhận gửi')}</span>
                <ArrowRight className="h-3 w-3" />
              </>
            )}
          </button>
        </div>
      )}
    </div>
  );
};

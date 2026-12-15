import React, { useState } from 'react';
import { App } from 'antd';
import { useNavigate } from 'react-router-dom';
import { chatbotApi } from '../../api/chatbotApi';
import { getErrorMessage } from '../../api/axiosClient';

/**
 * Nội dung Tab "Hỗ trợ" trong ChatbotWidget:
 * Thiết kế phẳng trên nền trắng sạch, không icon thừa, không lồng khung màu.
 */
export const SupportHandoffPanel = ({ items = [], updates = [], onHandled, onAcked }) => {
  const { message } = App.useApp();
  const navigate = useNavigate();
  const [busyId, setBusyId] = useState(null);
  const [rejectingId, setRejectingId] = useState(null);
  const [rejectReason, setRejectReason] = useState('');

  const safeItems = Array.isArray(items) ? items : [];
  const safeUpdates = Array.isArray(updates) ? updates : [];

  const handleAck = async (item) => {
    setBusyId(`ack-${item.id}`);
    try {
      await chatbotApi.ackHandoff(item.id);
      onAcked?.(item.id);
    } catch {
      onAcked?.(item.id);
    } finally {
      setBusyId(null);
    }
  };

  const handleApplyAuto = async (item) => {
    setBusyId(item.id);
    try {
      await chatbotApi.applyHandoff(item.id);
      message.success(`Đã cập nhật ${item.targetFieldLabel} cho ${item.requesterName}.`);
      onHandled?.(item.id, 'RESOLVED');
    } catch (err) {
      message.error(getErrorMessage(err, 'Không thể tự động cập nhật yêu cầu này.'));
    } finally {
      setBusyId(null);
    }
  };

  const handleResolveManual = async (item) => {
    setBusyId(item.id);
    try {
      await chatbotApi.resolveHandoff(item.id);
      message.success(`Đã đánh dấu hoàn tất yêu cầu của ${item.requesterName}.`);
      onHandled?.(item.id, 'RESOLVED');
    } catch (err) {
      message.error(getErrorMessage(err, 'Không thể đánh dấu hoàn tất yêu cầu này.'));
    } finally {
      setBusyId(null);
    }
  };

  const handleReject = async (item) => {
    setBusyId(item.id);
    try {
      await chatbotApi.rejectHandoff(item.id, rejectReason.trim() || undefined);
      message.info(`Đã gửi phản hồi lại cho ${item.requesterName}.`);
      setRejectingId(null);
      setRejectReason('');
      onHandled?.(item.id, 'REJECTED');
    } catch (err) {
      message.error(getErrorMessage(err, 'Không thể từ chối yêu cầu này.'));
    } finally {
      setBusyId(null);
    }
  };

  if (safeItems.length === 0 && safeUpdates.length === 0) {
    return (
      <div className="flex flex-1 flex-col items-center justify-center p-6 text-center">
        <p className="text-sm font-medium text-slate-600">Không có yêu cầu hỗ trợ nào</p>
        <p className="mt-1 text-xs text-slate-400">
          Các yêu cầu cần xử lý hoặc phản hồi mới sẽ hiển thị tại đây.
        </p>
      </div>
    );
  }

  return (
    <div className="flex-1 overflow-y-auto bg-slate-50/50 p-3 space-y-3">
      {/* Phản hồi dành cho người gửi yêu cầu */}
      {safeUpdates.length > 0 && (
        <div className="space-y-2">
          <div className="px-0.5 text-[11px] font-semibold uppercase tracking-wider text-slate-500">
            Phản hồi yêu cầu của bạn ({safeUpdates.length})
          </div>
          {safeUpdates.map((upd) => {
            const isResolved = upd.status === 'RESOLVED';
            const isAcking = busyId === `ack-${upd.id}`;
            return (
              <div
                key={`upd-${upd.id}`}
                className="rounded-xl border border-slate-200 bg-white p-3 text-xs shadow-2xs space-y-2"
              >
                <div className="flex items-center justify-between gap-2">
                  <span className="font-semibold text-slate-800 truncate">{upd.targetFieldLabel}</span>
                  <span
                    className={`shrink-0 whitespace-nowrap rounded-full px-2 py-0.5 text-[10px] font-semibold ${
                      isResolved ? 'bg-emerald-50 text-emerald-700' : 'bg-rose-50 text-rose-700'
                    }`}
                  >
                    {isResolved ? 'Đã xử lý' : 'Từ chối'}
                  </span>
                </div>
                <p className="text-xs text-slate-600 leading-relaxed break-words">
                  {upd.resolutionNote || (isResolved ? `${upd.assigneeName} đã hoàn tất yêu cầu của bạn.` : `${upd.assigneeName} đã phản hồi yêu cầu của bạn.`)}
                </p>
                <div className="flex justify-end pt-0.5">
                  <button
                    type="button"
                    disabled={isAcking}
                    onClick={() => handleAck(upd)}
                    className="rounded-lg border border-slate-200 bg-white px-2.5 py-1 text-[11px] font-medium text-slate-700 hover:bg-slate-50 transition disabled:opacity-50"
                  >
                    {isAcking ? 'Đang đóng...' : 'Đã hiểu'}
                  </button>
                </div>
              </div>
            );
          })}
        </div>
      )}

      {/* Yêu cầu được chuyển tới để bạn xử lý */}
      {safeItems.length > 0 && (
        <div className="space-y-2">
          <div className="px-0.5 text-[11px] font-semibold uppercase tracking-wider text-slate-500">
            Cần bạn hỗ trợ ({safeItems.length})
          </div>
          {safeItems.map((item) => {
            const isBusy = busyId === item.id;
            const isRejecting = rejectingId === item.id;
            return (
              <div
                key={item.id}
                className="rounded-xl border border-slate-200 bg-white p-3 text-xs shadow-2xs space-y-2"
              >
                <div className="flex items-start justify-between gap-2">
                  <div className="min-w-0">
                    <div className="font-semibold text-slate-800 truncate">
                      {item.requesterName}
                      {item.requesterDepartment ? (
                        <span className="font-normal text-slate-500"> · {item.requesterDepartment}</span>
                      ) : null}
                    </div>
                    <div className="text-[11px] font-medium text-indigo-700 mt-0.5">
                      {item.targetFieldLabel}
                    </div>
                  </div>
                  <span className="shrink-0 whitespace-nowrap rounded-full bg-slate-100 px-2 py-0.5 text-[10px] font-semibold text-slate-600">
                    Chờ xử lý
                  </span>
                </div>

                {(item.currentValue || item.proposedValue) && (
                  <div className="rounded-lg bg-slate-50 border border-slate-200/70 px-2.5 py-1.5 text-[11px] text-slate-700 break-words">
                    <span className="text-slate-500">{item.currentValue || 'Chưa có'}</span>
                    <span className="mx-1.5 text-slate-400">→</span>
                    <span className="font-semibold text-slate-900">{item.proposedValue || 'Cần kiểm tra'}</span>
                  </div>
                )}

                <p className="text-xs text-slate-600 leading-relaxed break-words">{item.summary}</p>

                {isRejecting ? (
                  <div className="space-y-2 pt-1">
                    <input
                      type="text"
                      value={rejectReason}
                      onChange={(e) => setRejectReason(e.target.value)}
                      placeholder="Nhập lý do hoặc chứng từ cần bổ sung..."
                      className="w-full rounded-lg border border-slate-300 px-2.5 py-1.5 text-xs outline-none focus:border-indigo-500"
                    />
                    <div className="flex items-center justify-end gap-1.5">
                      <button
                        type="button"
                        disabled={isBusy}
                        onClick={() => { setRejectingId(null); setRejectReason(''); }}
                        className="rounded-lg border border-slate-200 px-2.5 py-1 text-[11px] text-slate-600 hover:bg-slate-50"
                      >
                        Hủy
                      </button>
                      <button
                        type="button"
                        disabled={isBusy}
                        onClick={() => handleReject(item)}
                        className="rounded-lg bg-rose-600 px-2.5 py-1 text-[11px] font-semibold text-white hover:bg-rose-700 disabled:opacity-50"
                      >
                        {isBusy ? 'Đang gửi...' : 'Gửi phản hồi'}
                      </button>
                    </div>
                  </div>
                ) : (
                  <div className="flex flex-wrap items-center justify-end gap-1.5 pt-1 border-t border-slate-100">
                    <button
                      type="button"
                      disabled={isBusy}
                      onClick={() => { setRejectingId(item.id); setRejectReason(''); }}
                      className="rounded-lg border border-slate-200 bg-white px-2.5 py-1 text-[11px] font-medium text-slate-600 hover:bg-slate-50 disabled:opacity-50 transition"
                    >
                      Từ chối
                    </button>
                    {item.autoUpdatable ? (
                      <button
                        type="button"
                        disabled={isBusy}
                        onClick={() => handleApplyAuto(item)}
                        className="rounded-lg bg-indigo-600 px-2.5 py-1 text-[11px] font-semibold text-white hover:bg-indigo-700 disabled:opacity-50 transition"
                      >
                        {isBusy ? 'Đang cập nhật...' : 'Cập nhật ngay'}
                      </button>
                    ) : (
                      <>
                        {item.managementRoute && (
                          <button
                            type="button"
                            disabled={isBusy}
                            onClick={() => navigate(item.managementRoute)}
                            className="rounded-lg border border-indigo-200 bg-indigo-50 px-2.5 py-1 text-[11px] font-semibold text-indigo-700 hover:bg-indigo-100 disabled:opacity-50 transition"
                          >
                            Mở trang quản lý
                          </button>
                        )}
                        <button
                          type="button"
                          disabled={isBusy}
                          onClick={() => handleResolveManual(item)}
                          className="rounded-lg bg-indigo-600 px-2.5 py-1 text-[11px] font-semibold text-white hover:bg-indigo-700 disabled:opacity-50 transition"
                        >
                          Đã xong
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
    </div>
  );
};

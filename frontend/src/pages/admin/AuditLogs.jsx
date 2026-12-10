import React, { useState, useEffect, useCallback } from 'react';
import { userApi } from '../../api/userApi';
import { getErrorMessage, UI_MESSAGES } from '../../api/axiosClient';
import { ShieldAlert, RefreshCw, AlertTriangle } from 'lucide-react';
import { Modal, App, Select, Input, Pagination } from 'antd';
import { getAuditActionLabel, AUDIT_ACTION_OPTIONS } from '../../utils/displayLabels';

const formatDateTime = (value) => {
  if (!value) return '—';
  const parsed = new Date(value);
  if (Number.isNaN(parsed.getTime())) return String(value);
  return parsed.toLocaleString('vi-VN');
};

export const AuditLogs = () => {
  const { message } = App.useApp();
  const [logs, setLogs] = useState([]);
  const [loading, setLoading] = useState(false);
  const [loadError, setLoadError] = useState('');
  const [selectedLog, setSelectedLog] = useState(null);
  const [actionFilter, setActionFilter] = useState('');
  const [performerFilter, setPerformerFilter] = useState('');
  const [currentPage, setCurrentPage] = useState(1);
  const [pageSize, setPageSize] = useState(15);

  const loadLogs = useCallback(async () => {
    setLoading(true);
    setLoadError('');
    try {
      const res = await userApi.getAuditLogs({
        action: actionFilter || undefined,
        performedBy: performerFilter || undefined,
        limit: 200,
      });
      setLogs(res || []);
      setCurrentPage(1);
    } catch (err) {
      const msg = getErrorMessage(err, UI_MESSAGES.system.loadAuditLogsFailed);
      setLoadError(msg);
      message.error(msg);
    } finally {
      setLoading(false);
    }
  }, [actionFilter, performerFilter, message]);

  useEffect(() => {
    loadLogs();
  }, [loadLogs]);

  const pagedLogs = React.useMemo(() => {
    const startIndex = (currentPage - 1) * pageSize;
    return logs.slice(startIndex, startIndex + pageSize);
  }, [logs, currentPage, pageSize]);

  return (
    <div className="space-y-6 pb-12">
      {/* Header */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4 bg-white p-5 rounded-2xl border border-slate-200 shadow-xs">
        <div>
          <h2 className="text-xl font-bold text-slate-800 flex items-center gap-2">
            <ShieldAlert className="text-indigo-600" size={22} />
            <span>Nhật Ký Kiểm Toán Hệ Thống (Audit Logs)</span>
          </h2>
          <p className="text-xs text-slate-500 mt-1">
            Ghi vết toàn bộ hành vi quản trị: sửa công, duyệt đơn, tạo sửa xóa nhân viên và ca làm việc.
          </p>
        </div>

        <button
          onClick={loadLogs}
          disabled={loading}
          aria-label="Làm mới nhật ký kiểm toán"
          className="inline-flex items-center gap-1.5 px-3.5 py-2 border border-slate-300 hover:bg-slate-50 rounded-xl text-xs font-semibold text-slate-700 transition disabled:opacity-50"
        >
          <RefreshCw size={14} className={loading ? 'animate-spin' : ''} />
          <span>Làm mới</span>
        </button>
      </div>

      {/* Filter Bar */}
      <div className="bg-white p-4 rounded-xl border border-slate-200 shadow-xs flex flex-col sm:flex-row gap-3">
        <div className="flex-1">
          <label htmlFor="audit-action-filter" className="block text-[11px] font-semibold text-slate-600 mb-1">
            Hành động
          </label>
          <Select
            id="audit-action-filter"
            value={actionFilter || undefined}
            onChange={setActionFilter}
            placeholder="Chọn loại hành động"
            allowClear
            showSearch
            optionFilterProp="label"
            options={AUDIT_ACTION_OPTIONS}
            className="w-full"
          />
        </div>
        <div className="flex-1">
          <label htmlFor="audit-performer-filter" className="block text-[11px] font-semibold text-slate-600 mb-1">
            Người thực hiện
          </label>
          <Input
            id="audit-performer-filter"
            value={performerFilter}
            onChange={(e) => setPerformerFilter(e.target.value)}
            placeholder="Nhập email người thực hiện..."
            allowClear
          />
        </div>
      </div>

      {loadError && (
        <div
          role="alert"
          className="flex flex-col sm:flex-row sm:items-center justify-between gap-3 p-4 bg-red-50 rounded-xl border border-red-200"
        >
          <div className="flex items-start gap-2.5 text-red-800 text-xs">
            <AlertTriangle size={16} className="text-red-500 shrink-0 mt-0.5" />
            <span>{loadError}</span>
          </div>
          <button
            onClick={loadLogs}
            className="shrink-0 inline-flex items-center gap-1.5 px-3 py-1.5 bg-white border border-red-300 rounded-lg text-xs font-semibold text-red-700 hover:bg-red-100 transition"
          >
            <RefreshCw size={13} /> Thử lại
          </button>
        </div>
      )}

      {/* Logs Table */}
      <div className="bg-white rounded-2xl border border-slate-200 shadow-xs overflow-hidden w-full max-w-full">
        <div className="overflow-x-auto w-full max-w-full">
          <table className="w-full min-w-[760px] text-left text-xs">
            <thead>
              <tr className="bg-slate-50 border-b border-slate-200 text-slate-600 uppercase tracking-wider text-[11px] font-semibold">
                <th className="w-[18%] py-3 px-2 sm:px-3 whitespace-nowrap">Thời gian</th>
                <th className="w-[22%] py-3 px-2 sm:px-3 whitespace-nowrap">Hành động</th>
                <th className="w-[26%] py-3 px-2 sm:px-3 whitespace-nowrap">Đối tượng</th>
                <th className="w-[24%] py-3 px-2 sm:px-3 whitespace-nowrap">Người thực hiện</th>
                <th className="w-[10%] py-3 px-2 sm:px-3 text-right whitespace-nowrap">Chi tiết</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-100">
              {loading ? (
                <tr>
                  <td colSpan={5} className="py-8 text-center text-slate-400">
                    <span className="inline-flex items-center gap-2">
                      <RefreshCw size={14} className="animate-spin" /> Đang tải nhật ký...
                    </span>
                  </td>
                </tr>
              ) : loadError && logs.length === 0 ? (
                <tr>
                  <td colSpan={5} className="py-8 text-center text-slate-400">
                    Không tải được nhật ký. Vui lòng thử lại.
                  </td>
                </tr>
              ) : logs.length === 0 ? (
                <tr>
                  <td colSpan={5} className="py-8 text-center text-slate-400">
                    Không có bản ghi nhật ký nào.
                  </td>
                </tr>
              ) : (
                pagedLogs.map((log) => (
                  <tr key={log.id} className="hover:bg-slate-50/80 transition">
                    <td className="py-3 px-2 sm:px-3 font-mono text-slate-500 text-xs whitespace-nowrap">
                      {formatDateTime(log.performedAt || log.createdAt)}
                    </td>
                    <td className="py-3 px-2 sm:px-3 whitespace-nowrap">
                      <span className="font-mono font-bold text-indigo-700 bg-indigo-50 px-2 py-0.5 rounded text-[10px] border border-indigo-200">
                        {getAuditActionLabel(log.action)}
                      </span>
                    </td>
                    <td className="py-3 px-2 sm:px-3 min-w-0">
                      <div className="text-slate-800 font-medium text-xs truncate max-w-[220px]" title={log.entityName}>
                        {log.entityName || '—'}
                      </div>
                    </td>
                    <td className="py-3 px-2 sm:px-3 min-w-0">
                      <div className="text-slate-600 text-xs truncate max-w-[200px]" title={log.performedBy}>
                        {log.performedBy || '—'}
                      </div>
                    </td>
                    <td className="py-3 px-2 sm:px-3 text-right whitespace-nowrap">
                      <button
                        onClick={() => setSelectedLog(log)}
                        className="px-2.5 py-1 text-indigo-600 hover:text-indigo-800 hover:bg-indigo-50 rounded-lg text-xs font-medium transition"
                      >
                        Xem chi tiết
                      </button>
                    </td>
                  </tr>
                ))
              )}
            </tbody>
          </table>
        </div>

        {/* Footer phân trang */}
        {logs.length > 0 && (
          <div className="flex flex-col sm:flex-row items-center justify-between gap-3 p-4 bg-slate-50 border-t border-slate-200">
            <div className="text-xs text-slate-500">
              Hiển thị {Math.min((currentPage - 1) * pageSize + 1, logs.length)} - {Math.min(currentPage * pageSize, logs.length)} trên tổng số {logs.length} bản ghi
            </div>
            <Pagination
              current={currentPage}
              pageSize={pageSize}
              total={logs.length}
              pageSizeOptions={['10', '15', '20', '50']}
              showSizeChanger
              onChange={(page, size) => {
                setCurrentPage(page);
                setPageSize(size);
              }}
            />
          </div>
        )}
      </div>

      {/* Modal View Diff */}
      <Modal
        title="Chi tiết biến động dữ liệu"
        open={Boolean(selectedLog)}
        onCancel={() => setSelectedLog(null)}
        footer={null}
        width={650}
      >
        {selectedLog && (
          <div className="space-y-4 mt-3 text-xs">
            <div className="grid grid-cols-2 gap-3 p-3 bg-slate-50 rounded-xl border border-slate-200">
              <div>
                <span className="text-slate-400">Hành động:</span>{' '}
                <strong className="text-slate-800">{getAuditActionLabel(selectedLog.action)}</strong>
              </div>
              <div>
                <span className="text-slate-400">Người thực hiện:</span>{' '}
                <strong className="text-slate-800">{selectedLog.performedBy || '—'}</strong>
              </div>
              <div>
                <span className="text-slate-400">Đối tượng:</span>{' '}
                <strong className="text-slate-800">{selectedLog.entityName || '—'}</strong>
              </div>
              <div>
                <span className="text-slate-400">Thời gian:</span>{' '}
                <strong className="text-slate-800">{formatDateTime(selectedLog.performedAt || selectedLog.createdAt)}</strong>
              </div>
            </div>

            <div>
              <div className="text-[11px] font-bold text-slate-500 uppercase mb-1">
                Giá trị trước thay đổi (Old Values):
              </div>
              <pre className="p-3 bg-red-50 text-red-800 rounded-xl border border-red-200 overflow-x-auto text-[11px] font-mono">
                {selectedLog.oldValues || '(Trống hoặc bản ghi mới)'}
              </pre>
            </div>

            <div>
              <div className="text-[11px] font-bold text-slate-500 uppercase mb-1">
                Giá trị sau thay đổi (New Values):
              </div>
              <pre className="p-3 bg-emerald-50 text-emerald-800 rounded-xl border border-emerald-200 overflow-x-auto text-[11px] font-mono">
                {selectedLog.newValues || '(Trống)'}
              </pre>
            </div>
          </div>
        )}
      </Modal>
    </div>
  );
};

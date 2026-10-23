import React, { useState, useEffect, useCallback } from 'react';
import { leaveApi } from '../../api/leaveApi';
import { useAuth } from '../../context/AuthContext';
import {
  FileCheck,
  AlertCircle,
  RefreshCw,
} from 'lucide-react';
import { App as AntdApp, Tabs, Modal, Input, Tooltip, Pagination } from 'antd';
import { getLeaveRequestTypeLabel, getRequestStatusLabel, REQUEST_STATUS } from '../../utils/displayLabels';

export const ManageLeaves = () => {
  const { message: uiMessage } = AntdApp.useApp();
  const { user, hasPermission, hasAnyPermission } = useAuth();
  const currentUserId = user?.id ? String(user.id) : '';
  const canApproveLeaveRequest = (item) => hasPermission('leave:approve') || (
    hasPermission('leave:approve_ot') && ['TANG_CA', 'OVERTIME', 'OT'].includes(item?.type)
  );
  const canApproveCorrections = hasPermission('correction:approve');
  const canApproveShifts = hasPermission('shift:swap_approve');
  const canAssignApprovedShift = canApproveShifts && hasPermission('schedule:assign');
  const canViewLeaves = hasAnyPermission(['leave:read', 'leave:read_all', 'leave:read_scope', 'leave:approve', 'leave:approve_ot']);
  const availableTabs = [
    ...(canViewLeaves ? ['leaves'] : []),
    ...(canApproveShifts ? ['shift_changes'] : []),
    ...(canApproveCorrections ? ['corrections'] : []),
  ];

  const getApplicantId = (item) => {
    return String(
      item?.applicantId ??
      item?.applicant_id ??
      item?.userId ??
      item?.user_id ??
      item?.user?.id ??
      ''
    );
  };

  const isSelfRequest = (item) => {
    const applicantId = getApplicantId(item);
    if (currentUserId && applicantId && currentUserId === applicantId) return true;
    if (user?.employeeCode && item?.employeeCode && user.employeeCode === item.employeeCode) return true;
    return false;
  };

  const [activeTab, setActiveTab] = useState('leaves');
  const [leaves, setLeaves] = useState([]);
  const [shiftChanges, setShiftChanges] = useState([]);
  const [corrections, setCorrections] = useState([]);
  const [loading, setLoading] = useState(false);
  const [loadError, setLoadError] = useState('');

  // Phân trang đơn từ
  const [leavePage, setLeavePage] = useState(1);
  const [shiftPage, setShiftPage] = useState(1);
  const [corrPage, setCorrPage] = useState(1);
  const LEAVES_PAGE_SIZE = 10;

  // Reject Modal State
  const [rejectModalOpen, setRejectModalOpen] = useState(false);
  const [rejectingItem, setRejectingItem] = useState(null); // { type, id }
  const [rejectionReason, setRejectionReason] = useState('');
  const [submitting, setSubmitting] = useState(false);

  const normalizeRequest = (item) => ({
    ...item,
    employeeName: item.employeeName || item.userName || item.user?.fullName || item.fullName || 'Chưa xác định',
    requestedCheckIn: item.requestedCheckIn || item.requestedCheckInTime || null,
    requestedCheckOut: item.requestedCheckOut || item.requestedCheckOutTime || null,
    status: typeof item.status === 'string' ? item.status.toUpperCase() : item.status,
  });

  const loadData = useCallback(async () => {
    setLoading(true);
    setLoadError('');
    try {
      const results = await Promise.allSettled([
        canViewLeaves ? leaveApi.getAllLeaves() : Promise.resolve([]),
        canApproveShifts ? leaveApi.getAllShiftChanges() : Promise.resolve([]),
        canApproveCorrections ? leaveApi.getAllCorrections() : Promise.resolve([]),
      ]);

      const [leaveResult, shiftResult, correctionResult] = results;
      setLeaves(leaveResult.status === 'fulfilled' && Array.isArray(leaveResult.value)
        ? leaveResult.value.map(normalizeRequest) : []);
      setShiftChanges(shiftResult.status === 'fulfilled' && Array.isArray(shiftResult.value)
        ? shiftResult.value.map(normalizeRequest) : []);
      setCorrections(correctionResult.status === 'fulfilled' && Array.isArray(correctionResult.value)
        ? correctionResult.value.map(normalizeRequest) : []);

      if (results.some((result) => result.status === 'rejected')) {
        setLoadError('Một số danh sách chưa tải được. Bạn vẫn có thể xem các tab đã tải và thử tải lại.');
        uiMessage.warning('Một số loại đơn chưa tải được, vui lòng thử lại.');
      }
    } catch {
      setLoadError('Không thể tải danh sách đơn từ. Vui lòng kiểm tra kết nối và thử lại.');
      uiMessage.error('Không thể tải danh sách đơn từ!');
    } finally {
      setLoading(false);
    }
  }, [uiMessage, canViewLeaves, canApproveShifts, canApproveCorrections]);

  useEffect(() => {
    loadData();
  }, [loadData]);

  // Duyệt đơn Nghỉ phép / OT
  const handleApproveLeave = async (id) => {
    try {
      await leaveApi.updateLeaveStatus(id, REQUEST_STATUS.APPROVED);
      uiMessage.success('Đã phê duyệt đơn thành công!');
      loadData();
    } catch (err) {
      uiMessage.error(err.response?.data?.message || (typeof err.response?.data === 'string' ? err.response?.data : null) || 'Không thể phê duyệt đơn!');
    }
  };

  // Duyệt đơn Đổi ca
  const handleApproveShiftChange = async (id) => {
    try {
      await leaveApi.updateShiftChangeStatus(id, REQUEST_STATUS.APPROVED);
      uiMessage.success('Đã phê duyệt đổi ca thành công!');
      loadData();
    } catch (err) {
      uiMessage.error(err.response?.data?.message || (typeof err.response?.data === 'string' ? err.response?.data : null) || 'Thao tác thất bại!');
    }
  };

  // Duyệt đơn Giải trình
  const handleApproveCorrection = async (id) => {
    try {
      await leaveApi.updateCorrectionStatus(id, REQUEST_STATUS.APPROVED);
      uiMessage.success('Đã phê duyệt điều chỉnh công!');
      loadData();
    } catch (err) {
      uiMessage.error(err.response?.data?.message || (typeof err.response?.data === 'string' ? err.response?.data : null) || 'Thao tác thất bại!');
    }
  };

  // Mở modal từ chối
  const openRejectModal = (type, id) => {
    setRejectingItem({ type, id });
    setRejectionReason('');
    setRejectModalOpen(true);
  };

  // Xác nhận từ chối kèm lý do
  const handleConfirmReject = async () => {
    if (!rejectionReason.trim()) {
      uiMessage.warning('Vui lòng nhập lý do từ chối!');
      return;
    }

    setSubmitting(true);
    try {
      const { type, id } = rejectingItem;
      if (type === 'leave') {
        await leaveApi.updateLeaveStatus(id, REQUEST_STATUS.REJECTED);
      } else if (type === 'shift') {
        await leaveApi.updateShiftChangeStatus(id, REQUEST_STATUS.REJECTED, rejectionReason);
      } else if (type === 'correction') {
        await leaveApi.updateCorrectionStatus(id, REQUEST_STATUS.REJECTED, rejectionReason);
      }
      uiMessage.success('Đã từ chối đơn!');
      setRejectModalOpen(false);
      loadData();
    } catch (err) {
      uiMessage.error(err.response?.data?.message || (typeof err.response?.data === 'string' ? err.response?.data : null) || 'Thao tác thất bại!');
    } finally {
      setSubmitting(false);
    }
  };

  const renderStatusBadge = (status) => {
    if (status === REQUEST_STATUS.APPROVED) {
      return (
        <Tooltip title="Đã phê duyệt">
          <span className="inline-flex items-center rounded-full bg-emerald-50 px-2 py-0.5 text-[10px] font-medium text-emerald-700">{getRequestStatusLabel(status)}</span>
        </Tooltip>
      );
    }
    if (status === REQUEST_STATUS.REJECTED) {
      return (
        <Tooltip title="Đã từ chối">
          <span className="inline-flex items-center rounded-full bg-rose-50 px-2 py-0.5 text-[10px] font-medium text-rose-700">{getRequestStatusLabel(status)}</span>
        </Tooltip>
      );
    }
    return (
      <Tooltip title="Chờ phê duyệt">
        <span className="inline-flex items-center rounded-full bg-amber-50 px-2 py-0.5 text-[10px] font-medium text-amber-700">{getRequestStatusLabel(status)}</span>
      </Tooltip>
    );
  };

  return (
    <div className="space-y-6 pb-12">
      {/* Header */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4 bg-white p-5 rounded-2xl border border-slate-200 shadow-xs">
        <div>
          <h2 className="text-xl font-bold text-slate-800 flex items-center gap-2">
            <FileCheck className="text-indigo-600" size={22} />
            <span>Phê Duyệt Đơn Từ & Giải Trình</span>
          </h2>
          <p className="text-xs text-slate-500 mt-1">
            Xử lý các yêu cầu nghỉ phép, làm thêm giờ, xin đổi ca làm việc và khiếu nại sai giờ công.
          </p>
        </div>
      </div>

      {/* Tabs */}
      <div className="bg-white rounded-2xl border border-slate-200 shadow-xs p-5">
        {loadError && (
          <div
            role="alert"
            className="flex flex-col sm:flex-row sm:items-center justify-between gap-3 p-4 mb-4 bg-red-50 rounded-xl border border-red-200"
          >
            <div className="flex items-start gap-2.5 text-red-800 text-xs">
              <AlertCircle size={16} className="text-red-500 shrink-0 mt-0.5" />
              <span>{loadError}</span>
            </div>
            <button
              onClick={loadData}
              className="shrink-0 inline-flex items-center gap-1.5 px-3 py-1.5 bg-white border border-red-300 rounded-lg text-xs font-semibold text-red-700 hover:bg-red-100 transition"
            >
              <RefreshCw size={13} /> Thử lại
            </button>
          </div>
        )}
        <Tabs
          activeKey={availableTabs.includes(activeTab) ? activeTab : availableTabs[0]}
          onChange={setActiveTab}
          items={[
            {
              key: 'leaves',
              label: `Nghỉ Phép & Tăng Ca (${leaves.filter((l) => l.status === REQUEST_STATUS.PENDING).length} chờ duyệt)`,
              children: (
                <div className="overflow-x-auto w-full max-w-full">
                  <table className="w-full min-w-[750px] text-left text-xs">
                    <thead>
                      <tr className="bg-slate-50 border-b border-slate-200 text-slate-600 uppercase tracking-wider text-[11px] font-semibold">
                        <th className="w-[22%] py-3 px-2 sm:px-3 whitespace-nowrap">Nhân viên</th>
                        <th className="w-[12%] py-3 px-2 sm:px-3 whitespace-nowrap">Loại đơn</th>
                        <th className="w-[22%] py-3 px-2 sm:px-3 whitespace-nowrap">Thời gian</th>
                        <th className="w-[24%] py-3 px-2 sm:px-3 whitespace-nowrap">Lý do</th>
                        <th className="w-[8%] py-3 px-2 sm:px-3 text-center whitespace-nowrap">Tài liệu</th>
                        <th className="w-[6%] py-3 px-2 sm:px-3 text-center whitespace-nowrap">Trạng thái</th>
                        <th className="w-[6%] py-3 px-2 sm:px-3 text-right whitespace-nowrap">Hành động</th>
                      </tr>
                    </thead>
                    <tbody className="divide-y divide-slate-100">
                      {loading && leaves.length === 0 ? (
                        <tr>
                          <td colSpan={7} className="py-8 text-center text-slate-400">
                            <span className="inline-flex items-center gap-2">
                              <RefreshCw size={14} className="animate-spin" /> Đang tải danh sách đơn...
                            </span>
                          </td>
                        </tr>
                      ) : leaves.length === 0 ? (
                        <tr>
                          <td colSpan={7} className="py-8 text-center text-slate-400">
                            {loadError ? 'Không tải được danh sách đơn. Vui lòng thử lại.' : 'Không có đơn nào.'}
                          </td>
                        </tr>
                      ) : (
                        leaves
                          .slice((leavePage - 1) * LEAVES_PAGE_SIZE, leavePage * LEAVES_PAGE_SIZE)
                          .map((l) => (
                          <tr key={l.id} className="hover:bg-slate-50/80 transition">
                            <td className="py-3 px-2 sm:px-3 min-w-0">
                              <div className="font-semibold text-slate-800 text-xs truncate" title={l.employeeName}>{l.employeeName}</div>
                            </td>
                            <td className="py-3 px-2 sm:px-3 whitespace-nowrap font-medium">
                              <span className="text-blue-600">{getLeaveRequestTypeLabel(l.type)}</span>
                            </td>
                            <td className="py-3 px-2 sm:px-3 whitespace-nowrap text-slate-700 text-xs font-mono">
                              {l.startDate} → {l.endDate}
                            </td>
                            <td className="py-3 px-2 sm:px-3 min-w-0 text-slate-700 text-xs truncate max-w-[200px]" title={l.reason}>
                              {l.reason}
                            </td>
                            <td className="py-3 px-2 sm:px-3 text-center whitespace-nowrap">
                              {l.attachmentPath ? (
                                <a
                                  href={l.attachmentPath}
                                  target="_blank"
                                  rel="noreferrer"
                                  className="text-indigo-600 hover:text-indigo-800 font-medium hover:underline text-xs"
                                >
                                  Xem file
                                </a>
                              ) : (
                                <span className="text-slate-300">—</span>
                              )}
                            </td>
                            <td className="py-3 px-2 sm:px-3 text-center whitespace-nowrap">
                              {renderStatusBadge(l.status)}
                            </td>
                            <td className="py-3 px-2 sm:px-3 text-right whitespace-nowrap">
                              {l.status === REQUEST_STATUS.PENDING ? (
                                isSelfRequest(l) ? (
                                  <span className="inline-flex items-center px-2 py-0.5 rounded text-[11px] font-medium bg-slate-100 text-slate-500 border border-slate-200" title="Cấm tự phê duyệt đơn của chính mình">
                                    Đơn của bạn - Chờ cấp trên duyệt
                                  </span>
                                ) : canApproveLeaveRequest(l) ? (
                                  <div className="flex items-center justify-end gap-1.5">
                                    <button
                                      onClick={() => handleApproveLeave(l.id)}
                                      className="px-2.5 py-1 bg-emerald-600 hover:bg-emerald-500 text-white rounded-lg text-xs font-semibold shadow-xs transition"
                                    >
                                      Duyệt
                                    </button>
                                    <button
                                      onClick={() => openRejectModal('leave', l.id)}
                                      className="px-2.5 py-1 bg-red-50 text-red-600 hover:bg-red-100 rounded-lg text-xs font-semibold transition"
                                    >
                                      Từ chối
                                    </button>
                                  </div>
                                ) : (
                                  <span className="text-amber-600 text-[11px] font-medium">Chờ duyệt</span>
                                )
                              ) : (
                                <span className="text-slate-400 text-[11px]">Đã xử lý</span>
                              )}
                            </td>
                          </tr>
                        ))
                      )}
                    </tbody>
                  </table>
                  {leaves.length > LEAVES_PAGE_SIZE && (
                    <div className="flex items-center justify-between p-3 bg-slate-50 border-t border-slate-200 mt-2 rounded-b-xl">
                      <span className="text-xs text-slate-500">
                        Hiển thị {(leavePage - 1) * LEAVES_PAGE_SIZE + 1} - {Math.min(leavePage * LEAVES_PAGE_SIZE, leaves.length)} trên {leaves.length} đơn
                      </span>
                      <Pagination
                        current={leavePage}
                        pageSize={LEAVES_PAGE_SIZE}
                        total={leaves.length}
                        onChange={setLeavePage}
                        size="small"
                      />
                    </div>
                  )}
                </div>
              ),
            },
            {
              key: 'shift_changes',
              label: `Đổi Ca (${shiftChanges.filter((sc) => sc.status === REQUEST_STATUS.PENDING).length} chờ duyệt)`,
              children: (
                <div className="overflow-x-auto w-full max-w-full">
                  <table className="w-full min-w-[750px] text-left text-xs">
                    <thead>
                      <tr className="bg-slate-50 border-b border-slate-200 text-slate-600 uppercase tracking-wider text-[11px] font-semibold">
                        <th className="w-[22%] py-3 px-2 sm:px-3 whitespace-nowrap">Nhân viên</th>
                        <th className="w-[14%] py-3 px-2 sm:px-3 whitespace-nowrap">Ngày xin đổi</th>
                        <th className="w-[14%] py-3 px-2 sm:px-3 whitespace-nowrap">Ca hiện tại</th>
                        <th className="w-[14%] py-3 px-2 sm:px-3 whitespace-nowrap">Ca mong muốn</th>
                        <th className="w-[24%] py-3 px-2 sm:px-3 whitespace-nowrap">Lý do</th>
                        <th className="w-[6%] py-3 px-2 sm:px-3 text-center whitespace-nowrap">Trạng thái</th>
                        <th className="w-[6%] py-3 px-2 sm:px-3 text-right whitespace-nowrap">Hành động</th>
                      </tr>
                    </thead>
                    <tbody className="divide-y divide-slate-100">
                      {loading && shiftChanges.length === 0 ? (
                        <tr>
                          <td colSpan={7} className="py-8 text-center text-slate-400">
                            <span className="inline-flex items-center gap-2">
                              <RefreshCw size={14} className="animate-spin" /> Đang tải đơn đổi ca...
                            </span>
                          </td>
                        </tr>
                      ) : shiftChanges.length === 0 ? (
                        <tr>
                          <td colSpan={7} className="py-8 text-center text-slate-400">
                            {loadError ? 'Không tải được đơn đổi ca. Vui lòng thử lại.' : 'Không có đơn đổi ca nào.'}
                          </td>
                        </tr>
                      ) : (
                        shiftChanges
                          .slice((shiftPage - 1) * LEAVES_PAGE_SIZE, shiftPage * LEAVES_PAGE_SIZE)
                          .map((sc) => (
                          <tr key={sc.id} className="hover:bg-slate-50/80 transition">
                            <td className="py-3 px-2 sm:px-3 min-w-0">
                              <div className="font-semibold text-slate-800 text-xs truncate" title={sc.employeeName}>{sc.employeeName}</div>
                            </td>
                            <td className="py-3 px-2 sm:px-3 whitespace-nowrap font-medium text-slate-800 font-mono">
                              {sc.targetDate}
                            </td>
                            <td className="py-3 px-2 sm:px-3 whitespace-nowrap text-slate-600">
                              {sc.currentShiftName || 'Mặc định'}
                            </td>
                            <td className="py-3 px-2 sm:px-3 whitespace-nowrap font-medium text-indigo-600">
                              {sc.requestedShiftName}
                            </td>
                            <td className="py-3 px-2 sm:px-3 min-w-0 text-slate-700 text-xs truncate max-w-[200px]" title={sc.reason}>
                              {sc.reason}
                            </td>
                            <td className="py-3 px-2 sm:px-3 text-center whitespace-nowrap">
                              {renderStatusBadge(sc.status)}
                            </td>
                            <td className="py-3 px-2 sm:px-3 text-right whitespace-nowrap">
                              {sc.status === REQUEST_STATUS.PENDING ? (
                                isSelfRequest(sc) ? (
                                  <span className="inline-flex items-center px-2 py-0.5 rounded text-[11px] font-medium bg-slate-100 text-slate-500 border border-slate-200" title="Cấm tự phê duyệt đơn của chính mình">
                                    Đơn của bạn - Chờ cấp trên duyệt
                                  </span>
                                ) : canApproveShifts ? (
                                  <div className="flex items-center justify-end gap-1.5">
                                    {canAssignApprovedShift && (
                                      <button
                                        onClick={() => handleApproveShiftChange(sc.id)}
                                        className="px-2.5 py-1 bg-emerald-600 hover:bg-emerald-500 text-white rounded-lg text-xs font-semibold shadow-xs transition"
                                      >
                                        Duyệt
                                      </button>
                                    )}
                                    <button
                                      onClick={() => openRejectModal('shift', sc.id)}
                                      className="px-2.5 py-1 bg-red-50 text-red-600 hover:bg-red-100 rounded-lg text-xs font-semibold transition"
                                    >
                                      Từ chối
                                    </button>
                                  </div>
                                ) : (
                                  <span className="text-amber-600 text-[11px] font-medium">Chờ duyệt</span>
                                )
                              ) : (
                                <span className="text-slate-400 text-[11px]">Đã xử lý</span>
                              )}
                            </td>
                          </tr>
                        ))
                      )}
                    </tbody>
                  </table>
                  {shiftChanges.length > LEAVES_PAGE_SIZE && (
                    <div className="flex items-center justify-between p-3 bg-slate-50 border-t border-slate-200 mt-2 rounded-b-xl">
                      <span className="text-xs text-slate-500">
                        Hiển thị {(shiftPage - 1) * LEAVES_PAGE_SIZE + 1} - {Math.min(shiftPage * LEAVES_PAGE_SIZE, shiftChanges.length)} trên {shiftChanges.length} đơn
                      </span>
                      <Pagination
                        current={shiftPage}
                        pageSize={LEAVES_PAGE_SIZE}
                        total={shiftChanges.length}
                        onChange={setShiftPage}
                        size="small"
                      />
                    </div>
                  )}
                </div>
              ),
            },
            {
              key: 'corrections',
              label: `Giải Trình Công (${corrections.filter((c) => c.status === REQUEST_STATUS.PENDING).length} chờ duyệt)`,
              children: (
                <div className="overflow-x-auto w-full max-w-full">
                  <table className="w-full min-w-[750px] text-left text-xs">
                    <thead>
                      <tr className="bg-slate-50 border-b border-slate-200 text-slate-600 uppercase tracking-wider text-[11px] font-semibold">
                        <th className="w-[22%] py-3 px-2 sm:px-3 whitespace-nowrap">Nhân viên</th>
                        <th className="w-[20%] py-3 px-2 sm:px-3 whitespace-nowrap">Đề xuất Vào - Ra</th>
                        <th className="w-[34%] py-3 px-2 sm:px-3 whitespace-nowrap">Lý do giải trình</th>
                        <th className="w-[6%] py-3 px-2 sm:px-3 text-center whitespace-nowrap">Trạng thái</th>
                        <th className="w-[6%] py-3 px-2 sm:px-3 text-right whitespace-nowrap">Hành động</th>
                      </tr>
                    </thead>
                    <tbody className="divide-y divide-slate-100">
                      {loading && corrections.length === 0 ? (
                        <tr>
                          <td colSpan={5} className="py-8 text-center text-slate-400">
                            <span className="inline-flex items-center gap-2">
                              <RefreshCw size={14} className="animate-spin" /> Đang tải đơn giải trình...
                            </span>
                          </td>
                        </tr>
                      ) : corrections.length === 0 ? (
                        <tr>
                          <td colSpan={5} className="py-8 text-center text-slate-400">
                            {loadError ? 'Không tải được đơn giải trình. Vui lòng thử lại.' : 'Không có đơn giải trình nào.'}
                          </td>
                        </tr>
                      ) : (
                        corrections
                          .slice((corrPage - 1) * LEAVES_PAGE_SIZE, corrPage * LEAVES_PAGE_SIZE)
                          .map((c) => (
                          <tr key={c.id} className="hover:bg-slate-50/80 transition">
                            <td className="py-3 px-2 sm:px-3 min-w-0">
                              <div className="font-semibold text-slate-800 text-xs truncate" title={c.employeeName}>{c.employeeName}</div>
                            </td>
                            <td className="py-3 px-2 sm:px-3 whitespace-nowrap text-xs font-mono">
                              <span className="text-emerald-700">Vào: {c.requestedCheckIn}</span>
                              <span className="text-slate-300 mx-1">|</span>
                              <span className="text-indigo-700">Ra: {c.requestedCheckOut}</span>
                            </td>
                            <td className="py-3 px-2 sm:px-3 min-w-0 text-slate-700 text-xs truncate max-w-[280px]" title={c.reason}>
                              {c.reason}
                            </td>
                            <td className="py-3 px-2 sm:px-3 text-center whitespace-nowrap">
                              {renderStatusBadge(c.status)}
                            </td>
                            <td className="py-3 px-2 sm:px-3 text-right whitespace-nowrap">
                              {c.status === REQUEST_STATUS.PENDING ? (
                                isSelfRequest(c) ? (
                                  <span className="inline-flex items-center px-2 py-0.5 rounded text-[11px] font-medium bg-slate-100 text-slate-500 border border-slate-200" title="Cấm tự phê duyệt đơn của chính mình">
                                    Đơn của bạn - Chờ cấp trên duyệt
                                  </span>
                                ) : canApproveCorrections ? (
                                  <div className="flex items-center justify-end gap-1.5">
                                    <button
                                      onClick={() => handleApproveCorrection(c.id)}
                                      className="px-2.5 py-1 bg-emerald-600 hover:bg-emerald-500 text-white rounded-lg text-xs font-semibold shadow-xs transition"
                                    >
                                      Duyệt
                                    </button>
                                    <button
                                      onClick={() => openRejectModal('correction', c.id)}
                                      className="px-2.5 py-1 bg-red-50 text-red-600 hover:bg-red-100 rounded-lg text-xs font-semibold transition"
                                    >
                                      Từ chối
                                    </button>
                                  </div>
                                ) : (
                                  <span className="text-amber-600 text-[11px] font-medium">Chờ duyệt</span>
                                )
                              ) : (
                                <span className="text-slate-400 text-[11px]">Đã xử lý</span>
                              )}
                            </td>
                          </tr>
                        ))
                      )}
                    </tbody>
                  </table>
                  {corrections.length > LEAVES_PAGE_SIZE && (
                    <div className="flex items-center justify-between p-3 bg-slate-50 border-t border-slate-200 mt-2 rounded-b-xl">
                      <span className="text-xs text-slate-500">
                        Hiển thị {(corrPage - 1) * LEAVES_PAGE_SIZE + 1} - {Math.min(corrPage * LEAVES_PAGE_SIZE, corrections.length)} trên {corrections.length} đơn
                      </span>
                      <Pagination
                        current={corrPage}
                        pageSize={LEAVES_PAGE_SIZE}
                        total={corrections.length}
                        onChange={setCorrPage}
                        size="small"
                      />
                    </div>
                  )}
                </div>
              ),
            },
          ].filter((item) => availableTabs.includes(item.key))}
        />
      </div>

      {/* Modal Nhập lý do từ chối */}
      <Modal
        title="Từ Chối Đơn Yêu Cầu"
        open={rejectModalOpen}
        onCancel={() => setRejectModalOpen(false)}
        footer={null}
        destroyOnHidden
      >
        <div className="space-y-3 mt-3">
          <p className="text-xs text-slate-500">
            Vui lòng nhập lý do từ chối để thông báo lại cho nhân viên:
          </p>
          <Input.TextArea
            rows={3}
            value={rejectionReason}
            onChange={(e) => setRejectionReason(e.target.value)}
            placeholder="Ví dụ: Chưa đủ điều kiện, thiếu ảnh minh chứng..."
          />
          <div className="flex justify-end gap-2 pt-2">
            <button
              onClick={() => setRejectModalOpen(false)}
              className="px-4 py-2 border border-slate-300 rounded-lg text-xs font-semibold text-slate-600"
            >
              Hủy
            </button>
            <button
              onClick={handleConfirmReject}
              disabled={submitting}
              className="px-4 py-2 bg-red-600 hover:bg-red-500 text-white rounded-lg text-xs font-semibold disabled:opacity-50"
            >
              {submitting ? 'Đang xử lý...' : 'Xác nhận từ chối'}
            </button>
          </div>
        </div>
      </Modal>
    </div>
  );
};

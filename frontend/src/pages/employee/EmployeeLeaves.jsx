import React, { useState, useEffect, useCallback } from 'react';
import { leaveApi } from '../../api/leaveApi';
import { shiftApi } from '../../api/shiftApi';
import { scheduleApi } from '../../api/scheduleApi';
import { reportApi } from '../../api/reportApi';
import {
  FileText,
  Plus,
  Clock,
  Calendar,
  CheckCircle2,
  XCircle,
  AlertCircle,
  FileCheck,
  Paperclip,
  RefreshCw,
} from 'lucide-react';
import { Modal, Form, Input, Select, DatePicker, TimePicker, Upload, App, Tabs, Tooltip } from 'antd';
import dayjs from 'dayjs';
import { getLeaveRequestTypeLabel, getRequestStatusLabel, LEAVE_REQUEST_TYPE_OPTIONS } from '../../utils/displayLabels';
import { useAuth } from '../../context/AuthContext';

export const EmployeeLeaves = () => {
  const { message } = App.useApp();
  const { user, hasPermission, hasAnyPermission } = useAuth();
  const canViewLeaves = hasAnyPermission(['leave:read_own', 'leave:submit', 'leave:submit_own']);
  const canSubmitLeave = hasAnyPermission(['leave:submit', 'leave:submit_own']);
  const canViewShiftChanges = hasAnyPermission(['shift:swap_propose', 'shift:swap_accept']);
  const canSubmitShiftChange = hasPermission('shift:swap_propose');
  const canSubmitCorrection = hasPermission('correction:submit');
  const canAcceptShiftChange = hasPermission('shift:swap_accept');
  const availableTabs = [
    ...(canViewLeaves ? ['leaves'] : []),
    ...(canViewShiftChanges ? ['shift_changes'] : []),
    ...(canSubmitCorrection ? ['corrections'] : []),
  ];
  const [activeTab, setActiveTab] = useState('leaves');
  const [leaves, setLeaves] = useState([]);
  const [shifts, setShifts] = useState([]);
  const [currentSchedules, setCurrentSchedules] = useState([]);
  const [shiftChanges, setShiftChanges] = useState([]);
  const [corrections, setCorrections] = useState([]);
  const [attendanceHistory, setAttendanceHistory] = useState([]);
  const [loading, setLoading] = useState(false);
  const [loadError, setLoadError] = useState('');

  // Modals
  const [leaveModalOpen, setLeaveModalOpen] = useState(false);
  const [shiftModalOpen, setShiftModalOpen] = useState(false);
  const [correctionModalOpen, setCorrectionModalOpen] = useState(false);
  const [submitting, setSubmitting] = useState(false);

  const acceptShiftChange = async (id) => {
    setSubmitting(true);
    try {
      await leaveApi.acceptShiftSwap(id);
      message.success('Đã xác nhận đổi ca.');
      await loadData();
    } catch {
      message.error('Không thể xác nhận đổi ca. Vui lòng thử lại.');
    } finally {
      setSubmitting(false);
    }
  };

  const [leaveForm] = Form.useForm();
  const [shiftForm] = Form.useForm();
  const [correctionForm] = Form.useForm();

  const loadData = useCallback(async () => {
    setLoading(true);
    setLoadError('');
    try {
      const [lRes, sRes, scRes, cRes, hRes] = await Promise.allSettled([
        canViewLeaves ? leaveApi.getMyLeaves() : Promise.resolve([]),
        canSubmitShiftChange ? shiftApi.getAllShifts() : Promise.resolve([]),
        canViewShiftChanges ? leaveApi.getMyShiftChanges() : Promise.resolve([]),
        canSubmitCorrection ? leaveApi.getMyCorrections() : Promise.resolve([]),
        canSubmitCorrection ? reportApi.getPersonalHistory() : Promise.resolve([]),
      ]);
      const value = (result) => result.status === 'fulfilled' ? result.value : [];
      setLeaves(Array.isArray(value(lRes)) ? value(lRes) : (value(lRes)?.records || []));
      setShifts(Array.isArray(value(sRes)) ? value(sRes) : (value(sRes)?.records || []));
      setShiftChanges(Array.isArray(value(scRes)) ? value(scRes) : (value(scRes)?.records || []));
      setCorrections(Array.isArray(value(cRes)) ? value(cRes) : (value(cRes)?.records || []));
      setAttendanceHistory(Array.isArray(value(hRes)) ? value(hRes) : (value(hRes)?.records || []));
      if ([lRes, sRes, scRes, cRes, hRes].some((result) => result.status === 'rejected')) {
        setLoadError('Một số dữ liệu chưa tải được. Vui lòng thử lại.');
      }
    } catch {
      setLoadError('Không thể tải danh sách đơn từ. Vui lòng kiểm tra kết nối và thử lại.');
      message.error('Không thể tải danh sách đơn từ!');
    } finally {
      setLoading(false);
    }
  }, [message, canViewLeaves, canSubmitShiftChange, canViewShiftChanges, canSubmitCorrection]);

  useEffect(() => {
    loadData();
  }, [loadData]);

  // Submit leave or overtime using the codes defined by the backend contract.
  const handleLeaveSubmit = async (values) => {
    setSubmitting(true);
    try {
      const formData = new FormData();
      formData.append('type', values.type);
      formData.append('startDate', values.dateRange[0].format('YYYY-MM-DD'));
      formData.append('endDate', values.dateRange[1].format('YYYY-MM-DD'));
      formData.append('reason', values.reason);
      if (values.file?.file?.originFileObj) {
        formData.append('file', values.file.file.originFileObj);
      }

      await leaveApi.submitLeave(formData);
      message.success('Gửi đơn thành công! Đang chờ Quản lý duyệt.');
      setLeaveModalOpen(false);
      leaveForm.resetFields();
      loadData();
    } catch (err) {
      message.error(err.response?.data?.message || (typeof err.response?.data === 'string' ? err.response?.data : null) || 'Không thể gửi đơn. Vui lòng kiểm tra lại!');
    } finally {
      setSubmitting(false);
    }
  };

  // Submit Shift Change
  const handleShiftSubmit = async (values) => {
    setSubmitting(true);
    try {
      const idempotencyKey = typeof crypto !== 'undefined' && crypto.randomUUID 
        ? crypto.randomUUID() 
        : `shift_req_${Date.now()}_${Math.random()}`;
      await leaveApi.submitShiftChange({
        userId: user?.id,
        targetDate: values.targetDate.format('YYYY-MM-DD'),
        currentShiftId: values.currentShiftId,
        requestedShiftId: values.requestedShiftId,
        reason: values.reason,
      }, idempotencyKey);
      message.success('Gửi yêu cầu đổi ca thành công!');
      setShiftModalOpen(false);
      shiftForm.resetFields();
      loadData();
    } catch (err) {
      message.error(err.response?.data?.message || (typeof err.response?.data === 'string' ? err.response?.data : null) || 'Gửi yêu cầu đổi ca thất bại!');
    } finally {
      setSubmitting(false);
    }
  };

  // Submit Correction
  const handleCorrectionSubmit = async (values) => {
    setSubmitting(true);
    try {
      const idempotencyKey = typeof crypto !== 'undefined' && crypto.randomUUID 
        ? crypto.randomUUID() 
        : `corr_req_${Date.now()}_${Math.random()}`;
      await leaveApi.submitCorrection({
        attendanceId: values.attendanceId,
        requestedCheckIn: values.requestedCheckIn.format('YYYY-MM-DD HH:mm:ss'),
        requestedCheckOut: values.requestedCheckOut.format('YYYY-MM-DD HH:mm:ss'),
        reason: values.reason,
      }, idempotencyKey);
      message.success('Gửi đơn giải trình thành công!');
      setCorrectionModalOpen(false);
      correctionForm.resetFields();
      loadData();
    } catch (err) {
      message.error(err.response?.data?.message || (typeof err.response?.data === 'string' ? err.response?.data : null) || 'Gửi giải trình thất bại!');
    } finally {
      setSubmitting(false);
    }
  };

  const getStatusBadge = (status) => {
    if (status === 'APPROVED') {
      return (
        <Tooltip title="Đã phê duyệt">
          <span className="inline-flex items-center rounded-full bg-emerald-50 px-2 py-0.5 text-[10px] font-medium text-emerald-700">{getRequestStatusLabel(status)}</span>
        </Tooltip>
      );
    }
    if (status === 'REJECTED') {
      return (
        <Tooltip title="Bị từ chối">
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
          <h2 className="text-xl font-bold text-slate-800">Quản Lý Đơn Từ Cá Nhân</h2>
          <p className="text-xs text-slate-500 mt-1">
            Theo dõi và nộp đơn nghỉ phép, nghỉ không hưởng lương, làm thêm giờ, đổi ca và giải trình giờ công.
          </p>
        </div>

        <div className="flex flex-wrap gap-2">
          {canSubmitLeave && <button
            onClick={() => setLeaveModalOpen(true)}
            className="inline-flex items-center gap-2 px-3 py-2 bg-indigo-600 hover:bg-indigo-500 text-white rounded-xl text-xs font-semibold shadow-xs transition"
          >
            <Plus size={15} /> Tạo đơn nghỉ / OT
          </button>}
          {canSubmitShiftChange && <button
            onClick={() => setShiftModalOpen(true)}
            className="inline-flex items-center gap-2 px-3 py-2 bg-emerald-600 hover:bg-emerald-500 text-white rounded-xl text-xs font-semibold shadow-xs transition"
          >
            <Plus size={15} /> Đăng Ký / Đổi Ca Làm
          </button>}
          {canSubmitCorrection && <button
            onClick={() => setCorrectionModalOpen(true)}
            className="inline-flex items-center gap-2 px-3 py-2 bg-amber-600 hover:bg-amber-500 text-white rounded-xl text-xs font-semibold shadow-xs transition"
          >
            <Plus size={15} /> Giải Trình Sai Giờ
          </button>}
        </div>
      </div>

      {/* Main Tabs Card */}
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
              label: 'Nghỉ phép, nghỉ không lương & OT',
              children: (
                <div className="overflow-x-auto">
                  <table className="w-full text-left text-xs">
                    <thead>
                      <tr className="bg-slate-50 border-b border-slate-200 text-slate-600 uppercase tracking-wider text-[11px] font-semibold">
                        <th className="w-[15%] py-3 px-2 sm:px-3 whitespace-nowrap">Loại đơn</th>
                        <th className="w-[14%] py-3 px-2 sm:px-3 whitespace-nowrap">Từ ngày</th>
                        <th className="w-[14%] py-3 px-2 sm:px-3 whitespace-nowrap">Đến ngày</th>
                        <th className="w-[27%] py-3 px-2 sm:px-3 whitespace-nowrap">Lý do</th>
                        <th className="w-[12%] py-3 px-2 sm:px-3 text-center whitespace-nowrap">File đính kèm</th>
                        <th className="w-[8%] py-3 px-2 sm:px-3 text-center whitespace-nowrap">Trạng thái</th>
                        <th className="w-[10%] py-3 px-2 sm:px-3 text-right whitespace-nowrap">Ngày gửi</th>
                      </tr>
                    </thead>
                    <tbody className="divide-y divide-slate-100">
                      {loading && leaves.length === 0 ? (
                        <tr>
                          <td colSpan={7} className="py-6 text-center text-slate-400">
                            <span className="inline-flex items-center gap-2">
                              <RefreshCw size={14} className="animate-spin" /> Đang tải đơn của bạn...
                            </span>
                          </td>
                        </tr>
                      ) : leaves.length === 0 ? (
                        <tr>
                          <td colSpan={7} className="py-6 text-center text-slate-400">
                            {loadError ? 'Không tải được danh sách đơn. Vui lòng thử lại.' : 'Bạn chưa nộp đơn nghỉ hoặc làm thêm giờ nào.'}
                          </td>
                        </tr>
                      ) : (
                        leaves.map((l) => (
                          <tr key={l.id} className="hover:bg-slate-50/80 transition">
                            <td className="py-3 px-2 sm:px-3 whitespace-nowrap font-medium text-slate-800">
                              <span className="text-blue-600">{getLeaveRequestTypeLabel(l.type)}</span>
                            </td>
                            <td className="py-3 px-2 sm:px-3 whitespace-nowrap font-mono text-slate-700">{l.startDate}</td>
                            <td className="py-3 px-2 sm:px-3 whitespace-nowrap font-mono text-slate-700">{l.endDate}</td>
                            <td className="py-3 px-2 sm:px-3 min-w-0 text-slate-700 truncate max-w-[220px]" title={l.reason}>{l.reason}</td>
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
                            <td className="py-3 px-2 sm:px-3 text-center whitespace-nowrap">{getStatusBadge(l.status)}</td>
                            <td className="py-3 px-2 sm:px-3 text-slate-400 font-mono text-right whitespace-nowrap">
                              {l.createdAt ? l.createdAt.substring(0, 10) : '—'}
                            </td>
                          </tr>
                        ))
                      )}
                    </tbody>
                  </table>
                </div>
              ),
            },
            {
              key: 'shift_changes',
              label: 'Đơn Xin Đổi Ca',
              children: (
                <div className="overflow-x-auto">
                  <table className="w-full text-left text-xs">
                    <thead>
                      <tr className="bg-slate-50 border-b border-slate-200 text-slate-600 uppercase tracking-wider text-[11px] font-semibold">
                        <th className="w-[16%] py-3 px-2 sm:px-3 whitespace-nowrap">Ngày xin đổi</th>
                        <th className="w-[16%] py-3 px-2 sm:px-3 whitespace-nowrap">Ca hiện tại</th>
                        <th className="w-[18%] py-3 px-2 sm:px-3 whitespace-nowrap">Ca mong muốn</th>
                        <th className="w-[26%] py-3 px-2 sm:px-3 whitespace-nowrap">Lý do</th>
                        <th className="w-[8%] py-3 px-2 sm:px-3 text-center whitespace-nowrap">Trạng thái</th>
                        <th className="w-[16%] py-3 px-2 sm:px-3 text-right whitespace-nowrap">Phản hồi</th>
                      </tr>
                    </thead>
                    <tbody className="divide-y divide-slate-100">
                      {loading && shiftChanges.length === 0 ? (
                        <tr>
                          <td colSpan={6} className="py-6 text-center text-slate-400">
                            <span className="inline-flex items-center gap-2">
                              <RefreshCw size={14} className="animate-spin" /> Đang tải đơn đổi ca...
                            </span>
                          </td>
                        </tr>
                      ) : shiftChanges.length === 0 ? (
                        <tr>
                          <td colSpan={6} className="py-6 text-center text-slate-400">
                            {loadError ? 'Không tải được đơn đổi ca. Vui lòng thử lại.' : 'Không có đơn đổi ca nào.'}
                          </td>
                        </tr>
                      ) : (
                        shiftChanges.map((sc) => (
                          <tr key={sc.id} className="hover:bg-slate-50/80 transition">
                            <td className="py-3 px-2 sm:px-3 whitespace-nowrap font-medium text-slate-800 font-mono">{sc.targetDate}</td>
                            <td className="py-3 px-2 sm:px-3 whitespace-nowrap text-slate-600">{sc.currentShiftName || 'Mặc định'}</td>
                            <td className="py-3 px-2 sm:px-3 whitespace-nowrap font-medium text-indigo-600">
                              {sc.requestedShiftName}
                            </td>
                            <td className="py-3 px-2 sm:px-3 min-w-0 text-slate-700 truncate max-w-[200px]" title={sc.reason}>{sc.reason}</td>
                            <td className="py-3 px-2 sm:px-3 text-center whitespace-nowrap">{getStatusBadge(sc.status)}</td>
                            <td className="py-3 px-2 sm:px-3 text-right min-w-0 text-slate-500 max-w-[140px]" title={sc.rejectionReason || ''}>
                              {canAcceptShiftChange && Number(sc.targetUserId) === Number(user?.id) && !sc.peerAccepted && !['APPROVED', 'REJECTED'].includes(sc.status) ?
                                <button type="button" disabled={submitting} onClick={() => acceptShiftChange(sc.id)} className="rounded-lg border border-indigo-300 px-2 py-1 font-medium text-indigo-700 disabled:opacity-50">Đồng ý đổi ca</button> :
                                (sc.rejectionReason || '—')}
                            </td>
                          </tr>
                        ))
                      )}
                    </tbody>
                  </table>
                </div>
              ),
            },
            {
              key: 'corrections',
              label: 'Giải Trình Sai Giờ',
              children: (
                <div className="overflow-x-auto">
                  <table className="w-full text-left text-xs">
                    <thead>
                      <tr className="bg-slate-50 border-b border-slate-200 text-slate-600 uppercase tracking-wider text-[11px] font-semibold">
                        <th className="w-[22%] py-3 px-2 sm:px-3 whitespace-nowrap">Check-in đề xuất</th>
                        <th className="w-[22%] py-3 px-2 sm:px-3 whitespace-nowrap">Check-out đề xuất</th>
                        <th className="w-[31%] py-3 px-2 sm:px-3 whitespace-nowrap">Lý do giải trình</th>
                        <th className="w-[10%] py-3 px-2 sm:px-3 text-center whitespace-nowrap">Trạng thái</th>
                      </tr>
                    </thead>
                    <tbody className="divide-y divide-slate-100">
                      {loading && corrections.length === 0 ? (
                        <tr>
                          <td colSpan={4} className="py-6 text-center text-slate-400">
                            <span className="inline-flex items-center gap-2">
                              <RefreshCw size={14} className="animate-spin" /> Đang tải đơn giải trình...
                            </span>
                          </td>
                        </tr>
                      ) : corrections.length === 0 ? (
                        <tr>
                          <td colSpan={4} className="py-6 text-center text-slate-400">
                            {loadError ? 'Không tải được đơn giải trình. Vui lòng thử lại.' : 'Chưa có đơn giải trình nào.'}
                          </td>
                        </tr>
                      ) : (
                        corrections.map((c) => (
                          <tr key={c.id} className="hover:bg-slate-50/80 transition">
                            <td className="py-3 px-2 sm:px-3 whitespace-nowrap font-mono text-emerald-700">{c.requestedCheckIn}</td>
                            <td className="py-3 px-2 sm:px-3 whitespace-nowrap font-mono text-indigo-700">{c.requestedCheckOut}</td>
                            <td className="py-3 px-2 sm:px-3 min-w-0 text-slate-700 truncate max-w-[260px]" title={c.reason}>{c.reason}</td>
                            <td className="py-3 px-2 sm:px-3 text-center whitespace-nowrap">{getStatusBadge(c.status)}</td>
                          </tr>
                        ))
                      )}
                    </tbody>
                  </table>
                </div>
              ),
            },
          ].filter((item) => availableTabs.includes(item.key))}
        />
      </div>

      {/* Modal 1: Đơn nghỉ / OT */}
      <Modal
        title="Tạo đơn nghỉ / làm thêm giờ"
        open={leaveModalOpen}
        onCancel={() => setLeaveModalOpen(false)}
        footer={null}
        destroyOnHidden
      >
        <Form form={leaveForm} layout="vertical" onFinish={handleLeaveSubmit} className="mt-4">
          <Form.Item
            name="type"
            label="Loại đơn"
            initialValue="NGHI_PHEP"
            rules={[{ required: true, message: 'Vui lòng chọn loại đơn!' }]}
            extra="Nghỉ không hưởng lương chỉ được ghi nhận khi đơn được duyệt; những ngày này có thể ảnh hưởng đến lương và bảo hiểm."
          >
            <Select options={LEAVE_REQUEST_TYPE_OPTIONS} />
          </Form.Item>

          <Form.Item
            name="dateRange"
            label="Khoảng thời gian (Từ ngày - Đến ngày)"
            rules={[{ required: true, message: 'Vui lòng chọn thời gian!' }]}
          >
            <DatePicker.RangePicker className="w-full" format="YYYY-MM-DD" />
          </Form.Item>

          <Form.Item
            name="reason"
            label="Lý do chi tiết"
            rules={[{ required: true, message: 'Vui lòng nhập lý do!' }]}
          >
            <Input.TextArea rows={3} placeholder="Mô tả lý do nghỉ hoặc nội dung công việc OT..." />
          </Form.Item>

          <Form.Item name="file" label="Tài liệu / Ảnh đính kèm (nếu có)">
            <Upload maxCount={1} beforeUpload={() => false}>
              <button
                type="button"
                className="px-3 py-1.5 border border-slate-300 rounded-lg text-xs flex items-center gap-1.5 hover:bg-slate-50"
              >
                <Paperclip size={14} /> Chọn tệp tin
              </button>
            </Upload>
          </Form.Item>

          <div className="flex justify-end gap-2 pt-2">
            <button
              type="button"
              onClick={() => setLeaveModalOpen(false)}
              className="px-4 py-2 border border-slate-300 rounded-lg text-xs font-semibold text-slate-600 hover:bg-slate-50"
            >
              Hủy
            </button>
            <button
              type="submit"
              disabled={submitting}
              className="px-4 py-2 bg-indigo-600 hover:bg-indigo-500 rounded-lg text-xs font-semibold text-white disabled:opacity-50"
            >
              {submitting ? 'Đang gửi...' : 'Nộp đơn'}
            </button>
          </div>
        </Form>
      </Modal>

      {/* Modal 2: Đổi ca */}
      <Modal
        title="Tạo Yêu Cầu Xin Đổi Ca Làm Việc"
        open={shiftModalOpen}
        onCancel={() => setShiftModalOpen(false)}
        footer={null}
        destroyOnHidden
      >
        <Form form={shiftForm} layout="vertical" onFinish={handleShiftSubmit} className="mt-4">
          <Form.Item
            name="targetDate"
            label="Ngày muốn đổi / đăng ký ca làm"
            rules={[{ required: true, message: 'Vui lòng chọn ngày!' }]}
            extra="Nhân viên có thể gửi đăng ký ca cho ngày làm việc tới trước khi vào ca."
          >
            <DatePicker className="w-full" format="YYYY-MM-DD" onChange={async (date) => {
              shiftForm.setFieldValue('currentShiftId', undefined);
              setCurrentSchedules([]);
              if (!date) return;
              try {
                const day = date.format('YYYY-MM-DD');
                const schedules = await scheduleApi.getSchedules(day, day);
                setCurrentSchedules(Array.isArray(schedules)
                  ? schedules.filter((item) => String(item.userId) === String(user?.id)) : []);
              } catch {
                message.error('Không tải được ca đã phân công cho ngày này.');
              }
            }} />
          </Form.Item>

          <Form.Item
            name="currentShiftId"
            label="Ca hiện tại cần đổi"
            rules={[{ required: true, message: 'Vui lòng chọn ca hiện tại!' }]}
          >
            <Select placeholder="Chọn ca đã được phân công"
              options={currentSchedules.map((item) => ({ value: item.shiftId, label: item.shiftName }))} />
          </Form.Item>

          <Form.Item
            name="requestedShiftId"
            label="Ca làm việc mong muốn chuyển sang"
            rules={[{ required: true, message: 'Vui lòng chọn ca!' }]}
          >
            <Select placeholder="Chọn ca làm việc">
              {shifts.map((s) => (
                <Select.Option key={s.id} value={s.id}>
                  {s.shiftName} ({s.startTime} - {s.endTime})
                </Select.Option>
              ))}
            </Select>
          </Form.Item>

          <Form.Item
            name="reason"
            label="Lý do đổi ca"
            rules={[{ required: true, message: 'Vui lòng nhập lý do!' }]}
          >
            <Input.TextArea rows={3} placeholder="Ví dụ: Bận việc gia đình, đổi ca với đồng nghiệp..." />
          </Form.Item>

          <div className="flex justify-end gap-2 pt-2">
            <button
              type="button"
              onClick={() => setShiftModalOpen(false)}
              className="px-4 py-2 border border-slate-300 rounded-lg text-xs font-semibold text-slate-600 hover:bg-slate-50"
            >
              Hủy
            </button>
            <button
              type="submit"
              disabled={submitting}
              className="px-4 py-2 bg-indigo-600 hover:bg-indigo-500 rounded-lg text-xs font-semibold text-white disabled:opacity-50"
            >
              {submitting ? 'Đang gửi...' : 'Gửi yêu cầu'}
            </button>
          </div>
        </Form>
      </Modal>

      {/* Modal 3: Giải trình sai giờ */}
      <Modal
        title="Tạo Đơn Giải Trình Sai Giờ Chấm Công"
        open={correctionModalOpen}
        onCancel={() => setCorrectionModalOpen(false)}
        footer={null}
        destroyOnHidden
      >
        <Form form={correctionForm} layout="vertical" onFinish={handleCorrectionSubmit} className="mt-4">
          <Form.Item
            name="attendanceId"
            label="Buổi công cần giải trình"
            rules={[{ required: true, message: 'Vui lòng chọn buổi công!' }]}
            extra={attendanceHistory.length === 0 ? 'Chưa có lịch sử chấm công để chọn.' : 'Chọn buổi công trong lịch sử chấm công của bạn.'}
          >
            <Select
              placeholder="Chọn ngày công cần giải trình"
              showSearch
              optionFilterProp="label"
              options={attendanceHistory.map((h) => ({
                value: h.id,
                label: `${h.date || ''} — Vào: ${h.checkInTime || 'thiếu'} / Ra: ${h.checkOutTime || 'thiếu'}`,
              }))}
            />
          </Form.Item>

          <Form.Item
            name="requestedCheckIn"
            label="Thời gian Check-in đề xuất"
            rules={[{ required: true, message: 'Vui lòng chọn thời gian vào!' }]}
          >
            <DatePicker showTime className="w-full" format="YYYY-MM-DD HH:mm:ss" />
          </Form.Item>

          <Form.Item
            name="requestedCheckOut"
            label="Thời gian Check-out đề xuất"
            rules={[{ required: true, message: 'Vui lòng chọn thời gian ra!' }]}
          >
            <DatePicker showTime className="w-full" format="YYYY-MM-DD HH:mm:ss" />
          </Form.Item>

          <Form.Item
            name="reason"
            label="Lý do giải trình"
            rules={[{ required: true, message: 'Vui lòng nêu rõ lý do!' }]}
          >
            <Input.TextArea rows={3} placeholder="Ví dụ: Camera không nhận diện do thiếu sáng, quên bấm nút..." />
          </Form.Item>

          <div className="flex justify-end gap-2 pt-2">
            <button
              type="button"
              onClick={() => setCorrectionModalOpen(false)}
              className="px-4 py-2 border border-slate-300 rounded-lg text-xs font-semibold text-slate-600 hover:bg-slate-50"
            >
              Hủy
            </button>
            <button
              type="submit"
              disabled={submitting}
              className="px-4 py-2 bg-indigo-600 hover:bg-indigo-500 rounded-lg text-xs font-semibold text-white disabled:opacity-50"
            >
              {submitting ? 'Đang gửi...' : 'Gửi giải trình'}
            </button>
          </div>
        </Form>
      </Modal>
    </div>
  );
};

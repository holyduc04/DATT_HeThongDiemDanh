import React, { useState, useEffect, useCallback } from 'react';
import { leaveApi } from '../../api/leaveApi';
import { getErrorMessage } from '../../api/axiosClient';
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
import { Modal, Form, Input, Select, DatePicker, Upload, App, Tabs, Tooltip, Alert, Checkbox } from 'antd';
import dayjs from 'dayjs';
import { getLeavePayPolicyLabel, getRequestKindLabel, getRequestStatusLabel, getLeavePayTypeLabel } from '../../utils/displayLabels';
import { UI_MESSAGES } from '../../utils/uiMessages';
import { useAuth } from '../../context/AuthContext';

const formatCorrectionTime = (value) => {
  if (!value) return '—';
  const parsed = dayjs(value);
  return parsed.isValid() ? parsed.format('DD/MM/YYYY HH:mm') : String(value);
};

const formatShiftTime = (value) => (value ? String(value).slice(0, 5) : '--:--');

const parseShiftMinutes = (value) => {
  if (!value) return null;
  const parts = String(value).split(':');
  if (parts.length < 2) return null;
  const hours = Number(parts[0]);
  const minutes = Number(parts[1]);
  if (Number.isNaN(hours) || Number.isNaN(minutes)) return null;
  return hours * 60 + minutes;
};

const formatLeaveDayBreakdown = (leave) => {
  const parts = [];
  if (Number(leave?.paidAnnualDays) > 0) parts.push(`${leave.paidAnnualDays} ngày phép năm`);
  if (Number(leave?.paidPersonalDays) > 0) parts.push(`${leave.paidPersonalDays} ngày hưởng lương`);
  if (Number(leave?.socialInsuranceDays) > 0) parts.push(`${leave.socialInsuranceDays} ngày BHXH`);
  if (Number(leave?.unpaidDays) > 0) parts.push(`${leave.unpaidDays} ngày không lương`);
  return parts.join(' · ');
};

export const EmployeeLeaves = () => {
  const { message, modal } = App.useApp();
  const { user, hasPermission, hasAnyPermission } = useAuth();
  const canViewLeaves = hasAnyPermission(['leave:read_own', 'leave:submit', 'leave:submit_own']);
  const canSubmitLeave = hasAnyPermission(['leave:submit', 'leave:submit_own']);
  const canCancelLeave = hasPermission('leave:cancel_own');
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
  const [leaveTypes, setLeaveTypes] = useState([]);
  const [shifts, setShifts] = useState([]);
  const [currentSchedules, setCurrentSchedules] = useState([]);
  const [shiftChanges, setShiftChanges] = useState([]);
  const [corrections, setCorrections] = useState([]);
  const [attendanceHistory, setAttendanceHistory] = useState([]);
  const [loading, setLoading] = useState(false);
  const [loadError, setLoadError] = useState('');

  // Modals
  const [leaveModalOpen, setLeaveModalOpen] = useState(false);
  const [cancelLeaveItem, setCancelLeaveItem] = useState(null);
  const [cancelReason, setCancelReason] = useState('');
  const [otModalOpen, setOtModalOpen] = useState(false);
  const [shiftModalOpen, setShiftModalOpen] = useState(false);
  const [correctionModalOpen, setCorrectionModalOpen] = useState(false);
  const [submitting, setSubmitting] = useState(false);
  const [annualPreview, setAnnualPreview] = useState(null);
  const [annualBalance, setAnnualBalance] = useState(null);
  const [annualPreviewError, setAnnualPreviewError] = useState('');
  const [acceptUnpaidExcess, setAcceptUnpaidExcess] = useState(false);
  const [availablePeers, setAvailablePeers] = useState([]);
  const [peersLoading, setPeersLoading] = useState(false);
  const [peerRejectId, setPeerRejectId] = useState(null);
  const [peerRejectReason, setPeerRejectReason] = useState('');
  const [otShifts, setOtShifts] = useState([]);
  const [otShiftsLoading, setOtShiftsLoading] = useState(false);

  const acceptShiftChange = async (id) => {
    setSubmitting(true);
    try {
      await leaveApi.acceptShiftSwap(id);
      message.success('Đã xác nhận đổi ca.');
      await loadData();
    } catch (err) {
      message.error(getErrorMessage(err, 'Không thể xác nhận đổi ca.'));
    } finally {
      setSubmitting(false);
    }
  };

  const rejectShiftChange = async () => {
    if (!peerRejectReason.trim()) {
      message.warning('Vui lòng nhập lý do không nhận đổi ca.');
      return;
    }
    setSubmitting(true);
    try {
      await leaveApi.rejectShiftSwap(peerRejectId, peerRejectReason.trim());
      message.success('Đã phản hồi đề nghị đổi ca.');
      setPeerRejectId(null);
      setPeerRejectReason('');
      await loadData();
    } catch (err) {
      message.error(getErrorMessage(err, 'Không thể phản hồi đề nghị đổi ca.'));
    } finally {
      setSubmitting(false);
    }
  };

  const [leaveForm] = Form.useForm();
  const [otForm] = Form.useForm();
  const [shiftForm] = Form.useForm();
  const [correctionForm] = Form.useForm();
  const selectedLeaveDates = Form.useWatch('dateRange', leaveForm);
  const selectedLeaveTypeId = Form.useWatch('leaveTypeId', leaveForm);
  const selectedLeaveFile = Form.useWatch('file', leaveForm);
  const selectedOtDate = Form.useWatch('targetDate', otForm);
  const selectedShiftDate = Form.useWatch('targetDate', shiftForm);
  const selectedRequestedShift = Form.useWatch('requestedShiftId', shiftForm);

  const selectedLeaveType = leaveTypes.find((item) => Number(item.id) === Number(selectedLeaveTypeId)) || null;
  const unpaidLeaveType = leaveTypes.find((item) => item.typeCode === 'UNPAID_LEAVE' || item.isPaid === false) || null;
  const requestedWorkingDays = annualPreview?.requestedWorkingDays ?? 0;
  const exceedsMaxDays = Boolean(
    selectedLeaveType?.maxDaysAllowed != null && requestedWorkingDays > selectedLeaveType.maxDaysAllowed,
  );
  const needsUnpaidExcessConfirm = Boolean(
    selectedLeaveType?.deductAnnualLeave && (annualPreview?.unpaidDays ?? 0) > 0,
  );
  const hasUploadedLeaveFile = Array.isArray(selectedLeaveFile?.fileList)
    ? selectedLeaveFile.fileList.length > 0
    : Boolean(selectedLeaveFile?.file?.originFileObj);
  const missingRequiredAttachment = Boolean(selectedLeaveType?.requiresAttachment && !hasUploadedLeaveFile);

  useEffect(() => {
    otForm.setFieldValue('otShiftId', undefined);
    if (!otModalOpen || !selectedOtDate) {
      setOtShifts([]);
      setOtShiftsLoading(false);
      return;
    }
    let active = true;
    setOtShiftsLoading(true);
    const date = selectedOtDate.format('YYYY-MM-DD');
    leaveApi.getAvailableOvertimeShifts(date)
      .then((rows) => {
        if (active) setOtShifts(Array.isArray(rows) ? rows : []);
      })
      .catch((err) => {
        if (active) {
          setOtShifts([]);
          message.warning(getErrorMessage(err, UI_MESSAGES.leave.otShiftsLoadFailed));
        }
      })
      .finally(() => {
        if (active) setOtShiftsLoading(false);
      });
    return () => { active = false; };
  }, [otModalOpen, selectedOtDate, otForm, message]);

  useEffect(() => {
    shiftForm.setFieldValue('targetUserId', undefined);
    if (!shiftModalOpen || !selectedShiftDate || !selectedRequestedShift) {
      setAvailablePeers([]);
      return;
    }
    let active = true;
    setPeersLoading(true);
    leaveApi.getAvailablePeers(selectedShiftDate.format('YYYY-MM-DD'), selectedRequestedShift)
      .then((peers) => { if (active) setAvailablePeers(Array.isArray(peers) ? peers : []); })
      .catch(() => { if (active) { setAvailablePeers([]); message.warning('Không tải được đồng nghiệp phù hợp cho ca này.'); } })
      .finally(() => { if (active) setPeersLoading(false); });
    return () => { active = false; };
  }, [shiftModalOpen, selectedShiftDate, selectedRequestedShift, shiftForm, message]);

  useEffect(() => {
    setAcceptUnpaidExcess(false);
    if (!leaveModalOpen || !selectedLeaveDates?.[0] || !selectedLeaveDates?.[1]) {
      setAnnualPreview(null);
      setAnnualBalance(null);
      setAnnualPreviewError('');
      return;
    }
    let active = true;
    setAnnualPreview(null);
    setAnnualPreviewError('');
    const startDate = selectedLeaveDates[0].format('YYYY-MM-DD');
    const endDate = selectedLeaveDates[1].format('YYYY-MM-DD');
    Promise.all([
      leaveApi.previewAnnualLeave(startDate, endDate, selectedLeaveTypeId),
      leaveApi.getMyBalance(selectedLeaveDates[0].year()),
    ]).then(([preview, balance]) => {
      if (!active) return;
      setAnnualPreview(preview);
      setAnnualBalance(balance);
    }).catch(() => {
      if (active) setAnnualPreviewError('Không tính được số ngày nghỉ cho khoảng thời gian này. Vui lòng chọn lại hoặc thử lại sau.');
    });
    return () => { active = false; };
  }, [leaveModalOpen, selectedLeaveDates, selectedLeaveTypeId]);

  const loadData = useCallback(async () => {
    setLoading(true);
    setLoadError('');
    try {
      const [lRes, ltRes, sRes, scRes, cRes, hRes] = await Promise.allSettled([
        canViewLeaves ? leaveApi.getMyLeaves() : Promise.resolve([]),
        (canViewLeaves || canSubmitLeave) ? leaveApi.getActiveLeaveTypes() : Promise.resolve([]),
        canSubmitShiftChange ? shiftApi.getAllShifts() : Promise.resolve([]),
        canViewShiftChanges ? leaveApi.getMyShiftChanges() : Promise.resolve([]),
        canSubmitCorrection ? leaveApi.getMyCorrections() : Promise.resolve([]),
        canSubmitCorrection ? reportApi.getPersonalHistory() : Promise.resolve([]),
      ]);
      const value = (result) => result.status === 'fulfilled' ? result.value : [];
      setLeaves(Array.isArray(value(lRes)) ? value(lRes) : (value(lRes)?.records || []));
      setLeaveTypes(Array.isArray(value(ltRes)) ? value(ltRes) : (value(ltRes)?.records || []));
      setShifts(Array.isArray(value(sRes)) ? value(sRes) : (value(sRes)?.records || []));
      setShiftChanges(Array.isArray(value(scRes)) ? value(scRes) : (value(scRes)?.records || []));
      setCorrections(Array.isArray(value(cRes)) ? value(cRes) : (value(cRes)?.records || []));
      setAttendanceHistory(Array.isArray(value(hRes)) ? value(hRes) : (value(hRes)?.records || []));
      if ([lRes, sRes, scRes, cRes, hRes].some((result) => result.status === 'rejected')) {
        setLoadError('Một số dữ liệu chưa tải được. Vui lòng thử lại.');
      }
    } catch (err) {
      const msg = getErrorMessage(err, 'Không thể tải danh sách đơn từ.');
      setLoadError(msg);
      message.error(msg);
    } finally {
      setLoading(false);
    }
  }, [message, canViewLeaves, canSubmitLeave, canSubmitShiftChange, canViewShiftChanges, canSubmitCorrection]);

  useEffect(() => {
    loadData();
  }, [loadData]);

  const handleLeaveSubmit = async (values) => {
    const fileObj = Array.isArray(values.file?.fileList)
      ? values.file.fileList[0]?.originFileObj
      : values.file?.file?.originFileObj;
    if (selectedLeaveType?.requiresAttachment && !fileObj) {
      message.warning('Loại nghỉ phép này bắt buộc phải đính kèm tài liệu/minh chứng.');
      return;
    }
    if (exceedsMaxDays) {
      message.warning(`Loại nghỉ phép này chỉ cho phép tối đa ${selectedLeaveType.maxDaysAllowed} ngày làm việc.`);
      return;
    }
    if (needsUnpaidExcessConfirm && !acceptUnpaidExcess) {
      message.warning('Vui lòng xác nhận đồng ý phần ngày vượt quỹ phép năm được tính không hưởng lương.');
      return;
    }
    setSubmitting(true);
    try {
      await leaveApi.submitLeave({
        requestKind: 'LEAVE',
        leaveTypeId: values.leaveTypeId,
        startDate: values.dateRange[0].format('YYYY-MM-DD'),
        endDate: values.dateRange[1].format('YYYY-MM-DD'),
        reason: values.reason.trim(),
        ...(needsUnpaidExcessConfirm ? { acceptUnpaidExcess } : {}),
        ...(selectedLeaveType && !selectedLeaveType.isPaid ? { acceptUnpaidLeave: true } : {}),
      }, fileObj);
      message.success('Đã gửi đơn. Đơn đang chờ người có thẩm quyền xử lý.');
      setLeaveModalOpen(false);
      setAcceptUnpaidExcess(false);
      leaveForm.resetFields();
      loadData();
    } catch (err) {
      message.error(getErrorMessage(err, 'Không thể gửi đơn xin nghỉ.'));
    } finally {
      setSubmitting(false);
    }
  };

  const cancelLeave = async () => {
    if (!cancelLeaveItem) return;
    if (cancelLeaveItem.status === 'APPROVED' && !cancelReason.trim()) {
      message.warning('Đơn đã duyệt cần nêu lý do hủy.');
      return;
    }
    setSubmitting(true);
    try {
      await leaveApi.cancelOwnLeave(cancelLeaveItem.id, cancelReason.trim());
      message.success(cancelLeaveItem.status === 'APPROVED' ? 'Đã hủy đơn được duyệt và cập nhật công liên quan.' : 'Đã rút đơn đang chờ duyệt.');
      setCancelLeaveItem(null);
      setCancelReason('');
      await loadData();
    } catch (err) {
      const status = err?.response?.status;
      message.error([409, 423].includes(status)
        ? getErrorMessage(err, 'Kỳ công đã khóa hoặc đơn đã đổi trạng thái. Vui lòng tải lại danh sách.')
        : getErrorMessage(err, 'Không thể hủy đơn này.'));
    } finally {
      setSubmitting(false);
    }
  };

  const cancelShiftChangeRequest = (sc) => {
    modal.confirm({
      title: 'Thu hồi đơn đổi ca',
      content: `Bạn có chắc muốn thu hồi đơn đổi ca ngày ${sc.targetDate} không?`,
      okText: 'Thu hồi đơn',
      okType: 'danger',
      cancelText: 'Đóng',
      async onOk() {
        setSubmitting(true);
        try {
          await leaveApi.cancelShiftChange(sc.id);
          message.success('Đã thu hồi đơn đổi ca.');
          await loadData();
        } catch (err) {
          message.error(getErrorMessage(err, 'Không thể thu hồi đơn đổi ca này.'));
        } finally {
          setSubmitting(false);
        }
      },
    });
  };

  const cancelCorrectionRequest = (c) => {
    modal.confirm({
      title: 'Thu hồi đơn giải trình chấm công',
      content: 'Bạn có chắc muốn thu hồi đơn giải trình chấm công đang chờ duyệt này không?',
      okText: 'Thu hồi đơn',
      okType: 'danger',
      cancelText: 'Đóng',
      async onOk() {
        setSubmitting(true);
        try {
          await leaveApi.cancelCorrection(c.id);
          message.success('Đã thu hồi đơn giải trình chấm công.');
          await loadData();
        } catch (err) {
          message.error(getErrorMessage(err, 'Không thể thu hồi đơn giải trình này.'));
        } finally {
          setSubmitting(false);
        }
      },
    });
  };

  const confirmUnpaidLeave = (leave) => {
    const isAnnualExcess = leave.payPolicy === 'NGHI_PHEP';
    const action = isAnnualExcess ? leaveApi.acceptUnpaidExcess : leaveApi.acceptUnpaidLeave;
    modal.confirm({
      title: 'Xác nhận ngày nghỉ không hưởng lương',
      content: isAnnualExcess
        ? `Đơn có ${leave.unpaidDays} ngày vượt quỹ phép năm. Bạn đồng ý phần này được xét là nghỉ không hưởng lương?`
        : `Đơn có ${leave.unpaidDays} ngày nghỉ không hưởng lương. Bạn đồng ý phương án này?`,
      okText: 'Tôi đồng ý',
      cancelText: 'Để sau',
      async onOk() {
        try {
          await action(leave.id);
          message.success('Đã ghi nhận xác nhận của bạn. Đơn tiếp tục chờ xét duyệt.');
          await loadData();
        } catch (err) {
          message.error(getErrorMessage(err, 'Không thể xác nhận phương án nghỉ không hưởng lương.'));
          throw err;
        }
      },
    });
  };

  const handleOtSubmit = async (values) => {
    const selectedShift = otShifts.find((s) => String(s.id) === String(values.otShiftId));
    const shiftStartMinutes = parseShiftMinutes(selectedShift?.startTime);
    const shiftEndMinutes = parseShiftMinutes(selectedShift?.endTime);
    if (!selectedShift || shiftStartMinutes === null || shiftEndMinutes === null) {
      message.warning('Vui lòng chọn ca làm thêm hợp lệ.');
      return;
    }
    const date = values.targetDate.format('YYYY-MM-DD');
    const isOvernightShift = shiftEndMinutes <= shiftStartMinutes;
    const otEndDate = isOvernightShift ? values.targetDate.add(1, 'day').format('YYYY-MM-DD') : date;
    const startHm = formatShiftTime(selectedShift.startTime);
    const endHm = formatShiftTime(selectedShift.endTime);
    setSubmitting(true);
    try {
      await leaveApi.submitLeave({
        requestKind: 'OVERTIME',
        startDate: date,
        endDate: otEndDate,
        otShiftId: values.otShiftId,
        otStartAt: `${date}T${startHm}:00`,
        otEndAt: `${otEndDate}T${endHm}:00`,
        reason: values.reason.trim(),
      });
      message.success('Đã gửi đăng ký làm thêm giờ, đang chờ duyệt.');
      setOtModalOpen(false);
      otForm.resetFields();
      await loadData();
    } catch (err) {
      message.error(getErrorMessage(err, UI_MESSAGES.leave.otSubmitFailed));
    } finally {
      setSubmitting(false);
    }
  };



  // Submit Shift Change
  const handleShiftSubmit = async (values) => {
    if (values.currentShiftId === values.requestedShiftId && !values.targetUserId) {
      message.warning('Vui lòng chọn ca khác hoặc chọn đồng nghiệp cần đổi ca.');
      return;
    }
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
        ...(values.targetUserId ? { targetUserId: values.targetUserId } : {}),
        reason: values.reason,
      }, idempotencyKey);
      message.success('Gửi yêu cầu đổi ca thành công!');
      setShiftModalOpen(false);
      shiftForm.resetFields();
      loadData();
    } catch (err) {
      message.error(getErrorMessage(err, 'Không thể gửi yêu cầu đổi ca.'));
    } finally {
      setSubmitting(false);
    }
  };

  // Submit Correction
  const handleCorrectionSubmit = async (values) => {
    if (!values.requestedCheckOut.isAfter(values.requestedCheckIn)) {
      message.warning('Giờ ra đề xuất phải sau giờ vào đề xuất.');
      return;
    }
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
      message.error(getErrorMessage(err, 'Không thể gửi đơn giải trình công.'));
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
    if (status !== 'PENDING') {
      return <span className="inline-flex items-center rounded-full bg-slate-100 px-2 py-0.5 text-[10px] font-medium text-slate-600">{getRequestStatusLabel(status)}</span>;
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
            <Plus size={15} /> Xin nghỉ
          </button>}
          {canSubmitLeave && <button
            onClick={() => setOtModalOpen(true)}
            className="inline-flex items-center gap-2 px-3 py-2 bg-indigo-600 hover:bg-indigo-500 text-white rounded-xl text-xs font-semibold shadow-xs transition"
          >
            <Plus size={15} /> Đăng ký làm thêm
          </button>}
          {canSubmitShiftChange && <button
            onClick={() => setShiftModalOpen(true)}
            className="inline-flex items-center gap-2 px-3 py-2 bg-emerald-600 hover:bg-emerald-500 text-white rounded-xl text-xs font-semibold shadow-xs transition"
          >
            <Plus size={15} /> Đề nghị đổi ca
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
              label: 'Đơn xin nghỉ và làm thêm',
              children: (
                <div className="overflow-x-auto">
                  <table className="w-full text-left text-xs">
                    <thead>
                      <tr className="bg-slate-50 border-b border-slate-200 text-slate-600 uppercase tracking-wider text-[11px] font-semibold">
                        <th className="w-[15%] py-3 px-2 sm:px-3 whitespace-nowrap">Yêu cầu</th>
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
                              <span className="text-blue-600">{getRequestKindLabel(l.requestKind || (l.type === 'OT' ? 'OVERTIME' : 'LEAVE'))}</span>
                              {(l.requestKind !== 'OVERTIME' && l.type !== 'OT') && (
                                <div className="mt-1 text-slate-600">
                                  {l.leaveTypeName || getLeavePayPolicyLabel(l.payPolicy || l.type)}
                                </div>
                              )}
                              {l.requestKind === 'OVERTIME' && l.otStartAt && l.otEndAt && <div className="mt-1 text-slate-500">{dayjs(l.otStartAt).format('HH:mm')}–{dayjs(l.otEndAt).format('HH:mm')}</div>}
                              {formatLeaveDayBreakdown(l) && (
                                <Tooltip
                                  title={Array.isArray(l.days) && l.days.length > 0 ? (
                                    <div className="space-y-0.5 text-[11px]">
                                      {l.days.map((day) => (
                                        <div key={day.date}>
                                          {dayjs(day.date).format('DD/MM/YYYY')}: {getLeavePayTypeLabel(day.payType)}
                                        </div>
                                      ))}
                                    </div>
                                  ) : undefined}
                                >
                                  <div className="mt-1 text-[11px] text-slate-500 underline decoration-dotted cursor-help">
                                    {formatLeaveDayBreakdown(l)}
                                  </div>
                                </Tooltip>
                              )}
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
                            <td className="py-3 px-2 sm:px-3 text-center">
                              {getStatusBadge(l.status)}
                              {l.approvalTiers >= 2 && l.currentApprovalTier === 2 && l.status === 'PENDING' && (
                                <div className="mt-1">
                                  <span className="inline-flex items-center rounded-full border border-indigo-200 bg-indigo-50 px-2 py-0.5 text-[10px] font-medium text-indigo-700">
                                    Chờ duyệt cấp 2
                                  </span>
                                </div>
                              )}
                              {l.rejectionReason && <div className="mt-1 max-w-[180px] text-rose-700" title={l.rejectionReason}>{l.rejectionReason}</div>}
                            </td>
                            <td className="py-3 px-2 sm:px-3 text-slate-400 font-mono text-right whitespace-nowrap">
                              {l.createdAt ? l.createdAt.substring(0, 10) : '—'}
                               {canCancelLeave && ['PENDING', 'APPROVED'].includes(l.status) && <div><button type="button" disabled={submitting} onClick={() => { setCancelLeaveItem(l); setCancelReason(''); }} className="mt-1 font-sans text-xs text-rose-700 underline disabled:opacity-50">{l.status === 'APPROVED' ? 'Hủy đơn đã duyệt' : 'Rút đơn'}</button></div>}
                               {l.status === 'PENDING' && l.unpaidDays > 0 && ((l.payPolicy === 'NGHI_PHEP' && !l.acceptUnpaidExcess) || (l.payPolicy === 'NGHI_KHONG_LUONG' && !l.acceptUnpaidLeave)) && <div><button type="button" disabled={submitting} onClick={() => confirmUnpaidLeave(l)} className="mt-1 font-sans text-xs text-amber-700 underline disabled:opacity-50">Xác nhận phần không lương</button></div>}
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
                        <th className="w-[26%] py-3 px-2 sm:px-3 whitespace-nowrap">Lý do / đồng nghiệp</th>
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
                            <td className="py-3 px-2 sm:px-3 min-w-0 text-slate-700 max-w-[200px]">
                              <div className="truncate" title={sc.reason}>{sc.reason}</div>
                              {sc.targetUserId && <div className="mt-1 truncate text-slate-500" title={sc.targetUserName || ''}>
                                {sc.targetUserName || 'Đồng nghiệp được mời'}: {sc.peerAccepted ? 'Đã xác nhận' : 'Chưa xác nhận'}
                              </div>}
                            </td>
                            <td className="py-3 px-2 sm:px-3 text-center whitespace-nowrap">{getStatusBadge(sc.status)}</td>
                            <td className="py-3 px-2 sm:px-3 text-right min-w-0 text-slate-500 max-w-[160px]" title={sc.rejectionReason || ''}>
                              <div className="flex flex-wrap justify-end items-center gap-1.5">
                                {canAcceptShiftChange && Number(sc.targetUserId) === Number(user?.id) && !sc.peerAccepted && sc.status === 'PENDING' && (
                                  <>
                                    <button type="button" disabled={submitting} onClick={() => acceptShiftChange(sc.id)} className="rounded-lg border border-indigo-300 px-2 py-1 font-medium text-indigo-700 disabled:opacity-50">Đồng ý</button>
                                    <button type="button" disabled={submitting} onClick={() => setPeerRejectId(sc.id)} className="rounded-lg border border-rose-300 px-2 py-1 font-medium text-rose-700 disabled:opacity-50">Từ chối</button>
                                  </>
                                )}
                                {canSubmitShiftChange && Number(sc.userId) === Number(user?.id) && sc.status === 'PENDING' && (
                                  <button type="button" disabled={submitting} onClick={() => cancelShiftChangeRequest(sc)} className="rounded-lg border border-rose-300 px-2 py-1 font-medium text-rose-700 hover:bg-rose-50 disabled:opacity-50">Thu hồi</button>
                                )}
                                {!((canAcceptShiftChange && Number(sc.targetUserId) === Number(user?.id) && !sc.peerAccepted && sc.status === 'PENDING')
                                  || (canSubmitShiftChange && Number(sc.userId) === Number(user?.id) && sc.status === 'PENDING')) && (
                                  <span>{sc.rejectionReason || (sc.targetUserId && !sc.peerAccepted && sc.status === 'PENDING' ? 'Chờ đồng nghiệp xác nhận' : '—')}</span>
                                )}
                              </div>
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
                        <th className="w-[20%] py-3 px-2 sm:px-3 whitespace-nowrap">Check-in đề xuất</th>
                        <th className="w-[20%] py-3 px-2 sm:px-3 whitespace-nowrap">Check-out đề xuất</th>
                        <th className="w-[30%] py-3 px-2 sm:px-3 whitespace-nowrap">Lý do giải trình</th>
                        <th className="w-[15%] py-3 px-2 sm:px-3 text-center whitespace-nowrap">Trạng thái</th>
                        <th className="w-[15%] py-3 px-2 sm:px-3 text-right whitespace-nowrap">Thao tác</th>
                      </tr>
                    </thead>
                    <tbody className="divide-y divide-slate-100">
                      {loading && corrections.length === 0 ? (
                        <tr>
                          <td colSpan={5} className="py-6 text-center text-slate-400">
                            <span className="inline-flex items-center gap-2">
                              <RefreshCw size={14} className="animate-spin" /> Đang tải đơn giải trình...
                            </span>
                          </td>
                        </tr>
                      ) : corrections.length === 0 ? (
                        <tr>
                          <td colSpan={5} className="py-6 text-center text-slate-400">
                            {loadError ? 'Không tải được đơn giải trình. Vui lòng thử lại.' : 'Chưa có đơn giải trình nào.'}
                          </td>
                        </tr>
                      ) : (
                        corrections.map((c) => (
                          <tr key={c.id} className="hover:bg-slate-50/80 transition">
                            <td className="py-3 px-2 sm:px-3 whitespace-nowrap font-mono text-emerald-700">{formatCorrectionTime(c.requestedCheckInTime)}</td>
                            <td className="py-3 px-2 sm:px-3 whitespace-nowrap font-mono text-indigo-700">{formatCorrectionTime(c.requestedCheckOutTime)}</td>
                            <td className="py-3 px-2 sm:px-3 min-w-0 text-slate-700 truncate max-w-[260px]" title={c.reason}>{c.reason}</td>
                            <td className="py-3 px-2 sm:px-3 text-center">{getStatusBadge(c.status)}
                              {c.rejectionReason && <div className="mt-1 max-w-[180px] text-rose-700" title={c.rejectionReason}>{c.rejectionReason}</div>}
                            </td>
                            <td className="py-3 px-2 sm:px-3 text-right whitespace-nowrap">
                              {canSubmitCorrection && c.status === 'PENDING' ? (
                                <button type="button" disabled={submitting} onClick={() => cancelCorrectionRequest(c)} className="rounded-lg border border-rose-300 px-2 py-1 font-medium text-rose-700 hover:bg-rose-50 disabled:opacity-50">Thu hồi</button>
                              ) : (
                                <span className="text-slate-400">—</span>
                              )}
                            </td>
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

      {/* Đơn xin nghỉ */}
      <Modal
        title="Gửi đơn xin nghỉ"
        open={leaveModalOpen}
        onCancel={() => { setLeaveModalOpen(false); setAcceptUnpaidExcess(false); }}
        footer={null}
        width={600}
        destroyOnHidden
      >
        <Form form={leaveForm} layout="vertical" onFinish={handleLeaveSubmit} className="mt-4">
          <Form.Item
            name="leaveTypeId"
            label="Loại nghỉ phép"
            rules={[{ required: true, message: 'Vui lòng chọn loại nghỉ phép!' }]}
          >
            <Select
              placeholder="Chọn loại nghỉ phép theo chính sách"
              optionLabelProp="label"
              showSearch
              optionFilterProp="label"
              options={leaveTypes.map((item) => ({
                value: item.id,
                label: item.typeName,
                item,
              }))}
              optionRender={(option) => {
                const t = option.data.item;
                return (
                  <div className="flex flex-wrap items-center justify-between gap-2 py-0.5">
                    <span className="font-medium text-slate-800">{t.typeName}</span>
                    <div className="flex flex-wrap items-center gap-1">
                      <span className={`rounded px-1.5 py-0.5 text-[10px] font-medium ${t.isPaid ? 'bg-emerald-50 text-emerald-700' : 'bg-slate-100 text-slate-600'}`}>
                        {t.isPaid ? `${Number(t.salaryRate ?? 100)}% lương` : 'Không lương'}
                      </span>
                      {t.deductAnnualLeave && (
                        <span className="rounded bg-sky-50 px-1.5 py-0.5 text-[10px] font-medium text-sky-700">Trừ phép năm</span>
                      )}
                      {t.requiresAttachment && (
                        <span className="rounded bg-amber-50 px-1.5 py-0.5 text-[10px] font-medium text-amber-700">Cần minh chứng</span>
                      )}
                      {(t.approvalTiers ?? 1) >= 2 && (
                        <span className="rounded bg-indigo-50 px-1.5 py-0.5 text-[10px] font-medium text-indigo-700">{t.approvalTiers} cấp duyệt</span>
                      )}
                    </div>
                  </div>
                );
              }}
            />
          </Form.Item>

          {selectedLeaveType && (
            <div className="mb-4 flex flex-wrap items-center gap-x-3 gap-y-1.5 rounded-xl border border-slate-200 bg-slate-50 px-3 py-2 text-xs text-slate-600">
              <span>
                Hưởng lương:{' '}
                <strong className="text-slate-800">
                  {selectedLeaveType.isPaid ? `${Number(selectedLeaveType.salaryRate ?? 100)}%` : 'Không hưởng lương (0%)'}
                </strong>
              </span>
              <span>·</span>
              <span>
                Trừ phép năm: <strong className="text-slate-800">{selectedLeaveType.deductAnnualLeave ? 'Có' : 'Không'}</strong>
              </span>
              {selectedLeaveType.maxDaysAllowed != null && (
                <>
                  <span>·</span>
                  <span>
                    Tối đa: <strong className="text-slate-800">{selectedLeaveType.maxDaysAllowed} ngày làm việc</strong>
                  </span>
                </>
              )}
              <span>·</span>
              <span>
                Phê duyệt: <strong className="text-slate-800">{selectedLeaveType.approvalTiers || 1} cấp</strong>
              </span>
            </div>
          )}

          <Form.Item
            name="dateRange"
            label="Khoảng thời gian (Từ ngày - Đến ngày)"
            rules={[{ required: true, message: 'Vui lòng chọn thời gian!' }]}
          >
            <DatePicker.RangePicker className="w-full" format="YYYY-MM-DD" />
          </Form.Item>

          {selectedLeaveDates?.[0] && selectedLeaveDates?.[1] && (
            <div className="mb-4 space-y-2.5" aria-live="polite">
              {annualPreviewError ? (
                <Alert type="info" showIcon message={annualPreviewError} />
              ) : annualPreview ? (
                <>
                  {exceedsMaxDays && (
                    <Alert
                      type="error"
                      showIcon
                      message={`Số ngày làm việc đã chọn (${requestedWorkingDays} ngày) vượt giới hạn tối đa ${selectedLeaveType.maxDaysAllowed} ngày của loại "${selectedLeaveType.typeName}". Vui lòng chọn lại khoảng thời gian.`}
                    />
                  )}

                  {!exceedsMaxDays && needsUnpaidExcessConfirm ? (
                    <div className="space-y-2.5 rounded-xl border border-amber-200 bg-amber-50/70 p-3 text-xs text-amber-950">
                      <div className="font-medium">
                        Chọn {annualPreview.requestedWorkingDays} ngày làm việc · Quỹ phép năm còn{' '}
                        <strong>{annualBalance?.availableDays ?? 0}</strong> ngày ({annualBalance?.year ?? selectedLeaveDates[0].year()}) →{' '}
                        <span className="text-emerald-700 font-semibold">{annualPreview.paidAnnualDays} ngày phép năm</span>,{' '}
                        <span className="text-amber-800 font-semibold">{annualPreview.unpaidDays} ngày vượt quỹ không lương</span>.
                      </div>
                      {Array.isArray(annualPreview.days) && annualPreview.days.length > 0 && (
                        <div className="flex flex-wrap gap-1.5">
                          {annualPreview.days.map((day) => {
                            const isPaidAnnual = day.payType === 'PAID_ANNUAL';
                            return (
                              <span
                                key={day.date}
                                className={`inline-flex items-center gap-1 rounded-full border px-2 py-0.5 text-[11px] font-medium ${
                                  isPaidAnnual
                                    ? 'border-emerald-200 bg-emerald-50 text-emerald-700'
                                    : 'border-amber-300 bg-amber-100/80 text-amber-800'
                                }`}
                              >
                                <span>{dayjs(day.date).format('DD/MM')}</span>
                                <span>—</span>
                                <span>{isPaidAnnual ? 'Phép năm 100%' : 'Không lương 0%'}</span>
                              </span>
                            );
                          })}
                        </div>
                      )}
                      {(annualBalance?.availableDays ?? 0) <= 0 && unpaidLeaveType && (
                        <div className="flex flex-wrap items-center justify-between gap-2 rounded-lg border border-amber-200 bg-white/80 px-2.5 py-2">
                          <span className="text-slate-600">Quỹ phép năm đã hết. Bạn có thể chuyển nhanh loại đơn:</span>
                          <button
                            type="button"
                            onClick={() => leaveForm.setFieldValue('leaveTypeId', unpaidLeaveType.id)}
                            className="rounded-lg border border-indigo-200 bg-indigo-50 px-2.5 py-1 text-[11px] font-semibold text-indigo-700 hover:bg-indigo-100 transition"
                          >
                            Chuyển sang Nghỉ việc riêng không hưởng lương
                          </button>
                        </div>
                      )}
                      <Checkbox
                        checked={acceptUnpaidExcess}
                        onChange={(event) => setAcceptUnpaidExcess(event.target.checked)}
                      >
                        <span className="text-xs font-medium text-amber-950">
                          Tôi đồng ý {annualPreview.unpaidDays} ngày vượt quỹ phép năm được tính là nghỉ không hưởng lương
                        </span>
                      </Checkbox>
                    </div>
                  ) : !exceedsMaxDays && (
                    <Alert
                      type="info"
                      showIcon
                      message={
                        <span>
                          Tổng <strong>{annualPreview.requestedWorkingDays}</strong> ngày làm việc
                          {selectedLeaveType?.deductAnnualLeave && (
                            <> · Quỹ phép năm còn <strong>{annualBalance?.availableDays ?? '—'}</strong> ngày ({annualBalance?.year ?? selectedLeaveDates[0].year()})</>
                          )}
                          {formatLeaveDayBreakdown(annualPreview) ? ` · Dự kiến: ${formatLeaveDayBreakdown(annualPreview)}` : ''}.
                        </span>
                      }
                    />
                  )}

                  {!exceedsMaxDays && !needsUnpaidExcessConfirm && Array.isArray(annualPreview.days) && annualPreview.days.length > 0 && (
                    <div className="flex flex-wrap gap-1.5">
                      {annualPreview.days.map((day) => (
                        <span
                          key={day.date}
                          className={`inline-flex items-center gap-1 rounded-full border px-2 py-0.5 text-[11px] font-medium ${
                            day.payType === 'UNPAID'
                              ? 'border-amber-200 bg-amber-50 text-amber-800'
                              : day.payType === 'SOCIAL_INSURANCE'
                                ? 'border-indigo-200 bg-indigo-50 text-indigo-700'
                                : 'border-emerald-200 bg-emerald-50 text-emerald-700'
                          }`}
                        >
                          <span>{dayjs(day.date).format('DD/MM')}</span>
                          <span>—</span>
                          <span>{getLeavePayTypeLabel(day.payType)}</span>
                        </span>
                      ))}
                    </div>
                  )}
                </>
              ) : (
                <p className="text-xs text-slate-500">Đang tính số ngày nghỉ theo chính sách...</p>
              )}
            </div>
          )}

          <Form.Item
            name="reason"
            label="Lý do xin nghỉ"
            rules={[{ required: true, whitespace: true, message: 'Vui lòng nhập lý do!' }]}
          >
            <Input.TextArea rows={3} maxLength={500} showCount placeholder="Mô tả lý do xin nghỉ..." />
          </Form.Item>

          <Form.Item
            name="file"
            label={selectedLeaveType?.requiresAttachment ? 'Tài liệu / Ảnh đính kèm' : 'Tài liệu / Ảnh đính kèm (nếu có)'}
            required={Boolean(selectedLeaveType?.requiresAttachment)}
            rules={selectedLeaveType?.requiresAttachment ? [{
              validator: (_, value) => (Array.isArray(value?.fileList) ? value.fileList.length > 0 : Boolean(value?.file?.originFileObj))
                ? Promise.resolve()
                : Promise.reject(new Error('Bắt buộc đính kèm minh chứng theo chính sách loại nghỉ này!')),
            }] : []}
            extra={selectedLeaveType?.requiresAttachment
              ? <span className="text-xs text-amber-700">Bắt buộc đính kèm minh chứng theo chính sách loại nghỉ này.</span>
              : undefined}
          >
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
              onClick={() => { setLeaveModalOpen(false); setAcceptUnpaidExcess(false); }}
              className="px-4 py-2 border border-slate-300 rounded-lg text-xs font-semibold text-slate-600 hover:bg-slate-50"
            >
              Hủy
            </button>
            <button
              type="submit"
              disabled={submitting || exceedsMaxDays || (needsUnpaidExcessConfirm && !acceptUnpaidExcess) || missingRequiredAttachment}
              className="px-4 py-2 bg-indigo-600 hover:bg-indigo-500 rounded-lg text-xs font-semibold text-white disabled:opacity-50"
            >
              {submitting ? 'Đang gửi...' : 'Nộp đơn'}
            </button>
          </div>
        </Form>
      </Modal>

      <Modal title={cancelLeaveItem?.status === 'APPROVED' ? 'Hủy đơn đã duyệt' : 'Rút đơn đang chờ'} open={cancelLeaveItem !== null} onCancel={() => { if (!submitting) { setCancelLeaveItem(null); setCancelReason(''); } }} onOk={cancelLeave} okText="Xác nhận hủy" okButtonProps={{ danger: true, loading: submitting, disabled: cancelLeaveItem?.status === 'APPROVED' && !cancelReason.trim() }} destroyOnHidden>
        <p className="mb-3 text-sm text-slate-600">{cancelLeaveItem?.status === 'APPROVED' ? 'Việc hủy đơn được duyệt sẽ cập nhật ngày công liên quan nếu kỳ công còn mở.' : 'Đơn đang chờ xử lý sẽ được rút khỏi danh sách xét duyệt.'}</p>
        <label htmlFor="leave-cancel-reason" className="mb-2 block text-sm font-medium text-slate-700">Lý do hủy {cancelLeaveItem?.status === 'APPROVED' ? '(bắt buộc)' : '(nếu có)'}</label>
        <Input.TextArea id="leave-cancel-reason" rows={3} maxLength={500} showCount value={cancelReason} onChange={(event) => setCancelReason(event.target.value)} />
      </Modal>

      <Modal title="Đăng ký làm thêm giờ" open={otModalOpen} onCancel={() => setOtModalOpen(false)} footer={null} destroyOnHidden>
        <Form form={otForm} layout="vertical" onFinish={handleOtSubmit} className="mt-4">
          <Form.Item name="targetDate" label="Ngày làm thêm" rules={[{ required: true, message: 'Chọn ngày làm thêm' }]}>
            <DatePicker className="w-full" format="YYYY-MM-DD" />
          </Form.Item>
          <Form.Item name="otShiftId" label="Ca làm thêm" rules={[{ required: true, message: 'Chọn ca làm thêm' }]}>
            <Select
              loading={otShiftsLoading}
              placeholder={selectedOtDate ? 'Chọn ca làm thêm' : 'Chọn ngày trước'}
              options={otShifts.map((item) => ({
                value: item.id,
                label: `${item.shiftName} (${formatShiftTime(item.startTime)} – ${formatShiftTime(item.endTime)})`,
              }))}
            />
          </Form.Item>
          {selectedOtDate && !otShiftsLoading && otShifts.length === 0 && (
            <Alert type="warning" showIcon className="mb-4" message={UI_MESSAGES.leave.otShiftsEmpty} />
          )}
          <Form.Item name="reason" label="Nội dung công việc làm thêm" rules={[{ required: true, whitespace: true, message: 'Nhập nội dung công việc làm thêm' }]}>
            <Input.TextArea rows={3} maxLength={1000} />
          </Form.Item>
          <div className="flex justify-end gap-2">
            <button type="button" onClick={() => setOtModalOpen(false)} className="rounded-lg border border-slate-300 px-4 py-2 text-xs font-semibold">Hủy</button>
            {otShifts.length > 0 && <button type="submit" disabled={submitting} className="rounded-lg bg-indigo-600 px-4 py-2 text-xs font-semibold text-white disabled:opacity-50">Gửi đăng ký</button>}
          </div>
        </Form>
      </Modal>


      {/* Modal 2: Đổi ca */}
      <Modal
        title="Đề nghị đổi ca làm việc"
        open={shiftModalOpen}
        onCancel={() => setShiftModalOpen(false)}
        footer={null}
        destroyOnHidden
      >
        <Form form={shiftForm} layout="vertical" onFinish={handleShiftSubmit} className="mt-4">
          <Form.Item
            name="targetDate"
            label="Ngày muốn đổi ca"
            rules={[{ required: true, message: 'Vui lòng chọn ngày!' }]}
            extra="Chọn ngày đã có ca được phân công để đề nghị đổi."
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
              } catch (err) {
                message.error(getErrorMessage(err, 'Không tải được ca đã phân công cho ngày này.'));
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

          <Form.Item name="targetUserId" label="Đồng nghiệp đổi ca (nếu có)" extra="Chỉ hiện đồng nghiệp cùng phòng ban có ca phù hợp. Người được mời cần xác nhận trước khi quản lý duyệt.">
            <Select allowClear showSearch optionFilterProp="label" loading={peersLoading} placeholder="Không chọn nếu chỉ đề nghị đổi ca của mình" options={availablePeers.map((peer) => ({ value: peer.id, label: peer.fullName }))} />
          </Form.Item>

          <Form.Item
            name="reason"
            label="Lý do đổi ca"
            rules={[{ required: true, whitespace: true, message: 'Vui lòng nhập lý do!' }]}
          >
            <Input.TextArea rows={3} maxLength={500} placeholder="Ví dụ: Bận việc gia đình, đổi ca với đồng nghiệp..." />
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

      <Modal title="Từ chối đề nghị đổi ca" open={peerRejectId != null} onCancel={() => { setPeerRejectId(null); setPeerRejectReason(''); }} onOk={rejectShiftChange} okText="Gửi phản hồi" okButtonProps={{ disabled: submitting }} destroyOnHidden>
        <label className="mb-2 block text-sm font-medium" htmlFor="peer-reject-reason">Lý do từ chối</label>
        <Input.TextArea id="peer-reject-reason" rows={3} value={peerRejectReason} onChange={(event) => setPeerRejectReason(event.target.value)} maxLength={1000} />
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
            rules={[{ required: true, whitespace: true, message: 'Vui lòng nêu rõ lý do!' }]}
          >
            <Input.TextArea rows={3} maxLength={500} placeholder="Ví dụ: Camera không nhận diện do thiếu sáng, quên bấm nút..." />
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

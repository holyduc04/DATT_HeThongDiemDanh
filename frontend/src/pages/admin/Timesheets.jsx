import React, { useCallback, useEffect, useMemo, useState } from 'react';
import { App as AntdApp, Checkbox, DatePicker, Input, Modal, Popconfirm, Select, Tooltip } from 'antd';
import dayjs from 'dayjs';
import { CalendarClock, ClipboardCheck, Eye, RefreshCw, RotateCcw } from 'lucide-react';
import { timesheetApi } from '../../api/timesheetApi';
import { attendanceApi } from '../../api/attendanceApi';
import { organizationApi } from '../../api/organizationApi';
import { getErrorMessage, UI_MESSAGES } from '../../api/axiosClient';
import { useAuth } from '../../context/AuthContext';
import {
  getTimesheetConfirmStatusLabel,
  getTimesheetShiftStatusLabel,
  getTimesheetShiftTypeLabel,
  getTimesheetStatusLabel,
} from '../../utils/displayLabels';

const currentDate = new Date();
const months = Array.from({ length: 12 }, (_, index) => ({ value: index + 1, label: `Tháng ${index + 1}` }));
const years = Array.from({ length: 5 }, (_, index) => currentDate.getFullYear() - 2 + index);
const formatLocalDate = (value) => {
  if (!value) return 'Chưa bắt đầu kỳ';
  const [year, month, day] = value.split('-');
  return `${day}/${month}/${year}`;
};

const formatHours = (value) => {
  const num = Number(value) || 0;
  return Number(num.toFixed(2));
};

const formatDateTime = (value) => {
  if (!value) return '';
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return '';
  const pad = (num) => String(num).padStart(2, '0');
  return `${pad(date.getDate())}/${pad(date.getMonth() + 1)}/${date.getFullYear()} ${pad(date.getHours())}:${pad(date.getMinutes())}`;
};

const CONFIRM_STATUS_STYLES = {
  CONFIRMED: {
    pill: 'bg-emerald-50/90 text-emerald-700',
    dot: 'bg-emerald-500',
  },
  PENDING: {
    pill: 'bg-amber-50/90 text-amber-700',
    dot: 'bg-amber-400',
  },
  REJECTED: {
    pill: 'bg-rose-50/90 text-rose-700',
    dot: 'bg-rose-500',
  },
};

const ANOMALY_SHIFT_STATUSES = new Set(['ABSENT', 'UNRESOLVED', 'UNMATCHED', 'CONFLICT']);

const PROXY_CONFIRM_PRESETS = [
  'Phòng ban chưa có trưởng phòng',
  'Xác nhận thay do trưởng phòng vắng mặt',
  'HR đối soát công khối Ban Giám đốc',
];

const SHIFT_TYPE_BADGES = {
  MAIN: 'bg-slate-100 text-slate-600',
  OVERTIME: 'bg-indigo-50 text-indigo-700',
  UNMATCHED: 'bg-rose-50 text-rose-700',
};

const SHIFT_STATUS_BADGES = {
  RECORDED: 'bg-emerald-50 text-emerald-700',
  APPROVED_LEAVE: 'bg-sky-50 text-sky-700',
  ABSENT: 'bg-rose-50 text-rose-700',
  UNMATCHED: 'bg-rose-50 text-rose-700',
  CONFLICT: 'bg-rose-50 text-rose-700',
  UNRESOLVED: 'bg-amber-50 text-amber-700',
  APPROVED_NOT_RECORDED: 'bg-violet-50 text-violet-700',
};

const resolveShiftNoteText = (shift, shiftIndex, lineNotes, allShifts) => {
  const notes = [];
  if (shift?.note) notes.push(shift.note);
  if (shiftIndex === 0 && Array.isArray(lineNotes) && lineNotes.length > 0) {
    const hasOtShift = allShifts.some((item) => item?.shiftType === 'OVERTIME');
    const coveredNotes = new Set(allShifts.map((item) => item?.note).filter(Boolean));
    lineNotes.forEach((dayNote) => {
      if (!dayNote) return;
      if (hasOtShift && dayNote === 'Có đơn OT') return;
      if (coveredNotes.has(dayNote)) return;
      notes.push(dayNote);
    });
  }
  return notes.join(' • ');
};

const buildMergedDraftRows = (dayLines) => {
  const rows = [];
  let cursor = 0;
  while (cursor < dayLines.length) {
    const currentUserId = dayLines[cursor].userId;
    let groupEnd = cursor;
    let employeeRowSpan = 0;
    while (groupEnd < dayLines.length && dayLines[groupEnd].userId === currentUserId) {
      const shiftCount = Array.isArray(dayLines[groupEnd].shifts) && dayLines[groupEnd].shifts.length > 0
        ? dayLines[groupEnd].shifts.length
        : 1;
      employeeRowSpan += shiftCount;
      groupEnd += 1;
    }

    for (let dayIdx = cursor; dayIdx < groupEnd; dayIdx += 1) {
      const line = dayLines[dayIdx];
      const dayShifts = Array.isArray(line.shifts) && line.shifts.length > 0 ? line.shifts : [null];
      const isLastDayOfEmployee = dayIdx === groupEnd - 1;

      dayShifts.forEach((shift, shiftIdx) => {
        rows.push({
          key: `${line.userId}-${line.workDate}-${shift?.shiftType || 'EMPTY'}-${shift?.shiftId || shiftIdx}`,
          line,
          shift,
          shiftIdx,
          allShifts: dayShifts,
          isFirstOfEmployee: dayIdx === cursor && shiftIdx === 0,
          employeeRowSpan,
          isFirstOfDay: shiftIdx === 0,
          dayRowSpan: dayShifts.length,
          isLastOfDay: shiftIdx === dayShifts.length - 1,
          isLastOfEmployee: isLastDayOfEmployee && shiftIdx === dayShifts.length - 1,
        });
      });
    }
    cursor = groupEnd;
  }
  return rows;
};

export const Timesheets = () => {
  const { message } = AntdApp.useApp();
  const { user, hasPermission, hasAnyPermission } = useAuth();
  const canConfirm = hasPermission('timesheet:confirm_dept');
  const canReject = hasPermission('timesheet:reject_dept');
  const canLock = hasPermission('timesheet:lock_company');
  const canUnlock = hasPermission('timesheet:unlock');
  const canManualResolve = hasAnyPermission(['attendance:manual_checkout', 'timesheet:confirm_dept', 'timesheet:lock_company']);
  const canApproveRemote = hasPermission('attendance:approve_remote');
  const canReadLines = hasAnyPermission(['timesheet:read_locked', 'timesheet:confirm_dept', 'timesheet:reject_dept', 'timesheet:lock_company', 'timesheet:unlock']);
  const [month, setMonth] = useState(currentDate.getMonth() + 1);
  const [year, setYear] = useState(currentDate.getFullYear());
  const [period, setPeriod] = useState(null);
  const [confirmations, setConfirmations] = useState([]);
  const [lines, setLines] = useState([]);
  const [departments, setDepartments] = useState([]);
  const [branches, setBranches] = useState([]);
  const [confirmBranchFilter, setConfirmBranchFilter] = useState(null);
  const [confirmStatusFilter, setConfirmStatusFilter] = useState('ALL');
  const [loading, setLoading] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const [rejectedDepartment, setRejectedDepartment] = useState(null);
  const [rejectionReason, setRejectionReason] = useState('');
  const [draftDepartment, setDraftDepartment] = useState(null);
  const [draft, setDraft] = useState(null);
  const [draftLoading, setDraftLoading] = useState(false);
  const [confirmNote, setConfirmNote] = useState('');
  const [draftEmployeeFilter, setDraftEmployeeFilter] = useState(null);
  const [draftDateFilter, setDraftDateFilter] = useState(null);
  const [hideEmptyDraftDays, setHideEmptyDraftDays] = useState(false);
  const [onlyAnomalyDraftDays, setOnlyAnomalyDraftDays] = useState(false);
  const [draftPage, setDraftPage] = useState(1);
  const [draftCutoffDate, setDraftCutoffDate] = useState(null);
  const [lockModalOpen, setLockModalOpen] = useState(false);
  const [lockCutoffDate, setLockCutoffDate] = useState(null);
  const [manualCheckoutTarget, setManualCheckoutTarget] = useState(null);
  const [manualCheckoutTime, setManualCheckoutTime] = useState('17:00');
  const [manualCheckoutReason, setManualCheckoutReason] = useState('');
  const [inlineBusyKey, setInlineBusyKey] = useState(null);

  const load = useCallback(async () => {
    setLoading(true);
    setError('');
    try {
      const nextPeriod = await timesheetApi.getPeriod(month, year);
      setPeriod(nextPeriod?.id ? nextPeriod : null);
      if (!nextPeriod?.id) {
        setConfirmations([]);
        setLines([]);
        return;
      }
      const [nextConfirmations, nextLines, catalog] = await Promise.all([
        timesheetApi.getConfirmations(nextPeriod.id),
        canReadLines ? timesheetApi.getLines(nextPeriod.id) : Promise.resolve([]),
        organizationApi.getCatalog().catch(() => ({ departments: [], branches: [] })),
      ]);
      setConfirmations(Array.isArray(nextConfirmations) ? nextConfirmations : []);
      setLines(Array.isArray(nextLines) ? nextLines : []);
      setDepartments(Array.isArray(catalog?.departments) ? catalog.departments : []);
      setBranches(Array.isArray(catalog?.branches) ? catalog.branches : []);
    } catch (err) {
      setPeriod(null);
      setConfirmations([]);
      setLines([]);
      if (err?.response?.status === 403 && !canConfirm && !canReject && !canLock && !canUnlock) {
        setError('Kỳ công này chưa được khóa. Bạn chỉ có quyền xem dữ liệu sau khi kỳ công đã khóa.');
      } else {
        setError(getErrorMessage(err, UI_MESSAGES.timesheet.loadFailed));
      }
    } finally {
      setLoading(false);
    }
  }, [month, year, canReadLines, canConfirm, canReject, canLock, canUnlock]);

  useEffect(() => {
    setConfirmBranchFilter(null);
    setConfirmStatusFilter('ALL');
  }, [month, year]);

  useEffect(() => { load(); }, [load]);

  const departmentMap = useMemo(() => new Map(departments.map((item) => [item.id, item])), [departments]);
  const branchMap = useMemo(() => new Map(branches.map((item) => [item.id, item])), [branches]);
  const branchNames = useMemo(() => new Map(branches.map((item) => [item.id, item.branchName || item.name])), [branches]);
  const compareBranchOrder = useCallback((a, b) => {
    const isRoot = (branchId, branchName) => {
      const catalogBranch = branchId != null ? branchMap.get(branchId) : null;
      if (catalogBranch) return catalogBranch.parentId == null;
      return (branchName || '').toLowerCase().includes('trụ sở chính');
    };
    const rootA = isRoot(a.branchId, a.branchName);
    const rootB = isRoot(b.branchId, b.branchName);
    if (rootA !== rootB) return rootA ? -1 : 1;
    const idA = a.branchId ?? Number.MAX_SAFE_INTEGER;
    const idB = b.branchId ?? Number.MAX_SAFE_INTEGER;
    if (idA !== idB) return idA - idB;
    return (a.branchName || '').localeCompare(b.branchName || '', 'vi');
  }, [branchMap]);
  const getDepartmentName = useCallback(
    (id, fallbackName) => fallbackName || departmentMap.get(id)?.departmentName || 'Chưa xác định',
    [departmentMap],
  );
  const enrichedConfirmations = useMemo(() => confirmations.map((item) => {
    const dept = departmentMap.get(item.departmentId);
    const branchId = item.branchId ?? dept?.branchId ?? null;
    const branchName = item.branchName || (branchId != null ? branchNames.get(branchId) : null) || 'Chưa phân chi nhánh';
    const branchKey = branchId != null ? `branch-${branchId}` : `name-${branchName}`;
    return {
      ...item,
      resolvedDepartmentName: getDepartmentName(item.departmentId, item.departmentName),
      resolvedBranchId: branchId,
      resolvedBranchName: branchName,
      branchKey,
    };
  }), [confirmations, departmentMap, branchNames, getDepartmentName]);

  const branchStats = useMemo(() => {
    const stats = new Map();
    enrichedConfirmations.forEach((item) => {
      const current = stats.get(item.branchKey) || {
        branchKey: item.branchKey,
        branchId: item.resolvedBranchId,
        branchName: item.resolvedBranchName,
        total: 0,
        confirmed: 0,
      };
      current.total += 1;
      if (item.status === 'CONFIRMED') current.confirmed += 1;
      stats.set(item.branchKey, current);
    });
    return stats;
  }, [enrichedConfirmations]);

  const branchFilterOptions = useMemo(
    () => [...branchStats.values()]
      .sort(compareBranchOrder)
      .map((item) => ({ value: item.branchKey, label: item.branchName })),
    [branchStats, compareBranchOrder],
  );

  const branchScopedConfirmations = useMemo(() => {
    if (!confirmBranchFilter) return enrichedConfirmations;
    return enrichedConfirmations.filter((item) => item.branchKey === confirmBranchFilter);
  }, [enrichedConfirmations, confirmBranchFilter]);

  const confirmStatusCounts = useMemo(() => ({
    ALL: branchScopedConfirmations.length,
    PENDING: branchScopedConfirmations.filter((item) => item.status === 'PENDING').length,
    REJECTED: branchScopedConfirmations.filter((item) => item.status === 'REJECTED').length,
    CONFIRMED: branchScopedConfirmations.filter((item) => item.status === 'CONFIRMED').length,
  }), [branchScopedConfirmations]);

  const groupedConfirmationRows = useMemo(() => {
    const filtered = confirmStatusFilter === 'ALL'
      ? branchScopedConfirmations
      : branchScopedConfirmations.filter((item) => item.status === confirmStatusFilter);

    const sorted = [...filtered].sort((a, b) => {
      const branchCmp = compareBranchOrder(
        { branchId: a.resolvedBranchId, branchName: a.resolvedBranchName },
        { branchId: b.resolvedBranchId, branchName: b.resolvedBranchName },
      );
      if (branchCmp !== 0) return branchCmp;
      const deptCmp = a.resolvedDepartmentName.localeCompare(b.resolvedDepartmentName, 'vi');
      if (deptCmp !== 0) return deptCmp;
      return (a.departmentId ?? 0) - (b.departmentId ?? 0);
    });

    const rows = [];
    let cursor = 0;
    while (cursor < sorted.length) {
      const currentKey = sorted[cursor].branchKey;
      let groupEnd = cursor;
      while (groupEnd < sorted.length && sorted[groupEnd].branchKey === currentKey) {
        groupEnd += 1;
      }
      const groupSize = groupEnd - cursor;
      for (let idx = cursor; idx < groupEnd; idx += 1) {
        rows.push({
          item: sorted[idx],
          isFirstOfBranch: idx === cursor,
          branchRowSpan: groupSize,
          isLastOfBranch: idx === groupEnd - 1,
        });
      }
      cursor = groupEnd;
    }
    return rows;
  }, [branchScopedConfirmations, confirmStatusFilter]);

  const confirmedTotalCount = useMemo(
    () => confirmations.filter((item) => item.status === 'CONFIRMED').length,
    [confirmations],
  );
  const confirmedPercent = confirmations.length > 0
    ? Math.round((confirmedTotalCount / confirmations.length) * 100)
    : 0;

  const draftLines = draft?.dailyLines || [];
  const draftEmployeeOptions = useMemo(() => {
    const employees = new Map();
    draftLines.forEach((line) => employees.set(line.userId, line.employeeName || 'Chưa xác định'));
    return [...employees].map(([value, label]) => ({ value, label })).sort((a, b) => a.label.localeCompare(b.label, 'vi'));
  }, [draftLines]);
  const draftDateOptions = useMemo(() => [...new Set(draftLines.map((line) => line.workDate))]
    .sort().map((value) => ({ value, label: formatLocalDate(value) })), [draftLines]);
  const filteredDraftLines = useMemo(() => {
    const matched = draftLines.filter((line) => {
      if (draftEmployeeFilter != null && line.userId !== draftEmployeeFilter) return false;
      if (draftDateFilter != null && line.workDate !== draftDateFilter) return false;
      if (hideEmptyDraftDays) {
        const hasShifts = Array.isArray(line.shifts) && line.shifts.length > 0;
        if (!hasShifts && !line.scheduledShifts && !line.unmatchedAttendances && !(Number(line.overtimeHours) > 0)) {
          return false;
        }
      }
      if (onlyAnomalyDraftDays) {
        const hasAnomalyShift = Array.isArray(line.shifts) && line.shifts.some((shift) => ANOMALY_SHIFT_STATUSES.has(shift?.status));
        const hasAnomalyMetric = Number(line.absentShifts) > 0 || Number(line.unresolvedShifts) > 0 || Number(line.unmatchedAttendances) > 0;
        if (!hasAnomalyShift && !hasAnomalyMetric) {
          return false;
        }
      }
      return true;
    });
    return [...matched].sort((a, b) => {
      const nameCompare = (a.employeeName || '').localeCompare(b.employeeName || '', 'vi');
      if (nameCompare !== 0) return nameCompare;
      if ((a.userId ?? 0) !== (b.userId ?? 0)) return (a.userId ?? 0) - (b.userId ?? 0);
      return (a.workDate || '').localeCompare(b.workDate || '');
    });
  }, [draftLines, draftEmployeeFilter, draftDateFilter, hideEmptyDraftDays, onlyAnomalyDraftDays]);
  const hasDraftFilter = draftEmployeeFilter != null || draftDateFilter != null || hideEmptyDraftDays || onlyAnomalyDraftDays;
  const filteredSummary = useMemo(() => filteredDraftLines.reduce((acc, line) => ({
    scheduledShifts: acc.scheduledShifts + (Number(line.scheduledShifts) || 0),
    recordedShifts: acc.recordedShifts + (Number(line.recordedShifts) || 0),
    absentShifts: acc.absentShifts + (Number(line.absentShifts) || 0),
    unresolvedShifts: acc.unresolvedShifts + (Number(line.unresolvedShifts) || 0),
    recordedHours: formatHours(acc.recordedHours + (Number(line.recordedHours) || 0)),
    overtimeHours: formatHours(acc.overtimeHours + (Number(line.overtimeHours) || 0)),
  }), { scheduledShifts: 0, recordedShifts: 0, absentShifts: 0, unresolvedShifts: 0, recordedHours: 0, overtimeHours: 0 }), [filteredDraftLines]);
  const draftPageSize = 10;
  const draftPageCount = Math.max(1, Math.ceil(filteredDraftLines.length / draftPageSize));
  const visibleDraftLines = useMemo(
    () => filteredDraftLines.slice((draftPage - 1) * draftPageSize, draftPage * draftPageSize),
    [filteredDraftLines, draftPage],
  );
  const mergedDraftRows = useMemo(() => buildMergedDraftRows(visibleDraftLines), [visibleDraftLines]);
  const unconfirmedDepartments = useMemo(() => confirmations.filter((item) => item.status !== 'CONFIRMED'), [confirmations]);
  const lineTotals = useMemo(() => {
    const totals = new Map();
    lines.forEach((item) => {
      const entry = totals.get(item.departmentId) || { departmentId: item.departmentId, standardHours: 0, actualHours: 0, lateMinutes: 0, otHours: 0 };
      entry.standardHours += Number(item.standardHours) || 0;
      entry.actualHours += Number(item.actualHours) || 0;
      entry.lateMinutes += Number(item.lateMinutes) || 0;
      entry.otHours += Number(item.otHours) || 0;
      totals.set(item.departmentId, entry);
    });
    return [...totals.values()];
  }, [lines]);

  const runAction = async (action, successText) => {
    setBusy(true);
    try {
      await action();
      message.success(successText);
      await load();
      return true;
    } catch (err) {
      message.error(getErrorMessage(err, UI_MESSAGES.timesheet.actionFailed));
      return false;
    } finally {
      setBusy(false);
    }
  };

  const closeDraftModal = () => {
    if (!busy) {
      setDraftDepartment(null);
      setDraft(null);
      setConfirmNote('');
      setDraftCutoffDate(null);
    }
  };

  const loadDraftForDepartment = useCallback(async (deptItem, cutoffDateStr = null) => {
    if (!period?.id || !deptItem?.departmentId) return;
    setDraftLoading(true);
    try {
      setDraft(await timesheetApi.getDepartmentDraft(period.id, deptItem.departmentId, cutoffDateStr || undefined));
    } catch (err) {
      message.error(getErrorMessage(err, UI_MESSAGES.timesheet.draftLoadFailed));
    } finally {
      setDraftLoading(false);
    }
  }, [period?.id, message]);

  const openDraft = async (item) => {
    setDraftDepartment(item);
    setDraft(null);
    setConfirmNote('');
    setDraftEmployeeFilter(null);
    setDraftDateFilter(null);
    setHideEmptyDraftDays(false);
    setOnlyAnomalyDraftDays(false);
    setDraftPage(1);
    const fallbackCutoff = dayjs().subtract(1, 'day').format('YYYY-MM-DD');
    const defaultCutoff = period?.endDate
      || (period?.startDate && fallbackCutoff < period.startDate ? period.startDate : fallbackCutoff);
    setDraftCutoffDate(defaultCutoff);
    await loadDraftForDepartment(item, period?.status === 'LOCKED' ? null : defaultCutoff);
  };

  const handleManualCheckoutSubmit = async () => {
    if (!manualCheckoutTarget?.attendanceId) return;
    const trimmedTime = manualCheckoutTime.trim();
    if (!/^\d{2}:\d{2}(:\d{2})?$/.test(trimmedTime)) {
      message.warning('Vui lòng nhập giờ ra đúng định dạng HH:mm (ví dụ 17:00).');
      return;
    }
    setInlineBusyKey(`checkout-${manualCheckoutTarget.attendanceId}`);
    try {
      await attendanceApi.manualCheckout(manualCheckoutTarget.attendanceId, {
        checkOutTime: trimmedTime,
        reason: manualCheckoutReason.trim(),
      });
      message.success('Đã chốt giờ ra ca và cập nhật lại số liệu công.');
      setManualCheckoutTarget(null);
      setManualCheckoutReason('');
      await loadDraftForDepartment(draftDepartment, period?.status === 'LOCKED' ? null : draftCutoffDate);
    } catch (err) {
      message.error(getErrorMessage(err, 'Không thể chốt giờ ra ca.'));
    } finally {
      setInlineBusyKey(null);
    }
  };

  const handleInlineRemoteDecision = async (attendanceId, action) => {
    setInlineBusyKey(`remote-${attendanceId}`);
    try {
      await attendanceApi.approveRemote(attendanceId, action);
      message.success(action === 'APPROVE' ? 'Đã duyệt yêu cầu chấm công từ xa.' : 'Đã từ chối yêu cầu chấm công từ xa.');
      await loadDraftForDepartment(draftDepartment, period?.status === 'LOCKED' ? null : draftCutoffDate);
    } catch (err) {
      message.error(getErrorMessage(err, 'Không thể xử lý yêu cầu chấm công từ xa.'));
    } finally {
      setInlineBusyKey(null);
    }
  };

  const handleInlineMarkAbsent = async (line, shift) => {
    setInlineBusyKey(`absent-${line.userId}-${line.workDate}-${shift.shiftId}`);
    try {
      await attendanceApi.manualMarkAbsent({
        userId: line.userId,
        shiftId: shift.shiftId,
        workDate: line.workDate,
        reason: 'Chốt vắng mặt khi đối soát bảng công nháp',
      });
      message.success('Đã chốt vắng mặt cho ca làm việc.');
      await loadDraftForDepartment(draftDepartment, period?.status === 'LOCKED' ? null : draftCutoffDate);
    } catch (err) {
      message.error(getErrorMessage(err, 'Không thể chốt vắng mặt cho ca này.'));
    } finally {
      setInlineBusyKey(null);
    }
  };

  const rejectDepartment = async () => {
    const note = rejectionReason.trim();
    if (!note) {
      message.warning('Vui lòng nhập lý do trả bảng công.');
      return;
    }
    if (await runAction(() => timesheetApi.rejectDepartment(period.id, rejectedDepartment.departmentId, note), 'Đã trả lại bảng công phòng ban.')) {
      setRejectedDepartment(null);
      setRejectionReason('');
      if (draftDepartment?.departmentId === rejectedDepartment?.departmentId) {
        setDraftDepartment(null);
        setDraft(null);
        setConfirmNote('');
      }
    }
  };

  const isProxyConfirm = Boolean(
    draftDepartment && (!draftDepartment.managerId || Number(user?.id) !== Number(draftDepartment.managerId)),
  );
  const canConfirmDraft = Boolean(
    draft && canConfirm && draftDepartment?.status !== 'CONFIRMED' && period?.status !== 'LOCKED',
  );

  const openLockModal = () => {
    const yesterday = dayjs().subtract(1, 'day');
    const periodStart = period?.startDate ? dayjs(period.startDate) : null;
    const fallbackCutoff = periodStart && yesterday.isBefore(periodStart, 'day') ? periodStart : yesterday;
    const defaultCutoff = period?.endDate ? dayjs(period.endDate) : fallbackCutoff;
    setLockCutoffDate(defaultCutoff.isAfter(dayjs()) ? dayjs() : defaultCutoff);
    setLockModalOpen(true);
  };

  const confirmLockCompany = async () => {
    const cutoffStr = lockCutoffDate ? lockCutoffDate.format('YYYY-MM-DD') : undefined;
    if (await runAction(
      () => timesheetApi.lockCompany(period.id, unconfirmedDepartments.length > 0, cutoffStr),
      unconfirmedDepartments.length > 0
        ? 'Đã khóa bảng công. Các phòng ban chưa xác nhận được ghi nhận trong lịch sử thao tác.'
        : 'Đã khóa bảng công kỳ.',
    )) {
      setLockModalOpen(false);
    }
  };
  return <div className="space-y-5 pb-10">
    <header className="rounded-2xl border border-slate-200/90 bg-[#f8fafc] p-5 shadow-sm">
      <div className="flex flex-wrap items-start justify-between gap-4">
        <div>
          <h1 className="flex items-center gap-2 text-xl font-bold text-slate-800"><CalendarClock size={22} className="text-slate-700" />Bảng công kỳ</h1>
          <p className="mt-1 text-sm text-slate-500">Theo dõi số liệu công theo tháng, đối soát cùng các phòng ban rồi khóa kỳ.</p>
        </div>
        <div className="flex flex-wrap items-center gap-2">
          <Select aria-label="Chọn tháng" value={month} options={months} onChange={setMonth} className="w-28" />
          <Select aria-label="Chọn năm" value={year} options={years.map((value) => ({ value, label: String(value) }))} onChange={setYear} className="w-24" />
          <button type="button" onClick={load} disabled={loading} aria-label="Làm mới bảng công kỳ" className="rounded-lg border border-slate-300 bg-white/80 p-2 text-slate-600 hover:bg-slate-100 disabled:opacity-50"><RefreshCw size={17} className={loading ? 'animate-spin' : ''} /></button>
        </div>
      </div>
      {period && <div className="mt-4 flex flex-wrap items-center justify-between gap-3 border-t border-slate-200/80 pt-4 text-sm">
        <div className="flex flex-wrap items-center gap-4 text-slate-600">
          <p>Trạng thái: <span className="font-semibold text-slate-800">{getTimesheetStatusLabel(period.status)}</span></p>
          {period.startDate && (
            <p>
              Khoảng kỳ công:{' '}
              <span className="font-semibold tabular-nums text-slate-800">
                {formatLocalDate(period.startDate)} → {period.endDate ? formatLocalDate(period.endDate) : 'Chưa chốt'}
              </span>
            </p>
          )}
        </div>
        <div className="flex gap-2">
          {canLock && period.status !== 'LOCKED' && <button type="button" disabled={busy} onClick={openLockModal} className="rounded-lg bg-slate-800 px-3.5 py-2 font-medium text-white transition hover:bg-slate-700 disabled:opacity-50">Khóa bảng công</button>}
          {canUnlock && period.status === 'LOCKED' && <Popconfirm title="Mở lại bảng công kỳ này?" onConfirm={() => runAction(() => timesheetApi.unlock(period.id), 'Đã mở lại bảng công kỳ.')}><button type="button" disabled={busy} className="rounded-lg border border-amber-300 bg-amber-50/80 px-3.5 py-2 font-medium text-amber-800 hover:bg-amber-100/70 disabled:opacity-50">Mở lại bảng công</button></Popconfirm>}
        </div>
      </div>}
    </header>

    {error && <p role="alert" className="rounded-xl border border-red-200 bg-red-50 p-4 text-sm text-red-700">{error}</p>}
    {!loading && !error && !period && <div className="rounded-xl border border-slate-200/90 bg-[#f8fafc] p-5 text-sm text-slate-600 shadow-sm">
      <p className="font-medium text-slate-800">Chưa có kỳ công cho tháng {month}/{year}.</p>
      <p className="mt-1 text-slate-500">Hệ thống tự bổ sung kỳ từ tháng có dữ liệu công đầu tiên đến tháng hiện tại. Nếu cần xem tháng trước mốc dữ liệu này, người có quyền có thể khởi tạo riêng.</p>
      {canLock && <button type="button" disabled={busy} onClick={() => runAction(() => timesheetApi.createPeriod(month, year), 'Đã khởi tạo kỳ công.')} className="mt-3 rounded-lg bg-slate-800 px-3.5 py-2 font-medium text-white transition hover:bg-slate-700 disabled:opacity-50">Khởi tạo kỳ {month}/{year}</button>}
    </div>}

    {period && <section className="overflow-hidden rounded-2xl border border-slate-200/90 bg-[#f8fafc] shadow-sm">
      <div className="space-y-3 border-b border-slate-200/80 p-5">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <h2 className="font-semibold text-slate-800">Xác nhận theo phòng ban</h2>
          <div className="flex items-center gap-3 text-xs text-slate-600">
            <span className="tabular-nums font-medium text-slate-700">
              {confirmedTotalCount} / {confirmations.length} phòng ban đã xác nhận
            </span>
            <div className="h-1.5 w-32 overflow-hidden rounded-full bg-slate-200/80" aria-label={`Tiến độ xác nhận ${confirmedPercent}%`}>
              <div className="h-full rounded-full bg-emerald-500 transition-all" style={{ width: `${confirmedPercent}%` }} />
            </div>
          </div>
        </div>
        {confirmations.length > 0 && <div className="flex flex-wrap items-center justify-between gap-3">
          <div className="flex flex-wrap items-center gap-1.5" role="group" aria-label="Lọc trạng thái xác nhận">
            {[
              { key: 'ALL', label: 'Tất cả', count: confirmStatusCounts.ALL, active: 'border-slate-800 bg-slate-800 text-white' },
              { key: 'PENDING', label: getTimesheetConfirmStatusLabel('PENDING'), count: confirmStatusCounts.PENDING, active: 'border-amber-400 bg-amber-50 text-amber-800' },
              { key: 'REJECTED', label: getTimesheetConfirmStatusLabel('REJECTED'), count: confirmStatusCounts.REJECTED, active: 'border-rose-400 bg-rose-50 text-rose-700' },
              { key: 'CONFIRMED', label: getTimesheetConfirmStatusLabel('CONFIRMED'), count: confirmStatusCounts.CONFIRMED, active: 'border-emerald-400 bg-emerald-50 text-emerald-700' },
            ].map((pill) => {
              const isSelected = confirmStatusFilter === pill.key;
              return <button
                key={pill.key}
                type="button"
                onClick={() => setConfirmStatusFilter(pill.key)}
                className={`inline-flex items-center gap-1.5 rounded-md border px-3 py-1 text-xs font-medium transition ${
                  isSelected
                    ? pill.active
                    : 'border-slate-200 bg-white/80 text-slate-600 hover:bg-slate-100'
                }`}
              >
                <span>{pill.label}</span>
                <span className={`rounded px-1.5 py-0.5 text-[11px] tabular-nums ${
                  isSelected ? 'bg-black/10' : 'bg-slate-200/70 text-slate-600'
                }`}>{pill.count}</span>
              </button>;
            })}
          </div>
          {branchFilterOptions.length > 1 && <Select
            aria-label="Lọc theo chi nhánh"
            allowClear
            placeholder="Tất cả chi nhánh"
            value={confirmBranchFilter}
            options={branchFilterOptions}
            onChange={(value) => setConfirmBranchFilter(value ?? null)}
            className="w-56"
          />}
        </div>}
      </div>
      <div className="overflow-x-auto">
        <table className="w-full min-w-[960px] border-collapse text-left text-sm">
          <thead className="bg-slate-200/60 text-xs font-semibold uppercase tracking-wide text-slate-700">
            <tr className="border-b border-slate-200">
              <th className="px-4 py-3 text-center">Chi nhánh</th>
              <th className="px-4 py-3">Phòng ban</th>
              <th className="px-4 py-3">Trạng thái</th>
              <th className="px-4 py-3">Người xác nhận</th>
              <th className="px-4 py-3">Ghi chú</th>
              <th className="px-4 py-3">Lý do từ chối</th>
              <th className="px-4 py-3 text-right">Thao tác</th>
            </tr>
          </thead>
          <tbody>{groupedConfirmationRows.map(({ item, isFirstOfBranch, branchRowSpan, isLastOfBranch }) => {
            const statusStyle = CONFIRM_STATUS_STYLES[item.status] || CONFIRM_STATUS_STYLES.PENDING;
            const branchInfo = branchStats.get(item.branchKey);
            const allBranchConfirmed = branchInfo && branchInfo.total > 0 && branchInfo.confirmed === branchInfo.total;
            const actionTime = formatDateTime(item.confirmedAt || item.updatedAt);
            const canConfirmRow = canConfirm && item.status !== 'CONFIRMED' && period.status !== 'LOCKED';
            const canRejectRow = canReject && item.status === 'CONFIRMED' && period.status !== 'LOCKED';
            const rowDivider = isLastOfBranch ? 'border-b-2 border-slate-200' : 'border-b border-slate-200/60';

            return <tr key={item.id} className="bg-[#fcfdff] transition-colors hover:bg-slate-100/70">
              {isFirstOfBranch && <td
                rowSpan={branchRowSpan}
                className="w-52 border-b-2 border-r border-slate-200 bg-slate-100/70 px-4 py-3 text-center align-middle"
              >
                <div className="flex flex-col items-center justify-center gap-1.5">
                  <p className="font-semibold text-slate-800">{item.resolvedBranchName}</p>
                  {branchInfo && <span className={`inline-flex rounded-md px-2.5 py-0.5 text-[11px] font-medium tabular-nums ${
                    allBranchConfirmed
                      ? 'bg-emerald-50 text-emerald-700'
                      : 'bg-slate-200/70 text-slate-600'
                  }`}>
                    {branchInfo.confirmed}/{branchInfo.total} đã xác nhận
                  </span>}
                </div>
              </td>}
              <td className={`px-4 py-3 font-medium text-slate-800 ${rowDivider}`} title={item.resolvedDepartmentName}>
                <div>{item.resolvedDepartmentName}</div>
                {!item.managerId && <span className="mt-1 inline-flex rounded-md bg-slate-100 px-2 py-0.5 text-[11px] font-medium text-slate-500">
                  Khuyết trưởng phòng
                </span>}
              </td>
              <td className={`whitespace-nowrap px-4 py-3 ${rowDivider}`}>
                <span className={`inline-flex items-center gap-1.5 rounded-md px-2.5 py-0.5 text-xs font-medium ${statusStyle.pill}`}>
                  <span className={`h-1.5 w-1.5 rounded-full ${statusStyle.dot}`} />
                  {getTimesheetConfirmStatusLabel(item.status)}
                </span>
              </td>
              <td className={`whitespace-nowrap px-4 py-3 ${rowDivider}`}>
                {item.confirmedByName ? <div>
                  <p className="text-sm font-medium text-slate-700">{item.confirmedByName}</p>
                  {actionTime && <p className="text-xs tabular-nums text-slate-500">{actionTime}</p>}
                </div> : <span className="text-xs italic text-slate-400">Chưa xác nhận</span>}
              </td>
              <td className={`max-w-56 px-4 py-3 ${rowDivider}`}>
                {item.status !== 'REJECTED' && item.note ? <Tooltip title={item.note}>
                  <span className="inline-block max-w-52 truncate rounded-md bg-indigo-50/80 px-2 py-0.5 text-xs text-indigo-700">
                    {item.note}
                  </span>
                </Tooltip> : <span className="text-slate-400">—</span>}
              </td>
              <td className={`max-w-56 px-4 py-3 ${rowDivider}`}>
                {item.status === 'REJECTED' && item.note ? <Tooltip title={item.note}>
                  <span className="inline-block max-w-52 truncate rounded-md bg-rose-50/80 px-2 py-0.5 text-xs text-rose-700">
                    {item.note}
                  </span>
                </Tooltip> : <span className="text-slate-400">—</span>}
              </td>
              <td className={`whitespace-nowrap px-4 py-3 text-right ${rowDivider}`}>
                <div className="inline-flex items-center justify-end gap-1.5">
                  <Tooltip title={canConfirmRow ? 'Xem & Xác nhận' : 'Xem số liệu'}>
                    <button
                      type="button"
                      disabled={draftLoading}
                      aria-label={canConfirmRow ? 'Xem & Xác nhận' : 'Xem số liệu'}
                      onClick={() => openDraft(item)}
                      className={`inline-flex h-8 w-8 items-center justify-center rounded-lg border transition disabled:opacity-50 ${
                        canConfirmRow
                          ? 'border-indigo-200 bg-indigo-50 text-indigo-700 hover:bg-indigo-100'
                          : 'border-slate-200 bg-white text-slate-600 hover:bg-slate-50'
                      }`}
                    >
                      {canConfirmRow ? <ClipboardCheck size={16} /> : <Eye size={16} />}
                    </button>
                  </Tooltip>
                  {canRejectRow && <Tooltip title="Trả lại">
                    <button
                      type="button"
                      disabled={busy}
                      aria-label="Trả lại"
                      onClick={() => { setRejectedDepartment(item); setRejectionReason(''); }}
                      className="inline-flex h-8 w-8 items-center justify-center rounded-lg border border-rose-200 bg-rose-50 text-rose-700 transition hover:bg-rose-100 disabled:opacity-50"
                    >
                      <RotateCcw size={16} />
                    </button>
                  </Tooltip>}
                </div>
              </td>
            </tr>;
          })}</tbody>
        </table>
      </div>
      {confirmations.length === 0 && <p className="p-5 text-sm text-slate-500">Chưa có phòng ban cần xác nhận trong kỳ này.</p>}
      {confirmations.length > 0 && groupedConfirmationRows.length === 0 && <p className="p-5 text-sm text-slate-500">Không có phòng ban nào khớp bộ lọc hiện tại.</p>}
    </section>}

    <Modal
      title="Trả lại bảng công phòng ban"
      open={rejectedDepartment !== null}
      onCancel={() => { if (!busy) { setRejectedDepartment(null); setRejectionReason(''); } }}
      okText="Xác nhận trả lại"
      onOk={rejectDepartment}
      confirmLoading={busy}
      okButtonProps={{ disabled: !rejectionReason.trim() || busy }}
      destroyOnHidden
    >
      <p className="mb-3 text-sm text-slate-600">Phòng ban: {getDepartmentName(rejectedDepartment?.departmentId, rejectedDepartment?.departmentName)}</p>
      <label htmlFor="timesheet-rejection-reason" className="mb-2 block text-sm font-medium text-slate-700">Lý do trả lại</label>
      <Input.TextArea id="timesheet-rejection-reason" rows={4} maxLength={500} showCount value={rejectionReason} onChange={(event) => setRejectionReason(event.target.value)} placeholder="Nêu rõ số liệu hoặc chứng từ cần rà soát" />
    </Modal>

    <Modal
      title={`Số liệu công nháp: ${getDepartmentName(draftDepartment?.departmentId, draftDepartment?.departmentName)}`}
      width="min(1200px, calc(100vw - 32px))"
      open={draftDepartment !== null}
      onCancel={closeDraftModal}
      footer={<div className="flex flex-wrap items-center justify-end gap-2">
        <button
          type="button"
          disabled={busy}
          onClick={closeDraftModal}
          className="rounded-lg border border-slate-300 bg-white px-4 py-2 text-sm font-medium text-slate-700 hover:bg-slate-50 disabled:opacity-50"
        >
          Đóng
        </button>
        {draft && canReject && draftDepartment?.status === 'CONFIRMED' && period?.status !== 'LOCKED' && <button
          type="button"
          disabled={busy}
          onClick={() => { setRejectedDepartment(draftDepartment); setRejectionReason(''); }}
          className="rounded-lg border border-rose-300 bg-rose-50 px-4 py-2 text-sm font-medium text-rose-700 hover:bg-rose-100 disabled:opacity-50"
        >
          Trả lại
        </button>}
        {canConfirmDraft && <button
          type="button"
          disabled={busy || (isProxyConfirm && !confirmNote.trim())}
          onClick={async () => {
            const trimmedNote = confirmNote.trim();
            if (isProxyConfirm && !trimmedNote) {
              message.warning('Vui lòng nhập lý do xác nhận thay bảng công.');
              return;
            }
            if (await runAction(
              () => timesheetApi.confirmDepartment(
                period.id,
                draftDepartment.departmentId,
                trimmedNote || undefined,
                period?.status === 'LOCKED' ? undefined : draftCutoffDate || undefined,
              ),
              isProxyConfirm ? 'Đã xác nhận thay bảng công phòng ban.' : 'Đã xác nhận công phòng ban.',
            )) {
              setDraftDepartment(null);
              setDraft(null);
              setConfirmNote('');
              setDraftCutoffDate(null);
            }
          }}
          className="rounded-lg bg-emerald-600 px-4 py-2 text-sm font-medium text-white hover:bg-emerald-700 disabled:opacity-50"
        >
          {isProxyConfirm ? 'Xác nhận thay bảng công' : 'Xác nhận bảng công'}
        </button>}
      </div>}
      destroyOnHidden
    >
      {draftLoading && <p className="text-sm text-slate-500">Đang tải số liệu công nháp...</p>}
      {!draftLoading && !draft && <p className="text-sm text-rose-700">Không tải được số liệu. Vui lòng thử lại.</p>}
      {draft && <div className="space-y-3">
        <div className="flex flex-wrap items-center justify-between gap-2 rounded-lg border border-slate-200 bg-slate-50 px-3 py-2 text-xs text-slate-600">
          <div className="flex flex-wrap items-center gap-3">
            <span className="font-semibold text-slate-700">Tổng toàn phòng ban</span>
            <span>
              Kỳ đối soát:{' '}
              <strong className="tabular-nums text-slate-800">
                {formatLocalDate(draft.startDate)} → {formatLocalDate(draft.asOfDate)}
              </strong>
            </span>
          </div>
          <div className="flex flex-wrap items-center gap-3">
            {period?.status !== 'LOCKED' && (
              <label className="inline-flex items-center gap-1.5">
                <span>Tính đến ngày:</span>
                <DatePicker
                  size="small"
                  allowClear={false}
                  format="DD/MM/YYYY"
                  value={draftCutoffDate ? dayjs(draftCutoffDate) : (draft.asOfDate ? dayjs(draft.asOfDate) : dayjs())}
                  disabledDate={(current) => {
                    if (!current) return false;
                    if (current.isAfter(dayjs().endOf('day'))) return true;
                    if (draft.startDate && current.isBefore(dayjs(draft.startDate).startOf('day'))) return true;
                    return false;
                  }}
                  onChange={(value) => {
                    if (!value) return;
                    const nextStr = value.format('YYYY-MM-DD');
                    setDraftCutoffDate(nextStr);
                    loadDraftForDepartment(draftDepartment, nextStr);
                  }}
                />
              </label>
            )}
            <span>Phiên bản: <strong className="text-slate-800">{draft.revisionNumber ?? '—'}</strong></span>
          </div>
        </div>
        <div className="grid gap-3 md:grid-cols-3">
          <div className="rounded-xl border border-slate-200 bg-white p-3 md:col-span-2">
            <p className="mb-2 text-xs font-semibold uppercase tracking-wide text-slate-500">Công chuẩn theo lịch (Ca chính)</p>
            <div className="grid grid-cols-2 gap-x-4 gap-y-1.5 text-sm text-slate-700 sm:grid-cols-4">
              <p>Ca đã phân: <strong className="tabular-nums text-slate-900">{draft.scheduledShifts ?? 0}</strong></p>
              <p>Đã chấm công: <strong className="tabular-nums text-emerald-700">{draft.recordedShifts ?? 0}</strong></p>
              <p>Nghỉ duyệt: <strong className="tabular-nums text-sky-700">{draft.approvedLeaveShifts ?? 0}</strong></p>
              <p>Vắng: <strong className="tabular-nums text-rose-700">{draft.absentShifts ?? 0}</strong></p>
              <p>Chưa xử lý: <strong className="tabular-nums text-amber-700">{draft.unresolvedShifts ?? 0}</strong></p>
              <p>Giờ lịch: <strong className="tabular-nums text-slate-900">{draft.scheduledHours ?? 0}</strong></p>
              <p>Giờ đã ghi nhận: <strong className="tabular-nums text-slate-900">{draft.recordedHours ?? 0}</strong></p>
            </div>
          </div>
          <div className="rounded-xl border border-indigo-100 bg-indigo-50/40 p-3">
            <p className="mb-2 text-xs font-semibold uppercase tracking-wide text-indigo-700">Tăng ca &amp; Ngoại lệ</p>
            <div className="space-y-1.5 text-sm text-slate-700">
              <p>Giờ làm thêm (OT): <strong className="tabular-nums text-indigo-700">{draft.overtimeHours ?? 0}</strong></p>
              <p>Chấm công lệch ca: <strong className="tabular-nums text-rose-700">{draft.unmatchedAttendances ?? 0}</strong></p>
            </div>
          </div>
        </div>
        {hasDraftFilter && <div className="flex flex-wrap items-center justify-between gap-2 rounded-lg border border-indigo-200 bg-indigo-50 px-3 py-2 text-xs text-indigo-900">
          <span className="font-semibold">Tổng theo bộ lọc hiện tại ({filteredDraftLines.length} ngày):</span>
          <div className="flex flex-wrap gap-3 tabular-nums">
            <span>Ca lịch: <strong>{filteredSummary.scheduledShifts}</strong></span>
            <span>Đã chấm: <strong>{filteredSummary.recordedShifts}</strong></span>
            <span>Vắng: <strong>{filteredSummary.absentShifts}</strong></span>
            <span>Chưa xử lý: <strong>{filteredSummary.unresolvedShifts}</strong></span>
            <span>Giờ làm: <strong>{filteredSummary.recordedHours}</strong></span>
            <span>Giờ OT: <strong>{filteredSummary.overtimeHours}</strong></span>
          </div>
        </div>}
      </div>}
      {draft && <div className="mt-5">
        <div className="mb-3 flex flex-wrap items-end justify-between gap-3">
          <h3 className="text-sm font-semibold text-slate-800">Chi tiết công nhân viên</h3>
          <div className="flex flex-wrap items-end gap-3">
            <label className="text-xs text-slate-600">Nhân viên
              <Select aria-label="Lọc theo nhân viên" allowClear showSearch optionFilterProp="label"
                placeholder="Tất cả nhân viên" value={draftEmployeeFilter} options={draftEmployeeOptions}
                onChange={(value) => { setDraftEmployeeFilter(value ?? null); setDraftPage(1); }} className="mt-1 block w-56" />
            </label>
            <label className="text-xs text-slate-600">Ngày
              <Select aria-label="Lọc theo ngày" allowClear placeholder="Tất cả ngày" value={draftDateFilter}
                options={draftDateOptions} onChange={(value) => { setDraftDateFilter(value ?? null); setDraftPage(1); }}
                className="mt-1 block w-40" />
            </label>
            <div className="flex flex-wrap items-center gap-3 pb-1">
              <Checkbox
                checked={hideEmptyDraftDays}
                onChange={(event) => { setHideEmptyDraftDays(event.target.checked); setDraftPage(1); }}
              >
                <span className="text-xs text-slate-600">Ẩn ngày không có ca</span>
              </Checkbox>
              <Checkbox
                checked={onlyAnomalyDraftDays}
                onChange={(event) => { setOnlyAnomalyDraftDays(event.target.checked); setDraftPage(1); }}
              >
                <span className="text-xs text-slate-600">Chỉ xem bất thường</span>
              </Checkbox>
            </div>
          </div>
        </div>
        <div className="overflow-x-auto rounded-lg border border-slate-300">
          <table className="w-full min-w-[980px] border-collapse text-left text-xs text-slate-700">
            <thead className="bg-slate-100 text-slate-700">
              <tr>
                <th rowSpan={2} className="border border-slate-200 px-3 py-2 font-semibold">Nhân viên</th>
                <th rowSpan={2} className="border border-slate-200 px-3 py-2 font-semibold">Ngày</th>
                <th colSpan={3} className="border border-slate-200 px-3 py-1.5 text-center font-semibold">Chi tiết ca làm việc</th>
                <th colSpan={3} className="border border-slate-200 px-3 py-1.5 text-center font-semibold">Thời lượng (giờ)</th>
                <th rowSpan={2} className="min-w-44 border border-slate-200 px-3 py-2 font-semibold">Ghi chú</th>
              </tr>
              <tr className="bg-slate-50 text-slate-600">
                <th className="border border-slate-200 px-3 py-1.5 font-medium">Ca làm việc</th>
                <th className="border border-slate-200 px-3 py-1.5 text-center font-medium">Giờ vào – ra</th>
                <th className="border border-slate-200 px-3 py-1.5 text-center font-medium">Trạng thái</th>
                <th className="border border-slate-200 px-3 py-1.5 text-right font-medium">Lịch</th>
                <th className="border border-slate-200 px-3 py-1.5 text-right font-medium">Làm</th>
                <th className="border border-slate-200 px-3 py-1.5 text-right font-medium">OT</th>
              </tr>
            </thead>
            <tbody>{mergedDraftRows.map(({ key, line, shift, shiftIdx, allShifts, isFirstOfEmployee, employeeRowSpan, isFirstOfDay, dayRowSpan, isLastOfDay, isLastOfEmployee }) => {
              const rowBottomBorder = isLastOfEmployee
                ? 'border-b-2 border-b-slate-300'
                : isLastOfDay
                  ? 'border-b border-b-slate-300'
                  : '';
              const employeeCellBorder = 'border border-slate-200 border-b-2 border-b-slate-300';
              const dayCellBorder = isLastOfEmployee
                ? 'border border-slate-200 border-b-2 border-b-slate-300'
                : 'border border-slate-200 border-b-slate-300';

              if (!shift) {
                const emptyDayNote = (line.notes || []).join(' • ');
                return <tr key={key} className="bg-slate-50/50 text-slate-500">
                  {isFirstOfEmployee && <td rowSpan={employeeRowSpan} className={`whitespace-nowrap bg-white px-3 py-2 align-top font-medium text-slate-800 ${employeeCellBorder}`}>{line.employeeName || 'Chưa xác định'}</td>}
                  {isFirstOfDay && <td rowSpan={dayRowSpan} className={`whitespace-nowrap bg-white px-3 py-2 align-top font-medium text-slate-700 ${dayCellBorder}`}>{formatLocalDate(line.workDate)}</td>}
                  <td className={`border border-slate-200 px-3 py-2 italic ${rowBottomBorder}`}>Không có lịch ca</td>
                  <td className={`border border-slate-200 px-3 py-2 text-center ${rowBottomBorder}`}>—</td>
                  <td className={`border border-slate-200 px-3 py-2 text-center ${rowBottomBorder}`}>—</td>
                  <td className={`border border-slate-200 px-3 py-2 text-right tabular-nums ${rowBottomBorder}`}>0</td>
                  <td className={`border border-slate-200 px-3 py-2 text-right tabular-nums ${rowBottomBorder}`}>0</td>
                  <td className={`border border-slate-200 px-3 py-2 text-right tabular-nums ${rowBottomBorder}`}>0</td>
                  <td className={`border border-slate-200 px-3 py-2 ${rowBottomBorder}`}>{emptyDayNote || '—'}</td>
                </tr>;
              }

              const typeBadge = SHIFT_TYPE_BADGES[shift.shiftType] || SHIFT_TYPE_BADGES.MAIN;
              const statusBadge = SHIFT_STATUS_BADGES[shift.status] || SHIFT_STATUS_BADGES.UNRESOLVED;
              const otNum = formatHours(shift.overtimeHours);
              const noteText = resolveShiftNoteText(shift, shiftIdx, line.notes, allShifts);
              return <tr key={key} className="bg-white hover:bg-slate-50/70">
                {isFirstOfEmployee && <td rowSpan={employeeRowSpan} className={`whitespace-nowrap bg-white px-3 py-2 align-top font-medium text-slate-800 ${employeeCellBorder}`}>{line.employeeName || 'Chưa xác định'}</td>}
                {isFirstOfDay && <td rowSpan={dayRowSpan} className={`whitespace-nowrap bg-white px-3 py-2 align-top font-medium text-slate-700 ${dayCellBorder}`}>{formatLocalDate(line.workDate)}</td>}
                <td className={`border border-slate-200 px-3 py-2 ${rowBottomBorder}`}>
                  <div className="flex flex-wrap items-center gap-1.5">
                    <span className="font-medium text-slate-800">{shift.shiftName || 'Ca làm việc'}</span>
                    <span className={`inline-flex rounded px-1.5 py-0.5 text-[10px] font-medium ${typeBadge}`}>{getTimesheetShiftTypeLabel(shift.shiftType)}</span>
                  </div>
                </td>
                <td className={`whitespace-nowrap border border-slate-200 px-3 py-2 text-center tabular-nums text-slate-600 ${rowBottomBorder}`}>{shift.checkInTime || '--:--'} → {shift.checkOutTime || '--:--'}</td>
                <td className={`whitespace-nowrap border border-slate-200 px-3 py-2 text-center ${rowBottomBorder}`}>
                  <span className={`inline-flex rounded px-2 py-0.5 text-[11px] font-medium ${statusBadge}`}>{getTimesheetShiftStatusLabel(shift.status)}</span>
                </td>
                <td className={`border border-slate-200 px-3 py-2 text-right tabular-nums ${rowBottomBorder}`}>{formatHours(shift.scheduledHours)}</td>
                <td className={`border border-slate-200 px-3 py-2 text-right tabular-nums ${rowBottomBorder}`}>{formatHours(shift.recordedHours)}</td>
                <td className={`border border-slate-200 px-3 py-2 text-right tabular-nums ${otNum > 0 ? 'font-semibold text-indigo-700' : ''} ${rowBottomBorder}`}>{otNum}</td>
                <td className={`whitespace-normal border border-slate-200 px-3 py-2 text-slate-600 ${rowBottomBorder}`}>
                  <div>{noteText || '—'}</div>
                  {period?.status !== 'LOCKED' && shift.status === 'UNRESOLVED' && shift.resolutionAction && (
                    <div className="mt-1.5 flex flex-wrap items-center gap-1.5">
                      {shift.resolutionAction === 'MANUAL_CHECKOUT' && shift.attendanceId && canManualResolve && (
                        <button
                          type="button"
                          disabled={Boolean(inlineBusyKey)}
                          onClick={() => {
                            setManualCheckoutTarget({
                              attendanceId: shift.attendanceId,
                              employeeName: line.employeeName,
                              workDate: line.workDate,
                              checkInTime: shift.checkInTime,
                              shiftName: shift.shiftName,
                            });
                            setManualCheckoutTime('17:00');
                            setManualCheckoutReason('');
                          }}
                          className="rounded-md bg-indigo-50 px-2 py-0.5 text-[11px] font-medium text-indigo-700 transition hover:bg-indigo-100 disabled:opacity-50"
                        >
                          Chốt giờ ra
                        </button>
                      )}
                      {shift.resolutionAction === 'APPROVE_REMOTE' && shift.attendanceId && canApproveRemote && (
                        <>
                          <button
                            type="button"
                            disabled={Boolean(inlineBusyKey)}
                            onClick={() => handleInlineRemoteDecision(shift.attendanceId, 'APPROVE')}
                            className="rounded-md bg-emerald-50 px-2 py-0.5 text-[11px] font-medium text-emerald-700 transition hover:bg-emerald-100 disabled:opacity-50"
                          >
                            Duyệt từ xa
                          </button>
                          <button
                            type="button"
                            disabled={Boolean(inlineBusyKey)}
                            onClick={() => handleInlineRemoteDecision(shift.attendanceId, 'REJECT')}
                            className="rounded-md bg-rose-50 px-2 py-0.5 text-[11px] font-medium text-rose-700 transition hover:bg-rose-100 disabled:opacity-50"
                          >
                            Từ chối
                          </button>
                        </>
                      )}
                      {shift.resolutionAction === 'MARK_ABSENT' && shift.shiftId && canManualResolve && (
                        <Popconfirm
                          title="Chốt vắng mặt cho ca này?"
                          description="Nhân viên sẽ được ghi nhận vắng mặt (0 giờ công) cho ngày này."
                          okText="Chốt vắng"
                          cancelText="Hủy"
                          onConfirm={() => handleInlineMarkAbsent(line, shift)}
                        >
                          <button
                            type="button"
                            disabled={Boolean(inlineBusyKey)}
                            className="rounded-md bg-rose-50 px-2 py-0.5 text-[11px] font-medium text-rose-700 transition hover:bg-rose-100 disabled:opacity-50"
                          >
                            Chốt vắng mặt
                          </button>
                        </Popconfirm>
                      )}
                    </div>
                  )}
                </td>
              </tr>;
            })}</tbody>
          </table>
          {filteredDraftLines.length === 0 && <p className="p-4 text-sm text-slate-500">Không có dữ liệu phù hợp bộ lọc.</p>}
        </div>
        {filteredDraftLines.length > 0 && <div className="mt-3 flex items-center justify-between text-xs text-slate-600">
          <span>Hiển thị {(draftPage - 1) * draftPageSize + 1}–{Math.min(draftPage * draftPageSize, filteredDraftLines.length)} / {filteredDraftLines.length} ngày</span>
          <div className="flex items-center gap-2">
            <button type="button" disabled={draftPage <= 1} onClick={() => setDraftPage((page) => page - 1)} className="rounded border px-2 py-1 disabled:opacity-40">Trước</button>
            <span>{draftPage} / {draftPageCount}</span>
            <button type="button" disabled={draftPage >= draftPageCount} onClick={() => setDraftPage((page) => page + 1)} className="rounded border px-2 py-1 disabled:opacity-40">Tiếp</button>
          </div>
        </div>}
      </div>}
      {draft && <p className="mt-4 text-xs text-slate-500">Đây là số liệu tạm tại thời điểm xem, chưa phải bảng công đã khóa.</p>}
      {canConfirmDraft && isProxyConfirm && <div className="mt-4 space-y-2.5 rounded-xl border border-slate-200 bg-slate-50/80 px-4 pb-6 pt-3.5">
        <div className="flex flex-wrap items-center gap-2">
          <span className="inline-flex rounded-md bg-amber-100/80 px-2 py-0.5 text-[11px] font-medium text-amber-800">Xác nhận thay</span>
          <label htmlFor="timesheet-proxy-confirm-note" className="text-xs text-slate-600">
            Bạn không phải trưởng phòng trực tiếp, vui lòng nêu rõ lý do xác nhận:
          </label>
        </div>
        <div className="flex flex-wrap gap-1.5">
          {PROXY_CONFIRM_PRESETS.map((preset) => {
            const isActive = confirmNote.trim() === preset;
            return <button
              key={preset}
              type="button"
              onClick={() => setConfirmNote(preset)}
              className={`rounded-md px-3 py-1 text-xs font-medium transition ${
                isActive
                  ? 'bg-indigo-100 text-indigo-700'
                  : 'bg-slate-200/70 text-slate-600 hover:bg-indigo-50 hover:text-indigo-700'
              }`}
            >
              {preset}
            </button>;
          })}
        </div>
        <Input.TextArea
          id="timesheet-proxy-confirm-note"
          rows={2}
          maxLength={500}
          showCount
          value={confirmNote}
          onChange={(event) => setConfirmNote(event.target.value)}
          placeholder="Nhập lý do xác nhận thay bảng công..."
        />
      </div>}
    </Modal>

    {period && canReadLines && <section className="overflow-x-auto rounded-2xl border border-slate-200/90 bg-[#f8fafc] shadow-sm">
      <div className="border-b border-slate-200/80 p-5"><h2 className="font-semibold text-slate-800">Số liệu công theo phòng ban</h2></div>
      <table className="w-full min-w-[650px] text-left text-sm">
        <thead className="bg-slate-200/60 text-xs font-semibold uppercase tracking-wide text-slate-700">
          <tr className="border-b border-slate-200">
            <th className="px-4 py-3">Phòng ban</th>
            <th className="px-4 py-3 text-right">Giờ chuẩn</th>
            <th className="px-4 py-3 text-right">Giờ thực tế</th>
            <th className="px-4 py-3 text-right">Đi muộn (phút)</th>
            <th className="px-4 py-3 text-right">Giờ làm thêm</th>
          </tr>
        </thead>
        <tbody className="divide-y divide-slate-200/60">{lineTotals.map((item) => <tr key={item.departmentId} className="bg-[#fcfdff] transition-colors hover:bg-slate-100/70">
          <td className="px-4 py-3 font-medium text-slate-800" title={getDepartmentName(item.departmentId)}>{getDepartmentName(item.departmentId)}</td>
          <td className="px-4 py-3 text-right tabular-nums">{formatHours(item.standardHours)}</td>
          <td className="px-4 py-3 text-right tabular-nums">{formatHours(item.actualHours)}</td>
          <td className="px-4 py-3 text-right tabular-nums">{formatHours(item.lateMinutes)}</td>
          <td className="px-4 py-3 text-right tabular-nums">{formatHours(item.otHours)}</td>
        </tr>)}</tbody>
      </table>
      {lines.length === 0 && <p className="p-5 text-sm text-slate-500">Chưa có số liệu công trong kỳ này.</p>}
    </section>}

    <Modal
      title={unconfirmedDepartments.length > 0 ? 'Khóa bảng công khi còn phòng ban chưa xác nhận?' : 'Khóa bảng công kỳ này'}
      open={lockModalOpen}
      onCancel={() => { if (!busy) setLockModalOpen(false); }}
      onOk={confirmLockCompany}
      confirmLoading={busy}
      okText={unconfirmedDepartments.length > 0 ? 'Tôi hiểu rủi ro, vẫn khóa' : 'Khóa bảng công'}
      cancelText="Hủy"
      okButtonProps={{ danger: unconfirmedDepartments.length > 0, disabled: !lockCutoffDate || busy }}
      destroyOnHidden
    >
      <div className="space-y-3 text-sm text-slate-600">
        <div className="rounded-lg bg-slate-50 p-3 space-y-2">
          <div className="flex flex-wrap items-center justify-between gap-2 text-xs">
            <span>Ngày bắt đầu kỳ (nối tiếp kỳ trước):</span>
            <strong className="tabular-nums text-slate-800">{formatLocalDate(period?.startDate)}</strong>
          </div>
          <div className="flex flex-wrap items-center justify-between gap-2 text-xs">
            <label htmlFor="lock-cutoff-date" className="font-medium text-slate-700">Ngày chốt công (kết thúc kỳ):</label>
            <DatePicker
              id="lock-cutoff-date"
              allowClear={false}
              format="DD/MM/YYYY"
              value={lockCutoffDate}
              disabledDate={(current) => {
                if (!current) return false;
                if (current.isAfter(dayjs().endOf('day'))) return true;
                if (period?.startDate && current.isBefore(dayjs(period.startDate).startOf('day'))) return true;
                return false;
              }}
              onChange={(value) => setLockCutoffDate(value)}
            />
          </div>
          <p className="text-[11px] text-slate-500">
            Kỳ sau sẽ tự động tính từ ngày kế tiếp sau ngày chốt công này (không bỏ sót hoặc trùng ngày, hỗ trợ chốt sớm trước dịp lễ/Tết).
          </p>
        </div>
        {unconfirmedDepartments.length > 0 ? (
          <div className="space-y-1.5 text-xs text-rose-700">
            <p className="font-medium">Còn {unconfirmedDepartments.length} phòng ban chưa xác nhận hoặc bị trả lại:</p>
            <ul className="list-inside list-disc text-slate-700">
              {unconfirmedDepartments.map((item) => <li key={item.id}>{getDepartmentName(item.departmentId, item.departmentName)}</li>)}
            </ul>
          </div>
        ) : (
          <p className="text-xs text-slate-500">
            Hệ thống sẽ chụp dữ liệu công trong khoảng ngày đã chọn làm nguồn tính lương cố định cho kỳ này.
          </p>
        )}
      </div>
    </Modal>

    <Modal
      title="Chốt giờ ra ca thủ công"
      open={manualCheckoutTarget !== null}
      onCancel={() => { if (!inlineBusyKey) setManualCheckoutTarget(null); }}
      onOk={handleManualCheckoutSubmit}
      confirmLoading={Boolean(inlineBusyKey)}
      okText="Lưu giờ ra ca"
      cancelText="Hủy"
      destroyOnHidden
    >
      {manualCheckoutTarget && (
        <div className="space-y-3 text-sm">
          <div className="rounded-lg bg-slate-50 p-3 text-xs text-slate-600 space-y-1">
            <p>Nhân viên: <strong className="text-slate-800">{manualCheckoutTarget.employeeName}</strong></p>
            <p>Ngày làm việc: <strong className="tabular-nums text-slate-800">{formatLocalDate(manualCheckoutTarget.workDate)}</strong> · {manualCheckoutTarget.shiftName}</p>
            <p>Giờ vào đã ghi nhận: <strong className="tabular-nums text-slate-800">{manualCheckoutTarget.checkInTime || '--:--'}</strong></p>
          </div>
          <div>
            <label htmlFor="manual-checkout-time" className="mb-1 block text-xs font-medium text-slate-700">Giờ ra ca (HH:mm)</label>
            <Input
              id="manual-checkout-time"
              value={manualCheckoutTime}
              onChange={(event) => setManualCheckoutTime(event.target.value)}
              placeholder="17:00"
              maxLength={8}
            />
          </div>
          <div>
            <label htmlFor="manual-checkout-reason" className="mb-1 block text-xs font-medium text-slate-700">Ghi chú / lý do chốt thủ công</label>
            <Input.TextArea
              id="manual-checkout-reason"
              rows={2}
              maxLength={200}
              value={manualCheckoutReason}
              onChange={(event) => setManualCheckoutReason(event.target.value)}
              placeholder="Ví dụ: Xác nhận với trưởng phòng nhân sự đã làm hết ca đến 17:00"
            />
          </div>
        </div>
      )}
    </Modal>
  </div>;
};

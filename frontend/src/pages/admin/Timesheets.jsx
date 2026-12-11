import React, { useCallback, useEffect, useMemo, useState } from 'react';
import { App as AntdApp, Input, Modal, Popconfirm, Select } from 'antd';
import { CalendarClock, RefreshCw } from 'lucide-react';
import { timesheetApi } from '../../api/timesheetApi';
import { organizationApi } from '../../api/organizationApi';
import { getErrorMessage, UI_MESSAGES } from '../../api/axiosClient';
import { useAuth } from '../../context/AuthContext';
import { getTimesheetStatusLabel, getTimesheetConfirmStatusLabel } from '../../utils/displayLabels';

const currentDate = new Date();
const months = Array.from({ length: 12 }, (_, index) => ({ value: index + 1, label: `Tháng ${index + 1}` }));
const years = Array.from({ length: 5 }, (_, index) => currentDate.getFullYear() - 2 + index);
const formatLocalDate = (value) => {
  if (!value) return 'Chưa bắt đầu kỳ';
  const [year, month, day] = value.split('-');
  return `${day}/${month}/${year}`;
};

export const Timesheets = () => {
  const { message } = AntdApp.useApp();
  const { hasPermission, hasAnyPermission } = useAuth();
  const canConfirm = hasPermission('timesheet:confirm_dept');
  const canReject = hasPermission('timesheet:reject_dept');
  const canLock = hasPermission('timesheet:lock_company');
  const canUnlock = hasPermission('timesheet:unlock');
  const canReadLines = hasAnyPermission(['timesheet:read_locked', 'timesheet:confirm_dept', 'timesheet:reject_dept', 'timesheet:lock_company', 'timesheet:unlock']);
  const [month, setMonth] = useState(currentDate.getMonth() + 1);
  const [year, setYear] = useState(currentDate.getFullYear());
  const [period, setPeriod] = useState(null);
  const [confirmations, setConfirmations] = useState([]);
  const [lines, setLines] = useState([]);
  const [departments, setDepartments] = useState([]);
  const [loading, setLoading] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const [rejectedDepartment, setRejectedDepartment] = useState(null);
  const [rejectionReason, setRejectionReason] = useState('');
  const [draftDepartment, setDraftDepartment] = useState(null);
  const [draft, setDraft] = useState(null);
  const [draftLoading, setDraftLoading] = useState(false);
  const [draftEmployeeFilter, setDraftEmployeeFilter] = useState(null);
  const [draftDateFilter, setDraftDateFilter] = useState(null);
  const [draftPage, setDraftPage] = useState(1);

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
      const [nextConfirmations, nextLines, nextDepartments] = await Promise.all([
        timesheetApi.getConfirmations(nextPeriod.id),
        canReadLines ? timesheetApi.getLines(nextPeriod.id) : Promise.resolve([]),
        organizationApi.getCatalog().then((catalog) => catalog.departments).catch(() => []),
      ]);
      setConfirmations(Array.isArray(nextConfirmations) ? nextConfirmations : []);
      setLines(Array.isArray(nextLines) ? nextLines : []);
      setDepartments(Array.isArray(nextDepartments) ? nextDepartments : []);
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

  useEffect(() => { load(); }, [load]);

  const departmentNames = useMemo(() => new Map(departments.map((item) => [item.id, item.departmentName])), [departments]);
  const draftLines = draft?.dailyLines || [];
  const draftEmployeeOptions = useMemo(() => {
    const employees = new Map();
    draftLines.forEach((line) => employees.set(line.userId, line.employeeName || 'Chưa xác định'));
    return [...employees].map(([value, label]) => ({ value, label })).sort((a, b) => a.label.localeCompare(b.label, 'vi'));
  }, [draftLines]);
  const draftDateOptions = useMemo(() => [...new Set(draftLines.map((line) => line.workDate))]
    .sort().map((value) => ({ value, label: formatLocalDate(value) })), [draftLines]);
  const filteredDraftLines = useMemo(() => draftLines.filter((line) =>
    (draftEmployeeFilter == null || line.userId === draftEmployeeFilter)
    && (draftDateFilter == null || line.workDate === draftDateFilter)),
  [draftLines, draftEmployeeFilter, draftDateFilter]);
  const draftPageSize = 10;
  const draftPageCount = Math.max(1, Math.ceil(filteredDraftLines.length / draftPageSize));
  const visibleDraftLines = filteredDraftLines.slice((draftPage - 1) * draftPageSize, draftPage * draftPageSize);
  const getDepartmentName = (id) => departmentNames.get(id) || 'Chưa xác định';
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

  const openDraft = async (item) => {
    setDraftDepartment(item);
    setDraft(null);
    setDraftEmployeeFilter(null);
    setDraftDateFilter(null);
    setDraftPage(1);
    setDraftLoading(true);
    try {
      setDraft(await timesheetApi.getDepartmentDraft(period.id, item.departmentId));
    } catch (err) {
      message.error(getErrorMessage(err, UI_MESSAGES.timesheet.draftLoadFailed));
    } finally {
      setDraftLoading(false);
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
    }
  };

  const lockCompany = () => {
    const action = () => runAction(
      () => timesheetApi.lockCompany(period.id, unconfirmedDepartments.length > 0),
      unconfirmedDepartments.length > 0
        ? 'Đã khóa bảng công. Các phòng ban chưa xác nhận được ghi nhận trong lịch sử thao tác.'
        : 'Đã khóa bảng công kỳ.',
    );
    if (unconfirmedDepartments.length > 0) {
      Modal.confirm({
        title: 'Khóa bảng công khi còn phòng ban chưa xác nhận?',
        content: <div className="space-y-2">
          <p>Còn {unconfirmedDepartments.length} phòng ban chưa xác nhận hoặc đã trả lại bảng công.</p>
          <p>Khi tiếp tục, bạn chịu trách nhiệm khóa kỳ với dữ liệu hiện có. Snapshot này sẽ được dùng để tính lương; sai sót có thể cần mở kỳ và lập phiên bản điều chỉnh theo quy trình.</p>
          <ul className="list-inside list-disc">{unconfirmedDepartments.map((item) => <li key={item.id}>{getDepartmentName(item.departmentId)}</li>)}</ul>
        </div>,
        okText: 'Tôi hiểu rủi ro, vẫn khóa',
        cancelText: 'Quay lại',
        okButtonProps: { danger: true },
        onOk: action,
      });
      return;
    }
    Modal.confirm({
      title: 'Khóa bảng công kỳ này?',
      content: 'Kỳ không có ngày khóa cố định. Chỉ khóa sau khi đã đối soát: hệ thống sẽ chụp dữ liệu hiện có của kỳ làm snapshot tính lương; các yêu cầu bổ sung hoặc điều chỉnh thuộc kỳ này có thể bị chặn.',
      okText: 'Khóa bảng công',
      cancelText: 'Hủy',
      onOk: action,
    });
  };
  return <div className="space-y-5 pb-10">
    <header className="rounded-2xl border border-slate-200 bg-white p-5">
      <div className="flex flex-wrap items-start justify-between gap-4">
        <div>
          <h1 className="flex items-center gap-2 text-xl font-bold text-slate-800"><CalendarClock size={22} className="text-indigo-600" />Bảng công kỳ</h1>
          <p className="mt-1 text-sm text-slate-500">Theo dõi số liệu công theo tháng, đối soát cùng các phòng ban rồi khóa kỳ.</p>
        </div>
        <div className="flex flex-wrap items-center gap-2">
          <Select aria-label="Chọn tháng" value={month} options={months} onChange={setMonth} className="w-28" />
          <Select aria-label="Chọn năm" value={year} options={years.map((value) => ({ value, label: String(value) }))} onChange={setYear} className="w-24" />
          <button type="button" onClick={load} disabled={loading} aria-label="Làm mới bảng công kỳ" className="rounded-lg border border-slate-300 p-2 text-slate-600 hover:bg-slate-50 disabled:opacity-50"><RefreshCw size={17} className={loading ? 'animate-spin' : ''} /></button>
        </div>
      </div>
      {period && <div className="mt-4 flex flex-wrap items-center justify-between gap-3 border-t border-slate-100 pt-4 text-sm">
        <p>Trạng thái: <span className="font-semibold text-slate-800">{getTimesheetStatusLabel(period.status)}</span></p>
        <div className="flex gap-2">
          {canLock && period.status !== 'LOCKED' && <button type="button" disabled={busy} onClick={lockCompany} className="rounded-lg bg-indigo-600 px-3 py-2 font-medium text-white disabled:opacity-50">Khóa bảng công</button>}
          {canUnlock && period.status === 'LOCKED' && <Popconfirm title="Mở lại bảng công kỳ này?" onConfirm={() => runAction(() => timesheetApi.unlock(period.id), 'Đã mở lại bảng công kỳ.')}><button type="button" disabled={busy} className="rounded-lg border border-amber-300 px-3 py-2 font-medium text-amber-800 disabled:opacity-50">Mở lại bảng công</button></Popconfirm>}
        </div>
      </div>}
    </header>

    <section className="grid gap-4 rounded-xl border border-sky-200 bg-sky-50 p-4 text-sm text-sky-950 md:grid-cols-2">
      <div className="flex items-start gap-3">
        <CalendarClock size={18} className="mt-0.5 shrink-0 text-sky-700" />
        <div>
          <p className="font-semibold">Tự động bổ sung kỳ công còn thiếu</p>
          <p className="mt-1 text-sky-800">Trạng thái tháng {month}/{year}: {period ? getTimesheetStatusLabel(period.status) : 'chưa có kỳ'}. Hệ thống tạo các kỳ từ tháng có dữ liệu công đầu tiên đến tháng hiện tại.</p>
        </div>
      </div>
      <div className="border-t border-sky-200 pt-3 md:border-l md:border-t-0 md:pl-4 md:pt-0">
        <p className="font-semibold">Chốt công sau khi đối soát</p>
        <p className="mt-1 text-sky-800">Cột Note hiển thị nhãn ngắn theo dữ liệu đơn từ, lịch nghỉ/làm bù và chấm công. Không có ngày khóa cố định; người có quyền chủ động khóa sau đối soát.</p>
      </div>
    </section>

    {error && <p role="alert" className="rounded-xl border border-red-200 bg-red-50 p-4 text-sm text-red-700">{error}</p>}
    {!loading && !error && !period && <div className="rounded-xl border border-slate-200 bg-white p-5 text-sm text-slate-600">
      <p className="font-medium text-slate-800">Chưa có kỳ công cho tháng {month}/{year}.</p>
      <p className="mt-1 text-slate-500">Hệ thống tự bổ sung kỳ từ tháng có dữ liệu công đầu tiên đến tháng hiện tại. Nếu cần xem tháng trước mốc dữ liệu này, người có quyền có thể khởi tạo riêng.</p>
      {canLock && <button type="button" disabled={busy} onClick={() => runAction(() => timesheetApi.createPeriod(month, year), 'Đã khởi tạo kỳ công.')} className="mt-3 rounded-lg bg-indigo-600 px-3 py-2 font-medium text-white disabled:opacity-50">Khởi tạo kỳ {month}/{year}</button>}
    </div>}

    {period && <section className="overflow-x-auto rounded-2xl border border-slate-200 bg-white">
      <div className="p-5"><h2 className="font-semibold text-slate-800">Xác nhận theo phòng ban</h2></div>
      <table className="w-full min-w-[620px] text-left text-sm">
        <thead className="bg-slate-50 text-slate-600"><tr><th className="px-4 py-3">Phòng ban</th><th className="px-4 py-3">Trạng thái</th><th className="px-4 py-3">Ghi chú</th><th className="px-4 py-3">Thao tác</th></tr></thead>
        <tbody className="divide-y divide-slate-100">{confirmations.map((item) => <tr key={item.id}>
          <td className="px-4 py-3 font-medium" title={getDepartmentName(item.departmentId)}>{getDepartmentName(item.departmentId)}</td>
          <td className="px-4 py-3">{getTimesheetConfirmStatusLabel(item.status)}</td>
          <td className="max-w-64 truncate px-4 py-3" title={item.note || ''}>{item.note || '—'}</td>
          <td className="px-4 py-3"><div className="flex gap-2">
            <button type="button" disabled={draftLoading} onClick={() => openDraft(item)} className="rounded-lg border border-indigo-300 px-3 py-1.5 text-indigo-700 disabled:opacity-50">
              {canConfirm && item.status !== 'CONFIRMED' && period.status !== 'LOCKED' ? 'Xem & Xác nhận' : 'Xem số liệu'}
            </button>
            {canReject && item.status !== 'REJECTED' && period.status !== 'LOCKED' && <button type="button" disabled={busy} onClick={() => { setRejectedDepartment(item); setRejectionReason(''); }} className="rounded-lg border border-rose-300 px-3 py-1.5 text-rose-700 disabled:opacity-50">Trả lại</button>}
          </div></td>
        </tr>)}</tbody>
      </table>
      {confirmations.length === 0 && <p className="p-5 text-sm text-slate-500">Chưa có phòng ban cần xác nhận trong kỳ này.</p>}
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
      <p className="mb-3 text-sm text-slate-600">Phòng ban: {getDepartmentName(rejectedDepartment?.departmentId)}</p>
      <label htmlFor="timesheet-rejection-reason" className="mb-2 block text-sm font-medium text-slate-700">Lý do trả lại</label>
      <Input.TextArea id="timesheet-rejection-reason" rows={4} maxLength={500} showCount value={rejectionReason} onChange={(event) => setRejectionReason(event.target.value)} placeholder="Nêu rõ số liệu hoặc chứng từ cần rà soát" />
    </Modal>

    <Modal
      title={`Số liệu công nháp: ${getDepartmentName(draftDepartment?.departmentId)}`}
      width="min(1200px, calc(100vw - 32px))"
      open={draftDepartment !== null}
      onCancel={() => { if (!busy) { setDraftDepartment(null); setDraft(null); } }}
      footer={draft && canConfirm && draftDepartment?.status !== 'CONFIRMED' && period?.status !== 'LOCKED' ? <button type="button" disabled={busy} onClick={async () => { if (await runAction(() => timesheetApi.confirmDepartment(period.id, draftDepartment.departmentId), 'Đã xác nhận công phòng ban.')) { setDraftDepartment(null); setDraft(null); } }} className="rounded-lg bg-emerald-600 px-4 py-2 text-white disabled:opacity-50">Xác nhận bảng công</button> : null}
      destroyOnHidden
    >
      {draftLoading && <p className="text-sm text-slate-500">Đang tải số liệu công nháp...</p>}
      {!draftLoading && !draft && <p className="text-sm text-rose-700">Không tải được số liệu. Vui lòng thử lại.</p>}
      {draft && <div className="grid grid-cols-2 gap-3 text-sm text-slate-700">
        <p>Ngày tổng hợp: {formatLocalDate(draft.asOfDate)}</p>
        <p>Phiên bản: {draft.revisionNumber ?? '—'}</p>
        <p>Ca đã phân: {draft.scheduledShifts ?? 0}</p>
        <p>Ca có chấm công: {draft.recordedShifts ?? 0}</p>
        <p>Ca nghỉ đã duyệt: {draft.approvedLeaveShifts ?? 0}</p>
        <p>Ca vắng: {draft.absentShifts ?? 0}</p>
        <p>Ca chưa giải quyết: {draft.unresolvedShifts ?? 0}</p>
        <p>Chấm công chưa khớp ca: {draft.unmatchedAttendances ?? 0}</p>
        <p>Giờ theo lịch: {draft.scheduledHours ?? 0}</p>
        <p>Giờ đã ghi nhận: {draft.recordedHours ?? 0}</p>
        <p>Giờ làm thêm: {draft.overtimeHours ?? 0}</p>
      </div>}
      {draft && <div className="mt-5">
        <div className="mb-3 flex flex-wrap items-end justify-between gap-3">
          <h3 className="text-sm font-semibold text-slate-800">Chi tiết công nhân viên</h3>
          <div className="flex flex-wrap items-end gap-2">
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
          </div>
        </div>
        <div className="overflow-x-auto rounded-lg border border-slate-200">
          <table className="w-full min-w-[1280px] text-left text-xs text-slate-700">
            <thead className="bg-slate-50 text-slate-600"><tr>
                <th className="px-3 py-2">Nhân viên</th><th className="px-3 py-2">Ngày</th><th className="px-3 py-2">Ca lịch</th>
              <th className="px-3 py-2">Đã ghi nhận</th><th className="px-3 py-2">Nghỉ duyệt</th>
              <th className="px-3 py-2">Vắng</th><th className="px-3 py-2">Chưa xử lý</th>
              <th className="px-3 py-2">Lệch ca</th><th className="px-3 py-2">Giờ lịch</th>
              <th className="px-3 py-2">Giờ làm</th><th className="px-3 py-2">Giờ OT</th><th className="min-w-40 px-3 py-2">Note</th>
            </tr></thead>
            <tbody className="divide-y divide-slate-100">{visibleDraftLines.map((item) => <tr key={`${item.userId}-${item.workDate}`}>
                <td className="whitespace-nowrap px-3 py-2 font-medium">{item.employeeName || 'Chưa xác định'}</td>
              <td className="whitespace-nowrap px-3 py-2 font-medium">{formatLocalDate(item.workDate)}</td>
              <td className="px-3 py-2">{item.scheduledShifts}</td><td className="px-3 py-2">{item.recordedShifts}</td>
              <td className="px-3 py-2">{item.approvedLeaveShifts}</td><td className="px-3 py-2">{item.absentShifts}</td>
              <td className="px-3 py-2">{item.unresolvedShifts}</td><td className="px-3 py-2">{item.unmatchedAttendances}</td>
              <td className="px-3 py-2">{item.scheduledHours}</td><td className="px-3 py-2">{item.recordedHours}</td>
              <td className="px-3 py-2">{item.overtimeHours}</td>
              <td className="whitespace-normal px-3 py-2">{(item.notes || []).join(', ')}</td>
            </tr>)}</tbody>
          </table>
          {filteredDraftLines.length === 0 && <p className="p-4 text-sm text-slate-500">Không có dữ liệu phù hợp bộ lọc.</p>}
        </div>
        {filteredDraftLines.length > 0 && <div className="mt-3 flex items-center justify-between text-xs text-slate-600">
          <span>Hiển thị {(draftPage - 1) * draftPageSize + 1}–{Math.min(draftPage * draftPageSize, filteredDraftLines.length)} / {filteredDraftLines.length} dòng</span>
          <div className="flex items-center gap-2">
            <button type="button" disabled={draftPage <= 1} onClick={() => setDraftPage((page) => page - 1)} className="rounded border px-2 py-1 disabled:opacity-40">Trước</button>
            <span>{draftPage} / {draftPageCount}</span>
            <button type="button" disabled={draftPage >= draftPageCount} onClick={() => setDraftPage((page) => page + 1)} className="rounded border px-2 py-1 disabled:opacity-40">Tiếp</button>
          </div>
        </div>}
      </div>}
      {draft && <p className="mt-4 text-xs text-slate-500">Đây là số liệu tạm tại thời điểm xem, chưa phải bảng công đã khóa.</p>}
    </Modal>

    {period && canReadLines && <section className="overflow-x-auto rounded-2xl border border-slate-200 bg-white">
      <div className="p-5"><h2 className="font-semibold text-slate-800">Số liệu công theo phòng ban</h2></div>
      <table className="w-full min-w-[650px] text-left text-sm">
        <thead className="bg-slate-50 text-slate-600"><tr><th className="px-4 py-3">Phòng ban</th><th className="px-4 py-3">Giờ chuẩn</th><th className="px-4 py-3">Giờ thực tế</th><th className="px-4 py-3">Đi muộn (phút)</th><th className="px-4 py-3">Giờ làm thêm</th></tr></thead>
        <tbody className="divide-y divide-slate-100">{lineTotals.map((item) => <tr key={item.departmentId}><td className="px-4 py-3" title={getDepartmentName(item.departmentId)}>{getDepartmentName(item.departmentId)}</td><td className="px-4 py-3">{item.standardHours}</td><td className="px-4 py-3">{item.actualHours}</td><td className="px-4 py-3">{item.lateMinutes}</td><td className="px-4 py-3">{item.otHours}</td></tr>)}</tbody>
      </table>
      {lines.length === 0 && <p className="p-5 text-sm text-slate-500">Chưa có số liệu công trong kỳ này.</p>}
    </section>}
  </div>;
};

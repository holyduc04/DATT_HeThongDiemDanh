import React, { useCallback, useEffect, useMemo, useState } from 'react';
import { App as AntdApp, Popconfirm, Select } from 'antd';
import { CalendarClock, RefreshCw } from 'lucide-react';
import { timesheetApi } from '../../api/timesheetApi';
import { departmentApi } from '../../api/departmentApi';
import { useAuth } from '../../context/AuthContext';
import { getTimesheetStatusLabel, getTimesheetConfirmStatusLabel } from '../../utils/displayLabels';

const currentDate = new Date();
const months = Array.from({ length: 12 }, (_, index) => ({ value: index + 1, label: `Tháng ${index + 1}` }));
const years = Array.from({ length: 5 }, (_, index) => currentDate.getFullYear() - 2 + index);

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
        departmentApi.getAllDepartments().catch(() => []),
      ]);
      setConfirmations(Array.isArray(nextConfirmations) ? nextConfirmations : []);
      setLines(Array.isArray(nextLines) ? nextLines : []);
      setDepartments(Array.isArray(nextDepartments) ? nextDepartments : []);
    } catch {
      setPeriod(null);
      setConfirmations([]);
      setLines([]);
      setError('Không thể tải kỳ công. Vui lòng thử lại.');
    } finally {
      setLoading(false);
    }
  }, [month, year, canReadLines]);

  useEffect(() => { load(); }, [load]);

  const departmentNames = useMemo(() => new Map(departments.map((item) => [item.id, item.departmentName])), [departments]);
  const getDepartmentName = (id) => departmentNames.get(id) || 'Chưa xác định';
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
    } catch {
      message.error('Không thể xử lý kỳ công. Vui lòng kiểm tra điều kiện nghiệp vụ và thử lại.');
    } finally {
      setBusy(false);
    }
  };

  return <div className="space-y-5 pb-10">
    <header className="rounded-2xl border border-slate-200 bg-white p-5">
      <div className="flex flex-wrap items-start justify-between gap-4">
        <div>
          <h1 className="flex items-center gap-2 text-xl font-bold text-slate-800"><CalendarClock size={22} className="text-indigo-600" />Bảng công kỳ</h1>
          <p className="mt-1 text-sm text-slate-500">Xác nhận công phòng ban và khóa kỳ theo quyền được cấp.</p>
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
          {canLock && period.status !== 'LOCKED' && <Popconfirm title="Khóa bảng công kỳ này?" onConfirm={() => runAction(() => timesheetApi.lockCompany(period.id), 'Đã khóa bảng công kỳ.')}><button type="button" disabled={busy} className="rounded-lg bg-indigo-600 px-3 py-2 font-medium text-white disabled:opacity-50">Khóa bảng công</button></Popconfirm>}
          {canUnlock && period.status === 'LOCKED' && <Popconfirm title="Mở lại bảng công kỳ này?" onConfirm={() => runAction(() => timesheetApi.unlock(period.id), 'Đã mở lại bảng công kỳ.')}><button type="button" disabled={busy} className="rounded-lg border border-amber-300 px-3 py-2 font-medium text-amber-800 disabled:opacity-50">Mở lại bảng công</button></Popconfirm>}
        </div>
      </div>}
    </header>

    {error && <p role="alert" className="rounded-xl border border-red-200 bg-red-50 p-4 text-sm text-red-700">{error}</p>}
    {!loading && !error && !period && <p className="rounded-xl border border-slate-200 bg-white p-5 text-sm text-slate-600">Chưa có bảng công cho kỳ đã chọn.</p>}

    {period && <section className="overflow-x-auto rounded-2xl border border-slate-200 bg-white">
      <div className="p-5"><h2 className="font-semibold text-slate-800">Xác nhận theo phòng ban</h2></div>
      <table className="w-full min-w-[620px] text-left text-sm">
        <thead className="bg-slate-50 text-slate-600"><tr><th className="px-4 py-3">Phòng ban</th><th className="px-4 py-3">Trạng thái</th><th className="px-4 py-3">Ghi chú</th><th className="px-4 py-3">Thao tác</th></tr></thead>
        <tbody className="divide-y divide-slate-100">{confirmations.map((item) => <tr key={item.id}>
          <td className="px-4 py-3 font-medium" title={getDepartmentName(item.departmentId)}>{getDepartmentName(item.departmentId)}</td>
          <td className="px-4 py-3">{getTimesheetConfirmStatusLabel(item.status)}</td>
          <td className="max-w-64 truncate px-4 py-3" title={item.note || ''}>{item.note || '—'}</td>
          <td className="px-4 py-3"><div className="flex gap-2">
            {canConfirm && item.status !== 'CONFIRMED' && period.status !== 'LOCKED' && <Popconfirm title="Xác nhận công phòng ban này?" onConfirm={() => runAction(() => timesheetApi.confirmDepartment(period.id, item.departmentId), 'Đã xác nhận công phòng ban.')}><button type="button" disabled={busy} className="rounded-lg bg-emerald-600 px-3 py-1.5 text-white disabled:opacity-50">Xác nhận</button></Popconfirm>}
            {canReject && item.status !== 'REJECTED' && period.status !== 'LOCKED' && <Popconfirm title="Trả lại bảng công phòng ban này?" onConfirm={() => runAction(() => timesheetApi.rejectDepartment(period.id, item.departmentId), 'Đã trả lại bảng công phòng ban.')}><button type="button" disabled={busy} className="rounded-lg border border-rose-300 px-3 py-1.5 text-rose-700 disabled:opacity-50">Trả lại</button></Popconfirm>}
            {!canConfirm && !canReject && '—'}
          </div></td>
        </tr>)}</tbody>
      </table>
      {confirmations.length === 0 && <p className="p-5 text-sm text-slate-500">Chưa có phòng ban cần xác nhận trong kỳ này.</p>}
    </section>}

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

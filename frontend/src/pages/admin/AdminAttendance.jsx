import React, { useCallback, useEffect, useState } from 'react';
import { DatePicker, Popconfirm, App as AntdApp } from 'antd';
import dayjs from 'dayjs';
import { Clock, RefreshCw } from 'lucide-react';
import { reportApi } from '../../api/reportApi';
import { attendanceApi } from '../../api/attendanceApi';
import { getErrorMessage, UI_MESSAGES } from '../../api/axiosClient';
import { useAuth } from '../../context/AuthContext';
import { getAttendanceStatusLabel } from '../../utils/displayLabels';
import { VerificationQueuePanel } from '../../components/attendance/VerificationQueuePanel';

export const AdminAttendance = () => {
  const { message } = AntdApp.useApp();
  const { hasPermission, hasAnyPermission } = useAuth();
  const canRead = hasAnyPermission(['attendance:read', 'attendance:read_all', 'attendance:read_dept', 'attendance:read_scope']);
  const canApproveRemote = hasPermission('attendance:approve_remote');
  const canReadQueue = canRead || hasAnyPermission(['attendance:approve_remote', 'attendance:manual_checkout']);
  const canReviewQueue = hasAnyPermission(['attendance:approve_remote', 'attendance:manual_checkout']);
  const [date, setDate] = useState(dayjs());
  const [records, setRecords] = useState([]);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState('');
  const [pending, setPending] = useState([]);
  const [pendingError, setPendingError] = useState('');
  const [submittingId, setSubmittingId] = useState(null);

  const load = useCallback(async () => {
    if (!canRead) return;
    setLoading(true);
    setError('');
    try {
      const data = await reportApi.getDailyRecords({ date: date.format('YYYY-MM-DD') });
      setRecords(Array.isArray(data) ? data : []);
    } catch (err) {
      setRecords([]);
      setError(getErrorMessage(err, UI_MESSAGES.attendance.loadDailyFailed));
    } finally {
      setLoading(false);
    }
  }, [date, canRead]);

  const loadPending = useCallback(async () => {
    if (!canApproveRemote) return;
    setPendingError('');
    try {
      const data = await attendanceApi.getPendingRemote();
      setPending(Array.isArray(data) ? data : []);
    } catch (err) {
      setPending([]);
      setPendingError(getErrorMessage(err, UI_MESSAGES.attendance.loadPendingRemoteFailed));
    }
  }, [canApproveRemote]);

  const decideRemote = async (id, action) => {
    setSubmittingId(id);
    try {
      await attendanceApi.approveRemote(id, action);
      message.success(action === 'APPROVED' ? 'Đã duyệt yêu cầu.' : 'Đã từ chối yêu cầu.');
      await loadPending();
      if (canRead) await load();
    } catch (err) {
      message.error(getErrorMessage(err, UI_MESSAGES.attendance.decideRemoteFailed));
    } finally {
      setSubmittingId(null);
    }
  };

  useEffect(() => { load(); }, [load]);
  useEffect(() => { loadPending(); }, [loadPending]);

  return (
    <div className="space-y-4 pb-10">
      <div className="flex flex-wrap items-center justify-between gap-3 rounded-2xl border border-slate-200 bg-white p-5">
        <div>
          <h1 className="flex items-center gap-2 text-xl font-bold text-slate-800"><Clock size={21} className="text-indigo-600" />Chấm công</h1>
          <p className="mt-1 text-sm text-slate-500">Bản ghi và yêu cầu chấm công trong phạm vi được cấp quyền.</p>
        </div>
        {canRead && <div className="flex items-center gap-2">
          <DatePicker value={date} onChange={(value) => value && setDate(value)} format="DD/MM/YYYY" aria-label="Chọn ngày chấm công" />
          <button type="button" onClick={load} disabled={loading} aria-label="Làm mới bảng chấm công" className="rounded-lg border border-slate-300 p-2 text-slate-600 hover:bg-slate-50 disabled:opacity-50"><RefreshCw size={17} className={loading ? 'animate-spin' : ''} /></button>
        </div>}
      </div>
      {canApproveRemote && <section className="rounded-2xl border border-slate-200 bg-white p-5">
        <div className="flex items-center justify-between gap-3"><h2 className="text-base font-semibold text-slate-800">Chờ duyệt chấm công từ xa ({pending.length})</h2><button type="button" onClick={loadPending} className="text-sm text-indigo-700 hover:underline">Làm mới</button></div>
        {pendingError && <p role="alert" className="mt-3 text-sm text-red-700">{pendingError}</p>}
        {!pendingError && pending.length === 0 && <p className="mt-3 text-sm text-slate-500">Không có yêu cầu chờ duyệt.</p>}
        <div className="mt-3 divide-y divide-slate-100">{pending.map((item) => {
          const isRemoteCheckout = item.status === 'PENDING_REMOTE_CHECKOUT';
          const isOverdue = item.date && dayjs().diff(dayjs(item.date), 'hour') >= 48;
          const formatTs = (ts) => (ts ? dayjs(ts).format('HH:mm') : '--:--');
          return <div key={item.id} className="flex flex-wrap items-center justify-between gap-3 py-3 text-sm">
            <div className="space-y-1">
              <div className="flex flex-wrap items-center gap-2">
                <p className="font-medium text-slate-800" title={item.user?.fullName}>{item.user?.fullName || 'Chưa xác định'}</p>
                <span className={`inline-flex rounded-md px-2 py-0.5 text-[11px] font-medium ${isRemoteCheckout ? 'bg-indigo-50 text-indigo-700' : 'bg-amber-50 text-amber-700'}`}>
                  {isRemoteCheckout ? 'Check-out từ xa chờ duyệt' : (item.checkOutTime ? 'Làm từ xa chờ duyệt (Đã ra ca)' : 'Vào ca từ xa chờ duyệt')}
                </span>
                {isOverdue && <span className="inline-flex rounded-md bg-rose-50 px-2 py-0.5 text-[11px] font-medium text-rose-700">Quá hạn duyệt (&gt;48h)</span>}
              </div>
              <p className="text-xs text-slate-500">
                Ngày {item.date || '—'} · {formatTs(item.checkInTime)} → {formatTs(item.checkOutTime)}
                {item.shift?.shiftName ? ` · ${item.shift.shiftName}` : ''}
              </p>
              <p className="text-slate-600" title={item.note}>{item.note || 'Không có ghi chú'}</p>
            </div>
            <div className="flex gap-2"><Popconfirm title="Duyệt yêu cầu này?" onConfirm={() => decideRemote(item.id, 'APPROVED')}><button type="button" disabled={submittingId === item.id} className="rounded-lg bg-emerald-600 px-3 py-1.5 text-white disabled:opacity-50">Duyệt</button></Popconfirm><Popconfirm title="Từ chối yêu cầu này?" onConfirm={() => decideRemote(item.id, 'REJECTED')}><button type="button" disabled={submittingId === item.id} className="rounded-lg border border-red-300 px-3 py-1.5 text-red-700 disabled:opacity-50">Từ chối</button></Popconfirm></div>
          </div>;
        })}</div>
      </section>}
      <VerificationQueuePanel
        date={date}
        canReadQueue={canReadQueue}
        canReviewQueue={canReviewQueue}
        onAttendanceMutated={load}
      />
      {canRead && <>
      {error && <div role="alert" className="rounded-xl border border-red-200 bg-red-50 p-4 text-sm text-red-700">{error}</div>}
      <div className="overflow-x-auto rounded-2xl border border-slate-200 bg-white">
        <table className="w-full min-w-[650px] text-left text-sm">
          <thead className="bg-slate-50 text-slate-600"><tr><th className="px-4 py-3">Nhân viên</th><th className="px-4 py-3">Phòng ban</th><th className="px-4 py-3">Vào ca</th><th className="px-4 py-3">Tan ca</th><th className="px-4 py-3">Trạng thái</th></tr></thead>
          <tbody className="divide-y divide-slate-100">
            {records.map((record) => <tr key={record.id}>
              <td className="px-4 py-3 font-medium text-slate-800" title={record.name}>{record.name || '—'}</td>
              <td className="px-4 py-3 text-slate-600" title={record.department}>{record.department || '—'}</td>
              <td className="px-4 py-3 text-slate-600">{record.checkInTime || '—'}</td>
              <td className="px-4 py-3 text-slate-600">{record.checkOutTime || '—'}</td>
              <td className="px-4 py-3 text-slate-600">{record.status ? getAttendanceStatusLabel(record.status) : '—'}</td>
            </tr>)}
            {!loading && !error && records.length === 0 && <tr><td colSpan={5} className="px-4 py-10 text-center text-slate-500">Chưa có bản ghi trong ngày này.</td></tr>}
            {loading && <tr><td colSpan={5} className="px-4 py-10 text-center text-slate-500">Đang tải bảng chấm công...</td></tr>}
          </tbody>
        </table>
      </div>
      </>}
    </div>
  );
};

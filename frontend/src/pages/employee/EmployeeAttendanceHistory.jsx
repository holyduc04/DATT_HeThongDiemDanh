import React, { useCallback, useEffect, useState } from 'react';
import { History, RefreshCw } from 'lucide-react';
import { reportApi } from '../../api/reportApi';
import { getAttendanceStatusLabel } from '../../utils/displayLabels';

export const EmployeeAttendanceHistory = () => {
  const [records, setRecords] = useState([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');

  const load = useCallback(async () => {
    setLoading(true);
    setError('');
    try {
      const data = await reportApi.getPersonalHistory();
      setRecords(Array.isArray(data) ? data : []);
    } catch {
      setError('Không tải được lịch sử chấm công. Vui lòng thử lại.');
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => { load(); }, [load]);

  return <section className="space-y-5">
    <div className="flex flex-wrap items-start justify-between gap-3">
      <div>
        <div className="flex items-center gap-2 text-indigo-700"><History size={22} /><h1 className="text-xl font-bold text-slate-900">Lịch sử chấm công</h1></div>
        <p className="mt-1 text-sm text-slate-500">30 bản ghi gần đây của bạn.</p>
      </div>
      <button type="button" onClick={load} className="inline-flex items-center gap-2 rounded-lg border border-slate-200 bg-white px-3 py-2 text-sm text-slate-700 hover:bg-slate-50"><RefreshCw size={16} /> Làm mới</button>
    </div>
    <div className="overflow-hidden rounded-2xl border border-slate-200 bg-white shadow-sm">
      {error && <div role="alert" className="m-4 rounded-lg bg-red-50 p-3 text-sm text-red-700">{error}</div>}
      {loading ? <p className="p-8 text-center text-sm text-slate-500">Đang tải lịch sử...</p> : records.length === 0 ? <p className="p-8 text-center text-sm text-slate-500">Chưa có bản ghi chấm công.</p> : (
        <div className="overflow-x-auto"><table className="w-full min-w-[550px] text-left text-sm">
          <thead className="bg-slate-50 text-xs font-semibold text-slate-600"><tr><th className="px-5 py-3">Ngày</th><th className="px-5 py-3">Vào ca</th><th className="px-5 py-3">Tan ca</th><th className="px-5 py-3">Trạng thái</th></tr></thead>
          <tbody className="divide-y divide-slate-100">{records.map((item) => <tr key={item.id} className="text-slate-700"><td className="px-5 py-3 font-medium">{item.date || '—'}</td><td className="px-5 py-3">{item.checkInTime || '—'}</td><td className="px-5 py-3">{item.checkOutTime || '—'}</td><td className="px-5 py-3">{getAttendanceStatusLabel(item.status)}</td></tr>)}</tbody>
        </table></div>
      )}
    </div>
  </section>;
};

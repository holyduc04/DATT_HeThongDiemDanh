import React, { useCallback, useEffect, useState } from 'react';
import { Clock, RefreshCw } from 'lucide-react';
import { shiftApi } from '../../api/shiftApi';

export const ShiftCatalog = () => {
  const [shifts, setShifts] = useState([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState(false);

  const loadShifts = useCallback(async () => {
    setLoading(true);
    setError(false);
    try {
      setShifts(await shiftApi.getAllShifts() || []);
    } catch {
      setShifts([]);
      setError(true);
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => { loadShifts(); }, [loadShifts]);

  return (
    <div className="space-y-5 pb-12">
      <header className="bg-white p-5 rounded-2xl border border-slate-200 shadow-xs">
        <h2 className="text-xl font-bold text-slate-800 flex items-center gap-2">
          <Clock className="text-indigo-600" size={22} /> Khung giờ ca
        </h2>
        <p className="text-sm text-slate-500 mt-1">Danh mục khung giờ làm việc hiện có.</p>
      </header>
      {loading ? (
        <p role="status" className="text-slate-600">Đang tải danh mục ca làm việc...</p>
      ) : error ? (
        <div role="alert" className="bg-red-50 border border-red-200 rounded-xl p-4 text-red-800">
          <p>Không thể tải danh mục ca làm việc.</p>
          <button type="button" onClick={loadShifts} className="mt-2 inline-flex items-center gap-2 underline">
            <RefreshCw size={16} /> Thử lại
          </button>
        </div>
      ) : shifts.length === 0 ? (
        <p className="bg-white border border-slate-200 rounded-xl p-5 text-slate-600">Chưa có ca làm việc nào.</p>
      ) : (
        <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-4">
          {shifts.map((shift) => (
            <article key={shift.id} className="bg-white border border-slate-200 rounded-xl p-5">
              <h3 className="font-semibold text-slate-800 break-words" title={shift.shiftName}>{shift.shiftName}</h3>
              <p className="mt-3 text-sm text-slate-600">Bắt đầu: <time>{shift.startTime}</time></p>
              <p className="text-sm text-slate-600">Kết thúc: <time>{shift.endTime}</time></p>
            </article>
          ))}
        </div>
      )}
    </div>
  );
};

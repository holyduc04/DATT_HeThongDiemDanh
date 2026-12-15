import React, { useCallback, useEffect, useMemo, useState } from 'react';
import { Calendar, ChevronLeft, ChevronRight, History, RefreshCw } from 'lucide-react';
import { reportApi } from '../../api/reportApi';
import { getAttendanceStatusLabel } from '../../utils/displayLabels';

const WEEKDAY_VI = ['CN', 'T2', 'T3', 'T4', 'T5', 'T6', 'T7'];

const formatDateWithWeekday = (isoDate) => {
  if (!isoDate) return '—';
  const parts = isoDate.split('-');
  if (parts.length !== 3) return isoDate;
  const d = new Date(Number(parts[0]), Number(parts[1]) - 1, Number(parts[2]));
  const wd = Number.isNaN(d.getTime()) ? '' : `${WEEKDAY_VI[d.getDay()]}, `;
  return `${wd}${parts[2]}/${parts[1]}/${parts[0]}`;
};

const getStatusBadgeClass = (status) => {
  switch (status) {
    case 'ON_TIME':
    case 'REMOTE':
      return 'bg-emerald-50 text-emerald-700 border-emerald-200';
    case 'LATE':
    case 'EARLY_LEAVE':
    case 'LATE_AND_EARLY_LEAVE':
    case 'HALF_DAY':
      return 'bg-amber-50 text-amber-700 border-amber-200';
    case 'ABSENT':
    case 'FORGOT_CHECKOUT':
    case 'REJECTED':
      return 'bg-rose-50 text-rose-700 border-rose-200';
    case 'APPROVED_LEAVE':
    case 'PENDING_REMOTE':
      return 'bg-sky-50 text-sky-700 border-sky-200';
    case 'DAY_OFF':
      return 'bg-slate-100 text-slate-500 border-slate-200';
    case 'NOT_CHECKED_IN':
    default:
      return 'bg-slate-50 text-slate-600 border-slate-200';
  }
};

export const EmployeeAttendanceHistory = () => {
  const now = new Date();
  const currentMonth = now.getMonth() + 1;
  const currentYear = now.getFullYear();

  const [month, setMonth] = useState(currentMonth);
  const [year, setYear] = useState(currentYear);
  const [minStartDate, setMinStartDate] = useState(null);
  const [showDayOff, setShowDayOff] = useState(false);
  const [records, setRecords] = useState([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');

  const minBounds = useMemo(() => {
    if (!minStartDate) return null;
    const parts = minStartDate.split('-');
    if (parts.length !== 3) return null;
    return { year: Number(parts[0]), month: Number(parts[1]), day: Number(parts[2]) };
  }, [minStartDate]);

  const isAtOrBeforeMinMonth = Boolean(
    minBounds && (year < minBounds.year || (year === minBounds.year && month <= minBounds.month))
  );
  const isCurrentOrFutureMonth =
    year > currentYear || (year === currentYear && month >= currentMonth);

  const load = useCallback(async () => {
    setLoading(true);
    setError('');
    try {
      const data = await reportApi.getPersonalHistory({ month, year });
      const list = Array.isArray(data) ? data : [];
      setRecords(list);
      const foundStart = list.find((item) => item.employmentStartDate)?.employmentStartDate;
      if (foundStart) {
        setMinStartDate((prev) => prev || foundStart);
      }
    } catch {
      setError('Không tải được lịch sử chấm công. Vui lòng thử lại.');
    } finally {
      setLoading(false);
    }
  }, [month, year]);

  useEffect(() => {
    load();
  }, [load]);

  const handlePrevMonth = () => {
    if (isAtOrBeforeMinMonth) return;
    if (month === 1) {
      setMonth(12);
      setYear((y) => y - 1);
    } else {
      setMonth((m) => m - 1);
    }
  };

  const handleNextMonth = () => {
    if (isCurrentOrFutureMonth) return;
    if (month === 12) {
      setMonth(1);
      setYear((y) => y + 1);
    } else {
      setMonth((m) => m + 1);
    }
  };

  const summary = useMemo(() => {
    let checkedIn = 0;
    let lateOrEarly = 0;
    let approvedLeave = 0;
    let absentOrForgot = 0;
    records.forEach((item) => {
      if (item.checkInTime) checkedIn += 1;
      if (['LATE', 'EARLY_LEAVE', 'LATE_AND_EARLY_LEAVE'].includes(item.status)) {
        lateOrEarly += 1;
      } else if (item.status === 'APPROVED_LEAVE') {
        approvedLeave += 1;
      } else if (['ABSENT', 'FORGOT_CHECKOUT'].includes(item.status)) {
        absentOrForgot += 1;
      }
    });
    return { checkedIn, lateOrEarly, approvedLeave, absentOrForgot };
  }, [records]);

  const visibleRecords = useMemo(
    () => (showDayOff ? records : records.filter((item) => item.status !== 'DAY_OFF')),
    [records, showDayOff]
  );

  const yearOptions = useMemo(() => {
    const startYear = minBounds ? minBounds.year : currentYear - 3;
    const list = [];
    for (let y = currentYear; y >= startYear; y -= 1) {
      list.push(y);
    }
    return list;
  }, [minBounds, currentYear]);

  const monthOptions = useMemo(() => {
    const minM = minBounds && year === minBounds.year ? minBounds.month : 1;
    const maxM = year === currentYear ? currentMonth : 12;
    const list = [];
    for (let m = minM; m <= maxM; m += 1) {
      list.push(m);
    }
    return list;
  }, [minBounds, year, currentYear, currentMonth]);

  const handleYearChange = (nextYear) => {
    setYear(nextYear);
    const minM = minBounds && nextYear === minBounds.year ? minBounds.month : 1;
    const maxM = nextYear === currentYear ? currentMonth : 12;
    if (month < minM) setMonth(minM);
    else if (month > maxM) setMonth(maxM);
  };

  return (
    <section className="space-y-5">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div>
          <div className="flex items-center gap-2 text-indigo-700">
            <History size={22} />
            <h1 className="text-xl font-bold text-slate-900">Lịch sử chấm công</h1>
          </div>
          <p className="mt-1 text-sm text-slate-500">
            Theo dõi chi tiết từng ngày làm việc, bao gồm cả ngày không chấm công, theo từng tháng
            {minStartDate ? ` (từ ngày tiếp nhận ${minStartDate.split('-').reverse().join('/')}).` : '.'}
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          <div className="inline-flex items-center rounded-lg border border-slate-200 bg-white p-1 shadow-xs">
            <button
              type="button"
              onClick={handlePrevMonth}
              disabled={isAtOrBeforeMinMonth}
              className="rounded-md p-1.5 text-slate-600 hover:bg-slate-100 disabled:opacity-40 disabled:cursor-not-allowed"
              title="Tháng trước"
            >
              <ChevronLeft size={16} />
            </button>
            <div className="flex items-center gap-1.5 px-2 text-sm font-medium text-slate-700">
              <Calendar size={14} className="text-indigo-600" />
              <select
                aria-label="Chọn tháng"
                value={month}
                onChange={(e) => setMonth(Number(e.target.value))}
                className="bg-transparent pr-1 outline-none cursor-pointer"
              >
                {monthOptions.map((m) => (
                  <option key={m} value={m}>
                    Tháng {m}
                  </option>
                ))}
              </select>
              <span>/</span>
              <select
                aria-label="Chọn năm"
                value={year}
                onChange={(e) => handleYearChange(Number(e.target.value))}
                className="bg-transparent outline-none cursor-pointer"
              >
                {yearOptions.map((y) => (
                  <option key={y} value={y}>
                    {y}
                  </option>
                ))}
              </select>
            </div>
            <button
              type="button"
              onClick={handleNextMonth}
              disabled={isCurrentOrFutureMonth}
              className="rounded-md p-1.5 text-slate-600 hover:bg-slate-100 disabled:opacity-40 disabled:cursor-not-allowed"
              title="Tháng sau"
            >
              <ChevronRight size={16} />
            </button>
          </div>

          <button
            type="button"
            onClick={load}
            className="inline-flex items-center gap-2 rounded-lg border border-slate-200 bg-white px-3 py-2 text-sm text-slate-700 hover:bg-slate-50"
          >
            <RefreshCw size={16} /> Làm mới
          </button>
        </div>
      </div>

      {/* Thẻ tóm tắt tháng */}
      <div className="grid grid-cols-2 gap-3 md:grid-cols-4">
        <div className="rounded-xl border border-slate-200 bg-white p-3.5">
          <p className="text-xs text-slate-500">Lượt đã chấm công</p>
          <p className="mt-1 text-xl font-bold text-emerald-700">{summary.checkedIn}</p>
        </div>
        <div className="rounded-xl border border-slate-200 bg-white p-3.5">
          <p className="text-xs text-slate-500">Đi muộn / Về sớm</p>
          <p className="mt-1 text-xl font-bold text-amber-600">{summary.lateOrEarly}</p>
        </div>
        <div className="rounded-xl border border-slate-200 bg-white p-3.5">
          <p className="text-xs text-slate-500">Nghỉ phép đã duyệt</p>
          <p className="mt-1 text-xl font-bold text-sky-600">{summary.approvedLeave}</p>
        </div>
        <div className="rounded-xl border border-slate-200 bg-white p-3.5">
          <p className="text-xs text-slate-500">Vắng mặt / Quên tan ca</p>
          <p className="mt-1 text-xl font-bold text-rose-600">{summary.absentOrForgot}</p>
        </div>
      </div>

      <div className="flex items-center justify-between text-sm">
        <span className="font-medium text-slate-700">
          Chi tiết tháng {month}/{year} ({visibleRecords.length} dòng)
        </span>
        <label className="inline-flex items-center gap-2 cursor-pointer text-slate-600 select-none">
          <input
            type="checkbox"
            checked={showDayOff}
            onChange={(e) => setShowDayOff(e.target.checked)}
            className="rounded border-slate-300 text-indigo-600 focus:ring-indigo-500"
          />
          <span>Hiển thị ngày nghỉ / cuối tuần</span>
        </label>
      </div>

      <div className="overflow-hidden rounded-2xl border border-slate-200 bg-white shadow-sm">
        {error && (
          <div role="alert" className="m-4 rounded-lg bg-red-50 p-3 text-sm text-red-700">
            {error}
          </div>
        )}
        {loading ? (
          <p className="p-8 text-center text-sm text-slate-500">Đang tải lịch sử tháng {month}/{year}...</p>
        ) : visibleRecords.length === 0 ? (
          <p className="p-8 text-center text-sm text-slate-500">
            Không có dữ liệu chấm công trong tháng {month}/{year}.
          </p>
        ) : (
          <div className="overflow-x-auto">
            <table className="w-full min-w-[640px] text-left text-sm">
              <thead className="bg-slate-50 text-xs font-semibold text-slate-600">
                <tr>
                  <th className="px-5 py-3">Ngày</th>
                  <th className="px-5 py-3">Ca làm việc</th>
                  <th className="px-5 py-3">Vào ca</th>
                  <th className="px-5 py-3">Tan ca</th>
                  <th className="px-5 py-3">Trạng thái</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-100">
                {visibleRecords.map((item) => (
                  <tr
                    key={item.id}
                    className={
                      item.status === 'DAY_OFF'
                        ? 'bg-slate-50/50 text-slate-400'
                        : item.status === 'ABSENT'
                        ? 'bg-rose-50/20 text-slate-700'
                        : 'text-slate-700'
                    }
                  >
                    <td className="px-5 py-3 font-medium">{formatDateWithWeekday(item.date)}</td>
                    <td className="px-5 py-3 text-slate-600">{item.shiftName || '—'}</td>
                    <td className="px-5 py-3 font-mono text-xs">{item.checkInTime || '—'}</td>
                    <td className="px-5 py-3 font-mono text-xs">{item.checkOutTime || '—'}</td>
                    <td className="px-5 py-3">
                      <span
                        className={`inline-flex items-center rounded-full border px-2.5 py-0.5 text-xs font-medium ${getStatusBadgeClass(item.status)}`}
                      >
                        {getAttendanceStatusLabel(item.status)}
                      </span>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>
    </section>
  );
};

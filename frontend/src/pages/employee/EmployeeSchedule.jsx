import React, { useEffect, useMemo, useState } from 'react';
import { CalendarDays, ChevronLeft, ChevronRight, RefreshCw } from 'lucide-react';
import { scheduleApi } from '../../api/scheduleApi';
import { useAuth } from '../../context/AuthContext';

const toLocalDate = (date) => {
  const year = date.getFullYear();
  const month = String(date.getMonth() + 1).padStart(2, '0');
  const day = String(date.getDate()).padStart(2, '0');
  return `${year}-${month}-${day}`;
};

const startOfWeek = (date) => {
  const result = new Date(date.getFullYear(), date.getMonth(), date.getDate());
  result.setDate(result.getDate() - ((result.getDay() + 6) % 7));
  return result;
};

const formatDate = (date) => new Intl.DateTimeFormat('vi-VN', { day: '2-digit', month: '2-digit' }).format(date);

export const EmployeeSchedule = () => {
  const { user } = useAuth();
  const [weekStart, setWeekStart] = useState(() => startOfWeek(new Date()));
  const [calendarDays, setCalendarDays] = useState([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [reloadKey, setReloadKey] = useState(0);

  const days = useMemo(() => Array.from({ length: 7 }, (_, index) => {
    const date = new Date(weekStart);
    date.setDate(date.getDate() + index);
    return date;
  }), [weekStart]);

  useEffect(() => {
    let active = true;
    setLoading(true);
    setError('');
    scheduleApi.getMyCalendar(toLocalDate(days[0]), toLocalDate(days[6]))
      .then((data) => {
        if (active) setCalendarDays(Array.isArray(data) ? data : []);
      })
      .catch(() => {
        if (active) setError('Không tải được lịch làm việc. Vui lòng thử lại.');
      })
      .finally(() => {
        if (active) setLoading(false);
      });
    return () => { active = false; };
  }, [days, reloadKey, user?.id]);

  const moveWeek = (offset) => {
    setWeekStart((current) => {
      const next = new Date(current);
      next.setDate(next.getDate() + offset * 7);
      return next;
    });
  };

  return (
    <section className="space-y-5">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div>
          <div className="flex items-center gap-2 text-indigo-700"><CalendarDays size={22} /><h1 className="text-xl font-bold text-slate-900">Lịch làm việc của tôi</h1></div>
          <p className="mt-1 text-sm text-slate-500">Mặc định áp dụng Ca hành chính (08:00 – 17:00) các ngày làm việc, tự động cập nhật theo lịch nghỉ lễ, nghỉ hoán đổi và phân ca riêng.</p>
        </div>
        <button type="button" onClick={() => setReloadKey((value) => value + 1)} className="inline-flex items-center gap-2 rounded-lg border border-slate-200 bg-white px-3 py-2 text-sm text-slate-700 hover:bg-slate-50"><RefreshCw size={16} /> Làm mới</button>
      </div>

      <div className="rounded-2xl border border-slate-200 bg-white shadow-sm">
        <div className="flex items-center justify-between gap-3 border-b border-slate-100 px-4 py-4 sm:px-6">
          <button type="button" aria-label="Tuần trước" onClick={() => moveWeek(-1)} className="rounded-lg p-2 text-slate-600 hover:bg-slate-100"><ChevronLeft size={20} /></button>
          <div className="text-center text-sm font-semibold text-slate-800">{formatDate(days[0])} – {formatDate(days[6])}/{days[6].getFullYear()}</div>
          <button type="button" aria-label="Tuần sau" onClick={() => moveWeek(1)} className="rounded-lg p-2 text-slate-600 hover:bg-slate-100"><ChevronRight size={20} /></button>
        </div>
        {error && <div role="alert" className="m-4 rounded-lg bg-red-50 p-3 text-sm text-red-700">{error}</div>}
        {loading ? <div className="p-8 text-center text-sm text-slate-500">Đang tải lịch làm việc...</div> : (
          <div className="grid gap-3 p-4 sm:grid-cols-2 sm:p-6 lg:grid-cols-7">
            {days.map((date) => {
              const key = toLocalDate(date);
              const dayInfo = calendarDays.find((item) => item.date === key);
              const shifts = Array.isArray(dayInfo?.shifts) ? dayInfo.shifts : [];
              const overtimeShifts = shifts.filter((item) => Boolean(item.isOvertime));
              const regularShifts = shifts.filter((item) => !item.isOvertime);
              const status = dayInfo?.dayStatus;
              const today = key === toLocalDate(new Date());

              const cardStyle = today
                ? 'border-indigo-400 bg-indigo-50/70'
                : status === 'PUBLIC_HOLIDAY'
                ? 'border-emerald-200 bg-emerald-50/60'
                : status === 'STOP_WORK_EXCUSED'
                ? 'border-amber-200 bg-amber-50/60'
                : status === 'SWAP_OFF'
                ? 'border-teal-200 bg-teal-50/60'
                : status === 'APPROVED_LEAVE'
                ? 'border-purple-200 bg-purple-50/60'
                : status === 'UNSCHEDULED_WORKDAY'
                ? 'border-orange-300 border-dashed bg-orange-50/50'
                : (dayInfo?.hasExceptionOverride || dayInfo?.isMakeupWorkday) && !dayInfo?.isDayOff
                ? 'border-amber-300 bg-amber-50/60'
                : 'border-slate-200 bg-slate-50';

              return <div key={key} className={`min-h-36 rounded-xl border p-3 ${cardStyle}`}>
                <div className="mb-3 text-xs font-semibold text-slate-600">{new Intl.DateTimeFormat('vi-VN', { weekday: 'short' }).format(date)} <span className="block text-lg text-slate-900">{formatDate(date)}</span></div>

                {status === 'PUBLIC_HOLIDAY' ? (
                  <div className="rounded-lg border border-emerald-200 bg-white p-2 text-xs font-semibold text-emerald-700">
                    <div>Nghỉ lễ hưởng lương</div>
                    {dayInfo.note && <div className="mt-1 font-normal text-slate-600">{dayInfo.note}</div>}
                  </div>
                ) : status === 'STOP_WORK_EXCUSED' ? (
                  <div className="rounded-lg border border-amber-200 bg-white p-2 text-xs font-semibold text-amber-800">
                    <div>{dayInfo.label || 'Ngừng việc hưởng lương'}</div>
                    {dayInfo.note && <div className="mt-1 font-normal text-slate-600">{dayInfo.note}</div>}
                  </div>
                ) : status === 'SWAP_OFF' ? (
                  <div className="rounded-lg border border-teal-200 bg-white p-2 text-xs font-semibold text-teal-700">
                    <div>{dayInfo.label || dayInfo.ruleTitle || 'Ngày nghỉ điều chỉnh'}</div>
                    {dayInfo.note && dayInfo.note !== dayInfo.label && <div className="mt-1 font-normal text-slate-600">{dayInfo.note}</div>}
                  </div>
                ) : status === 'APPROVED_LEAVE' ? (
                  <div className="rounded-lg border border-purple-200 bg-white p-2 text-xs font-semibold text-purple-700">
                    Nghỉ phép đã duyệt
                  </div>
                ) : status === 'UNSCHEDULED_WORKDAY' ? (
                  <div className="rounded-lg border border-orange-200 bg-white p-2 text-xs font-semibold text-orange-700">
                    <div>{dayInfo.label || 'Ngày làm việc (chưa phân ca)'}</div>
                    {dayInfo.note && <div className="mt-1 font-normal text-slate-600">{dayInfo.note}</div>}
                  </div>
                ) : status === 'ROTATING_SHIFT_OFF' ? (
                  <div className="rounded-lg border border-slate-200 bg-white p-2 text-xs font-semibold text-slate-600">
                    <div>Nghỉ theo lịch ca xoay</div>
                  </div>
                ) : regularShifts.length > 0 ? (
                  <div className="space-y-1.5">
                    {regularShifts.map((item, idx) => {
                      const effStart = item.effectiveStartTime ? String(item.effectiveStartTime).slice(0, 5) : null;
                      const effEnd = item.effectiveEndTime ? String(item.effectiveEndTime).slice(0, 5) : null;
                      const baseStart = item.startTime ? String(item.startTime).slice(0, 5) : '';
                      const baseEnd = item.endTime ? String(item.endTime).slice(0, 5) : '';
                      const hasAdjustedWindow = Boolean((effStart && effStart !== baseStart) || (effEnd && effEnd !== baseEnd));
                      const displayEffStart = effStart || baseStart;
                      const displayEffEnd = effEnd || baseEnd;
                      const allowRemote = Boolean(item.allowRemoteWithoutGps ?? dayInfo?.allowRemoteWithoutGps);
                      const waiveLate = Boolean(item.waiveLate ?? dayInfo?.waiveLate);
                      const waiveEarly = Boolean(item.waiveEarlyLeave ?? dayInfo?.waiveEarlyLeave);

                      const hasRuleOverride = Boolean(item.overridesDayOff || dayInfo?.hasExceptionOverride || dayInfo?.isMakeupWorkday);
                      const ruleBadgeText = item.overridesDayOff
                        ? 'Phân ca bổ sung'
                        : (dayInfo?.ruleTitle || 'Điều chỉnh lịch làm');

                      return (
                        <div key={item.id ?? `${key}-${idx}`} className={`rounded-lg border bg-white p-2 text-xs font-semibold ${hasRuleOverride ? 'border-amber-200 text-amber-800' : 'border-indigo-100 text-indigo-800'}`}>
                          <div>{item.shiftName || 'Ca hành chính'}</div>
                          {hasAdjustedWindow ? (
                            <div className="mt-0.5 flex flex-wrap items-center gap-1.5 text-[11px]">
                              <span className="font-bold text-amber-700">{displayEffStart} – {displayEffEnd}</span>
                              <span className="font-normal text-slate-400 line-through">{baseStart} – {baseEnd}</span>
                            </div>
                          ) : (
                            <div className="mt-0.5 text-[11px] font-medium text-slate-600">{baseStart} – {baseEnd}</div>
                          )}
                          {(hasRuleOverride || allowRemote || waiveLate || waiveEarly) && (
                            <div className="mt-1.5 flex flex-wrap gap-1">
                              {hasRuleOverride && (
                                <span className="inline-flex items-center px-1.5 py-0.5 rounded text-[10px] font-medium bg-amber-100 text-amber-800">
                                  {ruleBadgeText}
                                </span>
                              )}
                              {allowRemote && (
                                <span className="inline-flex items-center px-1.5 py-0.5 rounded text-[10px] font-medium bg-violet-100 text-violet-800">
                                  Miễn GPS
                                </span>
                              )}
                              {waiveLate && (
                                <span className="inline-flex items-center px-1.5 py-0.5 rounded text-[10px] font-medium bg-teal-100 text-teal-800">
                                  Miễn đi muộn
                                </span>
                              )}
                              {waiveEarly && (
                                <span className="inline-flex items-center px-1.5 py-0.5 rounded text-[10px] font-medium bg-teal-100 text-teal-800">
                                  Miễn về sớm
                                </span>
                              )}
                            </div>
                          )}
                          {item.note && <div className="mt-1 break-words text-[11px] font-normal text-slate-500">{item.note}</div>}
                        </div>
                      );
                    })}
                  </div>
                ) : overtimeShifts.length === 0 ? (
                  <span className="text-xs text-slate-400">{dayInfo?.label || 'Ngày nghỉ hàng tuần'}</span>
                ) : null}

                {overtimeShifts.length > 0 && (
                  <div className="mt-1.5 space-y-1.5">
                    {overtimeShifts.map((item, idx) => {
                      const baseStart = item.startTime ? String(item.startTime).slice(0, 5) : '';
                      const baseEnd = item.endTime ? String(item.endTime).slice(0, 5) : '';
                      return (
                        <div key={item.id ?? `ot-${key}-${idx}`} className="rounded-lg border border-fuchsia-200 bg-fuchsia-50/70 p-2 text-xs font-semibold text-fuchsia-900">
                          <div className="flex flex-wrap items-center justify-between gap-1">
                            <span>{item.shiftName || 'Ca tăng ca'}</span>
                            <span className="inline-flex items-center rounded bg-fuchsia-200/80 px-1.5 py-0.5 text-[10px] font-semibold text-fuchsia-900">
                              Tăng ca (OT)
                            </span>
                          </div>
                          <div className="mt-0.5 text-[11px] font-medium text-fuchsia-800">{baseStart} – {baseEnd}</div>
                          {item.note && <div className="mt-1 break-words text-[11px] font-normal text-fuchsia-700">{item.note}</div>}
                        </div>
                      );
                    })}
                  </div>
                )}
              </div>;
            })}
          </div>
        )}
      </div>
    </section>
  );
};

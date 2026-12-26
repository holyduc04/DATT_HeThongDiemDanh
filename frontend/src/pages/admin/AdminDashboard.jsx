import React, { useState, useEffect, useCallback, useMemo } from 'react';
import { useNavigate } from 'react-router-dom';
import { reportApi } from '../../api/reportApi';
import { attendanceApi } from '../../api/attendanceApi';
import { getErrorMessage, UI_MESSAGES } from '../../api/axiosClient';
import {
  LayoutDashboard,
  Users,
  CheckCircle2,
  Clock,
  CalendarOff,
  BellRing,
  Download,
  RefreshCw,
  Camera,
  AlertTriangle,
  ArrowRight,
  Building2,
  FileSpreadsheet,
  Wallet,
  Search,
  CheckCheck,
  ShieldAlert,
} from 'lucide-react';
import { DatePicker, Select, App, Modal, Popconfirm } from 'antd';
import dayjs from 'dayjs';
import {
  Chart as ChartJS,
  ArcElement,
  Tooltip,
  Legend,
  CategoryScale,
  LinearScale,
  BarElement,
} from 'chart.js';
import { Doughnut, Bar } from 'react-chartjs-2';
import {
  getAttendanceStatusLabel,
  getTimesheetStatusLabel,
  getTimesheetConfirmStatusLabel,
  getPayrollRevisionStatusLabel,
} from '../../utils/displayLabels';
import { useAuth } from '../../context/AuthContext';

ChartJS.register(ArcElement, Tooltip, Legend, CategoryScale, LinearScale, BarElement);

const formatCurrencyVnd = (amount) => {
  if (!amount || Number.isNaN(Number(amount))) return '0 ₫';
  return `${new Intl.NumberFormat('vi-VN').format(Number(amount))} ₫`;
};

const SEVERITY_STYLES = {
  danger: 'bg-rose-50 text-rose-700 border-rose-200',
  warning: 'bg-amber-50 text-amber-700 border-amber-200',
  info: 'bg-indigo-50 text-indigo-700 border-indigo-200',
};

const SEVERITY_BADGE = {
  danger: 'bg-rose-600 text-white',
  warning: 'bg-amber-500 text-white',
  info: 'bg-indigo-600 text-white',
};

const CONFIRM_BADGE = {
  CONFIRMED: 'bg-emerald-50 text-emerald-700 border-emerald-200',
  REJECTED: 'bg-rose-50 text-rose-700 border-rose-200',
  PENDING: 'bg-slate-100 text-slate-600 border-slate-200',
};

const PERIOD_STATUS_FALLBACK = {
  NOT_CREATED: 'Chưa khởi tạo kỳ',
  DRAFT: 'Bản nháp',
};

const EMPTY_LIST = [];
const DEFAULT_KPIS = {
  totalEmployees: 0,
  scheduledCount: 0,
  checkedInCount: 0,
  onTimeCount: 0,
  lateCount: 0,
  approvedLeaveCount: 0,
  remotePendingCount: 0,
  notCheckedOutCount: 0,
  absentOrPendingCount: 0,
  attendanceRate: 0,
  onTimeRate: 0,
};

export const AdminDashboard = () => {
  const navigate = useNavigate();
  const { message } = App.useApp();
  const { hasPermission } = useAuth();
  const canExportReport = hasPermission('report:export');
  const canManualCheckout = hasPermission('attendance:manual_checkout');

  const [selectedDate, setSelectedDate] = useState(dayjs().format('YYYY-MM-DD'));
  const [selectedDept, setSelectedDept] = useState('ALL');
  const [overview, setOverview] = useState(null);
  const [dailyRecords, setDailyRecords] = useState([]);
  const [recordFilter, setRecordFilter] = useState('ALL');
  const [searchQuery, setSearchQuery] = useState('');
  const [loading, setLoading] = useState(false);
  const [loadError, setLoadError] = useState('');
  const [exporting, setExporting] = useState(false);
  const [previewSnapshot, setPreviewSnapshot] = useState(null);

  const loadDashboard = useCallback(async () => {
    setLoading(true);
    setLoadError('');
    try {
      const params = {
        date: selectedDate,
        department: selectedDept === 'ALL' ? undefined : selectedDept,
      };
      const [overviewRes, recordsRes] = await Promise.all([
        reportApi.getDashboardOverview(params),
        reportApi.getDailyRecords(params).catch(() => []),
      ]);
      setOverview(overviewRes);
      setDailyRecords(Array.isArray(recordsRes) ? recordsRes : []);
    } catch (err) {
      console.error('Error loading dashboard:', err);
      setLoadError('Không thể tải dữ liệu bảng điều khiển. Vui lòng kiểm tra kết nối và thử lại.');
    } finally {
      setLoading(false);
    }
  }, [selectedDate, selectedDept]);

  useEffect(() => {
    loadDashboard();
  }, [loadDashboard]);

  const handleExportAttendanceExcel = async () => {
    setExporting(true);
    try {
      const blob = await reportApi.downloadReport({
        startDate: selectedDate,
        endDate: selectedDate,
        department: selectedDept === 'ALL' ? undefined : selectedDept,
      });
      const url = window.URL.createObjectURL(new Blob([blob]));
      const link = document.createElement('a');
      link.href = url;
      link.setAttribute('download', `BaoCaoDiemDanh_${selectedDate}.xlsx`);
      document.body.appendChild(link);
      link.click();
      link.remove();
      message.success('Đã tải xuống file báo cáo chấm công!');
    } catch (err) {
      message.error(getErrorMessage(err, UI_MESSAGES.attendance.exportFailed));
    } finally {
      setExporting(false);
    }
  };

  const handleManualCheckout = async (recordId) => {
    try {
      await attendanceApi.manualCheckout(recordId);
      message.success('Đã ghi nhận check-out thủ công thành công!');
      loadDashboard();
    } catch (err) {
      message.error(getErrorMessage(err, UI_MESSAGES.attendance.manualCheckoutFailed));
    }
  };

  const kpis = overview?.kpis || DEFAULT_KPIS;
  const trend7Days = overview?.trend7Days || EMPTY_LIST;
  const deptBreakdown = overview?.departmentBreakdown || EMPTY_LIST;
  const actionQueue = overview?.actionQueue || EMPTY_LIST;
  const alerts = overview?.alerts || EMPTY_LIST;
  const timesheetPeriod = overview?.timesheetPeriod || null;
  const payrollPeriod = overview?.payrollPeriod || null;
  const availableDepts = useMemo(
    () => ['ALL', ...(overview?.availableDepartments || [])],
    [overview]
  );

  // Biểu đồ xu hướng 7 ngày (Stacked Bar)
  const trendChartData = useMemo(
    () => ({
      labels: trend7Days.map((d) => d.label),
      datasets: [
        {
          label: 'Đúng giờ',
          data: trend7Days.map((d) => d.onTime),
          backgroundColor: '#10b981',
          borderRadius: 4,
        },
        {
          label: 'Đi muộn / Về sớm',
          data: trend7Days.map((d) => d.late),
          backgroundColor: '#f59e0b',
          borderRadius: 4,
        },
        {
          label: 'Nghỉ phép duyệt',
          data: trend7Days.map((d) => d.approvedLeave),
          backgroundColor: '#3b82f6',
          borderRadius: 4,
        },
        {
          label: 'Chưa có mặt / Vắng',
          data: trend7Days.map((d) => d.absent),
          backgroundColor: '#f43f5e',
          borderRadius: 4,
        },
      ],
    }),
    [trend7Days]
  );

  const trendChartOptions = useMemo(
    () => ({
      responsive: true,
      maintainAspectRatio: false,
      plugins: {
        legend: {
          position: 'bottom',
          labels: { boxWidth: 10, usePointStyle: true, padding: 14, font: { size: 11 } },
        },
      },
      scales: {
        x: { stacked: true, grid: { display: false }, ticks: { font: { size: 11 } } },
        y: { stacked: true, beginAtZero: true, ticks: { precision: 0, font: { size: 11 } }, grid: { color: '#f1f5f9' } },
      },
    }),
    []
  );

  // Biểu đồ tròn hôm nay (Doughnut)
  const hasDoughnutValues =
    kpis.onTimeCount + kpis.lateCount + kpis.approvedLeaveCount + kpis.absentOrPendingCount > 0;

  const doughnutData = useMemo(
    () => ({
      labels: ['Đúng giờ', 'Đi muộn / Về sớm', 'Nghỉ phép duyệt', 'Chưa vào ca'],
      datasets: [
        {
          data: hasDoughnutValues
            ? [kpis.onTimeCount, kpis.lateCount, kpis.approvedLeaveCount, kpis.absentOrPendingCount]
            : [1],
          backgroundColor: hasDoughnutValues
            ? ['#10b981', '#f59e0b', '#3b82f6', '#f43f5e']
            : ['#e2e8f0'],
          borderWidth: 0,
        },
      ],
    }),
    [kpis, hasDoughnutValues]
  );

  // Lọc nhanh bảng chi tiết chấm công trong ngày
  const filteredRecords = useMemo(() => {
    const q = searchQuery.trim().toLowerCase();
    return dailyRecords.filter((r) => {
      if (q) {
        const matchName = (r.name || '').toLowerCase().includes(q);
        const matchDept = (r.department || '').toLowerCase().includes(q);
        const matchCode = (r.employeeCode || '').toLowerCase().includes(q);
        if (!matchName && !matchDept && !matchCode) return false;
      }
      const st = String(r.status || '');
      if (recordFilter === 'LATE') {
        return st === 'LATE' || st === 'EARLY_LEAVE' || st === 'LATE_AND_EARLY_LEAVE';
      }
      if (recordFilter === 'OPEN_SHIFT') {
        return r.checkInTime && r.checkInTime !== '--:--:--' && (!r.checkOutTime || r.checkOutTime === '--:--:--');
      }
      if (recordFilter === 'REMOTE') {
        return st === 'REMOTE' || st === 'PENDING_REMOTE';
      }
      return true;
    });
  }, [dailyRecords, recordFilter, searchQuery]);

  const timesheetStatusText = (status) => {
    if (!status) return 'Chưa xác định';
    if (PERIOD_STATUS_FALLBACK[status]) return PERIOD_STATUS_FALLBACK[status];
    return getTimesheetStatusLabel(status);
  };

  const payrollStatusText = (state) => {
    if (!state) return 'Chưa tính lương';
    if (PERIOD_STATUS_FALLBACK[state]) return PERIOD_STATUS_FALLBACK[state];
    return getPayrollRevisionStatusLabel(state);
  };

  const renderStatusBadge = (status) => {
    if (!status) return <span className="text-slate-300">—</span>;
    const st = String(status);
    let cls = 'bg-slate-100 text-slate-700';
    if (st === 'ON_TIME' || st === 'REMOTE') cls = 'bg-emerald-50 text-emerald-700';
    else if (st.includes('LATE') || st === 'EARLY_LEAVE') cls = 'bg-amber-50 text-amber-700';
    else if (st === 'APPROVED_LEAVE') cls = 'bg-blue-50 text-blue-700';
    else if (st === 'ABSENT' || st === 'PENDING_REMOTE' || st === 'REJECTED') cls = 'bg-rose-50 text-rose-700';
    return (
      <span className={`inline-flex items-center rounded-full px-2.5 py-0.5 text-[11px] font-medium ${cls}`}>
        {getAttendanceStatusLabel(status)}
      </span>
    );
  };

  const confirmPercent =
    timesheetPeriod && timesheetPeriod.totalDepartments > 0
      ? Math.round((timesheetPeriod.confirmedDepartments * 100) / timesheetPeriod.totalDepartments)
      : 0;

  return (
    <div className="space-y-6 pb-12">
      {/* Header Bar */}
      <div className="flex flex-col lg:flex-row lg:items-center justify-between gap-4 bg-white p-5 rounded-2xl border border-slate-200 shadow-xs">
        <div>
          <div className="flex flex-wrap items-center gap-2.5">
            <h2 className="text-xl font-bold text-slate-900 flex items-center gap-2">
              <LayoutDashboard className="text-indigo-600" size={22} />
              <span>Bảng Điều Khiển Vận Hành</span>
            </h2>
            <span className="inline-flex items-center gap-1 px-2.5 py-0.5 rounded-full text-xs font-semibold bg-indigo-50 text-indigo-700 border border-indigo-100">
              <Building2 size={12} />
              {selectedDept === 'ALL' ? (overview?.scopeLabel || 'Phạm vi quản lý') : selectedDept}
            </span>
          </div>
          <p className="text-xs text-slate-500 mt-1">
            Tổng hợp quân số, xu hướng chuyên cần 7 ngày, tiến độ chốt công – lương và đầu việc cần phê duyệt theo thời gian thực.
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          <DatePicker
            value={dayjs(selectedDate)}
            onChange={(d) => d && setSelectedDate(d.format('YYYY-MM-DD'))}
            format="YYYY-MM-DD"
            allowClear={false}
          />

          {availableDepts.length > 2 && (
            <Select
              value={selectedDept}
              onChange={setSelectedDept}
              className="w-44"
              options={availableDepts.map((d) => ({
                label: d === 'ALL' ? 'Tất cả phòng ban' : d,
                value: d,
              }))}
            />
          )}

          {canExportReport && (
            <button
              onClick={handleExportAttendanceExcel}
              disabled={exporting}
              className="inline-flex items-center gap-1.5 px-3.5 py-2 bg-emerald-600 hover:bg-emerald-500 text-white rounded-xl text-xs font-semibold shadow-xs transition disabled:opacity-60"
            >
              <Download size={14} />
              <span>{exporting ? 'Đang xuất...' : 'Xuất Excel'}</span>
            </button>
          )}

          <button
            onClick={loadDashboard}
            title="Làm mới dữ liệu"
            aria-label="Làm mới dữ liệu bảng điều khiển"
            className="p-2 border border-slate-300 hover:bg-slate-50 text-slate-700 rounded-xl transition"
          >
            <RefreshCw size={16} className={loading ? 'animate-spin' : ''} />
          </button>
        </div>
      </div>

      {/* Error Banner */}
      {loadError && (
        <div
          role="alert"
          className="flex flex-col sm:flex-row sm:items-center justify-between gap-3 p-4 bg-rose-50 rounded-xl border border-rose-200"
        >
          <div className="flex items-start gap-2.5 text-rose-800 text-xs">
            <AlertTriangle size={16} className="text-rose-500 shrink-0 mt-0.5" />
            <span>{loadError}</span>
          </div>
          <button
            onClick={loadDashboard}
            className="shrink-0 inline-flex items-center gap-1.5 px-3 py-1.5 bg-white border border-rose-300 rounded-lg text-xs font-semibold text-rose-700 hover:bg-rose-100 transition"
          >
            <RefreshCw size={13} /> Thử lại
          </button>
        </div>
      )}

      {/* TẦNG 1: 5 KPI Cards */}
      <div className="grid grid-cols-1 sm:grid-cols-2 xl:grid-cols-5 gap-4">
        <div className="bg-white p-4 rounded-2xl border border-slate-200 shadow-xs">
          <div className="flex items-center justify-between">
            <span className="text-xs font-medium text-slate-500">Nhân sự hoạt động</span>
            <div className="w-9 h-9 rounded-xl bg-indigo-50 text-indigo-600 flex items-center justify-center">
              <Users size={18} />
            </div>
          </div>
          <div className="text-2xl font-bold text-slate-900 mt-2">
            {loading && !overview ? '—' : kpis.totalEmployees}
          </div>
          <div className="text-[11px] text-slate-500 mt-1">
            {kpis.scheduledCount > 0 ? `${kpis.scheduledCount} người có ca ngày ${dayjs(selectedDate).format('DD/MM')}` : 'Chưa có lịch ca ngày này'}
          </div>
        </div>

        <div className="bg-white p-4 rounded-2xl border border-slate-200 shadow-xs">
          <div className="flex items-center justify-between">
            <span className="text-xs font-medium text-slate-500">Có mặt hôm nay</span>
            <div className="w-9 h-9 rounded-xl bg-emerald-50 text-emerald-600 flex items-center justify-center">
              <CheckCircle2 size={18} />
            </div>
          </div>
          <div className="flex items-baseline gap-2 mt-2">
            <span className="text-2xl font-bold text-emerald-600">{kpis.checkedInCount}</span>
            <span className="text-xs font-semibold text-emerald-700 bg-emerald-50 px-2 py-0.5 rounded-full">
              {kpis.attendanceRate}%
            </span>
          </div>
          <div className="text-[11px] text-slate-500 mt-1">
            {kpis.onTimeCount} đúng giờ • {kpis.notCheckedOutCount} đang trong ca
          </div>
        </div>

        <div className="bg-white p-4 rounded-2xl border border-slate-200 shadow-xs">
          <div className="flex items-center justify-between">
            <span className="text-xs font-medium text-slate-500">Đi muộn / Về sớm</span>
            <div className="w-9 h-9 rounded-xl bg-amber-50 text-amber-600 flex items-center justify-center">
              <Clock size={18} />
            </div>
          </div>
          <div className="flex items-baseline gap-2 mt-2">
            <span className="text-2xl font-bold text-amber-600">{kpis.lateCount}</span>
            <span className="text-xs text-slate-500">
              (Đúng giờ {kpis.onTimeRate}%)
            </span>
          </div>
          <div className="text-[11px] text-slate-500 mt-1">
            {kpis.remotePendingCount > 0 ? `${kpis.remotePendingCount} ca từ xa chờ duyệt` : 'Không có ca từ xa tồn đọng'}
          </div>
        </div>

        <div className="bg-white p-4 rounded-2xl border border-slate-200 shadow-xs">
          <div className="flex items-center justify-between">
            <span className="text-xs font-medium text-slate-500">Nghỉ phép & Chưa vào ca</span>
            <div className="w-9 h-9 rounded-xl bg-blue-50 text-blue-600 flex items-center justify-center">
              <CalendarOff size={18} />
            </div>
          </div>
          <div className="flex items-baseline gap-2 mt-2">
            <span className="text-2xl font-bold text-blue-600">{kpis.approvedLeaveCount}</span>
            <span className="text-xs text-slate-400">/</span>
            <span className="text-xl font-bold text-rose-600">{kpis.absentOrPendingCount}</span>
          </div>
          <div className="text-[11px] text-slate-500 mt-1">
            {kpis.approvedLeaveCount} nghỉ phép duyệt • {kpis.absentOrPendingCount} chưa check-in
          </div>
        </div>

        <button
          type="button"
          onClick={() => document.getElementById('dashboard-action-center')?.scrollIntoView({ behavior: 'smooth' })}
          className="text-left bg-white p-4 rounded-2xl border border-slate-200 shadow-xs hover:border-indigo-300 transition"
        >
          <div className="flex items-center justify-between">
            <span className="text-xs font-medium text-slate-500">Cần bạn xử lý</span>
            <div
              className={`w-9 h-9 rounded-xl flex items-center justify-center ${
                (overview?.totalPendingActions || 0) > 0
                  ? 'bg-rose-50 text-rose-600'
                  : 'bg-emerald-50 text-emerald-600'
              }`}
            >
              <BellRing size={18} />
            </div>
          </div>
          <div
            className={`text-2xl font-bold mt-2 ${
              (overview?.totalPendingActions || 0) > 0 ? 'text-rose-600' : 'text-emerald-600'
            }`}
          >
            {overview?.totalPendingActions || 0}
          </div>
          <div className="text-[11px] text-slate-500 mt-1 flex items-center gap-1">
            {(overview?.totalPendingActions || 0) > 0 ? (
              <>
                <span>{actionQueue.length} nhóm tác vụ chờ duyệt</span>
                <ArrowRight size={11} />
              </>
            ) : (
              <span>Đã xử lý gọn mọi tác vụ</span>
            )}
          </div>
        </button>
      </div>

      {/* TẦNG 2: Biểu đồ Xu hướng 7 ngày & Tỷ lệ hôm nay */}
      <div className="grid grid-cols-1 lg:grid-cols-3 gap-6">
        <div className="lg:col-span-2 bg-white p-5 rounded-2xl border border-slate-200 shadow-xs">
          <div className="flex items-center justify-between mb-4">
            <div>
              <h3 className="text-sm font-bold text-slate-900">Xu hướng chuyên cần 7 ngày gần nhất</h3>
              <p className="text-xs text-slate-500 mt-0.5">
                Phân bổ trạng thái làm việc theo từng ngày kết thúc tại {dayjs(selectedDate).format('DD/MM/YYYY')}
              </p>
            </div>
          </div>
          <div className="h-64">
            <Bar data={trendChartData} options={trendChartOptions} />
          </div>
        </div>

        <div className="bg-white p-5 rounded-2xl border border-slate-200 shadow-xs flex flex-col justify-between">
          <div>
            <h3 className="text-sm font-bold text-slate-900">Tỷ lệ chuyên cần ngày {dayjs(selectedDate).format('DD/MM')}</h3>
            <p className="text-xs text-slate-500 mt-0.5">Tính trên quân số có lịch làm việc trong phạm vi</p>
          </div>

          <div className="relative w-44 h-44 mx-auto my-3">
            <Doughnut
              data={doughnutData}
              options={{
                responsive: true,
                maintainAspectRatio: false,
                cutout: '68%',
                plugins: { legend: { display: false }, tooltip: { enabled: hasDoughnutValues } },
              }}
            />
            <div className="absolute inset-0 flex flex-col items-center justify-center pointer-events-none">
              <span className="text-2xl font-bold text-slate-900">{kpis.attendanceRate}%</span>
              <span className="text-[11px] text-slate-500">Có mặt</span>
            </div>
          </div>

          <div className="grid grid-cols-2 gap-2 text-xs">
            <div className="flex items-center justify-between px-2.5 py-1.5 rounded-lg bg-emerald-50/70 text-emerald-800">
              <span>Đúng giờ</span>
              <strong>{kpis.onTimeCount}</strong>
            </div>
            <div className="flex items-center justify-between px-2.5 py-1.5 rounded-lg bg-amber-50/70 text-amber-800">
              <span>Đi muộn</span>
              <strong>{kpis.lateCount}</strong>
            </div>
            <div className="flex items-center justify-between px-2.5 py-1.5 rounded-lg bg-blue-50/70 text-blue-800">
              <span>Nghỉ phép</span>
              <strong>{kpis.approvedLeaveCount}</strong>
            </div>
            <div className="flex items-center justify-between px-2.5 py-1.5 rounded-lg bg-rose-50/70 text-rose-800">
              <span>Chưa vào ca</span>
              <strong>{kpis.absentOrPendingCount}</strong>
            </div>
          </div>
        </div>
      </div>

      {/* TẦNG 3: Trung tâm Hành động & Tiến độ Kỳ công / Phòng ban */}
      <div id="dashboard-action-center" className="grid grid-cols-1 lg:grid-cols-12 gap-6">
        {/* Cột trái (5/12): Hàng đợi cần xử lý + Cảnh báo hôm nay */}
        <div className="lg:col-span-5 space-y-6">
          <div className="bg-white p-5 rounded-2xl border border-slate-200 shadow-xs">
            <div className="flex items-center justify-between mb-3">
              <h3 className="text-sm font-bold text-slate-900 flex items-center gap-2">
                <BellRing size={16} className="text-indigo-600" />
                <span>Cần bạn xử lý ngay</span>
              </h3>
              <span className="text-xs font-semibold text-slate-500">
                Tổng: {overview?.totalPendingActions || 0}
              </span>
            </div>

            {actionQueue.length === 0 ? (
              <div className="p-5 rounded-xl bg-emerald-50/60 border border-emerald-100 text-center">
                <CheckCheck size={24} className="text-emerald-600 mx-auto mb-1.5" />
                <div className="text-xs font-semibold text-emerald-800">Không còn tác vụ tồn đọng</div>
                <div className="text-[11px] text-emerald-700 mt-0.5">
                  Tất cả đơn từ, bảng công và phê duyệt thuộc quyền của bạn đều đã được xử lý.
                </div>
              </div>
            ) : (
              <div className="space-y-2">
                {actionQueue.map((item) => (
                  <button
                    key={item.key}
                    type="button"
                    onClick={() => item.route && navigate(item.route)}
                    className={`w-full flex items-center justify-between gap-3 px-3.5 py-2.5 rounded-xl border text-left transition hover:brightness-95 ${
                      SEVERITY_STYLES[item.severity] || SEVERITY_STYLES.info
                    }`}
                  >
                    <span className="text-xs font-semibold">{item.label}</span>
                    <span className="flex items-center gap-2 shrink-0">
                      <span
                        className={`min-w-6 h-6 px-2 rounded-full text-xs font-bold inline-flex items-center justify-center ${
                          SEVERITY_BADGE[item.severity] || SEVERITY_BADGE.info
                        }`}
                      >
                        {item.count}
                      </span>
                      <ArrowRight size={14} />
                    </span>
                  </button>
                ))}
              </div>
            )}
          </div>

          {/* Cảnh báo điểm danh bất thường hôm nay */}
          <div className="bg-white p-5 rounded-2xl border border-slate-200 shadow-xs">
            <div className="flex items-center justify-between mb-3">
              <h3 className="text-sm font-bold text-slate-900 flex items-center gap-2">
                <ShieldAlert size={16} className="text-amber-600" />
                <span>Điểm cần chú ý trong ngày</span>
              </h3>
              <span className="text-xs text-slate-500">{alerts.length} mục</span>
            </div>

            {alerts.length === 0 ? (
              <p className="text-xs text-slate-400 py-4 text-center">
                Chưa ghi nhận bất thường nào trong ngày {dayjs(selectedDate).format('DD/MM/YYYY')}.
              </p>
            ) : (
              <div className="divide-y divide-slate-100 max-h-60 overflow-y-auto">
                {alerts.map((al, idx) => (
                  <div key={`${al.attendanceId || al.userId}-${idx}`} className="py-2.5 flex items-center justify-between gap-2 text-xs">
                    <div className="min-w-0">
                      <div className="font-semibold text-slate-800 truncate">{al.fullName}</div>
                      <div className="text-[11px] text-slate-500 truncate">
                        {al.department} • {al.detail}
                      </div>
                    </div>
                    <span className="shrink-0 font-mono text-[11px] px-2 py-0.5 rounded bg-slate-100 text-slate-700">
                      {al.checkInTime || '--:--'}
                    </span>
                  </div>
                ))}
              </div>
            )}
          </div>
        </div>

        {/* Cột phải (7/12): Tiến độ Kỳ công / Kỳ lương + Bảng theo Phòng ban */}
        <div className="lg:col-span-7 space-y-6">
          {/* Card tiến độ kỳ công & kỳ lương */}
          <div className={`grid grid-cols-1 ${payrollPeriod ? 'sm:grid-cols-2' : ''} gap-4`}>
            {timesheetPeriod && (
              <div
                onClick={() => navigate('/manager/timesheets')}
                className="cursor-pointer bg-white p-4 rounded-2xl border border-slate-200 shadow-xs hover:border-indigo-300 transition"
              >
                <div className="flex items-center justify-between mb-2">
                  <span className="text-xs font-bold text-slate-800 flex items-center gap-1.5">
                    <FileSpreadsheet size={15} className="text-indigo-600" />
                    Kỳ công {timesheetPeriod.month}/{timesheetPeriod.year}
                  </span>
                  <span className="text-[11px] font-semibold px-2 py-0.5 rounded-full bg-indigo-50 text-indigo-700">
                    {timesheetStatusText(timesheetPeriod.status)}
                  </span>
                </div>
                <div className="text-xs text-slate-600 mb-2">
                  Xác nhận phòng ban:{' '}
                  <strong>
                    {timesheetPeriod.confirmedDepartments}/{timesheetPeriod.totalDepartments} phòng
                  </strong>{' '}
                  ({confirmPercent}%)
                </div>
                <div className="w-full h-2 rounded-full bg-slate-100 overflow-hidden">
                  <div
                    className="h-full bg-indigo-600 rounded-full transition-all"
                    style={{ width: `${confirmPercent}%` }}
                  />
                </div>
              </div>
            )}

            {payrollPeriod && (
              <div
                onClick={() => navigate('/manager/payroll')}
                className="cursor-pointer bg-white p-4 rounded-2xl border border-slate-200 shadow-xs hover:border-emerald-300 transition"
              >
                <div className="flex items-center justify-between mb-2">
                  <span className="text-xs font-bold text-slate-800 flex items-center gap-1.5">
                    <Wallet size={15} className="text-emerald-600" />
                    Kỳ lương {payrollPeriod.month}/{payrollPeriod.year}
                  </span>
                  <span className="text-[11px] font-semibold px-2 py-0.5 rounded-full bg-emerald-50 text-emerald-700">
                    {payrollStatusText(payrollPeriod.latestRevisionState || payrollPeriod.periodStatus)}
                  </span>
                </div>
                <div className="text-xs text-slate-600">
                  Quỹ lương kỳ: <strong className="text-slate-900">{formatCurrencyVnd(payrollPeriod.totalFund)}</strong>
                </div>
                <div className="text-[11px] text-slate-500 mt-1">
                  {payrollPeriod.pendingDisbursementOrders > 0
                    ? `${payrollPeriod.pendingDisbursementOrders} lệnh chi chờ ký số`
                    : `${payrollPeriod.totalEmployees} nhân sự trong bảng lương`}
                </div>
              </div>
            )}
          </div>

          {/* Bảng tình hình theo phòng ban */}
          <div className="bg-white rounded-2xl border border-slate-200 shadow-xs overflow-hidden">
            <div className="p-4 border-b border-slate-200 flex items-center justify-between">
              <h3 className="text-sm font-bold text-slate-900">
                Tình hình chuyên cần theo phòng ban ({deptBreakdown.length})
              </h3>
              <span className="text-[11px] text-slate-500">Ngày {dayjs(selectedDate).format('DD/MM/YYYY')}</span>
            </div>
            <div className="overflow-x-auto">
              <table className="w-full text-left text-xs">
                <thead>
                  <tr className="bg-slate-50 border-b border-slate-200 text-slate-600 text-[11px] uppercase font-semibold">
                    <th className="py-2.5 px-3">Phòng ban</th>
                    <th className="py-2.5 px-2 text-center">Quân số</th>
                    <th className="py-2.5 px-3 w-36">Tỷ lệ có mặt</th>
                    <th className="py-2.5 px-2 text-center">Muộn</th>
                    <th className="py-2.5 px-2 text-center">Phép</th>
                    <th className="py-2.5 px-3 text-right">Công kỳ</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-100">
                  {deptBreakdown.length === 0 ? (
                    <tr>
                      <td colSpan={6} className="py-6 text-center text-slate-400">
                        Chưa có dữ liệu phòng ban trong phạm vi.
                      </td>
                    </tr>
                  ) : (
                    deptBreakdown.map((dept) => (
                      <tr key={dept.departmentName} className="hover:bg-slate-50/70">
                        <td className="py-2.5 px-3 font-semibold text-slate-800">{dept.departmentName}</td>
                        <td className="py-2.5 px-2 text-center font-mono text-slate-700">
                          {dept.checkedIn}/{dept.scheduled > 0 ? dept.scheduled : dept.totalEmployees}
                        </td>
                        <td className="py-2.5 px-3">
                          <div className="flex items-center gap-2">
                            <div className="flex-1 h-1.5 bg-slate-100 rounded-full overflow-hidden">
                              <div
                                className="h-full bg-emerald-500 rounded-full"
                                style={{ width: `${Math.min(100, dept.attendanceRate)}%` }}
                              />
                            </div>
                            <span className="font-mono text-[11px] text-slate-600 w-10 text-right">
                              {dept.attendanceRate}%
                            </span>
                          </div>
                        </td>
                        <td className="py-2.5 px-2 text-center font-mono text-amber-600 font-semibold">
                          {dept.late}
                        </td>
                        <td className="py-2.5 px-2 text-center font-mono text-blue-600">
                          {dept.approvedLeave}
                        </td>
                        <td className="py-2.5 px-3 text-right">
                          <span
                            className={`inline-flex items-center px-2 py-0.5 rounded-full text-[10px] font-semibold border ${
                              CONFIRM_BADGE[dept.timesheetConfirmationStatus] || CONFIRM_BADGE.PENDING
                            }`}
                          >
                            {getTimesheetConfirmStatusLabel(dept.timesheetConfirmationStatus)}
                          </span>
                        </td>
                      </tr>
                    ))
                  )}
                </tbody>
              </table>
            </div>
          </div>
        </div>
      </div>

      {/* TẦNG 4: Chi tiết chấm công trong ngày (kèm lọc nhanh & đối soát ảnh) */}
      <div className="bg-white rounded-2xl border border-slate-200 shadow-xs overflow-hidden w-full max-w-full">
        <div className="p-4 border-b border-slate-200 flex flex-col sm:flex-row sm:items-center justify-between gap-3">
          <div>
            <h3 className="text-sm font-bold text-slate-900">
              Chi tiết chấm công ngày {dayjs(selectedDate).format('DD/MM/YYYY')} ({filteredRecords.length}/{dailyRecords.length} bản ghi)
            </h3>
          </div>

          <div className="flex flex-wrap items-center gap-2">
            <div className="inline-flex rounded-xl bg-slate-100 p-1 text-xs">
              {[
                { key: 'ALL', label: 'Tất cả' },
                { key: 'LATE', label: 'Đi muộn' },
                { key: 'OPEN_SHIFT', label: 'Chưa tan ca' },
                { key: 'REMOTE', label: 'Từ xa' },
              ].map((tab) => (
                <button
                  key={tab.key}
                  type="button"
                  onClick={() => setRecordFilter(tab.key)}
                  className={`px-2.5 py-1 rounded-lg font-medium transition ${
                    recordFilter === tab.key
                      ? 'bg-white text-indigo-700 shadow-xs'
                      : 'text-slate-600 hover:text-slate-900'
                  }`}
                >
                  {tab.label}
                </button>
              ))}
            </div>

            <div className="relative">
              <Search size={14} className="absolute left-2.5 top-1/2 -translate-y-1/2 text-slate-400" />
              <input
                type="text"
                value={searchQuery}
                onChange={(e) => setSearchQuery(e.target.value)}
                placeholder="Tìm nhân viên..."
                className="pl-8 pr-3 py-1.5 text-xs border border-slate-200 rounded-xl focus:outline-none focus:border-indigo-400 w-44"
              />
            </div>
          </div>
        </div>

        <div className="overflow-x-auto w-full max-w-full">
          <table className="w-full min-w-[860px] text-left text-xs">
            <thead>
              <tr className="bg-slate-50 border-b border-slate-200 text-slate-600 uppercase tracking-wider text-[11px] font-semibold">
                <th className="w-[22%] py-3 px-3 whitespace-nowrap">Nhân viên</th>
                <th className="w-[16%] py-3 px-3 whitespace-nowrap">Phòng ban</th>
                <th className="w-[11%] py-3 px-3 whitespace-nowrap">Vào ca</th>
                <th className="w-[11%] py-3 px-3 whitespace-nowrap">Tan ca</th>
                <th className="w-[10%] py-3 px-3 text-center whitespace-nowrap">Tổng phút</th>
                <th className="w-[10%] py-3 px-3 text-center whitespace-nowrap">Trạng thái</th>
                <th className="w-[10%] py-3 px-3 text-center whitespace-nowrap">Ảnh đối soát</th>
                <th className="w-[10%] py-3 px-3 text-right whitespace-nowrap">Thao tác</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-100">
              {loading ? (
                <tr>
                  <td colSpan={8} className="py-8 text-center text-slate-400">
                    <span className="inline-flex items-center gap-2">
                      <RefreshCw size={14} className="animate-spin" /> Đang tải dữ liệu chấm công...
                    </span>
                  </td>
                </tr>
              ) : loadError && dailyRecords.length === 0 ? (
                <tr>
                  <td colSpan={8} className="py-8 text-center text-slate-400">
                    Không tải được danh sách chấm công. Vui lòng thử lại.
                  </td>
                </tr>
              ) : filteredRecords.length === 0 ? (
                <tr>
                  <td colSpan={8} className="py-8 text-center text-slate-400">
                    Không có bản ghi chấm công nào khớp bộ lọc trong ngày này.
                  </td>
                </tr>
              ) : (
                filteredRecords.map((r) => (
                  <tr key={r.id} className="hover:bg-slate-50/80 transition">
                    <td className="py-3 px-3 min-w-0">
                      <div className="font-semibold text-slate-900 text-xs truncate max-w-[180px]" title={r.name}>
                        {r.name}
                      </div>
                    </td>
                    <td className="py-3 px-3 min-w-0">
                      <div className="text-slate-600 text-xs truncate max-w-[140px]" title={r.department}>
                        {r.department || '—'}
                      </div>
                    </td>
                    <td className="py-3 px-3 font-mono font-medium text-emerald-700 text-xs whitespace-nowrap">
                      {r.checkInTime || '—'}
                    </td>
                    <td className="py-3 px-3 font-mono font-medium text-indigo-700 text-xs whitespace-nowrap">
                      {r.checkOutTime || '—'}
                    </td>
                    <td className="py-3 px-3 text-center font-mono text-slate-700 text-xs whitespace-nowrap">
                      {r.totalHours ? `${r.totalHours} phút` : '—'}
                    </td>
                    <td className="py-3 px-3 text-center whitespace-nowrap">
                      {renderStatusBadge(r.status)}
                    </td>
                    <td className="py-3 px-3 text-center whitespace-nowrap">
                      <div className="flex items-center justify-center gap-1.5">
                        {r.snapshotPath && (
                          <button
                            onClick={() =>
                              setPreviewSnapshot({ title: `Check-in: ${r.name}`, url: r.snapshotPath })
                            }
                            title="Xem ảnh Check-in"
                            aria-label={`Xem ảnh bằng chứng vào ca của ${r.name}`}
                            className="p-1 text-indigo-600 hover:bg-indigo-50 rounded transition"
                          >
                            <Camera size={14} />
                          </button>
                        )}
                        {r.snapshotOutPath && (
                          <button
                            onClick={() =>
                              setPreviewSnapshot({ title: `Check-out: ${r.name}`, url: r.snapshotOutPath })
                            }
                            title="Xem ảnh Check-out"
                            aria-label={`Xem ảnh bằng chứng tan ca của ${r.name}`}
                            className="p-1 text-emerald-600 hover:bg-emerald-50 rounded transition"
                          >
                            <Camera size={14} />
                          </button>
                        )}
                        {!r.snapshotPath && !r.snapshotOutPath && (
                          <span className="text-slate-300 text-xs">—</span>
                        )}
                      </div>
                    </td>
                    <td className="py-3 px-3 text-right whitespace-nowrap">
                      {canManualCheckout && r.checkInTime && (!r.checkOutTime || r.checkOutTime === '--:--:--') && (
                        <Popconfirm
                          title="Check-out thủ công?"
                          description="Xác nhận check-out cho nhân viên này ngay bây giờ."
                          onConfirm={() => handleManualCheckout(r.id)}
                          okText="Check-out"
                          cancelText="Hủy"
                        >
                          <button className="px-2 py-1 bg-indigo-50 text-indigo-600 hover:bg-indigo-100 rounded text-xs font-semibold transition">
                            Chốt ca
                          </button>
                        </Popconfirm>
                      )}
                    </td>
                  </tr>
                ))
              )}
            </tbody>
          </table>
        </div>
      </div>

      {/* Snapshot Preview Modal */}
      <Modal
        title={previewSnapshot?.title || 'Ảnh Bằng Chứng Điểm Danh'}
        open={Boolean(previewSnapshot)}
        onCancel={() => setPreviewSnapshot(null)}
        footer={null}
      >
        {previewSnapshot?.url && (
          <div className="mt-2 flex justify-center">
            <img
              src={previewSnapshot.url}
              alt={previewSnapshot.title || 'Ảnh bằng chứng điểm danh'}
              className="max-h-96 rounded-xl object-contain border border-slate-200 shadow-sm"
            />
          </div>
        )}
      </Modal>
    </div>
  );
};

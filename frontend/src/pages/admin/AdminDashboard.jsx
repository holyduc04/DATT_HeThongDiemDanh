import React, { useState, useEffect, useCallback, useMemo } from 'react';
import { reportApi } from '../../api/reportApi';
import { userApi } from '../../api/userApi';
import { attendanceApi } from '../../api/attendanceApi';
import { getErrorMessage, UI_MESSAGES } from '../../api/axiosClient';
import {
  LayoutDashboard,
  Users,
  CheckCircle,
  Clock,
  UserX,
  Download,
  RefreshCw,
  Camera,
  AlertTriangle,
} from 'lucide-react';
import { DatePicker, Select, App, Modal, Popconfirm } from 'antd';
import dayjs from 'dayjs';
import { Chart as ChartJS, ArcElement, Tooltip, Legend, CategoryScale, LinearScale, BarElement } from 'chart.js';
import { Doughnut } from 'react-chartjs-2';
import { getAttendanceStatusLabel } from '../../utils/displayLabels';
import { useAuth } from '../../context/AuthContext';

ChartJS.register(ArcElement, Tooltip, Legend, CategoryScale, LinearScale, BarElement);

export const AdminDashboard = () => {
  const { message } = App.useApp();
  const { user, hasPermission, hasAnyPermission } = useAuth();
  const canExportReport = hasPermission('report:export');
  const canManualCheckout = hasPermission('attendance:manual_checkout');
  const canReadUsers = hasAnyPermission(['user:read', 'user:read_core', 'user:onboard']);
  const hasExecutiveReport = hasPermission('report:executive');
  const [selectedDate, setSelectedDate] = useState(dayjs().format('YYYY-MM-DD'));
  const [selectedDept, setSelectedDept] = useState('ALL');
  const [summary, setSummary] = useState(null);
  const [dailyRecords, setDailyRecords] = useState([]);
  const [departments, setDepartments] = useState(['ALL']);
  const [users, setUsers] = useState([]);
  const [loading, setLoading] = useState(false);
  const [loadError, setLoadError] = useState('');
  const [exporting, setExporting] = useState(false);

  // Snapshot modal
  const [previewSnapshot, setPreviewSnapshot] = useState(null);

  const loadDashboard = useCallback(async () => {
    setLoading(true);
    setLoadError('');
    try {
      const [sumRes, recordsRes, usersRes] = await Promise.all([
        userApi.getDashboardSummary(),
        reportApi.getDailyRecords({
          date: selectedDate,
          department: selectedDept === 'ALL' ? undefined : selectedDept,
        }),
        canReadUsers ? userApi.getAllUsers().catch(() => []) : Promise.resolve([]),
      ]);

      setSummary(sumRes);
      setDailyRecords(recordsRes || []);

      const safeUsers = usersRes || [];
      setUsers(safeUsers);
      const sourceDepts = safeUsers.length > 0
        ? safeUsers.map((u) => u.department)
        : (recordsRes || []).map((r) => r.department || r.departmentName);
      const depts = ['ALL', ...new Set(sourceDepts.filter(Boolean))];
      setDepartments(depts);
    } catch (err) {
      console.error('Error loading dashboard:', err);
      setLoadError('Không thể tải dữ liệu bảng điều khiển. Vui lòng kiểm tra kết nối và thử lại.');
    } finally {
      setLoading(false);
    }
  }, [selectedDate, selectedDept, canReadUsers]);

  useEffect(() => {
    loadDashboard();
  }, [loadDashboard]);

  // Export Excel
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

  // Manual Check-out
  const handleManualCheckout = async (recordId) => {
    try {
      await attendanceApi.manualCheckout(recordId);
      message.success('Đã ghi nhận check-out thủ công thành công!');
      loadDashboard();
    } catch (err) {
      message.error(getErrorMessage(err, UI_MESSAGES.attendance.manualCheckoutFailed));
    }
  };

  // Khi lọc theo phòng ban, tổng nhân sự phải tính theo phạm vi đang lọc,
  // nếu không "Chưa có mặt" sẽ lấy tổng toàn công ty trừ số đã check-in của phòng ban khác.
  const totalEmployees = useMemo(() => {
    if (selectedDept === 'ALL') return summary?.totalEmployees || 0;
    if (users.length > 0) return users.filter((u) => u.department === selectedDept).length;
    return dailyRecords.length || summary?.totalEmployees || 0;
  }, [selectedDept, summary, users, dailyRecords]);

  const scopeLabel = hasExecutiveReport
    ? 'Toàn công ty'
    : (user?.branchName && user?.role === 'ROLE_DIRECTOR'
      ? user.branchName
      : user?.department || user?.branchName || 'Phạm vi quản lý');

  const checkedInCount = dailyRecords.filter((r) => r.checkInTime && r.checkInTime !== '--:--:--').length;
  const lateCount = dailyRecords.filter((r) => (r.status || '').includes('LATE')).length;
  const onTimeCount = Math.max(0, checkedInCount - lateCount);
  const absentCount = Math.max(0, totalEmployees - checkedInCount);

  // Biểu đồ Doughnut tỷ lệ chấm công
  const doughnutData = {
    labels: ['Đúng giờ', 'Đi muộn', 'Chưa có mặt'],
    datasets: [
      {
        data: [onTimeCount, lateCount, absentCount],
        backgroundColor: ['#10b981', '#f59e0b', '#ef4444'],
        borderWidth: 0,
      },
    ],
  };

  const renderStatusBadge = (status) => {
    if (!status) return <span className="text-slate-300">—</span>;
    return <span className="inline-flex items-center rounded-full bg-slate-100 px-2 py-0.5 text-[10px] font-medium text-slate-700">{getAttendanceStatusLabel(status)}</span>;
  };

  return (
    <div className="space-y-6 pb-12">
      {/* Header Bar */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4 bg-white p-5 rounded-2xl border border-slate-200 shadow-xs">
        <div>
          <h2 className="text-xl font-bold text-slate-800 flex items-center gap-2">
            <LayoutDashboard className="text-indigo-600" size={22} />
            <span>Tổng Quan Điểm Danh Hôm Nay</span>
          </h2>
          <p className="text-xs text-slate-500 mt-1">
            Theo dõi quân số trực tuyến, phát hiện đi muộn và đối soát ảnh chụp camera.
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          <DatePicker
            value={dayjs(selectedDate)}
            onChange={(d) => d && setSelectedDate(d.format('YYYY-MM-DD'))}
            format="YYYY-MM-DD"
          />

          <Select
            value={selectedDept}
            onChange={setSelectedDept}
            className="w-40"
            options={departments.map((d) => ({
              label: d === 'ALL' ? 'Tất cả phòng ban' : d,
              value: d,
            }))}
          />

          {canExportReport && (
            <button
              onClick={handleExportAttendanceExcel}
              disabled={exporting}
              className="inline-flex items-center gap-1.5 px-3.5 py-2 bg-emerald-600 hover:bg-emerald-500 text-white rounded-xl text-xs font-semibold shadow-xs transition"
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

      {/* KPI Cards Grid */}
      {loadError && (
        <div
          role="alert"
          className="flex flex-col sm:flex-row sm:items-center justify-between gap-3 p-4 bg-red-50 rounded-xl border border-red-200"
        >
          <div className="flex items-start gap-2.5 text-red-800 text-xs">
            <AlertTriangle size={16} className="text-red-500 shrink-0 mt-0.5" />
            <span>{loadError}</span>
          </div>
          <button
            onClick={loadDashboard}
            className="shrink-0 inline-flex items-center gap-1.5 px-3 py-1.5 bg-white border border-red-300 rounded-lg text-xs font-semibold text-red-700 hover:bg-red-100 transition"
          >
            <RefreshCw size={13} /> Thử lại
          </button>
        </div>
      )}

      <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-4">
        <div className="bg-white p-4 rounded-xl border border-slate-200 shadow-xs flex items-center gap-4">
          <div className="w-12 h-12 rounded-xl bg-indigo-50 text-indigo-600 flex items-center justify-center font-bold">
            <Users size={24} />
          </div>
          <div>
            <div className="text-xs text-slate-500 font-medium">Tổng số nhân sự</div>
            <div className="text-2xl font-bold text-slate-900">{loading && !summary ? '—' : totalEmployees}</div>
          </div>
        </div>

        <div className="bg-white p-4 rounded-xl border border-slate-200 shadow-xs flex items-center gap-4">
          <div className="w-12 h-12 rounded-xl bg-emerald-50 text-emerald-600 flex items-center justify-center font-bold">
            <CheckCircle size={24} />
          </div>
          <div>
            <div className="text-xs text-slate-500 font-medium">Đã vào ca (Check-in)</div>
            <div className="text-2xl font-bold text-emerald-600">{checkedInCount}</div>
          </div>
        </div>

        <div className="bg-white p-4 rounded-xl border border-slate-200 shadow-xs flex items-center gap-4">
          <div className="w-12 h-12 rounded-xl bg-amber-50 text-amber-600 flex items-center justify-center font-bold">
            <Clock size={24} />
          </div>
          <div>
            <div className="text-xs text-slate-500 font-medium">Điểm danh muộn</div>
            <div className="text-2xl font-bold text-amber-600">{lateCount}</div>
          </div>
        </div>

        <div className="bg-white p-4 rounded-xl border border-slate-200 shadow-xs flex items-center gap-4">
          <div className="w-12 h-12 rounded-xl bg-red-50 text-red-600 flex items-center justify-center font-bold">
            <UserX size={24} />
          </div>
          <div>
            <div className="text-xs text-slate-500 font-medium">Chưa có mặt / Vắng</div>
            <div className="text-2xl font-bold text-red-600">{absentCount}</div>
          </div>
        </div>
      </div>

      {/* Chart & Summary Row */}
      <div className="grid grid-cols-1 lg:grid-cols-3 gap-6">
        <div className="bg-white p-5 rounded-2xl border border-slate-200 shadow-xs flex flex-col items-center justify-center">
          <h3 className="text-sm font-bold text-slate-800 mb-3 self-start">Tỷ lệ chuyên cần</h3>
          <div className="w-48 h-48">
            <Doughnut
              data={doughnutData}
              options={{
                responsive: true,
                maintainAspectRatio: false,
                plugins: { legend: { position: 'bottom' } },
              }}
            />
          </div>
        </div>

        <div className="lg:col-span-2 bg-white p-5 rounded-2xl border border-slate-200 shadow-xs flex flex-col justify-between">
          <div>
            <h3 className="text-sm font-bold text-slate-800 mb-2">Tóm tắt tình hình vận hành ca</h3>
            <p className="text-xs text-slate-500 mb-4">
              Ngày ghi nhận: <strong>{selectedDate}</strong> • Khu vực: <strong>{selectedDept === 'ALL' ? scopeLabel : selectedDept}</strong>
            </p>
            <div className="grid grid-cols-2 gap-3 text-xs">
              <div className="p-3 bg-slate-50 rounded-xl border border-slate-100">
                <span className="text-slate-500">Tỷ lệ có mặt:</span>{' '}
                <strong className="text-slate-800 text-sm">
                  {totalEmployees > 0 ? ((checkedInCount / totalEmployees) * 100).toFixed(1) : 0}%
                </strong>
              </div>
              <div className="p-3 bg-slate-50 rounded-xl border border-slate-100">
                <span className="text-slate-500">Tỷ lệ đúng giờ:</span>{' '}
                <strong className="text-emerald-700 text-sm">
                  {checkedInCount > 0 ? ((onTimeCount / checkedInCount) * 100).toFixed(1) : 0}%
                </strong>
              </div>
            </div>
          </div>

          <div className="p-3 bg-indigo-50/50 rounded-xl border border-indigo-100 text-xs text-indigo-900 mt-4 flex items-center justify-between">
            <span>Tính năng kiểm tra đối soát ảnh snapshot check-in & check-out hoạt động 24/7.</span>
          </div>
        </div>
      </div>

      {/* Daily Records Live Table */}
      <div className="bg-white rounded-2xl border border-slate-200 shadow-xs overflow-hidden w-full max-w-full">
        <div className="p-4 border-b border-slate-200 flex items-center justify-between">
          <h3 className="text-sm font-bold text-slate-800">
            Chi tiết chấm công ngày {selectedDate} ({dailyRecords.length} bản ghi)
          </h3>
        </div>

        <div className="overflow-x-auto w-full max-w-full">
          <table className="w-full min-w-[900px] text-left text-xs">
            <thead>
              <tr className="bg-slate-50 border-b border-slate-200 text-slate-600 uppercase tracking-wider text-[11px] font-semibold">
                <th className="w-[22%] py-3 px-2 sm:px-3 whitespace-nowrap">Nhân viên</th>
                <th className="w-[15%] py-3 px-2 sm:px-3 whitespace-nowrap">Phòng ban</th>
                <th className="w-[11%] py-3 px-2 sm:px-3 whitespace-nowrap">Vào ca</th>
                <th className="w-[11%] py-3 px-2 sm:px-3 whitespace-nowrap">Tan ca</th>
                <th className="w-[9%] py-3 px-2 sm:px-3 text-center whitespace-nowrap">Tổng phút</th>
                <th className="w-[8%] py-3 px-2 sm:px-3 text-center whitespace-nowrap">Trạng thái</th>
                <th className="w-[12%] py-3 px-2 sm:px-3 text-center whitespace-nowrap">Bằng chứng Face</th>
                <th className="w-[12%] py-3 px-2 sm:px-3 text-right whitespace-nowrap">Thao tác</th>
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
              ) : dailyRecords.length === 0 ? (
                <tr>
                  <td colSpan={8} className="py-8 text-center text-slate-400">
                    Chưa có nhân viên nào check-in trong ngày này.
                  </td>
                </tr>
              ) : (
                dailyRecords.map((r) => (
                  <tr key={r.id} className="hover:bg-slate-50/80 transition">
                    <td className="py-3 px-2 sm:px-3 min-w-0">
                      <div className="font-semibold text-slate-900 text-xs truncate max-w-[160px]" title={r.name}>{r.name}</div>
                    </td>
                    <td className="py-3 px-2 sm:px-3 min-w-0">
                      <div className="text-slate-600 text-xs truncate max-w-[130px]" title={r.department}>{r.department || '—'}</div>
                    </td>
                    <td className="py-3 px-2 sm:px-3 font-mono font-medium text-emerald-700 text-xs whitespace-nowrap">
                      {r.checkInTime || '—'}
                    </td>
                    <td className="py-3 px-2 sm:px-3 font-mono font-medium text-indigo-700 text-xs whitespace-nowrap">
                      {r.checkOutTime || '—'}
                    </td>
                    <td className="py-3 px-2 sm:px-3 text-center font-mono text-slate-700 text-xs whitespace-nowrap">
                      {r.totalHours ? `${r.totalHours} phút` : '—'}
                    </td>
                    <td className="py-3 px-2 sm:px-3 text-center whitespace-nowrap">
                      {renderStatusBadge(r.status)}
                    </td>
                    <td className="py-3 px-2 sm:px-3 text-center whitespace-nowrap">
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
                    <td className="py-3 px-2 sm:px-3 text-right whitespace-nowrap">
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

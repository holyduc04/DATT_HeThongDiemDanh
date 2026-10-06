import React, { useState, useEffect, useCallback } from 'react';
import { reportApi } from '../../api/reportApi';
import { useAuth } from '../../context/AuthContext';
import {
  BadgeDollarSign,
  Download,
  DollarSign,
  TrendingDown,
  Award,
  RefreshCw,
  AlertTriangle,
  Lock,
  Calculator,
  ShieldCheck,
} from 'lucide-react';
import { Select, App, Tag, Tooltip, Popconfirm, Button } from 'antd';
import dayjs from 'dayjs';

export const Payroll = () => {
  const { message } = App.useApp();
  const { hasPermission } = useAuth();
  const currentMonth = dayjs().month() + 1;
  const currentYear = dayjs().year();

  const [month, setMonth] = useState(currentMonth);
  const [year, setYear] = useState(currentYear);
  const [payrollList, setPayrollList] = useState([]);
  const [periodInfo, setPeriodInfo] = useState({ status: "DRAFT", lockedByName: null, lockedAt: null });
  const [loading, setLoading] = useState(false);
  const [loadError, setLoadError] = useState('');
  const [exporting, setExporting] = useState(false);
  const [locking, setLocking] = useState(false);

  const canCalculate = hasPermission('payroll:calculate');
  const canLock = hasPermission('payroll:lock');
  const canExport = hasPermission('payroll:export');

  const loadPayroll = useCallback(async () => {
    setLoading(true);
    setLoadError('');
    try {
      const res = await reportApi.getMonthlyPayroll(month, year);
      if (res && res.records) {
        setPayrollList(res.records);
        setPeriodInfo({ status: res.status, lockedByName: res.lockedByName, lockedAt: res.lockedAt });
      } else {
        setPayrollList(Array.isArray(res) ? res : []);
        setPeriodInfo({ status: "DRAFT", lockedByName: null, lockedAt: null });
      }
    } catch {
      setLoadError('Không thể tải bảng lương tháng. Vui lòng kiểm tra kết nối và thử lại.');
      message.error('Không thể tải bảng lương tháng!');
    } finally {
      setLoading(false);
    }
  }, [month, year, message]);

  useEffect(() => {
    loadPayroll();
  }, [loadPayroll]);

  const handleLockPayroll = async () => {
    setLocking(true);
    try {
      const res = await reportApi.lockMonthlyPayroll(month, year);
      message.success(`Kỳ lương Tháng ${month}/${year} đã được niêm phong bất biến thành công!`);
      if (res && res.records) {
        setPayrollList(res.records);
        setPeriodInfo({ status: res.status, lockedByName: res.lockedByName, lockedAt: res.lockedAt });
      } else {
        await loadPayroll();
      }
    } catch (err) {
      const errMsg = err.response?.data?.message || "Không thể khóa sổ kỳ lương!";
      message.error(errMsg);
    } finally {
      setLocking(false);
    }
  };

  const handleExportExcel = async () => {
    setExporting(true);
    try {
      const blob = await reportApi.exportMonthlyPayroll(month, year);
      const url = window.URL.createObjectURL(new Blob([blob]));
      const link = document.createElement('a');
      link.href = url;
      link.setAttribute('download', `BangLuong_Thang${month}_${year}.xlsx`);
      document.body.appendChild(link);
      link.click();
      link.remove();
      message.success('Đã tải xuống file Excel bảng lương!');
    } catch {
      message.error('Không thể xuất file Excel bảng lương!');
    } finally {
      setExporting(false);
    }
  };

  // Tính tổng quỹ lương và phạt
  const totalFund = payrollList.reduce((acc, item) => acc + (item.finalSalary || 0), 0);
  const totalPenalty = payrollList.reduce((acc, item) => acc + (item.penaltyAmount || 0), 0);
  const avgWorkDays =
    payrollList.length > 0
      ? (
          payrollList.reduce((acc, item) => acc + (item.paidDays || 0), 0) / payrollList.length
        ).toFixed(1)
      : 0;

  return (
    <div className="space-y-6 pb-12">
      {/* Header */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4 bg-white p-5 rounded-2xl border border-slate-200 shadow-xs">
        <div>
          <div className="flex items-center gap-2 flex-wrap">
            <h2 className="text-xl font-bold text-slate-800 flex items-center gap-2">
              <BadgeDollarSign className="text-indigo-600" size={22} />
              <span>Bảng Tính Lương Tự Động Theo Chấm Công</span>
            </h2>
            {periodInfo.status === "LOCKED" ? (
              <Tag color="success" className="flex items-center gap-1 font-semibold px-2 py-0.5">
                <ShieldCheck size={14} />
                <span>ĐÃ KHÓA SỔ BẤT BIẾN</span>
              </Tag>
            ) : (
              <Tag color="warning" className="flex items-center gap-1 font-semibold px-2 py-0.5">
                <RefreshCw size={13} />
                <span>BẢN NHÁP (ĐANG TÍNH)</span>
              </Tag>
            )}
            {canLock ? (
              <Tag color="purple" className="flex items-center gap-1 font-medium">
                <ShieldCheck size={13} />
                <span>Người phê duyệt & Khóa sổ (Checker)</span>
              </Tag>
            ) : canCalculate ? (
              <Tag color="blue" className="flex items-center gap-1 font-medium">
                <Calculator size={13} />
                <span>Người lập bảng lương (Maker)</span>
              </Tag>
            ) : (
              <Tag color="default">Chế độ xem giám sát</Tag>
            )}
          </div>
          <p className="text-xs text-slate-500 mt-1">
            Tổng hợp ngày công thực tế, trừ phạt đi muộn/về sớm và tính toán lương thực lĩnh theo tháng.
          </p>
        </div>

        <div className="flex items-center gap-2 flex-wrap">
          <Select
            value={month}
            onChange={setMonth}
            aria-label="Chọn tháng xem bảng lương"
            className="w-28"
            options={Array.from({ length: 12 }, (_, i) => ({
              label: `Tháng ${i + 1}`,
              value: i + 1,
            }))}
          />
          <Select
            value={year}
            onChange={setYear}
            aria-label="Chọn năm xem bảng lương"
            className="w-24"
            options={[currentYear - 1, currentYear, currentYear + 1].map((y) => ({
              label: `${y}`,
              value: y,
            }))}
          />

          {canCalculate && periodInfo.status !== "LOCKED" && (
            <Button
              icon={<RefreshCw size={14} className={loading ? 'animate-spin' : ''} />}
              onClick={loadPayroll}
              loading={loading}
            >
              Tính toán lại
            </Button>
          )}

          {canExport && (
            <button
              onClick={handleExportExcel}
              disabled={exporting || payrollList.length === 0}
              className="inline-flex items-center gap-2 px-3.5 py-2 bg-emerald-600 hover:bg-emerald-500 text-white rounded-xl text-xs font-semibold shadow-xs disabled:opacity-50 transition"
            >
              <Download size={15} />
              <span>{exporting ? 'Đang xuất...' : 'Xuất Excel'}</span>
            </button>
          )}

          {canLock && (
            <Popconfirm
              title="Xác nhận khóa sổ kỳ lương?"
              description={`Sau khi khóa sổ kỳ lương Tháng ${month}/${year}, toàn bộ số liệu công và lương sẽ được niêm phong bất biến.`}
              onConfirm={handleLockPayroll}
              okText="Khóa sổ"
              cancelText="Hủy"
            >
              <button
                disabled={payrollList.length === 0 || periodInfo.status === "LOCKED" || locking}
                className="inline-flex items-center gap-1.5 px-3.5 py-2 bg-purple-600 hover:bg-purple-500 text-white rounded-xl text-xs font-semibold shadow-xs disabled:opacity-50 transition"
              >
                <Lock size={14} />
                <span>{periodInfo.status === "LOCKED" ? "Đã khóa sổ" : locking ? "Đang khóa..." : "Khóa sổ kỳ lương"}</span>
              </button>
            </Popconfirm>
          )}
        </div>
      </div>

      {/* KPI Cards */}
      <div className="grid grid-cols-1 sm:grid-cols-3 gap-4">
        <div className="bg-white p-4 rounded-xl border border-slate-200 shadow-xs flex items-center gap-4">
          <div className="w-12 h-12 rounded-xl bg-indigo-50 text-indigo-600 flex items-center justify-center font-bold">
            <DollarSign size={24} />
          </div>
          <div>
            <div className="text-xs text-slate-500 font-medium">Tổng quỹ lương chi trả</div>
            <div className="text-2xl font-bold text-slate-900">
              {Number(totalFund).toLocaleString('vi-VN')} <span className="text-xs font-normal text-slate-400">đ</span>
            </div>
          </div>
        </div>

        <div className="bg-white p-4 rounded-xl border border-slate-200 shadow-xs flex items-center gap-4">
          <div className="w-12 h-12 rounded-xl bg-red-50 text-red-600 flex items-center justify-center font-bold">
            <TrendingDown size={24} />
          </div>
          <div>
            <div className="text-xs text-slate-500 font-medium">Tổng tiền phạt vi phạm</div>
            <div className="text-2xl font-bold text-red-600">
              {Number(totalPenalty).toLocaleString('vi-VN')} <span className="text-xs font-normal text-slate-400">đ</span>
            </div>
          </div>
        </div>

        <div className="bg-white p-4 rounded-xl border border-slate-200 shadow-xs flex items-center gap-4">
          <div className="w-12 h-12 rounded-xl bg-emerald-50 text-emerald-600 flex items-center justify-center font-bold">
            <Award size={24} />
          </div>
          <div>
            <div className="text-xs text-slate-500 font-medium">Ngày công trung bình / người</div>
            <div className="text-2xl font-bold text-emerald-700">
              {avgWorkDays} <span className="text-xs font-normal text-slate-400">ngày</span>
            </div>
          </div>
        </div>
      </div>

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
            onClick={loadPayroll}
            className="shrink-0 inline-flex items-center gap-1.5 px-3 py-1.5 bg-white border border-red-300 rounded-lg text-xs font-semibold text-red-700 hover:bg-red-100 transition"
          >
            <RefreshCw size={13} /> Thử lại
          </button>
        </div>
      )}

      {/* Payroll Table */}
      <div className="bg-white rounded-2xl border border-slate-200 shadow-xs overflow-hidden">
        <div className="overflow-x-auto">
          <table className="w-full text-left text-xs">
            <thead>
              <tr className="bg-slate-50 border-b border-slate-200 text-slate-600 uppercase tracking-wider text-[11px] font-semibold">
                <th className="w-[15%] py-3 px-2 sm:px-3 whitespace-nowrap">Họ tên</th>
                <th className="w-[12%] py-3 px-2 sm:px-3 whitespace-nowrap">Phòng ban</th>
                <th className="w-[11%] py-3 px-2 sm:px-3 text-right whitespace-nowrap">Lương cơ bản</th>
                <th className="w-[7%] py-3 px-2 sm:px-3 text-center whitespace-nowrap">Công chuẩn</th>
                <th className="w-[8%] py-3 px-2 sm:px-3 text-center whitespace-nowrap">Công tính</th>
                <th className="w-[9%] py-3 px-2 sm:px-3 text-center whitespace-nowrap">Muộn / Sớm</th>
                <th className="w-[6%] py-3 px-2 sm:px-3 text-center whitespace-nowrap">Vắng</th>
                <th className="w-[10%] py-3 px-2 sm:px-3 text-right whitespace-nowrap">Tiền phạt</th>
                <th className="w-[14%] py-3 px-2 sm:px-3 text-right whitespace-nowrap font-bold text-slate-900">Thực lĩnh</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-100">
              {loading && payrollList.length === 0 ? (
                <tr>
                  <td colSpan={9} className="py-8 text-center text-slate-400">
                    <span className="inline-flex items-center gap-2">
                      <RefreshCw size={14} className="animate-spin" /> Đang tải bảng lương...
                    </span>
                  </td>
                </tr>
              ) : payrollList.length === 0 ? (
                <tr>
                  <td colSpan={9} className="py-8 text-center text-slate-400">
                    {loadError ? 'Không tải được bảng lương. Vui lòng thử lại.' : `Không có dữ liệu bảng lương cho tháng ${month}/${year}.`}
                  </td>
                </tr>
              ) : (
                payrollList.map((p) => (
                  <tr key={p.userId} className="hover:bg-slate-50/80 transition">
                    <td className="py-3 px-2 sm:px-3 min-w-0">
                      <div className="font-semibold text-slate-900 text-xs truncate max-w-[140px] xl:max-w-none" title={p.fullName}>
                        {p.fullName}
                      </div>
                    </td>
                    <td className="py-3 px-2 sm:px-3 min-w-0">
                      <div className="text-slate-600 text-xs truncate max-w-[120px] xl:max-w-none" title={p.department || 'Chưa xếp'}>
                        {p.department || 'Chưa xếp'}
                      </div>
                    </td>
                    <td className="py-3 px-2 sm:px-3 text-right font-mono text-slate-700 text-xs whitespace-nowrap">
                      {Number(p.baseSalary || 0).toLocaleString('vi-VN')} đ
                    </td>
                    <td className="py-3 px-2 sm:px-3 text-center font-mono text-slate-600 text-xs whitespace-nowrap">
                      {p.standardDays}
                    </td>
                    <td className="py-3 px-2 sm:px-3 text-center font-bold text-emerald-700 font-mono text-xs whitespace-nowrap">
                      {p.paidDays}
                    </td>
                    <td className="py-3 px-2 sm:px-3 text-center whitespace-nowrap text-xs">
                      <span className="text-amber-600 font-semibold">{p.lateDays || 0}</span>
                      <span className="text-slate-300 mx-1">/</span>
                      <span className="text-purple-600 font-semibold">{p.earlyLeaveDays || 0}</span>
                    </td>
                    <td className="py-3 px-2 sm:px-3 text-center whitespace-nowrap text-xs">
                      {p.absentDays > 0 ? (
                        <span className="text-red-600 font-bold">{p.absentDays}</span>
                      ) : (
                        <span className="text-slate-400">0</span>
                      )}
                    </td>
                    <td className="py-3 px-2 sm:px-3 text-right text-red-600 font-mono text-xs whitespace-nowrap">
                      {p.penaltyAmount > 0
                        ? `-${Number(p.penaltyAmount).toLocaleString('vi-VN')} đ`
                        : '—'}
                    </td>
                    <td className="py-3 px-2 sm:px-3 text-right font-mono font-extrabold text-xs text-indigo-700 whitespace-nowrap">
                      {Number(p.finalSalary || 0).toLocaleString('vi-VN')} đ
                    </td>
                  </tr>
                ))
              )}
            </tbody>
          </table>
        </div>
      </div>
    </div>
  );
};

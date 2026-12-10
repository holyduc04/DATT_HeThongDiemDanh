import React, { useState, useEffect, useCallback } from 'react';
import { reportApi } from '../../api/reportApi';
import { getErrorMessage, UI_MESSAGES } from '../../api/axiosClient';
import { salaryAdvanceApi } from '../../api/salaryAdvanceApi';
import { digitalSignatureApi } from '../../api/digitalSignatureApi';
import { getRequestStatusLabel, getDisbursementStatusLabel } from '../../utils/displayLabels';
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
  Wallet,
  Plus,
  Check,
  X,
  PenTool,
  Key,
  Copy,
  CheckCircle2,
  FileCheck,
  Search,
} from 'lucide-react';
import { Select, App, Tag, Tooltip, Popconfirm, Button, Modal, Form, Input, InputNumber, Alert, Pagination } from 'antd';
import dayjs from 'dayjs';

export const Payroll = () => {
  const { message } = App.useApp();
  const { hasPermission } = useAuth();
  const currentMonth = dayjs().month() + 1;
  const currentYear = dayjs().year();

  const [month, setMonth] = useState(currentMonth);
  const [year, setYear] = useState(currentYear);
  const [payrollList, setPayrollList] = useState([]);
  const [periodInfo, setPeriodInfo] = useState({ id: null, status: "DRAFT", lockedByName: null, lockedAt: null });
  const [loading, setLoading] = useState(false);
  const [loadError, setLoadError] = useState('');
  const [exporting, setExporting] = useState(false);
  const [locking, setLocking] = useState(false);

  // Phân trang & Tìm kiếm Bảng lương
  const [payrollPage, setPayrollPage] = useState(1);
  const [payrollPageSize, setPayrollPageSize] = useState(15);
  const [payrollSearch, setPayrollSearch] = useState('');
  const [payrollDeptFilter, setPayrollDeptFilter] = useState('ALL');

  // Quản lý Tạm ứng lương theo tháng
  const [advanceModalOpen, setAdvanceModalOpen] = useState(false);
  const [advancesList, setAdvancesList] = useState([]);
  const [loadingAdvances, setLoadingAdvances] = useState(false);
  const [createAdvModalOpen, setCreateAdvModalOpen] = useState(false);
  const [submittingAdv, setSubmittingAdv] = useState(false);
  const [advForm] = Form.useForm();
  const [rejectingAdvance, setRejectingAdvance] = useState(null);
  const [rejectAdvanceForm] = Form.useForm();

  // Quản lý Chữ ký số & Lệnh chi Ngân hàng
  const [signatureModalOpen, setSignatureModalOpen] = useState(false);
  const [orderData, setOrderData] = useState(null);
  const [signing, setSigning] = useState(false);
  const [verifying, setVerifying] = useState(false);
  const [verifyResult, setVerifyResult] = useState(null);
  const [downloadingKey, setDownloadingKey] = useState(false);
  const [generatingKeys, setGeneratingKeys] = useState(false);
  const [copiedField, setCopiedField] = useState('');

  const canCalculate = hasPermission('payroll:calculate');
  const canLock = hasPermission('payroll:lock') || hasPermission('payroll:sign_lock');
  const canExportExcel = hasPermission('payroll:export_excel') || hasPermission('payroll:export');
  const canExportUnc = hasPermission('payroll:export_unc');
  const canSignLock = hasPermission('payroll:sign_lock');
  const canCreateAdvance = hasPermission('salary-advance:create_for_employee');
  const canApproveAdvance = hasPermission('salary-advance:approve');
  const canViewAdvances = hasPermission('salary-advance:read') || canCreateAdvance || canApproveAdvance;

  const loadDisbursementOrder = useCallback(async (periodId) => {
    try {
      const res = await digitalSignatureApi.getPayrollOrder(
        periodId ? periodId : { month, year }
      );
      setOrderData(res);
    } catch {
      setOrderData(null);
    }
  }, [month, year]);

  const loadPayroll = useCallback(async () => {
    setLoading(true);
    setLoadError('');
    try {
      const res = await reportApi.getMonthlyPayroll(month, year);
      if (res && res.records) {
        setPayrollList(res.records);
        setPeriodInfo({
          id: res.id || null,
          status: res.status,
          lockedByName: res.lockedByName,
          lockedAt: res.lockedAt,
        });
        if (res.status === 'LOCKED') {
          loadDisbursementOrder(res.id);
        } else {
          setOrderData(null);
          setVerifyResult(null);
        }
      } else {
        setPayrollList(Array.isArray(res) ? res : []);
        setPeriodInfo({ id: null, status: "DRAFT", lockedByName: null, lockedAt: null });
        setOrderData(null);
        setVerifyResult(null);
      }
    } catch (err) {
      const msg = getErrorMessage(err, UI_MESSAGES.payroll.loadFailed);
      setLoadError(msg);
      message.error(msg);
    } finally {
      setLoading(false);
    }
  }, [month, year, message, loadDisbursementOrder]);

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
        setPeriodInfo({
          id: res.id || null,
          status: res.status,
          lockedByName: res.lockedByName,
          lockedAt: res.lockedAt,
        });
        loadDisbursementOrder(res.id);
      } else {
        await loadPayroll();
      }
    } catch (err) {
      message.error(getErrorMessage(err, UI_MESSAGES.payroll.lockFailed));
    } finally {
      setLocking(false);
    }
  };

  const handleSignPayroll = async () => {
    setSigning(true);
    try {
      const payload = {
        periodId: periodInfo?.id,
        month,
        year,
        bankProvider: 'VIETINBANK',
      };
      const res = await digitalSignatureApi.signPayroll(payload);
      message.success(`Ký số và phát hành Lệnh chi lương Tháng ${month}/${year} thành công!`);
      setOrderData(res);
      setVerifyResult(null);
    } catch (err) {
      message.error(getErrorMessage(err, UI_MESSAGES.payroll.signFailed));
    } finally {
      setSigning(false);
    }
  };

  const handleVerifySignature = async () => {
    setVerifying(true);
    try {
      const res = await digitalSignatureApi.verifyOrder({
        periodId: orderData?.periodId || periodInfo?.id,
        month,
        year,
      });
      setVerifyResult(res);
      if (res?.valid) {
        message.success('Chữ ký số hoàn toàn HỢP LỆ! Dữ liệu bảng lương toàn vẹn 100%.');
      } else {
        message.error('Cảnh báo: Chữ ký số không khớp hoặc dữ liệu bị chỉnh sửa!');
      }
    } catch (err) {
      message.error(getErrorMessage(err, UI_MESSAGES.payroll.verifySignatureFailed));
    } finally {
      setVerifying(false);
    }
  };

  const handleDownloadPublicKey = async () => {
    setDownloadingKey(true);
    try {
      const res = await digitalSignatureApi.getPublicKey();
      const pemContent = res?.publicKeyPem;
      if (!pemContent) {
        message.warning('Doanh nghiệp chưa có khóa công khai. Vui lòng bấm sinh khóa PKI trước!');
        return;
      }
      const blob = new Blob([pemContent], { type: 'application/x-pem-file;charset=utf-8' });
      const url = window.URL.createObjectURL(blob);
      const link = document.createElement('a');
      link.href = url;
      link.setAttribute('download', `company_public_key_${res.bankProvider || 'VIETINBANK'}.pem`);
      document.body.appendChild(link);
      link.click();
      link.remove();
      message.success('Đã tải xuống file Public Key (.pem) để doanh nghiệp nộp cho ngân hàng!');
    } catch (err) {
      message.error(getErrorMessage(err, UI_MESSAGES.payroll.downloadKeyFailed));
    } finally {
      setDownloadingKey(false);
    }
  };

  const handleGenerateKeys = async () => {
    setGeneratingKeys(true);
    try {
      await digitalSignatureApi.generateKeys({ bankProvider: 'VIETINBANK' });
      message.success('Đã khởi tạo và lưu trữ cặp khóa PKI RSA-2048 cho doanh nghiệp thành công!');
    } catch (err) {
      message.error(getErrorMessage(err, UI_MESSAGES.payroll.generateKeysFailed));
    } finally {
      setGeneratingKeys(false);
    }
  };

  const handleCopy = (text, fieldLabel) => {
    if (!text) return;
    navigator.clipboard.writeText(text);
    setCopiedField(fieldLabel);
    message.success(`Đã sao chép ${fieldLabel}!`);
    setTimeout(() => setCopiedField(''), 2500);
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
    } catch (err) {
      message.error(getErrorMessage(err, UI_MESSAGES.payroll.exportExcelFailed));
    } finally {
      setExporting(false);
    }
  };

  const handleExportUnc = () => {
    if (!orderData || !orderData.signature) {
      message.warning('Lệnh chi chưa được ký số PKI! Không thể kết xuất file UNC ngân hàng.');
      return;
    }
    try {
      const uncPayload = {
        orderCode: orderData.orderCode,
        period: `Thang_${month}_${year}`,
        bankProvider: orderData.bankProvider || 'VIETINBANK',
        totalAmount: orderData.totalAmount ?? totalFund,
        totalRecipients: orderData.totalRecipients ?? payrollList.length,
        signedByName: orderData.signedByName,
        signedAt: orderData.signedAt,
        payloadHash: orderData.payloadHash,
        digitalSignature: orderData.signature,
        exportedAt: new Date().toISOString(),
        disbursementList: payrollList.map((p) => ({
          employeeCode: p.employeeCode,
          fullName: p.fullName,
          department: p.department,
          bankAccountNumber: p.bankAccountNumber || 'Chưa cập nhật',
          bankName: p.bankName || 'Ngân hàng',
          netSalary: p.netSalary,
        })),
      };
      const blob = new Blob([JSON.stringify(uncPayload, null, 2)], { type: 'application/json' });
      const url = window.URL.createObjectURL(blob);
      const link = document.createElement('a');
      link.href = url;
      link.setAttribute('download', `LenhChi_UNC_${orderData.orderCode || `${month}_${year}`}.json`);
      document.body.appendChild(link);
      link.click();
      link.remove();
      message.success('Đã kết xuất file Lệnh chi UNC điện tử kèm chữ ký số và mã hash!');
    } catch (err) {
      message.error(getErrorMessage(err, UI_MESSAGES.payroll.exportUncFailed));
    }
  };

  // Quản lý các yêu cầu tạm ứng
  const loadAdvances = useCallback(async () => {
    setLoadingAdvances(true);
    try {
      const res = await salaryAdvanceApi.getAdvances(month, year);
      setAdvancesList(Array.isArray(res) ? res : res?.data || []);
    } catch (err) {
      message.error(getErrorMessage(err, UI_MESSAGES.advance.loadFailed));
    } finally {
      setLoadingAdvances(false);
    }
  }, [month, year, message]);

  const handleOpenAdvanceModal = () => {
    setAdvanceModalOpen(true);
    loadAdvances();
  };

  const handleApproveAdvance = async (id) => {
    try {
      await salaryAdvanceApi.approveAdvance(id);
      message.success('Đã phê duyệt yêu cầu tạm ứng!');
      loadAdvances();
      loadPayroll();
    } catch (err) {
      message.error(getErrorMessage(err, UI_MESSAGES.advance.approveFailed));
    }
  };

  const handleRejectAdvance = async (values) => {
    try {
      await salaryAdvanceApi.rejectAdvance(rejectingAdvance.id, values.reason.trim());
      message.success('Đã từ chối yêu cầu tạm ứng!');
      setRejectingAdvance(null);
      rejectAdvanceForm.resetFields();
      loadAdvances();
      loadPayroll();
    } catch (err) {
      message.error(getErrorMessage(err, UI_MESSAGES.advance.rejectFailed));
    }
  };

  const handleCreateAdvanceSubmit = async (values) => {
    setSubmittingAdv(true);
    try {
      await salaryAdvanceApi.createAdvance({
        userId: values.userId,
        amount: values.amount,
        reason: values.reason,
        month,
        year,
      });
      message.success('Tạo phiếu tạm ứng thành công!');
      setCreateAdvModalOpen(false);
      advForm.resetFields();
      loadAdvances();
      loadPayroll();
    } catch (err) {
      message.error(getErrorMessage(err, UI_MESSAGES.advance.createFailed));
    } finally {
      setSubmittingAdv(false);
    }
  };

  // Tính tổng quỹ lương, tạm ứng, phạt và bảo hiểm
  const totalFund = payrollList.reduce((acc, item) => acc + (item.finalSalary || 0), 0);
  const totalAdvance = payrollList.reduce((acc, item) => acc + (item.advanceAmount || 0), 0);
  const totalPenalty = payrollList.reduce((acc, item) => acc + (item.penaltyAmount || 0), 0);
  const totalInsuranceDeduction = payrollList.reduce((acc, item) => acc + (item.insuranceDeduction || 0), 0);
  const avgWorkDays =
    payrollList.length > 0
      ? (
          payrollList.reduce((acc, item) => acc + (item.paidDays || 0), 0) / payrollList.length
        ).toFixed(1)
      : 0;

  // Lọc và phân trang danh sách nhân sự bảng lương
  const payrollDepartments = ['ALL', ...new Set(payrollList.map((p) => p.department).filter(Boolean))];

  const filteredPayroll = payrollList.filter((p) => {
    const matchSearch =
      !payrollSearch.trim() ||
      p.fullName?.toLowerCase().includes(payrollSearch.toLowerCase()) ||
      p.employeeCode?.toLowerCase().includes(payrollSearch.toLowerCase());
    const matchDept = payrollDeptFilter === 'ALL' || p.department === payrollDeptFilter;
    return matchSearch && matchDept;
  });

  const pagedPayroll = filteredPayroll.slice(
    (payrollPage - 1) * payrollPageSize,
    payrollPage * payrollPageSize
  );

  return (
    <div className="space-y-6 pb-12">
      {/* Header */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4 bg-white p-5 rounded-2xl border border-slate-200 shadow-xs">
        <div>
          <div className="flex items-center gap-2 flex-wrap">
            <h2 className="text-xl font-bold text-slate-800 flex items-center gap-2">
              <BadgeDollarSign className="text-indigo-600" size={22} />
              <span>Bảng Tính Lương Doanh Nghiệp Tự Động Theo Chấm Công</span>
            </h2>
            {periodInfo.status === "LOCKED" ? (
              <div className="flex items-center gap-1.5 flex-wrap">
                <Tag color="success" className="flex items-center gap-1 font-semibold px-2 py-0.5 m-0">
                  <ShieldCheck size={14} />
                  <span>ĐÃ KHÓA SỔ BẤT BIẾN</span>
                </Tag>
                {orderData?.signature ? (
                  <Tag color="cyan" className="flex items-center gap-1 font-semibold px-2 py-0.5 m-0">
                    <CheckCircle2 size={13} />
                    <span>LỆNH CHI: {getDisbursementStatusLabel(orderData.status || 'SIGNED').toUpperCase()}</span>
                  </Tag>
                ) : (
                  <Tag color="orange" className="flex items-center gap-1 font-semibold px-2 py-0.5 m-0">
                    <PenTool size={13} />
                    <span>LỆNH CHI: CHƯA KÝ SỐ</span>
                  </Tag>
                )}
              </div>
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
            Các khoản lương, phụ cấp và bảo hiểm được lấy từ dữ liệu kỳ lương và chính sách có hiệu lực.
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

          {canViewAdvances && (
            <Button
              icon={<Wallet size={14} className="text-amber-600" />}
              onClick={handleOpenAdvanceModal}
            >
              Quản lý tạm ứng ({advancesList.filter(a => a.status === 'APPROVED').length > 0 ? advancesList.filter(a => a.status === 'APPROVED').length : payrollList.filter(p => p.advanceAmount > 0).length})
            </Button>
          )}

          {canExportExcel && payrollList.length > 0 && (
            <button
              onClick={handleExportExcel}
              disabled={exporting}
              className="inline-flex items-center gap-2 px-3.5 py-2 bg-emerald-600 hover:bg-emerald-500 text-white rounded-xl text-xs font-semibold shadow-xs disabled:opacity-50 transition"
            >
              <Download size={15} />
              <span>{exporting ? 'Đang xuất...' : 'Xuất Excel'}</span>
            </button>
          )}

          {canExportUnc && orderData?.signature && (
            <button
              onClick={handleExportUnc}
              className="inline-flex items-center gap-2 px-3.5 py-2 bg-teal-600 hover:bg-teal-500 text-white rounded-xl text-xs font-semibold shadow-xs transition"
            >
              <FileCheck size={15} />
              <span>Xuất Lệnh chi UNC</span>
            </button>
          )}

          {canLock && payrollList.length > 0 && periodInfo.status !== 'LOCKED' && (
            <Popconfirm
              title="Xác nhận khóa sổ kỳ lương?"
              description={`Sau khi khóa sổ kỳ lương Tháng ${month}/${year}, toàn bộ số liệu công và lương sẽ được niêm phong bất biến.`}
              onConfirm={handleLockPayroll}
              okText="Khóa sổ"
              cancelText="Hủy"
            >
              <button
                disabled={locking}
                className="inline-flex items-center gap-1.5 px-3.5 py-2 bg-purple-600 hover:bg-purple-500 text-white rounded-xl text-xs font-semibold shadow-xs disabled:opacity-50 transition"
              >
                <Lock size={14} />
                <span>{locking ? 'Đang khóa...' : 'Khóa sổ kỳ lương'}</span>
              </button>
            </Popconfirm>
          )}

          {periodInfo.status === "LOCKED" && (
            <Button
              type={orderData?.signature ? "default" : "primary"}
              className={
                !orderData?.signature
                  ? "bg-indigo-600 hover:bg-indigo-500 text-white font-semibold shadow-xs"
                  : "border-indigo-400 text-indigo-700 hover:bg-indigo-50 font-semibold"
              }
              icon={
                orderData?.signature ? (
                  <ShieldCheck size={14} className="text-emerald-600" />
                ) : (
                  <PenTool size={14} />
                )
              }
              onClick={() => {
                setSignatureModalOpen(true);
                loadDisbursementOrder(periodInfo.id);
              }}
            >
              <span>{orderData?.signature ? "Chi tiết Lệnh chi & Chữ ký số" : "Ký số Lệnh chi Ngân hàng"}</span>
            </Button>
          )}
        </div>
      </div>

      {/* KPI Cards */}
      <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-5 gap-4">
        <div className="bg-white p-4 rounded-xl border border-slate-200 shadow-xs flex items-center gap-4">
          <div className="w-12 h-12 rounded-xl bg-indigo-50 text-indigo-600 flex items-center justify-center font-bold">
            <DollarSign size={24} />
          </div>
          <div>
            <div className="text-xs text-slate-500 font-medium">Tổng quỹ thực lĩnh</div>
            <div className="text-xl font-bold text-slate-900">
              {Number(totalFund).toLocaleString('vi-VN')} <span className="text-xs font-normal text-slate-400">đ</span>
            </div>
          </div>
        </div>

        <div className="bg-white p-4 rounded-xl border border-slate-200 shadow-xs flex items-center gap-4">
          <div className="w-12 h-12 rounded-xl bg-amber-50 text-amber-600 flex items-center justify-center font-bold">
            <Wallet size={24} />
          </div>
          <div>
            <div className="text-xs text-slate-500 font-medium">Tổng tạm ứng tháng</div>
            <div className="text-xl font-bold text-amber-700">
              {Number(totalAdvance).toLocaleString('vi-VN')} <span className="text-xs font-normal text-slate-400">đ</span>
            </div>
          </div>
        </div>

        <div className="bg-white p-4 rounded-xl border border-slate-200 shadow-xs flex items-center gap-4">
          <div className="w-12 h-12 rounded-xl bg-blue-50 text-blue-600 flex items-center justify-center font-bold">
            <ShieldCheck size={24} />
          </div>
          <div>
            <div className="text-xs text-slate-500 font-medium">Tổng bảo hiểm người lao động đóng</div>
            <div className="text-xl font-bold text-blue-700">
              {Number(totalInsuranceDeduction).toLocaleString('vi-VN')} <span className="text-xs font-normal text-slate-400">đ</span>
            </div>
          </div>
        </div>

        <div className="bg-white p-4 rounded-xl border border-slate-200 shadow-xs flex items-center gap-4">
          <div className="w-12 h-12 rounded-xl bg-red-50 text-red-600 flex items-center justify-center font-bold">
            <TrendingDown size={24} />
          </div>
          <div>
            <div className="text-xs text-slate-500 font-medium">Tổng phạt vi phạm</div>
            <div className="text-xl font-bold text-red-600">
              {Number(totalPenalty).toLocaleString('vi-VN')} <span className="text-xs font-normal text-slate-400">đ</span>
            </div>
          </div>
        </div>

        <div className="bg-white p-4 rounded-xl border border-slate-200 shadow-xs flex items-center gap-4">
          <div className="w-12 h-12 rounded-xl bg-emerald-50 text-emerald-600 flex items-center justify-center font-bold">
            <Award size={24} />
          </div>
          <div>
            <div className="text-xs text-slate-500 font-medium">Ngày công TB / người</div>
            <div className="text-xl font-bold text-emerald-700">
              {avgWorkDays} <span className="text-xs font-normal text-slate-400">ngày</span>
            </div>
          </div>
        </div>
      </div>

      {/* Khối trạng thái Lệnh chi lương Ngân hàng & Chữ ký số */}
      {periodInfo.status === "LOCKED" && (
        <div className="bg-gradient-to-r from-indigo-50/80 via-white to-purple-50/80 border border-indigo-200 rounded-2xl p-4 shadow-2xs flex flex-col md:flex-row md:items-center justify-between gap-4">
          <div className="flex items-start gap-3.5">
            <div className="w-11 h-11 rounded-xl bg-indigo-600 text-white flex items-center justify-center shrink-0 shadow-xs">
              <ShieldCheck size={22} />
            </div>
            <div>
              <div className="flex items-center gap-2 flex-wrap">
                <span className="font-bold text-slate-800 text-sm">
                  Lệnh chi Ngân hàng & Chữ ký số PKI RSA-2048
                </span>
                {orderData?.signature ? (
                  <Tag color="cyan" className="font-semibold px-2 py-0.5 m-0 flex items-center gap-1">
                    <CheckCircle2 size={13} />
                    <span>{getDisbursementStatusLabel(orderData.status || 'SIGNED')}</span>
                  </Tag>
                ) : (
                  <Tag color="orange" className="font-semibold px-2 py-0.5 m-0 flex items-center gap-1">
                    <PenTool size={13} />
                    <span>Chưa ký số</span>
                  </Tag>
                )}
              </div>
              <div className="text-xs text-slate-500 mt-1">
                {orderData?.signature
                  ? `Mã lệnh: ${orderData.orderCode} • Cổng: ${orderData.bankProvider || 'VIETINBANK'} • Ký bởi: ${orderData.signedByName || 'Tổng Giám Đốc'} (${dayjs(orderData.signedAt).format('DD/MM/YYYY HH:mm:ss')})`
                  : `Kỳ lương Tháng ${month}/${year} đã niêm phong bất biến. Vui lòng ký số lệnh chi để cổng Ngân hàng đối soát và giải ngân tự động.`}
              </div>
            </div>
          </div>

          <div className="flex items-center gap-2 shrink-0">
            <Button
              type={orderData?.signature ? "default" : "primary"}
              className={
                !orderData?.signature
                  ? "bg-indigo-600 hover:bg-indigo-500 font-semibold shadow-xs text-white"
                  : "border-indigo-300 text-indigo-700 hover:bg-indigo-50 font-semibold"
              }
              icon={orderData?.signature ? <ShieldCheck size={14} className="text-emerald-600" /> : <PenTool size={14} />}
              onClick={() => {
                setSignatureModalOpen(true);
                loadDisbursementOrder(periodInfo.id);
              }}
            >
              {orderData?.signature ? "Xem Chi tiết & Đối soát" : "Ký số Lệnh chi Ngân hàng"}
            </Button>
          </div>
        </div>
      )}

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

      {/* Thanh tìm kiếm & lọc Bảng lương */}
      <div className="bg-white p-3.5 rounded-xl border border-slate-200 shadow-xs flex flex-col sm:flex-row items-center justify-between gap-3">
        <div className="relative flex-1 w-full sm:w-auto">
          <div className="absolute inset-y-0 left-0 pl-3 flex items-center pointer-events-none text-slate-400">
            <Search size={15} />
          </div>
          <input
            type="text"
            value={payrollSearch}
            onChange={(e) => {
              setPayrollSearch(e.target.value);
              setPayrollPage(1);
            }}
            placeholder="Tìm theo họ tên hoặc mã nhân viên..."
            className="w-full pl-9 pr-3 py-1.5 bg-slate-50 border border-slate-200 rounded-lg text-xs focus:outline-none focus:ring-2 focus:ring-indigo-500"
          />
        </div>

        <div className="w-full sm:w-60">
          <Select
            value={payrollDeptFilter}
            onChange={(val) => {
              setPayrollDeptFilter(val);
              setPayrollPage(1);
            }}
            className="w-full"
            options={payrollDepartments.map((d) => ({
              label: d === 'ALL' ? 'Tất cả phòng ban' : d,
              value: d,
            }))}
          />
        </div>

        <div className="text-xs text-slate-500 font-medium whitespace-nowrap">
          Tìm thấy <strong>{filteredPayroll.length}</strong> / <strong>{payrollList.length}</strong> nhân sự
        </div>
      </div>

      {/* Payroll Table */}
      <div className="bg-white rounded-2xl border border-slate-200 shadow-xs overflow-hidden w-full max-w-full">
        <div className="overflow-x-auto w-full max-w-full">
          <table className="w-full min-w-[1200px] text-left text-xs">
            <thead>
              <tr className="bg-slate-50 border-b border-slate-200 text-slate-600 uppercase tracking-wider text-[11px] font-semibold">
                <th className="py-3 px-3 whitespace-nowrap sticky left-0 bg-slate-50 z-10">Nhân viên</th>
                <th className="py-3 px-2 whitespace-nowrap">Phòng ban</th>
                <th className="py-3 px-2 text-right whitespace-nowrap" title="Lương thỏa thuận hợp đồng">Lương CB (D)</th>
                <th className="py-3 px-2 text-right whitespace-nowrap" title="Phụ cấp trách nhiệm">PC Trách nhiệm (F)</th>
                <th className="py-3 px-2 text-right whitespace-nowrap" title="Phụ cấp khác (xăng xe, phụ việc...)">PC Khác (G)</th>
                <th className="py-3 px-2 text-right whitespace-nowrap text-indigo-700" title="Tổng thu nhập = Lương CB + PC trách nhiệm">Tổng thu nhập (J)</th>
                <th className="py-3 px-2 text-right whitespace-nowrap" title="Mức lương căn cứ đóng BHXH bắt buộc">Lương BHXH (E)</th>
                <th className="py-3 px-2 text-center whitespace-nowrap" title="Chuẩn 26 ngày công">Chuẩn</th>
                <th className="py-3 px-2 text-center whitespace-nowrap font-bold text-emerald-700" title="Số ngày công làm việc thường">Công làm</th>
                <th className="py-3 px-2 text-right whitespace-nowrap" title="Làm việc Chủ nhật (hệ số x200%)">Lương CN (H)</th>
                <th className="py-3 px-2 text-right whitespace-nowrap" title="Làm thêm giờ (hệ số x150%)">Lương OT (I)</th>
                <th className="py-3 px-2 text-right whitespace-nowrap font-semibold" title="Tổng thu nhập theo công + các khoản lương phát sinh">Lương tháng (L)</th>
                <th className="py-3 px-2 text-right whitespace-nowrap" title="Tiền đã tạm ứng trong tháng">Tạm ứng (M)</th>
                <th className="py-3 px-2 text-right whitespace-nowrap text-blue-700" title="Tổng bảo hiểm người lao động đóng theo chính sách của kỳ lương">Bảo hiểm NLĐ (N)</th>
                <th className="py-3 px-2 text-right whitespace-nowrap text-red-600">Phạt vi phạm</th>
                <th className="py-3 px-3 text-right whitespace-nowrap font-bold text-slate-900 sticky right-0 bg-slate-50 z-10">Thực lĩnh (O)</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-100">
              {loading && payrollList.length === 0 ? (
                <tr>
                  <td colSpan={16} className="py-8 text-center text-slate-400">
                    <span className="inline-flex items-center gap-2">
                      <RefreshCw size={14} className="animate-spin" /> Đang tải bảng lương...
                    </span>
                  </td>
                </tr>
              ) : filteredPayroll.length === 0 ? (
                <tr>
                  <td colSpan={16} className="py-8 text-center text-slate-400">
                    {loadError
                      ? 'Không tải được bảng lương. Vui lòng thử lại.'
                      : payrollList.length === 0
                      ? `Không có dữ liệu bảng lương cho tháng ${month}/${year}.`
                      : 'Không tìm thấy nhân viên nào phù hợp với bộ lọc.'}
                  </td>
                </tr>
              ) : (
                pagedPayroll.map((p) => (
                  <tr key={p.userId} className="hover:bg-slate-50/80 transition">
                    <td className="py-3 px-3 min-w-0 sticky left-0 bg-white hover:bg-slate-50/80 z-10 border-r border-slate-100">
                      <div className="font-semibold text-slate-900 text-xs truncate max-w-[140px]" title={p.fullName}>
                        {p.fullName}
                      </div>
                      <div className="text-[10px] text-slate-400 font-mono">
                        {p.employeeCode || `ID: ${p.userId}`}
                      </div>
                    </td>
                    <td className="py-3 px-2 min-w-0">
                      <div className="text-slate-600 text-xs truncate max-w-[110px]" title={p.department || 'Chưa xếp'}>
                        {p.department || 'Chưa xếp'}
                      </div>
                    </td>
                    <td className="py-3 px-2 text-right font-mono text-slate-700 text-xs whitespace-nowrap">
                      {Number(p.baseSalary || 0).toLocaleString('vi-VN')} đ
                    </td>
                    <td className="py-3 px-2 text-right font-mono text-slate-600 text-xs whitespace-nowrap">
                      {p.responsibilityAllowance > 0
                        ? `${Number(p.responsibilityAllowance).toLocaleString('vi-VN')} đ`
                        : '—'}
                    </td>
                    <td className="py-3 px-2 text-right font-mono text-slate-600 text-xs whitespace-nowrap">
                      {p.otherAllowance > 0
                        ? `${Number(p.otherAllowance).toLocaleString('vi-VN')} đ`
                        : '—'}
                    </td>
                    <td className="py-3 px-2 text-right font-mono font-bold text-indigo-700 text-xs whitespace-nowrap">
                      {Number(p.totalIncome || 0).toLocaleString('vi-VN')} đ
                    </td>
                    <td className="py-3 px-2 text-right font-mono text-slate-600 text-xs whitespace-nowrap">
                      {p.insuranceSalary > 0
                        ? `${Number(p.insuranceSalary).toLocaleString('vi-VN')} đ`
                        : '—'}
                    </td>
                    <td className="py-3 px-2 text-center font-mono text-slate-500 text-xs whitespace-nowrap">
                      {p.standardDays || 26}
                    </td>
                    <td className="py-3 px-2 text-center font-bold text-emerald-700 font-mono text-xs whitespace-nowrap">
                      {p.workDays !== null && p.workDays !== undefined ? p.workDays : p.paidDays}
                    </td>
                    <td className="py-3 px-2 text-right font-mono text-xs whitespace-nowrap">
                      {p.sundaySalary > 0 ? (
                        <div title={`${p.sundayWorkDays || 0} ngày CN x 200%`}>
                          <span className="font-semibold text-amber-700">{Number(p.sundaySalary).toLocaleString('vi-VN')} đ</span>
                          <span className="text-[10px] text-slate-400 block">({p.sundayWorkDays || 0} ngày)</span>
                        </div>
                      ) : '—'}
                    </td>
                    <td className="py-3 px-2 text-right font-mono text-xs whitespace-nowrap">
                      {p.overtimeSalary > 0 ? (
                        <div title={`${p.otHours || 0} giờ OT x 150%`}>
                          <span className="font-semibold text-purple-700">{Number(p.overtimeSalary).toLocaleString('vi-VN')} đ</span>
                          <span className="text-[10px] text-slate-400 block">({p.otHours || 0}h)</span>
                        </div>
                      ) : '—'}
                    </td>
                    <td className="py-3 px-2 text-right font-mono font-medium text-slate-800 text-xs whitespace-nowrap">
                      {Number(p.monthlySalary || 0).toLocaleString('vi-VN')} đ
                    </td>
                    <td className="py-3 px-2 text-right font-mono text-slate-500 text-xs whitespace-nowrap">
                      {p.advanceAmount > 0
                        ? `-${Number(p.advanceAmount).toLocaleString('vi-VN')} đ`
                        : '—'}
                    </td>
                    <td className="py-3 px-2 text-right font-mono text-blue-700 text-xs whitespace-nowrap">
                      {p.insuranceDeduction > 0
                        ? `-${Number(p.insuranceDeduction).toLocaleString('vi-VN')} đ`
                        : '—'}
                    </td>
                    <td className="py-3 px-2 text-right text-red-600 font-mono text-xs whitespace-nowrap">
                      {p.penaltyAmount > 0
                        ? `-${Number(p.penaltyAmount).toLocaleString('vi-VN')} đ`
                        : '—'}
                    </td>
                    <td className="py-3 px-3 text-right font-mono font-extrabold text-xs text-indigo-700 whitespace-nowrap sticky right-0 bg-white hover:bg-slate-50/80 z-10 border-l border-slate-100">
                      {Number(p.finalSalary || 0).toLocaleString('vi-VN')} đ
                    </td>
                  </tr>
                ))
              )}
            </tbody>
          </table>
        </div>

        {/* Footer Phân Trang */}
        <div className="flex flex-col sm:flex-row items-center justify-between gap-3 p-4 bg-slate-50 border-t border-slate-200">
          <div className="text-xs text-slate-500">
            Hiển thị <strong>{filteredPayroll.length > 0 ? (payrollPage - 1) * payrollPageSize + 1 : 0}</strong> -{' '}
            <strong>{Math.min(payrollPage * payrollPageSize, filteredPayroll.length)}</strong> trên tổng số{' '}
            <strong>{filteredPayroll.length}</strong> bản ghi
          </div>
          <Pagination
            current={payrollPage}
            pageSize={payrollPageSize}
            total={filteredPayroll.length}
            showSizeChanger
            pageSizeOptions={['10', '15', '20', '50', '100']}
            onChange={(p, size) => {
              setPayrollPage(p);
              setPayrollPageSize(size);
            }}
            size="small"
          />
        </div>
      </div>

      {/* Modal Quản Lý Tạm Ứng */}
      <Modal
        title={
          <div className="flex items-center justify-between pr-6">
            <span className="flex items-center gap-2">
              <Wallet className="text-amber-600" size={20} />
              <span>Danh Sách Tạm Ứng Lương Tháng {month}/{year}</span>
            </span>
            {canCreateAdvance && periodInfo.status !== "LOCKED" && (
              <Button
                type="primary"
                icon={<Plus size={14} />}
                size="small"
                onClick={() => setCreateAdvModalOpen(true)}
              >
                Tạo phiếu tạm ứng
              </Button>
            )}
          </div>
        }
        open={advanceModalOpen}
        onCancel={() => setAdvanceModalOpen(false)}
        footer={null}
        width={750}
        destroyOnHidden
      >
        <div className="mt-4 space-y-3">
          <p className="text-xs text-slate-500">
            Chỉ khoản tạm ứng đã ghi nhận chi thực tế mới được khấu trừ vào bảng lương tháng {month}/{year}.
          </p>

          <div className="border border-slate-200 rounded-xl overflow-hidden w-full max-w-full">
            <div className="overflow-x-auto w-full max-w-full">
              <table className="w-full min-w-[650px] text-left text-xs">
              <thead className="bg-slate-50 text-slate-600 border-b border-slate-200">
                <tr>
                  <th className="py-2.5 px-3">Nhân viên</th>
                  <th className="py-2.5 px-3 text-right">Số tiền tạm ứng</th>
                  <th className="py-2.5 px-3">Lý do</th>
                  <th className="py-2.5 px-3 text-center">Trạng thái</th>
                  {canApproveAdvance && <th className="py-2.5 px-3 text-right">Thao tác</th>}
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-100">
                {loadingAdvances ? (
                  <tr>
                    <td colSpan={5} className="py-6 text-center text-slate-400">
                      <RefreshCw size={14} className="animate-spin inline mr-1" /> Đang tải danh sách...
                    </td>
                  </tr>
                ) : advancesList.length === 0 ? (
                  <tr>
                    <td colSpan={5} className="py-6 text-center text-slate-400">
                      Chưa có khoản tạm ứng nào trong tháng {month}/{year}.
                    </td>
                  </tr>
                ) : (
                  advancesList.map((adv) => (
                    <tr key={adv.id} className="hover:bg-slate-50/80">
                      <td className="py-2.5 px-3 font-medium text-slate-800">
                        <div>{adv.fullName}</div>
                      </td>
                      <td className="py-2.5 px-3 text-right font-mono font-bold text-amber-700 whitespace-nowrap">
                        {Number(adv.amount).toLocaleString('vi-VN')} đ
                      </td>
                      <td className="py-2.5 px-3 text-slate-600 max-w-[180px] truncate" title={adv.reason}>
                        {adv.reason || '—'}
                      </td>
                      <td className="py-2.5 px-3 text-center">
                        <Tag color={adv.status === 'APPROVED' ? 'success' : adv.status === 'REJECTED' ? 'error' : 'warning'}>
                          {getRequestStatusLabel(adv.status)}
                        </Tag>
                        {adv.rejectionReason && <div className="mt-1 max-w-[160px] whitespace-normal text-xs text-rose-700" title={adv.rejectionReason}>Lý do từ chối: {adv.rejectionReason}</div>}
                      </td>
                      {canApproveAdvance && (
                        <td className="py-2.5 px-3 text-right whitespace-nowrap">
                          {adv.status === 'PENDING' && periodInfo.status !== 'LOCKED' ? (
                            <div className="flex items-center justify-end gap-1">
                              <Popconfirm
                                title="Xác nhận phê duyệt đơn tạm ứng?"
                                onConfirm={() => handleApproveAdvance(adv.id)}
                                okText="Duyệt"
                                cancelText="Hủy"
                              >
                                <button
                                  type="button"
                                  className="p-1 text-emerald-600 hover:bg-emerald-50 rounded"
                                  title="Phê duyệt"
                                >
                                  <Check size={15} />
                                </button>
                              </Popconfirm>
                              <button
                                type="button"
                                onClick={() => { setRejectingAdvance(adv); rejectAdvanceForm.resetFields(); }}
                                className="p-1 text-red-600 hover:bg-red-50 rounded"
                                title="Từ chối"
                              >
                                <X size={15} />
                              </button>
                            </div>
                        ) : (
                          <span className="text-[11px] text-slate-400">
                            {adv.approvedByName ? `Duyệt bởi: ${adv.approvedByName}` : '—'}
                          </span>
                        )}
                      </td>
                      )}
                    </tr>
                  ))
                )}
              </tbody>
            </table>
            </div>
          </div>
        </div>
      </Modal>

      <Modal
        title="Từ chối tạm ứng"
        open={rejectingAdvance !== null}
        onCancel={() => { setRejectingAdvance(null); rejectAdvanceForm.resetFields(); }}
        footer={null}
        destroyOnHidden
      >
        <p className="mb-3 text-sm text-slate-600">Nhân viên: {rejectingAdvance?.fullName || 'Chưa xác định'}</p>
        <Form form={rejectAdvanceForm} layout="vertical" onFinish={handleRejectAdvance}>
          <Form.Item name="reason" label="Lý do từ chối" rules={[{ required: true, whitespace: true, message: 'Nhập lý do từ chối' }]}>
            <Input.TextArea rows={4} maxLength={500} showCount />
          </Form.Item>
          <Button danger htmlType="submit">Xác nhận từ chối</Button>
        </Form>
      </Modal>

      {/* Modal Tạo Phiếu Tạm Ứng */}
      <Modal
        title={`Tạo Phiếu Tạm Ứng Lương Tháng ${month}/${year}`}
        open={createAdvModalOpen}
        onCancel={() => setCreateAdvModalOpen(false)}
        footer={null}
        destroyOnHidden
      >
        <Form form={advForm} layout="vertical" onFinish={handleCreateAdvanceSubmit} className="mt-4">
          <Form.Item
            name="userId"
            label="Chọn nhân viên"
            rules={[{ required: true, message: 'Vui lòng chọn nhân viên tạm ứng!' }]}
          >
            <Select
              placeholder="Chọn nhân viên"
              showSearch
              filterOption={(input, option) =>
                (option?.label ?? '').toLowerCase().includes(input.toLowerCase())
              }
              options={payrollList.map((p) => ({
                value: p.userId,
                label: `${p.fullName} (${p.employeeCode || p.userId}) - ${p.department || 'Chưa xếp'}`,
              }))}
            />
          </Form.Item>

          <Form.Item
            name="amount"
            label="Số tiền tạm ứng (VNĐ)"
            rules={[{ required: true, message: 'Vui lòng nhập số tiền tạm ứng!' }]}
          >
            <InputNumber
              className="w-full"
              placeholder="Ví dụ: 2,000,000"
              min={10000}
              formatter={(val) => `${val}`.replace(/\B(?=(\d{3})+(?!\d))/g, ',')}
              parser={(val) => val.replace(/\$\s?|(,*)/g, '')}
            />
          </Form.Item>

          <Form.Item name="reason" label="Lý do tạm ứng">
            <Input.TextArea rows={3} placeholder="Ví dụ: Tạm ứng chi tiêu cá nhân giữa tháng..." />
          </Form.Item>

          <div className="flex justify-end gap-2 pt-3 border-t border-slate-100">
            <button
              type="button"
              onClick={() => setCreateAdvModalOpen(false)}
              className="px-4 py-2 border border-slate-300 rounded-lg text-xs font-semibold text-slate-600 hover:bg-slate-50"
            >
              Hủy
            </button>
            <button
              type="submit"
              disabled={submittingAdv}
              className="px-4 py-2 bg-amber-600 hover:bg-amber-500 rounded-lg text-xs font-semibold text-white disabled:opacity-50"
            >
              {submittingAdv ? 'Đang tạo...' : 'Tạo phiếu tạm ứng'}
            </button>
          </div>
        </Form>
      </Modal>

      {/* Modal Ký số & Phát hành Lệnh chi Ngân hàng */}
      <Modal
        title={
          <div className="flex items-center gap-2 text-base font-bold text-slate-800">
            <ShieldCheck className="text-indigo-600" size={20} />
            <span>Ký số & Phát hành Lệnh chi Ngân hàng (Tháng {month}/{year})</span>
          </div>
        }
        open={signatureModalOpen}
        onCancel={() => {
          setSignatureModalOpen(false);
          setVerifyResult(null);
        }}
        width={720}
        footer={null}
        destroyOnHidden
      >
        <div className="space-y-4 pt-2">
          {/* Khối trạng thái lệnh chi */}
          <div className="flex items-center justify-between p-3.5 bg-slate-50 border border-slate-200 rounded-xl">
            <div className="flex items-center gap-2">
              <span className="text-xs font-semibold text-slate-600">Trạng thái lệnh chi:</span>
              {orderData?.signature ? (
                <Tag color="cyan" className="font-semibold text-xs px-2.5 py-0.5 m-0 flex items-center gap-1">
                  <CheckCircle2 size={13} />
                  <span>{getDisbursementStatusLabel(orderData.status || 'SIGNED')}</span>
                </Tag>
              ) : (
                <Tag color="orange" className="font-semibold text-xs px-2.5 py-0.5 m-0 flex items-center gap-1">
                  <PenTool size={13} />
                  <span>Chưa ký số</span>
                </Tag>
              )}
            </div>

            <div className="flex items-center gap-2">
              <Button
                size="small"
                icon={<Download size={13} />}
                onClick={handleDownloadPublicKey}
                loading={downloadingKey}
              >
                Tải Khóa Công Khai (.pem)
              </Button>
              {canSignLock && (
                <Popconfirm
                  title="Khởi tạo lại cặp khóa PKI RSA-2048?"
                  description="Cặp khóa mới sẽ được tạo và mã hóa bảo mật AES-256. Public Key cần được cập nhật tới Cổng Ngân hàng."
                  onConfirm={handleGenerateKeys}
                  okText="Khởi tạo"
                  cancelText="Hủy"
                >
                  <Button
                    size="small"
                    icon={<Key size={13} />}
                    loading={generatingKeys}
                  >
                    Sinh khóa PKI
                  </Button>
                </Popconfirm>
              )}
            </div>
          </div>

          {/* Chi tiết thông số Lệnh chi */}
          <div className="grid grid-cols-2 sm:grid-cols-3 gap-3">
            <div className="bg-white p-3 rounded-xl border border-slate-200">
              <div className="text-[11px] text-slate-500 font-medium">Mã lệnh chi</div>
              <div className="text-xs font-bold text-slate-800 font-mono mt-0.5 truncate" title={orderData?.orderCode}>
                {orderData?.orderCode || `DSB-${month}${year}-CHUA_KY`}
              </div>
            </div>

            <div className="bg-white p-3 rounded-xl border border-slate-200">
              <div className="text-[11px] text-slate-500 font-medium">Cổng ngân hàng</div>
              <div className="text-xs font-bold text-indigo-700 mt-0.5">
                {orderData?.bankProvider || 'VIETINBANK (iConnect B2B)'}
              </div>
            </div>

            <div className="bg-white p-3 rounded-xl border border-slate-200">
              <div className="text-[11px] text-slate-500 font-medium">Số người thụ hưởng</div>
              <div className="text-xs font-bold text-slate-800 mt-0.5">
                {orderData?.totalRecipients ?? payrollList.length} nhân sự
              </div>
            </div>

            <div className="bg-white p-3 rounded-xl border border-slate-200 col-span-2 sm:col-span-1">
              <div className="text-[11px] text-slate-500 font-medium">Tổng tiền giải ngân</div>
              <div className="text-sm font-extrabold text-emerald-600 mt-0.5">
                {Number(orderData?.totalAmount ?? totalFund).toLocaleString('vi-VN')} đ
              </div>
            </div>

            <div className="bg-white p-3 rounded-xl border border-slate-200 col-span-2">
              <div className="text-[11px] text-slate-500 font-medium">Người ký số & Thời điểm</div>
              <div className="text-xs font-semibold text-slate-700 mt-0.5">
                {orderData?.signedByName
                  ? `${orderData.signedByName} (${dayjs(orderData.signedAt).format('DD/MM/YYYY HH:mm:ss')})`
                  : 'Chưa có thông tin ký duyệt'}
              </div>
            </div>
          </div>

          {/* Chuỗi băm SHA-256 (Canonical Payload Hash) */}
          <div className="p-3.5 bg-slate-900 rounded-xl text-white space-y-2">
            <div className="flex items-center justify-between">
              <div className="flex items-center gap-1.5 text-xs font-semibold text-emerald-400">
                <FileCheck size={14} />
                <span>Chuỗi băm SHA-256 (Canonical Payload Hash)</span>
              </div>
              {orderData?.payloadHash && (
                <Tooltip title={copiedField === 'SHA-256 Hash' ? 'Đã sao chép' : 'Sao chép Hash'}>
                  <button
                    type="button"
                    onClick={() => handleCopy(orderData.payloadHash, 'SHA-256 Hash')}
                    className="p-1 text-slate-300 hover:text-white hover:bg-slate-800 rounded transition flex items-center gap-1 text-[11px]"
                  >
                    {copiedField === 'SHA-256 Hash' ? <Check size={13} className="text-emerald-400" /> : <Copy size={13} />}
                    <span>{copiedField === 'SHA-256 Hash' ? 'Đã chép' : 'Sao chép'}</span>
                  </button>
                </Tooltip>
              )}
            </div>
            <div className="bg-slate-950 p-2.5 rounded-lg border border-slate-800 font-mono text-[11px] text-emerald-300 break-all select-all">
              {orderData?.payloadHash || 'Chưa phát sinh chuỗi băm — Sẽ được tạo tự động từ snapshot bảng lương khi ký số.'}
            </div>
            <p className="text-[10px] text-slate-400">
              * Mã băm mật mã SHA-256 niêm phong bất biến toàn bộ dữ liệu chuyển khoản. Bất kỳ sự thay đổi trái phép nào về số tiền hay tài khoản thụ hưởng đều làm sai lệch chuỗi băm này (Anti-tampering).
            </p>
          </div>

          {/* Chữ ký số Base64 (Digital Signature) */}
          <div className="p-3.5 bg-slate-900 rounded-xl text-white space-y-2">
            <div className="flex items-center justify-between">
              <div className="flex items-center gap-1.5 text-xs font-semibold text-sky-400">
                <ShieldCheck size={14} />
                <span>Chữ ký số Base64 (Digital Signature)</span>
              </div>
              {orderData?.signature && (
                <Tooltip title={copiedField === 'Chữ ký số' ? 'Đã sao chép' : 'Sao chép Signature'}>
                  <button
                    type="button"
                    onClick={() => handleCopy(orderData.signature, 'Chữ ký số')}
                    className="p-1 text-slate-300 hover:text-white hover:bg-slate-800 rounded transition flex items-center gap-1 text-[11px]"
                  >
                    {copiedField === 'Chữ ký số' ? <Check size={13} className="text-sky-400" /> : <Copy size={13} />}
                    <span>{copiedField === 'Chữ ký số' ? 'Đã chép' : 'Sao chép'}</span>
                  </button>
                </Tooltip>
              )}
            </div>
            <div className="bg-slate-950 p-2.5 rounded-lg border border-slate-800 font-mono text-[10px] text-sky-300 break-all select-all max-h-24 overflow-y-auto">
              {orderData?.signature || 'Chưa có chữ ký số điện tử — Vui lòng bấm "Tiến hành Ký số phê duyệt" bên dưới.'}
            </div>
            <p className="text-[10px] text-slate-400">
              * Chữ ký số RSA 2048-bit (SHA256withRSA) ký bằng Private Key của doanh nghiệp. Ngân hàng dùng Public Key để đối soát tự động trước khi trích nợ giải ngân.
            </p>
          </div>

          {/* Kết quả Xác minh Chữ ký số (Verify Result Alert) */}
          {verifyResult && (
            <Alert
              message={
                <div className="font-bold">
                  {verifyResult.valid
                    ? 'Chữ ký số HOÀN TOÀN HỢP LỆ & DỮ LIỆU TOÀN VẸN 100%'
                    : 'CẢNH BÁO GIẢ MẠO: Chữ ký số không khớp hoặc dữ liệu bị sửa đổi!'}
                </div>
              }
              description={
                <div className="text-xs mt-1 space-y-1">
                  <div>{verifyResult.message}</div>
                  {verifyResult.payloadHash && (
                    <div className="font-mono text-[11px] text-slate-600 break-all">
                      Hash đối chiếu: {verifyResult.payloadHash}
                    </div>
                  )}
                </div>
              }
              type={verifyResult.valid ? 'success' : 'error'}
              showIcon
              className="rounded-xl"
            />
          )}

          {/* Modal Footer Actions */}
          <div className="flex items-center justify-between pt-3 border-t border-slate-200">
            <div className="flex items-center gap-2">
              {orderData?.signature && (
                <Button
                  icon={<CheckCircle2 size={14} className="text-emerald-600" />}
                  onClick={handleVerifySignature}
                  loading={verifying}
                  className="font-semibold"
                >
                  Xác minh Chữ ký số
                </Button>
              )}

              {orderData?.signature && canExportUnc && (
                <Button
                  icon={<FileCheck size={14} className="text-teal-600" />}
                  onClick={handleExportUnc}
                  className="font-semibold text-teal-700 border-teal-300 hover:bg-teal-50"
                >
                  Xuất file UNC (.json)
                </Button>
              )}
            </div>

            <div className="flex items-center gap-2">
              <Button onClick={() => setSignatureModalOpen(false)}>
                Đóng
              </Button>

              {canSignLock && (
                <Popconfirm
                  title={`Xác nhận ký số lệnh chi lương Tháng ${month}/${year}?`}
                  description="Toàn bộ danh sách nhận lương sẽ được ký điện tử bằng khóa bí mật RSA-2048 của doanh nghiệp và niêm phong bất biến."
                  onConfirm={handleSignPayroll}
                  okText="Ký số ngay"
                  cancelText="Hủy"
                >
                  <Button
                    type="primary"
                    icon={<PenTool size={14} />}
                    loading={signing}
                    className="bg-indigo-600 hover:bg-indigo-500 font-semibold"
                  >
                    {orderData?.signature ? 'Ký số lại lệnh chi' : 'Tiến hành Ký số phê duyệt'}
                  </Button>
                </Popconfirm>
              )}
            </div>
          </div>
        </div>
      </Modal>
    </div>
  );
};

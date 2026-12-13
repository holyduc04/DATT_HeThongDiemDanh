import React, { useCallback, useEffect, useMemo, useState } from 'react';
import { App, Button, DatePicker, Form, Input, InputNumber, Modal, Popconfirm, Select, Table, Tag, Tooltip } from 'antd';
import dayjs from 'dayjs';
import { CalendarPlus, RefreshCw, Search } from 'lucide-react';
import { leaveApi } from '../../api/leaveApi';
import { getErrorMessage } from '../../api/axiosClient';
import {
  ANNUAL_LEAVE_CATEGORY_OPTIONS,
  getAnnualLeaveCategoryLabel,
  getRoleLabel,
} from '../../utils/displayLabels';

const BASE_DAYS = { NORMAL: 12, MINOR_OR_DISABLED_OR_HAZARDOUS: 14, ESPECIALLY_HAZARDOUS: 16 };

const calcFirstYearMonths = (startDate, year) => {
  if (!startDate) return 0;
  const parsed = dayjs(startDate);
  if (!parsed.isValid() || parsed.year() > year) return 0;
  if (parsed.year() < year) return 12;
  return parsed.date() <= 15 ? (12 - parsed.month()) : (11 - parsed.month());
};

const statusTag = (row) => {
  if (row.status === 'CERTIFIED') {
    return row.autoInitialized
      ? <Tag color="blue">Tự động</Tag>
      : <Tag color="green">Đã chỉnh sửa</Tag>;
  }
  if (row.status === 'PENDING_LEGACY') {
    return <Tag color="orange">Chờ đối chiếu số dư cũ</Tag>;
  }
  if (row.status === 'NOT_APPLICABLE') {
    return <Tag color="default">Không áp dụng</Tag>;
  }
  return <Tag color="gold">Chưa khởi tạo</Tag>;
};

export const AnnualEntitlementPanel = ({ focusedEmployee = null, onClearFocus = null } = {}) => {
  const { message } = App.useApp();
  const isFocusedMode = focusedEmployee?.id != null;
  const currentYear = new Date().getFullYear();
  const [year, setYear] = useState(currentYear);
  const [rows, setRows] = useState([]);
  const [loading, setLoading] = useState(false);
  const [initializing, setInitializing] = useState(false);
  const [saving, setSaving] = useState(false);
  const [searchText, setSearchText] = useState('');
  const [statusFilter, setStatusFilter] = useState('ALL');
  const [editingRow, setEditingRow] = useState(null);
  const [editForm] = Form.useForm();

  const watchStartDate = Form.useWatch('serviceStartDate', editForm);
  const watchCategory = Form.useWatch('category', editForm);
  const watchMonths = Form.useWatch('qualifyingMonths', editForm);
  const watchGranted = Form.useWatch('grantedDays', editForm);
  const watchCarryover = Form.useWatch('carryoverDays', editForm);
  const watchAdjustment = Form.useWatch('adjustmentDays', editForm);

  const loadOverview = useCallback(async (targetYear = year) => {
    setLoading(true);
    try {
      const data = await leaveApi.getAnnualEntitlementOverview(targetYear);
      setRows(Array.isArray(data) ? data : []);
    } catch (err) {
      message.error(getErrorMessage(err, 'Không tải được bảng quỹ phép năm.'));
    } finally {
      setLoading(false);
    }
  }, [year, message]);

  useEffect(() => {
    loadOverview(year);
  }, [year, loadOverview]);

  const filteredRows = useMemo(() => {
    if (isFocusedMode) {
      return rows.filter((row) => Number(row.userId) === Number(focusedEmployee.id));
    }
    const q = searchText.trim().toLowerCase();
    return rows.filter((row) => {
      if (statusFilter === 'PENDING_ACTION') {
        if (row.status !== 'UNINITIALIZED' && row.status !== 'PENDING_LEGACY') return false;
      } else if (statusFilter !== 'ALL' && row.status !== statusFilter) {
        return false;
      }
      if (!q) return true;
      return (row.fullName || '').toLowerCase().includes(q)
        || (row.employeeCode || '').toLowerCase().includes(q)
        || (row.departmentName || '').toLowerCase().includes(q)
        || (row.jobTitle || '').toLowerCase().includes(q);
    });
  }, [rows, isFocusedMode, focusedEmployee, searchText, statusFilter]);

  const stats = useMemo(() => {
    const total = rows.length;
    const certified = rows.filter((r) => r.status === 'CERTIFIED').length;
    const uninitialized = rows.filter((r) => r.status === 'UNINITIALIZED' || r.status === 'PENDING_LEGACY').length;
    const notApplicable = rows.filter((r) => r.status === 'NOT_APPLICABLE').length;
    return { total, certified, uninitialized, notApplicable };
  }, [rows]);

  const handleInitializeYear = async () => {
    setInitializing(true);
    try {
      const res = await leaveApi.initializeAnnualEntitlementYear(year);
      const count = res?.initializedCount ?? 0;
      message.success(
        count > 0
          ? `Đã khởi tạo quỹ phép năm ${year} cho ${count} nhân viên.`
          : `Tất cả nhân sự đủ điều kiện trong năm ${year} đều đã có quỹ phép.`
      );
      await loadOverview(year);
    } catch (err) {
      message.error(getErrorMessage(err, `Không khởi tạo được kỳ phép năm ${year}.`));
    } finally {
      setInitializing(false);
    }
  };

  const openEditModal = (row) => {
    const startRef = row.serviceStartDate || row.hireDate;
    const defaultCategory = row.category || 'NORMAL';
    const defaultMonths = row.status === 'CERTIFIED'
      ? (row.qualifyingMonths ?? 12)
      : calcFirstYearMonths(startRef, year);
    const base = BASE_DAYS[defaultCategory] || 12;
    const refCutoff = dayjs(`${year}-12-31`).isAfter(dayjs()) ? dayjs() : dayjs(`${year}-12-31`);
    const refSeniority = startRef && !dayjs(startRef).isAfter(refCutoff)
      ? Math.floor(Math.max(0, refCutoff.diff(dayjs(startRef), 'year')) / 5)
      : 0;
    const refDays = Math.ceil(((base + refSeniority) * defaultMonths) / 12);

    setEditingRow(row);
    editForm.setFieldsValue({
      serviceStartDate: startRef ? dayjs(startRef) : null,
      category: defaultCategory,
      qualifyingMonths: defaultMonths,
      grantedDays: row.status === 'CERTIFIED' ? row.grantedDays : refDays,
      carryoverDays: row.carryoverDays ?? 0,
      adjustmentDays: row.adjustmentDays ?? 0,
      verifiedLegacyRemainingDays: row.legacyUnverifiedOpeningDays ?? undefined,
      basis: row.basis && !row.autoInitialized ? row.basis : '',
    });
  };

  const previewCalc = useMemo(() => {
    if (!editingRow) return { base: 12, seniority: 0, referenceDays: 0, totalAfterEdit: 0 };
    const base = BASE_DAYS[watchCategory || 'NORMAL'] || 12;
    const cutoff = dayjs(`${year}-12-31`).isAfter(dayjs()) ? dayjs() : dayjs(`${year}-12-31`);
    const seniority = watchStartDate && !watchStartDate.isAfter(cutoff)
      ? Math.floor(Math.max(0, cutoff.diff(watchStartDate, 'year')) / 5)
      : 0;
    const months = Number(watchMonths ?? 0);
    const referenceDays = Math.ceil(((base + seniority) * months) / 12);
    const opening = editingRow.legacyUnverifiedOpeningDays != null
      ? Number(editForm.getFieldValue('verifiedLegacyRemainingDays') ?? 0)
      : (editingRow.openingDays ?? 0);
    const totalAfterEdit = opening + Number(watchGranted ?? referenceDays) + Number(watchCarryover ?? 0) + Number(watchAdjustment ?? 0);
    return { base, seniority, referenceDays, totalAfterEdit };
  }, [editingRow, year, watchStartDate, watchCategory, watchMonths, watchGranted, watchCarryover, watchAdjustment, editForm]);

  const handleSaveEdit = async (values) => {
    if (!editingRow) return;
    setSaving(true);
    try {
      await leaveApi.manageAnnualEntitlement(editingRow.userId, year, {
        serviceStartDate: values.serviceStartDate.format('YYYY-MM-DD'),
        category: values.category,
        qualifyingMonths: Number(values.qualifyingMonths ?? 0),
        grantedDays: values.grantedDays != null ? Number(values.grantedDays) : null,
        carryoverDays: Number(values.carryoverDays ?? 0),
        adjustmentDays: Number(values.adjustmentDays ?? 0),
        verifiedLegacyRemainingDays: editingRow.legacyUnverifiedOpeningDays != null
          ? Number(values.verifiedLegacyRemainingDays ?? 0)
          : null,
        basis: values.basis.trim(),
      });
      message.success(`Đã cập nhật quỹ phép năm ${year} cho ${editingRow.fullName}.`);
      setEditingRow(null);
      editForm.resetFields();
      await loadOverview(year);
    } catch (err) {
      message.error(getErrorMessage(err, 'Không cập nhật được quỹ phép năm.'));
    } finally {
      setSaving(false);
    }
  };

  const columns = [
    {
      title: 'Nhân viên',
      key: 'employee',
      width: 210,
      render: (_, row) => (
        <div>
          <div className="font-semibold text-slate-800">{row.fullName || 'Chưa xác định'}</div>
          <div className="text-xs text-slate-500">{row.jobTitle || row.employeeCode || 'Chưa xác định'}</div>
        </div>
      ),
    },
    {
      title: 'Phòng ban',
      dataIndex: 'departmentName',
      key: 'departmentName',
      width: 170,
      render: (value) => value || 'Chưa xác định',
    },
    {
      title: 'Vai trò',
      dataIndex: 'role',
      key: 'role',
      width: 130,
      render: (value) => getRoleLabel(value),
    },
    {
      title: 'Mốc thâm niên & nhóm phép',
      key: 'profile',
      width: 210,
      render: (_, row) => {
        const dateLabel = row.serviceStartDate || row.hireDate;
        return (
          <div className="text-xs">
            <div className="font-medium text-slate-700">
              {dateLabel ? dayjs(dateLabel).format('DD/MM/YYYY') : 'Chưa có ngày vào làm'}
            </div>
            <div className="text-slate-500">
              {row.category ? getAnnualLeaveCategoryLabel(row.category) : (row.status === 'NOT_APPLICABLE' ? 'Không áp dụng' : 'Chưa thiết lập')}
            </div>
          </div>
        );
      },
    },
    {
      title: `Quỹ phép ${year}`,
      key: 'quota',
      width: 170,
      render: (_, row) => {
        if (row.status === 'NOT_APPLICABLE' && row.totalDays === 0) {
          return <span className="text-xs text-slate-400">0 ngày</span>;
        }
        return (
          <div className="text-xs">
            <div className="font-semibold text-slate-800">{row.totalDays} ngày</div>
            {row.status === 'CERTIFIED' && (
              <div className="text-slate-500">
                Cấp {row.grantedDays}
                {row.carryoverDays ? ` · Tồn ${row.carryoverDays}` : ''}
                {row.adjustmentDays ? ` · Đ/c ${row.adjustmentDays > 0 ? `+${row.adjustmentDays}` : row.adjustmentDays}` : ''}
                {row.statutoryRoundedDays > 0 && row.grantedDays !== row.statutoryRoundedDays ? ` (TK: ${row.statutoryRoundedDays})` : ''}
              </div>
            )}
          </div>
        );
      },
    },
    {
      title: 'Đã dùng / Còn lại',
      key: 'usage',
      width: 135,
      render: (_, row) => (
        <div className="text-xs tabular-nums">
          <span className="text-slate-500">{row.reservedDays}</span>
          <span className="mx-1 text-slate-300">/</span>
          <span className={row.availableDays > 0 ? 'font-semibold text-emerald-700' : 'font-semibold text-slate-600'}>
            {row.availableDays} ngày
          </span>
        </div>
      ),
    },
    {
      title: 'Trạng thái',
      key: 'status',
      width: 150,
      render: (_, row) => statusTag(row),
    },
    {
      title: 'Thao tác',
      key: 'action',
      width: 110,
      align: 'right',
      render: (_, row) => {
        const missingEmploymentProfile = row.status === 'NOT_APPLICABLE' && !row.hireDate && !row.serviceStartDate;
        if (missingEmploymentProfile) {
          return (
            <Tooltip title="Tài khoản quản trị chưa có hồ sơ lao động">
              <Button size="small" disabled>
                Chỉnh sửa
              </Button>
            </Tooltip>
          );
        }
        return (
          <Button size="small" onClick={() => openEditModal(row)}>
            Chỉnh sửa
          </Button>
        );
      },
    },
  ];

  const yearAndRefreshControls = (
    <>
      <InputNumber
        min={2000}
        max={currentYear}
        value={year}
        onChange={(value) => setYear(value || currentYear)}
        aria-label="Năm phép"
        className="w-24"
      />
      <Tooltip title="Làm mới">
        <button
          type="button"
          onClick={() => loadOverview(year)}
          disabled={loading}
          aria-label="Làm mới"
          className="inline-flex h-8 w-8 items-center justify-center rounded-lg border border-slate-300 bg-white/80 text-slate-600 transition hover:bg-slate-100 disabled:opacity-50"
        >
          <RefreshCw size={15} className={loading ? 'animate-spin' : ''} />
        </button>
      </Tooltip>
    </>
  );

  return (
    <section className="space-y-4 rounded-2xl border border-slate-200/90 bg-[#f8fafc] p-5 shadow-sm">
      <div className={isFocusedMode ? 'flex flex-col gap-3 lg:flex-row lg:items-center lg:justify-between' : ''}>
        <div className={isFocusedMode ? 'min-w-0 flex-1' : ''}>
          <h3 className="text-base font-bold text-slate-800">
            {isFocusedMode
              ? `Quyền phép năm của ${focusedEmployee.fullName || 'nhân viên'}`
              : 'Quản lý quỹ phép năm toàn công ty'}
          </h3>
          <p className="mt-1 text-xs text-slate-500">
            {isFocusedMode
              ? 'Đang lọc riêng theo nhân viên vừa mở từ Hồ sơ nhân sự. Bấm "Xem tất cả nhân viên" để quản lý quỹ phép toàn công ty.'
              : 'Hệ thống tự khởi tạo phép năm khi tiếp nhận nhân sự và đầu năm mới (01/01). HR dùng bảng này để tra cứu hoặc điều chỉnh các trường hợp ngoại lệ.'}
          </p>
        </div>
        {isFocusedMode && (
          <div className="flex shrink-0 flex-wrap items-center gap-2">
            {yearAndRefreshControls}
          </div>
        )}
      </div>

      {isFocusedMode ? (
        <div className="flex flex-wrap items-center justify-between gap-2 rounded-xl border border-indigo-200 bg-indigo-50/50 px-3.5 py-2.5 text-xs">
          <span className="text-indigo-900">
            Đang hiển thị riêng nhân viên: <strong>{focusedEmployee.fullName || `#${focusedEmployee.id}`}</strong>
          </span>
          {onClearFocus && (
            <Button size="small" onClick={onClearFocus}>
              Xem tất cả nhân viên
            </Button>
          )}
        </div>
      ) : (
        <>
          <div className="grid grid-cols-2 gap-3 sm:grid-cols-4">
            <button
              type="button"
              onClick={() => setStatusFilter('ALL')}
              className={`rounded-xl border px-3.5 py-2.5 text-left transition ${
                statusFilter === 'ALL'
                  ? 'border-slate-400 bg-white shadow-xs ring-1 ring-slate-300'
                  : 'border-slate-200/90 bg-[#fcfdff] hover:border-slate-300 hover:bg-white'
              }`}
            >
              <div className="text-[11px] font-medium text-slate-500">Tổng nhân sự</div>
              <div className="mt-0.5 text-lg font-bold tabular-nums text-slate-800">{stats.total}</div>
            </button>
            <button
              type="button"
              onClick={() => setStatusFilter((prev) => (prev === 'CERTIFIED' ? 'ALL' : 'CERTIFIED'))}
              className={`rounded-xl border px-3.5 py-2.5 text-left transition ${
                statusFilter === 'CERTIFIED'
                  ? 'border-emerald-400 bg-emerald-50/80 shadow-xs ring-1 ring-emerald-200'
                  : 'border-emerald-200/80 bg-emerald-50/40 hover:border-emerald-300 hover:bg-emerald-50/60'
              }`}
            >
              <div className="text-[11px] font-medium text-emerald-700">Đã có quỹ phép</div>
              <div className="mt-0.5 text-lg font-bold tabular-nums text-emerald-800">{stats.certified}</div>
            </button>
            <button
              type="button"
              onClick={() => setStatusFilter((prev) => (prev === 'PENDING_ACTION' ? 'ALL' : 'PENDING_ACTION'))}
              className={`rounded-xl border px-3.5 py-2.5 text-left transition ${
                statusFilter === 'PENDING_ACTION' || statusFilter === 'UNINITIALIZED' || statusFilter === 'PENDING_LEGACY'
                  ? 'border-amber-400 bg-amber-50/80 shadow-xs ring-1 ring-amber-200'
                  : 'border-amber-200/80 bg-amber-50/40 hover:border-amber-300 hover:bg-amber-50/60'
              }`}
            >
              <div className="text-[11px] font-medium text-amber-700">Chờ khởi tạo / đối chiếu</div>
              <div className="mt-0.5 text-lg font-bold tabular-nums text-amber-800">{stats.uninitialized}</div>
            </button>
            <button
              type="button"
              onClick={() => setStatusFilter((prev) => (prev === 'NOT_APPLICABLE' ? 'ALL' : 'NOT_APPLICABLE'))}
              className={`rounded-xl border px-3.5 py-2.5 text-left transition ${
                statusFilter === 'NOT_APPLICABLE'
                  ? 'border-slate-400 bg-slate-100/90 shadow-xs ring-1 ring-slate-300'
                  : 'border-slate-200/90 bg-slate-100/50 hover:border-slate-300 hover:bg-slate-100/80'
              }`}
            >
              <div className="text-[11px] font-medium text-slate-500">Không áp dụng</div>
              <div className="mt-0.5 text-lg font-bold tabular-nums text-slate-700">{stats.notApplicable}</div>
            </button>
          </div>

          <div className="flex flex-wrap items-center justify-between gap-3">
            <div className="flex flex-wrap items-center gap-2.5">
              <div className="w-full sm:w-80">
                <Input
                  allowClear
                  prefix={<Search size={14} className="text-slate-400" />}
                  placeholder="Tìm theo tên, chức danh hoặc phòng ban..."
                  value={searchText}
                  onChange={(e) => setSearchText(e.target.value)}
                />
              </div>
              <Select
                value={statusFilter}
                onChange={setStatusFilter}
                className="w-full sm:w-52"
                aria-label="Lọc theo trạng thái quỹ phép"
                options={[
                  { value: 'ALL', label: 'Tất cả trạng thái' },
                  { value: 'CERTIFIED', label: 'Đã có quỹ phép' },
                  { value: 'PENDING_ACTION', label: 'Chờ khởi tạo / đối chiếu' },
                  { value: 'UNINITIALIZED', label: 'Chưa khởi tạo' },
                  { value: 'PENDING_LEGACY', label: 'Chờ đối chiếu số dư cũ' },
                  { value: 'NOT_APPLICABLE', label: 'Không áp dụng' },
                ]}
              />
            </div>
            <div className="flex shrink-0 flex-wrap items-center gap-2">
              {yearAndRefreshControls}
              <Popconfirm
                title={`Khởi tạo kỳ phép năm ${year} cho nhân sự còn thiếu?`}
                description="Chỉ tự động tạo cho nhân sự chính thức chưa có kỳ phép năm; không ghi đè dữ liệu đã chỉnh sửa."
                onConfirm={handleInitializeYear}
                okText="Khởi tạo"
                cancelText="Hủy"
              >
                <button
                  type="button"
                  disabled={initializing}
                  className="inline-flex h-8 items-center gap-1.5 rounded-lg bg-slate-800 px-3 text-xs font-medium text-white transition hover:bg-slate-700 disabled:opacity-50"
                >
                  <CalendarPlus size={14} />
                  <span>{initializing ? 'Đang khởi tạo...' : `Khởi tạo kỳ ${year}`}</span>
                </button>
              </Popconfirm>
            </div>
          </div>
        </>
      )}

      <Table
        rowKey="userId"
        columns={columns}
        dataSource={filteredRows}
        loading={loading}
        pagination={isFocusedMode ? false : { pageSize: 12, showSizeChanger: false }}
        scroll={{ x: 1080 }}
        size="small"
      />

      <Modal
        title={editingRow ? `Chỉnh sửa quyền phép năm ${year} — ${editingRow.fullName}` : 'Chỉnh sửa quyền phép năm'}
        open={editingRow != null}
        onCancel={() => {
          if (!saving) {
            setEditingRow(null);
            editForm.resetFields();
          }
        }}
        footer={null}
        destroyOnHidden
        width={640}
      >
        {editingRow && (
          <Form form={editForm} layout="vertical" onFinish={handleSaveEdit} className="mt-3 space-y-2">
            <div className="rounded-xl border border-indigo-200 bg-indigo-50/50 p-3 text-xs space-y-1">
              <div className="flex flex-wrap items-center justify-between gap-2">
                <span className="font-semibold text-indigo-900">
                  Tham khảo hệ thống: {previewCalc.referenceDays} ngày
                </span>
                <Button
                  size="small"
                  onClick={() => editForm.setFieldValue('grantedDays', previewCalc.referenceDays)}
                >
                  Dùng mức tham khảo ({previewCalc.referenceDays} ngày)
                </Button>
              </div>
              <div className="text-slate-600">
                Định mức {previewCalc.base} + thâm niên {previewCalc.seniority} ngày · {Number(watchMonths ?? 0)}/12 tháng · Tổng quỹ sau chỉnh sửa: <strong>{previewCalc.totalAfterEdit} ngày</strong> (đã dùng/giữ chỗ: {editingRow.reservedDays} ngày).
              </div>
            </div>

            <div className="grid grid-cols-1 gap-x-4 sm:grid-cols-2">
              <Form.Item
                name="serviceStartDate"
                label="Ngày bắt đầu tính thâm niên"
                rules={[{ required: true, message: 'Chọn ngày bắt đầu tính thâm niên' }]}
              >
                <DatePicker format="DD/MM/YYYY" className="w-full" />
              </Form.Item>
              <Form.Item
                name="category"
                label="Nhóm quyền phép"
                rules={[{ required: true, message: 'Chọn nhóm quyền phép' }]}
              >
                <Select options={ANNUAL_LEAVE_CATEGORY_OPTIONS} />
              </Form.Item>
            </div>

            <div className="grid grid-cols-1 gap-x-4 sm:grid-cols-3">
              <Form.Item
                name="qualifyingMonths"
                label="Số tháng đủ điều kiện"
                rules={[{ required: true, message: 'Nhập số tháng (0–12)' }]}
              >
                <InputNumber
                  min={0}
                  max={12}
                  precision={0}
                  className="w-full"
                  addonAfter={
                    <button
                      type="button"
                      onClick={() => {
                        const m = calcFirstYearMonths(watchStartDate, year);
                        editForm.setFieldValue('qualifyingMonths', m);
                      }}
                      className="text-[11px] text-indigo-700 hover:underline"
                      title="Tính tự động theo ngày bắt đầu"
                    >
                      Tự tính
                    </button>
                  }
                />
              </Form.Item>
              <Form.Item
                name="grantedDays"
                label="Số ngày phép cấp năm"
                rules={[{ required: true, message: 'Nhập số ngày phép' }]}
              >
                <InputNumber min={0} max={366} precision={0} className="w-full" />
              </Form.Item>
              <Form.Item name="carryoverDays" label="Phép tồn chuyển sang">
                <InputNumber min={0} max={366} precision={0} className="w-full" />
              </Form.Item>
            </div>

            <div className="grid grid-cols-1 gap-x-4 sm:grid-cols-2">
              <Form.Item name="adjustmentDays" label="Ngày điều chỉnh (+/-)">
                <InputNumber min={-366} max={366} precision={0} className="w-full" />
              </Form.Item>
              {editingRow.legacyUnverifiedOpeningDays != null && (
                <Form.Item
                  name="verifiedLegacyRemainingDays"
                  label={`Số dư cũ đối chiếu (dữ liệu cũ: ${editingRow.legacyUnverifiedOpeningDays} ngày)`}
                  rules={[{ required: true, message: 'Nhập số dư cũ đã đối chiếu' }]}
                >
                  <InputNumber min={0} max={366} precision={0} className="w-full" />
                </Form.Item>
              )}
            </div>

            <Form.Item
              name="basis"
              label="Lý do / căn cứ điều chỉnh"
              rules={[{ required: true, whitespace: true, message: 'Nhập lý do hoặc căn cứ chỉnh sửa' }]}
            >
              <Input.TextArea rows={2} maxLength={500} placeholder="VD: Điều chỉnh theo thỏa thuận hợp đồng / thay đổi nhóm công việc..." />
            </Form.Item>

            <div className="flex justify-end gap-2 pt-2">
              <Button onClick={() => { setEditingRow(null); editForm.resetFields(); }} disabled={saving}>
                Hủy
              </Button>
              <Button type="primary" htmlType="submit" loading={saving}>
                Lưu thay đổi
              </Button>
            </div>
          </Form>
        )}
      </Modal>
    </section>
  );
};

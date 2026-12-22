import React, { useMemo, useState } from 'react';
import { scheduleApi } from '../../api/scheduleApi';
import { getErrorMessage, UI_MESSAGES } from '../../api/axiosClient';
import { getOvertimeDayTypeLabel, OVERTIME_DAY_TYPE_OPTIONS } from '../../utils/displayLabels';
import { Plus, Pencil, Trash2, ShieldCheck, Clock, MapPinOff } from 'lucide-react';
import { Modal, Form, Select, DatePicker, TimePicker, Input, InputNumber, Switch, Popconfirm, App } from 'antd';
import dayjs from 'dayjs';

const PAY_RATE_PRESETS = [
  { value: 1.0, label: '100% (Nguyên lương)' },
  { value: 0.7, label: '70% (Ngừng việc bão lũ)' },
  { value: 0.5, label: '50% (Hưởng một nửa)' },
  { value: 0.0, label: '0% (Không hưởng lương)' },
];

const formatTimeShort = (t) => {
  if (!t) return null;
  return String(t).slice(0, 5);
};

export const CalendarExceptionRulesPanel = ({
  overrides = [],
  loading = false,
  branches = [],
  departments = [],
  shifts = [],
  canAssignSchedule = false,
  onReload,
}) => {
  const { message } = App.useApp();
  const [modalOpen, setModalOpen] = useState(false);
  const [editingItem, setEditingItem] = useState(null);
  const [saving, setSaving] = useState(false);
  const [form] = Form.useForm();

  const isWorkingDay = Form.useWatch('isWorkingDay', form);
  const selectedBranchId = Form.useWatch('branchId', form);

  const branchNameById = useMemo(() => {
    const map = new Map();
    (branches || []).forEach((b) => map.set(b.id, b.branchName || b.name));
    return map;
  }, [branches]);

  const deptNameById = useMemo(() => {
    const map = new Map();
    (departments || []).forEach((d) => map.set(d.id, d.name || d.departmentName));
    return map;
  }, [departments]);

  const shiftNameById = useMemo(() => {
    const map = new Map();
    (shifts || []).forEach((s) => map.set(s.id, s.shiftName || s.name));
    return map;
  }, [shifts]);

  const filteredDepartments = useMemo(() => {
    if (!selectedBranchId) return departments || [];
    return (departments || []).filter((d) => {
      const bId = d.branchId ?? d.branch?.id;
      return !bId || bId === selectedBranchId;
    });
  }, [departments, selectedBranchId]);

  const openCreateModal = () => {
    setEditingItem(null);
    form.resetFields();
    form.setFieldsValue({
      isWorkingDay: true,
      countsInNominalWorkdays: true,
      excusePayRate: 1.0,
      exemptAnnualLeave: false,
      otDayType: 'WORKDAY',
      waiveLate: false,
      waiveEarlyLeave: false,
      allowRemoteWithoutGps: false,
    });
    setModalOpen(true);
  };

  const openEditModal = (item) => {
    setEditingItem(item);
    form.resetFields();
    const working = item.isWorkingDay !== false;
    form.setFieldsValue({
      workDate: item.workDate ? dayjs(item.workDate) : null,
      endDate: item.endDate ? dayjs(item.endDate) : (item.workDate ? dayjs(item.workDate) : null),
      isWorkingDay: working,
      reason: item.reason || '',
      branchId: item.branchId ?? null,
      departmentId: item.departmentId ?? null,
      shiftId: item.shiftId ?? null,
      overrideStartTime: item.overrideStartTime ? dayjs(formatTimeShort(item.overrideStartTime), 'HH:mm') : null,
      overrideEndTime: item.overrideEndTime ? dayjs(formatTimeShort(item.overrideEndTime), 'HH:mm') : null,
      countsInNominalWorkdays: item.countsInNominalWorkdays ?? working,
      excusePayRate: item.excusePayRate != null ? Number(item.excusePayRate) : 1.0,
      exemptAnnualLeave: item.exemptAnnualLeave ?? !working,
      otDayType: item.otDayType || (working ? 'WORKDAY' : 'REST_DAY'),
      waiveLate: Boolean(item.waiveLate),
      waiveEarlyLeave: Boolean(item.waiveEarlyLeave),
      allowRemoteWithoutGps: Boolean(item.allowRemoteWithoutGps),
    });
    setModalOpen(true);
  };

  const handleWorkingModeChange = (working) => {
    if (working) {
      form.setFieldsValue({
        countsInNominalWorkdays: true,
        exemptAnnualLeave: false,
        otDayType: 'WORKDAY',
      });
    } else {
      form.setFieldsValue({
        overrideStartTime: null,
        overrideEndTime: null,
        countsInNominalWorkdays: false,
        exemptAnnualLeave: true,
        otDayType: 'REST_DAY',
        waiveLate: false,
        waiveEarlyLeave: false,
        allowRemoteWithoutGps: false,
      });
    }
  };

  const handleSubmit = async (values) => {
    setSaving(true);
    try {
      const working = values.isWorkingDay !== false;
      const startStr = values.workDate.format('YYYY-MM-DD');
      const endStr = values.endDate ? values.endDate.format('YYYY-MM-DD') : startStr;
      const payload = {
        workDate: startStr,
        endDate: endStr,
        isWorkingDay: working,
        reason: values.reason?.trim() || '',
        branchId: values.branchId ?? null,
        departmentId: values.departmentId ?? null,
        shiftId: values.shiftId ?? null,
        overrideStartTime: working && values.overrideStartTime ? values.overrideStartTime.format('HH:mm:ss') : null,
        overrideEndTime: working && values.overrideEndTime ? values.overrideEndTime.format('HH:mm:ss') : null,
        countsInNominalWorkdays: values.countsInNominalWorkdays ?? working,
        excusePayRate: values.excusePayRate != null ? Number(values.excusePayRate) : 1.0,
        exemptAnnualLeave: values.exemptAnnualLeave ?? !working,
        otDayType: values.otDayType || (working ? 'WORKDAY' : 'REST_DAY'),
        waiveLate: working ? Boolean(values.waiveLate) : false,
        waiveEarlyLeave: working ? Boolean(values.waiveEarlyLeave) : false,
        allowRemoteWithoutGps: working ? Boolean(values.allowRemoteWithoutGps) : false,
      };
      if (editingItem?.id) {
        await scheduleApi.updateWorkingDayOverride(editingItem.id, payload);
        message.success('Đã cập nhật ngoại lệ lịch làm việc.');
      } else {
        await scheduleApi.saveWorkingDayOverride(payload);
        message.success('Đã thêm ngoại lệ lịch làm việc.');
      }
      setModalOpen(false);
      setEditingItem(null);
      if (onReload) await onReload();
    } catch (err) {
      message.error(getErrorMessage(err, UI_MESSAGES.schedule.saveOverrideFailed));
    } finally {
      setSaving(false);
    }
  };

  const handleDelete = async (id) => {
    try {
      await scheduleApi.deleteWorkingDayOverride(id);
      message.success('Đã xóa ngoại lệ lịch làm việc.');
      if (onReload) await onReload();
    } catch (err) {
      message.error(getErrorMessage(err, UI_MESSAGES.schedule.deleteOverrideFailed));
    }
  };

  const renderScope = (item) => {
    const parts = [];
    if (item.branchId) parts.push(branchNameById.get(item.branchId) || `Chi nhánh #${item.branchId}`);
    if (item.departmentId) parts.push(deptNameById.get(item.departmentId) || `Phòng ban #${item.departmentId}`);
    if (item.shiftId) parts.push(shiftNameById.get(item.shiftId) || `Ca #${item.shiftId}`);
    if (parts.length === 0) {
      return (
        <span className="inline-flex items-center px-2 py-0.5 rounded-md text-[11px] font-medium bg-slate-100 text-slate-700">
          Toàn công ty
        </span>
      );
    }
    return (
      <div className="flex flex-wrap gap-1">
        {parts.map((label, idx) => (
          <span
            key={idx}
            className="inline-flex items-center px-2 py-0.5 rounded-md text-[11px] font-medium bg-indigo-50 text-indigo-700 border border-indigo-100"
          >
            {label}
          </span>
        ))}
      </div>
    );
  };

  const renderModeAndFlags = (item) => {
    const working = item.isWorkingDay !== false;
    const ratePct = item.excusePayRate != null ? Math.round(Number(item.excusePayRate) * 100) : 100;
    const startT = formatTimeShort(item.overrideStartTime);
    const endT = formatTimeShort(item.overrideEndTime);
    const hasWindow = working && (startT || endT);

    return (
      <div className="flex flex-wrap items-center gap-1.5">
        {working ? (
          <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded-full text-[11px] font-semibold bg-amber-100 text-amber-800">
            <Clock size={11} />
            {hasWindow ? `Điều chỉnh giờ (${startT || '..'}–${endT || '..'})` : 'Đi làm / Làm bù'}
          </span>
        ) : item.countsInNominalWorkdays ? (
          <span className="inline-flex items-center px-2 py-0.5 rounded-full text-[11px] font-semibold bg-sky-100 text-sky-800">
            Ngừng việc (hưởng {ratePct}%)
          </span>
        ) : (
          <span className="inline-flex items-center px-2 py-0.5 rounded-full text-[11px] font-semibold bg-emerald-100 text-emerald-800">
            Nghỉ hoán đổi
          </span>
        )}

        {working && hasWindow && ratePct < 100 && (
          <span className="inline-flex items-center px-2 py-0.5 rounded-full text-[11px] font-medium bg-slate-100 text-slate-700">
            Miễn trừ {ratePct}%
          </span>
        )}
        {item.allowRemoteWithoutGps && (
          <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded-full text-[11px] font-medium bg-violet-100 text-violet-800">
            <MapPinOff size={11} /> Miễn GPS
          </span>
        )}
        {item.waiveLate && (
          <span className="inline-flex items-center px-2 py-0.5 rounded-full text-[11px] font-medium bg-teal-100 text-teal-800">
            Miễn đi muộn
          </span>
        )}
        {item.waiveEarlyLeave && (
          <span className="inline-flex items-center px-2 py-0.5 rounded-full text-[11px] font-medium bg-teal-100 text-teal-800">
            Miễn về sớm
          </span>
        )}
        {item.exemptAnnualLeave && (
          <span className="inline-flex items-center px-2 py-0.5 rounded-full text-[11px] font-medium bg-blue-50 text-blue-700">
            Hoàn phép năm
          </span>
        )}
        {item.otDayType && (
          <span className="inline-flex items-center px-2 py-0.5 rounded-full text-[11px] font-medium bg-slate-50 text-slate-600 border border-slate-200">
            OT: {getOvertimeDayTypeLabel(item.otDayType)}
          </span>
        )}
      </div>
    );
  };

  return (
    <div className="space-y-4">
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3 bg-white p-4 rounded-xl border border-slate-200 shadow-xs">
        <div>
          <h3 className="text-sm font-bold text-slate-800 flex items-center gap-2">
            <ShieldCheck size={16} className="text-indigo-600" />
            <span>Ngoại lệ lịch & Quy tắc khung giờ hiệu lực</span>
          </h3>
          <p className="text-xs text-slate-500 mt-0.5">
            Thiết lập ngày làm bù, nghỉ hoán đổi, ngừng việc bão lũ hưởng % lương, về sớm/vào muộn hoặc làm remote miễn GPS theo phạm vi.
          </p>
        </div>
        {canAssignSchedule && (
          <button
            type="button"
            onClick={openCreateModal}
            className="inline-flex items-center gap-1.5 px-4 py-2 bg-indigo-600 hover:bg-indigo-500 text-white rounded-xl text-xs font-semibold shadow-xs transition shrink-0"
          >
            <Plus size={15} />
            <span>Thêm ngoại lệ lịch</span>
          </button>
        )}
      </div>

      <div className="bg-white rounded-2xl border border-slate-200 shadow-xs overflow-hidden">
        <div className="overflow-x-auto">
          <table className="w-full min-w-[820px] text-left text-xs">
            <thead>
              <tr className="bg-slate-50 border-b border-slate-200 text-slate-600 uppercase tracking-wider text-[11px] font-semibold">
                <th className="py-3 px-3 whitespace-nowrap">Thời gian áp dụng</th>
                <th className="py-3 px-3">Phạm vi</th>
                <th className="py-3 px-3">Chế độ & Quy tắc áp dụng</th>
                <th className="py-3 px-3">Lý do / Ghi chú</th>
                {canAssignSchedule && <th className="py-3 px-3 text-right whitespace-nowrap">Hành động</th>}
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-100">
              {loading ? (
                <tr>
                  <td colSpan={canAssignSchedule ? 5 : 4} className="py-8 text-center text-slate-400">
                    Đang tải danh sách ngoại lệ lịch...
                  </td>
                </tr>
              ) : overrides.length === 0 ? (
                <tr>
                  <td colSpan={canAssignSchedule ? 5 : 4} className="py-8 text-center text-slate-400">
                    Chưa có ngoại lệ lịch làm việc nào được thiết lập.
                  </td>
                </tr>
              ) : (
                overrides.map((item) => {
                  const startFmt = item.workDate ? dayjs(item.workDate).format('DD/MM/YYYY') : '—';
                  const endFmt = item.endDate && item.endDate !== item.workDate
                    ? dayjs(item.endDate).format('DD/MM/YYYY')
                    : null;
                  return (
                    <tr key={item.id} className="hover:bg-slate-50/70">
                      <td className="py-3 px-3 font-semibold text-slate-800 whitespace-nowrap">
                        {endFmt ? `${startFmt} – ${endFmt}` : startFmt}
                      </td>
                      <td className="py-3 px-3">{renderScope(item)}</td>
                      <td className="py-3 px-3">{renderModeAndFlags(item)}</td>
                      <td className="py-3 px-3 text-slate-600 max-w-xs">{item.reason || '—'}</td>
                      {canAssignSchedule && (
                        <td className="py-3 px-3 text-right whitespace-nowrap">
                          <div className="inline-flex items-center gap-1">
                            <button
                              type="button"
                              onClick={() => openEditModal(item)}
                              className="p-1.5 text-indigo-600 hover:bg-indigo-50 rounded-lg transition"
                              title="Chỉnh sửa ngoại lệ"
                            >
                              <Pencil size={14} />
                            </button>
                            <Popconfirm
                              title="Xóa ngoại lệ lịch này?"
                              description="Thao tác sẽ bị chặn nếu ngày nằm trong kỳ công đã khóa."
                              okText="Xóa"
                              cancelText="Hủy"
                              onConfirm={() => handleDelete(item.id)}
                            >
                              <button
                                type="button"
                                className="p-1.5 text-rose-500 hover:bg-rose-50 rounded-lg transition"
                                title="Xóa ngoại lệ"
                              >
                                <Trash2 size={14} />
                              </button>
                            </Popconfirm>
                          </div>
                        </td>
                      )}
                    </tr>
                  );
                })
              )}
            </tbody>
          </table>
        </div>
      </div>

      <Modal
        title={editingItem ? 'Cập nhật ngoại lệ lịch làm việc' : 'Thêm ngoại lệ lịch làm việc'}
        open={modalOpen}
        onCancel={() => {
          setModalOpen(false);
          setEditingItem(null);
        }}
        footer={null}
        width={720}
        destroyOnHidden
      >
        <Form
          form={form}
          layout="vertical"
          onFinish={handleSubmit}
          className="mt-3 space-y-2"
        >
          <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
            <Form.Item
              name="workDate"
              label="Từ ngày"
              rules={[{ required: true, message: 'Vui lòng chọn ngày bắt đầu' }]}
              className="!mb-2"
            >
              <DatePicker className="w-full" format="DD/MM/YYYY" placeholder="Chọn ngày bắt đầu" />
            </Form.Item>
            <Form.Item
              name="endDate"
              label="Đến ngày (để trống nếu chỉ 1 ngày)"
              className="!mb-2"
            >
              <DatePicker className="w-full" format="DD/MM/YYYY" placeholder="Chọn ngày kết thúc" />
            </Form.Item>
          </div>

          <div className="grid grid-cols-1 sm:grid-cols-3 gap-3 bg-slate-50 p-3 rounded-xl border border-slate-200">
            <Form.Item name="branchId" label="Chi nhánh áp dụng" className="!mb-1">
              <Select
                allowClear
                placeholder="Toàn công ty"
                onChange={() => form.setFieldValue('departmentId', null)}
                options={(branches || []).map((b) => ({
                  value: b.id,
                  label: b.branchName || b.name,
                }))}
              />
            </Form.Item>
            <Form.Item name="departmentId" label="Phòng ban (tùy chọn)" className="!mb-1">
              <Select
                allowClear
                placeholder="Tất cả phòng ban"
                options={filteredDepartments.map((d) => ({
                  value: d.id,
                  label: d.name || d.departmentName,
                }))}
              />
            </Form.Item>
            <Form.Item name="shiftId" label="Ca làm việc (tùy chọn)" className="!mb-1">
              <Select
                allowClear
                placeholder="Tất cả các ca"
                options={(shifts || []).map((s) => ({
                  value: s.id,
                  label: s.shiftName || s.name,
                }))}
              />
            </Form.Item>
          </div>

          <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
            <Form.Item
              name="isWorkingDay"
              label="Chế độ ngày"
              rules={[{ required: true }]}
              className="!mb-2"
            >
              <Select
                onChange={handleWorkingModeChange}
                options={[
                  { value: true, label: 'Ngày đi làm / Làm bù / Điều chỉnh giờ' },
                  { value: false, label: 'Ngày nghỉ hoán đổi / Ngừng việc' },
                ]}
              />
            </Form.Item>
            <Form.Item name="excusePayRate" label="Tỷ lệ hưởng phần miễn trừ / ngừng việc" className="!mb-2">
              <Select
                options={PAY_RATE_PRESETS}
                placeholder="Chọn tỷ lệ"
              />
            </Form.Item>
            <Form.Item name="otDayType" label="Loại ngày tính hệ số OT" className="!mb-2">
              <Select options={OVERTIME_DAY_TYPE_OPTIONS} />
            </Form.Item>
          </div>

          {isWorkingDay !== false && (
            <div className="grid grid-cols-1 sm:grid-cols-2 gap-3 bg-amber-50/60 p-3 rounded-xl border border-amber-200/80">
              <Form.Item
                name="overrideStartTime"
                label="Giờ vào hiệu lực (để trống nếu giữ nguyên ca)"
                className="!mb-1"
              >
                <TimePicker className="w-full" format="HH:mm" minuteStep={5} placeholder="VD: 09:00" />
              </Form.Item>
              <Form.Item
                name="overrideEndTime"
                label="Giờ ra hiệu lực (để trống nếu giữ nguyên ca)"
                className="!mb-1"
              >
                <TimePicker className="w-full" format="HH:mm" minuteStep={5} placeholder="VD: 15:00" />
              </Form.Item>
            </div>
          )}

          <div className="grid grid-cols-2 sm:grid-cols-3 gap-3 bg-slate-50 p-3 rounded-xl border border-slate-200">
            <Form.Item name="countsInNominalWorkdays" label="Tính vào công chuẩn tháng" valuePropName="checked" className="!mb-0">
              <Switch />
            </Form.Item>
            <Form.Item name="exemptAnnualLeave" label="Miễn trừ / hoàn phép năm" valuePropName="checked" className="!mb-0">
              <Switch />
            </Form.Item>
            {isWorkingDay !== false && (
              <>
                <Form.Item name="waiveLate" label="Miễn phạt đi muộn" valuePropName="checked" className="!mb-0">
                  <Switch />
                </Form.Item>
                <Form.Item name="waiveEarlyLeave" label="Miễn phạt về sớm" valuePropName="checked" className="!mb-0">
                  <Switch />
                </Form.Item>
                <Form.Item name="allowRemoteWithoutGps" label="Chấm công không cần GPS" valuePropName="checked" className="!mb-0">
                  <Switch />
                </Form.Item>
              </>
            )}
          </div>

          <Form.Item
            name="reason"
            label="Lý do / Căn cứ"
            rules={[{ required: true, whitespace: true, message: 'Vui lòng nhập lý do điều chỉnh' }]}
            className="!mb-3"
          >
            <Input.TextArea
              rows={2}
              maxLength={500}
              placeholder="VD: Về sớm 15:00 nguyên lương dịp lễ / Chi nhánh Đà Nẵng ngừng việc bão hưởng 70%..."
            />
          </Form.Item>

          <div className="flex justify-end gap-2 pt-2 border-t border-slate-100">
            <button
              type="button"
              onClick={() => {
                setModalOpen(false);
                setEditingItem(null);
              }}
              className="px-4 py-2 rounded-xl border border-slate-200 text-xs font-semibold text-slate-600 hover:bg-slate-50"
            >
              Hủy
            </button>
            <button
              type="submit"
              disabled={saving}
              className="px-4 py-2 rounded-xl bg-indigo-600 hover:bg-indigo-500 text-white text-xs font-semibold disabled:opacity-50"
            >
              {saving ? 'Đang lưu...' : (editingItem ? 'Cập nhật ngoại lệ' : 'Lưu ngoại lệ')}
            </button>
          </div>
        </Form>
      </Modal>
    </div>
  );
};

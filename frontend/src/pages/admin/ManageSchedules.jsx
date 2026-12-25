import React, { useState, useEffect, useCallback } from 'react';
import { scheduleApi } from '../../api/scheduleApi';
import { shiftApi } from '../../api/shiftApi';
import { branchApi } from '../../api/branchApi';
import { getErrorMessage, UI_MESSAGES } from '../../api/axiosClient';
import { Calendar, Plus, Trash2, RefreshCw, UserCheck, Search, ShieldCheck } from 'lucide-react';
import { Modal, Form, Select, DatePicker, Input, InputNumber, App, Popconfirm, Tooltip, Pagination, Tabs, Badge } from 'antd';
import dayjs from 'dayjs';
import { useAuth } from '../../context/AuthContext';
import { getEmploymentStatusLabel } from '../../utils/displayLabels';
import { CalendarExceptionRulesPanel } from '../../components/schedule/CalendarExceptionRulesPanel';

export const ManageSchedules = () => {
  const { message } = App.useApp();
  const { hasPermission } = useAuth();
  const canAssignSchedule = hasPermission('schedule:assign');
  const canReadOverrides = hasPermission('schedule:read') || canAssignSchedule || hasPermission('policy:read');
  const [activeTab, setActiveTab] = useState('schedules');
  const [schedules, setSchedules] = useState([]);
  const [users, setUsers] = useState([]);
  const [shifts, setShifts] = useState([]);
  const [departments, setDepartments] = useState([]);
  const [branches, setBranches] = useState([]);
  const [capacityModalOpen, setCapacityModalOpen] = useState(false);
  const [capacityDepartmentId, setCapacityDepartmentId] = useState(null);
  const [capacities, setCapacities] = useState({});
  const [capacityDraft, setCapacityDraft] = useState({});
  const [loading, setLoading] = useState(false);
  const [loadError, setLoadError] = useState('');

  // Phân trang & Tìm kiếm lịch phân ca
  const [currentPage, setCurrentPage] = useState(1);
  const [pageSize, setPageSize] = useState(15);
  const [searchEmployee, setSearchEmployee] = useState('');

  // Date Range Filter (Default: đầu tuần đến cuối tuần)
  const [dateRange, setDateRange] = useState([
    dayjs().startOf('week'),
    dayjs().endOf('week').add(7, 'day'),
  ]);

  const [modalOpen, setModalOpen] = useState(false);
  const [onboardingModalOpen, setOnboardingModalOpen] = useState(false);
  const [overrides, setOverrides] = useState([]);
  const [loadingOverrides, setLoadingOverrides] = useState(false);
  const [submitting, setSubmitting] = useState(false);
  const [form] = Form.useForm();
  const [onboardingForm] = Form.useForm();

  const loadOverrides = useCallback(async () => {
    if (!canReadOverrides) return;
    setLoadingOverrides(true);
    try {
      const data = await scheduleApi.getWorkingDayOverrides();
      setOverrides(Array.isArray(data) ? data : []);
    } catch {
      setOverrides([]);
    } finally {
      setLoadingOverrides(false);
    }
  }, [canReadOverrides]);

  const loadData = useCallback(async () => {
    setLoading(true);
    setLoadError('');
    try {
      const start = dateRange[0].format('YYYY-MM-DD');
      const end = dateRange[1].format('YYYY-MM-DD');
      const [schRes, uRes, shRes, deptRes, branchRes] = await Promise.all([
        scheduleApi.getSchedules(start, end),
        canAssignSchedule ? scheduleApi.getAssignableUsers() : Promise.resolve([]),
        shiftApi.getAllShifts(),
        canAssignSchedule ? scheduleApi.getAssignableDepartments() : Promise.resolve([]),
        branchApi.getAllBranches(true).catch(() => []),
      ]);
      setSchedules(schRes || []);
      setUsers(uRes || []);
      setShifts(shRes || []);
      setDepartments(deptRes || []);
      setBranches(Array.isArray(branchRes) ? branchRes : []);
    } catch (err) {
      const msg = getErrorMessage(err, UI_MESSAGES.schedule.loadFailed);
      setLoadError(msg);
      message.error(msg);
    } finally {
      setLoading(false);
    }
  }, [dateRange, canAssignSchedule, message]);

  useEffect(() => {
    loadData();
  }, [loadData]);

  useEffect(() => {
    loadOverrides();
  }, [loadOverrides]);

  const handleSubmit = async (values) => {
    setSubmitting(true);
    try {
      const payload = {
        userId: values.userId,
        shiftId: values.shiftId,
        scheduleDate: values.scheduleDate.format('YYYY-MM-DD'),
        note: values.note || '',
      };
      const idempotencyKey = typeof crypto !== 'undefined' && crypto.randomUUID 
        ? crypto.randomUUID() 
        : `sched_${Date.now()}_${Math.random()}`;
      await scheduleApi.saveSchedule(payload, idempotencyKey);
      message.success('Phân công ca làm việc thành công!');
      setModalOpen(false);
      form.resetFields();
      loadData();
    } catch (err) {
      message.error(getErrorMessage(err, UI_MESSAGES.schedule.saveFailed));
    } finally {
      setSubmitting(false);
    }
  };

  const handleOnboardingSubmit = async (values) => {
    setSubmitting(true);
    try {
      const { userId, shiftId, startDay, numberOfDays, note } = values;
      const count = numberOfDays || 5;
      const batchId = typeof crypto !== 'undefined' && crypto.randomUUID 
        ? crypto.randomUUID() 
        : `batch_${Date.now()}`;
      const promises = [];
      for (let i = 0; i < count; i++) {
        const scheduleDate = startDay.add(i, 'day').format('YYYY-MM-DD');
        const dayKey = `onboard_${userId}_${scheduleDate}_${batchId}`;
        promises.push(
          scheduleApi.saveSchedule({
            userId,
            shiftId,
            scheduleDate,
            note: note || `Ca tuần đầu nhận việc (Onboarding ngày ${i + 1})`,
          }, dayKey)
        );
      }
      await Promise.all(promises);
      message.success(`Đã phân công trọn gói ${count} ngày tuần đầu cho nhân sự mới!`);
      setOnboardingModalOpen(false);
      onboardingForm.resetFields();
      loadData();
    } catch (err) {
      message.error(getErrorMessage(err, UI_MESSAGES.schedule.saveOnboardingFailed));
    } finally {
      setSubmitting(false);
    }
  };

  const handleDelete = async (userId, scheduleDate, shiftId) => {
    try {
      await scheduleApi.deleteSchedule(userId, scheduleDate, shiftId);
      message.success('Đã xóa phân công ca!');
      loadData();
    } catch (err) {
      message.error(getErrorMessage(err, UI_MESSAGES.schedule.deleteFailed));
    }
  };

  const loadCapacities = async (departmentId) => {
    setCapacityDepartmentId(departmentId);
    if (!departmentId) {
      setCapacities({});
      setCapacityDraft({});
      return;
    }
    try {
      const rows = await scheduleApi.getCapacities(departmentId);
      const values = Object.fromEntries((rows || []).map((row) => [row.shiftId, row.maxSlots]));
      setCapacities(values);
      setCapacityDraft(values);
    } catch (err) {
      message.error(getErrorMessage(err, UI_MESSAGES.schedule.loadCapacitiesFailed));
    }
  };

  const saveCapacity = async (shiftId) => {
    try {
      const maxSlots = capacityDraft[shiftId] ?? 0;
      await scheduleApi.setCapacity(capacityDepartmentId, shiftId, maxSlots);
      setCapacities((current) => ({ ...current, [shiftId]: maxSlots }));
      message.success('Đã lưu định biên phòng ban.');
    } catch (err) {
      message.error(getErrorMessage(err, UI_MESSAGES.schedule.saveCapacityFailed));
    }
  };

  const filteredSchedules = schedules.filter((s) => {
    if (!searchEmployee.trim()) return true;
    const term = searchEmployee.toLowerCase();
    return (
      s.fullName?.toLowerCase().includes(term) ||
      s.shiftName?.toLowerCase().includes(term) ||
      s.scheduleDate?.includes(term)
    );
  });
  const pagedSchedules = filteredSchedules.slice(
    (currentPage - 1) * pageSize,
    currentPage * pageSize
  );

  return (
    <div className="space-y-6 pb-12">
      {/* Header */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4 bg-white p-5 rounded-2xl border border-slate-200 shadow-xs">
        <div>
          <h2 className="text-xl font-bold text-slate-800 flex items-center gap-2">
            <Calendar className="text-indigo-600" size={22} />
            <span>Phân Công Ca Làm Việc</span>
          </h2>
          <p className="text-xs text-slate-500 mt-1">
            Chọn ca, ngày và nhân viên để phân công. Nhân viên cần có lịch ca trước khi chấm công.
          </p>
        </div>

        {canAssignSchedule && activeTab === 'schedules' && (
          <div className="flex items-center gap-2 flex-wrap">
            <button
              onClick={() => setCapacityModalOpen(true)}
              className="inline-flex items-center gap-2 px-3.5 py-2.5 border border-indigo-200 bg-indigo-50 text-indigo-700 rounded-xl text-xs font-semibold"
            >
              Định biên phòng ban
            </button>
            <button
              onClick={() => {
                onboardingForm.resetFields();
                setOnboardingModalOpen(true);
              }}
              className="inline-flex items-center gap-2 px-3.5 py-2.5 bg-emerald-600 hover:bg-emerald-500 text-white rounded-xl text-xs font-semibold shadow-xs transition"
            >
              <UserCheck size={16} />
              <span>Xếp Ca Tuần Onboarding</span>
            </button>
            <button
              onClick={() => {
                form.resetFields();
                setModalOpen(true);
              }}
              className="inline-flex items-center gap-2 px-4 py-2.5 bg-indigo-600 hover:bg-indigo-500 text-white rounded-xl text-xs font-semibold shadow-xs transition"
            >
              <Plus size={16} />
              <span>Xếp Ca Theo Ngày</span>
            </button>
          </div>
        )}
      </div>

      {canReadOverrides && (
        <div className="bg-white px-4 pt-2 rounded-2xl border border-slate-200 shadow-xs">
          <Tabs
            activeKey={activeTab}
            onChange={(key) => {
              setActiveTab(key);
              if (key === 'overrides') loadOverrides();
            }}
            items={[
              {
                key: 'schedules',
                label: (
                  <span className="inline-flex items-center gap-2 px-1 text-xs font-semibold">
                    <Calendar size={15} />
                    <span>Phân công ca làm việc</span>
                  </span>
                ),
              },
              {
                key: 'overrides',
                label: (
                  <span className="inline-flex items-center gap-2 px-1 text-xs font-semibold">
                    <ShieldCheck size={15} />
                    <span>Ngoại lệ lịch & Điều chỉnh giờ</span>
                    <Badge count={overrides.length} style={{ backgroundColor: '#4f46e5' }} />
                  </span>
                ),
              },
            ]}
          />
        </div>
      )}

      {activeTab === 'overrides' && canReadOverrides ? (
        <CalendarExceptionRulesPanel
          overrides={overrides}
          loading={loadingOverrides}
          branches={branches}
          departments={departments}
          shifts={shifts}
          canAssignSchedule={canAssignSchedule}
          onReload={loadOverrides}
        />
      ) : (
        <>
      {/* Date Range & Search Bar */}
      <div className="bg-white p-4 rounded-xl border border-slate-200 shadow-xs flex flex-col md:flex-row items-center justify-between gap-3">
        <div className="flex items-center gap-2 text-xs text-slate-600 w-full md:w-auto">
          <span>Khoảng ngày:</span>
          <DatePicker.RangePicker
            value={dateRange}
            onChange={(dates) => {
              if (dates) {
                setDateRange(dates);
                setCurrentPage(1);
              }
            }}
            format="YYYY-MM-DD"
            aria-label="Chọn khoảng ngày xem lịch phân ca"
          />
        </div>

        <div className="relative flex-1 w-full md:max-w-xs">
          <div className="absolute inset-y-0 left-0 pl-3 flex items-center pointer-events-none text-slate-400">
            <Search size={14} />
          </div>
          <input
            type="text"
            value={searchEmployee}
            onChange={(e) => {
              setSearchEmployee(e.target.value);
              setCurrentPage(1);
            }}
            placeholder="Tìm theo tên nhân viên hoặc ca..."
            className="w-full pl-8 pr-3 py-1.5 bg-slate-50 border border-slate-200 rounded-lg text-xs focus:outline-none focus:ring-2 focus:ring-indigo-500"
          />
        </div>

        <div className="text-xs text-slate-500 font-medium whitespace-nowrap">
          Tìm thấy <strong>{filteredSchedules.length}</strong> / <strong>{schedules.length}</strong> lượt phân ca
        </div>
      </div>

      {loadError && (
        <div
          role="alert"
          className="flex flex-col sm:flex-row sm:items-center justify-between gap-3 p-4 bg-red-50 rounded-xl border border-red-200"
        >
          <div className="flex items-start gap-2.5 text-red-800 text-xs">
            <span>{loadError}</span>
          </div>
          <button
            onClick={loadData}
            className="shrink-0 inline-flex items-center gap-1.5 px-3 py-1.5 bg-white border border-red-300 rounded-lg text-xs font-semibold text-red-700 hover:bg-red-100 transition"
          >
            <RefreshCw size={13} /> Thử lại
          </button>
        </div>
      )}

      {/* Schedule Table */}
      <div className="bg-white rounded-2xl border border-slate-200 shadow-xs overflow-hidden w-full max-w-full">
        <div className="overflow-x-auto w-full max-w-full">
          <table className="w-full min-w-[750px] text-left text-xs">
            <thead>
              <tr className="bg-slate-50 border-b border-slate-200 text-slate-600 uppercase tracking-wider text-[11px] font-semibold">
                <th className="w-[16%] py-3 px-2 sm:px-3 whitespace-nowrap">Ngày làm việc</th>
                <th className="w-[24%] py-3 px-2 sm:px-3 whitespace-nowrap">Nhân viên</th>
                <th className="w-[18%] py-3 px-2 sm:px-3 whitespace-nowrap">Ca được xếp</th>
                <th className="w-[22%] py-3 px-2 sm:px-3 whitespace-nowrap">Ghi chú</th>
                <th className="w-[8%] py-3 px-2 sm:px-3 text-right whitespace-nowrap">Thao tác</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-100">
              {loading && schedules.length === 0 ? (
                <tr>
                  <td colSpan={5} className="py-8 text-center text-slate-400">
                    <span className="inline-flex items-center gap-2">
                      <RefreshCw size={14} className="animate-spin" /> Đang tải lịch phân ca...
                    </span>
                  </td>
                </tr>
              ) : filteredSchedules.length === 0 ? (
                <tr>
                  <td colSpan={5} className="py-8 text-center text-slate-400">
                    {loadError
                      ? 'Không tải được lịch phân ca. Vui lòng thử lại.'
                      : schedules.length === 0
                      ? 'Chưa có lịch phân ca nào trong khoảng thời gian đã chọn.'
                      : 'Không tìm thấy lịch phân ca phù hợp.'}
                  </td>
                </tr>
              ) : (
                pagedSchedules.map((s) => (
                  <tr key={s.id} className="hover:bg-slate-50/80 transition">
                    <td className="py-3 px-2 sm:px-3 font-semibold text-slate-900 text-xs font-mono whitespace-nowrap">
                      {s.scheduleDate}
                    </td>
                    <td className="py-3 px-2 sm:px-3 min-w-0">
                      <div className="font-semibold text-slate-800 text-xs truncate max-w-[200px]" title={s.fullName}>
                        {s.fullName}
                      </div>
                    </td>
                    <td className="py-3 px-2 sm:px-3 whitespace-nowrap">
                      <span className="inline-flex items-center px-2 py-0.5 rounded text-[11px] font-semibold bg-indigo-50 text-indigo-700 border border-indigo-200">
                        {s.shiftName}
                      </span>
                    </td>
                    <td className="py-3 px-2 sm:px-3 min-w-0 text-slate-500 text-xs truncate max-w-[220px]" title={s.note || '—'}>
                      {s.note || '—'}
                    </td>
                    <td className="py-3 px-2 sm:px-3 text-right whitespace-nowrap">
                      {canAssignSchedule ? (
                        <Popconfirm
                          title="Hủy phân ca?"
                          description="Lịch của ca này sẽ bị xóa. Nếu không còn ca khác, nhân viên sẽ chưa có ca để chấm công ngày này."
                          onConfirm={() => handleDelete(s.userId, s.scheduleDate, s.shiftId)}
                          okText="Xóa"
                          cancelText="Hủy"
                        >
                          <Tooltip title="Hủy phân ca">
                            <button className="p-1 text-slate-400 hover:text-red-600 hover:bg-red-50 rounded transition">
                              <Trash2 size={13} />
                            </button>
                          </Tooltip>
                        </Popconfirm>
                      ) : (
                        <span className="text-[11px] text-slate-400 italic">Chỉ xem</span>
                      )}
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
            Hiển thị <strong>{filteredSchedules.length > 0 ? (currentPage - 1) * pageSize + 1 : 0}</strong> -{' '}
            <strong>{Math.min(currentPage * pageSize, filteredSchedules.length)}</strong> trên tổng số{' '}
            <strong>{filteredSchedules.length}</strong> lượt phân ca
          </div>
          <Pagination
            current={currentPage}
            pageSize={pageSize}
            total={filteredSchedules.length}
            showSizeChanger
            pageSizeOptions={['10', '15', '20', '50']}
            onChange={(p, size) => {
              setCurrentPage(p);
              setPageSize(size);
            }}
            size="small"
          />
        </div>
      </div>
        </>
      )}

      <Modal
        title="Định biên ca theo phòng ban"
        open={capacityModalOpen}
        onCancel={() => setCapacityModalOpen(false)}
        footer={null}
      >
        <p className="text-xs text-slate-500 mb-4">
          Giới hạn áp dụng riêng cho từng phòng ban, ca và ngày. Giá trị 0 là không giới hạn.
        </p>
        <Select
          className="w-full mb-4"
          placeholder="Chọn phòng ban được phân ca"
          value={capacityDepartmentId}
          onChange={loadCapacities}
          options={departments.map((department) => ({ value: department.id, label: department.name }))}
        />
        {capacityDepartmentId && shifts.map((shift) => (
          <div key={shift.id} className="flex items-center justify-between gap-3 border-b border-slate-100 py-3">
            <div className="min-w-0">
              <div className="text-sm font-semibold text-slate-800" title={shift.shiftName}>{shift.shiftName}</div>
              <div className="text-xs text-slate-500">{shift.startTime}–{shift.endTime}</div>
            </div>
            <InputNumber
              min={0}
              value={capacityDraft[shift.id] ?? 0}
              onChange={(value) => setCapacityDraft((current) => ({ ...current, [shift.id]: value ?? 0 }))}
              aria-label={`Định biên ca ${shift.shiftName}`}
            />
            <button
              type="button"
              disabled={(capacityDraft[shift.id] ?? 0) === (capacities[shift.id] ?? 0)}
              onClick={() => saveCapacity(shift.id)}
              className="px-3 py-1.5 rounded-lg bg-indigo-600 text-white text-xs font-semibold disabled:opacity-40"
            >
              Lưu
            </button>
          </div>
        ))}
      </Modal>

      {/* Modal Xếp ca */}
      <Modal
        title="Phân Công Ca Làm Việc Cho Nhân Viên"
        open={modalOpen}
        onCancel={() => setModalOpen(false)}
        footer={null}
        destroyOnHidden
      >
        <Form form={form} layout="vertical" onFinish={handleSubmit} className="mt-4">
          <Form.Item
            name="userId"
            label="Chọn nhân viên"
            rules={[{ required: true, message: 'Vui lòng chọn nhân viên!' }]}
          >
            <Select
              showSearch
              placeholder="Tìm theo tên nhân viên"
              filterOption={(input, option) =>
                (option?.label ?? '').toLowerCase().includes(input.toLowerCase())
              }
              options={users.map((u) => ({
                value: u.id,
                label: u.fullName,
              }))}
            />
          </Form.Item>

          <div className="grid grid-cols-2 gap-4">
            <Form.Item
              name="scheduleDate"
              label="Ngày làm việc"
              rules={[{ required: true, message: 'Chọn ngày!' }]}
            >
              <DatePicker className="w-full" format="YYYY-MM-DD" />
            </Form.Item>

            <Form.Item
              name="shiftId"
              label="Ca phân công"
              rules={[{ required: true, message: 'Chọn ca!' }]}
            >
              <Select placeholder="Chọn ca">
                {shifts.map((s) => (
                  <Select.Option key={s.id} value={s.id}>
                    {s.shiftName} ({s.startTime}-{s.endTime})
                  </Select.Option>
                ))}
              </Select>
            </Form.Item>
          </div>

          <Form.Item name="note" label="Ghi chú">
            <Input placeholder="Ví dụ: Tăng cường trực ca đêm, trực thay nhân viên A..." />
          </Form.Item>

          <div className="flex justify-end gap-2 pt-2 border-t border-slate-100">
            <button
              type="button"
              onClick={() => setModalOpen(false)}
              className="px-4 py-2 border border-slate-300 rounded-lg text-xs font-semibold text-slate-600 hover:bg-slate-50"
            >
              Hủy
            </button>
            <button
              type="submit"
              disabled={submitting}
              className="px-4 py-2 bg-indigo-600 hover:bg-indigo-500 rounded-lg text-xs font-semibold text-white disabled:opacity-50"
            >
              {submitting ? 'Đang lưu...' : 'Xác nhận phân ca'}
            </button>
          </div>
        </Form>
      </Modal>

      {/* Modal Xếp ca Tuần Onboarding cho Nhân viên Mới */}
      <Modal
        title="Xếp Ca Trọn Gói Tuần Đầu Nhận Việc (Onboarding)"
        open={onboardingModalOpen}
        onCancel={() => setOnboardingModalOpen(false)}
        footer={null}
        destroyOnHidden
      >
        <p className="text-xs text-slate-500 mb-4">
          Trưởng phòng / Quản lý đơn vị chỉ định lịch làm việc cho tuần đầu tiên khi nhân sự mới tiếp nhận công việc.
        </p>
        <Form form={onboardingForm} layout="vertical" onFinish={handleOnboardingSubmit}>
          <Form.Item
            name="userId"
            label="Chọn nhân sự mới"
            rules={[{ required: true, message: 'Vui lòng chọn nhân viên!' }]}
          >
            <Select
              showSearch
              placeholder="Chọn nhân sự thực tập / thử việc"
              notFoundContent="Không có nhân sự thực tập hoặc thử việc trong phạm vi"
              filterOption={(input, option) =>
                (option?.label ?? '').toLowerCase().includes(input.toLowerCase())
              }
              options={users
                .filter((u) => u.employmentStatus === 'INTERN' || u.employmentStatus === 'PROBATION')
                .map((u) => ({
                  value: u.id,
                  label: `${u.fullName} — ${u.departmentName || u.department || 'Chưa gán phòng'} (${getEmploymentStatusLabel(u.employmentStatus)})`,
                }))}
            />
          </Form.Item>

          <div className="grid grid-cols-2 gap-4">
            <Form.Item
              name="startDay"
              label="Ngày bắt đầu nhận việc"
              rules={[{ required: true, message: 'Chọn ngày bắt đầu!' }]}
              initialValue={dayjs().startOf('week').add(1, 'day')}
            >
              <DatePicker className="w-full" format="YYYY-MM-DD" />
            </Form.Item>

            <Form.Item
              name="numberOfDays"
              label="Số ngày làm tuần đầu"
              initialValue={5}
              rules={[{ required: true }]}
            >
              <Select
                options={[
                  { value: 5, label: '5 ngày (Thứ 2 đến Thứ 6)' },
                  { value: 6, label: '6 ngày (Thứ 2 đến Thứ 7)' },
                  { value: 7, label: 'Trọn vẹn 7 ngày' },
                ]}
              />
            </Form.Item>
          </div>

          <Form.Item
            name="shiftId"
            label="Ca làm việc tuần đầu"
            rules={[{ required: true, message: 'Vui lòng chọn ca!' }]}
          >
            <Select placeholder="Chọn ca làm việc hướng dẫn">
              {shifts.map((s) => (
                <Select.Option key={s.id} value={s.id}>
                  {s.shiftName} ({s.startTime}-{s.endTime})
                </Select.Option>
              ))}
            </Select>
          </Form.Item>

          <Form.Item name="note" label="Ghi chú tuần Onboarding">
            <Input placeholder="Ví dụ: Tuần đầu đào tạo hội nhập văn hóa & quy trình..." />
          </Form.Item>

          <div className="flex justify-end gap-2 pt-2 border-t border-slate-100">
            <button
              type="button"
              onClick={() => setOnboardingModalOpen(false)}
              className="px-4 py-2 border border-slate-300 rounded-lg text-xs font-semibold text-slate-600 hover:bg-slate-50"
            >
              Hủy
            </button>
            <button
              type="submit"
              disabled={submitting}
              className="px-4 py-2 bg-emerald-600 hover:bg-emerald-500 rounded-lg text-xs font-semibold text-white disabled:opacity-50"
            >
              {submitting ? 'Đang lưu...' : 'Xác nhận xếp ca tuần đầu'}
            </button>
          </div>
        </Form>
      </Modal>
    </div>
  );
};

import React, { useState, useEffect, useCallback } from 'react';
import { scheduleApi } from '../../api/scheduleApi';
import { userApi } from '../../api/userApi';
import { shiftApi } from '../../api/shiftApi';
import { Calendar, Plus, Trash2, RefreshCw, UserCheck } from 'lucide-react';
import { Modal, Form, Select, DatePicker, Input, App, Popconfirm, Tooltip } from 'antd';
import dayjs from 'dayjs';

export const ManageSchedules = () => {
  const { message } = App.useApp();
  const [schedules, setSchedules] = useState([]);
  const [users, setUsers] = useState([]);
  const [shifts, setShifts] = useState([]);
  const [loading, setLoading] = useState(false);
  const [loadError, setLoadError] = useState('');

  // Date Range Filter (Default: đầu tuần đến cuối tuần)
  const [dateRange, setDateRange] = useState([
    dayjs().startOf('week'),
    dayjs().endOf('week').add(7, 'day'),
  ]);

  const [modalOpen, setModalOpen] = useState(false);
  const [onboardingModalOpen, setOnboardingModalOpen] = useState(false);
  const [submitting, setSubmitting] = useState(false);
  const [form] = Form.useForm();
  const [onboardingForm] = Form.useForm();

  const loadData = useCallback(async () => {
    setLoading(true);
    setLoadError('');
    try {
      const start = dateRange[0].format('YYYY-MM-DD');
      const end = dateRange[1].format('YYYY-MM-DD');
      const [schRes, uRes, shRes] = await Promise.all([
        scheduleApi.getSchedules(start, end),
        userApi.getAllUsers(),
        shiftApi.getAllShifts(),
      ]);
      setSchedules(schRes || []);
      setUsers(uRes || []);
      setShifts(shRes || []);
    } catch {
      setLoadError('Không thể tải lịch phân công ca. Vui lòng kiểm tra kết nối và thử lại.');
      message.error('Không thể tải lịch phân công ca!');
    } finally {
      setLoading(false);
    }
  }, [dateRange, message]);

  useEffect(() => {
    loadData();
  }, [loadData]);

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
      message.error(err.response?.data?.message || (typeof err.response?.data === 'string' ? err.response?.data : null) || 'Không thể lưu lịch phân công!');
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
      message.error(err.response?.data?.message || (typeof err.response?.data === 'string' ? err.response?.data : null) || 'Không thể lưu lịch tuần Onboarding!');
    } finally {
      setSubmitting(false);
    }
  };

  const handleDelete = async (id) => {
    try {
      await scheduleApi.deleteSchedule(id);
      message.success('Đã xóa phân công ca!');
      loadData();
    } catch (err) {
      message.error(err.response?.data?.message || (typeof err.response?.data === 'string' ? err.response?.data : null) || 'Thao tác thất bại!');
    }
  };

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
            Lịch phân công theo ngày sẽ được ưu tiên cao hơn ca mặc định của nhân viên.
          </p>
        </div>

        <div className="flex items-center gap-2 flex-wrap">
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
      </div>

      {/* Date Range Picker Bar */}
      <div className="bg-white p-4 rounded-xl border border-slate-200 shadow-xs flex flex-col sm:flex-row items-center justify-between gap-3">
        <div className="flex items-center gap-2 text-xs text-slate-600">
          <span>Xem lịch trong khoảng:</span>
          <DatePicker.RangePicker
            value={dateRange}
            onChange={(dates) => dates && setDateRange(dates)}
            format="YYYY-MM-DD"
            aria-label="Chọn khoảng ngày xem lịch phân ca"
          />
        </div>

        <div className="text-xs text-slate-500 font-medium">
          Tìm thấy <strong>{schedules.length}</strong> lượt phân ca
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
      <div className="bg-white rounded-2xl border border-slate-200 shadow-xs overflow-hidden">
        <div className="overflow-x-auto">
          <table className="w-full text-left text-xs">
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
              ) : schedules.length === 0 ? (
                <tr>
                  <td colSpan={5} className="py-8 text-center text-slate-400">
                    {loadError ? 'Không tải được lịch phân ca. Vui lòng thử lại.' : 'Chưa có lịch phân ca nào trong khoảng thời gian đã chọn.'}
                  </td>
                </tr>
              ) : (
                schedules.map((s) => (
                  <tr key={s.id} className="hover:bg-slate-50/80 transition">
                    <td className="py-3 px-2 sm:px-3 font-semibold text-slate-900 text-xs font-mono whitespace-nowrap">
                      {s.scheduleDate}
                    </td>
                    <td className="py-3 px-2 sm:px-3 min-w-0">
                      <div className="font-semibold text-slate-800 text-xs truncate max-w-[200px]" title={s.employeeName}>
                        {s.employeeName}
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
                      <Popconfirm
                        title="Hủy phân ca?"
                        description="Nhân viên sẽ quay về ca mặc định vào ngày này."
                        onConfirm={() => handleDelete(s.id)}
                        okText="Xóa"
                        cancelText="Hủy"
                      >
                        <Tooltip title="Hủy phân ca">
                          <button className="p-1 text-slate-400 hover:text-red-600 hover:bg-red-50 rounded transition">
                            <Trash2 size={13} />
                          </button>
                        </Tooltip>
                      </Popconfirm>
                    </td>
                  </tr>
                ))
              )}
            </tbody>
          </table>
        </div>
      </div>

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
              placeholder="Chọn nhân viên mới vào làm"
              filterOption={(input, option) =>
                (option?.label ?? '').toLowerCase().includes(input.toLowerCase())
              }
              options={users.map((u) => ({
                value: u.id,
                label: `${u.fullName} (${u.department || 'Chưa gán phòng'})`,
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

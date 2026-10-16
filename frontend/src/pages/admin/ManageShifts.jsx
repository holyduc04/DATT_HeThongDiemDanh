import React, { useState, useEffect, useCallback } from 'react';
import { shiftApi } from '../../api/shiftApi';
import { Clock, Plus, Edit2, Trash2, Moon, Sun, RefreshCw, AlertTriangle, Users } from 'lucide-react';
import { Modal, Form, Input, TimePicker, App, Popconfirm, InputNumber } from 'antd';
import dayjs from 'dayjs';
import { useAuth } from '../../context/AuthContext';

export const ManageShifts = () => {
  const { message } = App.useApp();
  const { hasPermission } = useAuth();
  const canManageShifts = hasPermission('shift:write');
  const [shifts, setShifts] = useState([]);
  const [loading, setLoading] = useState(false);
  const [loadError, setLoadError] = useState('');
  const [modalOpen, setModalOpen] = useState(false);
  const [editingShift, setEditingShift] = useState(null);
  const [submitting, setSubmitting] = useState(false);
  const [form] = Form.useForm();

  const loadShifts = useCallback(async () => {
    setLoading(true);
    setLoadError('');
    try {
      const res = await shiftApi.getAllShifts();
      setShifts(res || []);
    } catch (err) {
      setLoadError('Không thể tải danh sách ca làm việc. Vui lòng thử lại.');
      message.error('Không thể tải danh sách ca làm việc!');
    } finally {
      setLoading(false);
    }
  }, [message]);

  useEffect(() => {
    loadShifts();
  }, [loadShifts]);

  const handleCreateClick = () => {
    setEditingShift(null);
    form.resetFields();
    form.setFieldsValue({ maxSlots: 0 });
    setModalOpen(true);
  };

  const handleEditClick = (shift) => {
    setEditingShift(shift);
    form.setFieldsValue({
      shiftName: shift.shiftName,
      startTime: dayjs(`2000-01-01 ${shift.startTime}`),
      endTime: dayjs(`2000-01-01 ${shift.endTime}`),
      maxSlots: shift.maxSlots || 0,
    });
    setModalOpen(true);
  };

  const handleSubmit = async (values) => {
    setSubmitting(true);
    try {
      const payload = {
        shiftName: values.shiftName,
        startTime: values.startTime.format('HH:mm:ss'),
        endTime: values.endTime.format('HH:mm:ss'),
        maxSlots: values.maxSlots ? Number(values.maxSlots) : 0,
      };

      if (editingShift) {
        await shiftApi.updateShift(editingShift.id, payload);
        message.success('Cập nhật ca làm việc thành công!');
      } else {
        await shiftApi.createShift(payload);
        message.success('Tạo ca làm việc mới thành công!');
      }
      setModalOpen(false);
      loadShifts();
    } catch (err) {
      message.error(err.response?.data?.message || (typeof err.response?.data === 'string' ? err.response?.data : null) || 'Thao tác thất bại!');
    } finally {
      setSubmitting(false);
    }
  };

  const handleDelete = async (id) => {
    try {
      await shiftApi.deleteShift(id);
      message.success('Đã xóa ca làm việc!');
      loadShifts();
    } catch (err) {
      message.error(err.response?.data?.message || (typeof err.response?.data === 'string' ? err.response?.data : null) || 'Không thể xóa ca làm việc đang được sử dụng!');
    }
  };

  const isOvernight = (start, end) => {
    return end < start;
  };

  return (
    <div className="space-y-6 pb-12">
      {/* Header */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4 bg-white p-5 rounded-2xl border border-slate-200 shadow-xs">
        <div>
          <h2 className="text-xl font-bold text-slate-800 flex items-center gap-2">
            <Clock className="text-indigo-600" size={22} />
            <span>Quản Lý Ca Làm Việc</span>
          </h2>
          <p className="text-xs text-slate-500 mt-1">
            Thiết lập các khung giờ làm việc: ca hành chính, ca xoay, ca đêm xuyên ngày.
          </p>
        </div>

        {canManageShifts && (
          <button
            onClick={handleCreateClick}
            className="inline-flex items-center gap-2 px-4 py-2.5 bg-indigo-600 hover:bg-indigo-500 text-white rounded-xl text-xs font-semibold shadow-xs transition"
          >
            <Plus size={16} />
            <span>Thêm Ca Mới</span>
          </button>
        )}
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
            onClick={loadShifts}
            className="shrink-0 inline-flex items-center gap-1.5 px-3 py-1.5 bg-white border border-red-300 rounded-lg text-xs font-semibold text-red-700 hover:bg-red-100 transition"
          >
            <RefreshCw size={13} /> Thử lại
          </button>
        </div>
      )}

      {/* Shifts Grid */}
      <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-5">
        {loading && shifts.length === 0 ? (
          [0, 1, 2].map((i) => (
            <div key={i} className="bg-white p-5 rounded-2xl border border-slate-200 shadow-xs">
              <div className="flex items-center justify-center py-8 text-slate-400 text-xs gap-2">
                <RefreshCw size={14} className="animate-spin" /> Đang tải ca làm việc...
              </div>
            </div>
          ))
        ) : shifts.length === 0 ? (
          <div className="md:col-span-2 lg:col-span-3 bg-white p-10 rounded-2xl border border-slate-200 shadow-xs text-center text-slate-400 text-xs">
            Chưa có ca làm việc nào. Bấm "Thêm Ca Mới" để tạo ca đầu tiên.
          </div>
        ) : (
          shifts.map((s) => {
            const overnight = isOvernight(s.startTime, s.endTime);
            return (
              <div
                key={s.id}
                className="bg-white p-5 rounded-2xl border border-slate-200 shadow-xs hover:shadow-md transition flex flex-col justify-between"
              >
                <div>
                  <div className="flex items-center justify-end mb-3">
                    {overnight ? (
                      <span className="inline-flex items-center gap-1 px-2.5 py-0.5 rounded-full text-xs font-semibold bg-indigo-50 text-indigo-700 border border-indigo-200">
                        <Moon size={12} /> Ca đêm (qua ngày)
                      </span>
                    ) : (
                      <span className="inline-flex items-center gap-1 px-2.5 py-0.5 rounded-full text-xs font-semibold bg-amber-50 text-amber-700 border border-amber-200">
                        <Sun size={12} /> Ca ngày
                      </span>
                    )}
                  </div>

                  <h3 className="text-base font-bold text-slate-800 mb-2">{s.shiftName}</h3>

                  <div className="p-3 bg-slate-50 rounded-xl border border-slate-100 flex items-center justify-between text-xs mb-3">
                    <div>
                      <div className="text-[10px] text-slate-400 uppercase font-medium">Bắt đầu</div>
                      <div className="font-bold text-slate-800 text-sm font-mono">{s.startTime}</div>
                    </div>
                    <div className="text-slate-300" aria-hidden="true">→</div>
                    <div>
                      <div className="text-[10px] text-slate-400 uppercase font-medium">Kết thúc</div>
                      <div className="font-bold text-slate-800 text-sm font-mono">{s.endTime}</div>
                    </div>
                  </div>

                  <div className="flex items-center justify-between px-3 py-2 bg-slate-50/70 rounded-xl text-xs mb-4">
                    <span className="text-slate-500 flex items-center gap-1.5">
                      <Users size={14} className="text-slate-400" /> Định biên ca:
                    </span>
                    <span className="font-semibold text-slate-700">
                      {s.maxSlots && s.maxSlots > 0 ? `${s.maxSlots} người` : 'Không giới hạn'}
                    </span>
                  </div>
                </div>

                <div className="pt-3 border-t border-slate-100 flex justify-end gap-2 items-center">
                  {canManageShifts ? (
                    <>
                      <button
                        onClick={() => handleEditClick(s)}
                        aria-label={`Sửa ca làm việc ${s.shiftName || ''}`}
                        className="inline-flex items-center gap-1 px-3 py-1.5 text-slate-600 hover:text-indigo-600 hover:bg-indigo-50 rounded-lg text-xs font-semibold transition"
                      >
                        <Edit2 size={14} /> Sửa
                      </button>
                      <Popconfirm
                        title="Xóa ca làm việc?"
                        description="Bạn có chắc chắn muốn xóa ca này khỏi hệ thống?"
                        onConfirm={() => handleDelete(s.id)}
                        okText="Xóa"
                        cancelText="Hủy"
                        okButtonProps={{ danger: true }}
                      >
                        <button
                          aria-label={`Xóa ca làm việc ${s.shiftName || ''}`}
                          className="inline-flex items-center gap-1 px-3 py-1.5 text-slate-400 hover:text-red-600 hover:bg-red-50 rounded-lg text-xs font-semibold transition"
                        >
                          <Trash2 size={14} /> Xóa
                        </button>
                      </Popconfirm>
                    </>
                  ) : (
                    <span className="text-[11px] text-slate-400 italic">Chỉ xem</span>
                  )}
                </div>
              </div>
            );
          })
        )}
      </div>

      {/* Modal Add/Edit Shift */}
      <Modal
        title={editingShift ? 'Chỉnh Sửa Ca Làm Việc' : 'Tạo Ca Làm Việc Mới'}
        open={modalOpen}
        onCancel={() => setModalOpen(false)}
        footer={null}
        destroyOnHidden
      >
        <Form form={form} layout="vertical" onFinish={handleSubmit} className="mt-4">
          <Form.Item
            name="shiftName"
            label="Tên ca làm việc"
            rules={[{ required: true, message: 'Vui lòng nhập tên ca!' }]}
          >
            <Input placeholder="Ví dụ: Ca Sáng, Ca Chiều, Ca Đêm..." />
          </Form.Item>

          <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
            <Form.Item
              name="startTime"
              label="Giờ bắt đầu"
              rules={[{ required: true, message: 'Chọn giờ bắt đầu!' }]}
            >
              <TimePicker className="w-full" format="HH:mm:ss" />
            </Form.Item>

            <Form.Item
              name="endTime"
              label="Giờ kết thúc"
              rules={[{ required: true, message: 'Chọn giờ kết thúc!' }]}
            >
              <TimePicker className="w-full" format="HH:mm:ss" />
            </Form.Item>
          </div>

          <Form.Item
            name="maxSlots"
            label="Định biên nhân sự (Số người tối đa trong ca)"
            extra="Nhập 0 nếu không giới hạn số lượng người được đăng ký ca này."
          >
            <InputNumber min={0} max={10000} className="w-full" placeholder="0 = Không giới hạn" />
          </Form.Item>

          <div className="p-3 bg-indigo-50/60 rounded-xl border border-indigo-100 text-xs text-indigo-800 mb-4">
            Nếu giờ kết thúc nhỏ hơn giờ bắt đầu (ví dụ: 22:00:00 → 06:00:00), hệ thống sẽ tự động nhận diện là <strong>Ca Đêm Xuyên Ngày</strong>.
          </div>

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
              {submitting ? 'Đang lưu...' : 'Lưu ca làm việc'}
            </button>
          </div>
        </Form>
      </Modal>
    </div>
  );
};

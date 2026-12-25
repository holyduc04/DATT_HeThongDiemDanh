import React, { useState, useEffect, useCallback } from 'react';
import { Link } from 'react-router-dom';
import { useAuth } from '../../context/AuthContext';
import { attendanceApi } from '../../api/attendanceApi';
import { getErrorMessage } from '../../api/axiosClient';
import { reportApi } from '../../api/reportApi';
import { scheduleApi } from '../../api/scheduleApi';
import { FaceCamera } from '../../components/camera/FaceCamera';
import { createAttendanceContext } from '../../patterns/attendance';
import {
  Clock,
  CalendarCheck,
  CalendarX,
  History,
  Sparkles,
  CheckCircle,
  AlertCircle,
  Laptop,
  Calendar,
} from 'lucide-react';
import { Modal, Form, Input, Select, App } from 'antd';
import { getAttendanceStatusLabel } from '../../utils/displayLabels';

export const EmployeeDashboard = () => {
  const { message, modal } = App.useApp();
  const { user, permissions, hasPermission } = useAuth();
  const [statusData, setStatusData] = useState(null);
  const [stats, setStats] = useState(null);
  const [history, setHistory] = useState([]);
  const [todayShifts, setTodayShifts] = useState([]);
  const [selectedShiftId, setSelectedShiftId] = useState(null);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState('');
  const [attendanceContext, setAttendanceContext] = useState(null);
  const [, setTick] = useState(0);

  // Đồng hồ số thời gian thực (Real-time Clock)
  const [currentTime, setCurrentTime] = useState(new Date());
  useEffect(() => {
    const timer = setInterval(() => setCurrentTime(new Date()), 1000);
    return () => clearInterval(timer);
  }, []);

  // State Modal Remote Check-in / Check-out
  const [remoteModalOpen, setRemoteModalOpen] = useState(false);
  const [remoteSubmitting, setRemoteSubmitting] = useState(false);
  const [remoteForm] = Form.useForm();
  const [remoteCheckoutModalOpen, setRemoteCheckoutModalOpen] = useState(false);
  const [remoteCheckoutSubmitting, setRemoteCheckoutSubmitting] = useState(false);
  const [remoteCheckoutForm] = Form.useForm();

  const loadData = useCallback(async () => {
    setLoading(true);
    setLoadError('');
    try {
      const [statusRes, statsRes, histRes] = await Promise.all([
        attendanceApi.checkStatus(),
        reportApi.getMyStats(),
        permissions.includes('attendance:read_own') ? reportApi.getPersonalHistory() : Promise.resolve([]),
      ]);
      setStatusData(statusRes);
      setStats(statsRes);
      setHistory(histRes || []);
      if (hasPermission('schedule:read_own')) {
        const date = new Date().toLocaleDateString('en-CA');
        const calendar = await scheduleApi.getMyCalendar(date, date);
        const todayEntry = Array.isArray(calendar) ? calendar.find((item) => item.date === date) : null;
        const mine = todayEntry && Array.isArray(todayEntry.shifts)
          ? todayEntry.shifts
              .filter((s) => (!todayEntry.isDayOff || s.isOvertime) && !s.isDefaultShift && !s.isDefault)
              .map((s) => ({
                shiftId: s.shiftId ?? s.id,
                shiftName: s.shiftName,
                startTime: s.startTime,
                endTime: s.endTime,
                isDefault: Boolean(s.isDefault),
                isOvertime: Boolean(s.isOvertime),
              }))
          : [];
        setTodayShifts(mine);
        setSelectedShiftId((current) => {
          if (statusRes?.recommendedShiftId && mine.some((item) => item.shiftId === statusRes.recommendedShiftId)) {
            return statusRes.recommendedShiftId;
          }
          if (mine.some((item) => item.shiftId === current)) {
            return current;
          }
          return mine.length === 1 ? mine[0].shiftId : null;
        });
      }


      // Khởi tạo State Pattern context điều phối hành vi tự động (Không dùng if-else)
      const context = createAttendanceContext(statusRes, () => {
        setTick((prev) => prev + 1);
      });
      setAttendanceContext(context);
    } catch {
      setLoadError('Không thể tải dữ liệu chấm công. Vui lòng kiểm tra kết nối và thử lại.');
    } finally {
      setLoading(false);
    }
  }, [permissions, hasPermission, user?.id]);

  useEffect(() => {
    loadData();
  }, [loadData]);

  const handleRemoteSubmit = async (values) => {
    if (!selectedShiftId) {
      message.error('Vui lòng chọn ca được phân công trước khi chấm công từ xa.');
      return;
    }
    setRemoteSubmitting(true);
    try {
      const reason = [values.address, values.note].filter(Boolean).join(' — ');
      await attendanceApi.remoteCheckIn({
        address: values.address,
        note: values.note,
        reason,
        shiftId: selectedShiftId,
      });
      message.success('Ghi nhận điểm danh làm từ xa thành công!');
      setRemoteModalOpen(false);
      remoteForm.resetFields();
      loadData();
    } catch (err) {
      message.error(getErrorMessage(err, 'Không thể gửi yêu cầu chấm công từ xa.'));
    } finally {
      setRemoteSubmitting(false);
    }
  };

  const handleDirectRemoteCheckOut = () => {
    modal.confirm({
      title: 'Xác nhận Check-out cuối ca từ xa',
      content: 'Hệ thống sẽ ghi nhận thời điểm hiện tại làm giờ ra ca của bạn.',
      okText: 'Xác nhận Check-out',
      cancelText: 'Hủy',
      async onOk() {
        try {
          await attendanceApi.remoteCheckOut({});
          message.success('Đã ghi nhận giờ Check-out từ xa!');
          loadData();
        } catch (err) {
          message.error(getErrorMessage(err, 'Không thể Check-out từ xa.'));
        }
      },
    });
  };

  const handleRemoteCheckOutSubmit = async (values) => {
    setRemoteCheckoutSubmitting(true);
    try {
      const reason = [values.address, values.note].filter(Boolean).join(' — ');
      await attendanceApi.remoteCheckOut({ reason });
      message.success('Đã gửi yêu cầu Check-out từ xa. Vui lòng chờ Quản lý duyệt!');
      setRemoteCheckoutModalOpen(false);
      remoteCheckoutForm.resetFields();
      loadData();
    } catch (err) {
      message.error(getErrorMessage(err, 'Không thể gửi yêu cầu Check-out từ xa.'));
    } finally {
      setRemoteCheckoutSubmitting(false);
    }
  };

  const handleCancelRemoteRequest = (item) => {
    modal.confirm({
      title: 'Thu hồi yêu cầu chấm công từ xa',
      content: `Bạn có chắc muốn thu hồi yêu cầu làm từ xa ngày ${item.date} không?`,
      okText: 'Thu hồi',
      okType: 'danger',
      cancelText: 'Đóng',
      async onOk() {
        try {
          await attendanceApi.cancelRemoteCheckIn(item.id);
          message.success('Đã thu hồi yêu cầu chấm công từ xa.');
          loadData();
        } catch (err) {
          message.error(getErrorMessage(err, 'Không thể thu hồi yêu cầu chấm công từ xa.'));
        }
      },
    });
  };

  const getStatusBadge = (status) => {
    if (!status) return null;
    return <span className="inline-flex items-center rounded-full bg-slate-100 px-2 py-0.5 text-[10px] font-medium text-slate-700">{getAttendanceStatusLabel(status)}</span>;
  };

  const stateBadge = attendanceContext ? attendanceContext.getBadgeInfo() : null;

  return (
    <div className="space-y-6 pb-12">
      {/* Real-time Clock & Live Shift Context Banner */}
      <div className="bg-gradient-to-r from-slate-900 via-slate-800 to-indigo-950 rounded-2xl p-6 text-white shadow-lg relative overflow-hidden">
        <div className="relative z-10 flex flex-col md:flex-row md:items-center justify-between gap-6">
          <div>
            <div className="flex items-center gap-2 text-xs font-semibold uppercase tracking-wider text-indigo-300 mb-1">
              <Sparkles size={14} /> Chào ngày mới,
            </div>
            <h2 className="text-xl sm:text-2xl font-extrabold text-white">
              {user?.fullName || 'Nhân viên'}
            </h2>
            <div className="mt-1.5 text-xs text-slate-300 flex flex-wrap items-center gap-x-4 gap-y-1">
              <span>Phòng ban: <strong className="text-white">{statusData?.department || 'Chung'}</strong></span>
              <span>•</span>
              <span className="flex items-center gap-1.5">
                <Calendar size={13} className="text-indigo-400" />
                <span>{currentTime.toLocaleDateString('vi-VN', { weekday: 'long', day: '2-digit', month: '2-digit', year: 'numeric' })}</span>
              </span>
            </div>
          </div>

          {/* Real-time Clock & Status Badge */}
          <div className="flex flex-col sm:flex-row sm:items-center gap-4 border-t md:border-t-0 md:border-l border-slate-700/80 pt-4 md:pt-0 md:pl-6">
            <div className="text-left md:text-right">
              <div className="text-2xl sm:text-3xl font-mono font-bold tracking-wider text-white">
                {currentTime.toLocaleTimeString('vi-VN', { hour: '2-digit', minute: '2-digit', second: '2-digit' })}
              </div>
              <div className="mt-1">
                {stateBadge && (
                  <span className={`inline-block px-2.5 py-0.5 rounded-full text-[11px] font-semibold border ${stateBadge.colorClass}`}>
                    {stateBadge.label}
                  </span>
                )}
              </div>
            </div>

            {/* Nút Chấm công từ xa - Chỉ hiển thị khi State cho phép */}
            {attendanceContext?.canSubmitRemote() && todayShifts.length > 0 && (
              <button
                onClick={() => setRemoteModalOpen(true)}
                className="inline-flex items-center justify-center gap-2 px-3.5 py-2.5 bg-indigo-600 hover:bg-indigo-500 text-white rounded-xl text-xs font-semibold shadow-sm transition"
              >
                <Laptop size={15} />
                <span>Chấm công từ xa</span>
              </button>
            )}
          </div>
        </div>
      </div>

      {/* KPI Stats Grid */}
      {loadError && (
        <div
          role="alert"
          className="flex flex-col sm:flex-row sm:items-center justify-between gap-3 p-4 bg-red-50 rounded-xl border border-red-200"
        >
          <div className="flex items-start gap-2.5 text-red-800 text-xs">
            <AlertCircle size={16} className="text-red-500 shrink-0 mt-0.5" />
            <span>{loadError}</span>
          </div>
          <button
            onClick={loadData}
            className="shrink-0 inline-flex items-center gap-1.5 px-3 py-1.5 bg-white border border-red-300 rounded-lg text-xs font-semibold text-red-700 hover:bg-red-100 transition"
          >
            Thử lại
          </button>
        </div>
      )}
      <div className="grid grid-cols-1 sm:grid-cols-3 gap-4">
        <div className="bg-white p-4 rounded-xl border border-slate-200 shadow-xs flex items-center gap-4">
          <div className="w-12 h-12 rounded-xl bg-emerald-50 text-emerald-600 flex items-center justify-center font-bold">
            <CalendarCheck size={24} />
          </div>
          <div>
            <div className="text-xs text-slate-500 font-medium">Số ngày công tháng này</div>
            <div className="text-2xl font-bold text-slate-800">
              {loading && !stats ? '—' : <>{stats?.workingDays ?? 0} <span className="text-xs font-normal text-slate-400">ngày</span></>}
            </div>
          </div>
        </div>

        <div className="bg-white p-4 rounded-xl border border-slate-200 shadow-xs flex items-center gap-4">
          <div className="w-12 h-12 rounded-xl bg-blue-50 text-blue-600 flex items-center justify-center font-bold">
            <Clock size={24} />
          </div>
          <div>
            <div className="text-xs text-slate-500 font-medium">Phép năm còn lại</div>
            <div className="text-2xl font-bold text-slate-800">
              {loading && !stats ? '—' : <>{stats?.leaveBalance ?? 0} <span className="text-xs font-normal text-slate-400">ngày</span></>}
            </div>
          </div>
        </div>

        <div className="bg-white p-4 rounded-xl border border-slate-200 shadow-xs flex items-center gap-4">
          <div className="w-12 h-12 rounded-xl bg-purple-50 text-purple-600 flex items-center justify-center font-bold">
            <CalendarX size={24} />
          </div>
          <div>
            <div className="text-xs text-slate-500 font-medium">Đã nghỉ phép trong tháng</div>
            <div className="text-2xl font-bold text-slate-800">
              {loading && !stats ? '—' : <>{stats?.leavesTaken ?? 0} <span className="text-xs font-normal text-slate-400">ngày</span></>}
            </div>
          </div>
        </div>
      </div>

      {/* Attendance Hero Section & Today Details (Điều phối bởi State Pattern) */}
      <div className="grid grid-cols-1 lg:grid-cols-12 gap-6">
        {/* Cột Trọng Tâm Hero - Ủy quyền trực tiếp cho State Pattern (Không if-else) */}
        <div className="lg:col-span-7 space-y-4">
          {attendanceContext?.canCheckIn() && (
            <div className="rounded-xl border border-slate-200 bg-white p-4">
              <label className="mb-2 block text-sm font-semibold text-slate-700">Ca làm việc hôm nay</label>
              <Select
                className="w-full"
                placeholder="Chọn ca cần chấm công"
                value={selectedShiftId}
                onChange={setSelectedShiftId}
                options={todayShifts.map((item) => {
                  const timeRange = item.startTime && item.endTime ? `${item.startTime} – ${item.endTime}` : '';
                  const tag = item.isOvertime ? ' — Tăng ca' : '';
                  return {
                    value: item.shiftId,
                    label: timeRange ? `${item.shiftName}${tag} (${timeRange})` : `${item.shiftName}${tag}`,
                  };
                })}
              />
              {todayShifts.length === 0 && <p className="mt-2 text-sm text-amber-700">Bạn chưa được phân ca hôm nay. Vui lòng liên hệ quản lý hoặc nhân sự.</p>}
            </div>
          )}
          {attendanceContext ? (
            attendanceContext.renderHero({
              FaceCameraComponent: FaceCamera,
              onSuccess: loadData,
              onRefresh: loadData,
              onRemoteClick: () => setRemoteModalOpen(true),
              onRemoteCheckOut: handleDirectRemoteCheckOut,
              onRemoteCheckOutModal: () => setRemoteCheckoutModalOpen(true),
              onCancelRemote: handleCancelRemoteRequest,
              selectedShiftId,
            })
          ) : (
            <div className="bg-white rounded-2xl border border-slate-200 p-8 text-center text-slate-400">
              Đang khởi tạo trạng thái điểm danh...
            </div>
          )}
        </div>

        {/* Today Status Column */}
        <div className="lg:col-span-5 space-y-4">
          <div className="bg-white rounded-2xl border border-slate-200 shadow-xs p-5">
            <h3 className="text-base font-bold text-slate-800 mb-4 pb-2 border-b border-slate-100 flex items-center gap-2">
              <Clock className="text-indigo-600" size={18} />
              <span>Trạng thái hôm nay</span>
            </h3>

            <div className="space-y-4">
              <div className="flex items-center justify-between p-3 bg-slate-50 rounded-xl border border-slate-100">
                <div className="text-xs text-slate-500">Trạng thái hiện tại:</div>
                <div>
                  {statusData?.status === 'NONE' ? (
                    statusData?.outsideShiftWindow ? (
                      getStatusBadge('OUT_TIME')
                    ) : (
                      <span className="inline-flex items-center rounded-full bg-slate-100 px-2 py-0.5 text-[10px] font-medium text-slate-700">
                        Chưa vào ca
                      </span>
                    )
                  ) : (
                    getStatusBadge(statusData?.status)
                  )}
                </div>
              </div>

              <div className="grid grid-cols-2 gap-3">
                <div className="p-3 bg-slate-50 rounded-xl border border-slate-100 text-center">
                  <div className="text-[11px] text-slate-400 font-medium mb-1">Check-in Vào Ca</div>
                  <div className="text-sm font-bold text-slate-800">
                    {statusData?.checkedIn && statusData?.status === 'OUT_TIME' ? (
                      <span className="text-amber-600 flex items-center justify-center gap-1">
                        <AlertCircle size={15} /> Chấm ngoài giờ
                      </span>
                    ) : statusData?.checkedIn ? (
                      <span className="text-emerald-600 flex items-center justify-center gap-1">
                        <CheckCircle size={15} /> Đã vào ca
                      </span>
                    ) : statusData?.outsideShiftWindow ? (
                      <span className="text-slate-500">Ngoài giờ ca</span>
                    ) : (
                      <span className="text-slate-400">Chưa check-in</span>
                    )}
                  </div>
                </div>

                <div className="p-3 bg-slate-50 rounded-xl border border-slate-100 text-center">
                  <div className="text-[11px] text-slate-400 font-medium mb-1">Check-out Tan Ca</div>
                  <div className="text-sm font-bold text-slate-800">
                    {statusData?.checkedOut ? (
                      <span className="text-indigo-600 flex items-center justify-center gap-1">
                        <CheckCircle size={15} /> {statusData?.status === 'OUT_TIME' ? 'Đã kết thúc' : 'Đã tan ca'}
                      </span>
                    ) : statusData?.checkedIn && statusData?.status === 'OUT_TIME' ? (
                      <span className="text-slate-500">Chưa kết thúc</span>
                    ) : statusData?.outsideShiftWindow ? (
                      <span className="text-slate-400">Ngoài giờ ca</span>
                    ) : (
                      <span className="text-slate-400">Chưa check-out</span>
                    )}
                  </div>
                </div>
              </div>

              <div className="p-3.5 bg-amber-50 rounded-xl border border-amber-200 text-amber-900 text-xs space-y-1">
                <div className="font-bold flex items-center gap-1">
                  <AlertCircle size={14} className="text-amber-600" />
                  <span>Quy định chấm công</span>
                </div>
                <ul className="list-disc pl-4 space-y-0.5 text-[11px] text-amber-800">
                  <li>Vui lòng đứng thẳng, đủ ánh sáng và không đeo khẩu trang.</li>
                  <li>Mỗi ca làm việc cần hoàn thành cả Check-in và Check-out.</li>
                  <li>Nếu quên check-out, hệ thống sẽ tự động chốt vào 23:00.</li>
                </ul>
              </div>
            </div>
          </div>

          {/* Mini History */}
          <div className="bg-white rounded-2xl border border-slate-200 shadow-xs p-5">
            <h3 className="text-sm font-bold text-slate-800 mb-3 flex items-center gap-2">
              <History className="text-slate-600" size={16} />
              <span>Gần đây</span>
              {hasPermission('attendance:read_own') && <Link to="/employee/history" className="ml-auto text-xs font-semibold text-indigo-600 hover:underline">Xem tất cả</Link>}
            </h3>

            <div className="divide-y divide-slate-100 max-h-64 overflow-y-auto">
              {loading && history.length === 0 ? (
                <div className="text-xs text-slate-400 py-4 text-center">Đang tải lịch sử chấm công...</div>
              ) : history.length === 0 ? (
                <div className="text-xs text-slate-400 py-4 text-center">
                  {loadError ? 'Không tải được lịch sử. Vui lòng thử lại.' : 'Chưa có dữ liệu chấm công'}
                </div>
              ) : (
                history.slice(0, 5).map((item) => (
                  <div key={item.id} className="py-2.5 flex items-center justify-between text-xs">
                    <div>
                      <div className="font-semibold text-slate-800">{item.date}</div>
                      <div className="text-[11px] text-slate-400">
                        {item.checkInTime || '--:--'} → {item.checkOutTime || '--:--'}
                      </div>
                    </div>
                    <div className="flex items-center gap-2">
                      {getStatusBadge(item.status)}
                      {(item.status === 'PENDING_REMOTE' || item.status === 'PENDING_REMOTE_CHECKOUT') && hasPermission('attendance:checkin') && (
                        <button
                          type="button"
                          onClick={() => handleCancelRemoteRequest(item)}
                          className="rounded-md border border-rose-300 px-1.5 py-0.5 text-[10px] font-medium text-rose-700 hover:bg-rose-50"
                        >
                          Thu hồi
                        </button>
                      )}
                    </div>
                  </div>
                ))
              )}
            </div>
          </div>
        </div>
      </div>

      {/* Modal Remote Check-in */}
      <Modal
        title="Đăng ký điểm danh làm từ xa"
        open={remoteModalOpen}
        onCancel={() => setRemoteModalOpen(false)}
        footer={null}
        destroyOnHidden
      >
        <Form form={remoteForm} layout="vertical" onFinish={handleRemoteSubmit} className="mt-4">
          <Form.Item
            name="address"
            label="Địa điểm làm việc hiện tại"
            rules={[{ required: true, message: 'Vui lòng nhập địa chỉ làm việc!' }]}
          >
            <Input placeholder="Ví dụ: Nhà riêng, Số 123 Cầu Giấy, Hà Nội" />
          </Form.Item>

          <Form.Item name="note" label="Ghi chú công việc">
            <Input.TextArea rows={3} placeholder="Mô tả tóm tắt nội dung công việc làm từ xa..." />
          </Form.Item>

          <div className="flex justify-end gap-2 pt-2">
            <button
              type="button"
              onClick={() => setRemoteModalOpen(false)}
              className="px-4 py-2 border border-slate-300 rounded-lg text-xs font-semibold text-slate-600 hover:bg-slate-50"
            >
              Hủy
            </button>
            <button
              type="submit"
              disabled={remoteSubmitting}
              className="px-4 py-2 bg-indigo-600 hover:bg-indigo-500 rounded-lg text-xs font-semibold text-white disabled:opacity-50"
            >
              {remoteSubmitting ? 'Đang gửi...' : 'Xác nhận Điểm danh'}
            </button>
          </div>
        </Form>
      </Modal>

      {/* Modal Remote Check-out khi đang trong ca VP */}
      <Modal
        title="Gửi yêu cầu Check-out từ xa"
        open={remoteCheckoutModalOpen}
        onCancel={() => setRemoteCheckoutModalOpen(false)}
        footer={null}
        destroyOnHidden
      >
        <Form form={remoteCheckoutForm} layout="vertical" onFinish={handleRemoteCheckOutSubmit} className="mt-4">
          <Form.Item
            name="address"
            label="Địa điểm ra ca hiện tại"
            rules={[{ required: true, message: 'Vui lòng nhập địa điểm ra ca!' }]}
          >
            <Input placeholder="Ví dụ: Văn phòng khách hàng, Quận 1" />
          </Form.Item>

          <Form.Item
            name="note"
            label="Lý do Check-out từ xa"
            rules={[{ required: true, message: 'Vui lòng nêu rõ lý do Check-out từ xa!' }]}
          >
            <Input.TextArea rows={3} maxLength={300} showCount placeholder="Ví dụ: Đi gặp khách hàng chiều, kết thúc công việc ngoài văn phòng..." />
          </Form.Item>

          <div className="flex justify-end gap-2 pt-2">
            <button
              type="button"
              onClick={() => setRemoteCheckoutModalOpen(false)}
              className="px-4 py-2 border border-slate-300 rounded-lg text-xs font-semibold text-slate-600 hover:bg-slate-50"
            >
              Hủy
            </button>
            <button
              type="submit"
              disabled={remoteCheckoutSubmitting}
              className="px-4 py-2 bg-indigo-600 hover:bg-indigo-500 rounded-lg text-xs font-semibold text-white disabled:opacity-50"
            >
              {remoteCheckoutSubmitting ? 'Đang gửi...' : 'Gửi Check-out từ xa'}
            </button>
          </div>
        </Form>
      </Modal>
    </div>
  );
};

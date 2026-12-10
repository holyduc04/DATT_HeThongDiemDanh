import React, { useCallback, useEffect, useMemo, useState } from 'react';
import { Alert, App, Button, Card, DatePicker, Empty, Form, Input, Select, Spin, TimePicker } from 'antd';
import { FileClock, Plus, RefreshCw } from 'lucide-react';
import dayjs from 'dayjs';
import { lateRequestApi } from '../../api/lateRequestApi';
import { getErrorMessage } from '../../api/axiosClient';
import { reportApi } from '../../api/reportApi';
import { scheduleApi } from '../../api/scheduleApi';
import { shiftApi } from '../../api/shiftApi';
import { useAuth } from '../../context/AuthContext';
import { getLateRequestStatusLabel, getPayrollAdjustmentSourceLabel, getRequestKindLabel } from '../../utils/displayLabels';

const REQUEST_TYPES = [
  { value: 'LEAVE', label: getRequestKindLabel('LEAVE') },
  { value: 'OVERTIME', label: getRequestKindLabel('OVERTIME') },
  { value: 'ATTENDANCE_CORRECTION', label: getPayrollAdjustmentSourceLabel('ATTENDANCE_CORRECTION') },
];

const requestTypeLabel = (item) => item.sourceKind === 'ATTENDANCE_CORRECTION'
  ? getPayrollAdjustmentSourceLabel(item.sourceKind)
  : getRequestKindLabel(item.requestKind);

const formatDate = (value, pattern = 'DD/MM/YYYY') => {
  const parsed = dayjs(value);
  return value && parsed.isValid() ? parsed.format(pattern) : 'Chưa xác định';
};

const formatTime = (value) => {
  if (!value) return '';
  if (typeof value === 'string') return value.slice(0, 5);
  if (Number.isInteger(value.hour) && Number.isInteger(value.minute)) {
    return `${String(value.hour).padStart(2, '0')}:${String(value.minute).padStart(2, '0')}`;
  }
  return '';
};

const timeValue = (value) => {
  const [hour, minute] = String(value).split(':').map(Number);
  return Number.isInteger(hour) && Number.isInteger(minute)
    ? dayjs().hour(hour).minute(minute).second(0).millisecond(0)
    : undefined;
};

const buildPayload = (values) => {
  const reason = values.reason.trim();
  if (values.requestType === 'ATTENDANCE_CORRECTION') {
    const correctionDate = dayjs(values.attendanceDate).format('YYYY-MM-DD');
    return {
      sourceKind: 'ATTENDANCE_CORRECTION',
      startDate: correctionDate,
      endDate: correctionDate,
      attendanceId: values.attendanceId,
      reason,
    };
  }
  const startDate = values.dateRange[0].format('YYYY-MM-DD');
  const endDate = values.dateRange[1].format('YYYY-MM-DD');
  const payload = { sourceKind: 'LEAVE', requestKind: values.requestType, startDate, endDate, reason };
  if (values.requestType === 'OVERTIME') {
    payload.otShiftId = values.otShiftId;
    payload.otStartAt = `${startDate}T${values.otStartTime.format('HH:mm:ss')}`;
    payload.otEndAt = `${endDate}T${values.otEndTime.format('HH:mm:ss')}`;
  }
  return payload;
};

export const EmployeeLateRequests = () => {
  const { message } = App.useApp();
  const { user, hasPermission } = useAuth();
  const [form] = Form.useForm();
  const selectedType = Form.useWatch('requestType', form);
  const selectedDateRange = Form.useWatch('dateRange', form);
  const [requests, setRequests] = useState([]);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState(false);
  const [showForm, setShowForm] = useState(false);
  const [submitting, setSubmitting] = useState(false);
  const [attendanceOptions, setAttendanceOptions] = useState([]);
  const [attendanceLoading, setAttendanceLoading] = useState(false);
  const [shiftOptions, setShiftOptions] = useState([]);
  const [shiftLoading, setShiftLoading] = useState(false);
  const requestTypes = useMemo(() => REQUEST_TYPES.filter((item) => item.value === 'ATTENDANCE_CORRECTION'
    ? hasPermission('correction:submit')
    : hasPermission('leave:submit') || hasPermission('leave:submit_own')), [hasPermission]);

  useEffect(() => {
    if (requestTypes.length && !requestTypes.some((item) => item.value === selectedType)) {
      form.setFieldValue('requestType', requestTypes[0].value);
    }
  }, [form, requestTypes, selectedType]);

  const toggleForm = () => {
    if (showForm) {
      form.resetFields();
      setShowForm(false);
      return;
    }
    if (!requestTypes.length) {
      message.warning('Tài khoản chưa có quyền gửi loại đơn phát sinh nào.');
      return;
    }
    form.resetFields();
    form.setFieldValue('requestType', requestTypes[0].value);
    setShowForm(true);
  };

  const loadRequests = useCallback(async () => {
    setLoading(true);
    setLoadError(false);
    try {
      const data = await lateRequestApi.getMyRequests();
      setRequests(Array.isArray(data) ? data : []);
    } catch {
      setRequests([]);
      setLoadError(true);
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => { loadRequests(); }, [loadRequests]);

  useEffect(() => {
    form.setFieldsValue({ attendanceId: undefined, attendanceDate: undefined });
    if (!showForm || selectedType !== 'ATTENDANCE_CORRECTION') {
      setAttendanceOptions([]);
      return;
    }
    let active = true;
    setAttendanceLoading(true);
    reportApi.getPersonalHistory()
      .then((rows) => {
        if (!active) return;
        setAttendanceOptions((Array.isArray(rows) ? rows : rows?.records || [])
          .filter((item) => item?.id && item?.date)
          .map((item) => ({
            value: item.id,
            attendanceDate: item.date,
            label: `${formatDate(item.date)} · Vào ${formatDate(item.checkInTime, 'HH:mm')} · Ra ${item.checkOutTime ? formatDate(item.checkOutTime, 'HH:mm') : 'chưa ghi nhận'}`,
          })));
      })
      .catch(() => {
        if (active) {
          setAttendanceOptions([]);
          message.warning('Không tải được lịch sử chấm công để chọn.');
        }
      })
      .finally(() => { if (active) setAttendanceLoading(false); });
    return () => { active = false; };
  }, [showForm, selectedType, form, message]);

  useEffect(() => {
    form.setFieldValue('otShiftId', undefined);
    if (!showForm || selectedType !== 'OVERTIME' || !selectedDateRange?.[0]) {
      setShiftOptions([]);
      return;
    }
    let active = true;
    const scheduleDate = selectedDateRange[0].format('YYYY-MM-DD');
    setShiftLoading(true);
    Promise.allSettled([
      scheduleApi.getSchedules(scheduleDate, scheduleDate),
      shiftApi.getAllShifts(),
    ]).then(([scheduleResult, shiftResult]) => {
      if (!active) return;
      const schedules = scheduleResult.status === 'fulfilled' && Array.isArray(scheduleResult.value)
        ? scheduleResult.value.filter((item) => String(item.userId) === String(user?.id))
        : [];
      const shifts = shiftResult.status === 'fulfilled' && Array.isArray(shiftResult.value) ? shiftResult.value : [];
      const shiftById = new Map(shifts.map((item) => [String(item.id), item]));
      setShiftOptions(schedules.map((schedule) => {
        const shift = shiftById.get(String(schedule.shiftId));
        const startTime = formatTime(shift?.startTime);
        const endTime = formatTime(shift?.endTime);
        const timeLabel = startTime && endTime ? ` · ${startTime}–${endTime}` : '';
        return {
          value: schedule.shiftId,
          label: `${formatDate(schedule.scheduleDate || scheduleDate)} · ${schedule.shiftName || shift?.shiftName || 'Ca làm việc'}${timeLabel}`,
          startTime,
          endTime,
        };
      }));
      if (scheduleResult.status === 'rejected') message.warning('Không tải được ca đã phân cho ngày làm thêm.');
    }).finally(() => { if (active) setShiftLoading(false); });
    return () => { active = false; };
  }, [showForm, selectedType, selectedDateRange, form, message, user?.id]);

  const submitRequest = async (values) => {
    if (values.requestType === 'OVERTIME') {
      const start = dayjs(`${values.dateRange[0].format('YYYY-MM-DD')} ${values.otStartTime.format('HH:mm:ss')}`);
      const end = dayjs(`${values.dateRange[1].format('YYYY-MM-DD')} ${values.otEndTime.format('HH:mm:ss')}`);
      if (!end.isAfter(start)) {
        message.warning('Thời gian kết thúc phải sau thời gian bắt đầu.');
        return;
      }
    }
    setSubmitting(true);
    try {
      await lateRequestApi.createRequest(buildPayload(values));
      message.success('Đã gửi đề nghị tiếp nhận đơn muộn.');
      form.resetFields();
      setShowForm(false);
      await loadRequests();
    } catch (err) {
      message.error(getErrorMessage(err, 'Không gửi được đề nghị tiếp nhận đơn muộn.'));
    } finally {
      setSubmitting(false);
    }
  };

  return <div className="space-y-5 pb-12">
    <header className="rounded-2xl border border-slate-200 bg-white p-5">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div>
          <h1 className="flex items-center gap-2 text-xl font-bold text-slate-800"><FileClock size={22} className="text-indigo-600" />Đơn từ sau kỳ lương</h1>
          <p className="mt-1 text-sm text-slate-500">Đề nghị Nhân sự tiếp nhận đơn phát sinh sau khi kỳ lương đã được chi trả.</p>
        </div>
        {(showForm || requestTypes.length > 0) && <Button type="primary" icon={<Plus size={16} />} onClick={toggleForm}>{showForm ? 'Đóng biểu mẫu' : 'Tạo đề nghị'}</Button>}
      </div>
    </header>
    <Alert type="info" showIcon message="Đề nghị cần được Nhân sự cho phép trước khi kỳ công được mở lại." description="Sau khi kỳ công được mở, bạn có 48 giờ để nộp đơn đúng loại, thời gian và nội dung đã được tiếp nhận." />

    {showForm && <Card title="Tạo đề nghị tiếp nhận đơn muộn" className="rounded-2xl">
      <Form form={form} layout="vertical" onFinish={submitRequest}>
        <Form.Item name="requestType" label="Loại đơn cần nộp" rules={[{ required: true, message: 'Vui lòng chọn loại đơn.' }]}><Select options={requestTypes} /></Form.Item>
        {selectedType !== 'ATTENDANCE_CORRECTION' && <Form.Item name="dateRange" label="Khoảng thời gian của đơn" rules={[{ required: true, message: 'Vui lòng chọn khoảng thời gian.' }]}><DatePicker.RangePicker className="w-full" format="DD/MM/YYYY" /></Form.Item>}
        {selectedType === 'ATTENDANCE_CORRECTION' && <>
          <Form.Item name="attendanceDate" hidden rules={[{ required: true }]}><Input /></Form.Item>
          <Form.Item name="attendanceId" label="Buổi công cần giải trình" extra={attendanceOptions.length === 0 && !attendanceLoading ? 'Chưa có lịch sử chấm công để chọn.' : 'Chọn đúng ngày và thời điểm chấm công cần giải trình.'} rules={[{ required: true, message: 'Vui lòng chọn buổi công.' }]}>
            <Select
              showSearch
              optionFilterProp="label"
              loading={attendanceLoading}
              placeholder="Chọn ngày và thời điểm chấm công"
              options={attendanceOptions}
              onChange={(value) => form.setFieldValue('attendanceDate', attendanceOptions.find((item) => item.value === value)?.attendanceDate)}
            />
          </Form.Item>
        </>}
        {selectedType === 'OVERTIME' && <>
          <Form.Item name="otShiftId" label="Ca làm việc đã phân" extra={selectedDateRange?.[0] && shiftOptions.length === 0 && !shiftLoading ? 'Không có ca đã phân cho ngày bắt đầu đã chọn.' : 'Chọn ca theo ngày bắt đầu của khoảng thời gian.'} rules={[{ required: true, message: 'Vui lòng chọn ca làm việc.' }]}>
            <Select
              showSearch
              optionFilterProp="label"
              loading={shiftLoading}
              disabled={!selectedDateRange?.[0]}
              placeholder={selectedDateRange?.[0] ? 'Chọn ca đã phân' : 'Chọn khoảng thời gian trước'}
              options={shiftOptions}
              onChange={(value) => {
                const shift = shiftOptions.find((item) => item.value === value);
                if (shift?.startTime) form.setFieldValue('otStartTime', timeValue(shift.startTime));
                if (shift?.endTime) form.setFieldValue('otEndTime', timeValue(shift.endTime));
              }}
            />
          </Form.Item>
          <div className="grid grid-cols-1 gap-x-4 sm:grid-cols-2">
            <Form.Item name="otStartTime" label="Giờ bắt đầu" rules={[{ required: true, message: 'Vui lòng chọn giờ bắt đầu.' }]}><TimePicker className="w-full" format="HH:mm" minuteStep={5} /></Form.Item>
            <Form.Item name="otEndTime" label="Giờ kết thúc" rules={[{ required: true, message: 'Vui lòng chọn giờ kết thúc.' }]}><TimePicker className="w-full" format="HH:mm" minuteStep={5} /></Form.Item>
          </div>
        </>}
        <Form.Item name="reason" label="Lý do đề nghị" rules={[{ required: true, whitespace: true, message: 'Vui lòng nhập lý do.' }]}><Input.TextArea rows={4} maxLength={500} showCount placeholder="Mô tả lý do đơn chưa được nộp trước khi chốt kỳ lương..." /></Form.Item>
        <div className="flex justify-end gap-2"><Button onClick={toggleForm} disabled={submitting}>Hủy</Button><Button type="primary" htmlType="submit" loading={submitting}>Gửi đề nghị</Button></div>
      </Form>
    </Card>}

    <Card title="Đề nghị của tôi" className="rounded-2xl" extra={<Button type="text" icon={<RefreshCw size={15} />} onClick={loadRequests} disabled={loading}>Tải lại</Button>}>
      {loading ? <div className="flex min-h-40 items-center justify-center"><Spin tip="Đang tải đề nghị..." /></div>
        : loadError ? <Alert type="error" showIcon message="Không tải được danh sách đề nghị." description="Vui lòng thử tải lại sau ít phút." action={<Button size="small" onClick={loadRequests}>Thử lại</Button>} />
          : requests.length === 0 ? <Empty description="Bạn chưa có đề nghị tiếp nhận đơn muộn nào." />
            : <RequestTable requests={requests} />}
    </Card>
  </div>;
};

const RequestTable = ({ requests }) => <div className="overflow-x-auto"><table className="w-full min-w-[760px] text-left text-sm">
  <thead className="border-b border-slate-200 text-xs uppercase text-slate-500"><tr><th className="px-3 py-3">Loại đơn</th><th className="px-3 py-3">Thời gian / bản công</th><th className="px-3 py-3">Lý do</th><th className="px-3 py-3">Trạng thái</th><th className="px-3 py-3">Hạn nộp</th></tr></thead>
  <tbody className="divide-y divide-slate-100">{requests.map((item, index) => <tr key={item.id ?? `${item.sourceKind}-${index}`} className="align-top hover:bg-slate-50/80">
    <td className="px-3 py-3 font-medium text-slate-800">{requestTypeLabel(item)}</td>
    <td className="px-3 py-3 text-slate-600">{item.sourceKind === 'ATTENDANCE_CORRECTION' ? 'Bản chấm công đã chọn' : `${formatDate(item.startDate)} – ${formatDate(item.endDate)}`}{item.requestKind === 'OVERTIME' && item.otStartAt && item.otEndAt && <div className="mt-1 text-xs">{formatDate(item.otStartAt, 'DD/MM/YYYY HH:mm')} – {formatDate(item.otEndAt, 'DD/MM/YYYY HH:mm')}</div>}</td>
    <td className="max-w-[280px] px-3 py-3 text-slate-600"><div className="truncate" title={item.reason || undefined}>{item.reason || 'Chưa có lý do'}</div></td>
    <td className="px-3 py-3"><span className="rounded-full bg-indigo-50 px-2.5 py-1 text-xs font-semibold text-indigo-700">{getLateRequestStatusLabel(item.status)}</span></td>
    <td className="whitespace-nowrap px-3 py-3 text-slate-600">{formatDate(item.expiresAt, 'DD/MM/YYYY HH:mm')}</td>
  </tr>)}</tbody>
</table></div>;

import React, { useCallback, useEffect, useState } from 'react';
import { Alert, App, Button, Form, Input, InputNumber, Popconfirm, Select, Table, Tag } from 'antd';
import dayjs from 'dayjs';
import { salaryAdvanceApi } from '../../api/salaryAdvanceApi';
import { compensationApi } from '../../api/compensationApi';
import { useAuth } from '../../context/AuthContext';
import { getRequestStatusLabel } from '../../utils/displayLabels';

const money = (value) => `${Number(value || 0).toLocaleString('vi-VN')} đ`;

export const SalaryAdvances = () => {
  const { message } = App.useApp();
  const [form] = Form.useForm();
  const { hasPermission } = useAuth();
  const today = dayjs();
  const [month, setMonth] = useState(today.month() + 1);
  const [year, setYear] = useState(today.year());
  const [rows, setRows] = useState([]);
  const [employees, setEmployees] = useState([]);
  const [loading, setLoading] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const canApprove = hasPermission('payroll:adjustment_create');

  const load = useCallback(async () => {
    setLoading(true);
    setError('');
    try { setRows(await salaryAdvanceApi.getAdvances(month, year) || []); }
    catch { setRows([]); setError('Không tải được danh sách tạm ứng trong phạm vi được xem.'); }
    finally { setLoading(false); }
  }, [month, year]);
  useEffect(() => { load(); }, [load]);
  useEffect(() => {
    if (!canApprove) return;
    let active = true;
    compensationApi.getEmployeeOptions('payroll:adjustment_create').then((options) => { if (active) setEmployees(options || []); })
      .catch(() => { if (active) setEmployees([]); });
    return () => { active = false; };
  }, [canApprove]);

  const decide = async (operation, id, success) => {
    setBusy(true);
    try { await operation(id); message.success(success); await load(); }
    catch (err) { message.error(err?.response?.data?.message || 'Không thể xử lý yêu cầu tạm ứng.'); }
    finally { setBusy(false); }
  };
  const columns = [
    { title: 'Nhân viên', dataIndex: 'fullName', key: 'fullName', render: (value) => <span title={value}>{value || 'Chưa xác định'}</span> },
    { title: 'Số tiền', dataIndex: 'amount', key: 'amount', render: money },
    { title: 'Lý do', dataIndex: 'reason', key: 'reason', render: (value) => <span title={value}>{value || 'Không có'}</span> },
    { title: 'Trạng thái', dataIndex: 'status', key: 'status', render: (value) => <Tag>{getRequestStatusLabel(value)}</Tag> },
    { title: 'Thao tác', key: 'action', render: (_, row) => canApprove && row.status === 'PENDING' && <div className="flex gap-2">
      <Popconfirm title="Phê duyệt khoản tạm ứng này?" onConfirm={() => decide(salaryAdvanceApi.approveAdvance, row.id, 'Đã phê duyệt tạm ứng.')}><Button size="small" loading={busy}>Duyệt</Button></Popconfirm>
      <Popconfirm title="Từ chối khoản tạm ứng này?" onConfirm={() => decide(salaryAdvanceApi.rejectAdvance, row.id, 'Đã từ chối tạm ứng.')}><Button size="small" danger loading={busy}>Từ chối</Button></Popconfirm>
    </div> },
  ];
  const createForEmployee = async (values) => {
    setBusy(true);
    try {
      await salaryAdvanceApi.createAdvance({ userId: values.userId, month, year, amount: values.amount, reason: values.reason?.trim() || '' });
      message.success('Đã tạo yêu cầu tạm ứng cho nhân viên.');
      form.resetFields();
      await load();
    } catch (err) { message.error(err?.response?.data?.message || 'Không thể tạo yêu cầu tạm ứng.'); }
    finally { setBusy(false); }
  };

  return <div className="space-y-5 pb-12">
    <header className="flex flex-wrap items-center justify-between gap-4 rounded-2xl border border-slate-200 bg-white p-5">
      <div><h2 className="text-xl font-bold text-slate-800">Tạm ứng lương</h2><p className="mt-1 text-sm text-slate-500">Xem và xử lý yêu cầu theo kỳ lương.</p></div>
      <div className="flex flex-wrap gap-2">
        <Select aria-label="Chọn tháng" value={month} onChange={setMonth} className="w-32" options={Array.from({ length: 12 }, (_, index) => ({ value: index + 1, label: `Tháng ${index + 1}` }))} />
        <Select aria-label="Chọn năm" value={year} onChange={setYear} className="w-28" options={Array.from({ length: 5 }, (_, index) => ({ value: today.year() - 2 + index, label: String(today.year() - 2 + index) }))} />
        <Button onClick={load} loading={loading}>Tải lại</Button>
      </div>
    </header>
    {error && <Alert type="error" showIcon message={error} />}
    <section className="rounded-2xl border border-slate-200 bg-white p-5"><Table rowKey="id" loading={loading} columns={columns} dataSource={rows} pagination={{ pageSize: 15 }} scroll={{ x: 700 }} locale={{ emptyText: 'Chưa có yêu cầu tạm ứng' }} /></section>
    {canApprove && <section className="rounded-2xl border border-slate-200 bg-white p-5">
      <h3 className="mb-3 font-bold text-slate-800">Tạo yêu cầu cho nhân viên</h3>
      <Form form={form} layout="vertical" onFinish={createForEmployee}>
        <div className="grid grid-cols-1 gap-x-4 md:grid-cols-2">
          <Form.Item name="userId" label="Nhân viên" rules={[{ required: true, message: 'Chọn nhân viên' }]}><Select showSearch optionFilterProp="label" options={employees.map((item) => ({ value: item.id, label: item.fullName }))} placeholder="Chọn nhân viên trong phạm vi quản lý" /></Form.Item>
          <Form.Item name="amount" label="Số tiền (đ)" rules={[{ required: true, message: 'Nhập số tiền' }]}><InputNumber className="w-full" min={10000} precision={0} /></Form.Item>
        </div>
        <Form.Item name="reason" label="Lý do"><Input.TextArea rows={2} maxLength={1000} /></Form.Item>
        <Button type="primary" htmlType="submit" loading={busy}>Tạo yêu cầu tạm ứng</Button>
      </Form>
    </section>}
  </div>;
};

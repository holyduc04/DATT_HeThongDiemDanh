import React, { useCallback, useEffect, useState } from 'react';
import { Alert, App, Button, DatePicker, Form, Input, InputNumber, Modal, Popconfirm, Select, Table, Tag } from 'antd';
import dayjs from 'dayjs';
import { salaryAdvanceApi } from '../../api/salaryAdvanceApi';
import { getErrorMessage, UI_MESSAGES } from '../../api/axiosClient';
import { compensationApi } from '../../api/compensationApi';
import { useAuth } from '../../context/AuthContext';
import { getRequestStatusLabel, getAdvanceDisbursementStatusLabel } from '../../utils/displayLabels';

const money = (value) => `${Number(value || 0).toLocaleString('vi-VN')} đ`;
const formatVndInput = (value) => (value == null || value === '' ? '' : String(value).replace(/\B(?=(\d{3})+(?!\d))/g, ','));
const parseVndInput = (value) => (value ? value.replace(/[^\d]/g, '') : '');

export const SalaryAdvances = () => {
  const { message } = App.useApp();
  const [form] = Form.useForm();
  const [disbursementForm] = Form.useForm();
  const [policyForm] = Form.useForm();
  const { user, hasPermission } = useAuth();
  const today = dayjs();
  const [month, setMonth] = useState(today.month() + 1);
  const [year, setYear] = useState(today.year());
  const [rows, setRows] = useState([]);
  const [employees, setEmployees] = useState([]);
  const [loading, setLoading] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const canApprove = hasPermission('salary-advance:approve');
  const canCreateForEmployee = hasPermission('salary-advance:create_for_employee');
  const canDisburse = hasPermission('disbursement:create');
  const canReconcile = hasPermission('payroll:reconcile_paid');
  const canManagePolicy = hasPermission('salary-advance:policy_manage');
  const canViewAdvances = hasPermission('salary-advance:read') || canApprove || canCreateForEmployee || canDisburse || canReconcile;
  const [currentPolicy, setCurrentPolicy] = useState(null);
  const [policies, setPolicies] = useState([]);
  const [policyLoading, setPolicyLoading] = useState(false);
  const [policyError, setPolicyError] = useState('');
  const [policyOpen, setPolicyOpen] = useState(false);
  const [disbursementId, setDisbursementId] = useState(null);
  const [bankResultId, setBankResultId] = useState(null);
  const [bankResult, setBankResult] = useState(null);
  const [bankFileName, setBankFileName] = useState('');
  const [rejectingAdvance, setRejectingAdvance] = useState(null);
  const [rejectionForm] = Form.useForm();

  const load = useCallback(async () => {
    setLoading(true);
    setError('');
    try { setRows(canViewAdvances ? await salaryAdvanceApi.getAdvances(month, year) || [] : []); }
    catch (err) { setRows([]); setError(getErrorMessage(err, UI_MESSAGES.advance.loadFailed)); }
    finally { setLoading(false); }
  }, [month, year, canViewAdvances]);
  useEffect(() => { load(); }, [load]);
  const loadPolicies = useCallback(async () => {
    setPolicyLoading(true);
    setPolicyError('');
    setCurrentPolicy(null);
    try {
      const [currentResult, historyResult] = await Promise.allSettled([
        salaryAdvanceApi.getCurrentPolicy(month, year),
        canManagePolicy ? salaryAdvanceApi.getPolicies() : Promise.resolve([]),
      ]);
      if (currentResult.status === 'fulfilled') setCurrentPolicy(currentResult.value?.id ? currentResult.value : null);
      else {
        const err = currentResult.reason;
        const status = err?.response?.status;
        const code = err?.response?.data?.code;
        setCurrentPolicy(null);
        if (!((status === 400 && code === 'VAL_001') || status === 404)) {
          setPolicyError(getErrorMessage(err, UI_MESSAGES.advance.loadPolicyFailed));
        }
      }
      if (historyResult.status === 'fulfilled') setPolicies(Array.isArray(historyResult.value) ? historyResult.value : []);
      else { setPolicies([]); message.error(getErrorMessage(historyResult.reason, UI_MESSAGES.advance.loadPoliciesFailed)); }
    } finally { setPolicyLoading(false); }
  }, [month, year, canManagePolicy, message]);
  useEffect(() => { loadPolicies(); }, [loadPolicies]);
  useEffect(() => {
    if (!canCreateForEmployee) return;
    let active = true;
    compensationApi.getEmployeeOptions('salary-advance:create_for_employee').then((options) => { if (active) setEmployees(options || []); })
      .catch(() => { if (active) setEmployees([]); });
    return () => { active = false; };
  }, [canCreateForEmployee]);

  const decide = async (operation, id, success) => {
    setBusy(true);
    try { await operation(id); message.success(success); await load(); }
    catch (err) { message.error(getErrorMessage(err, UI_MESSAGES.advance.actionFailed)); }
    finally { setBusy(false); }
  };
  const recordDisbursement = async (values) => {
    setBusy(true);
    try {
      await salaryAdvanceApi.recordDisbursement(disbursementId, values.reference.trim(), values.evidence.trim());
      message.success('Đã gửi yêu cầu chi tạm ứng. Đang chờ phản hồi ngân hàng.');
      setDisbursementId(null);
      disbursementForm.resetFields();
      await load();
    } catch (err) {
      message.error(getErrorMessage(err, UI_MESSAGES.advance.disburseFailed));
    } finally { setBusy(false); }
  };
  const readBankResultFile = async (file) => {
    setBankResult(null);
    setBankFileName('');
    if (!file) return;
    try {
      const parsed = JSON.parse((await file.text()).replace(/^\uFEFF/, ''));
      if (typeof parsed.payload !== 'string' || !parsed.payload || parsed.payload.length > 10000
        || typeof parsed.signature !== 'string' || !parsed.signature.trim() || parsed.signature.length > 2000) {
        throw new Error('Tệp cần chứa payload và signature hợp lệ.');
      }
      setBankResult({ payload: parsed.payload, signature: parsed.signature });
      setBankFileName(file.name);
    } catch (err) { message.error(getErrorMessage(err, UI_MESSAGES.advance.readBankFileFailed)); }
  };
  const receiveBankResult = async () => {
    if (!bankResultId || !bankResult) return;
    setBusy(true);
    try {
      await salaryAdvanceApi.receiveSignedBankResult(bankResultId, bankResult.payload, bankResult.signature);
      message.success('Đã xác minh và ghi nhận kết quả ngân hàng.');
      setBankResultId(null);
      setBankResult(null);
      setBankFileName('');
      await load();
    } catch (err) { message.error(getErrorMessage(err, UI_MESSAGES.advance.verifyBankResultFailed)); }
    finally { setBusy(false); }
  };
  const rejectAdvance = async (values) => {
    setBusy(true);
    try {
      await salaryAdvanceApi.rejectAdvance(rejectingAdvance.id, values.reason.trim());
      message.success('Đã từ chối tạm ứng.');
      setRejectingAdvance(null);
      rejectionForm.resetFields();
      await load();
    } catch (err) {
      message.error(getErrorMessage(err, UI_MESSAGES.advance.rejectFailed));
    } finally { setBusy(false); }
  };
  const columns = [
    { title: 'Nhân viên', dataIndex: 'fullName', key: 'fullName', render: (value) => <span title={value}>{value || 'Chưa xác định'}</span> },
    { title: 'Số tiền', dataIndex: 'amount', key: 'amount', render: money },
    { title: 'Lý do', dataIndex: 'reason', key: 'reason', render: (value) => <span title={value}>{value || 'Không có'}</span> },
    { title: 'Trạng thái', key: 'status', render: (_, row) => <div><Tag>{getRequestStatusLabel(row.status)}</Tag>{row.rejectionReason && <div className="mt-1 max-w-52 whitespace-normal text-xs text-rose-700" title={row.rejectionReason}>Lý do từ chối: {row.rejectionReason}</div>}</div> },
    { title: 'Chi tạm ứng', key: 'disbursement', render: (_, row) => <div className="space-y-1">
      <Tag>{row.status === 'APPROVED' ? getAdvanceDisbursementStatusLabel(row.disbursementStatus) : 'Chưa đến bước chi'}</Tag>
      {row.disbursementReference && <div className="text-xs text-slate-600" title={row.disbursementReference}>Tham chiếu lệnh chi: {row.disbursementReference}</div>}
      {row.bankTransactionId && <div className="text-xs text-slate-600" title={row.bankTransactionId}>Giao dịch ngân hàng: {row.bankTransactionId}</div>}
      {row.bankEvidenceReference && <div className="text-xs text-slate-600" title={row.bankEvidenceReference}>Chứng từ ngân hàng: {row.bankEvidenceReference}</div>}
      {row.disbursementFailureReason && <div className="text-xs text-rose-700" title={row.disbursementFailureReason}>{row.disbursementFailureReason}</div>}
    </div> },
    { title: 'Thao tác', key: 'action', render: (_, row) => <div className="flex flex-wrap gap-2">
      {canApprove && row.status === 'PENDING' && String(row.userId) === String(user?.id) && <span>Chờ cấp trên xử lý</span>}
      {canApprove && row.status === 'PENDING' && user?.id && String(row.userId) !== String(user.id) && <>
        <Popconfirm title="Phê duyệt khoản tạm ứng này?" onConfirm={() => decide(salaryAdvanceApi.approveAdvance, row.id, 'Đã phê duyệt tạm ứng.')}><Button size="small" loading={busy}>Duyệt</Button></Popconfirm>
        <Button size="small" danger loading={busy} onClick={() => { setRejectingAdvance(row); rejectionForm.resetFields(); }}>Từ chối</Button>
      </>}
      {canDisburse && row.status === 'APPROVED' && ['PENDING', 'FAILED'].includes(row.disbursementStatus) && <Button size="small" onClick={() => setDisbursementId(row.id)}>{row.disbursementStatus === 'FAILED' ? 'Gửi lại lệnh chi' : 'Gửi lệnh chi'}</Button>}
      {canReconcile && row.status === 'APPROVED' && row.disbursementStatus === 'PROCESSING' && <Button size="small" onClick={() => { setBankResultId(row.id); setBankResult(null); setBankFileName(''); }}>Nạp phản hồi ngân hàng</Button>}
    </div> },
  ];
  const createForEmployee = async (values) => {
    if (!currentPolicy || policyLoading) return;
    setBusy(true);
    try {
      await salaryAdvanceApi.createAdvance({ userId: values.userId, month, year, amount: values.amount, reason: values.reason?.trim() || '' });
      message.success('Đã tạo yêu cầu tạm ứng cho nhân viên.');
      form.resetFields();
      await load();
    } catch (err) { message.error(getErrorMessage(err, UI_MESSAGES.advance.createFailed)); }
    finally { setBusy(false); }
  };
  const createPolicy = async (values) => {
    setBusy(true);
    try {
      await salaryAdvanceApi.createPolicy({
        effectiveFrom: values.effectiveFrom.startOf('month').format('YYYY-MM-DD'),
        effectiveTo: values.effectiveTo ? values.effectiveTo.endOf('month').format('YYYY-MM-DD') : null,
        maxPerRequest: values.maxPerRequest,
        maxPerMonth: values.maxPerMonth,
        sourceNote: values.sourceNote.trim(),
      });
      message.success('Đã ban hành chính sách tạm ứng.');
      setPolicyOpen(false);
      policyForm.resetFields();
      await loadPolicies();
    } catch (err) { message.error(getErrorMessage(err, UI_MESSAGES.advance.createPolicyFailed)); }
    finally { setBusy(false); }
  };

  return <div className="space-y-5 pb-12">
    <header className="flex flex-wrap items-center justify-between gap-4 rounded-2xl border border-slate-200 bg-white p-5">
      <div><h2 className="text-xl font-bold text-slate-800">Tạm ứng lương</h2><p className="mt-1 text-sm text-slate-500">Xem và xử lý yêu cầu theo kỳ lương.</p></div>
      <div className="flex flex-wrap gap-2">
        <Select aria-label="Chọn tháng" value={month} onChange={setMonth} className="w-32" options={Array.from({ length: 12 }, (_, index) => ({ value: index + 1, label: `Tháng ${index + 1}` }))} />
        <Select aria-label="Chọn năm" value={year} onChange={setYear} className="w-28" options={Array.from({ length: 5 }, (_, index) => ({ value: today.year() - 2 + index, label: String(today.year() - 2 + index) }))} />
        <Button onClick={() => { load(); loadPolicies(); }} loading={loading || policyLoading}>Tải lại</Button>
      </div>
    </header>
    {error && <Alert type="error" showIcon message={error} />}
    <section className="rounded-2xl border border-slate-200 bg-white p-5">
      <div className="flex flex-wrap items-center justify-between gap-3"><h3 className="font-bold text-slate-800">Chính sách tạm ứng kỳ {month}/{year}</h3>{canManagePolicy && <Button type="primary" onClick={() => setPolicyOpen(true)}>Ban hành chính sách</Button>}</div>
      {policyLoading ? <p className="mt-3 text-sm text-slate-500">Đang tải chính sách...</p> : policyError ? <Alert className="mt-3" type="error" showIcon message={policyError} /> : currentPolicy ? <div className="mt-3 grid gap-3 text-sm sm:grid-cols-2 lg:grid-cols-4"><p>Tối đa mỗi đơn: <strong>{money(currentPolicy.maxPerRequest)}</strong></p><p>Tối đa mỗi tháng: <strong>{money(currentPolicy.maxPerMonth)}</strong></p><p>Hiệu lực: <strong>{currentPolicy.effectiveFrom} → {currentPolicy.effectiveTo || 'Chưa xác định'}</strong></p><p className="break-words" title={currentPolicy.sourceNote}>Căn cứ: <strong>{currentPolicy.sourceNote}</strong></p></div> : <Alert className="mt-3" type="warning" showIcon message="Kỳ này chưa có chính sách tạm ứng được ban hành." />}
    </section>
    {canViewAdvances && <section className="rounded-2xl border border-slate-200 bg-white p-5"><Table rowKey="id" loading={loading} columns={columns} dataSource={rows} pagination={{ pageSize: 15 }} scroll={{ x: 700 }} locale={{ emptyText: 'Chưa có yêu cầu tạm ứng' }} /></section>}
    {canManagePolicy && <section className="rounded-2xl border border-slate-200 bg-white p-5"><h3 className="mb-3 font-bold text-slate-800">Lịch sử chính sách</h3><Table rowKey="id" loading={policyLoading} dataSource={policies} pagination={{ pageSize: 10 }} columns={[{ title: 'Bắt đầu', dataIndex: 'effectiveFrom', key: 'from' }, { title: 'Kết thúc', dataIndex: 'effectiveTo', key: 'to', render: (value) => value || 'Chưa xác định' }, { title: 'Mỗi đơn', dataIndex: 'maxPerRequest', key: 'perRequest', render: money }, { title: 'Mỗi tháng', dataIndex: 'maxPerMonth', key: 'perMonth', render: money }, { title: 'Căn cứ', dataIndex: 'sourceNote', key: 'sourceNote', render: (value) => <span title={value}>{value}</span> }]} /></section>}
    {canCreateForEmployee && currentPolicy && <section className="rounded-2xl border border-slate-200 bg-white p-5">
      <h3 className="mb-3 font-bold text-slate-800">Tạo yêu cầu cho nhân viên</h3>
      <Form form={form} layout="vertical" onFinish={createForEmployee}>
        <div className="grid grid-cols-1 gap-x-4 md:grid-cols-2">
          <Form.Item name="userId" label="Nhân viên" rules={[{ required: true, message: 'Chọn nhân viên' }]}><Select showSearch optionFilterProp="label" options={employees.map((item) => ({ value: item.id, label: item.fullName }))} placeholder="Chọn nhân viên trong phạm vi quản lý" /></Form.Item>
          <Form.Item name="amount" label="Số tiền (đ)" rules={[{ required: true, message: 'Nhập số tiền' }, { validator: (_, value) => value && currentPolicy && value > currentPolicy.maxPerRequest ? Promise.reject(new Error(`Số tiền vượt hạn mức mỗi đơn (tối đa ${money(currentPolicy.maxPerRequest)}).`)) : Promise.resolve() }]}><InputNumber style={{ width: '100%' }} min={1} precision={0} formatter={formatVndInput} parser={parseVndInput} placeholder="VD: 2,000,000" disabled={policyLoading} /></Form.Item>
        </div>
        <Form.Item name="reason" label="Lý do"><Input.TextArea rows={2} maxLength={1000} /></Form.Item>
        <Button type="primary" htmlType="submit" loading={busy} disabled={policyLoading}>Tạo yêu cầu tạm ứng</Button>
      </Form>
    </section>}
    <Modal title="Ban hành chính sách tạm ứng" open={policyOpen} onCancel={() => { if (!busy) { setPolicyOpen(false); policyForm.resetFields(); } }} footer={null} destroyOnHidden>
      <Form form={policyForm} layout="vertical" onFinish={createPolicy} className="mt-3">
        <div className="grid grid-cols-1 gap-x-4 sm:grid-cols-2">
          <Form.Item
            name="effectiveFrom"
            label="Áp dụng từ tháng"
            rules={[{ required: true, message: 'Chọn tháng bắt đầu' }]}
          >
            <DatePicker
              picker="month"
              format="MM/YYYY"
              placeholder="Chọn tháng bắt đầu"
              style={{ width: '100%' }}
            />
          </Form.Item>
          <Form.Item
            name="effectiveTo"
            label="Đến tháng (tùy chọn)"
            dependencies={['effectiveFrom']}
            rules={[
              ({ getFieldValue }) => ({
                validator(_, value) {
                  const start = getFieldValue('effectiveFrom');
                  if (value && start && value.startOf('month').isBefore(start.startOf('month'))) {
                    return Promise.reject(new Error('Tháng kết thúc không được trước tháng bắt đầu.'));
                  }
                  return Promise.resolve();
                },
              }),
            ]}
          >
            <DatePicker
              picker="month"
              format="MM/YYYY"
              placeholder="Để trống nếu chưa xác định"
              style={{ width: '100%' }}
            />
          </Form.Item>
          <Form.Item
            name="maxPerRequest"
            label="Tối đa mỗi đơn (đ)"
            rules={[{ required: true, message: 'Nhập hạn mức mỗi đơn' }]}
          >
            <InputNumber
              style={{ width: '100%' }}
              min={1}
              precision={0}
              formatter={formatVndInput}
              parser={parseVndInput}
              placeholder="VD: 3,000,000"
            />
          </Form.Item>
          <Form.Item
            name="maxPerMonth"
            label="Tối đa mỗi tháng (đ)"
            dependencies={['maxPerRequest']}
            rules={[
              { required: true, message: 'Nhập hạn mức mỗi tháng' },
              ({ getFieldValue }) => ({
                validator(_, value) {
                  const perRequest = getFieldValue('maxPerRequest');
                  if (value != null && perRequest != null && Number(value) < Number(perRequest)) {
                    return Promise.reject(new Error('Tối đa mỗi tháng phải lớn hơn hoặc bằng tối đa mỗi đơn.'));
                  }
                  return Promise.resolve();
                },
              }),
            ]}
          >
            <InputNumber
              style={{ width: '100%' }}
              min={1}
              precision={0}
              formatter={formatVndInput}
              parser={parseVndInput}
              placeholder="VD: 5,000,000"
            />
          </Form.Item>
        </div>
        <Form.Item
          name="sourceNote"
          label="Căn cứ ban hành"
          rules={[{ required: true, whitespace: true, message: 'Nhập căn cứ ban hành' }]}
        >
          <Input.TextArea
            rows={3}
            maxLength={500}
            showCount
            placeholder="VD: Quyết định số 05/QĐ-BGĐ về hạn mức tạm ứng lương tháng..."
          />
        </Form.Item>
        <div className="mt-4 flex justify-end gap-2 border-t border-slate-100 pt-3">
          <button
            type="button"
            disabled={busy}
            onClick={() => { if (!busy) { setPolicyOpen(false); policyForm.resetFields(); } }}
            className="rounded-lg border border-slate-300 bg-white px-4 py-1.5 text-sm font-medium text-slate-700 transition hover:bg-slate-50 disabled:opacity-50"
          >
            Hủy
          </button>
          <button
            type="submit"
            disabled={busy}
            className="rounded-lg bg-slate-800 px-4 py-1.5 text-sm font-medium text-white transition hover:bg-slate-700 disabled:opacity-50"
          >
            {busy ? 'Đang ban hành...' : 'Ban hành'}
          </button>
        </div>
      </Form>
    </Modal>
    <Modal title="Từ chối tạm ứng" open={rejectingAdvance != null} onCancel={() => { if (!busy) { setRejectingAdvance(null); rejectionForm.resetFields(); } }} footer={null} destroyOnHidden>
      <p className="mb-3 text-sm text-slate-600">Nhân viên: {rejectingAdvance?.fullName || 'Chưa xác định'}</p>
      <Form form={rejectionForm} layout="vertical" onFinish={rejectAdvance}>
        <Form.Item name="reason" label="Lý do từ chối" rules={[{ required: true, whitespace: true, message: 'Nhập lý do từ chối' }]}><Input.TextArea rows={4} maxLength={500} showCount placeholder="Nêu rõ căn cứ từ chối tạm ứng" /></Form.Item>
        <Button danger htmlType="submit" loading={busy}>Xác nhận từ chối</Button>
      </Form>
    </Modal>
    <Modal title="Gửi lệnh chi tạm ứng" open={disbursementId != null} onCancel={() => { if (!busy) { setDisbursementId(null); disbursementForm.resetFields(); } }} footer={null} destroyOnHidden>
      <p className="mb-3 text-sm text-slate-600">Bước này chỉ chuyển khoản tạm ứng sang trạng thái chờ kết quả ngân hàng; chưa khấu trừ bảng lương.</p>
      <Form form={disbursementForm} layout="vertical" onFinish={recordDisbursement}>
        <Form.Item name="reference" label="Mã tham chiếu lệnh chi" rules={[{ required: true, whitespace: true, message: 'Nhập mã tham chiếu lệnh chi' }]}><Input maxLength={255} /></Form.Item>
        <Form.Item name="evidence" label="Chứng từ gửi lệnh / thông tin đối chiếu" rules={[{ required: true, whitespace: true, message: 'Nhập chứng từ gửi lệnh' }]}><Input.TextArea rows={3} maxLength={1000} /></Form.Item>
        <Button type="primary" htmlType="submit" loading={busy}>Gửi lệnh chi</Button>
      </Form>
    </Modal>
    <Modal title="Nạp phản hồi chi tạm ứng từ ngân hàng" open={bankResultId != null} onCancel={() => { if (!busy) { setBankResultId(null); setBankResult(null); setBankFileName(''); } }} onOk={receiveBankResult} okText="Xác minh kết quả" okButtonProps={{ disabled: !bankResult, loading: busy }} destroyOnHidden>
      <Alert type="info" showIcon className="mb-3" message="Tệp JSON chứa payload gốc và signature do ngân hàng ký. Chỉ kết quả xác minh thành công mới được ghi nhận là đã chi." />
      <label htmlFor="advance-bank-result" className="mb-2 block text-sm font-medium text-slate-700">Tệp phản hồi ngân hàng</label>
      <input id="advance-bank-result" type="file" accept=".json,application/json" onChange={(event) => readBankResultFile(event.target.files?.[0])} className="block w-full text-sm text-slate-700" />
      {bankFileName && <p className="mt-2 break-words text-sm text-slate-600" title={bankFileName}>Đã chọn: {bankFileName}</p>}
    </Modal>
  </div>;
};

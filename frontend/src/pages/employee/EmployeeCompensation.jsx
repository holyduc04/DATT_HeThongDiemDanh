import React, { useCallback, useEffect, useState } from 'react';
import { Alert, App, Button, Form, Input, InputNumber, Select, Table } from 'antd';
import dayjs from 'dayjs';
import { getErrorMessage } from '../../api/axiosClient';
import { compensationApi } from '../../api/compensationApi';
import { salaryAdvanceApi } from '../../api/salaryAdvanceApi';
import { payrollWorkflowApi } from '../../api/payrollWorkflowApi';
import { getContractKindLabel, getPayrollRevisionStatusLabel, getRequestStatusLabel, getSalaryDecisionStatusLabel, getAdvanceDisbursementStatusLabel } from '../../utils/displayLabels';
import { useAuth } from '../../context/AuthContext';
import { PayrollPayslipDetailModal } from '../../components/payroll/PayrollPayslipDetailModal';

const money = (value) => `${Number(value || 0).toLocaleString('vi-VN')} đ`;
const formatVndInput = (value) => (value == null || value === '' ? '' : String(value).replace(/\B(?=(\d{3})+(?!\d))/g, ','));
const parseVndInput = (value) => (value ? value.replace(/[^\d]/g, '') : '');
const date = (value) => value ? dayjs(value).format('DD/MM/YYYY') : 'Chưa xác định';

export const EmployeeCompensation = () => {
  const { message, modal } = App.useApp();
  const { hasPermission } = useAuth();
  const canSubmitAdvance = hasPermission('salary-advance:submit_own');
  const [form] = Form.useForm();
  const [data, setData] = useState(null);
  const [advances, setAdvances] = useState([]);
  const [advancePolicy, setAdvancePolicy] = useState(null);
  const [policyLoading, setPolicyLoading] = useState(false);
  const [policyError, setPolicyError] = useState('');
  const selectedAdvanceMonth = Form.useWatch('month', form) || dayjs().month() + 1;
  const selectedAdvanceYear = Form.useWatch('year', form) || dayjs().year();
  const [slipMonth, setSlipMonth] = useState(dayjs().month() + 1);
  const [slipYear, setSlipYear] = useState(dayjs().year());
  const [slipLines, setSlipLines] = useState([]);
  const [slipLoading, setSlipLoading] = useState(false);
  const [selectedSlipTarget, setSelectedSlipTarget] = useState(null);
  const fetchMySlipDetail = useCallback(() => {
    if (!selectedSlipTarget) return Promise.resolve(null);
    return selectedSlipTarget.type === 'revision'
      ? payrollWorkflowApi.getMyRevisionPayslipDetail(selectedSlipTarget.id)
      : payrollWorkflowApi.getMyPayslipDetail(selectedSlipTarget.id);
  }, [selectedSlipTarget]);
  const [saving, setSaving] = useState(false);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const load = useCallback(async () => {
    setLoading(true);
    setError('');
    const [compensation, ownAdvances] = await Promise.allSettled([compensationApi.getOwnCompensation(), salaryAdvanceApi.getMyAdvances()]);
    if (compensation.status === 'fulfilled') setData(compensation.value);
    if (ownAdvances.status === 'fulfilled') setAdvances(ownAdvances.value || []);
    if (compensation.status === 'rejected' || ownAdvances.status === 'rejected') setError('Một phần thông tin lương hoặc tạm ứng chưa tải được. Vui lòng thử lại.');
    setLoading(false);
  }, []);
  useEffect(() => { load(); }, [load]);
  useEffect(() => {
    let active = true;
    setPolicyLoading(true);
    setPolicyError('');
    setAdvancePolicy(null);
    salaryAdvanceApi.getCurrentPolicy(selectedAdvanceMonth, selectedAdvanceYear)
      .then((policy) => { if (active) setAdvancePolicy(policy?.id ? policy : null); })
      .catch((err) => {
        if (!active) return;
        setAdvancePolicy(null);
        const status = err?.response?.status;
        const code = err?.response?.data?.code;
        if (!((status === 400 && code === 'VAL_001') || status === 404)) {
          setPolicyError('Không tải được chính sách tạm ứng của kỳ. Vui lòng thử lại.');
        }
      })
      .finally(() => { if (active) setPolicyLoading(false); });
    return () => { active = false; };
  }, [selectedAdvanceMonth, selectedAdvanceYear]);
  useEffect(() => {
    let active = true;
    setSlipLoading(true);
    payrollWorkflowApi.getMyPayslips(slipMonth, slipYear)
      .then((rows) => { if (active) setSlipLines(rows || []); })
      .catch(() => { if (active) setSlipLines([]); })
      .finally(() => { if (active) setSlipLoading(false); });
    return () => { active = false; };
  }, [slipMonth, slipYear]);

  const salaryColumns = [
    { title: 'Ngày hiệu lực', dataIndex: 'effectiveDate', key: 'effectiveDate', render: date },
    { title: 'Lương hợp đồng', dataIndex: 'baseSalary', key: 'baseSalary', render: money },
    { title: 'Trạng thái', dataIndex: 'status', key: 'status', render: getSalaryDecisionStatusLabel },
    { title: 'Số quyết định', dataIndex: 'decisionReference', key: 'decisionReference', render: (value) => <span title={value}>{value || 'Chưa xác định'}</span> },
  ];
  const allowanceColumns = [
    { title: 'Vai trò', key: 'roleName', render: (_, row) => row.roleName ? (row.roleLevel > 0 ? `${row.roleName} (Bậc ${row.roleLevel})` : row.roleName) : '—' },
    { title: 'Ngày hiệu lực', dataIndex: 'effectiveFrom', key: 'effectiveFrom', render: date },
    { title: 'Phụ cấp cố định/tháng', key: 'monthlyAllowance', render: (_, row) => money(row.monthlyAllowance ?? row.monthlyAmount) },
    { title: 'Số quyết định', dataIndex: 'decisionReference', key: 'decisionReference', render: (value) => <span title={value}>{value || 'Chưa xác định'}</span> },
  ];
  const insuranceColumns = [
    { title: 'Ngày hiệu lực', dataIndex: 'effectiveFrom', key: 'effectiveFrom', render: date },
    { title: 'Hợp đồng', dataIndex: 'contractKind', key: 'contractKind', render: getContractKindLabel },
    { title: 'BHXH', dataIndex: 'socialInsurance', key: 'socialInsurance', render: (value) => value ? 'Tham gia' : 'Không tham gia' },
    { title: 'BHYT', dataIndex: 'healthInsurance', key: 'healthInsurance', render: (value) => value ? 'Tham gia' : 'Không tham gia' },
    { title: 'BHTN', dataIndex: 'unemploymentInsurance', key: 'unemploymentInsurance', render: (value) => value ? 'Tham gia' : 'Không tham gia' },
  ];
  const slipColumns = [
    { title: 'Kỳ', key: 'period', render: (_, row) => `${row.month}/${row.year}` },
    { title: 'Lương hợp đồng', dataIndex: 'baseSalary', key: 'baseSalary', render: money },
    { title: 'Phụ cấp', dataIndex: 'allowance', key: 'allowance', render: money },
    { title: 'Lương làm thêm', dataIndex: 'overtimeSalary', key: 'overtimeSalary', render: money },
    { title: 'Các khoản trừ', dataIndex: 'deductions', key: 'deductions', render: money },
    { title: 'Bảo hiểm người lao động', dataIndex: 'employeeInsurance', key: 'employeeInsurance', render: money },
    { title: 'Thực nhận', dataIndex: 'netSalary', key: 'netSalary', render: money },
    { title: 'Trạng thái', dataIndex: 'state', key: 'state', render: getPayrollRevisionStatusLabel },
  ];
  const advanceColumns = [
    { title: 'Kỳ', key: 'period', render: (_, row) => `${row.month}/${row.year}` },
    { title: 'Số tiền', dataIndex: 'amount', key: 'amount', render: money },
    { title: 'Lý do', dataIndex: 'reason', key: 'reason', render: (value) => <span title={value}>{value || 'Không có'}</span> },
    { title: 'Trạng thái', key: 'status', render: (_, row) => <div>{getRequestStatusLabel(row.status)}{row.rejectionReason && <div className="mt-1 max-w-52 whitespace-normal text-xs text-rose-700" title={row.rejectionReason}>Lý do từ chối: {row.rejectionReason}</div>}</div> },
    { title: 'Chi tạm ứng', key: 'disbursement', render: (_, row) => <div className="space-y-1">
      <div>{row.status === 'APPROVED' ? getAdvanceDisbursementStatusLabel(row.disbursementStatus) : 'Chưa đến bước chi'}</div>
      {row.disbursementReference && <div className="text-xs text-slate-600" title={row.disbursementReference}>Tham chiếu lệnh chi: {row.disbursementReference}</div>}
      {row.bankTransactionId && <div className="text-xs text-slate-600" title={row.bankTransactionId}>Giao dịch ngân hàng: {row.bankTransactionId}</div>}
      {row.bankEvidenceReference && <div className="text-xs text-slate-600" title={row.bankEvidenceReference}>Chứng từ ngân hàng: {row.bankEvidenceReference}</div>}
      {row.disbursementFailureReason && <div className="text-xs text-rose-700" title={row.disbursementFailureReason}>{row.disbursementFailureReason}</div>}
    </div> },
    { title: 'Thao tác', key: 'action', render: (_, row) => canSubmitAdvance && row.status === 'PENDING' ? (
      <Button size="small" danger loading={saving} onClick={() => cancelAdvanceRequest(row)}>Thu hồi</Button>
    ) : <span className="text-slate-400">—</span> },
  ];
  const slipDetailColumns = [
    { title: 'Lương hợp đồng', dataIndex: 'baseSalary', key: 'baseSalary', render: money },
    { title: 'Phụ cấp', dataIndex: 'allowance', key: 'allowance', render: money },
    { title: 'Làm thêm', dataIndex: 'otSalary', key: 'otSalary', render: money },
    { title: 'Khấu trừ', dataIndex: 'deductions', key: 'deductions', render: money },
    { title: 'Tạm ứng', dataIndex: 'advanceAmount', key: 'advanceAmount', render: money },
    { title: 'Bảo hiểm người lao động', dataIndex: 'employeeInsurance', key: 'employeeInsurance', render: money },
    { title: 'Thực nhận', dataIndex: 'netSalary', key: 'netSalary', render: money },
  ];
  const requestAdvance = async (values) => {
    setSaving(true);
    try {
      await salaryAdvanceApi.createAdvance({ month: values.month, year: values.year, amount: values.amount, reason: values.reason?.trim() || '' });
      message.success('Đã gửi yêu cầu tạm ứng.');
      form.resetFields();
      setAdvances(await salaryAdvanceApi.getMyAdvances() || []);
    } catch (err) { message.error(getErrorMessage(err, 'Không thể gửi yêu cầu tạm ứng.')); }
    finally { setSaving(false); }
  };

  const cancelAdvanceRequest = (row) => {
    modal.confirm({
      title: 'Thu hồi yêu cầu tạm ứng lương',
      content: `Bạn có chắc muốn thu hồi yêu cầu tạm ứng ${money(row.amount)} kỳ ${row.month}/${row.year} không?`,
      okText: 'Thu hồi đơn',
      okType: 'danger',
      cancelText: 'Đóng',
      async onOk() {
        setSaving(true);
        try {
          await salaryAdvanceApi.cancelAdvance(row.id);
          message.success('Đã thu hồi yêu cầu tạm ứng.');
          setAdvances(await salaryAdvanceApi.getMyAdvances() || []);
        } catch (err) {
          message.error(getErrorMessage(err, 'Không thể thu hồi yêu cầu tạm ứng.'));
        } finally {
          setSaving(false);
        }
      },
    });
  };

  return <div className="space-y-5 pb-12">
    <header className="bg-white border border-slate-200 rounded-2xl p-5 flex items-center justify-between gap-4">
      <div><h2 className="text-xl font-bold text-slate-800">Lương và bảo hiểm của tôi</h2><p className="text-sm text-slate-500 mt-1">Thông tin hợp đồng và các kỳ lương đã được phê duyệt.</p></div>
      <Button onClick={load} loading={loading}>Tải lại</Button>
    </header>
    {error && <Alert type="error" showIcon message={error} />}
    {[
      ['Quyết định lương', 'salaryDecisions', salaryColumns],
      ['Phụ cấp theo vai trò hệ thống', 'titleAllowances', allowanceColumns],
      ['Tham gia bảo hiểm', 'insuranceEnrollments', insuranceColumns],
      ['Phiếu lương đã duyệt', 'approvedPayrollSlips', slipColumns],
    ].map(([title, key, columns]) => <section key={key} className="bg-white border border-slate-200 rounded-2xl p-5 space-y-3">
      <h3 className="font-bold text-slate-800">{title}</h3>
      <Table
        rowKey={(row) => row.id || `${row.year}-${row.month}-${row.revisionId}`}
        loading={loading}
        columns={columns}
        dataSource={data?.[key] || []}
        pagination={{ pageSize: 5 }}
        scroll={{ x: 720 }}
        size="small"
        onRow={key === 'approvedPayrollSlips' ? (record) => ({
          onClick: () => {
            if (record?.revisionId) setSelectedSlipTarget({ type: 'revision', id: record.revisionId });
            else if (record?.id) setSelectedSlipTarget({ type: 'line', id: record.id });
          },
          className: 'cursor-pointer',
        }) : undefined}
        locale={{ emptyText: 'Chưa có dữ liệu' }}
      />
    </section>)}
    <section className="bg-white border border-slate-200 rounded-2xl p-5 space-y-4">
      <div><h3 className="font-bold text-slate-800">Chi tiết phiếu lương theo kỳ</h3><p className="text-sm text-slate-500">Chỉ hiển thị bản lương đã được phê duyệt trong kỳ được chọn.</p></div>
      <div className="flex flex-wrap gap-2"><Select aria-label="Chọn tháng phiếu lương" value={slipMonth} onChange={setSlipMonth} className="w-32" options={Array.from({ length: 12 }, (_, index) => ({ value: index + 1, label: `Tháng ${index + 1}` }))} /><Select aria-label="Chọn năm phiếu lương" value={slipYear} onChange={setSlipYear} className="w-28" options={Array.from({ length: 5 }, (_, index) => ({ value: dayjs().year() - 2 + index, label: String(dayjs().year() - 2 + index) }))} /></div>
      <Table
        rowKey="id"
        loading={slipLoading}
        columns={slipDetailColumns}
        dataSource={slipLines}
        pagination={{ pageSize: 5 }}
        scroll={{ x: 820 }}
        size="small"
        onRow={(record) => ({
          onClick: () => { if (record?.id) setSelectedSlipTarget({ type: 'line', id: record.id }); },
          className: 'cursor-pointer',
        })}
        locale={{ emptyText: 'Kỳ này chưa có phiếu lương được phê duyệt' }}
      />
    </section>
    <section className="bg-white border border-slate-200 rounded-2xl p-5 space-y-4">
      <div><h3 className="font-bold text-slate-800">Tạm ứng lương của tôi</h3><p className="text-sm text-slate-500">Gửi yêu cầu cho kỳ lương, theo dõi phê duyệt và kết quả chuyển tiền từ ngân hàng.</p></div>
      <Table rowKey="id" loading={loading} columns={advanceColumns} dataSource={advances} pagination={{ pageSize: 5 }} scroll={{ x: 600 }} size="small" locale={{ emptyText: 'Chưa có yêu cầu tạm ứng' }} />
      {canSubmitAdvance && <Form form={form} layout="vertical" onFinish={requestAdvance} className="border-t border-slate-100 pt-4">
        <h4 className="mb-3 font-semibold text-sm">Gửi yêu cầu mới</h4>
        <div className="grid grid-cols-1 gap-x-4 md:grid-cols-3">
          <Form.Item name="month" label="Tháng" rules={[{ required: true, message: 'Chọn tháng' }]} initialValue={dayjs().month() + 1}><Select options={Array.from({ length: 12 }, (_, index) => ({ value: index + 1, label: `Tháng ${index + 1}` }))} /></Form.Item>
          <Form.Item name="year" label="Năm" rules={[{ required: true, message: 'Chọn năm' }]} initialValue={dayjs().year()}><InputNumber style={{ width: '100%' }} min={2020} max={dayjs().year() + 1} precision={0} /></Form.Item>
          {advancePolicy && <Form.Item name="amount" label="Số tiền (đ)" rules={[{ required: true, message: 'Nhập số tiền' }, { validator: (_, value) => value && advancePolicy && value > advancePolicy.maxPerRequest ? Promise.reject(new Error(`Số tiền vượt hạn mức mỗi đơn (tối đa ${money(advancePolicy.maxPerRequest)}).`)) : Promise.resolve() }]}><InputNumber style={{ width: '100%' }} min={1} precision={0} formatter={formatVndInput} parser={parseVndInput} placeholder="VD: 2,000,000" /></Form.Item>}
        </div>
        {policyLoading ? <p className="mb-3 text-sm text-slate-500">Đang tải chính sách tạm ứng của kỳ...</p> : policyError ? <Alert className="mb-3" type="error" showIcon message={policyError} /> : advancePolicy ? <>
          <div className="mb-3 rounded-lg border border-indigo-100 bg-indigo-50 p-3 text-sm text-slate-700"><p>Hạn mức mỗi đơn: <strong>{money(advancePolicy.maxPerRequest)}</strong> · Tối đa mỗi tháng: <strong>{money(advancePolicy.maxPerMonth)}</strong></p><p className="mt-1 break-words" title={advancePolicy.sourceNote}>Căn cứ: {advancePolicy.sourceNote}</p></div>
          <Form.Item name="reason" label="Lý do"><Input.TextArea rows={2} maxLength={1000} /></Form.Item>
          <Button type="primary" htmlType="submit" loading={saving}>Gửi yêu cầu tạm ứng</Button>
        </> : <Alert className="mb-3" type="warning" showIcon message="Kỳ này chưa có chính sách tạm ứng. Chưa thể gửi yêu cầu." />}
      </Form>}
    </section>
    <PayrollPayslipDetailModal
      open={Boolean(selectedSlipTarget)}
      fetchDetail={selectedSlipTarget ? fetchMySlipDetail : undefined}
      onClose={() => setSelectedSlipTarget(null)}
    />
  </div>;
};

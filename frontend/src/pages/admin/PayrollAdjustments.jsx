import React, { useCallback, useEffect, useMemo, useState } from 'react';
import { Alert, App, Button, DatePicker, Descriptions, Form, Input, InputNumber, Modal, Popconfirm, Select, Table, Tag, Upload } from 'antd';
import { BadgeDollarSign, Plus, RefreshCw, Upload as UploadIcon } from 'lucide-react';
import { compensationApi } from '../../api/compensationApi';
import { payrollAdjustmentApi } from '../../api/payrollAdjustmentApi';
import { getErrorMessage, UI_MESSAGES } from '../../api/axiosClient';
import { useAuth } from '../../context/AuthContext';
import {
  getPayrollAdjustmentCaseKindLabel,
  getPayrollAdjustmentDirectionLabel,
  getPayrollAdjustmentEvidenceKindLabel,
  getPayrollAdjustmentEvidenceStatusLabel,
  getPayrollAdjustmentObligationStateLabel,
  getPayrollAdjustmentOrderStatusLabel,
  getPayrollAdjustmentSourceLabel,
  getPayrollAdjustmentStatusLabel,
  PAYROLL_ADJUSTMENT_EVIDENCE_KIND_OPTIONS,
  getPayrollRevisionStatusLabel,
} from '../../utils/displayLabels';
const money = (value, currency = 'VND') => value == null ? 'Chưa xác định' : new Intl.NumberFormat('vi-VN', { style: 'currency', currency: currency || 'VND', maximumFractionDigits: 0 }).format(Number(value));
const dateTime = (value) => value ? new Date(value).toLocaleString('vi-VN') : 'Chưa xác định';

export const PayrollAdjustments = () => {
  const { message } = App.useApp();
  const { hasPermission } = useAuth();
  const [cases, setCases] = useState([]);
  const [caseId, setCaseId] = useState(null);
  const [runs, setRuns] = useState([]);
  const [runId, setRunId] = useState(null);
  const [settlement, setSettlement] = useState(null);
  const [evidence, setEvidence] = useState([]);
  const [loading, setLoading] = useState(false);
  const [detailLoading, setDetailLoading] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const [createOpen, setCreateOpen] = useState(false);
  const [calculateOpen, setCalculateOpen] = useState(false);
  const [rejectStage, setRejectStage] = useState(null);
  const [rejectReason, setRejectReason] = useState('');
  const [retryOpen, setRetryOpen] = useState(false);
  const [retryReason, setRetryReason] = useState('');
  const [bankOpen, setBankOpen] = useState(false);
  const [bankResult, setBankResult] = useState(null);
  const [evidenceOpen, setEvidenceOpen] = useState(false);
  const [evidenceDecision, setEvidenceDecision] = useState(null);
  const [evidenceDecisionNote, setEvidenceDecisionNote] = useState('');
  const [employeeOptions, setEmployeeOptions] = useState([]);
  const [sourceOptions, setSourceOptions] = useState([]);
  const [sourceLoading, setSourceLoading] = useState(false);
  const [revisionOptions, setRevisionOptions] = useState([]);
  const [revisionLoading, setRevisionLoading] = useState(false);
  const [createForm] = Form.useForm();
  const [calculateForm] = Form.useForm();
  const [evidenceForm] = Form.useForm();
  const createUserId = Form.useWatch('userId', createForm);
  const createMonth = Form.useWatch('month', createForm);
  const createYear = Form.useWatch('year', createForm);
  const createSourceKind = Form.useWatch('sourceKind', createForm);
  const createCaseKind = Form.useWatch('caseKind', createForm);

  const canCreate = hasPermission('payroll:adjustment_create');
  const canHr = hasPermission('payroll:hr_confirm');
  const canApprove = hasPermission('payroll:approve');
  const canCreateObligation = hasPermission('disbursement:create');
  const canSign = hasPermission('disbursement:sign_approve');
  const canExport = hasPermission('payroll:export_unc');
  const canReconcile = hasPermission('payroll:reconcile_paid');
  useEffect(() => {
    if (!canCreate) return undefined;
    let active = true;
    compensationApi.getEmployeeOptions('payroll:adjustment_create')
      .then((options) => {
        if (active) setEmployeeOptions((options || []).map((item) => ({ value: item.id, label: item.fullName })));
      })
      .catch(() => { if (active) setEmployeeOptions([]); });
    return () => { active = false; };
  }, [canCreate]);

  useEffect(() => {
    if (!createUserId || !createMonth || !createYear || !createSourceKind || !createCaseKind) {
      setSourceOptions([]);
      return undefined;
    }
    let active = true;
    setSourceLoading(true);
    const request = createSourceKind === 'SALARY_ADVANCE'
      ? payrollAdjustmentApi.listSalaryAdvanceCandidates(createUserId, createMonth, createYear)
      : payrollAdjustmentApi.listLeaveCandidates(createUserId, createMonth, createYear);
    request.then((items) => {
      if (!active) return;
      setSourceOptions((items || []).map((item) => ({
        value: item.id,
        label: createSourceKind === 'SALARY_ADVANCE'
          ? `${item.userFullName || 'Người lao động'} · ${money(item.amount)} · ${dateTime(item.bankVerifiedAt)}`
          : `${item.userFullName || 'Người lao động'} · ${new Date(item.startDate).toLocaleDateString('vi-VN')} – ${new Date(item.endDate).toLocaleDateString('vi-VN')}`,
      })));
    }).catch(() => { if (active) setSourceOptions([]); })
      .finally(() => { if (active) setSourceLoading(false); });
    return () => { active = false; };
  }, [createUserId, createMonth, createYear, createSourceKind, createCaseKind]);

  const loadCases = useCallback(async () => {
    setLoading(true); setError('');
    try {
      const next = await payrollAdjustmentApi.listCases() || [];
      setCases(next);
      setCaseId((current) => next.some((item) => item.id === current) ? current : next[0]?.id || null);
    } catch (err) { setCases([]); setCaseId(null); setError(getErrorMessage(err, UI_MESSAGES.payroll.loadAdjustmentCasesFailed)); }
    finally { setLoading(false); }
  }, []);
  useEffect(() => { loadCases(); }, [loadCases]);

  const loadRuns = useCallback(async (selectedCaseId) => {
    if (!selectedCaseId) { setRuns([]); setRunId(null); return; }
    setDetailLoading(true);
    try {
      const next = await payrollAdjustmentApi.listRuns(selectedCaseId) || [];
      setRuns(next);
      setRunId((current) => next.some((item) => item.id === current) ? current : next[0]?.id || null);
    } catch (err) { setRuns([]); setRunId(null); message.error(getErrorMessage(err, UI_MESSAGES.payroll.loadAdjustmentRunsFailed)); }
    finally { setDetailLoading(false); }
  }, [message]);
  useEffect(() => { loadRuns(caseId); }, [caseId, loadRuns]);

  const selectedCase = cases.find((item) => item.id === caseId);
  const selectedRun = runs.find((item) => item.id === runId);
  const loadSettlement = useCallback(async (selectedRun) => {
    setSettlement(null); setEvidence([]);
    if (!selectedRun || !['APPROVED', 'SETTLED'].includes(selectedRun.state)) return;
    try {
      const next = await payrollAdjustmentApi.getSettlement(selectedRun.id);
      setSettlement(next || null);
      if (next?.direction === 'RECOVER') setEvidence(await payrollAdjustmentApi.listRecoveryEvidence(selectedRun.id) || []);
    } catch (err) { if (err?.response?.status !== 404) message.error(getErrorMessage(err, UI_MESSAGES.payroll.loadAdjustmentSettlementFailed)); }
  }, [message]);
  useEffect(() => { loadSettlement(selectedRun); }, [selectedRun, loadSettlement]);

  const refreshDetail = async () => { await loadRuns(caseId); await loadCases(); };
  const execute = async (operation, success) => {
    setBusy(true);
    try { await operation(); message.success(success); await refreshDetail(); return true; }
    catch (err) { message.error(getErrorMessage(err, UI_MESSAGES.payroll.adjustmentActionFailed)); return false; }
    finally { setBusy(false); }
  };
  const createCase = async (values) => {
    const completed = await execute(() => payrollAdjustmentApi.createCase(values), 'Đã tạo hồ sơ điều chỉnh.');
    if (completed) { setCreateOpen(false); createForm.resetFields(); }
  };
  const calculate = async ({ comparisonRevisionId }) => {
    const completed = await execute(() => payrollAdjustmentApi.calculate(caseId, comparisonRevisionId), 'Đã tính chênh lệch từ bản lương so sánh.');
    if (completed) { setCalculateOpen(false); calculateForm.resetFields(); }
  };
  const openCalculate = async () => {
    calculateForm.setFieldValue('comparisonRevisionId', undefined);
    setRevisionOptions([]);
    setRevisionLoading(true);
    try {
      const revisions = await payrollAdjustmentApi.listComparisonRevisions(caseId);
      setRevisionOptions((revisions || [])
        .sort((left, right) => (right.revisionNumber || 0) - (left.revisionNumber || 0))
        .map((item) => ({
          value: item.id,
          label: `Bản lương lần ${item.revisionNumber || 1} · Bản công lần ${item.timesheetRevisionNumber || 1} · ${getPayrollRevisionStatusLabel(item.state)}`,
        })));
      setCalculateOpen(true);
    } catch (err) {
      message.error(getErrorMessage(err, UI_MESSAGES.payroll.loadComparisonRevisionsFailed));
    } finally {
      setRevisionLoading(false);
    }
  };
  const reject = async () => {
    if (!rejectReason.trim()) { message.warning('Nhập lý do từ chối.'); return; }
    const operation = rejectStage === 'hr' ? payrollAdjustmentApi.hrReject : payrollAdjustmentApi.directorReject;
    const completed = await execute(() => operation(runId, rejectReason.trim()), 'Đã từ chối lần tính điều chỉnh.');
    if (completed) { setRejectStage(null); setRejectReason(''); }
  };
  const retry = async () => {
    if (!retryReason.trim()) { message.warning('Nhập lý do thử lại.'); return; }
    const completed = await execute(() => payrollAdjustmentApi.retry(runId, retryReason.trim()), 'Đã tạo lần thử lại cho khoản chi.');
    if (completed) { setRetryOpen(false); setRetryReason(''); await loadSettlement(selectedRun); }
  };
  const readBankFile = async (file) => {
    setBankResult(null);
    try {
      const parsed = JSON.parse((await file.text()).replace(/^\uFEFF/, ''));
      if (typeof parsed.payload !== 'string' || !parsed.payload || typeof parsed.signature !== 'string' || !parsed.signature) throw new Error();
      setBankResult({ payload: parsed.payload, signature: parsed.signature });
    } catch { message.error('Tệp phản hồi cần chứa payload và chữ ký hợp lệ.'); }
    return false;
  };
  const receiveBankResult = async () => {
    if (!bankResult) return;
    const completed = await execute(() => payrollAdjustmentApi.receiveBankResult(runId, bankResult.payload, bankResult.signature), 'Đã xác minh và ghi nhận phản hồi ngân hàng.');
    if (completed) { setBankOpen(false); setBankResult(null); await loadSettlement(selectedRun); }
  };
  const reportEvidence = async (values) => {
    const payload = {
      ...values,
      recoveredAmount: settlement.amount,
      currency: settlement.currency,
      occurredAt: values.occurredAt.toISOString(),
    };
    const completed = await execute(() => payrollAdjustmentApi.reportRecoveryEvidence(runId, payload), 'Đã ghi nhận chứng từ thu hồi để chờ xác minh.');
    if (completed) { setEvidenceOpen(false); evidenceForm.resetFields(); await loadSettlement(selectedRun); }
  };
  const decideRecoveryEvidence = async () => {
    const note = evidenceDecisionNote.trim();
    if (!note) { message.warning('Nhập ghi chú xác minh hoặc lý do từ chối.'); return; }
    const operation = evidenceDecision.action === 'verify'
      ? payrollAdjustmentApi.verifyRecoveryEvidence
      : payrollAdjustmentApi.rejectRecoveryEvidence;
    const completed = await execute(
      () => operation(runId, evidenceDecision.evidence.id, note),
      evidenceDecision.action === 'verify' ? 'Đã xác minh chứng từ thu hồi.' : 'Đã từ chối chứng từ thu hồi.',
    );
    if (completed) {
      setEvidenceDecision(null);
      setEvidenceDecisionNote('');
      await loadSettlement(selectedRun);
    }
  };

  const caseOptions = useMemo(() => cases.map((item, index) => ({ value: item.id, label: `${item.userFullName || `Hồ sơ ${index + 1}`} · ${getPayrollAdjustmentStatusLabel(item.status)}` })), [cases]);
  const runOptions = useMemo(() => runs.map((item) => ({ value: item.id, label: `Lần tính ${item.attemptNo || 1} · ${getPayrollAdjustmentStatusLabel(item.state)}` })), [runs]);
  const caseColumns = [
    { title: 'Người lao động', dataIndex: 'userFullName', render: (value) => value || 'Chưa xác định' },
    { title: 'Nguồn điều chỉnh', dataIndex: 'sourceKind', render: getPayrollAdjustmentSourceLabel },
    { title: 'Tình huống', dataIndex: 'caseKind', render: getPayrollAdjustmentCaseKindLabel },
    { title: 'Lý do', dataIndex: 'reason', render: (value) => <span className="block max-w-80 truncate" title={value}>{value || 'Không có lý do'}</span> },
    { title: 'Trạng thái', dataIndex: 'status', render: (value) => <Tag>{getPayrollAdjustmentStatusLabel(value)}</Tag> },
    { title: 'Ngày tạo', dataIndex: 'createdAt', render: dateTime },
  ];

  return <div className="space-y-5 pb-12">
    <header className="flex flex-col gap-4 rounded-2xl border border-slate-200 bg-white p-5 sm:flex-row sm:items-center sm:justify-between">
      <div><h1 className="flex items-center gap-2 text-xl font-bold text-slate-800"><BadgeDollarSign size={22} className="text-indigo-600" />Kỳ điều chỉnh lương</h1><p className="mt-1 text-sm text-slate-500">Tính, phê duyệt và tất toán chênh lệch có chứng cứ mà không sửa kỳ lương gốc.</p></div>
      <div className="flex gap-2">{canCreate && <Button type="primary" icon={<Plus size={15} />} onClick={() => { createForm.setFieldsValue({ sourceKind: 'LEAVE', caseKind: 'CANCEL_APPROVED' }); setCreateOpen(true); }}>Tạo hồ sơ</Button>}<Button icon={<RefreshCw size={15} />} onClick={loadCases} loading={loading}>Tải lại</Button></div>
    </header>
    <Alert type="info" showIcon message="Số tiền chênh lệch được hệ thống tính từ các phiên bản có chứng cứ." description="Không nhập số tiền thủ công; khoản chi chỉ hoàn tất sau phản hồi ngân hàng hợp lệ, khoản thu hồi chờ chứng từ được xác minh." />
    {error && <Alert type="error" showIcon message={error} action={<Button size="small" onClick={loadCases}>Thử lại</Button>} />}
    <section className="space-y-4 rounded-2xl border border-slate-200 bg-white p-5">
      <div className="flex flex-wrap items-center gap-3"><h2 className="font-bold text-slate-800">Hồ sơ điều chỉnh</h2><Select className="w-80 max-w-full" placeholder="Chọn hồ sơ" value={caseId} onChange={setCaseId} options={caseOptions} /></div>
      <Table rowKey="id" loading={loading} columns={caseColumns} dataSource={cases} onRow={(record) => ({ onClick: () => setCaseId(record.id), className: 'cursor-pointer' })} pagination={{ pageSize: 8 }} scroll={{ x: 800 }} locale={{ emptyText: error ? 'Chưa thể tải dữ liệu' : 'Chưa có hồ sơ trong phạm vi được xem' }} />
    </section>
    {selectedCase && <section className="space-y-4 rounded-2xl border border-slate-200 bg-white p-5">
      <div className="flex flex-wrap items-center gap-3"><h2 className="font-bold text-slate-800">Các lần tính chênh lệch</h2><Select className="w-72 max-w-full" placeholder="Chọn lần tính" value={runId} onChange={setRunId} options={runOptions} />{canCreate && selectedCase.status === 'AWAITING_CALCULATION' && <Button loading={revisionLoading} onClick={openCalculate}>Tính chênh lệch</Button>}</div>
      {selectedCase.caseKind === 'CANCEL_APPROVED' && selectedCase.status === 'AWAITING_CALCULATION' && <Alert type="warning" showIcon message="Hồ sơ đã mở đường hủy đơn được duyệt." description="Người lao động cần hoàn tất yêu cầu hủy đơn trước khi Nhân sự tính chênh lệch. Backend sẽ kiểm tra quyết định hủy và phiên bản bảng công mới." />}
      {selectedCase.sourceKind === 'SALARY_ADVANCE' && selectedCase.status === 'AWAITING_CALCULATION' && <Alert type="info" showIcon message="Tạm ứng đã có sự kiện ngân hàng được xác minh." description="Tính lại bản lương so sánh để tạo khoản thu hồi theo đúng chuỗi Nhân sự xác nhận → Giám đốc duyệt → Kế toán thu hồi." />}
      {!selectedRun && !detailLoading && <Alert type="info" showIcon message="Hồ sơ chưa có lần tính chênh lệch." />}
      {selectedRun && <>
        <Descriptions bordered size="small" column={{ xs: 1, md: 2, lg: 3 }}>
          <Descriptions.Item label="Trạng thái"><Tag>{getPayrollAdjustmentStatusLabel(selectedRun.state)}</Tag></Descriptions.Item>
          <Descriptions.Item label="Lần tính">{selectedRun.attemptNo || 1}</Descriptions.Item>
          <Descriptions.Item label="Chênh lệch"><strong>{money(selectedRun.deltaAmount, selectedRun.currency)}</strong></Descriptions.Item>
          <Descriptions.Item label="Lương gốc">{money(selectedRun.originalNetSalary, selectedRun.currency)}</Descriptions.Item>
          <Descriptions.Item label="Lương so sánh">{money(selectedRun.comparisonNetSalary, selectedRun.currency)}</Descriptions.Item>
          <Descriptions.Item label="Ngày tạo">{dateTime(selectedRun.createdAt)}</Descriptions.Item>
          {selectedRun.rejectionReason && <Descriptions.Item label="Lý do từ chối" span={3}>{selectedRun.rejectionReason}</Descriptions.Item>}
        </Descriptions>
        <div className="flex flex-wrap gap-2">
          {canHr && selectedRun.state === 'CALCULATED' && <Popconfirm title="Xác nhận kết quả chênh lệch đã được Nhân sự kiểm tra?" onConfirm={() => execute(() => payrollAdjustmentApi.hrConfirm(runId), 'Nhân sự đã xác nhận lần tính.')}><Button type="primary" loading={busy}>Nhân sự xác nhận</Button></Popconfirm>}
          {canHr && selectedRun.state === 'CALCULATED' && <Button danger onClick={() => setRejectStage('hr')}>Nhân sự từ chối</Button>}
          {canApprove && selectedRun.state === 'HR_CONFIRMED' && <Popconfirm title="Phê duyệt khoản chênh lệch đã được Nhân sự xác nhận?" onConfirm={() => execute(() => payrollAdjustmentApi.approve(runId), 'Đã phê duyệt lần tính điều chỉnh.')}><Button type="primary" loading={busy}>Giám đốc phê duyệt</Button></Popconfirm>}
          {canApprove && selectedRun.state === 'HR_CONFIRMED' && <Button danger onClick={() => setRejectStage('director')}>Giám đốc từ chối</Button>}
          {canCreateObligation && selectedRun.state === 'APPROVED' && !settlement && <Popconfirm title="Tạo nghĩa vụ chi hoặc thu hồi từ chênh lệch đã duyệt?" onConfirm={() => execute(() => payrollAdjustmentApi.createObligation(runId), 'Đã tạo nghĩa vụ tất toán.').then(() => loadSettlement(selectedRun))}><Button loading={busy}>Tạo nghĩa vụ</Button></Popconfirm>}
        </div>
      </>}
    </section>}
    {settlement && <section className="space-y-4 rounded-2xl border border-slate-200 bg-white p-5">
      <h2 className="font-bold text-slate-800">Tất toán chênh lệch</h2>
      <Descriptions bordered size="small" column={{ xs: 1, md: 2, lg: 3 }}>
        <Descriptions.Item label="Hướng xử lý">{getPayrollAdjustmentDirectionLabel(settlement.direction)}</Descriptions.Item>
        <Descriptions.Item label="Số tiền"><strong>{money(settlement.amount, settlement.currency)}</strong></Descriptions.Item>
        <Descriptions.Item label="Nghĩa vụ">{getPayrollAdjustmentObligationStateLabel(settlement.obligationState)}</Descriptions.Item>
        {settlement.orderStatus && <Descriptions.Item label="Lệnh chi">{getPayrollAdjustmentOrderStatusLabel(settlement.orderStatus)}</Descriptions.Item>}
        {settlement.recipientName && <Descriptions.Item label="Người nhận">{settlement.recipientName}</Descriptions.Item>}
        {settlement.recipientBankName && <Descriptions.Item label="Ngân hàng">{settlement.recipientBankName} · {settlement.recipientMaskedAccountNumber || 'Chưa xác định'}</Descriptions.Item>}
        {settlement.failureReason && <Descriptions.Item label="Lý do thất bại" span={3}>{settlement.failureReason}</Descriptions.Item>}
      </Descriptions>
      <div className="flex flex-wrap gap-2">
        {settlement.direction === 'PAY' && canSign && settlement.orderStatus === 'DRAFT' && <Popconfirm title="Ký lệnh chi điều chỉnh này?" onConfirm={() => execute(() => payrollAdjustmentApi.sign(runId), 'Đã ký lệnh chi.').then(() => loadSettlement(selectedRun))}><Button loading={busy}>Ký lệnh</Button></Popconfirm>}
        {settlement.direction === 'PAY' && canExport && settlement.orderStatus === 'SIGNED' && <Popconfirm title="Xuất lệnh để gửi ngân hàng và chờ đối soát?" onConfirm={() => execute(() => payrollAdjustmentApi.exportUnc(runId), 'Đã xuất lệnh chờ đối soát.').then(() => loadSettlement(selectedRun))}><Button loading={busy}>Xuất lệnh ngân hàng</Button></Popconfirm>}
        {settlement.direction === 'PAY' && canReconcile && settlement.orderStatus === 'EXPORTED' && <Button onClick={() => setBankOpen(true)}>Nhận phản hồi ngân hàng</Button>}
        {settlement.direction === 'PAY' && canCreateObligation && settlement.orderStatus === 'FAILED' && <Button onClick={() => setRetryOpen(true)}>Thử lại khoản chi</Button>}
        {settlement.direction === 'RECOVER' && settlement.obligationState === 'PENDING' && canReconcile && <Button onClick={() => setEvidenceOpen(true)}>Ghi nhận chứng từ thu hồi</Button>}
      </div>
      {settlement.direction === 'RECOVER' && <Table rowKey="id" size="small" dataSource={evidence} pagination={false} locale={{ emptyText: 'Chưa có chứng từ thu hồi' }} columns={[
        { title: 'Loại chứng từ', dataIndex: 'kind', render: getPayrollAdjustmentEvidenceKindLabel },
        { title: 'Tham chiếu', dataIndex: 'referenceCode', render: (value) => <span title={value}>{value || 'Chưa xác định'}</span> },
        { title: 'Số tiền', dataIndex: 'recoveredAmount', render: (value, item) => money(value, item.currency) },
        { title: 'Ngày thu hồi', dataIndex: 'occurredAt', render: dateTime },
        { title: 'Trạng thái', dataIndex: 'status', render: getPayrollAdjustmentEvidenceStatusLabel },
        { title: 'Thời điểm ghi nhận', dataIndex: 'reportedAt', render: dateTime },
        { title: 'Ghi chú xác minh', dataIndex: 'verificationNote', render: (value) => <span className="block max-w-64 truncate" title={value}>{value || 'Chưa có'}</span> },
        { title: 'Thao tác', key: 'actions', render: (_, item) => canReconcile && settlement.obligationState === 'PENDING' && item.status === 'UNVERIFIED' ? <div className="flex gap-2"><Button size="small" type="primary" onClick={() => setEvidenceDecision({ evidence: item, action: 'verify' })}>Xác minh</Button><Button size="small" danger onClick={() => setEvidenceDecision({ evidence: item, action: 'reject' })}>Từ chối</Button></div> : null },
      ]} />}
    </section>}

    <Modal title="Tạo hồ sơ điều chỉnh" open={createOpen} footer={null} onCancel={() => { setCreateOpen(false); createForm.resetFields(); setSourceOptions([]); }}><Alert className="mb-4" type="info" showIcon message="Đơn đến muộn được tạo hồ sơ tự động. Màn này dùng cho hủy đơn đã duyệt hoặc kết quả tạm ứng ngân hàng đến sau khi đã chi lương." /><Form form={createForm} layout="vertical" onFinish={createCase} onValuesChange={(changed) => { if (['userId', 'month', 'year', 'sourceKind'].some((key) => key in changed)) createForm.setFieldValue('sourceId', undefined); if (changed.sourceKind) createForm.setFieldValue('caseKind', changed.sourceKind === 'SALARY_ADVANCE' ? 'LATE_BANK_RESULT' : 'CANCEL_APPROVED'); }}><Form.Item name="userId" label="Người lao động" rules={[{ required: true, message: 'Chọn người lao động.' }]}><Select showSearch optionFilterProp="label" placeholder="Chọn theo họ tên" options={employeeOptions} /></Form.Item><div className="grid grid-cols-2 gap-3"><Form.Item name="month" label="Tháng" rules={[{ required: true, message: 'Chọn tháng.' }]}><InputNumber className="w-full" min={1} max={12} /></Form.Item><Form.Item name="year" label="Năm" rules={[{ required: true, message: 'Chọn năm.' }]}><InputNumber className="w-full" min={2000} max={2100} /></Form.Item></div><Form.Item name="sourceKind" label="Nguồn điều chỉnh" rules={[{ required: true }]}><Select options={[{ value: 'LEAVE', label: getPayrollAdjustmentSourceLabel('LEAVE') }, { value: 'SALARY_ADVANCE', label: getPayrollAdjustmentSourceLabel('SALARY_ADVANCE') }]} /></Form.Item><Form.Item name="caseKind" label="Tình huống" rules={[{ required: true }]}><Select disabled options={[{ value: createCaseKind, label: getPayrollAdjustmentCaseKindLabel(createCaseKind) }]} /></Form.Item><Form.Item name="sourceId" label="Nguồn đã xác minh" rules={[{ required: true, message: 'Chọn nguồn hợp lệ.' }]} extra={!sourceLoading && createUserId && createMonth && createYear && sourceOptions.length === 0 ? 'Không có nguồn phù hợp trong kỳ và phạm vi được phân quyền.' : undefined}><Select showSearch optionFilterProp="label" loading={sourceLoading} disabled={!createCaseKind || sourceLoading} placeholder="Chọn theo người và thời gian" options={sourceOptions} /></Form.Item><Form.Item name="reason" label="Lý do" rules={[{ required: true, message: 'Nhập lý do tạo hồ sơ.' }]}><Input.TextArea rows={3} maxLength={500} showCount /></Form.Item><Button type="primary" htmlType="submit" loading={busy} block>Tạo hồ sơ</Button></Form></Modal>
    <Modal title="Tính chênh lệch" open={calculateOpen} footer={null} onCancel={() => { setCalculateOpen(false); calculateForm.resetFields(); setRevisionOptions([]); }}><Alert className="mb-4" type="info" showIcon message="Danh sách chỉ gồm bản lương so sánh đủ điều kiện do backend xác định từ bảng công mới đã khóa." /><Form form={calculateForm} layout="vertical" onFinish={calculate}><Form.Item name="comparisonRevisionId" label="Bản lương so sánh" rules={[{ required: true, message: 'Chọn bản lương so sánh.' }]} extra={!revisionLoading && revisionOptions.length === 0 ? 'Chưa có bản lương so sánh đủ điều kiện.' : undefined}><Select loading={revisionLoading} disabled={revisionLoading || revisionOptions.length === 0} placeholder="Chọn theo lần tính và bản công" options={revisionOptions} /></Form.Item><Button type="primary" htmlType="submit" loading={busy} block>Tính chênh lệch</Button></Form></Modal>
    <Modal title="Từ chối lần tính điều chỉnh" open={Boolean(rejectStage)} onOk={reject} okText="Từ chối" okButtonProps={{ danger: true, loading: busy }} onCancel={() => { setRejectStage(null); setRejectReason(''); }}><Input.TextArea rows={4} value={rejectReason} onChange={(event) => setRejectReason(event.target.value)} maxLength={500} showCount placeholder="Nêu rõ nội dung cần sửa hoặc tính lại" /></Modal>
    <Modal title="Thử lại khoản chi" open={retryOpen} onOk={retry} okText="Tạo lần thử lại" confirmLoading={busy} onCancel={() => { setRetryOpen(false); setRetryReason(''); }}><Input.TextArea rows={3} value={retryReason} onChange={(event) => setRetryReason(event.target.value)} maxLength={500} showCount placeholder="Lý do thử lại sau khi đã đối chiếu khoản thất bại" /></Modal>
    <Modal title="Phản hồi ngân hàng đã ký" open={bankOpen} onOk={receiveBankResult} okText="Xác minh phản hồi" okButtonProps={{ disabled: !bankResult, loading: busy }} onCancel={() => { setBankOpen(false); setBankResult(null); }}><Alert className="mb-4" type="warning" showIcon message="Chỉ tải phản hồi nhận trực tiếp từ kênh ngân hàng tin cậy." /><Upload accept="application/json,.json" maxCount={1} beforeUpload={readBankFile} onRemove={() => setBankResult(null)}><Button icon={<UploadIcon size={15} />}>Chọn tệp JSON</Button></Upload></Modal>
    <Modal title="Ghi nhận chứng từ thu hồi" open={evidenceOpen} footer={null} onCancel={() => { setEvidenceOpen(false); evidenceForm.resetFields(); }}><Form form={evidenceForm} layout="vertical" onFinish={reportEvidence}><Alert className="mb-4" type="info" showIcon message={`Số tiền cần thu hồi: ${money(settlement?.amount, settlement?.currency)}`} description="Số tiền và loại tiền lấy từ nghĩa vụ đã duyệt, không nhập lại thủ công." /><Form.Item name="kind" label="Loại chứng từ" rules={[{ required: true }]}><Select options={PAYROLL_ADJUSTMENT_EVIDENCE_KIND_OPTIONS} /></Form.Item><Form.Item name="occurredAt" label="Thời điểm thu hồi" rules={[{ required: true, message: 'Chọn thời điểm tiền được thu hồi.' }]}><DatePicker showTime format="DD/MM/YYYY HH:mm" className="w-full" placeholder="Chọn ngày và giờ" /></Form.Item><Form.Item name="referenceCode" label="Mã tham chiếu" rules={[{ required: true }]}><Input maxLength={150} /></Form.Item><Form.Item name="documentSha256" label="Dấu vân tay SHA-256 của chứng từ" rules={[{ required: true }, { pattern: /^[0-9a-fA-F]{64}$/, message: 'Nhập đúng 64 ký tự thập lục phân.' }]}><Input maxLength={64} /></Form.Item><Form.Item name="note" label="Ghi chú"><Input.TextArea rows={3} maxLength={500} showCount /></Form.Item><Button type="primary" htmlType="submit" loading={busy} block>Ghi nhận chứng từ</Button></Form></Modal>
    <Modal title={evidenceDecision?.action === 'verify' ? 'Xác minh chứng từ thu hồi' : 'Từ chối chứng từ thu hồi'} open={Boolean(evidenceDecision)} okText={evidenceDecision?.action === 'verify' ? 'Xác minh' : 'Từ chối'} okButtonProps={{ danger: evidenceDecision?.action === 'reject', loading: busy }} onOk={decideRecoveryEvidence} onCancel={() => { setEvidenceDecision(null); setEvidenceDecisionNote(''); }}><Alert className="mb-4" type={evidenceDecision?.action === 'verify' ? 'warning' : 'info'} showIcon message="Người ghi nhận chứng từ không được tự xác minh chứng từ của mình." /><Input.TextArea rows={4} value={evidenceDecisionNote} onChange={(event) => setEvidenceDecisionNote(event.target.value)} maxLength={500} showCount placeholder={evidenceDecision?.action === 'verify' ? 'Ghi căn cứ đã đối chiếu chứng từ' : 'Nêu rõ lý do từ chối chứng từ'} /></Modal>
  </div>;
};

import React, { useCallback, useEffect, useState } from 'react';
import { Alert, App, Button, Input, Modal, Popconfirm, Progress, Select, Table, Tag } from 'antd';
import dayjs from 'dayjs';
import { disbursementApi } from '../../api/disbursementApi';
import { payrollWorkflowApi } from '../../api/payrollWorkflowApi';
import { getErrorMessage, UI_MESSAGES } from '../../api/axiosClient';
import { useAuth } from '../../context/AuthContext';
import {
  getBankReconciliationItemStatusLabel,
  getBankReconciliationJobStatusLabel,
  getDisbursementItemStatusLabel,
  getDisbursementStatusLabel,
  getPayrollRevisionStatusLabel,
} from '../../utils/displayLabels';

const money = (value) => `${Number(value || 0).toLocaleString('vi-VN')} đ`;
const RECONCILIATION_JOB_TAG_COLORS = {
  WAITING_BANK: 'processing',
  QUEUED: 'processing',
  PROCESSING: 'processing',
  COMPLETED: 'success',
  COMPLETED_WITH_ERRORS: 'warning',
  FAILED: 'error',
};
const isActiveJob = (job) => job?.status === 'WAITING_BANK' || job?.status === 'QUEUED' || job?.status === 'PROCESSING';
const isValidSignedEntry = (entry) => entry
  && typeof entry.payload === 'string' && entry.payload && entry.payload.length <= 10000
  && typeof entry.signature === 'string' && entry.signature.trim() && entry.signature.length <= 2000;

export const Disbursements = () => {
  const { message } = App.useApp();
  const { hasPermission } = useAuth();
  const today = dayjs();
  const [month, setMonth] = useState(today.month() + 1);
  const [year, setYear] = useState(today.year());
  const [revisions, setRevisions] = useState([]);
  const [revisionId, setRevisionId] = useState(null);
  const [order, setOrder] = useState(null);
  const [items, setItems] = useState([]);
  const [reconciliationJobs, setReconciliationJobs] = useState([]);
  const [loading, setLoading] = useState(false);
  const [orderLoading, setOrderLoading] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const [bankResultOpen, setBankResultOpen] = useState(false);
  const [bankResult, setBankResult] = useState(null);
  const [bankFileName, setBankFileName] = useState('');
  const [retryOpen, setRetryOpen] = useState(false);
  const [retryReason, setRetryReason] = useState('');
  const [signingKeyChecked, setSigningKeyChecked] = useState(false);
  const [hasSigningKey, setHasSigningKey] = useState(false);
  const canCreate = hasPermission('disbursement:create');
  const canSign = hasPermission('disbursement:sign_approve');
  const canInitializeKey = hasPermission('bank:config');
  const canExport = hasPermission('payroll:export_unc');
  const canReconcile = hasPermission('payroll:reconcile_paid');
  const canReadItems = hasPermission('payroll:read_all') || canCreate || canSign || canExport || canReconcile;

  useEffect(() => {
    if (!canInitializeKey) return undefined;
    let active = true;
    disbursementApi.getSigningKeyStatus()
      .then((res) => {
        if (active) {
          setHasSigningKey(Boolean(res?.publicKeyPem || res?.keyId));
          setSigningKeyChecked(true);
        }
      })
      .catch(() => {
        if (active) {
          setHasSigningKey(false);
          setSigningKeyChecked(true);
        }
      });
    return () => { active = false; };
  }, [canInitializeKey]);

  const loadPeriod = useCallback(async () => {
    setLoading(true);
    setError('');
    setOrder(null);
    setItems([]);
    try {
      const period = await payrollWorkflowApi.getPeriod(month, year);
      const eligible = (period?.revisions || []).filter((item) => ['APPROVED', 'PAID'].includes(item.state));
      setRevisions(eligible);
      setRevisionId((current) => eligible.some((item) => item.id === current) ? current : eligible[0]?.id || null);
    } catch (err) {
      setRevisions([]);
      setRevisionId(null);
      if (err?.response?.status !== 404) {
        setError(getErrorMessage(err, UI_MESSAGES.disbursement.loadPeriodFailed));
      }
    } finally { setLoading(false); }
  }, [month, year]);
  useEffect(() => { loadPeriod(); }, [loadPeriod]);

  const loadOrder = useCallback(async (id) => {
    if (!id) { setOrder(null); setItems([]); setReconciliationJobs([]); return; }
    setOrderLoading(true);
    try {
      const found = await disbursementApi.getByRevision(id);
      setOrder(found?.id ? found : null);
      if (found?.id && canReadItems) {
        const [nextItems, nextJobs] = await Promise.all([
          disbursementApi.getItems(found.id),
          disbursementApi.getReconciliationJobs(found.id).catch(() => []),
        ]);
        setItems(Array.isArray(nextItems) ? nextItems : []);
        setReconciliationJobs(Array.isArray(nextJobs) ? nextJobs : []);
      } else {
        setItems([]);
        setReconciliationJobs([]);
      }
    } catch (err) {
      setOrder(null);
      setItems([]);
      setReconciliationJobs([]);
      if (err?.response?.status !== 404) message.error(getErrorMessage(err, UI_MESSAGES.disbursement.loadOrderFailed));
    } finally { setOrderLoading(false); }
  }, [canReadItems, message]);
  useEffect(() => { loadOrder(revisionId); }, [revisionId, loadOrder]);

  const hasActiveReconciliationJob = reconciliationJobs.some(isActiveJob);
  useEffect(() => {
    if (!order?.id || !hasActiveReconciliationJob) return undefined;
    let cancelled = false;
    const timer = window.setInterval(async () => {
      try {
        const jobs = await disbursementApi.getReconciliationJobs(order.id);
        if (cancelled) return;
        const normalized = Array.isArray(jobs) ? jobs : [];
        setReconciliationJobs(normalized);
        if (!normalized.some(isActiveJob)) {
          await Promise.all([loadOrder(revisionId), loadPeriod()]);
        }
      } catch {
        // Bỏ qua lỗi polling tạm thời; lượt kế tiếp sẽ thử lại
      }
    }, 2000);
    return () => {
      cancelled = true;
      window.clearInterval(timer);
    };
  }, [order?.id, hasActiveReconciliationJob, revisionId, loadOrder, loadPeriod]);

  const selectedRevision = revisions.find((item) => item.id === revisionId);
  const execute = async (operation, success, { refreshPeriod = false } = {}) => {
    setBusy(true);
    try {
      await operation();
      message.success(success);
      if (refreshPeriod) {
        await Promise.all([loadOrder(revisionId), loadPeriod()]);
      } else {
        await loadOrder(revisionId);
      }
      return true;
    } catch (err) { message.error(getErrorMessage(err, UI_MESSAGES.disbursement.actionFailed)); return false; }
    finally { setBusy(false); }
  };
  const readBankResultFile = async (file) => {
    setBankResult(null);
    setBankFileName('');
    if (!file) return;
    try {
      const parsed = JSON.parse((await file.text()).replace(/^\uFEFF/, ''));
      if (Array.isArray(parsed?.items)) {
        if (parsed.items.length === 0 || parsed.items.length > 5000 || !parsed.items.every(isValidSignedEntry)) {
          throw new Error('Tệp lô cần danh sách items (1–5000 khoản), mỗi khoản gồm payload và signature hợp lệ.');
        }
        setBankResult({ mode: 'batch', items: parsed.items });
        setBankFileName(file.name);
        return;
      }
      if (!isValidSignedEntry(parsed)) {
        throw new Error('Tệp cần chứa payload và signature hợp lệ, hoặc danh sách items theo chuẩn đối soát ngân hàng.');
      }
      setBankResult({ mode: 'single', payload: parsed.payload, signature: parsed.signature });
      setBankFileName(file.name);
    } catch (err) { message.error(getErrorMessage(err, UI_MESSAGES.disbursement.readBankFileFailed)); }
  };
  const receiveBankResult = async () => {
    if (!bankResult || !order) return;
    if (bankResult.mode === 'batch') {
      setBusy(true);
      try {
        await disbursementApi.submitBankResultBatch(order.id, bankFileName, bankResult.items);
        message.success('Đã đưa tệp đối soát vào hàng đợi xử lý bất đồng bộ.');
        closeBankResult();
        await loadOrder(revisionId);
      } catch (err) {
        message.error(getErrorMessage(err, UI_MESSAGES.disbursement.actionFailed));
      } finally {
        setBusy(false);
      }
      return;
    }
    const completed = await execute(() => disbursementApi.receiveSignedBankResult(order.id, bankResult.payload, bankResult.signature), 'Đã xác minh và ghi nhận phản hồi ngân hàng.', { refreshPeriod: true });
    if (completed) closeBankResult();
  };
  const closeBankResult = () => {
    setBankResultOpen(false);
    setBankResult(null);
    setBankFileName('');
  };
  const retry = async () => {
    if (!retryReason.trim()) { message.warning('Nhập lý do thử lại lệnh chi.'); return; }
    const completed = await execute(() => disbursementApi.retry(order.id, retryReason.trim()), 'Đã tạo lần thử lại lệnh chi.');
    if (completed) { setRetryOpen(false); setRetryReason(''); }
  };

  const itemColumns = [
    { title: 'Người nhận', key: 'recipient', render: (_, item) => <div><div className="font-medium" title={item.recipientName}>{item.recipientName || 'Chưa xác định'}</div><div className="text-xs text-slate-500" title={item.recipientAccountName}>{item.recipientAccountName || 'Chưa xác định'}</div></div> },
    { title: 'Tài khoản nhận', key: 'account', render: (_, item) => <div><div title={item.recipientBankName}>{item.recipientBankName || 'Chưa xác định'}</div><div className="text-xs text-slate-500" title={item.recipientMaskedAccountNumber}>{item.recipientMaskedAccountNumber || (item.recipientAccountLast4 ? `•••• ${item.recipientAccountLast4}` : 'Chưa xác định')}</div></div> },
    { title: 'Số tiền', dataIndex: 'amount', key: 'amount', render: money },
    { title: 'Lần chi', dataIndex: 'activeAttempt', key: 'activeAttempt', render: (value) => value ? 'Lần hiện tại' : 'Lần trước' },
    { title: 'Trạng thái', dataIndex: 'status', key: 'status', render: getDisbursementItemStatusLabel },
    { title: 'Chứng từ đối soát', key: 'evidence', render: (_, item) => <div className="max-w-56 break-words text-xs"><div title={item.bankTransactionId}>{item.bankTransactionId || 'Chưa có mã giao dịch'}</div><div title={item.evidenceReference}>{item.evidenceReference || 'Chưa có chứng từ'}</div>{item.failureReason && <div className="text-red-600" title={item.failureReason}>{item.failureReason}</div>}</div> },
  ];
  const activeItems = items.filter((item) => item.activeAttempt === true);
  const failedActiveItems = activeItems.filter((item) => item.status === 'FAILED');
  const canRetryOrder = canCreate && order?.status === 'FAILED' && failedActiveItems.length > 0 && failedActiveItems.length === activeItems.length;
  return <div className="space-y-5 pb-12">
    <header className="flex flex-wrap items-center justify-between gap-4 rounded-2xl border border-slate-200 bg-white p-5">
      <div><h2 className="text-xl font-bold text-slate-800">Lệnh chi lương</h2><p className="mt-1 text-sm text-slate-500">Tạo, ký và theo dõi xuất, đối soát lệnh chi từ bản lương đã duyệt.</p></div>
      <div className="flex flex-wrap items-center gap-2">
        {canInitializeKey && signingKeyChecked && !hasSigningKey && (
          <Popconfirm
            title="Khởi tạo khóa ký doanh nghiệp?"
            description="Chỉ áp dụng khi doanh nghiệp chưa có khóa ký."
            onConfirm={async () => {
              const ok = await execute(() => disbursementApi.initializeSigningKey(), 'Đã khởi tạo khóa ký doanh nghiệp.');
              if (ok) setHasSigningKey(true);
            }}
          >
            <Button loading={busy}>Khởi tạo khóa ký</Button>
          </Popconfirm>
        )}
        {canInitializeKey && signingKeyChecked && hasSigningKey && (
          <Tag color="success">Đã có khóa ký số</Tag>
        )}
        <Select aria-label="Chọn tháng" value={month} onChange={setMonth} className="w-32" options={Array.from({ length: 12 }, (_, index) => ({ value: index + 1, label: `Tháng ${index + 1}` }))} />
        <Select aria-label="Chọn năm" value={year} onChange={setYear} className="w-28" options={Array.from({ length: 5 }, (_, index) => ({ value: today.year() - 2 + index, label: String(today.year() - 2 + index) }))} />
        <Button onClick={loadPeriod} loading={loading}>Tải lại</Button>
      </div>
    </header>
    {error && <Alert type="error" showIcon message={error} />}
    <section className="space-y-4 rounded-2xl border border-slate-200 bg-white p-5">
      <div className="flex flex-wrap items-center gap-3">
        <h3 className="font-bold text-slate-800">Bản lương nguồn</h3>
        <Select aria-label="Chọn bản lương" className="w-80 max-w-full" value={revisionId} placeholder="Chọn bản đã duyệt" onChange={setRevisionId} options={revisions.map((item) => ({ value: item.id, label: `Lần ${item.revisionNumber || 1} · ${getPayrollRevisionStatusLabel(item.state)}` }))} />
      </div>
      {!selectedRevision && !loading && <Alert type="info" showIcon message="Không có bản lương đã duyệt trong phạm vi được xem của kỳ này." />}
      {selectedRevision && !orderLoading && !order && <Alert type="info" showIcon message="Bản lương này chưa có lệnh chi." />}
      {order && <div className="grid grid-cols-1 gap-3 text-sm sm:grid-cols-2 lg:grid-cols-4">
        <div><span className="text-slate-500">Lệnh chi</span><div className="font-semibold" title={order.orderCode}>{order.orderCode || 'Chưa xác định'}</div></div>
        <div><span className="text-slate-500">Trạng thái</span><div><Tag>{getDisbursementStatusLabel(order.status)}</Tag></div></div>
        <div><span className="text-slate-500">Tổng tiền</span><div className="font-semibold">{money(order.totalAmount)}</div></div>
        <div><span className="text-slate-500">Người thụ hưởng</span><div className="font-semibold">{order.totalRecipients ?? 'Chưa xác định'}</div></div>
        <div><span className="text-slate-500">Mã tham chiếu ngân hàng</span><div className="font-semibold break-all" title={order.bankTransactionId}>{order.bankTransactionId || 'Chưa cập nhật'}</div></div>
      </div>}
      <div className="flex flex-wrap gap-2">
        {canCreate && selectedRevision && !order && !orderLoading && <Popconfirm title="Tạo lệnh chi từ bản lương đã duyệt?" onConfirm={() => execute(() => disbursementApi.create(revisionId), 'Đã tạo lệnh chi.')}><Button type="primary" loading={busy}>Tạo lệnh chi</Button></Popconfirm>}
        {canRetryOrder && <Button onClick={() => setRetryOpen(true)} loading={busy}>Thử lại khoản chưa chi</Button>}
        {canSign && order?.status === 'DRAFT' && <Popconfirm title="Ký lệnh chi này?" onConfirm={() => execute(() => disbursementApi.sign(order.id), 'Đã ký lệnh chi.')}><Button type="primary" loading={busy}>Ký lệnh chi</Button></Popconfirm>}
        {canExport && order?.status === 'SIGNED' && <Popconfirm title="Ghi nhận lệnh chi đã xuất cho ngân hàng?" onConfirm={() => execute(() => disbursementApi.exportUnc(order.id), 'Đã ghi nhận xuất lệnh chi.')}><Button loading={busy}>Ghi nhận xuất UNC</Button></Popconfirm>}
        {((canExport && order?.status === 'SIGNED') || ((canExport || canReconcile) && ['EXPORTED_PENDING_RECONCILIATION', 'PROCESSING'].includes(order?.status) && !hasActiveReconciliationJob)) && (
          <Popconfirm
            title="Gửi trọn lô lệnh chi sang ngân hàng xử lý tự động?"
            description="Lệnh chi sẽ được đẩy qua RabbitMQ; hệ thống tự động đối soát khi ngân hàng trả bảng kê kết quả."
            onConfirm={() => execute(() => disbursementApi.dispatchToBank(order.id), 'Đã gửi lô lệnh chi sang ngân hàng qua RabbitMQ.')}
          >
            <Button type="primary" loading={busy}>Gửi ngân hàng xử lý</Button>
          </Popconfirm>
        )}
        {canReconcile && ['EXPORTED_PENDING_RECONCILIATION', 'PROCESSING'].includes(order?.status) && !hasActiveReconciliationJob && <Button onClick={() => setBankResultOpen(true)} loading={busy}>Nạp phản hồi ngân hàng ký số</Button>}
      </div>
      {order?.status === 'FAILED' && items.some((item) => item.status === 'SUCCESS' && item.activeAttempt === false) && <Alert type="info" showIcon message="Các khoản chi thành công ở lần trước được giữ nguyên. Lần thử lại chỉ gồm khoản thất bại chưa chi." />}
      {order?.errorDetails && <Alert type="error" showIcon message={<span title={order.errorDetails}>{order.errorDetails}</span>} />}
      {canReadItems && order && reconciliationJobs.length > 0 && (() => {
        const latestJob = reconciliationJobs[0];
        const total = latestJob.totalItems || 0;
        const processed = latestJob.processedItems || 0;
        const percent = total > 0 ? Math.min(100, Math.round((processed / total) * 100)) : 0;
        const failedJobItems = (latestJob.items || []).filter(
          (item) => item.status === 'FAILED_VALIDATION' || item.status === 'FAILED_DLQ',
        );
        return <div className="space-y-2 rounded-xl border border-slate-200 bg-slate-50/70 p-4">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <div className="flex flex-wrap items-center gap-2 text-sm">
              <span className="font-semibold text-slate-800">Tiến độ xử lý</span>
              <Tag color={RECONCILIATION_JOB_TAG_COLORS[latestJob.status] || 'default'}>
                {getBankReconciliationJobStatusLabel(latestJob.status)}
              </Tag>
              {latestJob.fileName && <span className="text-xs text-slate-500">Tệp: {latestJob.fileName}</span>}
            </div>
            <span className="text-xs text-slate-600 tabular-nums">
              Đã xử lý {processed}/{total} · Thành công: <strong>{latestJob.succeededItems || 0}</strong> · Trùng: <strong>{latestJob.skippedDuplicateItems || 0}</strong> · Lỗi: <strong className={latestJob.failedItems > 0 ? 'text-rose-600' : ''}>{latestJob.failedItems || 0}</strong>
            </span>
          </div>
          <Progress
            percent={percent}
            size="small"
            status={latestJob.status === 'FAILED' ? 'exception' : latestJob.status === 'COMPLETED' ? 'success' : 'active'}
          />
          {latestJob.status === 'WAITING_BANK' && <p className="text-xs text-sky-700">
            Lô chuyển khoản đã gửi sang ngân hàng — hệ thống sẽ tự động cập nhật ngay khi ngân hàng trả bảng kê kết quả ký số.
            {latestJob.expectedSettlementAt && <> Dự kiến trả kết quả: <strong>{dayjs(latestJob.expectedSettlementAt).format('HH:mm:ss DD/MM/YYYY')}</strong>.</>}
          </p>}
          {latestJob.errorMessage && <p className="text-xs text-rose-700">{latestJob.errorMessage}</p>}
          {failedJobItems.length > 0 && <ul className="max-h-32 space-y-1 overflow-y-auto rounded border border-rose-200 bg-white p-2 text-xs text-rose-700">
            {failedJobItems.map((jobItem) => (
              <li key={jobItem.id}>
                Dòng #{jobItem.itemIndex + 1}{jobItem.disbursementItemId ? ` (Khoản chi #${jobItem.disbursementItemId})` : ''}: {getBankReconciliationItemStatusLabel(jobItem.status)} — {jobItem.errorMessage}
              </li>
            ))}
          </ul>}
        </div>;
      })()}
      {canReadItems && order && <div className="border-t border-slate-100 pt-4"><h4 className="mb-3 font-semibold text-sm">Khoản chi trong lệnh</h4><Table rowKey="id" columns={itemColumns} dataSource={items} pagination={{ pageSize: 10 }} size="small" /></div>}
    </section>
    <Modal title="Nạp phản hồi ngân hàng ký số" open={bankResultOpen} okText="Xác minh và ghi nhận" okButtonProps={{ loading: busy, disabled: !bankResult }} onOk={receiveBankResult} onCancel={() => { if (!busy) closeBankResult(); }} destroyOnHidden>
      <div className="space-y-4">
        <Alert type="info" showIcon message="Hỗ trợ tệp JSON đơn (1 khoản: payload + signature) hoặc tệp lô (items: danh sách các khoản đã ký số). Tệp lô sẽ được đẩy vào RabbitMQ xử lý bất đồng bộ." />
        <label htmlFor="signed-bank-result" className="block text-sm font-medium text-slate-700">Tệp phản hồi ngân hàng</label>
        <input id="signed-bank-result" type="file" accept=".json,application/json" onChange={(event) => readBankResultFile(event.target.files?.[0])} className="block w-full text-sm text-slate-700" />
        {bankFileName && <p className="break-words text-sm text-slate-600" title={bankFileName}>
          Đã chọn: <strong>{bankFileName}</strong>
          {bankResult?.mode === 'batch' ? ` (${bankResult.items.length} khoản chi — xử lý bất đồng bộ qua RabbitMQ)` : ' (1 khoản chi)'}
        </p>}
      </div>
    </Modal>
    <Modal title="Thử lại khoản chi thất bại" open={retryOpen} okText="Thử lại" okButtonProps={{ loading: busy }} onOk={retry} onCancel={() => { setRetryOpen(false); setRetryReason(''); }}>
      <p className="mb-3 text-sm text-slate-500">Thử lại {failedActiveItems.length} khoản chưa chi, tổng {money(failedActiveItems.reduce((sum, item) => sum + Number(item.amount || 0), 0))}. Các khoản đã chi thành công vẫn giữ nguyên.</p>
      <Input.TextArea rows={3} value={retryReason} onChange={(event) => setRetryReason(event.target.value)} placeholder="Lý do thử lại" maxLength={500} showCount />
    </Modal>
  </div>;
};

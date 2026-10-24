import React, { useCallback, useEffect, useState } from 'react';
import { Alert, App, Button, Input, Modal, Popconfirm, Select, Table, Tag } from 'antd';
import dayjs from 'dayjs';
import { disbursementApi } from '../../api/disbursementApi';
import { payrollWorkflowApi } from '../../api/payrollWorkflowApi';
import { useAuth } from '../../context/AuthContext';
import { getDisbursementItemStatusLabel, getDisbursementStatusLabel, getPayrollRevisionStatusLabel } from '../../utils/displayLabels';

const money = (value) => `${Number(value || 0).toLocaleString('vi-VN')} đ`;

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
  const [loading, setLoading] = useState(false);
  const [orderLoading, setOrderLoading] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const [reconcileOpen, setReconcileOpen] = useState(false);
  const [retryOpen, setRetryOpen] = useState(false);
  const [retryReason, setRetryReason] = useState('');
  const [reconcileSuccess, setReconcileSuccess] = useState(true);
  const [transactionId, setTransactionId] = useState('');
  const canCreate = hasPermission('disbursement:create');
  const canSign = hasPermission('disbursement:sign_approve');
  const canExport = hasPermission('payroll:export_unc');
  const canReconcile = hasPermission('payroll:reconcile_paid');
  const canReadItems = hasPermission('payroll:read_all') || canCreate || canSign || canExport || canReconcile;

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
    } catch {
      setRevisions([]);
      setRevisionId(null);
      setError('Không tải được kỳ lương trong phạm vi được phép.');
    } finally { setLoading(false); }
  }, [month, year]);
  useEffect(() => { loadPeriod(); }, [loadPeriod]);

  const loadOrder = useCallback(async (id) => {
    if (!id) { setOrder(null); setItems([]); return; }
    setOrderLoading(true);
    try {
      const found = await disbursementApi.getByRevision(id);
      setOrder(found?.id ? found : null);
      if (found?.id && canReadItems) setItems(await disbursementApi.getItems(found.id) || []);
      else setItems([]);
    } catch (err) {
      setOrder(null);
      setItems([]);
      if (err?.response?.status !== 404) message.error('Không tải được lệnh chi của bản lương.');
    } finally { setOrderLoading(false); }
  }, [canReadItems, message]);
  useEffect(() => { loadOrder(revisionId); }, [revisionId, loadOrder]);

  const selectedRevision = revisions.find((item) => item.id === revisionId);
  const execute = async (operation, success) => {
    setBusy(true);
    try {
      await operation();
      message.success(success);
      await loadOrder(revisionId);
      return true;
    } catch (err) { message.error(err?.response?.data?.message || 'Không thể xử lý lệnh chi.'); return false; }
    finally { setBusy(false); }
  };
  const reconcile = async () => {
    if (!transactionId.trim()) { message.warning('Nhập mã tham chiếu từ ngân hàng.'); return; }
    const completed = await execute(() => disbursementApi.reconcile(order.id, { success: reconcileSuccess, transactionId: transactionId.trim() || null }), 'Đã ghi nhận kết quả đối soát.');
    if (completed) { setReconcileOpen(false); setTransactionId(''); }
  };
  const retry = async () => {
    if (!retryReason.trim()) { message.warning('Nhập lý do thử lại lệnh chi.'); return; }
    const completed = await execute(() => disbursementApi.retry(order.id, retryReason.trim()), 'Đã tạo lần thử lại lệnh chi.');
    if (completed) { setRetryOpen(false); setRetryReason(''); }
  };

  const itemColumns = [
    { title: 'Số tiền', dataIndex: 'amount', key: 'amount', render: money },
    { title: 'Trạng thái', dataIndex: 'status', key: 'status', render: getDisbursementItemStatusLabel },
  ];
  return <div className="space-y-5 pb-12">
    <header className="flex flex-wrap items-center justify-between gap-4 rounded-2xl border border-slate-200 bg-white p-5">
      <div><h2 className="text-xl font-bold text-slate-800">Lệnh chi lương</h2><p className="mt-1 text-sm text-slate-500">Tạo, ký và theo dõi xuất, đối soát lệnh chi từ bản lương đã duyệt.</p></div>
      <div className="flex flex-wrap gap-2">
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
        {canCreate && order?.status === 'FAILED' && order.bankTransactionId && <Button onClick={() => setRetryOpen(true)} loading={busy}>Thử lại lệnh chi</Button>}
        {canSign && order?.status === 'DRAFT' && <Popconfirm title="Ký lệnh chi này?" onConfirm={() => execute(() => disbursementApi.sign(order.id), 'Đã ký lệnh chi.')}><Button type="primary" loading={busy}>Ký lệnh chi</Button></Popconfirm>}
        {canExport && order?.status === 'SIGNED' && <Popconfirm title="Ghi nhận lệnh chi đã xuất cho ngân hàng?" onConfirm={() => execute(() => disbursementApi.exportUnc(order.id), 'Đã ghi nhận xuất lệnh chi.')}><Button loading={busy}>Ghi nhận xuất UNC</Button></Popconfirm>}
        {canReconcile && ['EXPORTED_PENDING_RECONCILIATION', 'PROCESSING'].includes(order?.status) && <Button onClick={() => setReconcileOpen(true)} loading={busy}>Đối soát chi trả</Button>}
      </div>
      {order?.errorDetails && <Alert type="error" showIcon message={<span title={order.errorDetails}>{order.errorDetails}</span>} />}
      {canReadItems && order && <div className="border-t border-slate-100 pt-4"><h4 className="mb-3 font-semibold text-sm">Khoản chi trong lệnh</h4><Table rowKey="id" columns={itemColumns} dataSource={items} pagination={{ pageSize: 10 }} size="small" /></div>}
    </section>
    <Modal title="Đối soát lệnh chi" open={reconcileOpen} okText="Ghi nhận" okButtonProps={{ loading: busy }} onOk={reconcile} onCancel={() => { setReconcileOpen(false); setTransactionId(''); }}>
      <div className="space-y-4"><Select className="w-full" value={reconcileSuccess} onChange={setReconcileSuccess} options={[{ value: true, label: 'Chi trả thành công' }, { value: false, label: 'Chi trả thất bại' }]} /><Input value={transactionId} onChange={(event) => setTransactionId(event.target.value)} placeholder="Mã tham chiếu từ ngân hàng" maxLength={255} /></div>
    </Modal>
    <Modal title="Thử lại lệnh chi thất bại" open={retryOpen} okText="Thử lại" okButtonProps={{ loading: busy }} onOk={retry} onCancel={() => { setRetryOpen(false); setRetryReason(''); }}>
      <p className="mb-3 text-sm text-slate-500">Chỉ thử lại sau khi đã đối chiếu giao dịch thất bại với ngân hàng.</p>
      <Input.TextArea rows={3} value={retryReason} onChange={(event) => setRetryReason(event.target.value)} placeholder="Lý do thử lại" maxLength={500} showCount />
    </Modal>
  </div>;
};

import React, { useCallback, useEffect, useState } from 'react';
import { Alert, App, Button, Input, Modal, Popconfirm, Table, Tag } from 'antd';
import { ClipboardCheck, RefreshCw } from 'lucide-react';
import { lateRequestAdminApi } from '../../api/lateRequestAdminApi';
import { getErrorMessage, UI_MESSAGES } from '../../api/axiosClient';
import { useAuth } from '../../context/AuthContext';
import { getLateRequestStatusLabel, getPayrollAdjustmentSourceLabel, getRequestKindLabel } from '../../utils/displayLabels';

const formatDate = (value, includeTime = false) => {
  if (!value) return 'Chưa xác định';
  const parsed = new Date(value);
  if (Number.isNaN(parsed.getTime())) return 'Chưa xác định';
  return includeTime ? parsed.toLocaleString('vi-VN') : parsed.toLocaleDateString('vi-VN');
};

export const LateRequestIntakes = () => {
  const { message } = App.useApp();
  const { hasPermission } = useAuth();
  const [rows, setRows] = useState([]);
  const [loading, setLoading] = useState(false);
  const [busyId, setBusyId] = useState(null);
  const [error, setError] = useState('');
  const [rejecting, setRejecting] = useState(null);
  const [rejectReason, setRejectReason] = useState('');
  const [opening, setOpening] = useState(null);
  const [openReason, setOpenReason] = useState('');
  const canProcess = hasPermission('timesheet:unlock');

  const load = useCallback(async () => {
    setLoading(true);
    setError('');
    try { setRows(await lateRequestAdminApi.list() || []); }
    catch (err) { setRows([]); setError(getErrorMessage(err, UI_MESSAGES.leave.loadLateIntakesFailed)); }
    finally { setLoading(false); }
  }, []);
  useEffect(() => { load(); }, [load]);

  const execute = async (id, operation, success) => {
    setBusyId(id);
    try { await operation(); message.success(success); await load(); return true; }
    catch (err) { message.error(getErrorMessage(err, UI_MESSAGES.leave.lateIntakeActionFailed)); return false; }
    finally { setBusyId(null); }
  };
  const reject = async () => {
    const reason = rejectReason.trim();
    if (!reason) { message.warning('Nhập lý do từ chối hồ sơ.'); return; }
    const completed = await execute(rejecting.id, () => lateRequestAdminApi.reject(rejecting.id, reason), 'Đã từ chối hồ sơ tiếp nhận.');
    if (completed) { setRejecting(null); setRejectReason(''); }
  };
  const openAdjustment = async () => {
    const reason = openReason.trim();
    if (!reason) { message.warning('Nhập lý do mở kỳ công điều chỉnh.'); return; }
    const completed = await execute(
      opening.id,
      () => lateRequestAdminApi.openAdjustment(opening.periodId, opening.id, reason),
      'Đã mở kỳ công điều chỉnh để người lao động nộp đơn.',
    );
    if (completed) { setOpening(null); setOpenReason(''); }
  };

  const columns = [
    { title: 'Người đề nghị', dataIndex: 'userFullName', key: 'userFullName', render: (value) => value || 'Chưa xác định' },
    { title: 'Nội dung', key: 'source', render: (_, item) => <div><div className="font-medium">{getPayrollAdjustmentSourceLabel(item.sourceKind)}</div>{item.requestKind && <div className="text-xs text-slate-500">{getRequestKindLabel(item.requestKind)}</div>}</div> },
    { title: 'Khoảng thời gian', key: 'dates', render: (_, item) => <span>{formatDate(item.startDate)} – {formatDate(item.endDate)}</span> },
    { title: 'Lý do', dataIndex: 'reason', key: 'reason', render: (value) => <span className="block max-w-72 truncate" title={value}>{value || 'Không có lý do'}</span> },
    { title: 'Trạng thái', dataIndex: 'status', key: 'status', render: (value) => <Tag color={value === 'REQUESTED' ? 'processing' : value === 'REJECTED' || value === 'EXPIRED' ? 'error' : 'success'}>{getLateRequestStatusLabel(value)}</Tag> },
    { title: 'Hạn xử lý', dataIndex: 'expiresAt', key: 'expiresAt', render: (value) => formatDate(value, true) },
    ...(canProcess ? [{ title: 'Thao tác', key: 'actions', fixed: 'right', render: (_, item) => ['REQUESTED', 'AUTHORIZED', 'OPENED'].includes(item.status) ? <div className="flex gap-2">
      {item.status === 'REQUESTED' && <Popconfirm title="Cho phép người lao động nộp đơn muộn theo đúng nội dung hồ sơ?" onConfirm={() => execute(item.id, () => lateRequestAdminApi.authorize(item.id), 'Đã cho phép nộp đơn muộn.')}><Button type="primary" size="small" loading={busyId === item.id}>Cho phép</Button></Popconfirm>}
      {item.status === 'AUTHORIZED' && <Button type="primary" size="small" loading={busyId === item.id} onClick={() => setOpening(item)}>Mở kỳ công</Button>}
      <Button danger size="small" disabled={Boolean(busyId)} onClick={() => setRejecting(item)}>Từ chối</Button>
    </div> : null }] : []),
  ];

  return <div className="space-y-5 pb-12">
    <header className="flex flex-col gap-4 rounded-2xl border border-slate-200 bg-white p-5 sm:flex-row sm:items-center sm:justify-between">
      <div><h1 className="flex items-center gap-2 text-xl font-bold text-slate-800"><ClipboardCheck size={22} className="text-indigo-600" />Tiếp nhận đơn sau kỳ lương</h1><p className="mt-1 text-sm text-slate-500">Ủy quyền hoặc từ chối hồ sơ trong phạm vi được phân quyền.</p></div>
      <Button icon={<RefreshCw size={15} />} onClick={load} loading={loading}>Tải lại</Button>
    </header>
    <Alert type="info" showIcon message="Tiếp nhận chỉ mở đường xử lý, chưa xác định số tiền chênh lệch." description="Kỳ lương đã chi được giữ nguyên; khoản chi hoặc thu hồi phát sinh ở kỳ điều chỉnh riêng." />
    {!canProcess && <Alert type="warning" showIcon message="Bạn chỉ có quyền xem hồ sơ; thao tác xử lý cần quyền mở kỳ công." />}
    {error && <Alert type="error" showIcon message={error} action={<Button size="small" onClick={load}>Thử lại</Button>} />}
    <section className="rounded-2xl border border-slate-200 bg-white p-5">
      <Table rowKey="id" loading={loading} columns={columns} dataSource={rows} scroll={{ x: 1050 }} pagination={{ pageSize: 10 }} locale={{ emptyText: error ? 'Chưa thể tải dữ liệu' : 'Chưa có hồ sơ trong phạm vi được xem' }} />
    </section>
    <Modal title="Từ chối hồ sơ tiếp nhận" open={Boolean(rejecting)} okText="Từ chối" okButtonProps={{ danger: true, loading: busyId === rejecting?.id }} onOk={reject} onCancel={() => { setRejecting(null); setRejectReason(''); }}>
      <Input.TextArea rows={4} value={rejectReason} onChange={(event) => setRejectReason(event.target.value)} maxLength={500} showCount placeholder="Nêu rõ lý do để người lao động biết bước cần xử lý tiếp" />
    </Modal>
    <Modal title="Mở kỳ công điều chỉnh" open={Boolean(opening)} okText="Mở kỳ công" confirmLoading={busyId === opening?.id} onOk={openAdjustment} onCancel={() => { setOpening(null); setOpenReason(''); }}>
      <Alert className="mb-4" type="warning" showIcon message="Kỳ lương đã chi được giữ nguyên." description="Hệ thống tạo revision bảng công mới và hồ sơ điều chỉnh riêng cho đề nghị này." />
      <Input.TextArea rows={4} value={openReason} onChange={(event) => setOpenReason(event.target.value)} maxLength={500} showCount placeholder="Nêu căn cứ mở kỳ công điều chỉnh" />
    </Modal>
  </div>;
};

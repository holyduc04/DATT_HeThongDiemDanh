import React, { useCallback, useEffect, useMemo, useState } from 'react';
import { Alert, App, Button, Input, Modal, Popconfirm, Select, Table, Tag } from 'antd';
import dayjs from 'dayjs';
import { BadgeDollarSign, RefreshCw } from 'lucide-react';
import { payrollWorkflowApi } from '../../api/payrollWorkflowApi';
import { getErrorMessage, UI_MESSAGES } from '../../api/axiosClient';
import { useAuth } from '../../context/AuthContext';
import { getPayrollRevisionStatusLabel, getTimesheetStatusLabel } from '../../utils/displayLabels';
import { PayrollPayslipDetailModal } from '../../components/payroll/PayrollPayslipDetailModal';

const money = (value) => `${Number(value || 0).toLocaleString('vi-VN')} đ`;
const approvedStates = ['APPROVED', 'PAID'];
const inProgressStates = ['CALCULATED', 'VERIFIED', 'HR_CONFIRMED'];

export const PayrollWorkflow = () => {
  const { message } = App.useApp();
  const { user, hasPermission } = useAuth();
  const today = dayjs();
  const [month, setMonth] = useState(today.month() + 1);
  const [year, setYear] = useState(today.year());
  const [period, setPeriod] = useState(null);
  const [selectedRevisionId, setSelectedRevisionId] = useState(null);
  const [linesRefreshKey, setLinesRefreshKey] = useState(0);
  const [lines, setLines] = useState([]);
  const [loading, setLoading] = useState(false);
  const [linesLoading, setLinesLoading] = useState(false);
  const [busy, setBusy] = useState(false);
  const [rejectStage, setRejectStage] = useState(null);
  const [rejectReason, setRejectReason] = useState('');
  const [detailLineId, setDetailLineId] = useState(null);
  const [error, setError] = useState('');
  const canVerify = hasPermission('payroll:verify');
  const canConfirmHr = hasPermission('payroll:hr_confirm');
  const canApprove = hasPermission('payroll:approve');
  const canCalculate = hasPermission('payroll:calculate');

  const load = useCallback(async () => {
    setLoading(true);
    setError('');
    try {
      const next = await payrollWorkflowApi.getPeriod(month, year);
      setPeriod(next);
      const latest = [...(next?.revisions || [])].sort((a, b) => (b.revisionNumber || 0) - (a.revisionNumber || 0))[0];
      setSelectedRevisionId(latest?.id || null);
      if (latest?.id) {
        setLinesRefreshKey((value) => value + 1);
      } else {
        setLines([]);
      }
    } catch (err) {
      setPeriod(null);
      setSelectedRevisionId(null);
      setLines([]);
      if (err?.response?.status !== 404) {
        setError(getErrorMessage(err, UI_MESSAGES.payroll.loadFailed));
      }
    } finally { setLoading(false); }
  }, [month, year]);

  useEffect(() => { load(); }, [load]);
  useEffect(() => {
    if (!selectedRevisionId) { setLines([]); return; }
    let active = true;
    setLinesLoading(true);
    payrollWorkflowApi.getLines(selectedRevisionId)
      .then((rows) => { if (active) setLines(rows || []); })
      .catch((err) => { if (active) { setLines([]); message.error(getErrorMessage(err, UI_MESSAGES.payroll.loadLinesFailed)); } })
      .finally(() => { if (active) setLinesLoading(false); });
    return () => { active = false; };
  }, [selectedRevisionId, linesRefreshKey, message]);

  const revisions = period?.revisions || [];
  const sortedRevisions = useMemo(() => [...revisions]
    .sort((a, b) => (b.revisionNumber || 0) - (a.revisionNumber || 0)), [revisions]);
  const latestRevision = sortedRevisions[0] || null;
  const selectedRevision = revisions.find((item) => item.id === selectedRevisionId);
  const isApproved = approvedStates.includes(selectedRevision?.state);
  const hasFinalRevision = revisions.some((item) => approvedStates.includes(item.state));
  const hasActiveRevisionForCurrentTimesheet = revisions.some((item) => (
    inProgressStates.includes(item.state)
    && (period?.timesheetCurrentRevision == null || item.timesheetRevisionNumber === period.timesheetCurrentRevision)
  ));
  const isActionableSelectedRevision = Boolean(
    selectedRevision && latestRevision && selectedRevision.id === latestRevision.id && !hasFinalRevision,
  );
  const currentUserId = user?.id ?? null;
  const canShowCalculate = Boolean(
    canCalculate
    && period?.timesheetPeriodId
    && period.timesheetStatus === 'LOCKED'
    && !hasFinalRevision
    && !hasActiveRevisionForCurrentTimesheet,
  );
  const canShowVerify = Boolean(
    canVerify
    && isActionableSelectedRevision
    && selectedRevision?.state === 'CALCULATED'
    && (currentUserId == null || currentUserId !== selectedRevision?.makerId),
  );
  const canShowConfirmHr = Boolean(
    canConfirmHr
    && isActionableSelectedRevision
    && selectedRevision?.state === 'VERIFIED'
    && (currentUserId == null || (currentUserId !== selectedRevision?.makerId && currentUserId !== selectedRevision?.checkerId)),
  );
  const canShowApprove = Boolean(
    canApprove
    && isActionableSelectedRevision
    && selectedRevision?.state === 'HR_CONFIRMED'
    && (currentUserId == null || (
      currentUserId !== selectedRevision?.makerId
      && currentUserId !== selectedRevision?.checkerId
      && currentUserId !== selectedRevision?.hrConfirmerId
    )),
  );
  const revisionOptions = useMemo(() => sortedRevisions
    .map((item) => ({ value: item.id, label: `Lần ${item.revisionNumber || 1} · ${getPayrollRevisionStatusLabel(item.state)}` })), [sortedRevisions]);

  const changeState = async (operation, success) => {
    if (!selectedRevisionId) return;
    setBusy(true);
    try { await operation(selectedRevisionId); message.success(success); await load(); }
    catch (err) { message.error(getErrorMessage(err, UI_MESSAGES.payroll.actionFailed)); }
    finally { setBusy(false); }
  };

  const reject = async () => {
    const reason = rejectReason.trim();
    if (!reason) { message.warning('Nhập lý do trả lại bản lương.'); return; }
    setBusy(true);
    try {
      const operation = rejectStage === 'checker' ? payrollWorkflowApi.rejectByChecker
        : rejectStage === 'hr' ? payrollWorkflowApi.rejectByHr : payrollWorkflowApi.rejectByApprover;
      await operation(selectedRevisionId, { reason });
      message.success('Đã trả lại bản lương.');
      setRejectStage(null);
      setRejectReason('');
      await load();
    } catch (err) { message.error(getErrorMessage(err, UI_MESSAGES.payroll.rejectFailed)); }
    finally { setBusy(false); }
  };

  const calculate = async () => {
    if (!period?.timesheetPeriodId) return;
    setBusy(true);
    try {
      await payrollWorkflowApi.calculate({ timesheetPeriodId: period.timesheetPeriodId });
      message.success('Đã tạo bản tính lương mới để thẩm tra.');
      await load();
    } catch (err) { message.error(getErrorMessage(err, UI_MESSAGES.payroll.calculateFailed)); }
    finally { setBusy(false); }
  };

  const columns = [
    { title: 'Nhân viên', dataIndex: 'fullName', key: 'fullName', render: (value) => <span title={value}>{value || 'Chưa xác định'}</span> },
    { title: 'Lương hợp đồng', dataIndex: 'baseSalary', key: 'baseSalary', render: money },
    {
      title: 'Phụ cấp',
      dataIndex: 'allowance',
      key: 'allowance',
      render: (value, record) => {
        const note = record?.allowanceNote || (record?.allowanceRuleId == null && Number(value || 0) === 0 ? 'Không áp dụng' : null);
        if (note) {
          return (
            <div className="flex flex-col">
              <span>{money(value)}</span>
              <span className="text-xs text-slate-400">{note}</span>
            </div>
          );
        }
        return money(value);
      },
    },
    { title: 'Làm thêm', dataIndex: 'otSalary', key: 'otSalary', render: money },
    { title: 'Khấu trừ', dataIndex: 'deductions', key: 'deductions', render: money },
    { title: 'Tạm ứng', dataIndex: 'advanceAmount', key: 'advanceAmount', render: money },
    { title: 'Bảo hiểm người lao động', dataIndex: 'employeeInsurance', key: 'employeeInsurance', render: money },
    { title: 'Thực nhận', dataIndex: 'netSalary', key: 'netSalary', render: (value) => <strong>{money(value)}</strong> },
  ];

  return <div className="space-y-5 pb-12">
    <header className="flex flex-col gap-4 rounded-2xl border border-slate-200 bg-white p-5 sm:flex-row sm:items-center sm:justify-between">
      <div><h2 className="flex items-center gap-2 text-xl font-bold text-slate-800"><BadgeDollarSign className="text-indigo-600" size={22} />Bảng lương theo kỳ</h2><p className="mt-1 text-sm text-slate-500">Số liệu lấy từ bản tính lương theo quy trình phê duyệt.</p></div>
      <div className="flex flex-wrap items-center gap-2">
        <Select aria-label="Chọn tháng" value={month} onChange={setMonth} className="w-32" options={Array.from({ length: 12 }, (_, index) => ({ value: index + 1, label: `Tháng ${index + 1}` }))} />
        <Select aria-label="Chọn năm" value={year} onChange={setYear} className="w-28" options={Array.from({ length: 5 }, (_, index) => ({ value: today.year() - 2 + index, label: String(today.year() - 2 + index) }))} />
        <Button icon={<RefreshCw size={15} />} onClick={load} loading={loading}>Tải lại</Button>
      </div>
    </header>
    {error && <Alert type="error" showIcon message={error} />}
    <section className="space-y-4 rounded-2xl border border-slate-200 bg-white p-5">
      <div className="flex flex-wrap items-center gap-3">
        <h3 className="font-bold text-slate-800">Bản lương</h3>
        {period?.timesheetStatus && <Tag>{getTimesheetStatusLabel(period.timesheetStatus)}</Tag>}
        <Select className="w-72 max-w-full" placeholder="Chọn bản lương" value={selectedRevisionId} onChange={setSelectedRevisionId} options={revisionOptions} />
        {selectedRevision && <Tag color={isApproved ? 'success' : 'warning'}>{getPayrollRevisionStatusLabel(selectedRevision.state)}</Tag>}
      </div>
      {selectedRevision && !isApproved && <Alert type="warning" showIcon message="Bản lương đang xử lý, chưa được phê duyệt. Số tiền bên dưới chỉ dùng để thẩm tra." />}
      {selectedRevision && isApproved && <Alert type="success" showIcon message="Bản lương đã được phê duyệt." />}
      {selectedRevision && <p className="text-xs text-slate-500">Lần tính {selectedRevision.revisionNumber || 1}</p>}
      {selectedRevision?.hrConfirmedAt && <p className="text-xs text-slate-500">Nhân sự xác nhận lúc {new Date(selectedRevision.hrConfirmedAt).toLocaleString('vi-VN')}</p>}
      <div className="flex flex-wrap gap-2">
        {canShowCalculate && <Popconfirm title="Tạo bản tính lương mới từ kỳ công đã khóa?" onConfirm={calculate}><Button loading={busy}>Tính lương</Button></Popconfirm>}
        {canShowVerify && <Popconfirm title="Xác nhận thẩm tra bản lương này?" onConfirm={() => changeState(payrollWorkflowApi.verify, 'Đã thẩm tra bản lương.')}><Button type="primary" loading={busy}>Thẩm tra</Button></Popconfirm>}
        {canShowConfirmHr && <Popconfirm title="Xác nhận bảng lương sau khi kiểm tra nhân sự và kỳ công?" onConfirm={() => changeState(payrollWorkflowApi.confirmByHr, 'Nhân sự đã xác nhận bảng lương.')}><Button type="primary" loading={busy}>Nhân sự xác nhận</Button></Popconfirm>}
        {canShowApprove && <Popconfirm title="Phê duyệt bản lương đã được Nhân sự xác nhận?" onConfirm={() => changeState(payrollWorkflowApi.approve, 'Đã phê duyệt bản lương.')}><Button type="primary" loading={busy}>Phê duyệt</Button></Popconfirm>}
        {canShowVerify && <Button danger loading={busy} onClick={() => setRejectStage('checker')}>Trả lại khi thẩm tra</Button>}
        {canShowConfirmHr && <Button danger loading={busy} onClick={() => setRejectStage('hr')}>Nhân sự trả lại</Button>}
        {canShowApprove && <Button danger loading={busy} onClick={() => setRejectStage('approver')}>Trả lại khi phê duyệt</Button>}
      </div>
      <Table
        rowKey="id"
        loading={linesLoading}
        columns={columns}
        dataSource={lines}
        pagination={{ pageSize: 15 }}
        scroll={{ x: 1100 }}
        onRow={(record) => ({
          onClick: () => setDetailLineId(record.id),
          className: 'cursor-pointer',
        })}
        locale={{ emptyText: selectedRevision ? 'Chưa có dòng lương trong phạm vi được xem' : 'Chọn bản lương để xem' }}
      />
    </section>
    <PayrollPayslipDetailModal
      open={Boolean(detailLineId)}
      revisionId={selectedRevisionId}
      lineId={detailLineId}
      onClose={() => setDetailLineId(null)}
    />
    <Modal title="Lý do trả lại bảng lương" open={Boolean(rejectStage)} onOk={reject} okText="Trả lại" okButtonProps={{ danger: true, loading: busy }} onCancel={() => { setRejectStage(null); setRejectReason(''); }}>
      <Input.TextArea rows={4} value={rejectReason} onChange={(event) => setRejectReason(event.target.value)} placeholder="Nêu rõ nội dung cần kiểm tra hoặc tính lại" maxLength={1000} showCount />
    </Modal>
  </div>;
};

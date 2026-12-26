import React, { useEffect, useState } from 'react';
import { Alert, Descriptions, Divider, Modal, Spin, Table, Tag } from 'antd';
import dayjs from 'dayjs';
import { payrollWorkflowApi } from '../../api/payrollWorkflowApi';
import { getErrorMessage } from '../../api/axiosClient';
import {
  getOvertimeDayTypeLabel,
  getOvertimeTimeBandLabel,
  getPayrollRevisionStatusLabel,
  getTimesheetDailySourceLabel,
} from '../../utils/displayLabels';

const money = (value) => `${Math.round(Number(value || 0)).toLocaleString('vi-VN')} đ`;
const num = (value) => Number(value || 0).toLocaleString('vi-VN', { maximumFractionDigits: 2 });
const fmtDate = (value) => (value ? dayjs(value).format('DD/MM/YYYY') : '—');
const pct = (value) => `${Math.round(Number(value || 0) * 10000) / 100}%`;

export const PayrollPayslipDetailModal = ({ open, revisionId, lineId, fetchDetail, onClose }) => {
  const [loading, setLoading] = useState(false);
  const [detail, setDetail] = useState(null);
  const [error, setError] = useState('');

  useEffect(() => {
    const canFetch = Boolean(open && (fetchDetail || (revisionId && lineId)));
    if (!canFetch) {
      setDetail(null);
      setError('');
      return;
    }
    let active = true;
    setLoading(true);
    setError('');
    const request = fetchDetail
      ? fetchDetail()
      : payrollWorkflowApi.getLineDetail(revisionId, lineId);
    request
      .then((res) => { if (active) setDetail(res || null); })
      .catch((err) => { if (active) { setDetail(null); setError(getErrorMessage(err, 'Không thể tải chi tiết phiếu lương.')); } })
      .finally(() => { if (active) setLoading(false); });
    return () => { active = false; };
  }, [open, revisionId, lineId, fetchDetail]);

  const dailyColumns = [
    {
      title: 'Ngày',
      dataIndex: 'workDate',
      key: 'workDate',
      width: 105,
      render: fmtDate,
    },
    {
      title: 'Giờ vào → ra',
      key: 'checkInOut',
      width: 120,
      render: (_, row) => {
        if (!row.checkInTime && !row.checkOutTime) return <span className="text-slate-400">—</span>;
        return (
          <span className="tabular-nums font-medium text-slate-700">
            {row.checkInTime || '--:--'} → {row.checkOutTime || '--:--'}
          </span>
        );
      },
    },
    {
      title: 'Trạng thái công',
      dataIndex: 'sourceStatus',
      key: 'sourceStatus',
      width: 175,
      render: (value, row) => {
        if (value === 'WORKED') {
          const late = (row.lateMinutes || 0) > 0;
          const early = (row.earlyMinutes || 0) > 0;
          if (late && early) return <Tag color="warning">Đi muộn &amp; về sớm</Tag>;
          if (late) return <Tag color="warning">Đi muộn</Tag>;
          if (early) return <Tag color="warning">Về sớm</Tag>;
          return <Tag color="success">Đúng giờ</Tag>;
        }
        const label = getTimesheetDailySourceLabel(value);
        if (value === 'ABSENT' || value === 'UNPAID_LEAVE') return <Tag color="error">{label}</Tag>;
        if (value === 'HOLIDAY' || value === 'PAID_LEAVE' || value === 'PAID_PERSONAL_LEAVE') return <Tag color="processing">{label}</Tag>;
        return <Tag color="default">{label}</Tag>;
      },
    },
    {
      title: 'Giờ chuẩn',
      dataIndex: 'standardHours',
      key: 'standardHours',
      align: 'right',
      width: 90,
      render: (v) => `${num(v)}h`,
    },
    {
      title: 'Giờ thực tế',
      dataIndex: 'actualHours',
      key: 'actualHours',
      align: 'right',
      width: 95,
      render: (v) => `${num(v)}h`,
    },
    {
      title: 'Hưởng lương',
      dataIndex: 'paidHours',
      key: 'paidHours',
      align: 'right',
      width: 105,
      render: (v) => `${num(v)}h`,
    },
    {
      title: 'Đi muộn',
      dataIndex: 'lateMinutes',
      key: 'lateMinutes',
      align: 'right',
      width: 90,
      render: (v) => (v > 0 ? <span className="font-medium text-amber-700">{v} phút</span> : '0'),
    },
    {
      title: 'Về sớm',
      dataIndex: 'earlyMinutes',
      key: 'earlyMinutes',
      align: 'right',
      width: 90,
      render: (v) => (v > 0 ? <span className="font-medium text-amber-700">{v} phút</span> : '0'),
    },
    {
      title: 'Tỷ lệ công',
      dataIndex: 'paidFraction',
      key: 'paidFraction',
      align: 'right',
      width: 95,
      render: pct,
    },
    {
      title: 'Lương ngày',
      dataIndex: 'earnedBaseSalary',
      key: 'earnedBaseSalary',
      align: 'right',
      width: 120,
      render: money,
    },
    {
      title: 'Phụ cấp ngày',
      dataIndex: 'earnedAllowance',
      key: 'earnedAllowance',
      align: 'right',
      width: 120,
      render: money,
    },
  ];

  const otColumns = [
    { title: 'Ngày', dataIndex: 'workDate', key: 'workDate', render: fmtDate },
    { title: 'Loại ngày', dataIndex: 'dayType', key: 'dayType', render: getOvertimeDayTypeLabel },
    { title: 'Khung giờ', dataIndex: 'timeBand', key: 'timeBand', render: getOvertimeTimeBandLabel },
    { title: 'Số giờ OT', dataIndex: 'overtimeHours', key: 'overtimeHours', align: 'right', render: (v) => `${num(v)}h` },
    { title: 'Đơn giá giờ', dataIndex: 'hourlyWage', key: 'hourlyWage', align: 'right', render: money },
    { title: 'Hệ số', dataIndex: 'multiplier', key: 'multiplier', align: 'right', render: (v) => `×${num(v)}` },
    { title: 'Thành tiền', dataIndex: 'earnedAmount', key: 'earnedAmount', align: 'right', render: (v) => <strong>{money(v)}</strong> },
  ];

  const dailyRows = (detail?.dailyBreakdown || []).filter(
    (d) => Number(d.standardHours || 0) > 0 || Number(d.overtimeHours || 0) > 0 || (d.sourceStatus !== 'REST' && d.sourceStatus !== 'DAY_OFF'),
  );

  return (
    <Modal
      title={detail ? `Phiếu lương · ${detail.fullName} · Tháng ${detail.month}/${detail.year}` : 'Chi tiết phiếu lương'}
      open={open}
      onCancel={onClose}
      footer={null}
      width="min(1120px, calc(100vw - 32px))"
      destroyOnClose
    >
      {loading && (
        <div className="flex justify-center py-12">
          <Spin tip="Đang tải chi tiết phiếu lương..." />
        </div>
      )}
      {!loading && error && <Alert type="error" showIcon message={error} />}
      {!loading && !error && detail && (
        <div className="space-y-5">
          <Descriptions bordered size="small" column={{ xs: 1, sm: 2, md: 3 }}>
            <Descriptions.Item label="Nhân viên">
              <strong>{detail.fullName || 'Chưa xác định'}</strong>
            </Descriptions.Item>
            <Descriptions.Item label="Mã nhân viên">{detail.employeeCode || '—'}</Descriptions.Item>
            <Descriptions.Item label="Email công vụ">{detail.email || '—'}</Descriptions.Item>
            <Descriptions.Item label="Chức danh">{detail.jobTitle || '—'}</Descriptions.Item>
            <Descriptions.Item label="Phòng ban">{detail.departmentName || '—'}</Descriptions.Item>
            <Descriptions.Item label="Chi nhánh">{detail.branchName || '—'}</Descriptions.Item>
            <Descriptions.Item label="Kỳ lương">
              Tháng {detail.month}/{detail.year}
              {detail.periodStartDate && detail.periodEndDate
                ? ` (${fmtDate(detail.periodStartDate)} → ${fmtDate(detail.periodEndDate)})`
                : ''}
            </Descriptions.Item>
            <Descriptions.Item label="Bản tính lương">
              Lần {detail.revisionNumber || 1}{' '}
              {detail.revisionState && <Tag className="ml-1">{getPayrollRevisionStatusLabel(detail.revisionState)}</Tag>}
            </Descriptions.Item>
            <Descriptions.Item label="Lương HĐ chuẩn tháng">
              {detail.contractBaseSalary != null
                ? `${money(detail.contractBaseSalary)} + PC ${detail.allowanceNote === 'Không áp dụng' ? 'Không áp dụng' : money(detail.contractAllowance)}`
                : '—'}
            </Descriptions.Item>
          </Descriptions>

          <div className="grid grid-cols-1 gap-4 lg:grid-cols-2">
            <div className="rounded-xl border border-slate-200 bg-slate-50/70 p-4">
              <h4 className="mb-3 text-sm font-semibold text-slate-800">Tổng hợp công trong kỳ</h4>
              <div className="grid grid-cols-2 gap-y-2 text-sm">
                <span className="text-slate-600">Ngày công chuẩn kỳ</span>
                <span className="text-right font-medium">{detail.nominalWorkdays ?? '—'} ngày</span>
                <span className="text-slate-600">Giờ chuẩn / Thực tế</span>
                <span className="text-right font-medium">{num(detail.standardHours)}h / {num(detail.actualHours)}h</span>
                <span className="text-slate-600">Giờ hưởng lương / Không lương</span>
                <span className="text-right font-medium">{num(detail.paidHours)}h / {num(detail.unpaidHours)}h</span>
                <span className="text-slate-600">Tổng đi muộn / Về sớm</span>
                <span className={`text-right font-medium ${(detail.lateMinutes || 0) > 0 || (detail.earlyMinutes || 0) > 0 ? 'text-amber-700' : ''}`}>
                  {detail.lateMinutes || 0} phút / {detail.earlyMinutes || 0} phút
                </span>
                <span className="text-slate-600">Nghỉ phép hưởng lương</span>
                <span className="text-right font-medium">{num(detail.leaveDays)} ngày</span>
                <span className="text-slate-600">Nghỉ không lương</span>
                <span className="text-right font-medium">{detail.unpaidLeaveWorkdays || 0} ngày</span>
                <span className="text-slate-600">Tổng giờ làm thêm (OT)</span>
                <span className="text-right font-medium">{num(detail.otHours)}h</span>
              </div>
            </div>

            <div className="rounded-xl border border-slate-200 bg-white p-4">
              <h4 className="mb-3 text-sm font-semibold text-slate-800">Chi tiết thu nhập &amp; khấu trừ</h4>
              <div className="grid grid-cols-2 gap-y-2 text-sm">
                <span className="text-slate-600">Lương hợp đồng theo công</span>
                <span className="text-right font-medium">{money(detail.baseSalary)}</span>
                <span className="text-slate-600">Phụ cấp theo công</span>
                <span className="text-right font-medium">
                  {money(detail.allowance)}
                  {detail.allowanceNote && (
                    <span className="ml-1.5 text-xs font-normal text-slate-400">({detail.allowanceNote})</span>
                  )}
                </span>
                <span className="text-slate-600">Lương làm thêm (OT)</span>
                <span className="text-right font-medium">{money(detail.otSalary)}</span>
                <span className="font-medium text-slate-800">Tổng thu nhập (Gross)</span>
                <span className="text-right font-semibold text-slate-900">{money(detail.grossSalary)}</span>
                <span className="text-slate-600">Khấu trừ</span>
                <span className="text-right text-rose-700">− {money(detail.deductions)}</span>
                <span className="text-slate-600">Tạm ứng đã chi</span>
                <span className="text-right text-rose-700">− {money(detail.advanceAmount)}</span>
                <span className="text-slate-600">Bảo hiểm NLĐ đóng (10,5%)</span>
                <span className="text-right text-rose-700">− {money(detail.employeeInsurance)}</span>
              </div>
              <Divider className="my-3" />
              <div className="flex items-center justify-between">
                <span className="text-base font-bold text-slate-800">Lương thực nhận (Net)</span>
                <span className="text-lg font-bold text-indigo-700">{money(detail.netSalary)}</span>
              </div>
              <p className="mt-2 text-xs text-slate-500">
                Căn cứ đóng BHXH: {money(detail.insuranceBasis)} · Phần doanh nghiệp đóng: {money(detail.employerInsurance)}
              </p>
            </div>
          </div>

          {(detail.overtimeBreakdown || []).length > 0 && (
            <div>
              <h4 className="mb-2 text-sm font-semibold text-slate-800">Chi tiết làm thêm giờ (OT)</h4>
              <Table
                rowKey={(r, idx) => `${r.workDate}-${idx}`}
                size="small"
                pagination={false}
                columns={otColumns}
                dataSource={detail.overtimeBreakdown}
                scroll={{ x: 700 }}
              />
            </div>
          )}

          <div>
            <h4 className="mb-2 text-sm font-semibold text-slate-800">
              Chi tiết công &amp; lương theo ngày ({dailyRows.length} ngày)
            </h4>
            <Table
              rowKey="workDate"
              size="small"
              pagination={{ pageSize: 10, showSizeChanger: false }}
              columns={dailyColumns}
              dataSource={dailyRows}
              scroll={{ x: 1020 }}
            />
          </div>
        </div>
      )}
    </Modal>
  );
};

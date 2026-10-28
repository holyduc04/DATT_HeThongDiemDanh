import React from 'react';
import { Alert, Card, Empty } from 'antd';
import { BadgeDollarSign } from 'lucide-react';

export const PayrollAdjustments = () => <div className="space-y-5 pb-12">
  <header className="rounded-2xl border border-slate-200 bg-white p-5">
    <h1 className="flex items-center gap-2 text-xl font-bold text-slate-800"><BadgeDollarSign size={22} className="text-indigo-600" />Kỳ điều chỉnh lương</h1>
    <p className="mt-1 text-sm text-slate-500">HR xác nhận, Giám đốc duyệt, Kế toán chi hoặc thu hồi phần chênh lệch đã được tính.</p>
  </header>
  <Alert type="info" showIcon message="Số tiền chênh lệch được tính từ hai phiên bản bảng công và bảng lương có chứng cứ." description="Không nhập số tiền thủ công và không thay đổi bảng lương gốc đã chi." />
  <Card title="Đợt điều chỉnh" className="rounded-2xl"><Empty description="Chưa có đợt điều chỉnh trong phạm vi được xem" /></Card>
</div>;

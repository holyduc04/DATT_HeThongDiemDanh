import React from 'react';
import { Alert, Card, Empty } from 'antd';
import { ClipboardCheck } from 'lucide-react';

export const LateRequestIntakes = () => <div className="space-y-5 pb-12">
  <header className="rounded-2xl border border-slate-200 bg-white p-5">
    <h1 className="flex items-center gap-2 text-xl font-bold text-slate-800"><ClipboardCheck size={22} className="text-indigo-600" />Tiếp nhận đơn sau kỳ lương</h1>
    <p className="mt-1 text-sm text-slate-500">Xem đề nghị của nhân viên và xử lý trong phạm vi được phân quyền.</p>
  </header>
  <Alert type="info" showIcon message="Tiếp nhận đơn chỉ mở đường xử lý, chưa xác định số tiền chênh lệch." description="Kỳ lương đã chi được giữ nguyên; khoản chi hoặc thu hồi phát sinh ở kỳ điều chỉnh riêng." />
  <Card title="Hồ sơ tiếp nhận" className="rounded-2xl"><Empty description="Chưa có hồ sơ trong phạm vi được xem" /></Card>
</div>;

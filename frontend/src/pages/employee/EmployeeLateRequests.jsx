import React from 'react';
import { Alert, Card, Empty } from 'antd';
import { FileClock } from 'lucide-react';

export const EmployeeLateRequests = () => <div className="space-y-5 pb-12">
  <header className="rounded-2xl border border-slate-200 bg-white p-5">
    <h1 className="flex items-center gap-2 text-xl font-bold text-slate-800"><FileClock size={22} className="text-indigo-600" />Đơn từ sau kỳ lương</h1>
    <p className="mt-1 text-sm text-slate-500">Theo dõi đề nghị nộp đơn cho kỳ đã chi lương.</p>
  </header>
  <Alert type="info" showIcon message="Đơn sau kỳ lương cần được Nhân sự ủy quyền trước khi nộp." description="Sau khi kỳ công được mở, bạn có 48 giờ để nộp đơn đúng ngày và nội dung đã được duyệt tiếp nhận." />
  <Card title="Đề nghị của tôi" className="rounded-2xl"><Empty description="Chưa có đề nghị nào trong kỳ được chọn" /></Card>
</div>;

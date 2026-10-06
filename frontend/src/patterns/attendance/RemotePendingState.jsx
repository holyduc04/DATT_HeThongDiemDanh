import React from 'react';
import { BaseAttendanceState } from './BaseAttendanceState';
import { Clock, Laptop, RefreshCw } from 'lucide-react';

/**
 * RemotePendingState
 * Trạng thái: Nhân viên đã nộp đơn điểm danh làm từ xa, đang chờ Quản lý duyệt.
 * Tắt camera văn phòng, khóa nút check-in/out, hiển thị thông báo chờ phê duyệt.
 */
export class RemotePendingState extends BaseAttendanceState {
  constructor(statusData = null) {
    super('REMOTE_PENDING');
    this.statusData = statusData;
  }

  isCameraActive() {
    return false;
  }

  canCheckIn() {
    return false;
  }

  canCheckOut() {
    return false;
  }

  canSubmitRemote() {
    return false;
  }

  getActionTitle() {
    return 'Đang chờ duyệt làm từ xa';
  }

  getBadgeInfo() {
    return {
      label: 'Chờ duyệt làm từ xa',
      colorClass: 'bg-amber-50 text-amber-700 border-amber-200',
    };
  }

  getGuidanceText() {
    return 'Đơn điểm danh làm từ xa của bạn đã được gửi tới cấp Quản lý. Vui lòng chờ phê duyệt để kích hoạt ca làm.';
  }

  renderHero(context, handlers) {
    return (
      <div className="bg-white rounded-2xl border border-slate-200 shadow-sm overflow-hidden p-6 sm:p-8 text-center space-y-5">
        <div className="w-16 h-16 rounded-2xl bg-amber-50 text-amber-600 flex items-center justify-center mx-auto shadow-sm">
          <Clock size={34} />
        </div>

        <div>
          <div className="inline-flex items-center gap-1.5 px-3 py-1 rounded-full text-xs font-semibold bg-amber-50 text-amber-700 border border-amber-200 mb-2">
            <Laptop size={13} />
            <span>Chấm công làm việc từ xa</span>
          </div>
          <h3 className="text-xl font-bold text-slate-800">
            Đơn điểm danh đang chờ phê duyệt
          </h3>
          <p className="text-xs text-slate-500 mt-1 max-w-md mx-auto">
            Hệ thống đã chuyển yêu cầu điểm danh làm việc từ xa tới Trưởng bộ phận. Ca làm việc sẽ tự động ghi nhận khi đơn được chấp thuận.
          </p>
        </div>

        <div className="pt-2">
          <button
            onClick={handlers.onRefresh}
            className="inline-flex items-center gap-2 px-4 py-2 bg-slate-100 hover:bg-slate-200 text-slate-700 rounded-xl text-xs font-semibold transition"
          >
            <RefreshCw size={14} />
            <span>Kiểm tra trạng thái phê duyệt</span>
          </button>
        </div>
      </div>
    );
  }
}

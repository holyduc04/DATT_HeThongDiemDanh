import React from 'react';
import { BaseAttendanceState } from './BaseAttendanceState';
import { Clock, Laptop, LogOut, RefreshCw } from 'lucide-react';

/**
 * RemotePendingState
 * Trạng thái: Nhân viên đã nộp đơn điểm danh làm từ xa, đang chờ Quản lý duyệt (chưa check-out).
 * Cho phép bấm Check-out cuối ca để bảo toàn đủ giờ ra ca nếu Quản lý duyệt muộn.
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

  canSubmitRemoteCheckOut() {
    return true;
  }

  getActionTitle() {
    return 'Chốt Check-out cuối ca từ xa';
  }

  getBadgeInfo() {
    return {
      label: 'Chờ duyệt làm từ xa',
      colorClass: 'bg-amber-50 text-amber-700 border-amber-200',
    };
  }

  getGuidanceText() {
    return 'Đơn làm việc từ xa đang chờ Quản lý duyệt. Khi hết ca bạn vẫn có thể bấm Check-out cuối ca để giữ nguyên giờ ra ca.';
  }

  renderHero(context, handlers) {
    const checkInTime = this.statusData?.checkInTime;

    return (
      <div className="bg-white rounded-2xl border border-slate-200 shadow-sm overflow-hidden p-6 sm:p-8 text-center space-y-5">
        <div className="w-16 h-16 rounded-2xl bg-amber-50 text-amber-600 flex items-center justify-center mx-auto shadow-sm">
          <Clock size={34} />
        </div>

        <div>
          <div className="inline-flex items-center gap-1.5 px-3 py-1 rounded-md text-xs font-semibold bg-amber-50 text-amber-700 mb-2">
            <Laptop size={13} />
            <span>Chấm công làm việc từ xa</span>
          </div>
          <h3 className="text-xl font-bold text-slate-800">
            Đơn điểm danh đang chờ phê duyệt
          </h3>
          <p className="text-xs text-slate-500 mt-1 max-w-md mx-auto">
            {checkInTime ? <>Đã ghi nhận giờ bắt đầu lúc <strong className="text-slate-700">{checkInTime}</strong>. </> : null}
            Khi kết thúc ca làm việc, bạn vẫn có thể bấm <strong>Check-out cuối ca</strong> để lưu đủ giờ công trong lúc chờ Quản lý duyệt.
          </p>
        </div>

        <div className="pt-2 flex flex-wrap items-center justify-center gap-2.5">
          {handlers.onRemoteCheckOut && (
            <button
              type="button"
              onClick={() => handlers.onRemoteCheckOut()}
              className="inline-flex items-center gap-2 px-5 py-2.5 bg-indigo-600 hover:bg-indigo-500 text-white rounded-xl text-xs font-semibold shadow-sm transition"
            >
              <LogOut size={15} />
              <span>{this.getActionTitle()}</span>
            </button>
          )}
          <button
            type="button"
            onClick={handlers.onRefresh}
            className="inline-flex items-center gap-2 px-4 py-2.5 bg-slate-100 hover:bg-slate-200 text-slate-700 rounded-xl text-xs font-semibold transition"
          >
            <RefreshCw size={14} />
            <span>Kiểm tra trạng thái</span>
          </button>
        </div>
      </div>
    );
  }
}

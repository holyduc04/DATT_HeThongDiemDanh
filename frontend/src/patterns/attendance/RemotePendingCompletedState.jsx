import React from 'react';
import { BaseAttendanceState } from './BaseAttendanceState';
import { Clock, Laptop, RefreshCw } from 'lucide-react';

/**
 * RemotePendingCompletedState
 * Trạng thái: Nhân viên đã Check-in & Check-out từ xa nhưng đơn làm việc từ xa vẫn đang chờ Quản lý duyệt.
 * Bảo toàn đủ checkInTime và checkOutTime để khi quản lý duyệt (kể cả qua ngày) vẫn tính đủ công.
 */
export class RemotePendingCompletedState extends BaseAttendanceState {
  constructor(statusData = null) {
    super('REMOTE_PENDING_COMPLETED');
    this.statusData = statusData;
  }

  getActionTitle() {
    return 'Đã ra ca — Chờ duyệt từ xa';
  }

  getBadgeInfo() {
    return {
      label: 'Chờ duyệt từ xa (Đã ra ca)',
      colorClass: 'bg-amber-50 text-amber-700 border-amber-200',
    };
  }

  getGuidanceText() {
    return 'Hệ thống đã ghi nhận đủ giờ vào và giờ ra ca từ xa của bạn. Công sẽ được chốt tự động ngay khi Quản lý phê duyệt.';
  }

  renderHero(context, handlers) {
    const checkInTime = this.statusData?.checkInTime || '--:--';
    const checkOutTime = this.statusData?.checkOutTime || '--:--';

    return (
      <div className="bg-white rounded-2xl border border-slate-200 shadow-sm overflow-hidden p-6 sm:p-8 text-center space-y-5">
        <div className="w-16 h-16 rounded-2xl bg-amber-50 text-amber-600 flex items-center justify-center mx-auto shadow-sm">
          <Clock size={34} />
        </div>

        <div>
          <div className="inline-flex items-center gap-1.5 px-3 py-1 rounded-md text-xs font-semibold bg-amber-50 text-amber-700 mb-2">
            <Laptop size={13} />
            <span>Đã chốt giờ ra ca từ xa</span>
          </div>
          <h3 className="text-xl font-bold text-slate-800">
            Đã ghi nhận đủ giờ vào – ra, đang chờ phê duyệt
          </h3>
          <p className="text-xs text-slate-500 mt-1 max-w-md mx-auto">
            Thời gian ghi nhận: <strong className="text-slate-700">{checkInTime} → {checkOutTime}</strong>. Khi Quản lý duyệt yêu cầu từ xa, công ngày này sẽ được tính đầy đủ mà không cần giải trình bổ sung.
          </p>
        </div>

        <div className="pt-2">
          <button
            type="button"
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

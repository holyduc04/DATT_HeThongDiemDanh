import React from 'react';
import { BaseAttendanceState } from './BaseAttendanceState';
import { Clock, Laptop, RefreshCw, RotateCcw } from 'lucide-react';

/**
 * RemoteCheckoutPendingState
 * Trạng thái: Đã Check-in hợp lệ tại văn phòng và đã gửi yêu cầu Check-out từ xa, chờ Quản lý duyệt.
 */
export class RemoteCheckoutPendingState extends BaseAttendanceState {
  constructor(statusData = null) {
    super('REMOTE_CHECKOUT_PENDING');
    this.statusData = statusData;
  }

  getActionTitle() {
    return 'Chờ duyệt Check-out từ xa';
  }

  getBadgeInfo() {
    return {
      label: 'Chờ duyệt ra ca từ xa',
      colorClass: 'bg-amber-50 text-amber-700 border-amber-200',
    };
  }

  getGuidanceText() {
    return 'Giờ vào ca tại văn phòng và yêu cầu Check-out từ xa đã được ghi nhận. Bạn có thể thu hồi nếu quay lại văn phòng để Check-out trực tiếp.';
  }

  renderHero(context, handlers) {
    const checkInTime = this.statusData?.checkInTime || '--:--';
    const checkOutTime = this.statusData?.checkOutTime || '--:--';
    const attendanceId = this.statusData?.attendanceId;

    return (
      <div className="bg-white rounded-2xl border border-slate-200 shadow-sm overflow-hidden p-6 sm:p-8 text-center space-y-5">
        <div className="w-16 h-16 rounded-2xl bg-amber-50 text-amber-600 flex items-center justify-center mx-auto shadow-sm">
          <Clock size={34} />
        </div>

        <div>
          <div className="inline-flex items-center gap-1.5 px-3 py-1 rounded-md text-xs font-semibold bg-amber-50 text-amber-700 mb-2">
            <Laptop size={13} />
            <span>Yêu cầu Check-out từ xa</span>
          </div>
          <h3 className="text-xl font-bold text-slate-800">
            Đang chờ duyệt giờ Check-out từ xa
          </h3>
          <p className="text-xs text-slate-500 mt-1 max-w-md mx-auto">
            Vào ca văn phòng: <strong className="text-slate-700">{checkInTime}</strong> · Ra ca từ xa: <strong className="text-slate-700">{checkOutTime}</strong>. Giờ vào ca buổi sáng của bạn luôn được bảo toàn.
          </p>
        </div>

        <div className="pt-2 flex flex-wrap items-center justify-center gap-2">
          <button
            type="button"
            onClick={handlers.onRefresh}
            className="inline-flex items-center gap-2 px-4 py-2 bg-slate-100 hover:bg-slate-200 text-slate-700 rounded-xl text-xs font-semibold transition"
          >
            <RefreshCw size={14} />
            <span>Kiểm tra trạng thái</span>
          </button>
          {attendanceId && handlers.onCancelRemote && (
            <button
              type="button"
              onClick={() => handlers.onCancelRemote({ id: attendanceId, date: 'hôm nay' })}
              className="inline-flex items-center gap-2 px-4 py-2 border border-rose-200 bg-rose-50 hover:bg-rose-100 text-rose-700 rounded-xl text-xs font-semibold transition"
            >
              <RotateCcw size={14} />
              <span>Thu hồi Check-out từ xa</span>
            </button>
          )}
        </div>
      </div>
    );
  }
}

import React from 'react';
import { BaseAttendanceState } from './BaseAttendanceState';
import { Laptop, CheckCircle2, Clock } from 'lucide-react';

/**
 * RemoteInShiftState
 * Trạng thái: Đơn làm việc từ xa đã được phê duyệt, nhân viên đang trong ca làm việc.
 * Cho phép xác nhận tan ca từ xa mà không cần quét camera văn phòng.
 */
export class RemoteInShiftState extends BaseAttendanceState {
  constructor(statusData = null) {
    super('REMOTE_IN_SHIFT');
    this.statusData = statusData;
  }

  isCameraActive() {
    return false;
  }

  canCheckIn() {
    return false;
  }

  canCheckOut() {
    return true;
  }

  canSubmitRemote() {
    return false;
  }

  canSubmitRemoteCheckOut() {
    return true;
  }

  getActionTitle() {
    return 'Xác nhận Tan Ca Từ Xa';
  }

  getBadgeInfo() {
    return {
      label: 'Làm việc từ xa (Đã duyệt)',
      colorClass: 'bg-blue-50 text-blue-700 border-blue-200',
    };
  }

  getGuidanceText() {
    return 'Bạn đang trong ca làm việc từ xa được phê duyệt. Khi hết giờ làm việc, bấm nút bên dưới để chốt tan ca.';
  }

  renderHero(context, handlers) {
    const checkInTime = this.statusData?.checkInTime;

    return (
      <div className="bg-white rounded-2xl border border-slate-200 shadow-sm overflow-hidden p-6 sm:p-8 text-center space-y-6">
        <div className="w-16 h-16 rounded-2xl bg-blue-50 text-blue-600 flex items-center justify-center mx-auto shadow-sm">
          <Laptop size={34} />
        </div>

        <div>
          <div className="inline-flex items-center gap-1.5 px-3 py-1 rounded-full text-xs font-semibold bg-blue-50 text-blue-700 border border-blue-200 mb-2">
            <CheckCircle2 size={13} />
            <span>Làm việc từ xa đã được phê duyệt</span>
          </div>
          <h3 className="text-xl font-bold text-slate-800">
            Đang trong ca làm việc từ xa
          </h3>
          <p className="text-xs text-slate-500 mt-1 max-w-md mx-auto">
            Thời gian bắt đầu: <strong className="text-slate-700">{checkInTime || 'Đã kích hoạt'}</strong>. Khi kết thúc ngày làm việc, vui lòng bấm xác nhận để chốt giờ tan ca.
          </p>
        </div>

        <div className="pt-2">
          <button
            onClick={() => handlers.onRemoteCheckOut && handlers.onRemoteCheckOut()}
            className="inline-flex items-center gap-2 px-6 py-3 bg-indigo-600 hover:bg-indigo-500 text-white rounded-xl text-xs font-semibold shadow-md transition"
          >
            <Clock size={16} />
            <span>{this.getActionTitle()}</span>
          </button>
        </div>
      </div>
    );
  }
}

import React from 'react';
import { Clock, RefreshCw } from 'lucide-react';
import { BaseAttendanceState } from './BaseAttendanceState';

/**
 * AwaitingCheckInState
 * Trạng thái: Đầu ngày / Chưa vào ca.
 * Cho phép điểm danh vào ca bằng camera hoặc làm từ xa; nếu đã ngoài khung giờ ca thì khóa chấm công và hiển thị thông báo đồng bộ với backend.
 */
export class AwaitingCheckInState extends BaseAttendanceState {
  constructor(statusData = null) {
    super('AWAITING_CHECK_IN');
    this.statusData = statusData;
  }

  isOutsideWindow() {
    return Boolean(this.statusData?.outsideShiftWindow);
  }

  isCameraActive() {
    return !this.isOutsideWindow();
  }

  canCheckIn() {
    return !this.isOutsideWindow();
  }

  canCheckOut() {
    return false;
  }

  canSubmitRemote() {
    return !this.isOutsideWindow();
  }

  getActionTitle() {
    return this.isOutsideWindow() ? 'Ngoài khung giờ điểm danh' : 'Xác thực Vào Ca (Check-in)';
  }

  getBadgeInfo() {
    if (this.isOutsideWindow()) {
      return {
        label: 'Ngoài giờ làm việc',
        colorClass: 'bg-slate-100 text-slate-600 border-slate-200',
      };
    }
    return {
      label: 'Chưa vào ca',
      colorClass: 'bg-amber-50 text-amber-700 border-amber-200',
    };
  }

  getGuidanceText() {
    if (this.isOutsideWindow()) {
      return this.statusData?.outsideShiftMessage || 'Hiện không trong thời gian điểm danh của ca làm việc nào.';
    }
    return 'Vui lòng đưa khuôn mặt vào giữa khung ngắm để thực hiện Check-in vào ca làm việc.';
  }

  renderHero(context, handlers) {
    const { FaceCameraComponent, onRefresh } = handlers;
    if (this.isOutsideWindow()) {
      return (
        <div className="bg-white rounded-2xl border border-slate-200 shadow-xs p-8 text-center space-y-4">
          <div className="w-12 h-12 rounded-2xl bg-slate-100 text-slate-500 flex items-center justify-center mx-auto">
            <Clock size={24} />
          </div>
          <div className="space-y-1.5">
            <h3 className="text-base font-bold text-slate-800">Ngoài khung giờ điểm danh</h3>
            <p className="text-xs text-slate-600 max-w-md mx-auto">
              {this.statusData?.outsideShiftMessage || 'Hiện không trong thời gian điểm danh của ca làm việc nào.'}
            </p>
          </div>
          {typeof onRefresh === 'function' && (
            <button
              type="button"
              onClick={onRefresh}
              className="inline-flex items-center gap-1.5 px-4 py-2 rounded-xl border border-slate-300 bg-white hover:bg-slate-50 text-xs font-semibold text-slate-700 transition"
            >
              <RefreshCw size={14} />
              <span>Làm mới trạng thái</span>
            </button>
          )}
        </div>
      );
    }
    return (
      <div className="space-y-4">
        {FaceCameraComponent && (
          <FaceCameraComponent
            mode="check-in"
            selectedShiftId={handlers.selectedShiftId}
            actionTitle={this.getActionTitle()}
            onSuccess={handlers.onSuccess}
          />
        )}
      </div>
    );
  }
}

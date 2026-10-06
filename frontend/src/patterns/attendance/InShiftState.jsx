import React from 'react';
import { BaseAttendanceState } from './BaseAttendanceState';
import { Clock, CheckCircle } from 'lucide-react';

/**
 * InShiftState
 * Trạng thái: Đã Check-in thành công, đang làm việc trong ca.
 * ẨN 100% lối vào Check-in; chỉ hiển thị thông tin ca và mở lối vào Check-out.
 */
export class InShiftState extends BaseAttendanceState {
  constructor(statusData = null) {
    super('IN_SHIFT');
    this.statusData = statusData;
  }

  isCameraActive() {
    return true;
  }

  canCheckIn() {
    return false; // ẨN HOÀN TOÀN lối vào Check-in
  }

  canCheckOut() {
    return true;
  }

  canSubmitRemote() {
    return false;
  }

  getActionTitle() {
    return 'Xác thực Tan Ca (Check-out)';
  }

  getBadgeInfo() {
    return {
      label: 'Đang trong ca làm việc',
      colorClass: 'bg-indigo-50 text-indigo-700 border-indigo-200',
    };
  }

  getGuidanceText() {
    return 'Bạn đã vào ca thành công. Khi kết thúc ca làm, bấm nút bên dưới để thực hiện Check-out tan ca.';
  }

  renderHero(context, handlers) {
    const { FaceCameraComponent } = handlers;
    const checkInTime = this.statusData?.checkInTime;

    return (
      <div className="space-y-4">
        {/* Banner thông báo đã vào ca */}
        <div className="p-3.5 bg-emerald-50 rounded-xl border border-emerald-200 flex items-center justify-between text-xs text-emerald-900">
          <div className="flex items-center gap-2">
            <CheckCircle size={16} className="text-emerald-600 shrink-0" />
            <span>
              Đã ghi nhận <strong>Check-in Vào Ca</strong>
              {checkInTime ? ` lúc ${checkInTime}` : ''}.
            </span>
          </div>
          <span className="font-semibold text-emerald-700 bg-emerald-100/70 px-2 py-0.5 rounded-full text-[11px]">
            Đang tính công
          </span>
        </div>

        {FaceCameraComponent && (
          <FaceCameraComponent
            mode="check-out"
            actionTitle={this.getActionTitle()}
            onSuccess={handlers.onSuccess}
          />
        )}
      </div>
    );
  }
}

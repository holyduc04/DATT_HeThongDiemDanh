import React from 'react';
import { BaseAttendanceState } from './BaseAttendanceState';

/**
 * AwaitingCheckInState
 * Trạng thái: Đầu ngày / Chưa vào ca.
 * Cho phép điểm danh vào ca bằng camera hoặc làm từ xa; tuyệt đối ẩn lối vào Check-out.
 */
export class AwaitingCheckInState extends BaseAttendanceState {
  constructor(statusData = null) {
    super('AWAITING_CHECK_IN');
    this.statusData = statusData;
  }

  isCameraActive() {
    return true;
  }

  canCheckIn() {
    return true;
  }

  canCheckOut() {
    return false;
  }

  canSubmitRemote() {
    return true;
  }

  getActionTitle() {
    return 'Xác thực Vào Ca (Check-in)';
  }

  getBadgeInfo() {
    return {
      label: 'Chưa vào ca',
      colorClass: 'bg-amber-50 text-amber-700 border-amber-200',
    };
  }

  getGuidanceText() {
    return 'Vui lòng đưa khuôn mặt vào giữa khung ngắm để thực hiện Check-in vào ca làm việc.';
  }

  renderHero(context, handlers) {
    const { FaceCameraComponent, onRemoteClick } = handlers;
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

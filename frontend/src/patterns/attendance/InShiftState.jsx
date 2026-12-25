import React from 'react';
import { BaseAttendanceState } from './BaseAttendanceState';
import { AlertCircle, CheckCircle, Laptop } from 'lucide-react';

/**
 * InShiftState
 * Trạng thái: Đã Check-in thành công, đang làm việc trong ca (hoặc đang mở bản ghi ngoài giờ chờ kết thúc).
 * ẨN 100% lối vào Check-in; chỉ hiển thị thông tin ca và mở lối vào Check-out.
 */
export class InShiftState extends BaseAttendanceState {
  constructor(statusData = null) {
    super('IN_SHIFT');
    this.statusData = statusData;
  }

  isOutTime() {
    return this.statusData?.status === 'OUT_TIME';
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

  canSubmitRemoteCheckOut() {
    return true;
  }

  getActionTitle() {
    return this.isOutTime() ? 'Xác thực Kết thúc (Ngoài giờ)' : 'Xác thực Tan Ca (Check-out)';
  }

  getBadgeInfo() {
    if (this.isOutTime()) {
      return {
        label: 'Ngoài giờ làm việc',
        colorClass: 'bg-amber-50 text-amber-700 border-amber-200',
      };
    }
    return {
      label: 'Đang trong ca làm việc',
      colorClass: 'bg-indigo-50 text-indigo-700 border-indigo-200',
    };
  }

  getGuidanceText() {
    if (this.isOutTime()) {
      return 'Bản ghi chấm công này nằm ngoài giờ ca làm việc và không tính công thường. Vui lòng xác thực kết thúc để hoàn tất.';
    }
    return 'Bạn đã vào ca thành công. Khi kết thúc ca làm, bấm nút bên dưới để thực hiện Check-out tan ca.';
  }

  renderHero(context, handlers) {
    const { FaceCameraComponent } = handlers;
    const checkInTime = this.statusData?.checkInTime;
    const outTime = this.isOutTime();

    return (
      <div className="space-y-4">
        {outTime ? (
          <div className="p-3.5 bg-amber-50 rounded-xl border border-amber-200 flex items-center justify-between gap-2 text-xs text-amber-900">
            <div className="flex items-center gap-2">
              <AlertCircle size={16} className="text-amber-600 shrink-0" />
              <span>
                Đã ghi nhận <strong>chấm công ngoài giờ làm việc</strong>
                {checkInTime ? ` lúc ${checkInTime}` : ''}.
              </span>
            </div>
            <span className="font-semibold text-amber-800 bg-amber-100 px-2 py-0.5 rounded-full text-[11px] shrink-0">
              Không tính công thường
            </span>
          </div>
        ) : (
          <div className="p-3.5 bg-emerald-50 rounded-xl border border-emerald-200 flex items-center justify-between gap-2 text-xs text-emerald-900">
            <div className="flex items-center gap-2">
              <CheckCircle size={16} className="text-emerald-600 shrink-0" />
              <span>
                Đã ghi nhận <strong>Check-in Vào Ca</strong>
                {checkInTime ? ` lúc ${checkInTime}` : ''}.
              </span>
            </div>
            <span className="font-semibold text-emerald-700 bg-emerald-100/70 px-2 py-0.5 rounded-full text-[11px] shrink-0">
              Đang tính công
            </span>
          </div>
        )}

        {FaceCameraComponent && (
          <FaceCameraComponent
            mode="check-out"
            actionTitle={this.getActionTitle()}
            onSuccess={handlers.onSuccess}
          />
        )}

        {handlers.onRemoteCheckOutModal && (
          <div className="flex flex-wrap items-center justify-between gap-3 rounded-xl border border-slate-200 bg-slate-50/80 px-4 py-3 text-xs text-slate-600">
            <span>Đang đi gặp khách hàng hoặc làm việc ngoài văn phòng không thể Check-out tại công ty?</span>
            <button
              type="button"
              onClick={handlers.onRemoteCheckOutModal}
              className="inline-flex items-center gap-1.5 rounded-lg border border-indigo-200 bg-white px-3 py-1.5 text-xs font-semibold text-indigo-700 transition hover:bg-indigo-50"
            >
              <Laptop size={14} />
              <span>Check-out từ xa</span>
            </button>
          </div>
        )}
      </div>
    );
  }
}

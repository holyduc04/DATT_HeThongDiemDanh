import React from 'react';
import { BaseAttendanceState } from './BaseAttendanceState';
import { CheckCircle2, Clock, Sparkles, CalendarCheck } from 'lucide-react';
import { getAttendanceStatusLabel } from '../../utils/displayLabels';

/**
 * ShiftCompletedState
 * Trạng thái: Đã hoàn tất cả Check-in và Check-out trong ngày.
 * Tắt hoàn toàn camera webcam, ẩn cả 2 lối vào Check-in và Check-out,
 * hiển thị Thẻ Tổng Kết Ca Làm Việc chuyên nghiệp và thân thiện.
 */
export class ShiftCompletedState extends BaseAttendanceState {
  constructor(statusData = null) {
    super('SHIFT_COMPLETED');
    this.statusData = statusData;
  }

  isCameraActive() {
    return false; // TẮT CAMERA HOÀN TOÀN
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
    return 'Đã hoàn tất ca làm việc';
  }

  getBadgeInfo() {
    return {
      label: 'Đã hoàn tất ca làm việc',
      colorClass: 'bg-emerald-50 text-emerald-700 border-emerald-200',
    };
  }

  getGuidanceText() {
    return 'Ca làm việc hôm nay của bạn đã được ghi nhận đầy đủ cả lượt vào và lượt ra.';
  }

  renderHero(context, handlers) {
    const status = this.statusData?.status;
    const checkInTime = this.statusData?.checkInTime || '--:--';
    const checkOutTime = this.statusData?.checkOutTime || '--:--';
    const statusLabel = getAttendanceStatusLabel(status);

    return (
      <div className="bg-white rounded-2xl border border-slate-200 shadow-sm overflow-hidden p-6 sm:p-8 text-center space-y-6">
        <div className="w-16 h-16 rounded-2xl bg-emerald-50 text-emerald-600 flex items-center justify-center mx-auto shadow-sm">
          <CheckCircle2 size={36} />
        </div>

        <div>
          <div className="inline-flex items-center gap-1.5 px-3 py-1 rounded-full text-xs font-semibold bg-emerald-50 text-emerald-700 border border-emerald-200 mb-2">
            <Sparkles size={13} />
            <span>Đã hoàn thành ca làm việc hôm nay</span>
          </div>
          <h3 className="text-xl font-bold text-slate-800">
            Chấm công hoàn tất thành công!
          </h3>
          <p className="text-xs text-slate-500 mt-1 max-w-md mx-auto">
            Hệ thống đã lưu đầy đủ dữ liệu sinh trắc học và thời gian làm việc. Chúc bạn có thời gian nghỉ ngơi thoải mái!
          </p>
        </div>

        {/* Thẻ Thống Kê 2 Mốc Giờ */}
        <div className="grid grid-cols-1 sm:grid-cols-3 gap-3 max-w-lg mx-auto text-left">
          <div className="p-3.5 bg-slate-50 rounded-xl border border-slate-200/80">
            <div className="text-[11px] text-slate-400 font-medium mb-1">Giờ Vào Ca</div>
            <div className="text-sm font-bold text-slate-800 flex items-center gap-1.5">
              <Clock size={14} className="text-emerald-600" />
              <span>{checkInTime}</span>
            </div>
          </div>

          <div className="p-3.5 bg-slate-50 rounded-xl border border-slate-200/80">
            <div className="text-[11px] text-slate-400 font-medium mb-1">Giờ Tan Ca</div>
            <div className="text-sm font-bold text-slate-800 flex items-center gap-1.5">
              <Clock size={14} className="text-indigo-600" />
              <span>{checkOutTime}</span>
            </div>
          </div>

          <div className="p-3.5 bg-slate-50 rounded-xl border border-slate-200/80">
            <div className="text-[11px] text-slate-400 font-medium mb-1">Đánh Giá Công</div>
            <div className="text-sm font-bold text-emerald-700 truncate">
              {statusLabel}
            </div>
          </div>
        </div>

        <div className="pt-2">
          <button
            onClick={handlers.onRefresh}
            className="inline-flex items-center gap-2 px-4 py-2 bg-slate-100 hover:bg-slate-200 text-slate-700 rounded-xl text-xs font-semibold transition"
          >
            <CalendarCheck size={14} />
            <span>Làm mới dữ liệu hôm nay</span>
          </button>
        </div>
      </div>
    );
  }
}

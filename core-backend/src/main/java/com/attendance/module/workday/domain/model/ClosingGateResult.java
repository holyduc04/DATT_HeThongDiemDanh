package com.attendance.module.workday.domain.model;

import java.util.List;

/**
 * Kết quả kiểm tra cổng đóng kỳ dùng chung cho cả Xác nhận phòng ban và Khóa bảng công công ty.
 */
public record ClosingGateResult(
        boolean allowed,
        List<ClosingBlocker> shiftBlockers,
        long pendingLeaves,
        long pendingShiftChanges,
        long pendingCorrections,
        long pendingRemote,
        long pendingLateIntakes
) {
    public ClosingGateResult {
        shiftBlockers = shiftBlockers == null ? List.of() : List.copyOf(shiftBlockers);
    }

    public long totalPendingRequests() {
        return pendingLeaves + pendingShiftChanges + pendingCorrections + pendingRemote + pendingLateIntakes;
    }

    public String buildErrorMessage() {
        if (allowed) {
            return null;
        }
        if (totalPendingRequests() > 0) {
            return String.format(
                    "Còn đơn chờ xử lý trong kỳ: nghỉ/OT %d, đổi ca %d, giải trình %d, điểm danh từ xa %d, tiếp nhận muộn %d",
                    pendingLeaves, pendingShiftChanges, pendingCorrections, pendingRemote, pendingLateIntakes);
        }
        ClosingBlocker first = shiftBlockers.get(0);
        String who = first.employeeName() != null && !first.employeeName().isBlank()
                ? first.employeeName()
                : ("Nhân viên #" + first.userId());
        if (shiftBlockers.size() == 1) {
            return String.format("Còn 1 ca chưa hoàn tất: %s ngày %s (%s). Vui lòng xử lý trực tiếp trên bảng công nháp trước khi chốt.",
                    who, first.workDate(), first.reason());
        }
        return String.format("Còn %d ca chưa hoàn tất (ví dụ: %s ngày %s - %s). Vui lòng xử lý trên bảng công nháp trước khi chốt.",
                shiftBlockers.size(), who, first.workDate(), first.reason());
    }
}

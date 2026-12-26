package com.attendance.module.leave.service.workday;

/**
 * Mô tả bất biến cho 1 ca làm việc thực sự có hiệu lực trong ngày của nhân sự
 * (bao gồm ca thường/phân ca thủ công còn hiệu lực sau LIFO và ca tăng ca OT đã phê duyệt).
 * Nguồn sự thật duy nhất dùng chung cho Web (/schedules/my-calendar), Chatbot (query_schedule) và FE.
 */
public record ResolvedShift(
        String id,
        Long scheduleId,
        Long shiftId,
        String shiftCode,
        String shiftName,
        String startTime,
        String endTime,
        String effectiveStartTime,
        String effectiveEndTime,
        boolean isOvertime,
        Long otRequestId,
        String otStartAt,
        String otEndAt,
        boolean overridesDayOff,
        boolean allowRemoteWithoutGps,
        boolean waiveLate,
        boolean waiveEarlyLeave,
        String note
) {
}

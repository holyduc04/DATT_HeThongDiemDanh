package com.attendance.module.leave.service.workday;

import java.util.Optional;

/**
 * Chain of Responsibility: mỗi mắt xích đại diện cho đúng 1 trạng thái ngày độc lập.
 * Mắt xích đầu tiên khớp sẽ quyết định {@link DayStateOutcome}, giúp triệt tiêu hoàn toàn chuỗi {@code if/else}.
 */
public interface DayStateRule {
    Optional<DayStateOutcome> tryResolve(WorkdayResolutionContext ctx);
}

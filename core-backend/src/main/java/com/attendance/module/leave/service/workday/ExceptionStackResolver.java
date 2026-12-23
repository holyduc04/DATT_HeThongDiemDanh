package com.attendance.module.leave.service.workday;

import com.attendance.module.leave.model.CalendarException;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Thành phần thuần túy (pure function) thực thi luật <b>Overlay Stack (LIFO)</b> trên {@link CalendarException}:
 * <ol>
 *   <li>Chỉ nạp các tầng khớp ngày {@code date} và khớp phạm vi {@code (branchId, departmentId, shiftId)}.</li>
 *   <li>Khác quyết định / khác thời điểm: quyết định ban hành sau ({@code stackHeight} lớn hơn) nằm trên và thắng.</li>
 *   <li>Trong cùng một Thông báo ({@code sourcePolicyId} giống nhau): phạm vi hẹp hơn
 *       ({@code Ca > Phòng ban > Chi nhánh > Toàn công ty}) nằm trên phạm vi rộng hơn.</li>
 * </ol>
 */
@Component
public class ExceptionStackResolver {

    public CalendarException resolveTop(
            List<CalendarException> allExceptions,
            LocalDate date,
            Long branchId,
            Long departmentId,
            Long shiftId
    ) {
        List<CalendarException> stack = resolveStack(allExceptions, date, branchId, departmentId, shiftId);
        return stack.isEmpty() ? null : stack.get(0);
    }

    /**
     * Trả về toàn bộ Stack ngoại lệ khớp phạm vi theo thứ tự từ <b>Đỉnh (đang có hiệu lực) → Đáy (các tầng cũ bị đè)</b>.
     */
    public List<CalendarException> resolveStack(
            List<CalendarException> allExceptions,
            LocalDate date,
            Long branchId,
            Long departmentId,
            Long shiftId
    ) {
        if (allExceptions == null || allExceptions.isEmpty() || date == null) {
            return List.of();
        }
        List<CalendarException> matching = allExceptions.stream()
                .filter(ex -> ex != null && ex.matchesDate(date) && ex.matchesScope(branchId, departmentId, shiftId))
                .toList();
        if (matching.isEmpty()) {
            return List.of();
        }

        Map<Long, Long> policyStackHeight = new HashMap<>();
        for (CalendarException ex : matching) {
            if (ex.getSourcePolicyId() != null) {
                long exId = ex.getId() != null ? ex.getId() : Long.MIN_VALUE;
                policyStackHeight.merge(ex.getSourcePolicyId(), exId, Math::max);
            }
        }

        Comparator<CalendarException> ascOrder = Comparator
                .comparingLong((CalendarException ex) -> ex.getSourcePolicyId() != null
                        ? policyStackHeight.getOrDefault(ex.getSourcePolicyId(), Long.MIN_VALUE)
                        : (ex.getId() != null ? ex.getId() : Long.MIN_VALUE))
                .thenComparingInt(CalendarException::specificityScore)
                .thenComparingLong(ex -> ex.getId() != null ? ex.getId() : Long.MIN_VALUE);

        return matching.stream()
                .sorted(ascOrder.reversed())
                .toList();
    }
}

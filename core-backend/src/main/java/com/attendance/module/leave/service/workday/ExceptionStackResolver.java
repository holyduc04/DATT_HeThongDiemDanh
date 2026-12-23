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
        if (allExceptions == null || allExceptions.isEmpty() || date == null) {
            return null;
        }
        List<CalendarException> matching = allExceptions.stream()
                .filter(ex -> ex != null && ex.matchesDate(date) && ex.matchesScope(branchId, departmentId, shiftId))
                .toList();
        if (matching.isEmpty()) {
            return null;
        }

        Map<Long, Long> policyStackHeight = new HashMap<>();
        for (CalendarException ex : matching) {
            if (ex.getSourcePolicyId() != null) {
                long exId = ex.getId() != null ? ex.getId() : Long.MIN_VALUE;
                policyStackHeight.merge(ex.getSourcePolicyId(), exId, Math::max);
            }
        }

        return matching.stream()
                .max(Comparator
                        .comparingLong((CalendarException ex) -> ex.getSourcePolicyId() != null
                                ? policyStackHeight.getOrDefault(ex.getSourcePolicyId(), Long.MIN_VALUE)
                                : (ex.getId() != null ? ex.getId() : Long.MIN_VALUE))
                        .thenComparingInt(CalendarException::specificityScore)
                        .thenComparingLong(ex -> ex.getId() != null ? ex.getId() : Long.MIN_VALUE))
                .orElse(null);
    }
}

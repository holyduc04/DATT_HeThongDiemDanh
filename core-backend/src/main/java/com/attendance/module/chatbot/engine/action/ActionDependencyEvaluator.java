package com.attendance.module.chatbot.engine.action;

import com.attendance.module.auth.model.User;
import com.attendance.enums.EmployeeRequestType;
import com.attendance.module.leave.repository.EmployeeRequestRepository;
import com.attendance.module.leave.service.AnnualLeaveService;
import com.attendance.module.schedule.model.UserShiftSchedule;
import com.attendance.module.schedule.repository.UserShiftScheduleRepository;
import lombok.Builder;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.sql.Date;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;

/**
 * Động cơ thẩm định điều kiện tiên quyết và các yếu tố phụ thuộc (Precondition Dependency Evaluator)
 * trước khi khởi tạo hoặc đề xuất tác vụ nghỉ phép / đổi ca.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ActionDependencyEvaluator {

    @Autowired(required = false)
    private final UserShiftScheduleRepository scheduleRepository;

    @Autowired(required = false)
    private final AnnualLeaveService annualLeaveService;

    @Autowired(required = false)
    private final EmployeeRequestRepository employeeRequestRepository;

    @Autowired(required = false)
    private final AtomicScheduleSegmenter atomicScheduleSegmenter;

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    public record DateSegment(
            LocalDate startDate,
            LocalDate endDate,
            int deductibleDays,
            long overlappingRequestsCount,
            List<String> exemptNotes,
            boolean hasShiftAssigned
    ) {
        public String formatLabel() {
            return startDate.equals(endDate)
                    ? startDate.format(DATE_FMT)
                    : startDate.format(DATE_FMT) + " -> " + endDate.format(DATE_FMT);
        }
    }

    @Data
    @Builder
    public static class DependencyCheckReport {
        private boolean eligible;
        private boolean hasShiftAssigned;
        private String shiftName;
        private String shiftTime;
        private long availableLeaveDays;
        private int deductibleWorkingDays;
        private boolean isOutOfBalance;
        private String recommendedLeaveType;
        private double advanceNoticeHours;
        private boolean isShortNotice;
        private String managerName;
        private String managerEmail;
        private long overlappingRequestsCount;
        private String holePunchingExplanation;
        private boolean isAllHoles;
        private boolean isAwaitingReason;
        private String formattedAdvisoryText;
        @Builder.Default
        private List<DateSegment> effectiveSegments = new ArrayList<>();
        @Builder.Default
        private List<LocalDate> excludedWorkingDates = new ArrayList<>();
        @Builder.Default
        private List<String> overlappingSegmentLabels = new ArrayList<>();
        @Builder.Default
        private Map<Integer, Long> availableLeaveDaysByYear = new LinkedHashMap<>();
        @Builder.Default
        private Map<Integer, Integer> deductibleDaysByYear = new LinkedHashMap<>();
    }

    /**
     * Chuẩn hóa danh sách khoảng ngày: gộp khoảng giao/liền kề (Case 10) và tách bỏ các ngày người dùng chủ động đi làm (excludedDates).
     */
    public static List<LocalDate[]> normalizeDateRanges(List<LocalDate[]> rawRanges, Set<LocalDate> excludedDates) {
        if (rawRanges == null || rawRanges.isEmpty()) {
            return List.of();
        }
        List<LocalDate[]> cleaned = new ArrayList<>();
        for (LocalDate[] pair : rawRanges) {
            if (pair == null || pair.length < 2 || pair[0] == null) {
                continue;
            }
            LocalDate s = pair[0];
            LocalDate e = pair[1] != null ? pair[1] : s;
            if (e.isBefore(s)) {
                LocalDate tmp = s;
                s = e;
                e = tmp;
            }
            cleaned.add(new LocalDate[]{s, e});
        }
        if (cleaned.isEmpty()) {
            return List.of();
        }
        cleaned.sort(Comparator.comparing(a -> a[0]));

        // Merge overlapping or adjacent ranges
        List<LocalDate[]> merged = new ArrayList<>();
        LocalDate curStart = cleaned.get(0)[0];
        LocalDate curEnd = cleaned.get(0)[1];
        for (int i = 1; i < cleaned.size(); i++) {
            LocalDate nextStart = cleaned.get(i)[0];
            LocalDate nextEnd = cleaned.get(i)[1];
            if (!nextStart.isAfter(curEnd.plusDays(1))) {
                if (nextEnd.isAfter(curEnd)) {
                    curEnd = nextEnd;
                }
            } else {
                merged.add(new LocalDate[]{curStart, curEnd});
                curStart = nextStart;
                curEnd = nextEnd;
            }
        }
        merged.add(new LocalDate[]{curStart, curEnd});

        if (excludedDates == null || excludedDates.isEmpty()) {
            return merged;
        }

        // Subtract excludedDates (days employee explicitly works)
        Set<LocalDate> sortedExcluded = new TreeSet<>(excludedDates);
        List<LocalDate[]> splitResult = new ArrayList<>();
        for (LocalDate[] range : merged) {
            LocalDate segStart = null;
            LocalDate cur = range[0];
            while (!cur.isAfter(range[1])) {
                if (sortedExcluded.contains(cur)) {
                    if (segStart != null) {
                        splitResult.add(new LocalDate[]{segStart, cur.minusDays(1)});
                        segStart = null;
                    }
                } else {
                    if (segStart == null) {
                        segStart = cur;
                    }
                }
                cur = cur.plusDays(1);
            }
            if (segStart != null) {
                splitResult.add(new LocalDate[]{segStart, range[1]});
            }
        }
        return splitResult;
    }

    public DependencyCheckReport evaluateLeaveDependencies(User user, LocalDate startDate, LocalDate endDate, String originalReason) {
        boolean hasExplicit = (originalReason != null && !originalReason.isBlank() && !originalReason.equalsIgnoreCase("Việc cá nhân"));
        return evaluateLeaveDependencies(user, startDate, endDate, originalReason, hasExplicit);
    }

    public DependencyCheckReport evaluateLeaveDependencies(User user, LocalDate startDate, LocalDate endDate, String originalReason, boolean hasExplicitReason) {
        if (user == null || startDate == null || endDate == null) {
            return DependencyCheckReport.builder().eligible(false).build();
        }
        return evaluateMultiRangeLeaveDependencies(
                user,
                Collections.singletonList(new LocalDate[]{startDate, endDate}),
                Collections.emptySet(),
                originalReason,
                hasExplicitReason
        );
    }

    /**
     * Thẩm định đa khoảng ngày nghỉ (Multi-range + Excluded dates + Trim ngày lễ/cuối tuần 2 đầu + Quỹ phép theo năm + Trùng đơn từng đoạn).
     */
    public DependencyCheckReport evaluateMultiRangeLeaveDependencies(
            User user,
            List<LocalDate[]> rawRanges,
            Set<LocalDate> excludedDates,
            String originalReason,
            boolean hasExplicitReason) {
        if (user == null || rawRanges == null || rawRanges.isEmpty()) {
            return DependencyCheckReport.builder().eligible(false).build();
        }

        List<LocalDate[]> normalizedRanges = normalizeDateRanges(rawRanges, excludedDates);
        List<LocalDate> excludedList = excludedDates != null
                ? new ArrayList<>(new TreeSet<>(excludedDates))
                : List.of();

        // Xác định người duyệt
        String managerName = "Trưởng phòng phụ trách";
        String managerEmail = "manager@congty.com";
        if (user.getDepartmentEntity() != null && user.getDepartmentEntity().getManager() != null) {
            managerName = user.getDepartmentEntity().getManager().getFullName();
            managerEmail = user.getDepartmentEntity().getManager().getEmail();
        } else if (user.getBranch() != null && user.getBranch().getManager() != null) {
            managerName = user.getBranch().getManager().getFullName();
            managerEmail = user.getBranch().getManager().getEmail();
        }

        if (normalizedRanges.isEmpty()) {
            return DependencyCheckReport.builder()
                    .eligible(false)
                    .isAllHoles(true)
                    .deductibleWorkingDays(0)
                    .managerName(managerName)
                    .managerEmail(managerEmail)
                    .excludedWorkingDates(excludedList)
                    .formattedAdvisoryText("Không còn ngày nào cần xin nghỉ sau khi loại trừ các ngày bạn dự định đi làm.")
                    .build();
        }

        boolean anyShiftAssigned = false;
        String shiftName = "Theo lịch làm việc tiêu chuẩn";
        String shiftTime = "08:00 - 17:00 (Dự kiến)";

        List<DateSegment> effectiveSegments = new ArrayList<>();
        Set<String> allExemptExplanations = new LinkedHashSet<>();
        Map<Integer, Integer> deductibleByYear = new TreeMap<>();
        List<String> overlappingLabels = new ArrayList<>();
        long totalOverlapCount = 0;
        int totalDeductibleDays = 0;

        for (LocalDate[] range : normalizedRanges) {
            LocalDate rStart = range[0];
            LocalDate rEnd = range[1];

            boolean rangeHasShift = false;
            if (scheduleRepository != null && user.getId() != null) {
                try {
                    List<UserShiftSchedule> schedules = scheduleRepository.findByUserIdAndScheduleDateBetween(
                            user.getId(), Date.valueOf(rStart), Date.valueOf(rEnd));
                    if (!schedules.isEmpty()) {
                        rangeHasShift = true;
                        anyShiftAssigned = true;
                        UserShiftSchedule primary = schedules.get(0);
                        if (primary.getShift() != null) {
                            shiftName = primary.getShift().getShiftName();
                            if (primary.getShift().getStartTime() != null && primary.getShift().getEndTime() != null) {
                                shiftTime = primary.getShift().getStartTime() + " - " + primary.getShift().getEndTime();
                            }
                        }
                    }
                } catch (Exception e) {
                    log.warn("Lỗi kiểm tra ca làm việc: {}", e.getMessage());
                }
            }

            SlicingResult slicing = null;
            if (atomicScheduleSegmenter != null && user.getId() != null) {
                try {
                    slicing = atomicScheduleSegmenter.slice(user.getId(), rStart, rEnd);
                } catch (Exception e) {
                    log.warn("Lỗi phân đoạn ca: {}", e.getMessage());
                }
            }

            List<String> rangeExemptNotes = new ArrayList<>();
            LocalDate trimmedStart = null;
            LocalDate trimmedEnd = null;
            int rangeDeductible = 0;

            if (slicing != null && slicing.getSlices() != null && !slicing.getSlices().isEmpty()) {
                for (AtomicDaySlice slice : slicing.getSlices()) {
                    if (slice.getType() == AtomicDaySlice.SliceType.WORKING_DAY) {
                        if (trimmedStart == null) {
                            trimmedStart = slice.getDate();
                        }
                        trimmedEnd = slice.getDate();
                        rangeDeductible++;
                        deductibleByYear.merge(slice.getDate().getYear(), 1, Integer::sum);
                    } else {
                        String note = slice.getDate().format(DATE_FMT) + ": " + slice.getReason();
                        rangeExemptNotes.add(note);
                        allExemptExplanations.add(note);
                    }
                }
            } else {
                // Fallback nhẹ khi không có AtomicScheduleSegmenter (vd unit test đơn giản)
                LocalDate cur = rStart;
                while (!cur.isAfter(rEnd)) {
                    int dow = cur.getDayOfWeek().getValue();
                    if (rangeHasShift || (dow >= 1 && dow <= 5)) {
                        if (trimmedStart == null) trimmedStart = cur;
                        trimmedEnd = cur;
                        rangeDeductible++;
                        deductibleByYear.merge(cur.getYear(), 1, Integer::sum);
                    } else {
                        String note = cur.format(DATE_FMT) + ": Nghỉ cuối tuần";
                        rangeExemptNotes.add(note);
                        allExemptExplanations.add(note);
                    }
                    cur = cur.plusDays(1);
                }
            }

            if (rangeDeductible == 0 || trimmedStart == null) {
                // Cả đoạn này đều là ngày lễ / cuối tuần / không có ca -> loại bỏ hoàn toàn (Case 3)
                continue;
            }

            long segOverlap = 0;
            if (employeeRequestRepository != null && user.getId() != null) {
                try {
                    segOverlap = employeeRequestRepository.countOverlappingRequests(
                            user.getId(),
                            java.util.List.of(EmployeeRequestType.LEAVE, EmployeeRequestType.OVERTIME),
                            Date.valueOf(trimmedStart), Date.valueOf(trimmedEnd));
                } catch (Exception e) {
                    log.warn("Lỗi kiểm tra đơn trùng: {}", e.getMessage());
                }
            }
            totalOverlapCount += segOverlap;
            DateSegment segment = new DateSegment(trimmedStart, trimmedEnd, rangeDeductible, segOverlap, rangeExemptNotes, rangeHasShift);
            effectiveSegments.add(segment);
            if (segOverlap > 0) {
                overlappingLabels.add(segment.formatLabel());
            }
            totalDeductibleDays += rangeDeductible;
        }

        String holeNote = allExemptExplanations.isEmpty() ? null : String.join("; ", allExemptExplanations);
        boolean allHoles = effectiveSegments.isEmpty() || totalDeductibleDays == 0;

        // 3. Kiểm tra Quỹ phép năm theo TỪNG NĂM (Case 7 & Case 8)
        Map<Integer, Long> availableByYear = new LinkedHashMap<>();
        long primaryAvailableDays = 0;
        boolean outOfBalance = false;
        Set<Integer> yearsToCheck = deductibleByYear.isEmpty()
                ? Set.of(normalizedRanges.get(0)[0].getYear())
                : deductibleByYear.keySet();

        for (Integer year : yearsToCheck) {
            long avail = 0;
            if (annualLeaveService != null && user.getId() != null) {
                try {
                    var balance = annualLeaveService.balance(user.getId(), year);
                    if (balance != null) {
                        avail = balance.availableDays();
                    }
                } catch (Exception e) {
                    log.warn("Lỗi tra cứu phép năm {}: {}", year, e.getMessage());
                }
            }
            availableByYear.put(year, avail);
            int needed = deductibleByYear.getOrDefault(year, 0);
            if (needed > 0 && needed > avail) {
                outOfBalance = true;
            }
        }
        primaryAvailableDays = availableByYear.values().stream().mapToLong(Long::longValue).sum();
        String recommendedType = outOfBalance ? "Nghỉ không hưởng lương" : "Nghỉ phép năm";

        // 4. Thời hạn báo trước theo ngày làm việc thực tế sớm nhất (Case 11)
        LocalDate earliestDate = !effectiveSegments.isEmpty()
                ? effectiveSegments.get(0).startDate()
                : normalizedRanges.get(0)[0];
        LocalDateTime shiftStartDateTime = earliestDate.atTime(8, 0);
        double noticeHours = Duration.between(LocalDateTime.now(), shiftStartDateTime).toMinutes() / 60.0;
        boolean shortNotice = noticeHours < 24.0;

        // 5. Soạn tư vấn rõ ràng
        StringBuilder advisory = new StringBuilder();
        String requestedSpanLabel = normalizedRanges.stream()
                .map(r -> r[0].equals(r[1]) ? r[0].format(DATE_FMT) : r[0].format(DATE_FMT) + " đến " + r[1].format(DATE_FMT))
                .collect(Collectors.joining(", "));

        if (allHoles) {
            advisory.append(String.format(
                    "Chào bạn, hệ thống đã kiểm tra lịch làm việc và lịch nghỉ lễ trong khoảng **%s** và thấy rằng **không có ngày làm việc nào cần xin nghỉ**.\n",
                    requestedSpanLabel));
            if (holeNote != null && !holeNote.isBlank()) {
                advisory.append("• **Chi tiết các ngày được miễn trừ:** ").append(holeNote).append(".\n");
            }
            advisory.append("\n🎉 **Bạn không cần phải nộp đơn xin nghỉ** cho khoảng thời gian này và sẽ không bị trừ ngày phép hay tính nghỉ không hưởng lương.\n\n");
            advisory.append(String.format("Nếu cần trao đổi thêm về lịch phân ca, bạn có thể liên hệ Quản lý **%s** (%s).",
                    managerName, managerEmail));

            return DependencyCheckReport.builder()
                    .eligible(false)
                    .hasShiftAssigned(anyShiftAssigned)
                    .shiftName(shiftName)
                    .shiftTime(shiftTime)
                    .availableLeaveDays(primaryAvailableDays)
                    .deductibleWorkingDays(0)
                    .isOutOfBalance(false)
                    .recommendedLeaveType("Nghỉ phép năm")
                    .advanceNoticeHours(noticeHours)
                    .isShortNotice(shortNotice)
                    .managerName(managerName)
                    .managerEmail(managerEmail)
                    .overlappingRequestsCount(totalOverlapCount)
                    .holePunchingExplanation(holeNote)
                    .isAllHoles(true)
                    .isAwaitingReason(false)
                    .formattedAdvisoryText(advisory.toString())
                    .effectiveSegments(List.of())
                    .excludedWorkingDates(excludedList)
                    .overlappingSegmentLabels(overlappingLabels)
                    .availableLeaveDaysByYear(availableByYear)
                    .deductibleDaysByYear(deductibleByYear)
                    .build();
        }

        String segmentsSummary = effectiveSegments.stream()
                .map(s -> "**" + s.formatLabel() + "** (" + s.deductibleDays() + " ngày)")
                .collect(Collectors.joining(" và "));

        advisory.append(String.format("Chào bạn, hệ thống đã rà soát lịch làm việc & lịch nghỉ lễ, xác định các đoạn cần xin nghỉ gồm: %s (tổng **%d ngày làm việc thực tế**).\n",
                segmentsSummary, totalDeductibleDays));

        if (!excludedList.isEmpty()) {
            String exclStr = excludedList.stream().map(d -> d.format(DATE_FMT)).collect(Collectors.joining(", "));
            advisory.append("• **Ngày bạn vẫn đi làm (đã tách riêng khỏi đơn):** ").append(exclStr).append(".\n");
        }
        if (holeNote != null && !holeNote.isBlank()) {
            advisory.append("• **Các ngày được tự động miễn trừ (không cần nộp đơn, không trừ phép):** ").append(holeNote).append(".\n");
        }
        if (outOfBalance) {
            advisory.append(String.format("• **Số dư phép năm:** Hiện còn **%d ngày**, không đủ để trừ trọn **%d ngày** nên phần vượt sẽ tính **Nghỉ không hưởng lương** (hoặc chuyển toàn bộ sang nghỉ không lương).\n",
                    primaryAvailableDays, totalDeductibleDays));
        } else {
            advisory.append(String.format("• **Số dư phép năm:** Bạn còn **%d ngày** khả dụng (đủ để trừ %d ngày nghỉ).\n",
                    primaryAvailableDays, totalDeductibleDays));
        }
        if (shortNotice) {
            advisory.append(String.format("• **Thời gian báo trước:** Ngày nghỉ sớm nhất (**%s**) còn khoảng **%.1f giờ** (dưới 24h quy định), cần nêu rõ lý do để Quản lý (**%s**) xem xét.\n",
                    earliestDate.format(DATE_FMT), Math.max(0, noticeHours), managerName));
        } else {
            advisory.append(String.format("• **Người duyệt:** Đơn sẽ gửi tới Quản lý **%s**.\n", managerName));
        }
        if (totalOverlapCount > 0) {
            advisory.append(String.format("⚠️ **Trùng đơn hiện có:** Bạn đã có đơn nghỉ phép chờ duyệt/đã duyệt trùng với đoạn **%s**. Vui lòng bỏ đoạn trùng hoặc hủy đơn cũ trước khi nộp lại.\n",
                    String.join(", ", overlappingLabels)));
        }

        if (totalOverlapCount == 0) {
            if (!hasExplicitReason) {
                advisory.append(String.format("\n👉 **Bạn dự kiến nghỉ vì lý do gì** (ví dụ: việc gia đình, đi khám bệnh...) để mình hỗ trợ chuẩn bị đơn %s giúp bạn nhé?",
                        recommendedType.toLowerCase()));
            } else {
                advisory.append(String.format("\n👉 Mình đã ghi nhận lý do: **%s**. Bạn có muốn mình tạo dự thảo đơn **%s** gửi Quản lý **%s** không? *(Trả lời 'Có' hoặc 'Tạo giúp tôi' để mở biểu mẫu)*.",
                        originalReason, recommendedType, managerName));
            }
        }

        return DependencyCheckReport.builder()
                .eligible(totalOverlapCount == 0)
                .hasShiftAssigned(anyShiftAssigned)
                .shiftName(shiftName)
                .shiftTime(shiftTime)
                .availableLeaveDays(primaryAvailableDays)
                .deductibleWorkingDays(totalDeductibleDays)
                .isOutOfBalance(outOfBalance)
                .recommendedLeaveType(recommendedType)
                .advanceNoticeHours(noticeHours)
                .isShortNotice(shortNotice)
                .managerName(managerName)
                .managerEmail(managerEmail)
                .overlappingRequestsCount(totalOverlapCount)
                .holePunchingExplanation(holeNote)
                .isAllHoles(false)
                .isAwaitingReason(!hasExplicitReason)
                .formattedAdvisoryText(advisory.toString())
                .effectiveSegments(effectiveSegments)
                .excludedWorkingDates(excludedList)
                .overlappingSegmentLabels(overlappingLabels)
                .availableLeaveDaysByYear(availableByYear)
                .deductibleDaysByYear(deductibleByYear)
                .build();
    }
}

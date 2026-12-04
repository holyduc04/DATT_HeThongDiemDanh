package com.attendance.module.leave.service;

import com.attendance.enums.AccountStatus;
import com.attendance.enums.CalendarExceptionDayType;
import com.attendance.enums.ErrorCode;
import com.attendance.exception.AppException;
import com.attendance.module.leave.dto.PublicHolidayDTO;
import com.attendance.module.leave.model.CalendarException;
import com.attendance.module.leave.model.LeaveRequestDay;
import com.attendance.module.leave.repository.CalendarExceptionRepository;
import com.attendance.module.leave.repository.LeaveRequestDayRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class PublicHolidayService {

    private final CalendarExceptionRepository calendarExceptionRepository;

    @Autowired(required = false)
    private LeaveRequestDayRepository leaveRequestDayRepository;

    public List<PublicHolidayDTO.Response> getAllHolidays() {
        return calendarExceptionRepository.findByDayTypeOrderByStartDateAsc(CalendarExceptionDayType.PUBLIC_HOLIDAY)
                .stream()
                .map(this::fromEntity)
                .collect(Collectors.toList());
    }

    public List<PublicHolidayDTO.Response> getActiveHolidays() {
        return calendarExceptionRepository
                .findByDayTypeAndStatusOrderByStartDateAsc(CalendarExceptionDayType.PUBLIC_HOLIDAY, AccountStatus.ACTIVE)
                .stream()
                .map(this::fromEntity)
                .collect(Collectors.toList());
    }

    public PublicHolidayDTO.Response getHolidayById(Long id) {
        CalendarException holiday = calendarExceptionRepository.findById(id)
                .filter(CalendarException::isPublicHoliday)
                .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy ngày lễ với ID: " + id));
        return fromEntity(holiday);
    }

    @Transactional
    public PublicHolidayDTO.Response createHoliday(PublicHolidayDTO.Request request) {
        if (request.getEndDate().isBefore(request.getStartDate())) {
            throw new AppException(ErrorCode.INVALID_REQUEST, "Ngày kết thúc không được trước ngày bắt đầu");
        }

        int calculatedDays = (int) ChronoUnit.DAYS.between(request.getStartDate(), request.getEndDate()) + 1;
        int totalDays = (request.getTotalDays() != null && request.getTotalDays() > 0) ? request.getTotalDays() : calculatedDays;

        CalendarException holiday = CalendarException.builder()
                .title(request.getHolidayName().trim())
                .dayType(CalendarExceptionDayType.PUBLIC_HOLIDAY)
                .startDate(request.getStartDate())
                .endDate(request.getEndDate())
                .totalDays(totalDays)
                .payMultiplier(request.getPayMultiplier() != null ? request.getPayMultiplier() : new java.math.BigDecimal("3.00"))
                .isRecurringYearly(request.getIsRecurringYearly() != null ? request.getIsRecurringYearly() : false)
                .description(request.getDescription())
                .status(request.getStatus() != null ? AccountStatus.fromValue(request.getStatus()) : AccountStatus.ACTIVE)
                .build();

        CalendarException saved = calendarExceptionRepository.save(holiday);
        log.info("Them ngay nghi le moi: {} ({} -> {})", saved.getTitle(), saved.getStartDate(), saved.getEndDate());
        exemptOverlappingLeaveDays(saved);
        return fromEntity(saved);
    }

    @Transactional
    public PublicHolidayDTO.Response updateHoliday(Long id, PublicHolidayDTO.Request request) {
        CalendarException existing = calendarExceptionRepository.findById(id)
                .filter(CalendarException::isPublicHoliday)
                .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy ngày lễ với ID: " + id));

        if (request.getEndDate().isBefore(request.getStartDate())) {
            throw new AppException(ErrorCode.INVALID_REQUEST, "Ngày kết thúc không được trước ngày bắt đầu");
        }

        int calculatedDays = (int) ChronoUnit.DAYS.between(request.getStartDate(), request.getEndDate()) + 1;
        int totalDays = (request.getTotalDays() != null && request.getTotalDays() > 0) ? request.getTotalDays() : calculatedDays;

        existing.setTitle(request.getHolidayName().trim());
        existing.setStartDate(request.getStartDate());
        existing.setEndDate(request.getEndDate());
        existing.setTotalDays(totalDays);
        if (request.getPayMultiplier() != null) {
            existing.setPayMultiplier(request.getPayMultiplier());
        }
        if (request.getIsRecurringYearly() != null) {
            existing.setIsRecurringYearly(request.getIsRecurringYearly());
        }
        existing.setDescription(request.getDescription());
        if (request.getStatus() != null) {
            existing.setStatus(AccountStatus.fromValue(request.getStatus()));
        }

        CalendarException updated = calendarExceptionRepository.save(existing);
        log.info("Cap nhat ngay nghi le: ID {} - {}", updated.getId(), updated.getTitle());
        exemptOverlappingLeaveDays(updated);
        return fromEntity(updated);
    }

    @Transactional
    public void deleteHoliday(Long id) {
        CalendarException existing = calendarExceptionRepository.findById(id)
                .filter(CalendarException::isPublicHoliday)
                .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy ngày lễ với ID: " + id));
        calendarExceptionRepository.delete(existing);
        log.info("Xoa ngay nghi le: ID {} - {}", id, existing.getTitle());
    }

    /**
     * Đồng bộ tự động các ngày nghỉ Lễ / Tết từ văn bản Thông báo ({@code policies}) sang bảng {@code calendar_exceptions}
     * với {@code day_type = PUBLIC_HOLIDAY} thông qua khóa ngoại nullable {@code source_policy_id}.
     * Chỉ chạm các bản ghi gắn {@code source_policy_id = policy.getId()}; giữ nguyên các bản ghi nhập tay ({@code NULL}).
     */
    @Transactional
    public List<CalendarException> syncFromPolicy(com.attendance.module.system.model.Policy policy) {
        if (policy == null || policy.getId() == null) {
            return List.of();
        }
        calendarExceptionRepository.deleteBySourcePolicyIdAndDayType(policy.getId(), CalendarExceptionDayType.PUBLIC_HOLIDAY);
        if (!Boolean.TRUE.equals(policy.getIsActive())) {
            return List.of();
        }
        List<java.time.LocalDate[]> ranges = extractHolidayRangesFromPolicy(policy);
        if (ranges.isEmpty()) {
            return List.of();
        }
        List<CalendarException> toSave = new java.util.ArrayList<>(ranges.size());
        for (java.time.LocalDate[] range : ranges) {
            java.time.LocalDate start = range[0];
            java.time.LocalDate end = range[1];
            int totalDays = (int) ChronoUnit.DAYS.between(start, end) + 1;
            CalendarException h = CalendarException.builder()
                    .title(policy.getTitle() != null && !policy.getTitle().isBlank()
                            ? policy.getTitle().trim()
                            : "Nghỉ lễ theo thông báo #" + policy.getId())
                    .dayType(CalendarExceptionDayType.PUBLIC_HOLIDAY)
                    .startDate(start)
                    .endDate(end)
                    .totalDays(totalDays)
                    .payMultiplier(new java.math.BigDecimal("3.00"))
                    .isRecurringYearly(false)
                    .description("Đồng bộ tự động từ thông báo/quy chế #" + policy.getId())
                    .status(AccountStatus.ACTIVE)
                    .sourcePolicyId(policy.getId())
                    .build();
            toSave.add(h);
        }
        List<CalendarException> saved = calendarExceptionRepository.saveAll(toSave);
        log.info("Đã đồng bộ {} kỳ nghỉ lễ vào calendar_exceptions từ Policy id={} ('{}')",
                saved.size(), policy.getId(), policy.getTitle());
        for (CalendarException h : saved) {
            exemptOverlappingLeaveDays(h);
        }
        return saved;
    }

    /**
     * Hậu kiểm (Case 12): Khi ngày lễ mới được thêm/cập nhật/đồng bộ từ Policy sau khi nhân viên đã nộp
     * hoặc đã được duyệt đơn nghỉ phép, tự động gỡ miễn trừ các dòng {@code leave_request_days} trùng ngày lễ
     * để hoàn lại quỹ phép năm ngay lập tức.
     */
    @Transactional
    public int exemptOverlappingLeaveDays(CalendarException holiday) {
        if (leaveRequestDayRepository == null || holiday == null
                || !holiday.isPublicHoliday()
                || holiday.getStatus() != AccountStatus.ACTIVE
                || holiday.getStartDate() == null || holiday.getEndDate() == null) {
            return 0;
        }
        List<LeaveRequestDay> overlapping = leaveRequestDayRepository
                .findActiveDaysBetween(holiday.getStartDate(), holiday.getEndDate());
        if (overlapping == null || overlapping.isEmpty()) {
            return 0;
        }
        for (LeaveRequestDay day : overlapping) {
            day.setCountsAgainstPeriod(false);
            day.setPayType("HOLIDAY_EXEMPT");
        }
        leaveRequestDayRepository.saveAll(overlapping);
        log.info("Đã tự động miễn trừ và hoàn quỹ phép cho {} ngày nghỉ phép trùng ngày lễ '{}' ({} -> {})",
                overlapping.size(), holiday.getTitle(), holiday.getStartDate(), holiday.getEndDate());
        return overlapping.size();
    }

    public record ReviewedHolidayItem(
            String holidayName,
            java.time.LocalDate startDate,
            java.time.LocalDate endDate,
            java.math.BigDecimal payMultiplier
    ) {}

    @Transactional(readOnly = true)
    public List<CalendarException> findBySourcePolicyId(Long policyId) {
        if (policyId == null) return List.of();
        return calendarExceptionRepository.findBySourcePolicyIdAndDayType(policyId, CalendarExceptionDayType.PUBLIC_HOLIDAY);
    }

    /**
     * Đồng bộ danh sách ngày nghỉ lễ đã được HR xem review & chỉnh sửa trên giao diện vào bảng {@code calendar_exceptions}
     * gắn {@code source_policy_id = policyId}. Giữ nguyên các bản ghi nhập tay ({@code source_policy_id IS NULL})
     * và tự động hoàn quỹ phép năm nếu có đơn nghỉ phép trùng ngày lễ mới.
     */
    @Transactional
    public List<CalendarException> syncReviewedHolidays(Long policyId, boolean policyActive, List<ReviewedHolidayItem> items) {
        if (policyId == null) {
            return List.of();
        }
        calendarExceptionRepository.deleteBySourcePolicyIdAndDayType(policyId, CalendarExceptionDayType.PUBLIC_HOLIDAY);
        if (!policyActive || items == null || items.isEmpty()) {
            return List.of();
        }
        List<CalendarException> toSave = new java.util.ArrayList<>(items.size());
        for (ReviewedHolidayItem item : items) {
            if (item == null || item.startDate() == null) continue;
            java.time.LocalDate start = item.startDate();
            java.time.LocalDate end = item.endDate() != null ? item.endDate() : start;
            if (end.isBefore(start)) {
                java.time.LocalDate tmp = start;
                start = end;
                end = tmp;
            }
            int totalDays = (int) ChronoUnit.DAYS.between(start, end) + 1;
            CalendarException h = CalendarException.builder()
                    .title(item.holidayName() != null && !item.holidayName().isBlank()
                            ? item.holidayName().trim()
                            : "Nghỉ lễ theo thông báo #" + policyId)
                    .dayType(CalendarExceptionDayType.PUBLIC_HOLIDAY)
                    .startDate(start)
                    .endDate(end)
                    .totalDays(totalDays)
                    .payMultiplier(item.payMultiplier() != null ? item.payMultiplier() : new java.math.BigDecimal("3.00"))
                    .isRecurringYearly(false)
                    .description("Đồng bộ theo xác nhận của HR từ thông báo #" + policyId)
                    .status(AccountStatus.ACTIVE)
                    .sourcePolicyId(policyId)
                    .build();
            toSave.add(h);
        }
        if (toSave.isEmpty()) {
            return List.of();
        }
        List<CalendarException> saved = calendarExceptionRepository.saveAll(toSave);
        log.info("Đã đồng bộ {} kỳ nghỉ lễ (HR đã review) vào calendar_exceptions từ Policy id={}", saved.size(), policyId);
        for (CalendarException h : saved) {
            exemptOverlappingLeaveDays(h);
        }
        return saved;
    }

    @Transactional
    public void removeBySourcePolicyId(Long policyId) {
        if (policyId == null) {
            return;
        }
        calendarExceptionRepository.deleteBySourcePolicyIdAndDayType(policyId, CalendarExceptionDayType.PUBLIC_HOLIDAY);
        log.info("Đã gỡ các kỳ nghỉ lễ liên kết với Policy id={}", policyId);
    }

    static List<java.time.LocalDate[]> extractHolidayRangesFromPolicy(com.attendance.module.system.model.Policy policy) {
        if (policy == null) {
            return List.of();
        }
        String title = policy.getTitle() != null ? policy.getTitle() : "";
        String content = policy.getContent() != null ? policy.getContent() : "";
        String combined = (title + "\n" + content).trim();
        if (combined.isEmpty()) {
            return List.of();
        }
        String foldedTitle = foldText(title);
        String foldedAll = foldText(combined);

        // Chỉ nhận diện các Thông báo / Lịch nghỉ lễ thực sự (tránh nhầm quy chế OT chung chỉ nhắc "ngày lễ 300%")
        boolean titleIndicatesHoliday = foldedTitle.contains("nghi le")
                || foldedTitle.contains("nghi tet")
                || foldedTitle.contains("quoc khanh")
                || foldedTitle.contains("tet duong lich")
                || foldedTitle.contains("tet nguyen dan")
                || foldedTitle.contains("gio to")
                || foldedTitle.contains("giai phong mien nam")
                || foldedTitle.contains("quoc te lao dong")
                || (foldedTitle.contains("lich nghi") && (foldedTitle.contains("le") || foldedTitle.contains("tet")));

        boolean bodyAnnouncesHoliday = (foldedAll.contains("thong bao nghi le")
                || foldedAll.contains("lich nghi le")
                || foldedAll.contains("duoc nghi le")
                || foldedAll.contains("nghi huong nguyen luong")
                || foldedAll.contains("nghi le huong luong")
                || foldedAll.contains("lich nghi tet"))
                && !foldedTitle.contains("lam them gio")
                && !foldedTitle.contains("di muon");

        if (!titleIndicatesHoliday && !bodyAnnouncesHoliday) {
            return List.of();
        }

        int fallbackYear = policy.getEffectiveFrom() != null
                ? policy.getEffectiveFrom().getYear()
                : java.time.LocalDate.now().getYear();

        List<java.time.LocalDate[]> ranges = new java.util.ArrayList<>();
        // 1. Bắt khoảng ngày "từ ngày dd/MM(/yyyy) đến (hết ngày) dd/MM(/yyyy)" hoặc "dd/MM(/yyyy) - dd/MM(/yyyy)"
        java.util.regex.Pattern rangePattern = java.util.regex.Pattern.compile(
                "(?iu)(?:từ\\s+(?:ngày\\s+)?)?(\\d{1,2})/(\\d{1,2})(?:/(\\d{4}))?\\s*(?:đến(?:\\s+hết)?(?:\\s+ngày)?|\\-|–|to)\\s*(\\d{1,2})/(\\d{1,2})(?:/(\\d{4}))?");
        java.util.regex.Matcher rm = rangePattern.matcher(combined);
        java.util.Set<String> seenRanges = new java.util.LinkedHashSet<>();
        while (rm.find()) {
            try {
                int y2 = rm.group(6) != null ? Integer.parseInt(rm.group(6)) : fallbackYear;
                int y1 = rm.group(3) != null ? Integer.parseInt(rm.group(3)) : y2;
                java.time.LocalDate d1 = java.time.LocalDate.of(y1, Integer.parseInt(rm.group(2)), Integer.parseInt(rm.group(1)));
                java.time.LocalDate d2 = java.time.LocalDate.of(y2, Integer.parseInt(rm.group(5)), Integer.parseInt(rm.group(4)));
                if (d2.isBefore(d1)) {
                    java.time.LocalDate tmp = d1;
                    d1 = d2;
                    d2 = tmp;
                }
                if (seenRanges.add(d1 + ".." + d2)) {
                    ranges.add(new java.time.LocalDate[]{d1, d2});
                }
            } catch (Exception ignored) {
            }
        }

        // 2. Nếu không có khoảng "từ ... đến ...", bắt từng ngày đơn lẻ "dd/MM/yyyy" hoặc "dd/MM" trong nội dung
        if (ranges.isEmpty()) {
            java.util.regex.Pattern singleDate = java.util.regex.Pattern.compile("\\b(\\d{1,2})/(\\d{1,2})(?:/(\\d{4}))?\\b");
            java.util.regex.Matcher sm = singleDate.matcher(combined);
            while (sm.find()) {
                try {
                    int day = Integer.parseInt(sm.group(1));
                    int month = Integer.parseInt(sm.group(2));
                    int year = sm.group(3) != null ? Integer.parseInt(sm.group(3)) : fallbackYear;
                    java.time.LocalDate d = java.time.LocalDate.of(year, month, day);
                    if (seenRanges.add(d + ".." + d)) {
                        ranges.add(new java.time.LocalDate[]{d, d});
                    }
                } catch (Exception ignored) {
                }
            }
        }
        return ranges;
    }

    private static String foldText(String input) {
        if (input == null) return "";
        String normalized = java.text.Normalizer.normalize(input.toLowerCase(java.util.Locale.ROOT), java.text.Normalizer.Form.NFD);
        return normalized.replaceAll("\\p{InCombiningDiacriticalMarks}+", "").replace('đ', 'd').replace('Đ', 'd');
    }

    public PublicHolidayDTO.Response fromEntity(CalendarException entity) {
        return PublicHolidayDTO.Response.builder()
                .id(entity.getId())
                .holidayName(entity.getTitle())
                .startDate(entity.getStartDate())
                .endDate(entity.getEndDate())
                .totalDays(entity.getTotalDays())
                .payMultiplier(entity.getPayMultiplier())
                .isRecurringYearly(entity.getIsRecurringYearly())
                .description(entity.getDescription())
                .status(entity.getStatus().value())
                .createdAt(entity.getCreatedAt())
                .updatedAt(entity.getUpdatedAt())
                .build();
    }
}

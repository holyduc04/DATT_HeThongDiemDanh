package com.attendance.module.leave.service;

import com.attendance.module.system.model.Policy;
import com.attendance.module.system.repository.PolicyRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.text.Normalizer;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Service
public class WorkingDayService {

    private static final Pattern DIACRITICS = Pattern.compile("\\p{InCombiningDiacriticalMarks}+");
    private static final Pattern EXPLICIT_DATE_PATTERN = Pattern.compile("\\b(\\d{1,2})/(\\d{1,2})(?:/(\\d{4}))?\\b");
    private static final Pattern MONTH_MENTION_PATTERN = Pattern.compile("\\bthang\\s*(\\d{1,2})(?:\\s*[/\\-]\\s*(\\d{4})|\\s*nam\\s*(\\d{4}))?\\b");
    private static final Pattern WEEK_LIST_PATTERN = Pattern.compile("\\btuan\\s*((?:[1-5](?:\\s*(?:,|va|&|-)\\s*)?)+)");

    private final List<DayOfWeek> workingDays;

    @Autowired(required = false)
    private PolicyRepository policyRepository;

    @Autowired
    public WorkingDayService(@Value("${attendance.working-days:1,2,3,4,5}") String workingDaysProp) {
        this.workingDays = Arrays.stream(workingDaysProp.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .map(Integer::parseInt)
                .map(DayOfWeek::of)
                .collect(Collectors.toList());
    }

    public WorkingDayService(String workingDaysProp, PolicyRepository policyRepository) {
        this(workingDaysProp);
        this.policyRepository = policyRepository;
    }

    /**
     * Xác định một ngày có phải là ngày làm việc tiêu chuẩn hay không:
     * 1. Mặc định Thứ 2 -> Thứ 6 (1..5). Thứ 7 và Chủ Nhật mặc định là ngày nghỉ hàng tuần.
     * 2. Riêng Thứ 7: tự động kiểm tra các Thông báo / Quy chế đang hiệu lực ({@code policies.isActive = true})
     *    có quy định làm việc Thứ 7 cho đúng tháng / ngày đó hay không.
     */
    public boolean isWorkingDay(LocalDate date) {
        if (date == null) {
            return false;
        }
        if (workingDays.contains(date.getDayOfWeek())) {
            return true;
        }
        if (date.getDayOfWeek() == DayOfWeek.SATURDAY) {
            return isScheduledWorkingSaturdayByPolicy(date);
        }
        return false;
    }

    /**
     * Đếm số ngày làm việc tiêu chuẩn trong một tháng (dùng cho thống kê/hiển thị kỳ lương).
     */
    public int countWorkingDaysInMonth(int month, int year) {
        YearMonth ym = YearMonth.of(year, month);
        int count = 0;
        for (LocalDate d = ym.atDay(1); !d.isAfter(ym.atEndOfMonth()); d = d.plusDays(1)) {
            if (isWorkingDay(d)) {
                count++;
            }
        }
        return count;
    }

    private boolean isScheduledWorkingSaturdayByPolicy(LocalDate saturday) {
        if (policyRepository == null) {
            return false;
        }
        List<Policy> policies = policyRepository.findAll();
        if (policies == null || policies.isEmpty()) {
            return false;
        }
        for (Policy p : policies) {
            if (p == null || !Boolean.TRUE.equals(p.getIsActive())) {
                continue;
            }
            if (p.getEffectiveFrom() != null && p.getEffectiveFrom().isAfter(saturday)) {
                continue;
            }
            if (p.getEffectiveTo() != null && p.getEffectiveTo().isBefore(saturday)) {
                continue;
            }
            if (policyDesignatesWorkingSaturday(p, saturday)) {
                return true;
            }
        }
        return false;
    }

    static boolean policyDesignatesWorkingSaturday(Policy policy, LocalDate saturday) {
        if (policy == null || saturday == null || saturday.getDayOfWeek() != DayOfWeek.SATURDAY) {
            return false;
        }
        String raw = ((policy.getTitle() != null ? policy.getTitle() : "") + "\n"
                + (policy.getContent() != null ? policy.getContent() : "")).trim();
        if (raw.isEmpty()) {
            return false;
        }
        String folded = fold(raw);

        boolean mentionsSaturday = folded.contains("thu 7")
                || folded.contains("thu bay")
                || folded.matches("(?s).*\\bt7\\b.*");
        if (!mentionsSaturday) {
            return false;
        }
        boolean mentionsWorking = folded.contains("lam viec")
                || folded.contains("di lam")
                || folded.contains("lich lam")
                || folded.contains("lam vao");
        boolean negatesSaturday = folded.contains("nghi thu 7")
                || folded.contains("nghi thu bay")
                || folded.contains("khong lam thu 7")
                || folded.contains("khong lam viec thu 7");
        if (!mentionsWorking || negatesSaturday) {
            return false;
        }

        // 1. Khớp đích danh ngày dd/MM hoặc dd/MM/yyyy trong nội dung thông báo (vd: 05/12/2026, 19/12)
        Matcher dm = EXPLICIT_DATE_PATTERN.matcher(raw);
        boolean foundAnyExplicitDate = false;
        while (dm.find()) {
            try {
                int day = Integer.parseInt(dm.group(1));
                int month = Integer.parseInt(dm.group(2));
                int year = dm.group(3) != null ? Integer.parseInt(dm.group(3)) : saturday.getYear();
                if (month >= 1 && month <= 12 && day >= 1 && day <= 31) {
                    foundAnyExplicitDate = true;
                    if (day == saturday.getDayOfMonth()
                            && month == saturday.getMonthValue()
                            && year == saturday.getYear()) {
                        return true;
                    }
                }
            } catch (Exception ignored) {
            }
        }
        if (foundAnyExplicitDate) {
            // Thông báo đã liệt kê danh sách ngày cụ thể mà không chứa ngày Thứ 7 này -> không áp dụng
            return false;
        }

        // 2. Kiểm tra phạm vi tháng áp dụng (nếu thông báo nêu rõ "tháng M" hoặc có effectiveTo trong cùng tháng)
        boolean monthMatched = matchesTargetMonthScope(policy, folded, saturday);
        if (!monthMatched) {
            return false;
        }

        // 3. Khớp theo thứ tự tuần trong tháng (vd: "thứ 7 tuần 1, 3" hoặc "tuần 2 và 4")
        int saturdayIndexInMonth = ((saturday.getDayOfMonth() - 1) / 7) + 1;
        Matcher wm = WEEK_LIST_PATTERN.matcher(folded);
        Set<Integer> allowedWeeks = new LinkedHashSet<>();
        while (wm.find()) {
            Matcher digitMatcher = Pattern.compile("[1-5]").matcher(wm.group(1));
            while (digitMatcher.find()) {
                allowedWeeks.add(Integer.parseInt(digitMatcher.group()));
            }
        }
        if (!allowedWeeks.isEmpty()) {
            return allowedWeeks.contains(saturdayIndexInMonth);
        }

        // 4. Thông báo nêu áp dụng cho toàn bộ các ngày Thứ 7 trong tháng đó (vd: "tất cả các thứ 7 tháng 12")
        return folded.contains("tat ca") || folded.contains("cac ngay thu 7") || folded.contains("cac buoi thu 7");
    }

    private static boolean matchesTargetMonthScope(Policy policy, String folded, LocalDate saturday) {
        Matcher mm = MONTH_MENTION_PATTERN.matcher(folded);
        boolean mentionsAnyMonth = false;
        while (mm.find()) {
            mentionsAnyMonth = true;
            try {
                int m = Integer.parseInt(mm.group(1));
                String yStr = mm.group(2) != null ? mm.group(2) : mm.group(3);
                int y = yStr != null ? Integer.parseInt(yStr) : saturday.getYear();
                if (m == saturday.getMonthValue() && y == saturday.getYear()) {
                    return true;
                }
            } catch (Exception ignored) {
            }
        }
        if (mentionsAnyMonth) {
            return false;
        }
        // Nếu không ghi "tháng X" trong nội dung, chỉ áp dụng khi thông báo có khung hiệu lực đóng trong tháng đó
        return policy.getEffectiveFrom() != null && policy.getEffectiveTo() != null
                && !policy.getEffectiveFrom().isAfter(saturday)
                && !policy.getEffectiveTo().isBefore(saturday);
    }

    private static String fold(String input) {
        String normalized = Normalizer.normalize(input.toLowerCase(Locale.ROOT), Normalizer.Form.NFD);
        return DIACRITICS.matcher(normalized)
                .replaceAll("")
                .replace('đ', 'd')
                .replace('Đ', 'd');
    }
}

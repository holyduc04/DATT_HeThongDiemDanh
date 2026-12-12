package com.attendance.module.leave.service;

import com.attendance.enums.AccountStatus;
import com.attendance.enums.CalendarExceptionDayType;
import com.attendance.enums.ErrorCode;
import com.attendance.enums.LeavePayPolicy;
import com.attendance.exception.AppException;
import com.attendance.module.leave.model.AnnualLeavePeriod;
import com.attendance.module.payroll.model.EmploymentProfile;
import com.attendance.module.leave.model.CalendarException;
import com.attendance.module.leave.model.EmployeeRequest;
import com.attendance.module.leave.model.EmployeeRequestPayload;
import com.attendance.module.leave.model.LeaveRequestDay;
import com.attendance.module.leave.model.LeaveType;
import com.attendance.module.schedule.model.UserShiftSchedule;
import com.attendance.module.leave.repository.AnnualLeavePeriodRepository;
import com.attendance.module.payroll.repository.EmploymentProfileRepository;
import com.attendance.module.leave.repository.CalendarExceptionRepository;
import com.attendance.module.leave.repository.LeaveRequestDayRepository;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.schedule.repository.UserShiftScheduleRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.MonthDay;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.sql.Date;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;

@Service
@RequiredArgsConstructor
public class AnnualLeaveService {
    private final AnnualLeavePeriodRepository periodRepository;
    private final EmploymentProfileRepository employmentProfileRepository;
    private final LeaveRequestDayRepository dayRepository;
    private final UserRepository userRepository;
    private final WorkingDayService workingDayService;
    private final UserShiftScheduleRepository scheduleRepository;
    private final CalendarExceptionRepository calendarExceptionRepository;

    public record Balance(int year, int openingDays, int grantedDays, int carryoverDays,
                          int adjustmentDays, long reservedDays, long availableDays) { }

    public record EntitlementProfile(LocalDate serviceStartDate, String category,
                                     String basis, Long verifiedBy, LocalDateTime verifiedAt) { }

    public record Entitlement(int year, String category, LocalDate serviceStartDate,
                              int qualifyingMonths, int baseDays, int seniorityDays,
                              BigDecimal exactDays, int minimumWholeDays,
                              Integer legacyUnverifiedOpeningDays, Integer verifiedLegacyRemainingDays,
                              String basis, Long certifiedBy, LocalDateTime certifiedAt) { }

    public EntitlementProfile entitlementProfile(Long userId) {
        EmploymentProfile profile = employmentProfileRepository.findByUserId(userId)
                .orElseThrow(() -> new AppException(ErrorCode.VALIDATION_FAILED,
                        "Chưa có hồ sơ làm việc để xác minh quyền phép năm"));
        return new EntitlementProfile(profile.getAnnualLeaveServiceStartDate(),
                profile.getAnnualLeaveCategory(), profile.getAnnualLeaveBasis(),
                profile.getAnnualLeaveVerifiedBy(), profile.getAnnualLeaveVerifiedAt());
    }

    public EntitlementProfile verifyEntitlementProfile(Long userId, LocalDate serviceStartDate,
                                                       String category, String basis, Long actorId) {
        if (serviceStartDate == null || serviceStartDate.isAfter(LocalDate.now())
                || category == null || !Set.of("NORMAL", "MINOR_OR_DISABLED_OR_HAZARDOUS", "ESPECIALLY_HAZARDOUS").contains(category)
                || basis == null || basis.isBlank() || basis.length() > 500) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Ngày bắt đầu, nhóm quyền phép hoặc căn cứ xác minh không hợp lệ");
        }
        EmploymentProfile profile = employmentProfileRepository.findByUserId(userId)
                .orElseThrow(() -> new AppException(ErrorCode.VALIDATION_FAILED,
                        "Chưa có hồ sơ làm việc để xác minh quyền phép năm"));
        if (profile.getEndDate() != null && serviceStartDate.isAfter(profile.getEndDate())) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Mốc thâm niên sau ngày kết thúc làm việc");
        }
        profile.setAnnualLeaveServiceStartDate(serviceStartDate);
        profile.setAnnualLeaveCategory(category);
        profile.setAnnualLeaveBasis(basis.trim());
        profile.setAnnualLeaveVerifiedBy(actorId);
        profile.setAnnualLeaveVerifiedAt(LocalDateTime.now());
        employmentProfileRepository.save(profile);
        return entitlementProfile(userId);
    }

    public Entitlement entitlement(Long userId, int year) {
        AnnualLeavePeriod period = periodRepository.findByUserIdAndLeaveYear(userId, year).orElse(null);
        if (period == null) {
            return new Entitlement(year, null, null, 0, 0, 0,
                    null, 0, null, null, null, null, null);
        }
        if (period.getEntitlementCertifiedAt() == null) {
            return new Entitlement(year, null, null, 0, 0, 0,
                    null, 0, period.getLegacyUnverifiedOpeningDays(), null,
                    null, null, null);
        }
        return new Entitlement(year, period.getEntitlementCategory(), period.getEntitlementServiceStartDate(),
                period.getQualifyingMonths(), period.getStatutoryBaseDays(), period.getStatutorySeniorityDays(),
                period.getStatutoryExactDays(), period.getStatutoryRoundedDays(),
                period.getLegacyUnverifiedOpeningDays(),
                Boolean.TRUE.equals(period.getLegacyOpeningVerified()) ? period.getOpeningDays() : null,
                period.getEntitlementBasis(), period.getEntitlementCertifiedBy(),
                period.getEntitlementCertifiedAt());
    }

    public Entitlement certifyEntitlement(Long userId, int year, int qualifyingMonths,
                                          Integer verifiedLegacyRemainingDays, String basis, Long actorId) {
        LocalDate today = LocalDate.now();
        if (year < 2000 || year > today.getYear() || qualifyingMonths < 0 || qualifyingMonths > 12
                || basis == null || basis.isBlank() || basis.length() > 500) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Năm, số tháng đủ điều kiện hoặc căn cứ xác nhận không hợp lệ");
        }
        EmploymentProfile profile = employmentProfileRepository.findByUserId(userId)
                .orElseThrow(() -> new AppException(ErrorCode.VALIDATION_FAILED,
                        "Chưa có hồ sơ làm việc để xác minh quyền phép năm"));
        if (profile.getAnnualLeaveVerifiedAt() == null || profile.getAnnualLeaveServiceStartDate() == null
                || profile.getAnnualLeaveCategory() == null) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "HR cần xác minh mốc thâm niên và nhóm quyền phép trước khi cấp quỹ");
        }
        LocalDate cutoff = LocalDate.of(year, 12, 31);
        if (cutoff.isAfter(today)) cutoff = today;
        LocalDate start = profile.getAnnualLeaveServiceStartDate();
        if (start.isAfter(cutoff) || profile.getEndDate() != null
                && profile.getEndDate().isBefore(LocalDate.of(year, 1, 1))) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Năm cấp phép nằm ngoài khoảng làm việc đã xác minh");
        }
        if (profile.getEndDate() != null && profile.getEndDate().isBefore(cutoff)) {
            cutoff = profile.getEndDate();
        }
        LocalDate firstPossible = start.isAfter(LocalDate.of(year, 1, 1))
                ? start : LocalDate.of(year, 1, 1);
        LocalDate lastPossible = profile.getEndDate() == null || profile.getEndDate().isAfter(LocalDate.of(year, 12, 31))
                ? LocalDate.of(year, 12, 31) : profile.getEndDate();
        long possibleMonths = ChronoUnit.MONTHS.between(
                java.time.YearMonth.from(firstPossible), java.time.YearMonth.from(lastPossible)) + 1;
        if (qualifyingMonths > possibleMonths) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Số tháng đủ điều kiện vượt quá khoảng làm việc có thể có trong năm");
        }
        int base = categoryDays(profile.getAnnualLeaveCategory());
        int bonus = Math.toIntExact(ChronoUnit.YEARS.between(start, cutoff) / 5);
        BigDecimal exact = BigDecimal.valueOf(base + bonus)
                .multiply(BigDecimal.valueOf(qualifyingMonths))
                .divide(BigDecimal.valueOf(12), 4, RoundingMode.HALF_UP);
        // A whole-day request model cannot spend a fraction. Round upwards in the
        // employee's favour; keep the exact statutory value for audit/reconciliation.
        int wholeDays = exact.setScale(0, RoundingMode.CEILING).intValueExact();
        AnnualLeavePeriod period = periodRepository.findByUserIdAndLeaveYear(userId, year).orElseGet(() -> {
            AnnualLeavePeriod created = new AnnualLeavePeriod();
            created.setUserId(userId);
            created.setLeaveYear(year);
            return created;
        });
        boolean migratedPeriod = period.getLegacyUnverifiedOpeningDays() != null;
        if (migratedPeriod && (verifiedLegacyRemainingDays == null
                || verifiedLegacyRemainingDays < 0 || verifiedLegacyRemainingDays > 366)) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Cần xác minh số ngày phép còn lại tại thời điểm chuyển đổi dữ liệu");
        }
        if (!migratedPeriod && verifiedLegacyRemainingDays != null) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Kỳ phép mới không có số dư chuyển đổi cần xác minh");
        }
        if (migratedPeriod && verifiedLegacyRemainingDays > wholeDays) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Số dư phép năm chuyển đổi vượt định mức đã xác minh; phần chuyển năm phải ghi riêng kèm căn cứ");
        }
        long reserved = dayRepository.countReservedAnnualDays(userId, year, null);
        int grant = migratedPeriod ? period.getGrantedDays() : period.getEntitlementCertifiedAt() != null
                && java.util.Objects.equals(period.getGrantedDays(), period.getStatutoryRoundedDays())
                ? wholeDays : Math.max(period.getGrantedDays(), wholeDays);
        int opening = migratedPeriod ? verifiedLegacyRemainingDays : period.getOpeningDays();
        if ((long) opening + grant + period.getCarryoverDays()
                + period.getAdjustmentDays() < reserved) {
            throw new AppException(ErrorCode.INSUFFICIENT_LEAVE_BALANCE,
                    "Định mức xác nhận thấp hơn số ngày phép đã dùng hoặc đang giữ chỗ");
        }
        if (migratedPeriod) {
            period.setOpeningDays(opening);
            period.setLegacyOpeningVerified(true);
        }
        period.setGrantedDays(grant);
        period.setQualifyingMonths(qualifyingMonths);
        period.setStatutoryExactDays(exact);
        period.setStatutoryRoundedDays(wholeDays);
        period.setStatutoryBaseDays(base);
        period.setStatutorySeniorityDays(bonus);
        period.setEntitlementBasis(basis.trim());
        period.setEntitlementCertifiedBy(actorId);
        period.setEntitlementCertifiedAt(LocalDateTime.now());
        period.setEntitlementCategory(profile.getAnnualLeaveCategory());
        period.setEntitlementServiceStartDate(start);
        period.setSourceNote(basis.trim());
        periodRepository.save(period);
        return new Entitlement(year, profile.getAnnualLeaveCategory(), start,
                qualifyingMonths, base, bonus, exact, wholeDays,
                period.getLegacyUnverifiedOpeningDays(), migratedPeriod ? opening : null,
                basis.trim(), actorId,
                period.getEntitlementCertifiedAt());
    }

    private int categoryDays(String category) {
        return switch (category) {
            case "NORMAL" -> 12;
            case "MINOR_OR_DISABLED_OR_HAZARDOUS" -> 14;
            case "ESPECIALLY_HAZARDOUS" -> 16;
            default -> throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Nhóm quyền phép năm chưa được xác minh");
        };
    }

    public Balance balance(Long userId, int year) {
        AnnualLeavePeriod period = periodRepository.findByUserIdAndLeaveYear(userId, year).orElse(null);
        requireCurrentCertification(userId, period);
        long reserved = dayRepository.countReservedAnnualDays(userId, year, null);
        return period == null
                ? new Balance(year, 0, 0, 0, 0, reserved, -reserved)
                : new Balance(year, period.getOpeningDays(), period.getGrantedDays(), period.getCarryoverDays(),
                    period.getAdjustmentDays(), reserved, period.totalDays() - reserved);
    }

    public AnnualLeavePeriod setPeriod(Long userId, int year, int granted, int carryover, int adjustment,
                                        String reason) {
        if (year < 2000 || year > 2100 || granted < 0 || granted > 366 || carryover < 0
                || carryover > 366 || adjustment < -366 || adjustment > 366
                || reason == null || reason.isBlank() || reason.length() > 500) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Kỳ phép hoặc căn cứ cấp phép không hợp lệ");
        }
        if (!userRepository.existsById(userId)) {
            throw new AppException(ErrorCode.USER_NOT_FOUND);
        }
        AnnualLeavePeriod period = periodRepository.findByUserIdAndLeaveYear(userId, year).orElseGet(() -> {
            AnnualLeavePeriod created = new AnnualLeavePeriod();
            created.setUserId(userId);
            created.setLeaveYear(year);
            return created;
        });
        if (granted > 0 && period.getEntitlementCertifiedAt() == null) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Cần xác minh quyền phép năm trước khi điều chỉnh số ngày được cấp");
        }
        requireCurrentCertification(userId, period);
        if (period.getStatutoryRoundedDays() != null && !Boolean.TRUE.equals(period.getLegacyOpeningVerified())
                && granted < period.getStatutoryRoundedDays()) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Không được cấp thấp hơn định mức phép năm đã xác nhận");
        }
        long reserved = dayRepository.countReservedAnnualDays(userId, year, null);
        if ((long) period.getOpeningDays() + granted + carryover + adjustment < reserved) {
            throw new AppException(ErrorCode.INSUFFICIENT_LEAVE_BALANCE,
                    "Không thể giảm quỹ phép thấp hơn số ngày đã dùng hoặc đang giữ chỗ");
        }
        period.setGrantedDays(granted);
        period.setCarryoverDays(carryover);
        period.setAdjustmentDays(adjustment);
        period.setSourceNote(reason.trim());
        return periodRepository.save(period);
    }

    public void allocate(EmployeeRequest leave) {
        leave.getDays().clear();
        EmployeeRequestPayload.LeavePayload payload = EmployeeRequestPayload.parseLeave(leave.getPayloadJson());
        String payPolicy = payload.payPolicy();
        boolean acceptUnpaidExcess = Boolean.TRUE.equals(payload.acceptUnpaidExcess());
        Map<Integer, Long> remaining = new HashMap<>();
        LocalDate date = leave.getStartDate().toLocalDate();
        LocalDate end = leave.getEndDate().toLocalDate();
        Set<LocalDate> assignedDates = new HashSet<>();
        List<UserShiftSchedule> schedules = scheduleRepository.findByUserIdAndScheduleDateBetween(
                leave.getUser().getId(), Date.valueOf(date), Date.valueOf(end));
        schedules.forEach(s -> assignedDates.add(s.getScheduleDate().toLocalDate()));
        boolean hasAssignedSchedule = !assignedDates.isEmpty();
        List<CalendarException> holidays = calendarExceptionRepository
                .findByDayTypeOrderByStartDateAsc(CalendarExceptionDayType.PUBLIC_HOLIDAY);
        LeaveType lt = leave.getLeaveType();
        boolean hasLeaveType = lt != null || (payload.leaveTypeCode() != null && !payload.leaveTypeCode().isBlank());
        String ltCode = lt != null ? lt.getTypeCode() : payload.leaveTypeCode();
        Boolean ltIsPaid = lt != null ? lt.getIsPaid() : payload.isPaid();
        BigDecimal ltSalaryRate = lt != null ? lt.getSalaryRate() : payload.salaryRate();
        Boolean ltDeductAnnual = lt != null ? lt.getDeductAnnualLeave() : payload.deductAnnualLeave();

        while (!date.isAfter(end)) {
            if ((hasAssignedSchedule ? assignedDates.contains(date) : workingDayService.isWorkingDay(date))
                    && !isHoliday(date, holidays)) {
                String payType;
                if (hasLeaveType) {
                    if (Boolean.TRUE.equals(ltDeductAnnual)) {
                        payType = allocateAnnualLeaveDay(leave, date, remaining, acceptUnpaidExcess);
                    } else if (Boolean.FALSE.equals(ltIsPaid)) {
                        payType = "UNPAID";
                    } else {
                        boolean isSocialInsurance = "SICK_LEAVE".equalsIgnoreCase(ltCode)
                                || "MATERNITY_LEAVE".equalsIgnoreCase(ltCode)
                                || (ltSalaryRate != null && ltSalaryRate.compareTo(new BigDecimal("100")) < 0);
                        payType = isSocialInsurance ? "SOCIAL_INSURANCE" : "PAID_PERSONAL";
                    }
                } else if (LeavePayPolicy.NGHI_PHEP.value().equals(payPolicy)) {
                    payType = allocateAnnualLeaveDay(leave, date, remaining, acceptUnpaidExcess);
                } else if (LeavePayPolicy.NGHI_KHONG_LUONG.value().equals(payPolicy)) {
                    payType = "UNPAID";
                } else {
                    throw new AppException(ErrorCode.VALIDATION_FAILED, "Loại ngày nghỉ chưa có quy tắc phân bổ");
                }
                LeaveRequestDay day = new LeaveRequestDay();
                day.setLeaveRequest(leave);
                day.setLeaveDate(date);
                day.setLeaveYear(date.getYear());
                day.setPayType(payType);
                day.setCountsAgainstPeriod(true);
                leave.getDays().add(day);
            }
            date = date.plusDays(1);
        }
        if (leave.getDays().isEmpty()) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Khoảng nghỉ không có ngày làm việc theo lịch hiện tại");
        }
    }

    private String allocateAnnualLeaveDay(
            EmployeeRequest leave,
            LocalDate date,
            Map<Integer, Long> remaining,
            boolean acceptUnpaidExcess) {
        int year = date.getYear();
        long available = remaining.computeIfAbsent(year, y -> {
            AnnualLeavePeriod period = periodRepository.findByUserIdAndLeaveYear(leave.getUser().getId(), y).orElse(null);
            requireCurrentCertification(leave.getUser().getId(), period);
            long total = period == null ? 0 : period.totalDays();
            return total - dayRepository.countReservedAnnualDays(leave.getUser().getId(), y, leave.getId());
        });
        if (available > 0) {
            remaining.put(year, available - 1);
            return "PAID_ANNUAL";
        } else if (acceptUnpaidExcess) {
            return "UNPAID";
        } else {
            throw new AppException(ErrorCode.INSUFFICIENT_LEAVE_BALANCE,
                    "Không đủ phép năm; cần xác nhận phần nghỉ không hưởng lương");
        }
    }

    private boolean isHoliday(LocalDate date, List<CalendarException> holidays) {
        return holidays.stream().anyMatch(h -> h != null && h.isPublicHoliday() && h.matchesDate(date));
    }

    public void verifyAllocationAtApproval(EmployeeRequest leave) {
        EmployeeRequestPayload.LeavePayload payload = EmployeeRequestPayload.parseLeave(leave.getPayloadJson());
        if (!LeavePayPolicy.NGHI_PHEP.value().equals(payload.payPolicy())) return;
        if (leave.getDays().isEmpty()) {
            allocate(leave); // Đơn cũ còn chờ khi nâng cấp.
        }
        if (!Boolean.TRUE.equals(payload.acceptUnpaidExcess())
                && leave.getDays().stream().anyMatch(day -> "UNPAID".equals(day.getPayType()))) {
            throw new AppException(ErrorCode.INSUFFICIENT_LEAVE_BALANCE,
                    "Nhân viên cần xác nhận phần nghỉ không hưởng lương trước khi duyệt");
        }
        for (LeaveRequestDay day : leave.getDays()) {
            if (!"PAID_ANNUAL".equals(day.getPayType())) continue;
            int year = day.getLeaveYear();
            AnnualLeavePeriod period = periodRepository.findByUserIdAndLeaveYear(leave.getUser().getId(), year).orElse(null);
            requireCurrentCertification(leave.getUser().getId(), period);
            long total = period == null ? 0 : period.totalDays();
            long otherReserved = dayRepository.countReservedAnnualDays(leave.getUser().getId(), year, leave.getId());
            long ownPaid = leave.getDays().stream().filter(d -> "PAID_ANNUAL".equals(d.getPayType()) && d.getLeaveYear() == year).count();
            if (otherReserved + ownPaid > total) {
                throw new AppException(ErrorCode.INSUFFICIENT_LEAVE_BALANCE,
                        "Quỹ phép đã thay đổi; nhân viên cần xác nhận lại cách chia ngày hưởng lương");
            }
        }
    }

    private void requireCurrentCertification(Long userId, AnnualLeavePeriod period) {
        if (period == null || period.getEntitlementCertifiedAt() == null) return;
        EmploymentProfile profile = employmentProfileRepository.findByUserId(userId)
                .orElseThrow(() -> new AppException(ErrorCode.VALIDATION_FAILED, "Thiếu hồ sơ làm việc"));
        if (!java.util.Objects.equals(period.getEntitlementServiceStartDate(), profile.getAnnualLeaveServiceStartDate())
                || !java.util.Objects.equals(period.getEntitlementCategory(), profile.getAnnualLeaveCategory())) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Hồ sơ thâm niên hoặc nhóm quyền đã đổi; cần xác nhận lại định mức phép năm");
        }
    }
}

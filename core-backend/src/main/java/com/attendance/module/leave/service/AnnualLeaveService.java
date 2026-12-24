package com.attendance.module.leave.service;

import com.attendance.enums.AccountStatus;
import com.attendance.enums.CalendarExceptionDayType;
import com.attendance.enums.EmploymentStatus;
import com.attendance.enums.ErrorCode;
import com.attendance.enums.LeavePayPolicy;
import com.attendance.enums.UserRole;
import com.attendance.exception.AppException;
import com.attendance.module.auth.model.User;
import com.attendance.module.leave.model.AnnualLeavePeriod;
import com.attendance.module.payroll.model.EmploymentProfile;
import com.attendance.module.leave.model.CalendarException;
import com.attendance.module.leave.model.EmployeeRequest;
import com.attendance.module.leave.model.EmployeeRequestPayload;
import com.attendance.module.leave.model.LeaveRequestDay;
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
import java.time.YearMonth;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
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

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private EffectiveDayRuleService effectiveDayRuleService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.attendance.module.leave.service.workday.WorkdayResolutionCoordinator workdayResolutionCoordinator;

    public record Balance(int year, int openingDays, int grantedDays, int carryoverDays,
                          int adjustmentDays, long reservedDays, long availableDays,
                          boolean periodInitialized) {
        public Balance(int year, int openingDays, int grantedDays, int carryoverDays,
                       int adjustmentDays, long reservedDays, long availableDays) {
            this(year, openingDays, grantedDays, carryoverDays, adjustmentDays, reservedDays, availableDays, true);
        }
    }

    public record EntitlementProfile(LocalDate serviceStartDate, String category,
                                     String basis, Long verifiedBy, LocalDateTime verifiedAt) { }

    public record Entitlement(int year, String category, LocalDate serviceStartDate,
                              int qualifyingMonths, int baseDays, int seniorityDays,
                              BigDecimal exactDays, int minimumWholeDays,
                              Integer legacyUnverifiedOpeningDays, Integer verifiedLegacyRemainingDays,
                              String basis, Long certifiedBy, LocalDateTime certifiedAt) { }

    public record EmployeeAnnualLeaveOverview(
            Long userId, String employeeCode, String fullName, String departmentName, String jobTitle,
            String role, String employmentStatus, LocalDate hireDate, LocalDate serviceStartDate,
            String category, LocalDateTime profileVerifiedAt, String profileBasis, int leaveYear,
            int qualifyingMonths, int baseDays, int seniorityDays, int statutoryRoundedDays,
            int grantedDays, int openingDays, int carryoverDays, int adjustmentDays,
            int totalDays, long reservedDays, long availableDays,
            Integer legacyUnverifiedOpeningDays, boolean legacyOpeningVerified,
            LocalDateTime certifiedAt, String basis, boolean autoInitialized, String status) { }

    private record StatutorySnapshot(int baseDays, int seniorityDays, BigDecimal exactDays, int roundedDays) { }

    /** Tính số tháng đủ điều kiện phép năm đầu (vào làm từ ngày 1..15 tính luôn tháng đó). */
    public int calculateFirstYearQualifyingMonths(LocalDate startDate, int year) {
        if (startDate == null || startDate.getYear() > year) {
            return 0;
        }
        if (startDate.getYear() < year) {
            return 12;
        }
        return startDate.getDayOfMonth() <= 15
                ? (12 - startDate.getMonthValue() + 1)
                : (12 - startDate.getMonthValue());
    }

    /** Tự động khởi tạo căn cứ và quỹ phép năm hiện tại khi tiếp nhận nhân sự mới (cho phép HR ghi đè số ngày). */
    public boolean initializeOnOnboarding(Long userId, LocalDate startDate, String requestedCategory,
                                          Integer overrideAnnualLeaveDays, Long actorId) {
        if (overrideAnnualLeaveDays != null && (overrideAnnualLeaveDays < 0 || overrideAnnualLeaveDays > 366)) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Số ngày phép năm ban đầu không hợp lệ (0–366)");
        }
        User user = userRepository.findById(userId).orElse(null);
        EmploymentProfile profile = employmentProfileRepository.findByUserId(userId).orElse(null);
        if (user == null || profile == null) {
            return false;
        }
        boolean isIntern = profile.getEmploymentStatus() == EmploymentStatus.INTERN
                || UserRole.INTERN.value().equals(user.getRole());
        if (isIntern && (overrideAnnualLeaveDays == null || overrideAnnualLeaveDays <= 0)) {
            return false;
        }

        String category = normalizeAnnualLeaveCategory(requestedCategory);
        LocalDate effectiveStart = startDate != null
                ? startDate
                : (profile.getStartDate() != null ? profile.getStartDate() : LocalDate.now());
        LocalDateTime now = LocalDateTime.now();

        profile.setAnnualLeaveServiceStartDate(effectiveStart);
        profile.setAnnualLeaveCategory(category);
        profile.setAnnualLeaveBasis("Khởi tạo khi tiếp nhận nhân sự (ngày vào làm " + effectiveStart + ")");
        profile.setAnnualLeaveVerifiedBy(actorId);
        profile.setAnnualLeaveVerifiedAt(now);
        employmentProfileRepository.save(profile);

        int currentYear = LocalDate.now().getYear();
        if (effectiveStart.getYear() > currentYear
                || periodRepository.findByUserIdAndLeaveYear(userId, currentYear).isPresent()) {
            return false;
        }

        int qualifyingMonths = computeQualifyingMonthsForYear(effectiveStart, profile.getEndDate(), currentYear);
        StatutorySnapshot snap = computeStatutorySnapshot(effectiveStart, profile.getEndDate(), category,
                currentYear, qualifyingMonths);
        int finalGrantedDays = overrideAnnualLeaveDays != null ? overrideAnnualLeaveDays : snap.roundedDays();
        String basis = overrideAnnualLeaveDays != null && !Objects.equals(overrideAnnualLeaveDays, snap.roundedDays())
                ? "Khởi tạo khi tiếp nhận (HR nhập " + overrideAnnualLeaveDays + " ngày; hệ thống tham khảo "
                    + snap.roundedDays() + " ngày)"
                : "Tự động khởi tạo khi tiếp nhận nhân sự";

        AnnualLeavePeriod period = new AnnualLeavePeriod();
        period.setUserId(userId);
        period.setLeaveYear(currentYear);
        applyStatutoryCertification(period, profile, snap, qualifyingMonths, finalGrantedDays, basis, actorId, now);
        periodRepository.save(period);
        return true;
    }

    /** Khởi tạo bù kỳ phép năm cho các nhân sự chính thức đang hoạt động nhưng chưa có bản ghi của năm. */
    public int initializeMissingForYear(int year, Set<Long> allowedUserIds, Long actorId) {
        LocalDate yearStart = LocalDate.of(year, 1, 1);
        LocalDate yearEnd = LocalDate.of(year, 12, 31);
        LocalDateTime now = LocalDateTime.now();
        int initializedCount = 0;

        for (User user : userRepository.findAll()) {
            if (user.getStatus() != AccountStatus.ACTIVE) continue;
            if (allowedUserIds != null && !allowedUserIds.contains(user.getId())) continue;
            if (UserRole.INTERN.value().equals(user.getRole())) continue;

            EmploymentProfile profile = employmentProfileRepository.findByUserId(user.getId()).orElse(null);
            if (profile == null || profile.getEmploymentStatus() == EmploymentStatus.INTERN) continue;
            if (profile.getStartDate() == null || profile.getStartDate().isAfter(yearEnd)) continue;
            if (profile.getEndDate() != null && profile.getEndDate().isBefore(yearStart)) continue;
            if (periodRepository.findByUserIdAndLeaveYear(user.getId(), year).isPresent()) continue;

            if (profile.getAnnualLeaveVerifiedAt() == null
                    || profile.getAnnualLeaveServiceStartDate() == null
                    || profile.getAnnualLeaveCategory() == null) {
                if (profile.getAnnualLeaveServiceStartDate() == null) {
                    profile.setAnnualLeaveServiceStartDate(profile.getStartDate());
                }
                if (profile.getAnnualLeaveCategory() == null
                        || !isValidAnnualLeaveCategory(profile.getAnnualLeaveCategory())) {
                    profile.setAnnualLeaveCategory("NORMAL");
                }
                profile.setAnnualLeaveBasis("Tự động khởi tạo từ hồ sơ nhân sự (kỳ phép năm " + year + ")");
                profile.setAnnualLeaveVerifiedBy(actorId);
                profile.setAnnualLeaveVerifiedAt(now);
                employmentProfileRepository.save(profile);
            }

            LocalDate serviceStart = profile.getAnnualLeaveServiceStartDate();
            if (serviceStart.isAfter(yearEnd)) continue;

            int qualifyingMonths = computeQualifyingMonthsForYear(serviceStart, profile.getEndDate(), year);
            StatutorySnapshot snap = computeStatutorySnapshot(serviceStart, profile.getEndDate(),
                    profile.getAnnualLeaveCategory(), year, qualifyingMonths);
            String basis = "Tự động khởi tạo kỳ phép năm " + year;

            AnnualLeavePeriod period = new AnnualLeavePeriod();
            period.setUserId(user.getId());
            period.setLeaveYear(year);
            applyStatutoryCertification(period, profile, snap, qualifyingMonths, snap.roundedDays(), basis, actorId, now);
            periodRepository.save(period);
            initializedCount++;
        }
        return initializedCount;
    }

    /** Trả bảng tổng quan quyền phép năm của toàn bộ nhân sự trong phạm vi quản lý. */
    public List<EmployeeAnnualLeaveOverview> listOverview(int year, Set<Long> allowedUserIds) {
        Map<Long, AnnualLeavePeriod> periodsByUser = new HashMap<>();
        for (AnnualLeavePeriod p : periodRepository.findByLeaveYear(year)) {
            periodsByUser.put(p.getUserId(), p);
        }

        return userRepository.findAll().stream()
                .filter(u -> u.getStatus() == AccountStatus.ACTIVE)
                .filter(u -> allowedUserIds == null || allowedUserIds.contains(u.getId()))
                .sorted(Comparator.comparing(u -> u.getFullName() == null ? "" : u.getFullName()))
                .map(user -> toOverviewRow(user,
                        employmentProfileRepository.findByUserId(user.getId()).orElse(null),
                        periodsByUser.get(user.getId()),
                        year))
                .toList();
    }

    /** Cập nhật căn cứ, nhóm quyền phép và số ngày phép năm (cho phép HR điều chỉnh theo thỏa thuận). */
    public EmployeeAnnualLeaveOverview upsertEmployeeAnnualLeave(
            Long userId, int year, LocalDate serviceStartDate, String category,
            int qualifyingMonths, Integer grantedDaysOverride, int carryoverDays,
            int adjustmentDays, Integer verifiedLegacyRemainingDays, String basis, Long actorId) {
        LocalDate today = LocalDate.now();
        if (year < 2000 || year > today.getYear() || qualifyingMonths < 0 || qualifyingMonths > 12
                || basis == null || basis.isBlank() || basis.length() > 500) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Năm, số tháng đủ điều kiện hoặc căn cứ chỉnh sửa không hợp lệ");
        }
        if (grantedDaysOverride != null && (grantedDaysOverride < 0 || grantedDaysOverride > 366)) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Số ngày phép cấp trong năm không hợp lệ (0–366)");
        }
        if (carryoverDays < 0 || carryoverDays > 366 || adjustmentDays < -366 || adjustmentDays > 366) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Số ngày phép tồn hoặc điều chỉnh không hợp lệ");
        }

        verifyEntitlementProfile(userId, serviceStartDate, category, basis, actorId);
        EmploymentProfile profile = employmentProfileRepository.findByUserId(userId)
                .orElseThrow(() -> new AppException(ErrorCode.VALIDATION_FAILED,
                        "Chưa có hồ sơ làm việc để xác minh quyền phép năm"));
        if (serviceStartDate.isAfter(LocalDate.of(year, 12, 31))
                || (profile.getEndDate() != null && profile.getEndDate().isBefore(LocalDate.of(year, 1, 1)))) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Năm cấp phép nằm ngoài khoảng làm việc đã xác minh");
        }

        StatutorySnapshot snap = computeStatutorySnapshot(serviceStartDate, profile.getEndDate(),
                profile.getAnnualLeaveCategory(), year, qualifyingMonths);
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

        int opening = migratedPeriod ? verifiedLegacyRemainingDays : period.getOpeningDays();
        int finalGrant = grantedDaysOverride != null ? grantedDaysOverride
                : (migratedPeriod ? period.getGrantedDays() : snap.roundedDays());
        long reserved = dayRepository.countReservedAnnualDays(userId, year, null);
        if ((long) opening + finalGrant + carryoverDays + adjustmentDays < reserved) {
            throw new AppException(ErrorCode.INSUFFICIENT_LEAVE_BALANCE,
                    "Quỹ phép sau chỉnh sửa thấp hơn số ngày đã dùng hoặc đang giữ chỗ");
        }

        if (migratedPeriod) {
            period.setOpeningDays(opening);
            period.setLegacyOpeningVerified(true);
        }
        period.setCarryoverDays(carryoverDays);
        period.setAdjustmentDays(adjustmentDays);
        applyStatutoryCertification(period, profile, snap, qualifyingMonths, finalGrant, basis.trim(), actorId,
                LocalDateTime.now());
        periodRepository.save(period);

        return listOverview(year, Set.of(userId)).stream()
                .findFirst()
                .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));
    }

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

    public boolean hasPeriod(Long userId, int year) {
        return userId != null && periodRepository.findByUserIdAndLeaveYear(userId, year).isPresent();
    }

    public Balance balance(Long userId, int year) {
        AnnualLeavePeriod period = periodRepository.findByUserIdAndLeaveYear(userId, year).orElse(null);
        requireCurrentCertification(userId, period);
        long reserved = dayRepository.countReservedAnnualDays(userId, year, null);
        return period == null
                ? new Balance(year, 0, 0, 0, 0, reserved, -reserved, false)
                : new Balance(year, period.getOpeningDays(), period.getGrantedDays(), period.getCarryoverDays(),
                    period.getAdjustmentDays(), reserved, period.totalDays() - reserved, true);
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

        Map<LocalDate, com.attendance.module.leave.service.workday.ResolvedWorkday> resolvedByDate = new HashMap<>();
        if (workdayResolutionCoordinator != null) {
            workdayResolutionCoordinator.resolveRange(leave.getUser(), date, end)
                    .forEach(rw -> resolvedByDate.put(rw.date(), rw));
        }

        while (!date.isAfter(end)) {
            boolean shouldCountLeaveDay;
            if (workdayResolutionCoordinator != null && resolvedByDate.containsKey(date)) {
                var rw = resolvedByDate.get(date);
                // Chỉ tính ngày nghỉ phép trên ngày làm việc (kể cả chưa phân ca), không trừ phép vào ngày nghỉ quy tắc hoặc ngày nghỉ ca xoay
                shouldCountLeaveDay = rw.isWorkingDay() && !rw.isDayOff();
            } else if (effectiveDayRuleService != null) {
                var rule = effectiveDayRuleService.resolve(leave.getUser(), date, null);
                shouldCountLeaveDay = rule.isWorkingDay() && (!hasAssignedSchedule || assignedDates.contains(date));
            } else {
                shouldCountLeaveDay = (hasAssignedSchedule ? assignedDates.contains(date) : workingDayService.isWorkingDay(date))
                        && !isHoliday(date, holidays);
            }
            if (shouldCountLeaveDay) {
                String payType;
                if (LeavePayPolicy.NGHI_PHEP.value().equals(payPolicy)) {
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
            if (period == null) {
                throw new AppException(ErrorCode.VALIDATION_FAILED,
                        "Quỹ phép năm " + y + " chưa được khởi tạo, chưa thể tạo đơn nghỉ phép năm cho năm " + y
                                + ". Vui lòng đợi hệ thống cấp quỹ phép hoặc chọn nghỉ không hưởng lương nếu cần.");
            }
            try {
                requireCurrentCertification(leave.getUser().getId(), period);
            } catch (AppException ex) {
                // Nếu hồ sơ phép chưa xác minh hoặc lệch chứng nhận, coi quỹ khả dụng = 0
                // để không chặn luồng nộp/xem trước đơn (toàn bộ ngày vượt quỹ sẽ cần xác nhận không lương).
                return 0L;
            }
            long total = period.totalDays();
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

    private EmployeeAnnualLeaveOverview toOverviewRow(User user, EmploymentProfile profile,
                                                      AnnualLeavePeriod period, int year) {
        long reserved = dayRepository.countReservedAnnualDays(user.getId(), year, null);
        boolean isIntern = UserRole.INTERN.value().equals(user.getRole())
                || (profile != null && profile.getEmploymentStatus() == EmploymentStatus.INTERN);

        String status;
        if (period != null && period.getEntitlementCertifiedAt() != null) {
            status = "CERTIFIED";
        } else if (period != null && period.getLegacyUnverifiedOpeningDays() != null
                && !Boolean.TRUE.equals(period.getLegacyOpeningVerified())) {
            status = "PENDING_LEGACY";
        } else if (isIntern || profile == null) {
            status = "NOT_APPLICABLE";
        } else {
            status = "UNINITIALIZED";
        }

        String basis = period != null ? period.getEntitlementBasis() : null;
        boolean autoInitialized = basis != null && basis.startsWith("Tự động khởi tạo");
        String deptName = user.getDepartmentEntity() != null
                ? user.getDepartmentEntity().getDepartmentName()
                : user.getDepartment();
        String jobTitleName = user.getJobTitleEntity() != null
                ? user.getJobTitleEntity().getTitleName()
                : user.getJobTitle();
        int totalDays = period != null ? period.totalDays() : 0;

        return new EmployeeAnnualLeaveOverview(
                user.getId(),
                user.getEmployeeCode(),
                user.getFullName(),
                deptName,
                jobTitleName,
                user.getRole(),
                profile != null && profile.getEmploymentStatus() != null ? profile.getEmploymentStatus().name() : null,
                profile != null ? profile.getStartDate() : null,
                profile != null ? profile.getAnnualLeaveServiceStartDate() : null,
                profile != null ? profile.getAnnualLeaveCategory() : null,
                profile != null ? profile.getAnnualLeaveVerifiedAt() : null,
                profile != null ? profile.getAnnualLeaveBasis() : null,
                year,
                period != null && period.getQualifyingMonths() != null ? period.getQualifyingMonths() : 0,
                period != null && period.getStatutoryBaseDays() != null ? period.getStatutoryBaseDays() : 0,
                period != null && period.getStatutorySeniorityDays() != null ? period.getStatutorySeniorityDays() : 0,
                period != null && period.getStatutoryRoundedDays() != null ? period.getStatutoryRoundedDays() : 0,
                period != null ? period.getGrantedDays() : 0,
                period != null ? period.getOpeningDays() : 0,
                period != null ? period.getCarryoverDays() : 0,
                period != null ? period.getAdjustmentDays() : 0,
                totalDays,
                reserved,
                totalDays - reserved,
                period != null ? period.getLegacyUnverifiedOpeningDays() : null,
                period != null && Boolean.TRUE.equals(period.getLegacyOpeningVerified()),
                period != null ? period.getEntitlementCertifiedAt() : null,
                basis,
                autoInitialized,
                status
        );
    }

    private int computeQualifyingMonthsForYear(LocalDate serviceStart, LocalDate endDate, int year) {
        LocalDate yearEnd = LocalDate.of(year, 12, 31);
        int monthsFromStart = calculateFirstYearQualifyingMonths(serviceStart, year);
        if (monthsFromStart == 0 || endDate == null || !endDate.isBefore(yearEnd)) {
            return monthsFromStart;
        }
        LocalDate yearStart = LocalDate.of(year, 1, 1);
        if (endDate.isBefore(yearStart)) {
            return 0;
        }
        int endMonth = endDate.getDayOfMonth() >= 15 ? endDate.getMonthValue() : endDate.getMonthValue() - 1;
        int startMonth = serviceStart.getYear() < year
                ? 1
                : (serviceStart.getDayOfMonth() <= 15 ? serviceStart.getMonthValue() : serviceStart.getMonthValue() + 1);
        return Math.max(0, Math.min(monthsFromStart, endMonth - startMonth + 1));
    }

    private StatutorySnapshot computeStatutorySnapshot(LocalDate start, LocalDate endDate, String category,
                                                       int year, int qualifyingMonths) {
        LocalDate today = LocalDate.now();
        LocalDate cutoff = LocalDate.of(year, 12, 31);
        if (cutoff.isAfter(today)) {
            cutoff = today;
        }
        if (endDate != null && endDate.isBefore(cutoff)) {
            cutoff = endDate;
        }
        int base = categoryDays(category);
        int bonus = cutoff.isBefore(start) ? 0 : Math.toIntExact(ChronoUnit.YEARS.between(start, cutoff) / 5);
        BigDecimal exact = BigDecimal.valueOf(base + bonus)
                .multiply(BigDecimal.valueOf(qualifyingMonths))
                .divide(BigDecimal.valueOf(12), 4, RoundingMode.HALF_UP);
        int wholeDays = exact.setScale(0, RoundingMode.CEILING).intValueExact();
        return new StatutorySnapshot(base, bonus, exact, wholeDays);
    }

    private void applyStatutoryCertification(AnnualLeavePeriod period, EmploymentProfile profile,
                                             StatutorySnapshot snap, int qualifyingMonths, int grantedDays,
                                             String basis, Long actorId, LocalDateTime certifiedAt) {
        period.setGrantedDays(grantedDays);
        period.setQualifyingMonths(qualifyingMonths);
        period.setStatutoryExactDays(snap.exactDays());
        period.setStatutoryRoundedDays(snap.roundedDays());
        period.setStatutoryBaseDays(snap.baseDays());
        period.setStatutorySeniorityDays(snap.seniorityDays());
        period.setEntitlementBasis(basis);
        period.setEntitlementCertifiedBy(actorId);
        period.setEntitlementCertifiedAt(certifiedAt);
        period.setEntitlementCategory(profile.getAnnualLeaveCategory());
        period.setEntitlementServiceStartDate(profile.getAnnualLeaveServiceStartDate());
        period.setSourceNote(basis);
    }

    private String normalizeAnnualLeaveCategory(String category) {
        if (category == null || category.isBlank()) {
            return "NORMAL";
        }
        String trimmed = category.trim();
        return isValidAnnualLeaveCategory(trimmed) ? trimmed : "NORMAL";
    }

    private boolean isValidAnnualLeaveCategory(String category) {
        return Set.of("NORMAL", "MINOR_OR_DISABLED_OR_HAZARDOUS", "ESPECIALLY_HAZARDOUS").contains(category);
    }
}

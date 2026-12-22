package com.attendance.module.system.service;

import com.attendance.module.leave.service.EffectiveDayRuleService;
import com.attendance.module.leave.service.WorkingDayService;

import com.attendance.enums.ErrorCode;
import com.attendance.enums.PayrollPeriodStatus;
import com.attendance.exception.AppException;
import com.attendance.module.payroll.dto.PayrollPeriodResponseDTO;
import com.attendance.module.payroll.model.PayrollPeriod;
import com.attendance.module.payroll.model.PayrollSnapshot;
import com.attendance.module.payroll.repository.PayrollPeriodRepository;
import com.attendance.module.payroll.repository.PayrollSnapshotRepository;
import com.attendance.module.payroll.repository.SalaryAdvanceRepository;
import com.attendance.module.payroll.service.CompensationPolicyService;

import com.attendance.module.attendance.model.Attendance;
import com.attendance.enums.AttendanceStatus;
import com.attendance.module.attendance.repository.AttendanceRepository;
import org.apache.poi.ss.usermodel.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.sql.Date;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.stream.Collectors;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collection;
import java.time.DayOfWeek;
import java.time.LocalDate;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.auth.model.User;
import com.attendance.enums.UserRole;
import com.attendance.enums.AccountStatus;
import com.attendance.module.payroll.dto.PayrollResponseDTO;
import lombok.RequiredArgsConstructor;
import java.time.LocalDate;

@Service
@RequiredArgsConstructor
public class ReportService {

    private final AttendanceRepository attendanceRepository;
    private final UserRepository userRepository;
    private final WorkingDayService workingDayService;
    private final com.attendance.module.payroll.repository.PayrollPeriodRepository payrollPeriodRepository;
    private final com.attendance.module.payroll.repository.PayrollSnapshotRepository payrollSnapshotRepository;
    private final com.attendance.module.payroll.repository.SalaryAdvanceRepository salaryAdvanceRepository;
    private final CompensationPolicyService compensationPolicyService;
    private final ExcelExportService excelExportService;
    private final org.springframework.jdbc.core.JdbcTemplate jdbc;
    private final SystemMetadataService systemMetadataService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private EffectiveDayRuleService effectiveDayRuleService;

    @Value("${attendance.policy.penalty-per-incident:50000}")
    private long penaltyPerIncident;

    @Value("${attendance.policy.standard-work-hours-per-day:8}")
    private int standardWorkHoursPerDay;

    @Value("${attendance.policy.ot-multiplier:1.5}")
    private double otMultiplier;

    public long getEffectivePenaltyPerIncident() {
        if (systemMetadataService != null) {
            return systemMetadataService.getLongConfig("attendance_penalty_per_incident", penaltyPerIncident);
        }
        return penaltyPerIncident;
    }

    public int getEffectiveStandardWorkHoursPerDay() {
        if (systemMetadataService != null) {
            return systemMetadataService.getIntConfig("attendance_standard_work_hours_per_day", standardWorkHoursPerDay);
        }
        return standardWorkHoursPerDay;
    }

    public double getEffectiveOtMultiplier() {
        if (systemMetadataService != null) {
            return systemMetadataService.getDoubleConfig("payroll_ot_rate_normal", otMultiplier);
        }
        return otMultiplier;
    }

    /**
     * Compatibility entry point for existing unit tests/internal callers.
     * HTTP endpoints must use the tenant-scoped overload below.
     */
    public List<PayrollResponseDTO> generateMonthlyPayroll(int month, int year) {
        return generateMonthlyPayroll(month, year, null, null);
    }

    public List<PayrollResponseDTO> generateMonthlyPayroll(int month, int year, Long tenantId,
            Collection<Long> visibleUserIds) {
        if (usesRevisionPayroll(month, year)) {
            return revisionPayroll(month, year, visibleUserIds);
        }
        if (tenantId != null && !usesRevisionPayroll(month, year)) {
            throw new com.attendance.exception.AppException(com.attendance.enums.ErrorCode.VALIDATION_FAILED,
                    "Kỳ lương lịch sử chưa có snapshot đã khóa; không thể tái tính từ chính sách hiện hành");
        }
        // Lấy ngày đầu và cuối của tháng
        Calendar cal = Calendar.getInstance();
        cal.set(year, month - 1, 1, 0, 0, 0);
        java.util.Date utilStartDate = cal.getTime();
        Date startDate = new Date(utilStartDate.getTime());

        cal.set(Calendar.DAY_OF_MONTH, cal.getActualMaximum(Calendar.DAY_OF_MONTH));
        cal.set(Calendar.HOUR_OF_DAY, 23);
        cal.set(Calendar.MINUTE, 59);
        cal.set(Calendar.SECOND, 59);
        Date endDate = new Date(cal.getTimeInMillis());

        // Lấy danh sách tất cả nhân viên (loại trừ INACTIVE)
        List<User> users = (tenantId == null
                ? userRepository.findAll()
                : userRepository.findByIdIn(visibleUserIds)).stream()
                .filter(u -> u.getStatus() != AccountStatus.INACTIVE
                        && UserRole.fromValue(u.getRole()) != UserRole.ADMIN)
                .collect(Collectors.toList());

        List<Attendance> monthlyAttendances = tenantId == null
                ? attendanceRepository.findByDateBetween(startDate, endDate)
                : attendanceRepository.findByDateBetweenAndUserIdIn(startDate, endDate, visibleUserIds);

        Map<Long, List<Attendance>> attendanceByUser = monthlyAttendances.stream()
                .filter(a -> a.getUser() != null)
                .collect(Collectors.groupingBy(a -> a.getUser().getId()));

        List<PayrollResponseDTO> payrollList = new ArrayList<>();
        
        LocalDate startLocalDate = LocalDate.of(year, month, 1);
        LocalDate endLocalDate = startLocalDate.withDayOfMonth(startLocalDate.lengthOfMonth());
        int standardDays = 0;
        for (LocalDate date = startLocalDate; !date.isAfter(endLocalDate); date = date.plusDays(1)) {
            if (workingDayService.isEffectiveWorkingDay(date)) {
                standardDays++;
            }
        }
        if (standardDays == 0) standardDays = 1; // Ngăn chia cho 0 nếu cấu hình sai

        // Chỉ khấu trừ khoản tạm ứng đã được ngân hàng xác nhận chi thành công.
        Map<Long, Long> advanceMap = new HashMap<>();
        Long effectiveTenantId = tenantId != null ? tenantId : 1L;
        List<Object[]> advanceRows = salaryAdvanceRepository.sumDisbursedAmountGroupByUser(month, year);
        if (advanceRows != null) {
            for (Object[] row : advanceRows) {
                if (row[0] != null && row[1] != null) {
                    advanceMap.put(((Number) row[0]).longValue(), ((Number) row[1]).longValue());
                }
            }
        }

        for (User u : users) {
            List<Attendance> records = attendanceByUser.getOrDefault(u.getId(), new ArrayList<>());

            double paidDays = 0;
            int sundayWorkDays = 0;
            int lateDays = 0;
            int earlyLeaveDays = 0;
            int absentDays = 0;
            int totalOtMinutes = 0;

            for (Attendance record : records) {
                AttendanceStatus status = record.getStatus();
                if (status == null) {
                    continue;
                }

                switch (status) {
                    case LATE_AND_EARLY_LEAVE:
                        paidDays += 1.0;
                        lateDays++;
                        earlyLeaveDays++;
                        break;
                    case LATE:
                        paidDays += 1.0;
                        lateDays++;
                        break;
                    case EARLY_LEAVE:
                        paidDays += 1.0;
                        earlyLeaveDays++;
                        break;
                    case ON_TIME:
                    case REMOTE:
                    case APPROVED_LEAVE:
                        paidDays += 1.0;
                        break;
                    case HALF_DAY:
                        paidDays += 0.5;
                        break;
                    case FORGOT_CHECKOUT:
                        paidDays += 0.5;
                        lateDays++;
                        break;
                    case ABSENT:
                        absentDays++;
                        break;
                    default:
                        // PENDING_REMOTE, OUT_TIME, REJECTED không tính công
                        break;
                }

                // Tính toán công làm ngày Chủ nhật (nếu đi làm vào Chủ nhật)
                if (record.getDate() != null) {
                    LocalDate recDate = record.getDate().toLocalDate();
                    if (recDate.getDayOfWeek() == DayOfWeek.SUNDAY) {
                        sundayWorkDays++;
                    }
                }

                // Tính toán giờ làm thêm (OT) tích lũy trong tháng
                int standardMinutes = getEffectiveStandardWorkHoursPerDay() * 60;
                if (record.getWorkedMinutes() != null && record.getWorkedMinutes() > standardMinutes) {
                    totalOtMinutes += (record.getWorkedMinutes() - standardMinutes);
                }
            }

            // --- CÔNG THỨC CHUẨN TỪ BẢNG LƯƠNG MẪU bl.xlsx ---
            Long baseSalary;
            Long insuranceSalary;
            Long responsibilityAllowance;
            Long otherAllowance = 0L;
            Long insuranceDeduction;
            try {
                CompensationPolicyService.Compensation compensation = compensationPolicyService != null
                        ? compensationPolicyService.resolve(u, endLocalDate)
                        : null;
                if (compensation != null && compensation.baseSalary() != null) {
                    baseSalary = compensation.baseSalary().longValueExact();
                    insuranceSalary = compensation.insuranceBasis() != null ? compensation.insuranceBasis().longValueExact() : baseSalary;
                    responsibilityAllowance = compensation.allowance() != null ? compensation.allowance().longValueExact() : 0L;
                    insuranceDeduction = compensation.employeeInsurance() != null ? compensation.employeeInsurance().longValueExact() : Math.round(insuranceSalary * 0.105);
                } else {
                    baseSalary = 10000000L;
                    insuranceSalary = 0L;
                    responsibilityAllowance = 0L;
                    insuranceDeduction = 0L;
                }
            } catch (Exception e) {
                baseSalary = 10000000L;
                insuranceSalary = 0L;
                responsibilityAllowance = 0L;
                insuranceDeduction = 0L;
            }

            // 1. Tổng thu nhập định mức (Cột J = Cột D Lương CB + Cột F Phụ cấp trách nhiệm)
            Long totalIncome = baseSalary + responsibilityAllowance;

            // 2. Đơn giá công ngày (theo số ngày công chuẩn thực tế của từng nhân viên/chi nhánh)
            int userStandardDays = effectiveDayRuleService != null
                    ? Math.max(1, effectiveDayRuleService.countNominalWorkdaysInMonth(u, month, year))
                    : standardDays;
            double dailyRateExact = (double) totalIncome / userStandardDays;
            Long dailyRate = Math.round(dailyRateExact);
            double hourlyRate = dailyRateExact / getEffectiveStandardWorkHoursPerDay();

            // 3. Tiền công làm ngày Chủ nhật (Cột H: tính 200% đơn giá ngày công theo luật lao động)
            Long sundaySalary = Math.round(sundayWorkDays * dailyRateExact * 2.0);

            // 4. Tiền lương tăng ca (Cột I)
            double totalOtHours = Math.round((totalOtMinutes / 60.0) * 10.0) / 10.0;
            Long otSalary = Math.round(totalOtHours * hourlyRate * getEffectiveOtMultiplier());

            // 5. Tổng lương tháng (Cột L: (Tổng thu nhập / 26) * Ngày công + Phụ cấp khác + Lương CN + Lương OT)
            Long baseEarnedSalary = Math.round(dailyRateExact * paidDays);
            Long actualSalary = baseEarnedSalary + otherAllowance + sundaySalary + otSalary;

            // 7. Tiền phạt vi phạm nội quy & Tạm ứng (Cột M)
            Long penaltyAmount = (lateDays + earlyLeaveDays) * getEffectivePenaltyPerIncident();
            Long advanceAmount = advanceMap.getOrDefault(u.getId(), 0L); // Khoản tạm ứng đã chi trong kỳ tháng

            // 8. Thực lĩnh sau tạm ứng, phần bảo hiểm người lao động và khoản phạt.
            Long finalSalary = Math.max(0L, actualSalary - advanceAmount - insuranceDeduction - penaltyAmount);

            PayrollResponseDTO dto = PayrollResponseDTO.builder()
                    .userId(u.getId())
                    .employeeCode(u.getEmployeeCode())
                    .fullName(u.getFullName())
                    .department(u.getDepartment())
                    .baseSalary(baseSalary)
                    .insuranceSalary(insuranceSalary)
                    .responsibilityAllowance(responsibilityAllowance)
                    .otherAllowance(otherAllowance)
                    .totalIncome(totalIncome)
                    .standardDays(userStandardDays)
                    .paidDays(paidDays)
                    .sundayWorkDays(sundayWorkDays)
                    .sundaySalary(sundaySalary)
                    .lateDays(lateDays)
                    .earlyLeaveDays(earlyLeaveDays)
                    .absentDays(absentDays)
                    .totalOtHours(totalOtHours)
                    .otSalary(otSalary)
                    .dailyRate(dailyRate)
                    .penaltyAmount(penaltyAmount)
                    .advanceAmount(advanceAmount)
                    .insuranceDeduction(insuranceDeduction)
                    .actualSalary(actualSalary)
                    .finalSalary(finalSalary)
                    .build();
            payrollList.add(dto);
        }

        return payrollList;
    }

    public ByteArrayInputStream exportAttendanceReport(Date startDate, Date endDate, String department, Long shiftId,
            Long tenantId, Collection<Long> visibleUserIds)
            throws IOException {

        List<Attendance> records;

        // 1. Lọc theo khoảng thời gian và Phòng ban (Phân quyền Admin/Manager)
        if (department != null && !department.isEmpty() && !"Tất cả".equals(department)) {
            records = attendanceRepository.findByDateBetweenAndUserIdIn(startDate, endDate, visibleUserIds).stream()
                    .filter(a -> a.getUser() != null && department.equals(a.getUser().getDepartment()))
                    .toList();
        } else {
            records = attendanceRepository.findByDateBetweenAndUserIdIn(startDate, endDate, visibleUserIds);
        }

        // 2. Lọc tiếp theo Ca làm việc (Dùng Stream filter)
        if (shiftId != null) {
            records = records.stream()
                    .filter(a -> a.getUser() != null
                            && a.getShift() != null
                            && a.getShift().getId().equals(shiftId))
                    .toList();
        }

        return excelExportService.exportAttendanceReport(records);
    }

    public ByteArrayInputStream exportPayrollReport(List<PayrollResponseDTO> payrollList, int month, int year) {
        return excelExportService.exportPayrollReport(payrollList, month, year);
    }

    public com.attendance.module.payroll.dto.PayrollPeriodResponseDTO getPayrollPeriodDetails(int month, int year, Long tenantId, Collection<Long> visibleUserIds) {
        if (usesRevisionPayroll(month, year)) {
            List<PayrollResponseDTO> records = revisionPayroll(month, year, visibleUserIds);
            var total = records.stream().map(r -> r.getFinalSalary() == null ? java.math.BigDecimal.ZERO : r.getFinalSalary()).reduce(java.math.BigDecimal.ZERO, java.math.BigDecimal::add);
            String state = jdbc.queryForObject("""
                    SELECT r.state FROM payroll_revisions r
                    JOIN payroll_runs run ON run.id = r.run_id
                    JOIN timesheet_periods t ON t.id = run.timesheet_period_id
                    WHERE t.`year` = ? AND t.`month` = ? AND run.run_type = 'REGULAR'
                      AND r.state IN ('APPROVED', 'PAID')
                    ORDER BY r.revision_number DESC LIMIT 1
                    """, String.class, year, month);
            return com.attendance.module.payroll.dto.PayrollPeriodResponseDTO.builder()
                    .month(month).year(year).status(state)
                    .totalEmployees(records.size()).totalFund(total).totalPenalty(0L)
                    .records(records).build();
        }
        var periodOpt = payrollPeriodRepository.findByMonthAndYear(month, year);
        if (periodOpt.isPresent() && com.attendance.enums.PayrollPeriodStatus.LOCKED.matches(periodOpt.get().getStatus())) {
            var period = periodOpt.get();
            var snapshots = payrollSnapshotRepository.findByPeriodIdAndUserIdIn(period.getId(), visibleUserIds);
            var dtos = snapshots.stream().map(s -> com.attendance.module.payroll.dto.PayrollResponseDTO.builder()
                    .userId(s.getUser().getId())
                    .employeeCode(s.getEmployeeCode())
                    .fullName(s.getFullName())
                    .department(s.getDepartment())
                    .baseSalary(s.getBaseSalary())
                    .insuranceSalary(s.getInsuranceSalary())
                    .responsibilityAllowance(s.getResponsibilityAllowance())
                    .otherAllowance(s.getOtherAllowance())
                    .totalIncome(s.getTotalIncome())
                    .standardDays(s.getStandardDays())
                    .paidDays(s.getPaidDays())
                    .sundayWorkDays(0)
                    .sundaySalary(s.getSundaySalary())
                    .lateDays(s.getLateDays())
                    .earlyLeaveDays(s.getEarlyLeaveDays())
                    .absentDays(s.getAbsentDays())
                    .totalOtHours(s.getTotalOtHours())
                    .otSalary(s.getOtSalary())
                    .dailyRate(s.getDailyRate())
                    .penaltyAmount(s.getPenaltyAmount())
                    .advanceAmount(s.getAdvanceAmount())
                    .insuranceDeduction(s.getInsuranceDeduction())
                    .actualSalary(s.getActualSalary())
                    .finalSalary(s.getFinalSalary())
                    .build()).toList();
            return com.attendance.module.payroll.dto.PayrollPeriodResponseDTO.builder()
                    .id(period.getId())
                    .month(month)
                    .year(year)
                    .status(period.getStatus().value())
                    .totalEmployees(period.getTotalEmployees())
                    .totalFund(period.getTotalFund())
                    .totalPenalty(period.getTotalPenalty())
                    .lockedByName(period.getLockedByName())
                    .lockedAt(period.getLockedAt())
                    .records(dtos)
                    .build();
        }
        throw new com.attendance.exception.AppException(com.attendance.enums.ErrorCode.VALIDATION_FAILED,
                "Kỳ lương lịch sử chưa có snapshot đã khóa; không thể tái tính từ chính sách hiện hành");
    }

    @org.springframework.transaction.annotation.Transactional
    public com.attendance.module.payroll.dto.PayrollPeriodResponseDTO lockPayrollPeriod(int month, int year, Long tenantId, com.attendance.module.auth.model.User lockedBy) {
        if (usesRevisionPayroll(month, year)) {
            throw new com.attendance.exception.AppException(com.attendance.enums.ErrorCode.VALIDATION_FAILED,
                    "Kỳ lương mới phải được thẩm tra, phê duyệt và ký khóa qua workflow payroll revision");
        }
        var periodOpt = payrollPeriodRepository.findByMonthAndYear(month, year);
        if (periodOpt.isPresent() && com.attendance.enums.PayrollPeriodStatus.LOCKED.matches(periodOpt.get().getStatus())) {
            throw new com.attendance.exception.AppException(com.attendance.enums.ErrorCode.INVALID_REQUEST, "Kỳ lương này đã được khóa sổ từ trước!");
        }
        if (!usesRevisionPayroll(month, year)) {
            throw new com.attendance.exception.AppException(com.attendance.enums.ErrorCode.VALIDATION_FAILED,
                    "Không thể khóa kỳ lịch sử chưa có snapshot; cần đối chiếu dữ liệu gốc ngoài hệ thống");
        }
        // 1. Tính toán bảng lương toàn bộ nhân viên thuộc tenant
        var allTenantUserIds = userRepository.findAll().stream().map(com.attendance.module.auth.model.User::getId).toList();
        var records = generateMonthlyPayroll(month, year, tenantId, allTenantUserIds);
        long totalFund = records.stream().mapToLong(r -> r.getFinalSalary() != null ? r.getFinalSalary().longValueExact() : 0L).sum();
        long totalPenalty = records.stream().mapToLong(r -> r.getPenaltyAmount() != null ? r.getPenaltyAmount().longValueExact() : 0L).sum();

        com.attendance.module.payroll.model.PayrollPeriod period = periodOpt.orElseGet(() -> com.attendance.module.payroll.model.PayrollPeriod.builder()
                .month(month)
                .year(year)
                .build());
        period.setStatus(com.attendance.enums.PayrollPeriodStatus.LOCKED);
        period.setTotalEmployees(records.size());
        period.setTotalFund(totalFund);
        period.setTotalPenalty(totalPenalty);
        period.setLockedByUserId(lockedBy.getId());
        period.setLockedByName(lockedBy.getFullName());
        period.setLockedAt(java.time.LocalDateTime.now());
        var savedPeriod = payrollPeriodRepository.save(period);

        // 2. Chụp ảnh bất biến (Snapshots) cho từng nhân viên
        for (var r : records) {
            var u = userRepository.findById(r.getUserId()).orElse(null);
            if (u != null) {
                var snapshot = com.attendance.module.payroll.model.PayrollSnapshot.builder()
                        .period(savedPeriod)
                        .user(u)
                        .employeeCode(r.getEmployeeCode() != null ? r.getEmployeeCode() : "")
                        .fullName(r.getFullName())
                        .department(r.getDepartment())
                        .baseSalary((r.getBaseSalary() == null ? null : r.getBaseSalary().longValueExact()))
                        .insuranceSalary(r.getInsuranceSalary() != null ? (r.getInsuranceSalary() == null ? null : r.getInsuranceSalary().longValueExact()) : 0L)
                        .responsibilityAllowance(r.getResponsibilityAllowance() != null ? (r.getResponsibilityAllowance() == null ? null : r.getResponsibilityAllowance().longValueExact()) : 0L)
                        .otherAllowance(r.getOtherAllowance() != null ? (r.getOtherAllowance() == null ? null : r.getOtherAllowance().longValueExact()) : 0L)
                        .sundaySalary(r.getSundaySalary() != null ? (r.getSundaySalary() == null ? null : r.getSundaySalary().longValueExact()) : 0L)
                        .totalIncome(r.getTotalIncome() != null ? (r.getTotalIncome() == null ? null : r.getTotalIncome().longValueExact()) : 0L)
                        .advanceAmount(r.getAdvanceAmount() != null ? (r.getAdvanceAmount() == null ? null : r.getAdvanceAmount().longValueExact()) : 0L)
                        .insuranceDeduction(r.getInsuranceDeduction() != null ? (r.getInsuranceDeduction() == null ? null : r.getInsuranceDeduction().longValueExact()) : 0L)
                        .standardDays(r.getStandardDays())
                        .paidDays(r.getPaidDays())
                        .lateDays(r.getLateDays())
                        .earlyLeaveDays(r.getEarlyLeaveDays())
                        .absentDays(r.getAbsentDays())
                        .totalOtHours(r.getTotalOtHours())
                        .otSalary((r.getOtSalary() == null ? null : r.getOtSalary().longValueExact()))
                        .dailyRate((r.getDailyRate() == null ? null : r.getDailyRate().longValueExact()))
                        .penaltyAmount((r.getPenaltyAmount() == null ? null : r.getPenaltyAmount().longValueExact()))
                        .actualSalary((r.getActualSalary() == null ? null : r.getActualSalary().longValueExact()))
                        .finalSalary(r.getFinalSalary() == null ? null : r.getFinalSalary().longValueExact())
                        .build();
                payrollSnapshotRepository.save(snapshot);
            }
        }

        return com.attendance.module.payroll.dto.PayrollPeriodResponseDTO.builder()
                .id(savedPeriod.getId())
                .month(month)
                .year(year)
                .status(com.attendance.enums.PayrollPeriodStatus.LOCKED.value())
                .totalEmployees(savedPeriod.getTotalEmployees())
                .totalFund(savedPeriod.getTotalFund())
                .totalPenalty(savedPeriod.getTotalPenalty())
                .lockedByName(savedPeriod.getLockedByName())
                .lockedAt(savedPeriod.getLockedAt())
                .records(records)
                .build();
    }

    private boolean usesRevisionPayroll(int month, int year) {
        Date cutover = jdbc.queryForObject(
                "SELECT first_revision_period FROM payroll_revision_cutover WHERE id = 1", Date.class);
        return cutover != null && !LocalDate.of(year, month, 1).isBefore(cutover.toLocalDate());
    }

    private List<PayrollResponseDTO> revisionPayroll(int month, int year, Collection<Long> visibleUserIds) {
        List<Long> revisionIds = jdbc.queryForList("""
                SELECT r.id FROM payroll_revisions r
                JOIN payroll_runs run ON run.id = r.run_id
                JOIN timesheet_periods t ON t.id = run.timesheet_period_id
                WHERE t.`year` = ? AND t.`month` = ? AND run.run_type = 'REGULAR'
                  AND r.state IN ('APPROVED', 'PAID')
                ORDER BY r.revision_number DESC LIMIT 1
                """, Long.class, year, month);
        if (revisionIds.isEmpty()) {
            throw new com.attendance.exception.AppException(com.attendance.enums.ErrorCode.VALIDATION_FAILED,
                    "Kỳ này chưa có bảng lương được phê duyệt từ bảng công đã khóa");
        }
        if (visibleUserIds != null && visibleUserIds.isEmpty()) return List.of();
        String scopeSql = visibleUserIds == null ? "" : " AND l.user_id IN ("
                + String.join(",", java.util.Collections.nCopies(visibleUserIds.size(), "?")) + ")";
        List<Object> queryArgs = new ArrayList<>();
        queryArgs.add(revisionIds.get(0));
        if (visibleUserIds != null) queryArgs.addAll(visibleUserIds);
        return jdbc.query("""
                SELECT l.user_id, u.employee_code, u.full_name, u.department,
                       l.base_salary, l.allowance, l.insurance_basis, l.ot_salary,
                       l.deductions, l.employee_insurance, l.net_salary, l.advance_amount,
                       (SELECT COALESCE(SUM(s.paid_fraction), 0) FROM payroll_line_segments s
                         WHERE s.payroll_line_id = l.id) AS paid_days,
                       (SELECT MAX(tl.nominal_workdays) FROM timesheet_lines tl
                         JOIN payroll_runs run2 ON run2.timesheet_period_id = tl.period_id
                         JOIN payroll_revisions r2 ON r2.run_id = run2.id
                         WHERE r2.id = l.payroll_revision_id AND tl.user_id = l.user_id) AS nominal_days
                FROM payroll_lines l JOIN users u ON u.id = l.user_id
                WHERE l.payroll_revision_id = ?
                """ + scopeSql + " ORDER BY u.full_name", (rs, row) -> {
                    Long userId = rs.getLong(1);
                    var base = rs.getBigDecimal(5);
                    var allowance = rs.getBigDecimal(6);
                    var ot = rs.getBigDecimal(8);
                    return PayrollResponseDTO.builder()
                            .userId(userId).employeeCode(rs.getString(2)).fullName(rs.getString(3))
                            .department(rs.getString(4)).baseSalary(base)
                            .responsibilityAllowance(allowance).otherAllowance(0L)
                            .insuranceSalary(rs.getBigDecimal(7))
                            .totalIncome(base.add(allowance)).standardDays(rs.getInt(14))
                            .paidDays(rs.getDouble(13)).sundaySalary(0L).otSalary(ot)
                            .totalOtHours(0).penaltyAmount(0L).advanceAmount(rs.getBigDecimal(12))
                            .insuranceDeduction(rs.getBigDecimal(10))
                            .actualSalary(base.add(allowance).add(ot))
                            .finalSalary(rs.getBigDecimal(11)).build();
                }, queryArgs.toArray());
    }
}

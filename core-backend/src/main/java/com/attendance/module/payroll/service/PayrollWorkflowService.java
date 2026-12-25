package com.attendance.module.payroll.service;

import com.attendance.enums.PayrollRevisionState;
import com.attendance.enums.PayrollRunStatus;
import com.attendance.enums.TimesheetPeriodStatus;

import com.attendance.module.auth.model.Branch;
import com.attendance.module.attendance.model.TimesheetDailyLine;
import com.attendance.module.attendance.model.TimesheetLine;
import com.attendance.module.attendance.model.TimesheetPeriod;
import com.attendance.module.auth.model.User;
import com.attendance.module.payroll.model.ContractSalaryVersion;
import com.attendance.module.payroll.model.PayrollLine;
import com.attendance.module.payroll.model.PayrollRevision;
import com.attendance.module.payroll.model.PayrollRun;
import com.attendance.module.payroll.model.SalaryAdvance;
import com.attendance.module.payroll.repository.ContractSalaryVersionRepository;
import com.attendance.module.payroll.repository.PayrollLineRepository;
import com.attendance.module.payroll.repository.PayrollRevisionRepository;
import com.attendance.module.payroll.repository.PayrollRunRepository;
import com.attendance.module.payroll.repository.SalaryAdvanceRepository;
import com.attendance.module.attendance.repository.TimesheetDailyLineRepository;
import com.attendance.module.attendance.repository.TimesheetLineRepository;
import com.attendance.module.attendance.repository.TimesheetPeriodRepository;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.system.service.AuditLogService;

import com.attendance.exception.AppException;
import com.attendance.enums.ErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.time.LocalDate;
import java.util.*;

@Service
@RequiredArgsConstructor
public class PayrollWorkflowService {

    private final PayrollRunRepository payrollRunRepository;
    private final PayrollRevisionRepository payrollRevisionRepository;
    private final PayrollLineRepository payrollLineRepository;
    private final TimesheetPeriodRepository timesheetPeriodRepository;
    private final TimesheetLineRepository timesheetLineRepository;
    private final TimesheetDailyLineRepository dailyLineRepository;
    private final ContractSalaryVersionRepository contractSalaryVersionRepository;
    private final UserRepository userRepository;
    private final SalaryAdvanceRepository salaryAdvanceRepository;
    private final AuditLogService auditLogService;
    private final CompensationPolicyService compensationPolicyService;
    private final CompensationAdministrationService compensationAdmin;
    private final org.springframework.jdbc.core.JdbcTemplate jdbc;

    @Transactional
    public PayrollRevision calculatePayroll(Long tenantId, Long timesheetPeriodId, String runType, User maker) {
        jdbc.queryForObject("SELECT id FROM compensation_policy_locks WHERE id = 1 FOR UPDATE", Long.class);
        TimesheetPeriod tsPeriod = timesheetPeriodRepository.findById(timesheetPeriodId)
                .orElseThrow(() -> new AppException(ErrorCode.REQ_NOT_FOUND, "Không tìm thấy kỳ bảng công"));

        if (!com.attendance.enums.TimesheetPeriodStatus.LOCKED.matches(tsPeriod.getStatus())) {
            throw new AppException(ErrorCode.VAL_INVALID_INPUT,
                    "Bảng công kỳ này chưa được khóa! Cần hoàn tất khóa công trước khi tính lương.");
        }

        String effectiveRunType = (runType != null && !runType.isBlank()) ? runType : "REGULAR";
        if (!"REGULAR".equals(effectiveRunType)) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Chỉ hỗ trợ kỳ lương chính; kỳ điều chỉnh cần quy trình đối trừ riêng để tránh chi trùng");
        }

        PayrollRun run = payrollRunRepository
                .findByTimesheetPeriodIdAndRunTypeAndRunNo(timesheetPeriodId, effectiveRunType, 1)
                .orElseGet(() -> {
                    PayrollRun newRun = PayrollRun.builder()
                            .timesheetPeriodId(timesheetPeriodId)
                            .runType(effectiveRunType)
                            .runNo(1)
                            .status(com.attendance.enums.PayrollRunStatus.OPEN)
                            .build();
                    return payrollRunRepository.save(newRun);
                });

        List<PayrollRevision> existingRevs = payrollRevisionRepository
                .findByRunIdOrderByRevisionNumberDesc(run.getId());
        int nextRevNo = existingRevs.isEmpty() ? 1 : existingRevs.get(0).getRevisionNumber() + 1;

        PayrollRevision revision = PayrollRevision.builder()
                .runId(run.getId())
                .revisionNumber(nextRevNo)
                .timesheetRevisionNumber(tsPeriod.getCurrentRevision())
                .state(com.attendance.enums.PayrollRevisionState.CALCULATED)
                .makerId(maker != null ? maker.getId() : null)
                .build();
        revision = payrollRevisionRepository.save(revision);

        // Đọc dữ liệu từ TimesheetLines của kỳ công đã khóa
        List<TimesheetLine> tsLines = timesheetLineRepository
                .findByPeriodIdAndRevisionNumber(timesheetPeriodId, tsPeriod.getCurrentRevision());
        List<TimesheetDailyLine> dailyLines = dailyLineRepository
                .findByPeriodIdAndRevisionNumber(timesheetPeriodId, tsPeriod.getCurrentRevision());
        Map<Long, List<TimesheetDailyLine>> dailyByUser = new HashMap<>();
        for (TimesheetDailyLine daily : dailyLines) {
            dailyByUser.computeIfAbsent(daily.getUserId(), ignored -> new ArrayList<>()).add(daily);
        }
        LocalDate periodStart = tsPeriod.getStartDate() != null
                ? tsPeriod.getStartDate()
                : LocalDate.of(tsPeriod.getYear(), tsPeriod.getMonth(), 1);
        LocalDate periodEnd = tsPeriod.getEndDate() != null
                ? tsPeriod.getEndDate()
                : periodStart.withDayOfMonth(periodStart.lengthOfMonth());
        java.sql.Date cutoverDate = jdbc.queryForObject(
                "SELECT first_revision_period FROM payroll_revision_cutover WHERE id = 1",
                java.sql.Date.class);
        if (cutoverDate == null || periodStart.isBefore(cutoverDate.toLocalDate())) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Kỳ này trước mốc bắt đầu bảng lương revision; thiếu lịch sử chức danh đáng tin");
        }

        BigDecimal totalNet = BigDecimal.ZERO;
        Map<Long, BigDecimal> disbursedAdvances = new HashMap<>();
        for (Object[] row : salaryAdvanceRepository.sumDisbursedAmountGroupByUser(tsPeriod.getMonth(), tsPeriod.getYear())) {
            disbursedAdvances.put((Long) row[0], BigDecimal.valueOf(((Number) row[1]).longValue()));
        }

        for (TimesheetLine line : tsLines) {
            User employee = userRepository.findById(line.getUserId())
                    .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));
            List<TimesheetDailyLine> days = dailyByUser.getOrDefault(line.getUserId(), List.of());
            if (days.isEmpty()) {
                throw new AppException(ErrorCode.VALIDATION_FAILED, "Thiếu bảng công chi tiết theo ngày");
            }
            if (line.getNominalWorkdays() == null || line.getNominalWorkdays() <= 0) {
                throw new AppException(ErrorCode.VALIDATION_FAILED, "Kỳ lương không có ngày công chuẩn");
            }
            BigDecimal baseSalary = BigDecimal.ZERO;
            BigDecimal allowance = BigDecimal.ZERO;
            BigDecimal calculatedOtSalary = BigDecimal.ZERO;
            days.sort(java.util.Comparator.comparing(TimesheetDailyLine::getWorkDate));
            List<Segment> segments = new ArrayList<>();
            List<OvertimeSegment> overtimeSegments = new ArrayList<>();
            BigDecimal recordedStandardHours = days.stream().map(TimesheetDailyLine::getStandardHours)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            long scheduledWorkdays = days.stream().filter(day -> day.getStandardHours().signum() > 0).count();
            BigDecimal normalPeriodHours = scheduledWorkdays == 0 ? BigDecimal.ZERO
                    : recordedStandardHours.multiply(BigDecimal.valueOf(line.getNominalWorkdays()))
                    .divide(BigDecimal.valueOf(scheduledWorkdays), 4, RoundingMode.HALF_UP);
            for (TimesheetDailyLine day : days) {
                if (day.getPaidHours().signum() <= 0) continue;
                if (day.getStandardHours().signum() <= 0) {
                    throw new AppException(ErrorCode.VALIDATION_FAILED, "Ngày hưởng lương không có số giờ chuẩn");
                }
                CompensationPolicyService.Compensation dailyPolicy = compensationPolicyService.resolveAt(employee, day.getWorkDate());
                BigDecimal paidFraction = day.getPaidHours().divide(day.getStandardHours(), 8, RoundingMode.HALF_UP)
                        .min(BigDecimal.ONE);
                BigDecimal dayBase = dailyPolicy.baseSalary().multiply(paidFraction)
                        .divide(BigDecimal.valueOf(line.getNominalWorkdays()), 2, RoundingMode.HALF_UP);
                BigDecimal dayAllowance = dailyPolicy.allowance().multiply(paidFraction)
                        .divide(BigDecimal.valueOf(line.getNominalWorkdays()), 2, RoundingMode.HALF_UP);
                baseSalary = baseSalary.add(dayBase);
                allowance = allowance.add(dayAllowance);
                segments.add(new Segment(day.getWorkDate(), dailyPolicy, dayBase, dayAllowance, paidFraction));
            }
            List<OvertimeSource> overtimeSources = jdbc.query("""
                    SELECT id, work_date, source_anchor_date, segment_start_at, segment_end_at,
                           overtime_minutes, day_type, time_band, policy_id
                    FROM timesheet_overtime_segments
                    WHERE period_id = ? AND revision_number = ? AND user_id = ?
                    ORDER BY segment_start_at, id
                    """, (rs, row) -> new OvertimeSource(rs.getLong("id"),
                    rs.getDate("work_date").toLocalDate(), rs.getDate("source_anchor_date").toLocalDate(),
                    rs.getTimestamp("segment_start_at").toLocalDateTime(),
                    rs.getTimestamp("segment_end_at").toLocalDateTime(), rs.getInt("overtime_minutes"),
                    rs.getString("day_type"), rs.getString("time_band"), rs.getLong("policy_id")),
                    timesheetPeriodId, tsPeriod.getCurrentRevision(), employee.getId());
            Map<LocalDate, Integer> overtimeMinutesByDate = new HashMap<>();
            Set<LocalDate> capturedDates = new HashSet<>();
            for (TimesheetDailyLine day : days) capturedDates.add(day.getWorkDate());
            for (OvertimeSource source : overtimeSources) {
                overtimeMinutesByDate.merge(source.workDate(), source.minutes(), Integer::sum);
                boolean nightClock = source.startAt().toLocalTime().isBefore(java.time.LocalTime.of(6, 0))
                        || !source.startAt().toLocalTime().isBefore(java.time.LocalTime.of(22, 0));
                if (source.minutes() <= 0 || !capturedDates.contains(source.workDate())
                        || !source.workDate().equals(source.startAt().toLocalDate())
                        || !(nightClock ? "NIGHT" : "DAY").equals(source.timeBand())
                        || java.time.Duration.between(source.startAt(), source.endAt()).toMinutes() != source.minutes()
                        || normalPeriodHours.signum() <= 0) {
                    throw new AppException(ErrorCode.VALIDATION_FAILED,
                            "Phân đoạn tăng ca hoặc giờ công chuẩn không hợp lệ ngày " + source.workDate());
                }
                OvertimeRate rate = jdbc.queryForObject("""
                        SELECT day_type, time_band, multiplier, effective_from, effective_to
                        FROM overtime_rate_policies WHERE id = ?
                        """, (rs, row) -> new OvertimeRate(rs.getString("day_type"),
                        rs.getString("time_band"), rs.getBigDecimal("multiplier"),
                        rs.getDate("effective_from").toLocalDate(),
                        rs.getDate("effective_to") == null ? null : rs.getDate("effective_to").toLocalDate()),
                        source.policyId());
                if (rate == null || !rate.dayType().equals(source.dayType())
                        || !rate.timeBand().equals(source.timeBand())
                        || source.workDate().isBefore(rate.from())
                        || rate.to() != null && source.workDate().isAfter(rate.to())) {
                    throw new AppException(ErrorCode.VALIDATION_FAILED,
                            "Chính sách tăng ca không khớp phân đoạn ngày " + source.workDate());
                }
                CompensationPolicyService.Compensation otCompensation = compensationPolicyService.resolveAt(
                        employee, source.workDate());
                BigDecimal monthlyWage = otCompensation.baseSalary().add(otCompensation.allowance());
                if (monthlyWage.signum() <= 0) throw new AppException(ErrorCode.VALIDATION_FAILED,
                        "Thiếu tiền lương làm căn cứ tăng ca ngày " + source.workDate());
                BigDecimal hourlyWage = monthlyWage.divide(normalPeriodHours, 4, RoundingMode.HALF_UP);
                BigDecimal earned = BigDecimal.valueOf(source.minutes()).divide(BigDecimal.valueOf(60), 8,
                        RoundingMode.HALF_UP).multiply(hourlyWage).multiply(rate.multiplier())
                        .setScale(2, RoundingMode.HALF_UP);
                calculatedOtSalary = calculatedOtSalary.add(earned);
                overtimeSegments.add(new OvertimeSegment(source, rate, otCompensation, hourlyWage, earned));
            }
            for (TimesheetDailyLine day : days) {
                BigDecimal captured = BigDecimal.valueOf(overtimeMinutesByDate.getOrDefault(day.getWorkDate(), 0))
                        .divide(BigDecimal.valueOf(60), 2, RoundingMode.HALF_UP);
                if (day.getOvertimeHours() == null || day.getOvertimeHours().compareTo(captured) != 0) {
                    throw new AppException(ErrorCode.VALIDATION_FAILED,
                            "Phân đoạn tăng ca không khớp bảng công ngày " + day.getWorkDate());
                }
            }
            LocalDate lastCoveredDate = days.stream().map(TimesheetDailyLine::getWorkDate)
                    .max(LocalDate::compareTo).orElse(periodEnd);
            CompensationPolicyService.Compensation compensation = compensationPolicyService.resolveAt(employee, lastCoveredDate);
            boolean insuranceSourceChanged = false;
            for (TimesheetDailyLine day : days) {
                CompensationPolicyService.Compensation candidate = compensationPolicyService.resolveAt(employee, day.getWorkDate());
                if (!sameInsuranceSource(candidate, compensation)) {
                    insuranceSourceChanged = true;
                    break;
                }
            }
            List<CompensationAdministrationService.InsuranceDeclarationView> declarations =
                    compensationAdmin.insuranceDeclarations(employee.getId(), tsPeriod.getYear(), tsPeriod.getMonth());
            if (insuranceSourceChanged && declarations.isEmpty()) {
                throw new AppException(ErrorCode.VALIDATION_FAILED,
                        "Căn cứ bảo hiểm thay đổi trong kỳ; cần hồ sơ kê khai bảo hiểm tháng được xác nhận");
            }
            CompensationAdministrationService.InsuranceDeclarationView declaration =
                    declarations.isEmpty() ? null : declarations.get(0);
            long paidWorkdays = days.stream()
                    .filter(d -> d.getStandardHours().signum() > 0 && d.getPaidHours().signum() > 0)
                    .count();
            long noSalaryWorkdays = line.getNominalWorkdays() - paidWorkdays;
            if (noSalaryWorkdays < 0) {
                throw new AppException(ErrorCode.VALIDATION_FAILED,
                        "Số ngày hưởng lương vượt số ngày công chuẩn của kỳ");
            }
            BigDecimal insuranceBasis = declaration == null ? compensation.insuranceBasis() : declaration.insuranceBasis();
            BigDecimal employeeInsurance = noSalaryWorkdays >= 14 ? BigDecimal.ZERO
                    : declaration == null ? compensation.employeeInsurance() : declaration.employeeInsurance();
            BigDecimal employerInsurance = noSalaryWorkdays >= 14 ? BigDecimal.ZERO
                    : declaration == null ? compensation.employerInsurance() : declaration.employerInsurance();

            // Allocate whole VND before persisting, hashing or approving the revision.
            var roundedBase = VndRounding.allocate(segments.stream().map(Segment::base).toList());
            var roundedAllowance = VndRounding.allocate(segments.stream().map(Segment::allowance).toList());
            for (int i = 0; i < segments.size(); i++) {
                var s = segments.get(i);
                segments.set(i, new Segment(s.date(), s.policy(), roundedBase.get(i), roundedAllowance.get(i), s.paidFraction()));
            }
            var roundedOt = VndRounding.allocate(overtimeSegments.stream().map(OvertimeSegment::earned).toList());
            for (int i = 0; i < overtimeSegments.size(); i++) {
                var s = overtimeSegments.get(i);
                overtimeSegments.set(i, new OvertimeSegment(s.source(), s.rate(), s.compensation(), s.hourlyWage(), roundedOt.get(i)));
            }
            baseSalary = VndRounding.amount(baseSalary);
            allowance = VndRounding.amount(allowance);
            employeeInsurance = VndRounding.amount(employeeInsurance);
            employerInsurance = VndRounding.amount(employerInsurance);
            BigDecimal otSalary = VndRounding.amount(calculatedOtSalary);
            BigDecimal capturedOtHours = days.stream().map(TimesheetDailyLine::getOvertimeHours)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            if (line.getOtHours() == null || line.getOtHours().compareTo(capturedOtHours) != 0) {
                throw new AppException(ErrorCode.VALIDATION_FAILED,
                        "Tổng giờ tăng ca không khớp bảng công chi tiết");
            }
            // Automatic monetary fines for lateness are not a payroll policy.
            BigDecimal deductions = BigDecimal.ZERO;
            BigDecimal advanceAmount = disbursedAdvances.getOrDefault(line.getUserId(), BigDecimal.ZERO);

            BigDecimal netSalary = baseSalary.add(allowance).add(otSalary)
                    .subtract(deductions).subtract(employeeInsurance).subtract(advanceAmount);
            if (netSalary.compareTo(BigDecimal.ZERO) < 0) {
                throw new AppException(ErrorCode.VALIDATION_FAILED,
                        "Lương thực nhận âm sau bảo hiểm và tạm ứng đã chi; cần xử lý nghĩa vụ còn thiếu trước khi duyệt bảng lương");
            }

            totalNet = totalNet.add(netSalary);

            PayrollLine pLine = PayrollLine.builder()
                    .payrollRevisionId(revision.getId())
                    .userId(line.getUserId())
                    .baseSalary(baseSalary)
                    .allowance(allowance)
                    .otSalary(otSalary)
                    .deductions(deductions)
                    .advanceAmount(advanceAmount)
                    .salaryVersionId(declaration == null ? compensation.salaryVersionId() : declaration.salaryVersionId())
                    .allowanceRuleId(declaration == null ? compensation.allowanceRuleId() : declaration.allowanceRuleId())
                    .insuranceRuleId(declaration == null ? compensation.insuranceRuleId() : declaration.insuranceRuleId())
                    .branchWageRuleId(declaration == null ? compensation.branchWageRuleId() : declaration.branchWageRuleId())
                    .insuranceEnrollmentId(declaration == null ? compensation.insuranceEnrollmentId() : declaration.insuranceEnrollmentId())
                    .insuranceDeclarationId(declaration == null ? null : declaration.id())
                    .assignmentVersionId(declaration == null ? compensation.assignmentVersionId() : declaration.assignmentVersionId())
                    .insuranceBasis(insuranceBasis)
                    .employeeInsurance(employeeInsurance)
                    .employerInsurance(employerInsurance)
                    .netSalary(netSalary)
                    .policyInputSha256(policyInputHash(employee, days, declaration, periodStart, periodEnd))
                    .currency("VND")
                    .build();
            pLine = payrollLineRepository.save(pLine);
            for (Segment segment : segments) {
                CompensationPolicyService.Compensation source = segment.policy();
                jdbc.update("""
                        INSERT INTO payroll_line_segments
                          (payroll_line_id, work_date, paid_fraction, earned_base_salary,
                           earned_allowance, salary_version_id, allowance_rule_id, assignment_version_id)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                        """, pLine.getId(), segment.date(), segment.paidFraction(), segment.base(),
                        segment.allowance(), source.salaryVersionId(), source.allowanceRuleId(),
                        source.assignmentVersionId());
            }
            for (OvertimeSegment segment : overtimeSegments) {
                OvertimeSource source = segment.source();
                jdbc.update("""
                        INSERT INTO payroll_overtime_segments
                          (payroll_line_id, work_date, overtime_hours, day_type, policy_id,
                           multiplier, hourly_wage, earned_amount, salary_version_id,
                           source_segment_id, source_anchor_date, segment_start_at, segment_end_at,
                           overtime_minutes, time_band)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                        """, pLine.getId(), source.workDate(), BigDecimal.valueOf(source.minutes())
                                .divide(BigDecimal.valueOf(60), 2, RoundingMode.HALF_UP),
                        segment.rate().dayType(), source.policyId(), segment.rate().multiplier(),
                        segment.hourlyWage(), segment.earned(), segment.compensation().salaryVersionId(),
                        source.id(), source.anchorDate(), source.startAt(), source.endAt(),
                        source.minutes(), source.timeBand());
            }
        }

        revision.setContentHash(generatePayrollHash(tenantId, revision.getId(), totalNet));
        payrollRevisionRepository.save(revision);

        auditLogService.record("CALCULATE_PAYROLL", "PayrollRevision", revision.getId(), maker,
                "DRAFT", "CALCULATED with total net: " + totalNet);

        return revision;
    }

    private record Segment(LocalDate date, CompensationPolicyService.Compensation policy,
            BigDecimal base, BigDecimal allowance, BigDecimal paidFraction) {}

    private record OvertimeRate(String dayType, String timeBand, BigDecimal multiplier,
                                LocalDate from, LocalDate to) { }

    private record OvertimeSource(Long id, LocalDate workDate, LocalDate anchorDate,
                                  LocalDateTime startAt, LocalDateTime endAt, int minutes,
                                  String dayType, String timeBand, Long policyId) { }

    private record OvertimeSegment(OvertimeSource source, OvertimeRate rate,
                                   CompensationPolicyService.Compensation compensation,
                                   BigDecimal hourlyWage, BigDecimal earned) { }

    private String policyInputHash(User employee, List<TimesheetDailyLine> days,
            CompensationAdministrationService.InsuranceDeclarationView declaration,
            LocalDate periodStart, LocalDate periodEnd) {
        StringBuilder source = new StringBuilder();
        days.stream().map(TimesheetDailyLine::getWorkDate).distinct().sorted().forEach(date ->
                source.append(date).append('|').append(compensationPolicyService.resolveAt(employee, date)).append(';'));
        source.append("declaration|").append(declaration).append(';');
        List<String> overtimeRates = jdbc.query("""
                SELECT id, day_type, time_band, multiplier, effective_from, effective_to
                FROM overtime_rate_policies
                WHERE effective_from <= ? AND (effective_to IS NULL OR effective_to >= ?)
                ORDER BY id
                """, (rs, n) -> String.join("|", Long.toString(rs.getLong("id")),
                rs.getString("day_type"), rs.getString("time_band"),
                rs.getBigDecimal("multiplier").toPlainString(), rs.getString("effective_from"),
                Objects.toString(rs.getString("effective_to"), "")), periodEnd, periodStart);
        overtimeRates.forEach(rate -> source.append("ot|").append(rate).append(';'));
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(source.toString().getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private boolean sameInsuranceSource(CompensationPolicyService.Compensation left,
            CompensationPolicyService.Compensation right) {
        return left.salaryVersionId().equals(right.salaryVersionId())
                && left.allowanceRuleId().equals(right.allowanceRuleId())
                && left.assignmentVersionId().equals(right.assignmentVersionId())
                && left.insuranceRuleId().equals(right.insuranceRuleId())
                && left.branchWageRuleId().equals(right.branchWageRuleId())
                && left.insuranceEnrollmentId().equals(right.insuranceEnrollmentId());
    }

    @Transactional
    public PayrollRevision verifyPayroll(Long tenantId, Long revisionId, User checker) {
        PayrollRevision revision = payrollRevisionRepository.findByIdForUpdate(revisionId)
                .orElseThrow(() -> new AppException(ErrorCode.REQ_NOT_FOUND, "Không tìm thấy bản sửa đổi bảng lương"));

        if (!com.attendance.enums.PayrollRevisionState.CALCULATED.matches(revision.getState())) {
            throw new AppException(ErrorCode.VAL_INVALID_INPUT,
                    "Chỉ có thể thẩm tra bảng lương đang ở trạng thái ĐÃ TÍNH TOÁN (CALCULATED)!");
        }

        // Ràng buộc Segregation of Duties: Maker không được tự làm Checker!
        if (checker != null && revision.getMakerId() != null && checker.getId().equals(revision.getMakerId())) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN,
                    "Quy tắc SoD: Người lập bảng lương (Maker) không được tự thẩm tra (Checker) bản lương của mình!");
        }

        revision.setState(com.attendance.enums.PayrollRevisionState.VERIFIED);
        revision.setCheckerId(checker != null ? checker.getId() : null);
        revision.setVerifiedAt(LocalDateTime.now());
        revision = payrollRevisionRepository.save(revision);

        auditLogService.record("VERIFY_PAYROLL", "PayrollRevision", revision.getId(), checker,
                "CALCULATED", "VERIFIED");

        return revision;
    }

    @Transactional
    public PayrollRevision rejectByChecker(Long tenantId, Long revisionId, User checker, String reason) {
        PayrollRevision revision = payrollRevisionRepository.findByIdForUpdate(revisionId)
                .orElseThrow(() -> new AppException(ErrorCode.REQ_NOT_FOUND, "Không tìm thấy bản sửa đổi bảng lương"));

        if (!com.attendance.enums.PayrollRevisionState.CALCULATED.matches(revision.getState())) {
            throw new AppException(ErrorCode.VAL_INVALID_INPUT, "Chỉ có thể từ chối bảng lương đang ở trạng thái CALCULATED!");
        }

        if (checker != null && revision.getMakerId() != null && checker.getId().equals(revision.getMakerId())) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Quy tắc SoD: Maker không được tự từ chối bản lương của mình!");
        }

        revision.setState(com.attendance.enums.PayrollRevisionState.DRAFT);
        revision.setCheckerId(checker != null ? checker.getId() : null);
        revision.setRejectionReason(reason);
        revision = payrollRevisionRepository.save(revision);

        auditLogService.record("REJECT_PAYROLL_CHECKER", "PayrollRevision", revision.getId(), checker,
                "CALCULATED", "DRAFT: " + reason);

        return revision;
    }

    @Transactional
    public PayrollRevision confirmByHr(Long revisionId, User hr) {
        PayrollRevision revision = payrollRevisionRepository.findByIdForUpdate(revisionId)
                .orElseThrow(() -> new AppException(ErrorCode.REQ_NOT_FOUND, "Không tìm thấy bản sửa đổi bảng lương"));
        if (revision.getState() != com.attendance.enums.PayrollRevisionState.VERIFIED) {
            throw new AppException(ErrorCode.VAL_INVALID_INPUT,
                    "HR chỉ xác nhận bảng lương đã được thẩm tra");
        }
        if (hr == null || Objects.equals(hr.getId(), revision.getMakerId())
                || Objects.equals(hr.getId(), revision.getCheckerId())) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN,
                    "Người lập hoặc người thẩm tra không được tự xác nhận HR");
        }
        requireCurrentLockedRevision(revision);
        revision.setHrConfirmerId(hr.getId());
        revision.setHrConfirmedAt(LocalDateTime.now());
        revision.setHrConfirmedHash(currentRevisionHash(revision));
        revision.setState(com.attendance.enums.PayrollRevisionState.HR_CONFIRMED);
        payrollRevisionRepository.save(revision);
        auditLogService.record("HR_CONFIRM_PAYROLL", "PayrollRevision", revisionId, hr,
                "VERIFIED", "HR_CONFIRMED");
        return revision;
    }

    @Transactional
    public PayrollRevision rejectByHr(Long revisionId, User hr, String reason) {
        PayrollRevision revision = payrollRevisionRepository.findByIdForUpdate(revisionId)
                .orElseThrow(() -> new AppException(ErrorCode.REQ_NOT_FOUND, "Không tìm thấy bản sửa đổi bảng lương"));
        if (revision.getState() != com.attendance.enums.PayrollRevisionState.VERIFIED) {
            throw new AppException(ErrorCode.VAL_INVALID_INPUT,
                    "HR chỉ trả lại bảng lương đã được thẩm tra");
        }
        if (hr == null || Objects.equals(hr.getId(), revision.getMakerId())
                || Objects.equals(hr.getId(), revision.getCheckerId())) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN,
                    "Người lập hoặc người thẩm tra không được tự xử lý bước HR");
        }
        if (reason == null || reason.isBlank() || reason.length() > 500) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Cần nhập lý do trả lại bảng lương (tối đa 500 ký tự)");
        }
        revision.setRejectionReason(reason.trim());
        revision.setState(com.attendance.enums.PayrollRevisionState.INVALIDATED);
        payrollRevisionRepository.save(revision);
        auditLogService.record("HR_REJECT_PAYROLL", "PayrollRevision", revisionId, hr,
                "VERIFIED", "INVALIDATED: " + reason.trim());
        return revision;
    }

    @Transactional
    public PayrollRevision approvePayroll(Long tenantId, Long revisionId, User approver) {
        jdbc.queryForObject("SELECT id FROM compensation_policy_locks WHERE id = 1 FOR UPDATE", Integer.class);
        PayrollRevision revision = payrollRevisionRepository.findByIdForUpdate(revisionId)
                .orElseThrow(() -> new AppException(ErrorCode.REQ_NOT_FOUND, "Không tìm thấy bản sửa đổi bảng lương"));

        if (revision.getState() != com.attendance.enums.PayrollRevisionState.HR_CONFIRMED) {
            throw new AppException(ErrorCode.VAL_INVALID_INPUT,
                    "Chỉ có thể phê duyệt bảng lương đã được HR xác nhận");
        }
        requireCurrentLockedRevision(revision);
        if (revision.getHrConfirmedHash() == null
                || !revision.getHrConfirmedHash().equals(currentRevisionHash(revision))) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Nội dung bảng lương thay đổi sau khi HR xác nhận; cần tính và xác nhận lại");
        }

        if (approver == null || Objects.equals(approver.getId(), revision.getMakerId())
                || Objects.equals(approver.getId(), revision.getCheckerId())
                || Objects.equals(approver.getId(), revision.getHrConfirmerId())) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN,
                    "Người lập, thẩm tra hoặc HR xác nhận không được tự phê duyệt bảng lương");
        }
        PayrollRun approvingRun = payrollRunRepository.findById(revision.getRunId())
                .orElseThrow(() -> new AppException(ErrorCode.REQ_NOT_FOUND));
        TimesheetPeriod approvingPeriod = timesheetPeriodRepository.findById(approvingRun.getTimesheetPeriodId())
                .orElseThrow(() -> new AppException(ErrorCode.REQ_NOT_FOUND));
        Integer pendingAdvancePayments = jdbc.queryForObject("""
                SELECT COUNT(*) FROM salary_advances
                WHERE `month` = ? AND `year` = ? AND status = 'APPROVED'
                  AND disbursement_status IN ('PROCESSING', 'UNVERIFIED')
                """, Integer.class, approvingPeriod.getMonth(), approvingPeriod.getYear());
        if (pendingAdvancePayments != null && pendingAdvancePayments > 0) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Còn khoản tạm ứng đang chờ hoặc thiếu đối soát ngân hàng; chưa thể duyệt bảng lương");
        }
        Map<Long, BigDecimal> currentAdvances = new HashMap<>();
        for (Object[] row : salaryAdvanceRepository.sumDisbursedAmountGroupByUser(
                approvingPeriod.getMonth(), approvingPeriod.getYear())) {
            currentAdvances.put((Long) row[0], BigDecimal.valueOf(((Number) row[1]).longValue()));
        }
        Set<Long> payrollUserIds = new HashSet<>();
        for (PayrollLine payrollLine : payrollLineRepository.findByPayrollRevisionId(revisionId)) {
            payrollUserIds.add(payrollLine.getUserId());
            if (payrollLine.getAdvanceAmount().compareTo(
                    currentAdvances.getOrDefault(payrollLine.getUserId(), BigDecimal.ZERO)) != 0) {
                throw new AppException(ErrorCode.VALIDATION_FAILED,
                        "Tạm ứng đã chi thay đổi sau khi tính lương; cần tính lại revision trước khi duyệt");
            }
        }
        if (!payrollUserIds.containsAll(currentAdvances.keySet())) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Có tạm ứng đã chi cho nhân viên không có dòng lương; cần xử lý công nợ trước khi duyệt");
        }
        for (PayrollRun periodRun : payrollRunRepository.findByTimesheetPeriodIdOrderByCreatedAtDesc(
                approvingRun.getTimesheetPeriodId())) {
            for (PayrollRevision other : payrollRevisionRepository.findByRunIdOrderByRevisionNumberDesc(periodRun.getId())) {
                if (!other.getId().equals(revision.getId())
                        && (other.getState() == com.attendance.enums.PayrollRevisionState.APPROVED
                        || other.getState() == com.attendance.enums.PayrollRevisionState.PAID)) {
                    throw new AppException(ErrorCode.VALIDATION_FAILED,
                            "Kỳ này đã có một bản lương được duyệt; không thể duyệt thêm để tránh chi trùng");
                }
            }
        }

        revision.setState(com.attendance.enums.PayrollRevisionState.APPROVED);
        revision.setApproverId(approver != null ? approver.getId() : null);
        revision.setApprovedAt(LocalDateTime.now());
        revision = payrollRevisionRepository.save(revision);

        auditLogService.record("APPROVE_PAYROLL", "PayrollRevision", revision.getId(), approver,
                "HR_CONFIRMED", "APPROVED");

        return revision;
    }

    @Transactional
    public PayrollRevision rejectByApprover(Long tenantId, Long revisionId, User approver, String reason) {
        PayrollRevision revision = payrollRevisionRepository.findByIdForUpdate(revisionId)
                .orElseThrow(() -> new AppException(ErrorCode.REQ_NOT_FOUND, "Không tìm thấy bản sửa đổi bảng lương"));

        if (revision.getState() != com.attendance.enums.PayrollRevisionState.HR_CONFIRMED) {
            throw new AppException(ErrorCode.VAL_INVALID_INPUT,
                    "Chỉ có thể trả lại bảng lương đã được HR xác nhận");
        }

        if (approver == null || Objects.equals(approver.getId(), revision.getMakerId())
                || Objects.equals(approver.getId(), revision.getCheckerId())
                || Objects.equals(approver.getId(), revision.getHrConfirmerId())) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN,
                    "Người lập, thẩm tra hoặc HR xác nhận không được tự xử lý bước giám đốc");
        }

        if (reason == null || reason.isBlank() || reason.length() > 500) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Cần nhập lý do trả lại bảng lương (tối đa 500 ký tự)");
        }

        revision.setState(com.attendance.enums.PayrollRevisionState.INVALIDATED);
        revision.setApproverId(approver != null ? approver.getId() : null);
        revision.setRejectionReason(reason);
        revision = payrollRevisionRepository.save(revision);

        auditLogService.record("REJECT_PAYROLL_APPROVER", "PayrollRevision", revision.getId(), approver,
                "HR_CONFIRMED", "INVALIDATED: " + reason);

        return revision;
    }

    private void requireCurrentLockedRevision(PayrollRevision revision) {
        PayrollRun run = payrollRunRepository.findById(revision.getRunId())
                .orElseThrow(() -> new AppException(ErrorCode.REQ_NOT_FOUND));
        TimesheetPeriod period = timesheetPeriodRepository.findById(run.getTimesheetPeriodId())
                .orElseThrow(() -> new AppException(ErrorCode.REQ_NOT_FOUND));
        if (!com.attendance.enums.TimesheetPeriodStatus.LOCKED.matches(period.getStatus())) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Bảng công đã mở lại; cần tính bản lương mới trước khi xác nhận");
        }
        List<PayrollRevision> revisions = payrollRevisionRepository
                .findByRunIdOrderByRevisionNumberDesc(revision.getRunId());
        if (revisions.isEmpty() || !revisions.get(0).getId().equals(revision.getId())) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Bản lương này đã có bản sửa đổi mới hơn");
        }
    }

    private String currentRevisionHash(PayrollRevision revision) {
        PayrollRun run = payrollRunRepository.findById(revision.getRunId())
                .orElseThrow(() -> new AppException(ErrorCode.REQ_NOT_FOUND));
        TimesheetPeriod period = timesheetPeriodRepository.findById(run.getTimesheetPeriodId())
                .orElseThrow(() -> new AppException(ErrorCode.REQ_NOT_FOUND));
        List<PayrollLine> lines = new ArrayList<>(payrollLineRepository.findByPayrollRevisionId(revision.getId()));
        if (lines.isEmpty()) throw new AppException(ErrorCode.VALIDATION_FAILED, "Bản lương chưa có dòng chi tiết");
        lines.sort(Comparator.comparing(PayrollLine::getUserId));
        StringBuilder snapshot = new StringBuilder().append(revision.getId()).append('|')
                .append(run.getId()).append('|').append(period.getCurrentRevision()).append('|');
        for (PayrollLine line : lines) {
            snapshot.append(line.getUserId()).append('|').append(line.getBaseSalary()).append('|')
                    .append(line.getAllowance()).append('|').append(line.getOtSalary()).append('|')
                    .append(line.getDeductions()).append('|').append(line.getAdvanceAmount()).append('|')
                    .append(line.getInsuranceBasis()).append('|').append(line.getEmployeeInsurance()).append('|')
                    .append(line.getEmployerInsurance()).append('|').append(line.getNetSalary()).append('|')
                    .append(line.getSalaryVersionId()).append('|').append(line.getAllowanceRuleId()).append('|')
                    .append(line.getInsuranceRuleId()).append('|').append(line.getBranchWageRuleId()).append('|')
                    .append(line.getInsuranceEnrollmentId()).append('|').append(line.getInsuranceDeclarationId()).append('|')
                    .append(line.getAssignmentVersionId()).append('|').append(line.getCurrency()).append(';');
        }
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256")
                    .digest(snapshot.toString().getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (java.security.NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 không khả dụng", ex);
        }
    }

    private String generatePayrollHash(Long tenantId, Long revisionId, BigDecimal totalNet) {
        try {
            String raw = tenantId + ":" + revisionId + ":" + totalNet.toPlainString() + ":" + System.currentTimeMillis();
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(raw.getBytes(StandardCharsets.UTF_8));
            StringBuilder hexString = new StringBuilder();
            for (byte b : hash) {
                String hex = Integer.toHexString(0xff & b);
                if (hex.length() == 1) hexString.append('0');
                hexString.append(hex);
            }
            return hexString.toString();
        } catch (Exception e) {
            return UUID.randomUUID().toString().replace("-", "");
        }
    }
}

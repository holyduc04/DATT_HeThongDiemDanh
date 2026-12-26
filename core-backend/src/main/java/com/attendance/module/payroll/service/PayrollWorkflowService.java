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
import com.attendance.module.system.service.WorkflowNotificationService;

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

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.attendance.module.payroll.repository.EmploymentProfileRepository employmentProfileRepository;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private WorkflowNotificationService workflowNotificationService;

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
        boolean hasFinalRevision = existingRevs.stream().anyMatch(rev ->
                rev.getState() == com.attendance.enums.PayrollRevisionState.APPROVED
                        || rev.getState() == com.attendance.enums.PayrollRevisionState.PAID);
        if (hasFinalRevision) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Kỳ lương này đã được phê duyệt hoặc chi trả; không thể tính lại bản lương thường. Vui lòng tạo hồ sơ ở mục Kỳ điều chỉnh lương.");
        }
        boolean hasInProgressForCurrentTimesheet = existingRevs.stream().anyMatch(rev ->
                (rev.getState() == com.attendance.enums.PayrollRevisionState.CALCULATED
                        || rev.getState() == com.attendance.enums.PayrollRevisionState.VERIFIED
                        || rev.getState() == com.attendance.enums.PayrollRevisionState.HR_CONFIRMED)
                        && Objects.equals(rev.getTimesheetRevisionNumber(), tsPeriod.getCurrentRevision()));
        if (hasInProgressForCurrentTimesheet) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Đã tồn tại bản tính lương đang xử lý cho phiên bản bảng công hiện tại. Vui lòng hoàn tất phê duyệt hoặc trả lại bản hiện tại trước khi tính lại.");
        }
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
        LocalDate endOfPeriodMonth = java.time.YearMonth.of(tsPeriod.getYear(), tsPeriod.getMonth()).atEndOfMonth();
        LocalDate hireCutoff = periodEnd.isBefore(endOfPeriodMonth) ? periodEnd : endOfPeriodMonth;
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

        // Batch preload toàn bộ dữ liệu dùng chung cho cả kỳ (cắt ~5.500 SQL xuống ~10 SQL)
        Set<Long> lineUserIds = new LinkedHashSet<>();
        for (TimesheetLine tl : tsLines) {
            if (tl.getUserId() != null) lineUserIds.add(tl.getUserId());
        }
        Map<Long, User> usersById = new HashMap<>();
        if (!lineUserIds.isEmpty()) {
            userRepository.findAllById(lineUserIds).forEach(u -> usersById.put(u.getId(), u));
        }
        Map<Long, com.attendance.module.payroll.model.EmploymentProfile> profilesByUserId = new HashMap<>();
        if (employmentProfileRepository != null && !lineUserIds.isEmpty()) {
            employmentProfileRepository.findAll().forEach(p -> {
                if (p.getUserId() != null) profilesByUserId.put(p.getUserId(), p);
            });
        }
        CompensationPolicyService.PeriodResolver periodResolver =
                compensationPolicyService.preloadPeriod(lineUserIds, periodStart, periodEnd);

        // Preload overtime sources & policies 1 lần duy nhất cho cả kỳ
        Map<Long, List<OvertimeSource>> overtimeSourcesByUser = new HashMap<>();
        jdbc.query("""
                SELECT id, user_id, work_date, source_anchor_date, segment_start_at, segment_end_at,
                       overtime_minutes, day_type, time_band, policy_id
                FROM timesheet_overtime_segments
                WHERE period_id = ? AND revision_number = ?
                ORDER BY user_id, segment_start_at, id
                """, (rs, row) -> {
            long uid = rs.getLong("user_id");
            OvertimeSource src = new OvertimeSource(rs.getLong("id"),
                    rs.getDate("work_date").toLocalDate(), rs.getDate("source_anchor_date").toLocalDate(),
                    rs.getTimestamp("segment_start_at").toLocalDateTime(),
                    rs.getTimestamp("segment_end_at").toLocalDateTime(), rs.getInt("overtime_minutes"),
                    rs.getString("day_type"), rs.getString("time_band"), rs.getLong("policy_id"));
            overtimeSourcesByUser.computeIfAbsent(uid, k -> new ArrayList<>()).add(src);
            return src;
        }, timesheetPeriodId, tsPeriod.getCurrentRevision());

        Map<Long, OvertimeRate> overtimeRateById = new HashMap<>();
        List<String> periodOvertimeRateHashLines = new ArrayList<>();
        jdbc.query("""
                SELECT id, day_type, time_band, multiplier, effective_from, effective_to
                FROM overtime_rate_policies
                WHERE effective_from <= ? AND (effective_to IS NULL OR effective_to >= ?)
                ORDER BY id
                """, (rs, n) -> {
            long id = rs.getLong("id");
            String dayType = rs.getString("day_type");
            String timeBand = rs.getString("time_band");
            BigDecimal mult = rs.getBigDecimal("multiplier");
            LocalDate effFrom = rs.getDate("effective_from").toLocalDate();
            LocalDate effTo = rs.getDate("effective_to") == null ? null : rs.getDate("effective_to").toLocalDate();
            overtimeRateById.put(id, new OvertimeRate(dayType, timeBand, mult, effFrom, effTo));
            periodOvertimeRateHashLines.add(String.join("|", Long.toString(id), dayType, timeBand,
                    mult.toPlainString(), rs.getString("effective_from"),
                    Objects.toString(rs.getString("effective_to"), "")));
            return id;
        }, periodEnd, periodStart);

        for (TimesheetLine line : tsLines) {
            User employee = usersById.containsKey(line.getUserId())
                    ? usersById.get(line.getUserId())
                    : userRepository.findById(line.getUserId())
                            .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));
            // Không tính lương kỳ này cho nhân sự mới vào làm ở tháng sau / sau mốc hireCutoff của kỳ
            if (employmentProfileRepository != null) {
                var profile = profilesByUserId.containsKey(employee.getId())
                        ? profilesByUserId.get(employee.getId())
                        : employmentProfileRepository.findByUserId(employee.getId()).orElse(null);
                if (profile != null) {
                    if (profile.getStartDate() != null && profile.getStartDate().isAfter(hireCutoff)) {
                        continue;
                    }
                    if (profile.getEndDate() != null && profile.getEndDate().isBefore(periodStart)) {
                        continue;
                    }
                }
            }
            Map<LocalDate, CompensationPolicyService.Compensation> dailyCompCache = new HashMap<>();
            java.util.function.Function<LocalDate, CompensationPolicyService.Compensation> resolveDaily =
                    workDate -> dailyCompCache.computeIfAbsent(workDate, d ->
                            periodResolver != null
                                    ? periodResolver.resolveAt(employee, d)
                                    : compensationPolicyService.resolveAt(employee, d));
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
                CompensationPolicyService.Compensation dailyPolicy = resolveDaily.apply(day.getWorkDate());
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
            List<OvertimeSource> overtimeSources = overtimeSourcesByUser.getOrDefault(employee.getId(), List.of());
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
                OvertimeRate rate = overtimeRateById.get(source.policyId());
                if (rate == null) {
                    rate = jdbc.queryForObject("""
                            SELECT day_type, time_band, multiplier, effective_from, effective_to
                            FROM overtime_rate_policies WHERE id = ?
                            """, (rs, row) -> new OvertimeRate(rs.getString("day_type"),
                            rs.getString("time_band"), rs.getBigDecimal("multiplier"),
                            rs.getDate("effective_from").toLocalDate(),
                            rs.getDate("effective_to") == null ? null : rs.getDate("effective_to").toLocalDate()),
                            source.policyId());
                }
                if (rate == null || !rate.dayType().equals(source.dayType())
                        || !rate.timeBand().equals(source.timeBand())
                        || source.workDate().isBefore(rate.from())
                        || rate.to() != null && source.workDate().isAfter(rate.to())) {
                    throw new AppException(ErrorCode.VALIDATION_FAILED,
                            "Chính sách tăng ca không khớp phân đoạn ngày " + source.workDate());
                }
                CompensationPolicyService.Compensation otCompensation = resolveDaily.apply(source.workDate());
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
            CompensationPolicyService.Compensation compensation = resolveDaily.apply(lastCoveredDate);
            boolean insuranceSourceChanged = false;
            for (TimesheetDailyLine day : days) {
                CompensationPolicyService.Compensation candidate = resolveDaily.apply(day.getWorkDate());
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

            Long resolvedAllowanceRuleId = declaration == null ? compensation.allowanceRuleId() : declaration.allowanceRuleId();
            boolean anySegmentHasAllowanceRule = segments.stream()
                    .anyMatch(s -> s.policy() != null && s.policy().allowanceRuleId() != null);
            boolean anySegmentMissingAllowanceRule = segments.stream()
                    .anyMatch(s -> s.policy() != null && s.policy().allowanceRuleId() == null);
            String allowanceNote = null;
            if (!anySegmentHasAllowanceRule && resolvedAllowanceRuleId == null) {
                allowanceNote = "Không áp dụng";
            } else if (anySegmentHasAllowanceRule && anySegmentMissingAllowanceRule) {
                allowanceNote = "Áp dụng một phần kỳ";
            }

            PayrollLine pLine = PayrollLine.builder()
                    .payrollRevisionId(revision.getId())
                    .userId(line.getUserId())
                    .baseSalary(baseSalary)
                    .allowance(allowance)
                    .otSalary(otSalary)
                    .deductions(deductions)
                    .advanceAmount(advanceAmount)
                    .salaryVersionId(declaration == null ? compensation.salaryVersionId() : declaration.salaryVersionId())
                    .allowanceRuleId(resolvedAllowanceRuleId)
                    .allowanceNote(allowanceNote)
                    .insuranceRuleId(declaration == null ? compensation.insuranceRuleId() : declaration.insuranceRuleId())
                    .branchWageRuleId(declaration == null ? compensation.branchWageRuleId() : declaration.branchWageRuleId())
                    .insuranceEnrollmentId(declaration == null ? compensation.insuranceEnrollmentId() : declaration.insuranceEnrollmentId())
                    .insuranceDeclarationId(declaration == null ? null : declaration.id())
                    .assignmentVersionId(declaration == null ? compensation.assignmentVersionId() : declaration.assignmentVersionId())
                    .insuranceBasis(insuranceBasis)
                    .employeeInsurance(employeeInsurance)
                    .employerInsurance(employerInsurance)
                    .netSalary(netSalary)
                    .policyInputSha256(policyInputHash(days, declaration, resolveDaily, periodOvertimeRateHashLines))
                    .currency("VND")
                    .build();
            pLine = payrollLineRepository.save(pLine);
            final Long savedLineId = pLine.getId();
            if (!segments.isEmpty()) {
                jdbc.batchUpdate("""
                        INSERT INTO payroll_line_segments
                          (payroll_line_id, work_date, paid_fraction, earned_base_salary,
                           earned_allowance, salary_version_id, allowance_rule_id, assignment_version_id)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                        """, segments, segments.size(), (ps, segment) -> {
                    CompensationPolicyService.Compensation source = segment.policy();
                    ps.setLong(1, savedLineId);
                    ps.setDate(2, java.sql.Date.valueOf(segment.date()));
                    ps.setBigDecimal(3, segment.paidFraction());
                    ps.setBigDecimal(4, segment.base());
                    ps.setBigDecimal(5, segment.allowance());
                    ps.setLong(6, source.salaryVersionId());
                    if (source.allowanceRuleId() != null) {
                        ps.setLong(7, source.allowanceRuleId());
                    } else {
                        ps.setNull(7, java.sql.Types.BIGINT);
                    }
                    ps.setLong(8, source.assignmentVersionId());
                });
            }
            if (!overtimeSegments.isEmpty()) {
                jdbc.batchUpdate("""
                        INSERT INTO payroll_overtime_segments
                          (payroll_line_id, work_date, overtime_hours, day_type, policy_id,
                           multiplier, hourly_wage, earned_amount, salary_version_id,
                           source_segment_id, source_anchor_date, segment_start_at, segment_end_at,
                           overtime_minutes, time_band)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                        """, overtimeSegments, overtimeSegments.size(), (ps, segment) -> {
                    OvertimeSource source = segment.source();
                    ps.setLong(1, savedLineId);
                    ps.setDate(2, java.sql.Date.valueOf(source.workDate()));
                    ps.setBigDecimal(3, BigDecimal.valueOf(source.minutes())
                            .divide(BigDecimal.valueOf(60), 2, RoundingMode.HALF_UP));
                    ps.setString(4, segment.rate().dayType());
                    ps.setLong(5, source.policyId());
                    ps.setBigDecimal(6, segment.rate().multiplier());
                    ps.setBigDecimal(7, segment.hourlyWage());
                    ps.setBigDecimal(8, segment.earned());
                    ps.setLong(9, segment.compensation().salaryVersionId());
                    ps.setLong(10, source.id());
                    ps.setDate(11, java.sql.Date.valueOf(source.anchorDate()));
                    ps.setTimestamp(12, java.sql.Timestamp.valueOf(source.startAt()));
                    ps.setTimestamp(13, java.sql.Timestamp.valueOf(source.endAt()));
                    ps.setInt(14, source.minutes());
                    ps.setString(15, source.timeBand());
                });
            }
        }

        revision.setContentHash(generatePayrollHash(tenantId, revision.getId(), totalNet));
        payrollRevisionRepository.save(revision);

        auditLogService.record("CALCULATE_PAYROLL", "PayrollRevision", revision.getId(), maker,
                "DRAFT", "CALCULATED with total net: " + totalNet);

        String periodLabel = String.format("Tháng %02d/%d", tsPeriod.getMonth(), tsPeriod.getYear());
        notifyPermissionSafe(
                "payroll:verify",
                maker != null && maker.getId() != null ? Set.of(maker.getId()) : Set.of(),
                "PAYROLL_CALCULATED",
                "Bảng lương " + periodLabel + " chờ thẩm tra",
                String.format("Bản tính lương Lần %d (%s) đã được lập. Vui lòng kiểm tra và thẩm tra số liệu.",
                        revision.getRevisionNumber(), periodLabel),
                "/manager/payroll",
                revision.getId(),
                "HIGH"
        );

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

    private String policyInputHash(
            List<TimesheetDailyLine> days,
            CompensationAdministrationService.InsuranceDeclarationView declaration,
            java.util.function.Function<LocalDate, CompensationPolicyService.Compensation> resolveDaily,
            List<String> overtimeRates) {
        StringBuilder source = new StringBuilder();
        days.stream().map(TimesheetDailyLine::getWorkDate).distinct().sorted().forEach(date ->
                source.append(date).append('|').append(resolveDaily.apply(date)).append(';'));
        source.append("declaration|").append(declaration).append(';');
        if (overtimeRates != null) {
            overtimeRates.forEach(rate -> source.append("ot|").append(rate).append(';'));
        }
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(source.toString().getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private boolean sameInsuranceSource(CompensationPolicyService.Compensation left,
            CompensationPolicyService.Compensation right) {
        return Objects.equals(left.salaryVersionId(), right.salaryVersionId())
                && Objects.equals(left.allowanceRuleId(), right.allowanceRuleId())
                && Objects.equals(left.assignmentVersionId(), right.assignmentVersionId())
                && Objects.equals(left.insuranceRuleId(), right.insuranceRuleId())
                && Objects.equals(left.branchWageRuleId(), right.branchWageRuleId())
                && Objects.equals(left.insuranceEnrollmentId(), right.insuranceEnrollmentId());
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

        String periodLabel = resolvePeriodLabel(revision);
        Set<Long> excluded = new HashSet<>();
        if (revision.getMakerId() != null) excluded.add(revision.getMakerId());
        if (revision.getCheckerId() != null) excluded.add(revision.getCheckerId());
        notifyPermissionSafe(
                "payroll:hr_confirm",
                excluded,
                "PAYROLL_VERIFIED",
                "Bảng lương " + periodLabel + " chờ Nhân sự xác nhận",
                String.format("Kế toán trưởng đã thẩm tra xong bảng lương Lần %d (%s). Cần Nhân sự đối chiếu và xác nhận.",
                        revision.getRevisionNumber(), periodLabel),
                "/manager/payroll",
                revision.getId(),
                "HIGH"
        );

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

        String periodLabel = resolvePeriodLabel(revision);
        notifyUserSafe(
                revision.getMakerId(),
                "PAYROLL_REJECTED_CHECKER",
                "Bảng lương " + periodLabel + " bị Kế toán trưởng trả lại",
                String.format("Bản tính lương Lần %d (%s) bị trả lại ở bước thẩm tra. Lý do: %s",
                        revision.getRevisionNumber(), periodLabel, reason != null && !reason.isBlank() ? reason.trim() : "Không nêu rõ"),
                "/manager/payroll",
                revision.getId(),
                "WARNING"
        );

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

        String periodLabel = resolvePeriodLabel(revision);
        Set<Long> excluded = new HashSet<>();
        if (revision.getMakerId() != null) excluded.add(revision.getMakerId());
        if (revision.getCheckerId() != null) excluded.add(revision.getCheckerId());
        if (revision.getHrConfirmerId() != null) excluded.add(revision.getHrConfirmerId());
        notifyPermissionSafe(
                "payroll:approve",
                excluded,
                "PAYROLL_HR_CONFIRMED",
                "Bảng lương " + periodLabel + " chờ Giám đốc phê duyệt",
                String.format("Nhân sự đã xác nhận bảng lương Lần %d (%s). Chờ Ban Giám đốc phê duyệt để lập lệnh chi.",
                        revision.getRevisionNumber(), periodLabel),
                "/manager/payroll",
                revision.getId(),
                "HIGH"
        );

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

        String periodLabel = resolvePeriodLabel(revision);
        notifyUserSafe(
                revision.getMakerId(),
                "PAYROLL_REJECTED_HR",
                "Bảng lương " + periodLabel + " bị Nhân sự trả lại",
                String.format("Bản tính lương Lần %d (%s) bị Nhân sự trả lại. Lý do: %s",
                        revision.getRevisionNumber(), periodLabel, reason.trim()),
                "/manager/payroll",
                revision.getId(),
                "WARNING"
        );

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

        String periodLabel = String.format("Tháng %02d/%d", approvingPeriod.getMonth(), approvingPeriod.getYear());
        notifyPermissionSafe(
                "disbursement:create",
                Set.of(),
                "PAYROLL_APPROVED",
                "Bảng lương " + periodLabel + " đã duyệt — cần tạo Lệnh chi",
                String.format("Ban Giám đốc đã phê duyệt bảng lương Lần %d (%s). Vui lòng vào mục Lệnh chi lương để khởi tạo lệnh chi.",
                        revision.getRevisionNumber(), periodLabel),
                "/manager/disbursements",
                revision.getId(),
                "HIGH"
        );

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

        String periodLabel = resolvePeriodLabel(revision);
        notifyUserSafe(
                revision.getMakerId(),
                "PAYROLL_REJECTED_APPROVER",
                "Bảng lương " + periodLabel + " bị Giám đốc trả lại",
                String.format("Bản tính lương Lần %d (%s) bị Ban Giám đốc trả lại. Lý do: %s",
                        revision.getRevisionNumber(), periodLabel, reason.trim()),
                "/manager/payroll",
                revision.getId(),
                "WARNING"
        );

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

    @Transactional(readOnly = true)
    public com.attendance.module.payroll.dto.PayrollLineDetailResponseDTO getPayrollLineDetail(Long revisionId, Long lineId) {
        PayrollLine line = payrollLineRepository.findById(lineId)
                .filter(item -> Objects.equals(item.getPayrollRevisionId(), revisionId))
                .orElseThrow(() -> new AppException(ErrorCode.REQ_NOT_FOUND, "Không tìm thấy dòng lương trong bản lương này"));
        PayrollRevision revision = payrollRevisionRepository.findById(revisionId)
                .orElseThrow(() -> new AppException(ErrorCode.REQ_NOT_FOUND, "Không tìm thấy bản lương"));
        PayrollRun run = payrollRunRepository.findById(revision.getRunId())
                .orElseThrow(() -> new AppException(ErrorCode.REQ_NOT_FOUND, "Không tìm thấy đợt tính lương"));
        TimesheetPeriod period = timesheetPeriodRepository.findById(run.getTimesheetPeriodId())
                .orElseThrow(() -> new AppException(ErrorCode.REQ_NOT_FOUND, "Không tìm thấy kỳ bảng công"));
        User employee = userRepository.findById(line.getUserId())
                .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND, "Không tìm thấy nhân viên"));

        Integer tsRevision = revision.getTimesheetRevisionNumber() != null
                ? revision.getTimesheetRevisionNumber()
                : period.getCurrentRevision();

        TimesheetLine tsLine = timesheetLineRepository
                .findByPeriodIdAndRevisionNumber(period.getId(), tsRevision).stream()
                .filter(item -> Objects.equals(item.getUserId(), line.getUserId()))
                .findFirst()
                .orElse(null);

        record SegmentRow(LocalDate workDate, BigDecimal paidFraction, BigDecimal earnedBase, BigDecimal earnedAllowance) {}
        Map<LocalDate, SegmentRow> segmentByDate = new HashMap<>();
        jdbc.query("""
                SELECT work_date, paid_fraction, earned_base_salary, earned_allowance
                FROM payroll_line_segments
                WHERE payroll_line_id = ?
                ORDER BY work_date
                """, (rs, rowNum) -> new SegmentRow(
                rs.getDate("work_date").toLocalDate(),
                rs.getBigDecimal("paid_fraction"),
                rs.getBigDecimal("earned_base_salary"),
                rs.getBigDecimal("earned_allowance")
        ), line.getId()).forEach(seg -> segmentByDate.put(seg.workDate(), seg));

        record TimePair(String checkIn, String checkOut) {}
        Map<LocalDate, TimePair> timeByDate = new HashMap<>();
        java.time.format.DateTimeFormatter hhmm = java.time.format.DateTimeFormatter.ofPattern("HH:mm");
        jdbc.query("""
                SELECT work_date, MIN(check_in_at) AS first_in, MAX(check_out_at) AS last_out
                FROM timesheet_attendance_inputs
                WHERE period_id = ? AND revision_number = ? AND user_id = ?
                GROUP BY work_date
                """, (rs, rowNum) -> {
            LocalDate d = rs.getDate("work_date").toLocalDate();
            java.sql.Timestamp inTs = rs.getTimestamp("first_in");
            java.sql.Timestamp outTs = rs.getTimestamp("last_out");
            String cin = inTs != null ? inTs.toLocalDateTime().format(hhmm) : null;
            String cout = outTs != null ? outTs.toLocalDateTime().format(hhmm) : null;
            timeByDate.put(d, new TimePair(cin, cout));
            return null;
        }, period.getId(), tsRevision, line.getUserId());

        List<com.attendance.module.payroll.dto.PayrollLineDetailResponseDTO.DailyBreakdownItem> dailyItems = jdbc.query("""
                SELECT work_date, source_status, standard_hours, actual_hours, paid_hours, unpaid_hours,
                       late_minutes, early_minutes, overtime_hours
                FROM timesheet_daily_lines
                WHERE period_id = ? AND revision_number = ? AND user_id = ?
                ORDER BY work_date
                """, (rs, rowNum) -> {
            LocalDate workDate = rs.getDate("work_date").toLocalDate();
            SegmentRow seg = segmentByDate.get(workDate);
            TimePair tp = timeByDate.get(workDate);
            return new com.attendance.module.payroll.dto.PayrollLineDetailResponseDTO.DailyBreakdownItem(
                    workDate,
                    tp != null ? tp.checkIn() : null,
                    tp != null ? tp.checkOut() : null,
                    rs.getString("source_status"),
                    rs.getBigDecimal("standard_hours"),
                    rs.getBigDecimal("actual_hours"),
                    rs.getBigDecimal("paid_hours"),
                    rs.getBigDecimal("unpaid_hours"),
                    rs.getInt("late_minutes"),
                    rs.getInt("early_minutes"),
                    rs.getBigDecimal("overtime_hours"),
                    seg != null ? seg.paidFraction() : BigDecimal.ZERO,
                    seg != null ? seg.earnedBase() : BigDecimal.ZERO,
                    seg != null ? seg.earnedAllowance() : BigDecimal.ZERO
            );
        }, period.getId(), tsRevision, line.getUserId());

        List<com.attendance.module.payroll.dto.PayrollLineDetailResponseDTO.OvertimeBreakdownItem> overtimeItems = jdbc.query("""
                SELECT work_date, day_type, time_band, overtime_minutes, overtime_hours,
                       hourly_wage, multiplier, earned_amount
                FROM payroll_overtime_segments
                WHERE payroll_line_id = ?
                ORDER BY work_date, id
                """, (rs, rowNum) -> new com.attendance.module.payroll.dto.PayrollLineDetailResponseDTO.OvertimeBreakdownItem(
                rs.getDate("work_date").toLocalDate(),
                rs.getString("day_type"),
                rs.getString("time_band"),
                rs.getObject("overtime_minutes") != null ? rs.getInt("overtime_minutes") : null,
                rs.getBigDecimal("overtime_hours"),
                rs.getBigDecimal("hourly_wage"),
                rs.getBigDecimal("multiplier"),
                rs.getBigDecimal("earned_amount")
        ), line.getId());

        BigDecimal contractBase = null;
        BigDecimal contractAllowance = null;
        try {
            LocalDate refDate = period.getEndDate() != null
                    ? period.getEndDate()
                    : LocalDate.of(period.getYear(), period.getMonth(), 1);
            CompensationPolicyService.Compensation comp = compensationPolicyService.resolveAt(employee, refDate);
            if (comp != null) {
                contractBase = comp.baseSalary();
                contractAllowance = comp.allowance();
            }
        } catch (Exception ignored) {
            // Optional contract baseline reference
        }

        BigDecimal baseSalary = line.getBaseSalary() != null ? line.getBaseSalary() : BigDecimal.ZERO;
        BigDecimal allowance = line.getAllowance() != null ? line.getAllowance() : BigDecimal.ZERO;
        BigDecimal otSalary = line.getOtSalary() != null ? line.getOtSalary() : BigDecimal.ZERO;
        BigDecimal grossSalary = baseSalary.add(allowance).add(otSalary);
        String resolvedAllowanceNote = line.getAllowanceNote();
        if ((resolvedAllowanceNote == null || resolvedAllowanceNote.isBlank())
                && line.getAllowanceRuleId() == null && allowance.signum() == 0) {
            resolvedAllowanceNote = "Không áp dụng";
        }

        return new com.attendance.module.payroll.dto.PayrollLineDetailResponseDTO(
                line.getId(),
                revision.getId(),
                revision.getRevisionNumber(),
                revision.getState() != null ? revision.getState().name() : null,
                period.getMonth(),
                period.getYear(),
                period.getStartDate(),
                period.getEndDate(),
                employee.getId(),
                employee.getEmployeeCode(),
                employee.getFullName(),
                employee.getEmail(),
                employee.getDepartment(),
                employee.getBranch() != null ? employee.getBranch().getBranchName() : null,
                employee.getJobTitle(),
                contractBase,
                contractAllowance,
                resolvedAllowanceNote,
                baseSalary,
                allowance,
                otSalary,
                grossSalary,
                line.getDeductions(),
                line.getAdvanceAmount(),
                line.getInsuranceBasis(),
                line.getEmployeeInsurance(),
                line.getEmployerInsurance(),
                line.getNetSalary(),
                line.getCurrency(),
                tsLine != null ? tsLine.getNominalWorkdays() : null,
                tsLine != null ? tsLine.getStandardHours() : BigDecimal.ZERO,
                tsLine != null ? tsLine.getActualHours() : BigDecimal.ZERO,
                tsLine != null ? tsLine.getPaidHours() : BigDecimal.ZERO,
                tsLine != null ? tsLine.getUnpaidHours() : BigDecimal.ZERO,
                tsLine != null ? tsLine.getLateMinutes() : 0,
                tsLine != null ? tsLine.getEarlyMinutes() : 0,
                tsLine != null ? tsLine.getLeaveDays() : BigDecimal.ZERO,
                tsLine != null ? tsLine.getUnpaidLeaveWorkdays() : 0,
                tsLine != null ? tsLine.getOtHours() : BigDecimal.ZERO,
                dailyItems,
                overtimeItems
        );
    }

    private String resolvePeriodLabel(PayrollRevision revision) {
        if (revision == null || revision.getRunId() == null) {
            return "kỳ hiện tại";
        }
        try {
            PayrollRun run = payrollRunRepository.findById(revision.getRunId()).orElse(null);
            if (run != null && run.getTimesheetPeriodId() != null) {
                TimesheetPeriod period = timesheetPeriodRepository.findById(run.getTimesheetPeriodId()).orElse(null);
                if (period != null && period.getMonth() != null && period.getYear() != null) {
                    return String.format("Tháng %02d/%d", period.getMonth(), period.getYear());
                }
            }
        } catch (Exception ignored) {
            // Fallback label
        }
        return "kỳ hiện tại";
    }

    private void notifyPermissionSafe(
            String permissionCode,
            Set<Long> excludedUserIds,
            String eventType,
            String title,
            String message,
            String actionUrl,
            Long revisionId,
            String severity
    ) {
        if (workflowNotificationService == null) {
            return;
        }
        try {
            workflowNotificationService.notifyByPermission(
                    permissionCode, excludedUserIds, eventType, "PAYROLL",
                    title, message, actionUrl, "PayrollRevision", revisionId, severity);
        } catch (Exception ignored) {
            // Non-fatal: notification failure must not roll back payroll transaction
        }
    }

    private void notifyUserSafe(
            Long userId,
            String eventType,
            String title,
            String message,
            String actionUrl,
            Long revisionId,
            String severity
    ) {
        if (workflowNotificationService == null || userId == null) {
            return;
        }
        try {
            workflowNotificationService.notifyUser(
                    userId, eventType, "PAYROLL",
                    title, message, actionUrl, "PayrollRevision", revisionId, severity);
        } catch (Exception ignored) {
            // Non-fatal: notification failure must not roll back payroll transaction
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

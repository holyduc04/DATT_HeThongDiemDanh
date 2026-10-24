package com.attendance.service;

import com.attendance.exception.AppException;
import com.attendance.enums.ErrorCode;
import com.attendance.model.*;
import com.attendance.repository.*;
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
        LocalDate periodStart = LocalDate.of(tsPeriod.getYear(), tsPeriod.getMonth(), 1);
        LocalDate periodEnd = periodStart.withDayOfMonth(periodStart.lengthOfMonth());
        java.sql.Date cutoverDate = jdbc.queryForObject(
                "SELECT first_revision_period FROM payroll_revision_cutover WHERE id = 1",
                java.sql.Date.class);
        if (cutoverDate == null || periodStart.isBefore(cutoverDate.toLocalDate())) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Kỳ này trước mốc bắt đầu bảng lương revision; thiếu lịch sử chức danh đáng tin");
        }

        BigDecimal totalNet = BigDecimal.ZERO;
        Map<Long, BigDecimal> approvedAdvances = new HashMap<>();
        for (Object[] row : salaryAdvanceRepository.sumApprovedAmountGroupByUser(tsPeriod.getMonth(), tsPeriod.getYear())) {
            approvedAdvances.put((Long) row[0], BigDecimal.valueOf(((Number) row[1]).longValue()));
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
            List<Segment> segments = new ArrayList<>();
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

            // Overtime requires its own approved day-type rate policy; do not invent a flat rate.
            if (line.getOtHours() != null && line.getOtHours().signum() > 0) {
                throw new AppException(ErrorCode.VALIDATION_FAILED,
                        "Kỳ công có tăng ca nhưng chưa có quy tắc tính lương tăng ca được phê duyệt");
            }
            BigDecimal otSalary = BigDecimal.ZERO;
            // Automatic monetary fines for lateness are not a payroll policy.
            BigDecimal deductions = BigDecimal.ZERO;
            BigDecimal advanceAmount = approvedAdvances.getOrDefault(line.getUserId(), BigDecimal.ZERO);

            BigDecimal netSalary = baseSalary.add(allowance).add(otSalary)
                    .subtract(deductions).subtract(employeeInsurance).subtract(advanceAmount);
            if (netSalary.compareTo(BigDecimal.ZERO) < 0) {
                throw new AppException(ErrorCode.VALIDATION_FAILED,
                        "Lương thực nhận âm sau bảo hiểm và tạm ứng đã duyệt; cần xử lý nghĩa vụ còn thiếu trước khi duyệt bảng lương");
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
        }

        revision.setContentHash(generatePayrollHash(tenantId, revision.getId(), totalNet));
        payrollRevisionRepository.save(revision);

        auditLogService.record("CALCULATE_PAYROLL", "PayrollRevision", revision.getId(), maker,
                "DRAFT", "CALCULATED with total net: " + totalNet);

        return revision;
    }

    private record Segment(LocalDate date, CompensationPolicyService.Compensation policy,
            BigDecimal base, BigDecimal allowance, BigDecimal paidFraction) {}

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
        PayrollRevision revision = payrollRevisionRepository.findById(revisionId)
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
        PayrollRevision revision = payrollRevisionRepository.findById(revisionId)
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
    public PayrollRevision approvePayroll(Long tenantId, Long revisionId, User approver) {
        jdbc.queryForObject("SELECT id FROM compensation_policy_locks WHERE id = 1 FOR UPDATE", Integer.class);
        PayrollRevision revision = payrollRevisionRepository.findById(revisionId)
                .orElseThrow(() -> new AppException(ErrorCode.REQ_NOT_FOUND, "Không tìm thấy bản sửa đổi bảng lương"));

        // Ràng buộc nghiêm ngặt: Bắt buộc đã qua Checker (VERIFIED), cấm nhảy cóc từ CALCULATED -> APPROVED!
        if (com.attendance.enums.PayrollRevisionState.CALCULATED.matches(revision.getState())) {
            throw new AppException(ErrorCode.VAL_INVALID_INPUT,
                    "Bảng lương chưa qua bước thẩm tra (Checker) của Kế toán kiểm tra, không thể phê duyệt trực tiếp!");
        }

        if (!com.attendance.enums.PayrollRevisionState.VERIFIED.matches(revision.getState())) {
            throw new AppException(ErrorCode.VAL_INVALID_INPUT,
                    "Chỉ có thể phê duyệt bảng lương đang ở trạng thái ĐÃ THẨM TRA (VERIFIED)!");
        }

        if (approver != null && revision.getMakerId() != null
                && approver.getId().equals(revision.getMakerId())) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN,
                    "Người lập bảng lương không được tự phê duyệt bảng lương mình lập");
        }
        PayrollRun approvingRun = payrollRunRepository.findById(revision.getRunId())
                .orElseThrow(() -> new AppException(ErrorCode.REQ_NOT_FOUND));
        TimesheetPeriod approvingPeriod = timesheetPeriodRepository.findById(approvingRun.getTimesheetPeriodId())
                .orElseThrow(() -> new AppException(ErrorCode.REQ_NOT_FOUND));
        Map<Long, BigDecimal> currentAdvances = new HashMap<>();
        for (Object[] row : salaryAdvanceRepository.sumApprovedAmountGroupByUser(
                approvingPeriod.getMonth(), approvingPeriod.getYear())) {
            currentAdvances.put((Long) row[0], BigDecimal.valueOf(((Number) row[1]).longValue()));
        }
        for (PayrollLine payrollLine : payrollLineRepository.findByPayrollRevisionId(revisionId)) {
            if (payrollLine.getAdvanceAmount().compareTo(
                    currentAdvances.getOrDefault(payrollLine.getUserId(), BigDecimal.ZERO)) != 0) {
                throw new AppException(ErrorCode.VALIDATION_FAILED,
                        "Tạm ứng đã duyệt thay đổi sau khi tính lương; cần tính lại revision trước khi duyệt");
            }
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
                "VERIFIED", "APPROVED");

        return revision;
    }

    @Transactional
    public PayrollRevision rejectByApprover(Long tenantId, Long revisionId, User approver, String reason) {
        PayrollRevision revision = payrollRevisionRepository.findById(revisionId)
                .orElseThrow(() -> new AppException(ErrorCode.REQ_NOT_FOUND, "Không tìm thấy bản sửa đổi bảng lương"));

        if (!com.attendance.enums.PayrollRevisionState.VERIFIED.matches(revision.getState())) {
            throw new AppException(ErrorCode.VAL_INVALID_INPUT,
                    "Chỉ có thể từ chối bảng lương đang ở trạng thái ĐÃ THẨM TRA (VERIFIED)!");
        }

        revision.setState(com.attendance.enums.PayrollRevisionState.DRAFT);
        revision.setApproverId(approver != null ? approver.getId() : null);
        revision.setRejectionReason(reason);
        revision = payrollRevisionRepository.save(revision);

        auditLogService.record("REJECT_PAYROLL_APPROVER", "PayrollRevision", revision.getId(), approver,
                "VERIFIED", "DRAFT: " + reason);

        return revision;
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

package com.attendance.service;

import com.attendance.exception.AppException;
import com.attendance.enums.ErrorCode;
import com.attendance.model.*;
import com.attendance.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.*;

@Service
@RequiredArgsConstructor
public class PayrollWorkflowService {

    private final PayrollRunRepository payrollRunRepository;
    private final PayrollRevisionRepository payrollRevisionRepository;
    private final PayrollLineRepository payrollLineRepository;
    private final TimesheetPeriodRepository timesheetPeriodRepository;
    private final TimesheetLineRepository timesheetLineRepository;
    private final ContractSalaryVersionRepository contractSalaryVersionRepository;
    private final UserRepository userRepository;
    private final AuditLogService auditLogService;

    @Transactional
    public PayrollRevision calculatePayroll(Long tenantId, Long timesheetPeriodId, String runType, User maker) {
        TimesheetPeriod tsPeriod = timesheetPeriodRepository.findByTenantIdAndId(tenantId, timesheetPeriodId)
                .orElseThrow(() -> new AppException(ErrorCode.REQ_NOT_FOUND, "Không tìm thấy kỳ bảng công"));

        if (!com.attendance.enums.TimesheetPeriodStatus.LOCKED.matches(tsPeriod.getStatus())) {
            throw new AppException(ErrorCode.VAL_INVALID_INPUT,
                    "Bảng công kỳ này chưa được khóa! Cần hoàn tất khóa công trước khi tính lương.");
        }

        String effectiveRunType = (runType != null && !runType.isBlank()) ? runType : "REGULAR";

        PayrollRun run = payrollRunRepository
                .findByTenantIdAndTimesheetPeriodIdAndRunTypeAndRunNo(tenantId, timesheetPeriodId, effectiveRunType, 1)
                .orElseGet(() -> {
                    PayrollRun newRun = PayrollRun.builder()
                            .tenantId(tenantId)
                            .timesheetPeriodId(timesheetPeriodId)
                            .runType(effectiveRunType)
                            .runNo(1)
                            .status(com.attendance.enums.PayrollRunStatus.OPEN)
                            .build();
                    return payrollRunRepository.save(newRun);
                });

        List<PayrollRevision> existingRevs = payrollRevisionRepository
                .findByTenantIdAndRunIdOrderByRevisionNumberDesc(tenantId, run.getId());
        int nextRevNo = existingRevs.isEmpty() ? 1 : existingRevs.get(0).getRevisionNumber() + 1;

        PayrollRevision revision = PayrollRevision.builder()
                .tenantId(tenantId)
                .runId(run.getId())
                .revisionNumber(nextRevNo)
                .state(com.attendance.enums.PayrollRevisionState.CALCULATED)
                .makerId(maker != null ? maker.getId() : null)
                .build();
        revision = payrollRevisionRepository.save(revision);

        // Đọc dữ liệu từ TimesheetLines của kỳ công đã khóa
        List<TimesheetLine> tsLines = timesheetLineRepository
                .findByTenantIdAndPeriodIdAndRevisionNumber(tenantId, timesheetPeriodId, tsPeriod.getCurrentRevision());

        BigDecimal totalNet = BigDecimal.ZERO;

        for (TimesheetLine line : tsLines) {
            BigDecimal baseSalary = BigDecimal.ZERO;
            BigDecimal allowance = BigDecimal.ZERO;

            Optional<ContractSalaryVersion> contractOpt = contractSalaryVersionRepository
                    .findByTenantIdAndUserIdAndStatus(tenantId, line.getUserId(), com.attendance.enums.ContractSalaryVersionStatus.ACTIVE.value());

            if (contractOpt.isPresent()) {
                baseSalary = contractOpt.get().getBaseSalary() != null ? contractOpt.get().getBaseSalary() : BigDecimal.ZERO;
                allowance = contractOpt.get().getAllowance() != null ? contractOpt.get().getAllowance() : BigDecimal.ZERO;
            } else {
                User u = userRepository.findById(line.getUserId()).orElse(null);
                if (u != null && u.getBaseSalary() != null) {
                    baseSalary = BigDecimal.valueOf(u.getBaseSalary());
                }
            }

            // Tính OT và Phạt/Giảm trừ sơ bộ
            BigDecimal otSalary = line.getOtHours() != null
                    ? line.getOtHours().multiply(BigDecimal.valueOf(50000))
                    : BigDecimal.ZERO;
            BigDecimal deductions = BigDecimal.valueOf((line.getLateMinutes() + line.getEarlyMinutes()) * 1000L);

            BigDecimal netSalary = baseSalary.add(allowance).add(otSalary).subtract(deductions);
            if (netSalary.compareTo(BigDecimal.ZERO) < 0) {
                netSalary = BigDecimal.ZERO;
            }

            totalNet = totalNet.add(netSalary);

            PayrollLine pLine = PayrollLine.builder()
                    .tenantId(tenantId)
                    .payrollRevisionId(revision.getId())
                    .userId(line.getUserId())
                    .baseSalary(baseSalary)
                    .allowance(allowance)
                    .otSalary(otSalary)
                    .deductions(deductions)
                    .netSalary(netSalary)
                    .currency("VND")
                    .build();
            payrollLineRepository.save(pLine);
        }

        revision.setContentHash(generatePayrollHash(tenantId, revision.getId(), totalNet));
        payrollRevisionRepository.save(revision);

        auditLogService.record("CALCULATE_PAYROLL", "PayrollRevision", revision.getId(), maker,
                "DRAFT", "CALCULATED with total net: " + totalNet);

        return revision;
    }

    @Transactional
    public PayrollRevision verifyPayroll(Long tenantId, Long revisionId, User checker) {
        PayrollRevision revision = payrollRevisionRepository.findByTenantIdAndId(tenantId, revisionId)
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
        PayrollRevision revision = payrollRevisionRepository.findByTenantIdAndId(tenantId, revisionId)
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
        PayrollRevision revision = payrollRevisionRepository.findByTenantIdAndId(tenantId, revisionId)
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
        PayrollRevision revision = payrollRevisionRepository.findByTenantIdAndId(tenantId, revisionId)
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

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
public class TimesheetService {

    private final TimesheetPeriodRepository periodRepository;
    private final TimesheetRevisionRepository revisionRepository;
    private final TimesheetDeptConfirmationRepository confirmationRepository;
    private final TimesheetLineRepository lineRepository;
    private final DepartmentRepository departmentRepository;
    private final UserRepository userRepository;
    private final AttendanceRepository attendanceRepository;
    private final PayrollPeriodRepository payrollPeriodRepository;
    private final BankDisbursementOrderRepository disbursementOrderRepository;
    private final AuditLogService auditLogService;
    private final DataScopeService dataScopeService;

    @Transactional
    public TimesheetPeriod getOrCreatePeriod(Long tenantId, Integer month, Integer year) {
        return periodRepository.findByTenantIdAndMonthAndYear(tenantId, month, year)
                .orElseGet(() -> {
                    TimesheetPeriod period = TimesheetPeriod.builder()
                            .tenantId(tenantId)
                            .month(month)
                            .year(year)
                            .status(com.attendance.enums.TimesheetPeriodStatus.OPEN)
                            .currentRevision(1)
                            .build();
                    period = periodRepository.save(period);

                    TimesheetRevision revision = TimesheetRevision.builder()
                            .tenantId(tenantId)
                            .periodId(period.getId())
                            .revisionNumber(1)
                            .status(com.attendance.enums.TimesheetRevisionStatus.DRAFT)
                            .build();
                    revisionRepository.save(revision);

                    // Khởi tạo trạng thái xác nhận cho tất cả phòng ban
                    List<Department> departments = departmentRepository.findByTenantId(tenantId);
                    for (Department dept : departments) {
                        TimesheetDeptConfirmation conf = TimesheetDeptConfirmation.builder()
                                .tenantId(tenantId)
                                .periodId(period.getId())
                                .revisionNumber(1)
                                .departmentId(dept.getId())
                                .status(com.attendance.enums.TimesheetDeptConfirmationStatus.PENDING)
                                .build();
                        confirmationRepository.save(conf);
                    }

                    return period;
                });
    }

    @Transactional
    public TimesheetDeptConfirmation confirmDepartment(Long tenantId, Long periodId, Long departmentId, User operator, String note) {
        TimesheetPeriod period = periodRepository.findByTenantIdAndId(tenantId, periodId)
                .orElseThrow(() -> new AppException(ErrorCode.REQ_NOT_FOUND, "Không tìm thấy kỳ bảng công"));

        if (com.attendance.enums.TimesheetPeriodStatus.LOCKED.matches(period.getStatus())) {
            throw new AppException(ErrorCode.VAL_INVALID_INPUT, "Kỳ bảng công đã bị khóa, không thể xác nhận thêm");
        }

        TimesheetDeptConfirmation conf = confirmationRepository
                .findByTenantIdAndPeriodIdAndRevisionNumberAndDepartmentId(tenantId, periodId, period.getCurrentRevision(), departmentId)
                .orElseGet(() -> TimesheetDeptConfirmation.builder()
                        .tenantId(tenantId)
                        .periodId(periodId)
                        .revisionNumber(period.getCurrentRevision())
                        .departmentId(departmentId)
                        .build());

        conf.setStatus(com.attendance.enums.TimesheetDeptConfirmationStatus.CONFIRMED);
        conf.setConfirmedBy(operator != null ? operator.getId() : null);
        conf.setConfirmedAt(LocalDateTime.now());
        conf.setNote(note);

        TimesheetDeptConfirmation saved = confirmationRepository.save(conf);

        auditLogService.record("CONFIRM_TIMESHEET_DEPT", "TimesheetDeptConfirmation", saved.getId(), operator,
                "PENDING", "CONFIRMED on dept " + departmentId);

        return saved;
    }

    @Transactional
    public TimesheetDeptConfirmation rejectDepartment(Long tenantId, Long periodId, Long departmentId, User operator, String note) {
        TimesheetPeriod period = periodRepository.findByTenantIdAndId(tenantId, periodId)
                .orElseThrow(() -> new AppException(ErrorCode.REQ_NOT_FOUND, "Không tìm thấy kỳ bảng công"));

        if (com.attendance.enums.TimesheetPeriodStatus.LOCKED.matches(period.getStatus())) {
            throw new AppException(ErrorCode.VAL_INVALID_INPUT, "Kỳ bảng công đã bị khóa");
        }

        TimesheetDeptConfirmation conf = confirmationRepository
                .findByTenantIdAndPeriodIdAndRevisionNumberAndDepartmentId(tenantId, periodId, period.getCurrentRevision(), departmentId)
                .orElseGet(() -> TimesheetDeptConfirmation.builder()
                        .tenantId(tenantId)
                        .periodId(periodId)
                        .revisionNumber(period.getCurrentRevision())
                        .departmentId(departmentId)
                        .build());

        conf.setStatus(com.attendance.enums.TimesheetDeptConfirmationStatus.REJECTED);
        conf.setConfirmedBy(operator != null ? operator.getId() : null);
        conf.setConfirmedAt(LocalDateTime.now());
        conf.setNote(note);

        TimesheetDeptConfirmation saved = confirmationRepository.save(conf);

        auditLogService.record("REJECT_TIMESHEET_DEPT", "TimesheetDeptConfirmation", saved.getId(), operator,
                "PENDING", "REJECTED on dept " + departmentId + ": " + note);

        return saved;
    }

    @Transactional
    public TimesheetPeriod lockCompany(Long tenantId, Long periodId, User operator) {
        TimesheetPeriod period = periodRepository.findByTenantIdAndId(tenantId, periodId)
                .orElseThrow(() -> new AppException(ErrorCode.REQ_NOT_FOUND, "Không tìm thấy kỳ bảng công"));

        if (com.attendance.enums.TimesheetPeriodStatus.LOCKED.matches(period.getStatus())) {
            throw new AppException(ErrorCode.VAL_INVALID_INPUT, "Kỳ bảng công này đã được khóa trước đó!");
        }

        List<Department> departments = departmentRepository.findByTenantId(tenantId);
        List<TimesheetDeptConfirmation> confirmations = confirmationRepository
                .findByTenantIdAndPeriodIdAndRevisionNumber(tenantId, periodId, period.getCurrentRevision());

        Map<Long, com.attendance.enums.TimesheetDeptConfirmationStatus> statusMap = new HashMap<>();
        for (TimesheetDeptConfirmation c : confirmations) {
            statusMap.put(c.getDepartmentId(), c.getStatus());
        }

        List<String> unconfirmedDepts = new ArrayList<>();
        for (Department dept : departments) {
            com.attendance.enums.TimesheetDeptConfirmationStatus status = statusMap.get(dept.getId());
            if (!com.attendance.enums.TimesheetDeptConfirmationStatus.CONFIRMED.matches(status)) {
                unconfirmedDepts.add(dept.getDepartmentName() != null ? dept.getDepartmentName() : "Dept#" + dept.getId());
            }
        }

        if (!unconfirmedDepts.isEmpty()) {
            throw new AppException(ErrorCode.VAL_INVALID_INPUT,
                    "Không thể khóa bảng công! Còn " + unconfirmedDepts.size() + " phòng ban chưa xác nhận hoặc bị từ chối: " +
                            String.join(", ", unconfirmedDepts));
        }

        period.setStatus(com.attendance.enums.TimesheetPeriodStatus.LOCKED);
        period.setLockedAt(LocalDateTime.now());
        period.setLockedBy(operator != null ? operator.getId() : null);
        periodRepository.save(period);

        TimesheetRevision revision = revisionRepository
                .findByTenantIdAndPeriodIdAndRevisionNumber(tenantId, periodId, period.getCurrentRevision())
                .orElseGet(() -> TimesheetRevision.builder()
                        .tenantId(tenantId)
                        .periodId(periodId)
                        .revisionNumber(period.getCurrentRevision())
                        .build());

        revision.setStatus(com.attendance.enums.TimesheetRevisionStatus.LOCKED);
        revision.setLockedAt(LocalDateTime.now());
        revision.setLockedBy(operator != null ? operator.getId() : null);
        revision.setContentHash(generateRevisionHash(tenantId, periodId, period.getCurrentRevision()));
        revisionRepository.save(revision);

        // Sinh bản chụp dữ liệu công tổng hợp (TimesheetLines)
        snapshotTimesheetLines(tenantId, periodId, period.getCurrentRevision(), period.getMonth(), period.getYear());

        auditLogService.record("LOCK_TIMESHEET_COMPANY", "TimesheetPeriod", period.getId(), operator,
                "OPEN", "LOCKED with revision " + period.getCurrentRevision());

        return period;
    }

    @Transactional
    public TimesheetPeriod unlock(Long tenantId, Long periodId, User operator) {
        TimesheetPeriod period = periodRepository.findByTenantIdAndId(tenantId, periodId)
                .orElseThrow(() -> new AppException(ErrorCode.REQ_NOT_FOUND, "Không tìm thấy kỳ bảng công"));

        if (!com.attendance.enums.TimesheetPeriodStatus.LOCKED.matches(period.getStatus())) {
            throw new AppException(ErrorCode.VAL_INVALID_INPUT, "Chỉ có thể mở lại kỳ bảng công đang bị khóa!");
        }

        // Kiểm tra xem kỳ này đã được chi trả tiền lương chưa
        Optional<PayrollPeriod> payrollPeriodOpt = payrollPeriodRepository.findByTenantIdAndMonthAndYear(
                tenantId, period.getMonth(), period.getYear());
        if (payrollPeriodOpt.isPresent()) {
            Optional<BankDisbursementOrder> orderOpt = disbursementOrderRepository.findByTenantIdAndPeriodId(
                    tenantId, payrollPeriodOpt.get().getId());
            if (orderOpt.isPresent()) {
                com.attendance.enums.DisbursementOrderStatus disbStatus = orderOpt.get().getStatus();
                if (com.attendance.enums.DisbursementOrderStatus.SUCCESS.matches(disbStatus) || com.attendance.enums.DisbursementOrderStatus.PROCESSING.matches(disbStatus)) {
                    throw new AppException(ErrorCode.AUTH_FORBIDDEN,
                            "Không thể mở lại bảng công! Lệnh chi lương cho kỳ này đã hoặc đang được giải ngân.");
                }
            }
        }

        int nextRevision = period.getCurrentRevision() + 1;
        period.setCurrentRevision(nextRevision);
        period.setStatus(com.attendance.enums.TimesheetPeriodStatus.REOPENED);
        period.setLockedAt(null);
        period.setLockedBy(null);
        periodRepository.save(period);

        // Tạo revision mới ở trạng thái DRAFT
        TimesheetRevision newRevision = TimesheetRevision.builder()
                .tenantId(tenantId)
                .periodId(periodId)
                .revisionNumber(nextRevision)
                .status(com.attendance.enums.TimesheetRevisionStatus.DRAFT)
                .build();
        revisionRepository.save(newRevision);

        // Khởi tạo các bản ghi confirmation PENDING cho revision mới
        List<Department> departments = departmentRepository.findByTenantId(tenantId);
        for (Department dept : departments) {
            TimesheetDeptConfirmation conf = TimesheetDeptConfirmation.builder()
                    .tenantId(tenantId)
                    .periodId(periodId)
                    .revisionNumber(nextRevision)
                    .departmentId(dept.getId())
                    .status(com.attendance.enums.TimesheetDeptConfirmationStatus.PENDING)
                    .build();
            confirmationRepository.save(conf);
        }

        auditLogService.record("UNLOCK_TIMESHEET_COMPANY", "TimesheetPeriod", period.getId(), operator,
                "LOCKED", "REOPENED new revision " + nextRevision);

        return period;
    }

    private void snapshotTimesheetLines(Long tenantId, Long periodId, Integer revisionNumber, Integer month, Integer year) {
        List<User> users = userRepository.findByTenantId(tenantId);
        for (User u : users) {
            TimesheetLine line = TimesheetLine.builder()
                    .tenantId(tenantId)
                    .periodId(periodId)
                    .revisionNumber(revisionNumber)
                    .userId(u.getId())
                    .departmentId(u.getDepartmentEntity() != null ? u.getDepartmentEntity().getId() : null)
                    .standardHours(BigDecimal.valueOf(176.0))
                    .actualHours(BigDecimal.valueOf(176.0))
                    .lateMinutes(0)
                    .earlyMinutes(0)
                    .leaveDays(BigDecimal.ZERO)
                    .otHours(BigDecimal.ZERO)
                    .build();
            lineRepository.save(line);
        }
    }

    private String generateRevisionHash(Long tenantId, Long periodId, Integer revisionNumber) {
        try {
            String raw = tenantId + ":" + periodId + ":" + revisionNumber + ":" + System.currentTimeMillis();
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

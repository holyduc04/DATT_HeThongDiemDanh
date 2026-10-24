package com.attendance.service;

import com.attendance.dto.SalaryAdvanceRequestDTO;
import com.attendance.dto.SalaryAdvanceResponseDTO;
import com.attendance.exception.AppException;
import com.attendance.enums.ErrorCode;
import com.attendance.enums.ApprovalStatus;
import com.attendance.model.SalaryAdvance;
import com.attendance.model.User;
import com.attendance.repository.SalaryAdvanceRepository;
import com.attendance.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class SalaryAdvanceService {

    private final SalaryAdvanceRepository salaryAdvanceRepository;
    private final UserRepository userRepository;
    private final DataScopeService dataScopeService;
    private final org.springframework.jdbc.core.JdbcTemplate jdbc;

    @Transactional
    public SalaryAdvanceResponseDTO createAdvance(User currentUser, SalaryAdvanceRequestDTO request) {
        requireOpenPayrollPeriod(request.getMonth(), request.getYear());
        User targetUser;
        if (request.getUserId() != null && !request.getUserId().equals(currentUser.getId())) {
            if (!dataScopeService.canAccessUser(request.getUserId(), "payroll:adjustment_create")) {
                throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Không có quyền tạo tạm ứng cho nhân viên này");
            }
            targetUser = userRepository.findById(request.getUserId())
                    .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));
        } else {
            targetUser = currentUser;
        }

        SalaryAdvance advance = SalaryAdvance.builder()
                .user(targetUser)
                .month(request.getMonth())
                .year(request.getYear())
                .amount(request.getAmount())
                .status(ApprovalStatus.PENDING)
                .reason(request.getReason())
                .build();

        SalaryAdvance saved = salaryAdvanceRepository.save(advance);
        log.info("Tạo yêu cầu tạm ứng lương thành công: ID={}, User={}, Amount={} cho kỳ {}/{}",
                saved.getId(), targetUser.getId(), saved.getAmount(), saved.getMonth(), saved.getYear());
        return SalaryAdvanceResponseDTO.fromEntity(saved, null);
    }

    @Transactional
    public SalaryAdvanceResponseDTO approveAdvance(Long advanceId, User approver) {
        SalaryAdvance advance = salaryAdvanceRepository.findById(advanceId)
                .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy yêu cầu tạm ứng!"));

        requirePendingAndOpenPayroll(advance);
        if (advance.getUser().getId().equals(approver.getId())) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Không được tự duyệt tạm ứng của mình");
        }
        advance.setStatus(ApprovalStatus.APPROVED);
        advance.setApprovedBy(approver.getId());
        advance.setApprovedAt(new Timestamp(System.currentTimeMillis()));

        SalaryAdvance saved = salaryAdvanceRepository.save(advance);
        log.info("Phê duyệt tạm ứng ID={} bởi User={}", advanceId, approver.getId());
        return SalaryAdvanceResponseDTO.fromEntity(saved, approver.getFullName());
    }

    @Transactional
    public SalaryAdvanceResponseDTO rejectAdvance(Long advanceId, User approver) {
        SalaryAdvance advance = salaryAdvanceRepository.findById(advanceId)
                .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy yêu cầu tạm ứng!"));

        requirePendingAndOpenPayroll(advance);
        advance.setStatus(ApprovalStatus.REJECTED);
        advance.setApprovedBy(approver.getId());
        advance.setApprovedAt(new Timestamp(System.currentTimeMillis()));

        SalaryAdvance saved = salaryAdvanceRepository.save(advance);
        log.info("Từ chối tạm ứng ID={} bởi User={}", advanceId, approver.getId());
        return SalaryAdvanceResponseDTO.fromEntity(saved, approver.getFullName());
    }

    @Transactional(readOnly = true)
    public List<SalaryAdvanceResponseDTO> getAdvancesByMonthAndYear(Long tenantId, Integer month, Integer year,
            java.util.Collection<Long> visibleUserIds) {
        if (visibleUserIds.isEmpty()) return Collections.emptyList();
        List<SalaryAdvance> list = salaryAdvanceRepository.findByMonthAndYearAndUserIdIn(month, year, visibleUserIds);
        return mapToDTOList(list);
    }

    private void requirePendingAndOpenPayroll(SalaryAdvance advance) {
        if (advance.getStatus() != ApprovalStatus.PENDING) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Chỉ xử lý tạm ứng đang chờ duyệt");
        }
        requireOpenPayrollPeriod(advance.getMonth(), advance.getYear());
    }

    private void requireOpenPayrollPeriod(Integer month, Integer year) {
        jdbc.queryForObject("SELECT id FROM compensation_policy_locks WHERE id = 1 FOR UPDATE", Integer.class);
        Integer finalized = jdbc.queryForObject("""
                SELECT COUNT(*) FROM payroll_revisions r
                JOIN payroll_runs run ON run.id = r.run_id
                JOIN timesheet_periods p ON p.id = run.timesheet_period_id
                WHERE p.`month` = ? AND p.`year` = ? AND r.state IN ('APPROVED', 'PAID')
                """, Integer.class, month, year);
        if (finalized != null && finalized > 0) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Kỳ lương đã được duyệt; không thể đổi trạng thái tạm ứng của kỳ này");
        }
    }

    @Transactional(readOnly = true)
    public List<SalaryAdvanceResponseDTO> getMyAdvances(Long tenantId, Long userId) {
        List<SalaryAdvance> list = salaryAdvanceRepository.findByUserIdOrderByCreatedAtDesc(userId);
        return mapToDTOList(list);
    }

    @Transactional(readOnly = true)
    public Long getUserId(Long advanceId) {
        return salaryAdvanceRepository.findById(advanceId)
                .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy tạm ứng"))
                .getUser().getId();
    }

    private List<SalaryAdvanceResponseDTO> mapToDTOList(List<SalaryAdvance> list) {
        if (list == null || list.isEmpty()) return Collections.emptyList();

        Set<Long> approverIds = list.stream()
                .map(SalaryAdvance::getApprovedBy)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());

        Map<Long, String> approverNameMap = new HashMap<>();
        if (!approverIds.isEmpty()) {
            userRepository.findAllById(approverIds).forEach(u -> approverNameMap.put(u.getId(), u.getFullName()));
        }

        return list.stream()
                .map(a -> SalaryAdvanceResponseDTO.fromEntity(a, a.getApprovedBy() != null ? approverNameMap.get(a.getApprovedBy()) : null))
                .collect(Collectors.toList());
    }
}

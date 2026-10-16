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

    @Transactional
    public SalaryAdvanceResponseDTO createAdvance(User currentUser, SalaryAdvanceRequestDTO request) {
        User targetUser;
        if (request.getUserId() != null && !request.getUserId().equals(currentUser.getId())) {
            targetUser = userRepository.findById(request.getUserId())
                    .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));
        } else {
            targetUser = currentUser;
        }

        SalaryAdvance advance = SalaryAdvance.builder()
                .tenantId(targetUser.getTenantId() != null ? targetUser.getTenantId() : 1L)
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

        advance.setStatus(ApprovalStatus.REJECTED);
        advance.setApprovedBy(approver.getId());
        advance.setApprovedAt(new Timestamp(System.currentTimeMillis()));

        SalaryAdvance saved = salaryAdvanceRepository.save(advance);
        log.info("Từ chối tạm ứng ID={} bởi User={}", advanceId, approver.getId());
        return SalaryAdvanceResponseDTO.fromEntity(saved, approver.getFullName());
    }

    @Transactional(readOnly = true)
    public List<SalaryAdvanceResponseDTO> getAdvancesByMonthAndYear(Long tenantId, Integer month, Integer year) {
        List<SalaryAdvance> list = salaryAdvanceRepository.findByTenantIdAndMonthAndYear(tenantId, month, year);
        return mapToDTOList(list);
    }

    @Transactional(readOnly = true)
    public List<SalaryAdvanceResponseDTO> getMyAdvances(Long tenantId, Long userId) {
        List<SalaryAdvance> list = salaryAdvanceRepository.findByTenantIdAndUserIdOrderByCreatedAtDesc(tenantId, userId);
        return mapToDTOList(list);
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

package com.attendance.module.leave.service;

import com.attendance.module.leave.dto.LeaveTypeDTO;
import com.attendance.exception.AppException;
import com.attendance.enums.ErrorCode;
import com.attendance.module.leave.model.LeaveType;
import com.attendance.enums.AccountStatus;
import com.attendance.module.leave.repository.LeaveTypeRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class LeaveTypeService {

    private final LeaveTypeRepository leaveTypeRepository;

    public List<LeaveTypeDTO.Response> getAllLeaveTypes() {
        return leaveTypeRepository.findAll().stream()
                .map(this::fromEntity)
                .collect(Collectors.toList());
    }

    public List<LeaveTypeDTO.Response> getActiveLeaveTypes() {
        return leaveTypeRepository.findByStatus(AccountStatus.ACTIVE.value()).stream()
                .map(this::fromEntity)
                .collect(Collectors.toList());
    }

    public LeaveTypeDTO.Response getLeaveTypeById(Long id) {
        LeaveType entity = leaveTypeRepository.findById(id)
                .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy loại nghỉ phép với ID: " + id));
        return fromEntity(entity);
    }

    @Transactional
    public LeaveTypeDTO.Response createLeaveType(LeaveTypeDTO.Request request) {
        if (leaveTypeRepository.existsByTypeCode(request.getTypeCode().trim().toUpperCase())) {
            throw new AppException(ErrorCode.INVALID_REQUEST, "Mã loại nghỉ phép đã tồn tại: " + request.getTypeCode());
        }

        LeaveType leaveType = LeaveType.builder()
                .typeCode(request.getTypeCode().trim().toUpperCase())
                .typeName(request.getTypeName().trim())
                .isPaid(request.getIsPaid() != null ? request.getIsPaid() : true)
                .salaryRate(request.getSalaryRate())
                .deductAnnualLeave(request.getDeductAnnualLeave() != null ? request.getDeductAnnualLeave() : false)
                .requiresAttachment(request.getRequiresAttachment() != null ? request.getRequiresAttachment() : false)
                .maxDaysAllowed(request.getMaxDaysAllowed())
                .approvalTiers(request.getApprovalTiers() != null ? request.getApprovalTiers() : 1)
                .status(request.getStatus() != null ? AccountStatus.fromValue(request.getStatus()) : AccountStatus.ACTIVE)
                .build();

        LeaveType saved = leaveTypeRepository.save(leaveType);
        log.info("Them moi loai nghi phep: {} - {}", saved.getTypeCode(), saved.getTypeName());
        return fromEntity(saved);
    }

    @Transactional
    public LeaveTypeDTO.Response updateLeaveType(Long id, LeaveTypeDTO.Request request) {
        LeaveType existing = leaveTypeRepository.findById(id)
                .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy loại nghỉ phép với ID: " + id));

        if (leaveTypeRepository.existsByTypeCodeAndIdNot(request.getTypeCode().trim().toUpperCase(), id)) {
            throw new AppException(ErrorCode.INVALID_REQUEST, "Mã loại nghỉ phép đã được sử dụng: " + request.getTypeCode());
        }

        existing.setTypeCode(request.getTypeCode().trim().toUpperCase());
        existing.setTypeName(request.getTypeName().trim());
        if (request.getIsPaid() != null) {
            existing.setIsPaid(request.getIsPaid());
        }
        if (request.getSalaryRate() != null) {
            existing.setSalaryRate(request.getSalaryRate());
        }
        if (request.getDeductAnnualLeave() != null) {
            existing.setDeductAnnualLeave(request.getDeductAnnualLeave());
        }
        if (request.getRequiresAttachment() != null) {
            existing.setRequiresAttachment(request.getRequiresAttachment());
        }
        existing.setMaxDaysAllowed(request.getMaxDaysAllowed());
        if (request.getApprovalTiers() != null) {
            existing.setApprovalTiers(request.getApprovalTiers());
        }
        if (request.getStatus() != null) {
            existing.setStatus(AccountStatus.fromValue(request.getStatus()));
        }

        LeaveType updated = leaveTypeRepository.save(existing);
        log.info("Cap nhat loai nghi phep: ID {} - {}", updated.getId(), updated.getTypeName());
        return fromEntity(updated);
    }

    @Transactional
    public void deleteLeaveType(Long id) {
        LeaveType existing = leaveTypeRepository.findById(id)
                .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy loại nghỉ phép với ID: " + id));
        leaveTypeRepository.delete(existing);
        log.info("Xoa loai nghi phep: ID {} - {}", id, existing.getTypeName());
    }

    public LeaveTypeDTO.Response fromEntity(LeaveType entity) {
        return LeaveTypeDTO.Response.builder()
                .id(entity.getId())
                .typeCode(entity.getTypeCode())
                .typeName(entity.getTypeName())
                .isPaid(entity.getIsPaid())
                .salaryRate(entity.getSalaryRate())
                .deductAnnualLeave(entity.getDeductAnnualLeave())
                .requiresAttachment(entity.getRequiresAttachment())
                .maxDaysAllowed(entity.getMaxDaysAllowed())
                .approvalTiers(entity.getApprovalTiers())
                .status(entity.getStatus().value())
                .createdAt(entity.getCreatedAt())
                .updatedAt(entity.getUpdatedAt())
                .build();
    }
}

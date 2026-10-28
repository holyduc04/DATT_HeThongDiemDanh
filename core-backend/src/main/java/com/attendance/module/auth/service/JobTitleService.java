package com.attendance.module.auth.service;

import com.attendance.module.auth.dto.JobTitleDTO;
import com.attendance.exception.AppException;
import com.attendance.enums.ErrorCode;
import com.attendance.module.auth.model.JobTitle;
import com.attendance.enums.UserRole;
import com.attendance.enums.AccountStatus;
import com.attendance.module.auth.repository.JobTitleRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class JobTitleService {

    private final JobTitleRepository jobTitleRepository;

    public List<JobTitleDTO.Response> getAllJobTitles() {
        return jobTitleRepository.findAllByOrderByLevelDesc().stream()
                .map(this::fromEntity)
                .collect(Collectors.toList());
    }

    public List<JobTitleDTO.Response> getActiveJobTitles() {
        return jobTitleRepository.findByStatusOrderByLevelDesc(AccountStatus.ACTIVE.value()).stream()
                .map(this::fromEntity)
                .collect(Collectors.toList());
    }

    public JobTitleDTO.Response getJobTitleById(Long id) {
        JobTitle entity = jobTitleRepository.findById(id)
                .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy chức danh với ID: " + id));
        return fromEntity(entity);
    }

    @Transactional
    public JobTitleDTO.Response createJobTitle(JobTitleDTO.Request request) {
        if (jobTitleRepository.existsByTitleCode(request.getTitleCode().trim())) {
            throw new AppException(ErrorCode.INVALID_REQUEST, "Mã chức danh đã tồn tại: " + request.getTitleCode());
        }

        JobTitle jobTitle = JobTitle.builder()
                .titleCode(request.getTitleCode().trim().toUpperCase())
                .titleName(request.getTitleName().trim())
                .level(request.getLevel() != null ? request.getLevel() : 1)
                .defaultRole(request.getDefaultRole() != null
                        ? UserRole.fromValue(request.getDefaultRole()).value()
                        : UserRole.EMPLOYEE.value())
                .description(request.getDescription())
                .status(request.getStatus() != null ? AccountStatus.fromValue(request.getStatus()) : AccountStatus.ACTIVE)
                .build();

        JobTitle saved = jobTitleRepository.save(jobTitle);
        log.info("Khoi tao chuc danh moi: {} - {}", saved.getTitleCode(), saved.getTitleName());
        return fromEntity(saved);
    }

    @Transactional
    public JobTitleDTO.Response updateJobTitle(Long id, JobTitleDTO.Request request) {
        JobTitle existing = jobTitleRepository.findById(id)
                .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy chức danh với ID: " + id));

        if (jobTitleRepository.existsByTitleCodeAndIdNot(request.getTitleCode().trim(), id)) {
            throw new AppException(ErrorCode.INVALID_REQUEST, "Mã chức danh đã được sử dụng bởi vị trí khác: " + request.getTitleCode());
        }

        existing.setTitleCode(request.getTitleCode().trim().toUpperCase());
        existing.setTitleName(request.getTitleName().trim());
        existing.setLevel(request.getLevel() != null ? request.getLevel() : existing.getLevel());
        if (request.getDefaultRole() != null) {
            existing.setDefaultRole(request.getDefaultRole());
        }
        existing.setDescription(request.getDescription());
        if (request.getStatus() != null) {
            existing.setStatus(AccountStatus.fromValue(request.getStatus()));
        }

        JobTitle updated = jobTitleRepository.save(existing);
        log.info("Cap nhat chuc danh: ID {} - {}", updated.getId(), updated.getTitleName());
        return fromEntity(updated);
    }

    @Transactional
    public void deleteJobTitle(Long id) {
        JobTitle existing = jobTitleRepository.findById(id)
                .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy chức danh với ID: " + id));
        jobTitleRepository.delete(existing);
        log.info("Xoa chuc danh: ID {} - {}", id, existing.getTitleName());
    }

    public JobTitleDTO.Response fromEntity(JobTitle entity) {
        return JobTitleDTO.Response.builder()
                .id(entity.getId())
                .titleCode(entity.getTitleCode())
                .titleName(entity.getTitleName())
                .level(entity.getLevel())
                .defaultRole(entity.getDefaultRole())
                .description(entity.getDescription())
                .status(entity.getStatus().value())
                .createdAt(entity.getCreatedAt())
                .updatedAt(entity.getUpdatedAt())
                .build();
    }
}

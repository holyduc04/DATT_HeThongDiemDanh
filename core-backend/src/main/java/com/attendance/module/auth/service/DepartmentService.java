package com.attendance.module.auth.service;

import com.attendance.module.auth.dto.DepartmentMemberItem;
import com.attendance.module.auth.dto.DepartmentRequestDTO;
import com.attendance.module.auth.dto.DepartmentResponseDTO;
import com.attendance.module.auth.dto.UserResponseDTO;
import com.attendance.exception.AppException;
import com.attendance.enums.ErrorCode;
import com.attendance.module.auth.model.Branch;
import com.attendance.module.auth.model.Department;
import com.attendance.enums.AccountStatus;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.BranchRepository;
import com.attendance.module.auth.repository.DepartmentRepository;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.auth.service.DataScopeService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class DepartmentService {

    private final DepartmentRepository departmentRepository;
    private final BranchRepository branchRepository;
    private final UserRepository userRepository;
    private final AuthenticatedUserService authenticatedUserService;
    private final DataScopeService dataScopeService;

    private Long getCurrentTenantId() {
        User user = authenticatedUserService.getCurrentUser();
        if (user == null) throw new IllegalStateException("Tài khoản không hợp lệ");
        return 1L;
    }

    public List<DepartmentResponseDTO> getAllDepartments() {
        Long tenantId = getCurrentTenantId();
        return departmentRepository.findAll().stream()
                .map(this::fromEntity)
                .collect(Collectors.toList());
    }

    public List<DepartmentResponseDTO> getActiveDepartments() {
        Long tenantId = getCurrentTenantId();
        return departmentRepository.findByStatus(AccountStatus.ACTIVE).stream()
                .map(this::fromEntity)
                .collect(Collectors.toList());
    }

    public List<DepartmentResponseDTO> getDepartmentsByBranch(Long branchId) {
        Long tenantId = getCurrentTenantId();
        branchRepository.findById(branchId)
                .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy chi nhánh với ID: " + branchId));

        List<Department> list = branchId != null ? departmentRepository.findByBranchIdAndStatus(branchId, AccountStatus.ACTIVE) : List.of();
        return list.stream()
                .map(this::fromEntity)
                .collect(Collectors.toList());
    }

    public DepartmentResponseDTO getDepartmentById(Long id) {
        Department dept = getDepartmentEntityById(id);
        return fromEntity(dept);
    }

    public Department getDepartmentEntityById(Long id) {
        Long tenantId = getCurrentTenantId();
        return departmentRepository.findById(id)
                .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy phòng ban với ID: " + id));
    }

    @Transactional
    public DepartmentResponseDTO createDepartment(DepartmentRequestDTO request) {
        Long tenantId = getCurrentTenantId();

        if (request.getDepartmentCode() != null && departmentRepository.existsByDepartmentCode(request.getDepartmentCode().trim().toUpperCase())) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Mã phòng ban đã tồn tại: " + request.getDepartmentCode());
        }

        Branch branch = null;
        if (request.getBranchId() != null) {
            branch = branchRepository.findById(request.getBranchId())
                    .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy chi nhánh với ID: " + request.getBranchId()));
        }

        User manager = null;
        if (request.getManagerId() != null) {
            manager = userRepository.findById(request.getManagerId())
                    .filter(u -> Objects.equals(1L, tenantId))
                    .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND, "Không tìm thấy trưởng phòng với ID: " + request.getManagerId()));
        }

        Department parent = null;
        if (request.getParentId() != null) {
            parent = departmentRepository.findById(request.getParentId())
                    .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy phòng ban cấp trên với ID: " + request.getParentId()));
        }

        Department department = Department.builder()
                .departmentCode(request.getDepartmentCode().trim().toUpperCase())
                .departmentName(request.getDepartmentName().trim())
                .domain(request.getDomain() != null ? request.getDomain().trim().toUpperCase() : null)
                .description(request.getDescription())
                .branch(branch)
                .manager(manager)
                .parent(parent)
                .status(request.getStatus() != null ? AccountStatus.fromValue(request.getStatus()) : AccountStatus.ACTIVE)
                .build();

        Department saved = departmentRepository.save(department);
        log.info("Created department: {} - {}", saved.getDepartmentCode(), saved.getDepartmentName());
        return fromEntity(saved);
    }

    @Transactional
    public DepartmentResponseDTO updateDepartment(Long id, DepartmentRequestDTO request) {
        Department department = getDepartmentEntityById(id);
        Long tenantId = getCurrentTenantId();

        if (request.getDepartmentCode() != null) {
            String newCode = request.getDepartmentCode().trim().toUpperCase();
            if (departmentRepository.existsByDepartmentCodeAndIdNot(newCode, id)) {
                throw new AppException(ErrorCode.VALIDATION_FAILED, "Mã phòng ban đã tồn tại: " + newCode);
            }
            department.setDepartmentCode(newCode);
        }

        if (request.getDepartmentName() != null && !request.getDepartmentName().isBlank()) {
            department.setDepartmentName(request.getDepartmentName().trim());
        }

        if (request.getDescription() != null) {
            department.setDescription(request.getDescription().trim());
        }

        if (request.getDomain() != null) {
            department.setDomain(request.getDomain().trim().toUpperCase());
        }

        if (request.getBranchId() != null) {
            Branch branch = branchRepository.findById(request.getBranchId())
                    .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy chi nhánh với ID: " + request.getBranchId()));
            department.setBranch(branch);
        }

        if (request.getManagerId() != null) {
            User manager = userRepository.findById(request.getManagerId())
                    .filter(u -> Objects.equals(1L, tenantId))
                    .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND, "Không tìm thấy trưởng phòng với ID: " + request.getManagerId()));
            department.setManager(manager);
        }

        if (request.getParentId() != null) {
            if (request.getParentId().equals(id)) {
                throw new AppException(ErrorCode.VALIDATION_FAILED, "Phòng ban không thể là phòng ban cha của chính nó");
            }
            Department parent = departmentRepository.findById(request.getParentId())
                    .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy phòng ban cha với ID: " + request.getParentId()));
            department.setParent(parent);
        }

        if (request.getStatus() != null && !request.getStatus().isBlank()) {
            department.setStatus(AccountStatus.fromValue(request.getStatus()));
        }

        Department updated = departmentRepository.save(department);
        log.info("Updated department: {} - {}", updated.getDepartmentCode(), updated.getDepartmentName());
        return fromEntity(updated);
    }

    @Transactional
    public void deleteDepartment(Long id) {
        Department department = getDepartmentEntityById(id);
        department.setStatus(AccountStatus.INACTIVE);
        departmentRepository.save(department);
        log.info("Soft deleted department ID: {}", id);
    }

    @Transactional
    public DepartmentResponseDTO assignManager(Long departmentId, Long userId) {
        Department department = getDepartmentEntityById(departmentId);
        Long tenantId = getCurrentTenantId();
        User manager = userRepository.findById(userId)
                .filter(u -> Objects.equals(1L, tenantId))
                .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND, "Không tìm thấy nhân viên với ID: " + userId));
        department.setManager(manager);
        Department saved = departmentRepository.save(department);
        log.info("Assigned manager {} to department {}", manager.getEmail(), saved.getDepartmentCode());
        return fromEntity(saved);
    }

    public List<DepartmentMemberItem> getDepartmentMembers(Long departmentId) {
        getDepartmentEntityById(departmentId); // verify exists and belongs to tenant
        java.util.Set<Long> visibleUserIds = dataScopeService != null
                ? dataScopeService.visibleUserIds("user:read")
                : java.util.Collections.emptySet();
        if (visibleUserIds == null || visibleUserIds.isEmpty()) {
            return java.util.Collections.emptyList();
        }
        return userRepository.findByDepartmentEntityIdIn(List.of(departmentId)).stream()
                .filter(u -> visibleUserIds.contains(u.getId()))
                .map(u -> DepartmentMemberItem.builder()
                        .id(u.getId())
                        .fullName(u.getFullName())
                        .email(u.getEmail())
                        .shiftName(u.getShift() != null ? u.getShift().getShiftName() : null)
                        .status(u.getStatus() != null ? u.getStatus().value() : null)
                        .build())
                .collect(Collectors.toList());
    }

    public DepartmentResponseDTO fromEntity(Department dept) {
        if (dept == null) {
            return null;
        }

        long memberCount = userRepository.countByDepartmentEntityId(dept.getId());

        return DepartmentResponseDTO.builder()
                .id(dept.getId())
                .departmentCode(dept.getDepartmentCode())
                .departmentName(dept.getDepartmentName())
                .domain(dept.getDomain())
                .description(dept.getDescription())
                .branchId(dept.getBranch() != null ? dept.getBranch().getId() : null)
                .branchCode(dept.getBranch() != null ? dept.getBranch().getBranchCode() : null)
                .branchName(dept.getBranch() != null ? dept.getBranch().getBranchName() : null)
                .managerId(dept.getManager() != null ? dept.getManager().getId() : null)
                .managerName(dept.getManager() != null ? dept.getManager().getFullName() : null)
                .managerEmail(dept.getManager() != null ? dept.getManager().getEmail() : null)
                .parentId(dept.getParent() != null ? dept.getParent().getId() : null)
                .parentName(dept.getParent() != null ? dept.getParent().getDepartmentName() : null)
                .memberCount(memberCount)
                .status(dept.getStatus().value())
                .createdAt(dept.getCreatedAt())
                .updatedAt(dept.getUpdatedAt())
                .build();
    }
}
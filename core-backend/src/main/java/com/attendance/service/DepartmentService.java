package com.attendance.service;

import com.attendance.dto.DepartmentRequestDTO;
import com.attendance.dto.DepartmentResponseDTO;
import com.attendance.dto.UserResponseDTO;
import com.attendance.exception.AppException;
import com.attendance.exception.ErrorCode;
import com.attendance.model.Branch;
import com.attendance.model.Department;
import com.attendance.model.AccountStatus;
import com.attendance.model.User;
import com.attendance.repository.BranchRepository;
import com.attendance.repository.DepartmentRepository;
import com.attendance.repository.UserRepository;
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

    private Long getCurrentTenantId() {
        User user = authenticatedUserService.getCurrentUser();
        if (user == null || user.getTenantId() == null) {
            throw new IllegalStateException("Tài khoản chưa được gắn tenant");
        }
        return user.getTenantId();
    }

    public List<DepartmentResponseDTO> getAllDepartments() {
        Long tenantId = getCurrentTenantId();
        return departmentRepository.findByTenantId(tenantId).stream()
                .map(this::fromEntity)
                .collect(Collectors.toList());
    }

    public List<DepartmentResponseDTO> getActiveDepartments() {
        Long tenantId = getCurrentTenantId();
        return departmentRepository.findByTenantIdAndStatus(tenantId, AccountStatus.ACTIVE.value()).stream()
                .map(this::fromEntity)
                .collect(Collectors.toList());
    }

    public List<DepartmentResponseDTO> getDepartmentsByBranch(Long branchId) {
        Long tenantId = getCurrentTenantId();
        branchRepository.findByIdAndTenantId(branchId, tenantId)
                .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy chi nhánh với ID: " + branchId));

        return departmentRepository.findByTenantIdAndBranchId(tenantId, branchId).stream()
                .map(this::fromEntity)
                .collect(Collectors.toList());
    }

    public DepartmentResponseDTO getDepartmentById(Long id) {
        Department dept = getDepartmentEntityById(id);
        return fromEntity(dept);
    }

    public Department getDepartmentEntityById(Long id) {
        Long tenantId = getCurrentTenantId();
        return departmentRepository.findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy phòng ban với ID: " + id));
    }

    @Transactional
    public DepartmentResponseDTO createDepartment(DepartmentRequestDTO request) {
        Long tenantId = getCurrentTenantId();

        if (request.getDepartmentCode() != null && departmentRepository.existsByTenantIdAndDepartmentCode(tenantId, request.getDepartmentCode().trim().toUpperCase())) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Mã phòng ban đã tồn tại: " + request.getDepartmentCode());
        }

        Branch branch = null;
        if (request.getBranchId() != null) {
            branch = branchRepository.findByIdAndTenantId(request.getBranchId(), tenantId)
                    .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy chi nhánh với ID: " + request.getBranchId()));
        }

        User manager = null;
        if (request.getManagerId() != null) {
            manager = userRepository.findById(request.getManagerId())
                    .filter(u -> Objects.equals(u.getTenantId(), tenantId))
                    .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND, "Không tìm thấy trưởng phòng với ID: " + request.getManagerId()));
        }

        Department parent = null;
        if (request.getParentId() != null) {
            parent = departmentRepository.findByIdAndTenantId(request.getParentId(), tenantId)
                    .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy phòng ban cấp trên với ID: " + request.getParentId()));
        }

        Department department = Department.builder()
                .tenantId(tenantId)
                .departmentCode(request.getDepartmentCode().trim().toUpperCase())
                .departmentName(request.getDepartmentName().trim())
                .description(request.getDescription())
                .branch(branch)
                .manager(manager)
                .parent(parent)
                .status(request.getStatus() != null ? AccountStatus.fromValue(request.getStatus()).value() : AccountStatus.ACTIVE.value())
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
            if (departmentRepository.existsByTenantIdAndDepartmentCodeAndIdNot(tenantId, newCode, id)) {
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

        if (request.getBranchId() != null) {
            Branch branch = branchRepository.findByIdAndTenantId(request.getBranchId(), tenantId)
                    .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy chi nhánh với ID: " + request.getBranchId()));
            department.setBranch(branch);
        }

        if (request.getManagerId() != null) {
            User manager = userRepository.findById(request.getManagerId())
                    .filter(u -> Objects.equals(u.getTenantId(), tenantId))
                    .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND, "Không tìm thấy trưởng phòng với ID: " + request.getManagerId()));
            department.setManager(manager);
        }

        if (request.getParentId() != null) {
            if (request.getParentId().equals(id)) {
                throw new AppException(ErrorCode.VALIDATION_FAILED, "Phòng ban không thể là phòng ban cha của chính nó");
            }
            Department parent = departmentRepository.findByIdAndTenantId(request.getParentId(), tenantId)
                    .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy phòng ban cha với ID: " + request.getParentId()));
            department.setParent(parent);
        }

        if (request.getStatus() != null && !request.getStatus().isBlank()) {
            department.setStatus(AccountStatus.fromValue(request.getStatus()).value());
        }

        Department updated = departmentRepository.save(department);
        log.info("Updated department: {} - {}", updated.getDepartmentCode(), updated.getDepartmentName());
        return fromEntity(updated);
    }

    @Transactional
    public void deleteDepartment(Long id) {
        Department department = getDepartmentEntityById(id);
        department.setStatus(AccountStatus.INACTIVE.value());
        departmentRepository.save(department);
        log.info("Soft deleted department ID: {}", id);
    }

    @Transactional
    public DepartmentResponseDTO assignManager(Long departmentId, Long userId) {
        Department department = getDepartmentEntityById(departmentId);
        Long tenantId = getCurrentTenantId();
        User manager = userRepository.findById(userId)
                .filter(u -> Objects.equals(u.getTenantId(), tenantId))
                .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND, "Không tìm thấy nhân viên với ID: " + userId));
        department.setManager(manager);
        Department saved = departmentRepository.save(department);
        log.info("Assigned manager {} to department {}", manager.getEmail(), saved.getDepartmentCode());
        return fromEntity(saved);
    }

    public List<UserResponseDTO> getDepartmentMembers(Long departmentId) {
        getDepartmentEntityById(departmentId); // verify exists and belongs to tenant
        Long tenantId = getCurrentTenantId();
        return userRepository.findByTenantIdAndDepartmentEntityIdIn(tenantId, List.of(departmentId)).stream()
                .map(UserResponseDTO::fromEntity)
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
                .status(dept.getStatus())
                .createdAt(dept.getCreatedAt())
                .updatedAt(dept.getUpdatedAt())
                .build();
    }
}

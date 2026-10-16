package com.attendance.service;

import com.attendance.dto.CreateTenantRequestDTO;
import com.attendance.dto.TenantResponseDTO;
import com.attendance.dto.UpdateTenantRequestDTO;
import com.attendance.exception.AppException;
import com.attendance.enums.ErrorCode;
import com.attendance.enums.AccountStatus;
import com.attendance.model.Permission;
import com.attendance.model.SystemRole;
import com.attendance.model.Tenant;
import com.attendance.model.User;
import com.attendance.enums.UserRole;
import com.attendance.repository.PermissionRepository;
import com.attendance.repository.SystemRoleRepository;
import com.attendance.repository.TenantRepository;
import com.attendance.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Service
@RequiredArgsConstructor
public class TenantManagementService {

    private static final Logger log = LoggerFactory.getLogger(TenantManagementService.class);

    private final TenantRepository tenantRepository;
    private final UserRepository userRepository;
    private final SystemRoleRepository systemRoleRepository;
    private final PermissionRepository permissionRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuditLogService auditLogService;

    @Transactional(readOnly = true)
    public Page<TenantResponseDTO> getAllTenants(Pageable pageable, String search) {
        Page<Tenant> page;
        if (search != null && !search.isBlank()) {
            String trimmed = search.trim();
            page = tenantRepository.findByTenantNameContainingIgnoreCaseOrTenantCodeContainingIgnoreCase(trimmed, trimmed, pageable);
        } else {
            page = tenantRepository.findAll(pageable);
        }
        return page.map(TenantResponseDTO::fromEntity);
    }

    @Transactional(readOnly = true)
    public TenantResponseDTO getTenantById(Long id) {
        Tenant tenant = tenantRepository.findById(id)
                .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy doanh nghiệp"));

        Optional<User> adminOpt = userRepository.findByTenantId(tenant.getId()).stream()
                .filter(u -> UserRole.ADMIN.value().equalsIgnoreCase(u.getRole()))
                .findFirst();

        return adminOpt.map(admin -> TenantResponseDTO.fromEntityWithAdmin(tenant, admin.getEmail(), admin.getFullName()))
                .orElseGet(() -> TenantResponseDTO.fromEntity(tenant));
    }

    @Transactional
    public TenantResponseDTO createTenant(CreateTenantRequestDTO request, User actor) {
        if (request == null) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Dữ liệu yêu cầu không được để trống");
        }

        String formattedCode = request.getTenantCode().trim().toUpperCase();
        if (tenantRepository.existsByTenantCode(formattedCode)) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Mã doanh nghiệp đã tồn tại: " + formattedCode);
        }

        String email = request.getAdminEmail().trim().toLowerCase();
        if (userRepository.findByEmailIgnoreCase(email).isPresent()) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Email quản trị viên đã tồn tại: " + email);
        }

        // 1. Tạo và lưu Tenant mới
        Tenant tenant = new Tenant();
        tenant.setTenantCode(formattedCode);
        tenant.setTenantName(request.getTenantName().trim());
        tenant.setStatus(com.attendance.enums.TenantStatus.ACTIVE);
        Tenant savedTenant = tenantRepository.save(tenant);

        // 2. Khởi tạo các vai trò mặc định (RBAC System Roles) cho Tenant mới
        Map<String, SystemRole> defaultRoles = seedDefaultRolesForTenant(savedTenant.getId());

        // 3. Khởi tạo tài khoản Tenant Admin ban đầu
        String initialPassword = (request.getAdminPassword() != null && !request.getAdminPassword().isBlank())
                ? request.getAdminPassword().trim()
                : "Admin@123";

        String employeeCode = "ADM" + String.format("%04d", savedTenant.getId());
        if (userRepository.existsByEmployeeCode(employeeCode)) {
            employeeCode = "ADM" + savedTenant.getId() + "_" + (System.currentTimeMillis() % 1000);
            if (employeeCode.length() > 20) {
                employeeCode = employeeCode.substring(0, 20);
            }
        }

        SystemRole adminRole = defaultRoles.get("ROLE_ADMIN");
        Set<SystemRole> roles = new HashSet<>();
        if (adminRole != null) {
            roles.add(adminRole);
        }

        User tenantAdmin = User.builder()
                .tenantId(savedTenant.getId())
                .fullName(request.getAdminFullName().trim())
                .email(email)
                .password(passwordEncoder.encode(initialPassword))
                .role(UserRole.ADMIN.value())
                .status(AccountStatus.ACTIVE)
                .employeeCode(employeeCode)
                .mustChangePassword(true)
                .systemRoles(roles)
                .build();

        User savedAdmin = userRepository.save(tenantAdmin);

        // 4. Ghi Audit Log cho platform
        auditLogService.record("CREATE_TENANT", "Tenant", savedTenant.getId(), actor, null, savedTenant.getTenantCode());
        auditLogService.record("ASSIGN_TENANT_ADMIN", "User", savedAdmin.getId(), actor, null, savedAdmin.getEmail());

        log.info("Super Admin {} created new tenant {} with admin {}",
                actor != null ? actor.getEmail() : "SYSTEM", savedTenant.getTenantCode(), savedAdmin.getEmail());

        return TenantResponseDTO.fromEntityWithAdmin(savedTenant, savedAdmin.getEmail(), savedAdmin.getFullName());
    }

    @Transactional
    public TenantResponseDTO updateTenantStatus(Long id, String statusStr, User actor) {
        if (statusStr == null || statusStr.isBlank()) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Trạng thái không được để trống");
        }

        com.attendance.enums.TenantStatus normalizedStatus;
        try {
            normalizedStatus = com.attendance.enums.TenantStatus.fromValue(statusStr);
        } catch (IllegalArgumentException exception) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Trạng thái doanh nghiệp không hợp lệ");
        }

        Tenant tenant = tenantRepository.findById(id)
                .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy doanh nghiệp"));

        com.attendance.enums.TenantStatus oldStatus = tenant.getStatus();
        tenant.setStatus(normalizedStatus);
        Tenant updated = tenantRepository.save(tenant);

        auditLogService.record("UPDATE_TENANT_STATUS", "Tenant", updated.getId(), actor, oldStatus.value(), updated.getStatus().value());

        log.info("Tenant {} status updated from {} to {} by {}",
                updated.getId(), oldStatus, updated.getStatus(), actor != null ? actor.getEmail() : "SYSTEM");

        return TenantResponseDTO.fromEntity(updated);
    }

    @Transactional
    public TenantResponseDTO updateTenant(Long id, UpdateTenantRequestDTO request, User actor) {
        Tenant tenant = tenantRepository.findById(id)
                .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy doanh nghiệp"));

        String oldName = tenant.getTenantName();
        if (request != null && request.getTenantName() != null && !request.getTenantName().isBlank()) {
            tenant.setTenantName(request.getTenantName().trim());
        }
        Tenant updated = tenantRepository.save(tenant);

        auditLogService.record("UPDATE_TENANT", "Tenant", updated.getId(), actor, oldName, updated.getTenantName());

        return TenantResponseDTO.fromEntity(updated);
    }

    @Transactional
    public Map<String, SystemRole> seedDefaultRolesForTenant(Long tenantId) {
        Map<String, SystemRole> roleMap = new HashMap<>();

        Map<String, Set<String>> rolePermCodes = Map.of(
                "ROLE_ADMIN", Set.of(
                        "user:read", "user:create", "user:update", "user:delete",
                        "attendance:checkin", "attendance:read_all", "attendance:manual_checkout", "attendance:approve_remote",
                        "leave:read_all", "leave:approve",
                        "shift:read", "shift:write", "schedule:read", "schedule:assign",
                        "org:read", "org:write",
                        "audit:read", "role:manage", "system:config"
                ),
                "ROLE_EXECUTIVE", Set.of(
                        "user:read", "attendance:read_all", "leave:read_all", "schedule:read", "org:read",
                        "payroll:read_all", "payroll:approve", "payroll:lock", "payroll:export",
                        "audit:read"
                ),
                "ROLE_LINE_MANAGER", Set.of(
                        "user:read", "attendance:checkin", "attendance:read_own", "attendance:read_dept",
                        "attendance:manual_checkout", "attendance:approve_remote",
                        "leave:submit", "leave:read_own", "leave:approve",
                        "correction:submit", "correction:approve",
                        "shift:read", "schedule:read", "schedule:assign", "org:read",
                        "payroll:read_own"
                ),
                "ROLE_PAYROLL_OFFICER", Set.of(
                        "user:read", "attendance:read_all",
                        "payroll:read_own", "payroll:read_all", "payroll:calculate", "payroll:export"
                ),
                "ROLE_EMPLOYEE", Set.of(
                        "attendance:checkin", "attendance:read_own",
                        "leave:submit", "leave:read_own",
                        "correction:submit",
                        "shift:read", "schedule:read",
                        "payroll:read_own"
                )
        );

        Map<String, String> roleNames = Map.of(
                "ROLE_ADMIN", "Quản trị viên Hệ thống (IT Admin)",
                "ROLE_EXECUTIVE", "Ban Lãnh Đạo (Executive/Director)",
                "ROLE_LINE_MANAGER", "Quản lý Đơn vị (Line Manager)",
                "ROLE_PAYROLL_OFFICER", "Chuyên viên Tiền lương (C&B/Payroll)",
                "ROLE_EMPLOYEE", "Nhân viên Tiêu chuẩn (Employee)"
        );

        Map<String, String> roleDescs = Map.of(
                "ROLE_ADMIN", "Vận hành tài khoản, cấu hình phần mềm, phân quyền và kiểm toán",
                "ROLE_EXECUTIVE", "Xem toàn bộ báo cáo, giám sát vĩ mô, duyệt tối hậu và ký khóa sổ lương",
                "ROLE_LINE_MANAGER", "Phụ trách duyệt công, duyệt phép, xếp ca trong phạm vi phòng ban/chi nhánh",
                "ROLE_PAYROLL_OFFICER", "Tính toán bảng lương, kiểm tra đối soát số liệu công và xuất báo cáo",
                "ROLE_EMPLOYEE", "Chấm công cá nhân, theo dõi công, tạo đơn nghỉ phép/OT và xem phiếu lương"
        );

        for (Map.Entry<String, Set<String>> entry : rolePermCodes.entrySet()) {
            String roleCode = entry.getKey();
            Set<String> codes = entry.getValue();

            Set<Permission> perms = new HashSet<>(permissionRepository.findByCodeIn(codes));

            SystemRole systemRole = SystemRole.builder()
                    .tenantId(tenantId)
                    .roleCode(roleCode)
                    .roleName(roleNames.get(roleCode))
                    .description(roleDescs.get(roleCode))
                    .isSystemDefault(true)
                    .permissions(perms)
                    .build();

            SystemRole savedRole = systemRoleRepository.save(systemRole);
            roleMap.put(roleCode, savedRole);
        }

        return roleMap;
    }
}

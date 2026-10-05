package com.attendance.service;

import com.attendance.model.User;
import com.attendance.model.UserRole;
import com.attendance.repository.BranchRepository;
import com.attendance.repository.DepartmentRepository;
import com.attendance.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Resolves row-level visibility from the authenticated user. Controllers must
 * use this service instead of trusting userId/department query parameters.
 */
@Service
@RequiredArgsConstructor
public class DataScopeService {
    private final AuthenticatedUserService authenticatedUserService;
    private final UserRepository userRepository;
    private final DepartmentRepository departmentRepository;
    private final BranchRepository branchRepository;

    @Transactional(readOnly = true)
    public Set<Long> visibleUserIds() {
        User current = authenticatedUserService.getCurrentUser();
        Long tenantId = current.getTenantId();
        if (tenantId == null) {
            throw new IllegalStateException("Tài khoản chưa được gắn tenant");
        }

        UserRole role = UserRole.fromValue(current.getRole());
        if (role == UserRole.ADMIN || role == UserRole.EXECUTIVE) {
            return new LinkedHashSet<>(userRepository.findByTenantId(tenantId).stream().map(User::getId).toList());
        }

        Set<Long> ids = new LinkedHashSet<>();
        ids.add(current.getId());

        if (role == UserRole.MANAGER) {
            List<Long> branchRoots = branchRepository.findByTenantIdAndManagerId(tenantId, current.getId())
                    .stream().map(b -> b.getId()).toList();
            if (!branchRoots.isEmpty()) {
                List<Long> branches = branchRepository.findSubtreeIds(tenantId, branchRoots);
                ids.addAll(userRepository.findByTenantIdAndBranchIdIn(tenantId, branches)
                        .stream().map(User::getId).toList());
            } else {
                // Trưởng phòng chỉ được xem phòng trực tiếp của mình.
                // Quyền đi xuống đơn vị con chỉ thuộc lãnh đạo đơn vị cha ở scope tương ứng.
                List<Long> departmentIds = departmentRepository.findByTenantIdAndManagerId(tenantId, current.getId())
                        .stream().map(d -> d.getId()).toList();
                if (!departmentIds.isEmpty()) {
                    ids.addAll(userRepository.findByTenantIdAndDepartmentEntityIdIn(tenantId, departmentIds)
                            .stream().map(User::getId).toList());
                }
            }
        }
        return ids;
    }

    public boolean canAccessUser(Long userId) {
        return userId != null && visibleUserIds().contains(userId);
    }

    public Long currentTenantId() {
        Long tenantId = authenticatedUserService.getCurrentUser().getTenantId();
        if (tenantId == null) {
            throw new IllegalStateException("Tài khoản chưa được gắn tenant");
        }
        return tenantId;
    }
}

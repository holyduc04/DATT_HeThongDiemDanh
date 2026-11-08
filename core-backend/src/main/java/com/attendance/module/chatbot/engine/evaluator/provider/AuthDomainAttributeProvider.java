package com.attendance.module.chatbot.engine.evaluator.provider;

import com.attendance.module.auth.model.Department;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.BranchRepository;
import com.attendance.module.auth.repository.DepartmentRepository;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.chatbot.context.BusinessDomain;
import com.attendance.module.chatbot.engine.logic.AttributeKey;
import com.attendance.module.chatbot.engine.temporal.TimeWindow;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.*;

@Slf4j
@Component
public class AuthDomainAttributeProvider implements DomainAttributeProvider {

    private final UserRepository userRepository;
    private final DepartmentRepository departmentRepository;
    private final BranchRepository branchRepository;

    private static final Set<AttributeKey> SUPPORTED = Set.of(
            AttributeKey.USER_FULL_NAME,
            AttributeKey.USER_EMAIL,
            AttributeKey.JOB_TITLE,
            AttributeKey.DEPARTMENT_NAME,
            AttributeKey.BRANCH_NAME,
            AttributeKey.LINE_MANAGER,
            AttributeKey.BRANCH_MANAGER,
            AttributeKey.COMPANY_CEO
    );

    @Autowired
    public AuthDomainAttributeProvider(
            UserRepository userRepository,
            @Autowired(required = false) DepartmentRepository departmentRepository,
            @Autowired(required = false) BranchRepository branchRepository) {
        this.userRepository = userRepository;
        this.departmentRepository = departmentRepository;
        this.branchRepository = branchRepository;
    }

    @Override
    public BusinessDomain domain() {
        return BusinessDomain.AUTH;
    }

    @Override
    public Set<AttributeKey> supportedAttributes() {
        return SUPPORTED;
    }

    @Override
    public Object resolveAttribute(Long userId, AttributeKey attribute, TimeWindow window) {
        if (userId == null || userRepository == null) {
            return null;
        }

        User user = userRepository.findById(userId).orElse(null);
        if (user == null) {
            return null;
        }

        return switch (attribute) {
            case USER_FULL_NAME -> user.getFullName();
            case USER_EMAIL -> user.getEmail();
            case JOB_TITLE -> user.getJobTitle();
            case DEPARTMENT_NAME -> resolveDepartmentName(user);
            case BRANCH_NAME -> resolveBranchName(user);
            case LINE_MANAGER -> resolveLineManager(user);
            case BRANCH_MANAGER -> resolveBranchManager(user);
            case COMPANY_CEO -> resolveCompanyCeo();
            default -> null;
        };
    }

    private String resolveDepartmentName(User user) {
        if (user.getDepartmentEntity() != null && user.getDepartmentEntity().getDepartmentName() != null) {
            return user.getDepartmentEntity().getDepartmentName();
        }
        return user.getDepartment() != null ? user.getDepartment() : "Chưa phân bổ";
    }

    private String resolveBranchName(User user) {
        if (user.getBranch() != null) {
            return user.getBranch().getBranchName();
        }
        if (user.getDepartmentEntity() != null && user.getDepartmentEntity().getBranch() != null) {
            return user.getDepartmentEntity().getBranch().getBranchName();
        }
        return "Chưa phân bổ chi nhánh";
    }

    private String resolveLineManager(User user) {
        if (user.getDepartmentEntity() != null && user.getDepartmentEntity().getManager() != null
                && !Objects.equals(user.getDepartmentEntity().getManager().getId(), user.getId())) {
            return user.getDepartmentEntity().getManager().getFullName();
        }
        return "Chưa cập nhật";
    }

    private String resolveBranchManager(User user) {
        var branch = user.getBranch() != null ? user.getBranch()
                : user.getDepartmentEntity() != null ? user.getDepartmentEntity().getBranch() : null;
        return branch != null && branch.getManager() != null
                ? publicContact(branch.getManager()) : null;
    }

    private String resolveCompanyCeo() {
        if (userRepository == null) return null;
        List<User> ceos = userRepository.findByJobTitleEntity_TitleCodeIgnoreCase("CEO");
        if (ceos == null || ceos.isEmpty()) return null;
        return ceos.stream().map(this::publicContact).filter(Objects::nonNull)
                .reduce((a, b) -> a + "; " + b).orElse(null);
    }

    private String publicContact(User user) {
        if (user == null || user.getFullName() == null || user.getFullName().isBlank()) return null;
        String email = user.getEmail() != null && !user.getEmail().isBlank()
                ? ", email công vụ: " + user.getEmail() : "";
        String title = user.getJobTitle() != null && !user.getJobTitle().isBlank()
                ? ", chức danh: " + user.getJobTitle() : "";
        return user.getFullName() + email + title;
    }
}

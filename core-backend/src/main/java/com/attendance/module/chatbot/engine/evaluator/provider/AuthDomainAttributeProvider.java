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
    public List<AttributeDescriptor> getDescriptors() {
        return List.of(
                new AttributeDescriptor(
                        AttributeKey.USER_FULL_NAME,
                        domain(),
                        "Họ và tên",
                        List.of("họ tên", "tên", "danh tính"),
                        "Họ và tên đầy đủ của nhân sự",
                        (userId, window) -> resolveUserProperty(userId, User::getFullName)
                ),
                new AttributeDescriptor(
                        AttributeKey.USER_EMAIL,
                        domain(),
                        "Email công vụ",
                        List.of("email", "hòm thư", "mail công ty"),
                        "Địa chỉ email công vụ của nhân sự",
                        (userId, window) -> resolveUserProperty(userId, User::getEmail)
                ),
                new AttributeDescriptor(
                        AttributeKey.JOB_TITLE,
                        domain(),
                        "Chức danh / Vị trí",
                        List.of("chức vụ", "vị trí", "chức danh", "công việc"),
                        "Chức danh hoặc vị trí công việc của nhân sự",
                        (userId, window) -> resolveUserProperty(userId, User::getJobTitle)
                ),
                new AttributeDescriptor(
                        AttributeKey.DEPARTMENT_NAME,
                        domain(),
                        "Phòng ban",
                        List.of("phòng ban", "bộ phận", "đơn vị", "team"),
                        "Tên phòng ban hoặc bộ phận trực thuộc của nhân sự",
                        (userId, window) -> resolveUserProperty(userId, this::resolveDepartmentName)
                ),
                new AttributeDescriptor(
                        AttributeKey.BRANCH_NAME,
                        domain(),
                        "Chi nhánh",
                        List.of("chi nhánh", "cơ sở", "văn phòng"),
                        "Chi nhánh làm việc của nhân sự",
                        (userId, window) -> resolveUserProperty(userId, this::resolveBranchName)
                ),
                new AttributeDescriptor(
                        AttributeKey.LINE_MANAGER,
                        domain(),
                        "Quản lý trực tiếp",
                        List.of("quản lý", "sếp", "trưởng phòng", "leader"),
                        "Người quản lý hoặc trưởng phòng trực tiếp của nhân sự",
                        (userId, window) -> resolveUserProperty(userId, this::resolveLineManager)
                ),
                new AttributeDescriptor(
                        AttributeKey.BRANCH_MANAGER,
                        domain(),
                        "Giám đốc chi nhánh",
                        List.of("giám đốc chi nhánh", "người phụ trách chi nhánh", "lãnh đạo chi nhánh"),
                        "Người đứng đầu hoặc giám đốc phụ trách chi nhánh",
                        (userId, window) -> resolveUserProperty(userId, this::resolveBranchManager)
                ),
                new AttributeDescriptor(
                        AttributeKey.COMPANY_CEO,
                        domain(),
                        "Tổng giám đốc",
                        List.of("tổng giám đốc", "ceo", "lãnh đạo công ty"),
                        "Tổng giám đốc điều hành công ty",
                        (userId, window) -> resolveCompanyCeo()
                )
        );
    }

    private Object resolveUserProperty(Long userId, java.util.function.Function<User, Object> extractor) {
        if (userId == null || userRepository == null) return null;
        User user = userRepository.findById(userId).orElse(null);
        return user != null ? extractor.apply(user) : null;
    }

    @Override
    public Set<AttributeKey> supportedAttributes() {
        return SUPPORTED;
    }

    @Override
    public Object resolveAttribute(Long userId, AttributeKey attribute, TimeWindow window) {
        return DomainAttributeProvider.super.resolveAttribute(userId, attribute, window);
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

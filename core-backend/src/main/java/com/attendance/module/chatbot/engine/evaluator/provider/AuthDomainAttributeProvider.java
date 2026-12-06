package com.attendance.module.chatbot.engine.evaluator.provider;

import com.attendance.module.auth.model.Branch;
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
import java.util.stream.Collectors;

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
            AttributeKey.DEPARTMENT_CODE,
            AttributeKey.DEPARTMENT_DESCRIPTION,
            AttributeKey.DEPARTMENT_MANAGER,
            AttributeKey.DEPARTMENT_BRANCH,
            AttributeKey.DEPARTMENT_MEMBER_COUNT,
            AttributeKey.BRANCH_NAME,
            AttributeKey.BRANCH_ADDRESS,
            AttributeKey.BRANCH_MANAGER,
            AttributeKey.BRANCH_DEPARTMENTS,
            AttributeKey.LINE_MANAGER,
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
                // === DEPARTMENT VERTICAL ASPECTS ===
                new AttributeDescriptor(
                        AttributeKey.DEPARTMENT_NAME,
                        domain(),
                        "Phòng ban",
                        List.of("phòng ban", "bộ phận", "đơn vị", "team"),
                        "Tên phòng ban hoặc bộ phận trực thuộc của nhân sự",
                        (userId, window) -> resolveUserProperty(userId, this::resolveDepartmentName)
                ),
                new AttributeDescriptor(
                        AttributeKey.DEPARTMENT_CODE,
                        domain(),
                        "Mã phòng ban",
                        List.of("mã phòng ban", "mã bộ phận", "mã đơn vị"),
                        "Mã định danh của phòng ban trực thuộc",
                        (userId, window) -> resolveUserProperty(userId, this::resolveDepartmentCode)
                ),
                new AttributeDescriptor(
                        AttributeKey.DEPARTMENT_DESCRIPTION,
                        domain(),
                        "Chức năng phòng ban",
                        List.of("chức năng phòng ban", "nhiệm vụ phòng ban", "mô tả phòng ban", "phòng làm gì"),
                        "Chức năng, nhiệm vụ và mô tả công việc của phòng ban",
                        (userId, window) -> resolveUserProperty(userId, this::resolveDepartmentDescription)
                ),
                new AttributeDescriptor(
                        AttributeKey.DEPARTMENT_MANAGER,
                        domain(),
                        "Trưởng phòng",
                        List.of("trưởng phòng", "lãnh đạo phòng ban", "người đứng đầu phòng"),
                        "Trưởng phòng hoặc người phụ trách phòng ban",
                        (userId, window) -> resolveUserProperty(userId, this::resolveDepartmentManager)
                ),
                new AttributeDescriptor(
                        AttributeKey.DEPARTMENT_BRANCH,
                        domain(),
                        "Cơ sở trực thuộc phòng ban",
                        List.of("phòng thuộc chi nhánh nào", "cơ sở phòng ban", "chi nhánh của phòng"),
                        "Chi nhánh hoặc Trụ sở chính mà phòng ban trực thuộc",
                        (userId, window) -> resolveUserProperty(userId, this::resolveDepartmentBranch)
                ),
                new AttributeDescriptor(
                        AttributeKey.DEPARTMENT_MEMBER_COUNT,
                        domain(),
                        "Quân số phòng ban",
                        List.of("số lượng nhân sự phòng", "quân số phòng ban", "bao nhiêu người trong phòng"),
                        "Tổng số nhân sự thuộc phòng ban",
                        (userId, window) -> resolveUserProperty(userId, this::resolveDepartmentMemberCount)
                ),
                // === BRANCH VERTICAL ASPECTS ===
                new AttributeDescriptor(
                        AttributeKey.BRANCH_NAME,
                        domain(),
                        "Chi nhánh",
                        List.of("chi nhánh", "cơ sở", "văn phòng", "trụ sở"),
                        "Chi nhánh hoặc Trụ sở chính làm việc của nhân sự",
                        (userId, window) -> resolveUserProperty(userId, this::resolveBranchName)
                ),
                new AttributeDescriptor(
                        AttributeKey.BRANCH_ADDRESS,
                        domain(),
                        "Địa chỉ chi nhánh",
                        List.of("địa chỉ chi nhánh", "địa chỉ trụ sở", "địa chỉ văn phòng", "ở đâu"),
                        "Địa chỉ thực tế của chi nhánh hoặc trụ sở chính",
                        (userId, window) -> resolveUserProperty(userId, this::resolveBranchAddress)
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
                        AttributeKey.BRANCH_DEPARTMENTS,
                        domain(),
                        "Các phòng ban của chi nhánh",
                        List.of("phòng ban thuộc chi nhánh", "trụ sở chính có những phòng nào", "danh sách phòng ban chi nhánh"),
                        "Danh sách các phòng ban trực thuộc chi nhánh hoặc Trụ sở chính",
                        (userId, window) -> resolveUserProperty(userId, this::resolveBranchDepartments)
                ),
                // === MANAGEMENT & LEADERSHIP ===
                new AttributeDescriptor(
                        AttributeKey.LINE_MANAGER,
                        domain(),
                        "Quản lý trực tiếp",
                        List.of("quản lý", "sếp", "trưởng phòng", "leader"),
                        "Người quản lý hoặc trưởng phòng trực tiếp của nhân sự",
                        (userId, window) -> resolveUserProperty(userId, this::resolveLineManager)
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
        return DomainAttributeProvider.super.resolveAttribute(userId, attribute != null ? attribute.canonical() : null, window);
    }

    private Department resolveDepartmentEntity(User user) {
        if (user == null) return null;
        if (user.getDepartmentEntity() != null) {
            return user.getDepartmentEntity();
        }
        return null;
    }

    private Branch resolveBranchEntity(User user) {
        if (user == null) return null;
        if (user.getBranch() != null) {
            return user.getBranch();
        }
        return user.getDepartmentEntity() != null ? user.getDepartmentEntity().getBranch() : null;
    }

    private String resolveDepartmentName(User user) {
        if (user.getDepartmentEntity() != null && user.getDepartmentEntity().getDepartmentName() != null) {
            return user.getDepartmentEntity().getDepartmentName();
        }
        return user.getDepartment() != null ? user.getDepartment() : "Chưa phân bổ";
    }

    private String resolveDepartmentCode(User user) {
        Department dept = resolveDepartmentEntity(user);
        return dept != null && dept.getDepartmentCode() != null ? dept.getDepartmentCode() : null;
    }

    private String resolveDepartmentDescription(User user) {
        Department dept = resolveDepartmentEntity(user);
        if (dept == null) return null;
        if (dept.getDescription() != null && !dept.getDescription().isBlank()) {
            return dept.getDescription().trim();
        }
        return "Chưa cập nhật mô tả chức năng cho " + resolveDepartmentName(user);
    }

    private String resolveDepartmentManager(User user) {
        Department dept = resolveDepartmentEntity(user);
        return dept != null && dept.getManager() != null ? publicContact(dept.getManager()) : null;
    }

    private String resolveDepartmentBranch(User user) {
        Department dept = resolveDepartmentEntity(user);
        Branch branch = dept != null ? dept.getBranch() : resolveBranchEntity(user);
        if (branch == null) return "Chưa phân bổ chi nhánh";
        boolean isHq = Boolean.TRUE.equals(branch.getIsHeadquarters());
        return isHq ? branch.getBranchName() + " (Trụ sở chính)" : branch.getBranchName();
    }

    private Long resolveDepartmentMemberCount(User user) {
        Department dept = resolveDepartmentEntity(user);
        if (dept == null || dept.getId() == null || userRepository == null) return null;
        return userRepository.countByDepartmentEntityId(dept.getId());
    }

    private String resolveBranchName(User user) {
        Branch branch = resolveBranchEntity(user);
        if (branch != null) {
            return branch.getBranchName();
        }
        return "Chưa phân bổ chi nhánh";
    }

    private String resolveBranchAddress(User user) {
        Branch branch = resolveBranchEntity(user);
        return branch != null && branch.getAddress() != null && !branch.getAddress().isBlank()
                ? branch.getAddress().trim() : null;
    }

    private String resolveBranchDepartments(User user) {
        Branch branch = resolveBranchEntity(user);
        if (branch == null || branch.getId() == null || departmentRepository == null) return null;
        List<Department> depts = departmentRepository.findByBranchId(branch.getId());
        if (depts == null || depts.isEmpty()) return "Chưa có phòng ban trực thuộc";
        return depts.stream()
                .map(d -> d.getDepartmentName() + (d.getDepartmentCode() != null ? " (" + d.getDepartmentCode() + ")" : ""))
                .collect(Collectors.joining(", "));
    }

    private String resolveLineManager(User user) {
        if (user.getDepartmentEntity() != null && user.getDepartmentEntity().getManager() != null
                && !Objects.equals(user.getDepartmentEntity().getManager().getId(), user.getId())) {
            return user.getDepartmentEntity().getManager().getFullName();
        }
        return "Chưa cập nhật";
    }

    private String resolveBranchManager(User user) {
        Branch branch = resolveBranchEntity(user);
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

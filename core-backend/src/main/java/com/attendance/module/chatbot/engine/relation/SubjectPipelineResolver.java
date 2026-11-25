package com.attendance.module.chatbot.engine.relation;

import com.attendance.module.auth.model.Branch;
import com.attendance.module.auth.model.Department;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.BranchRepository;
import com.attendance.module.auth.repository.DepartmentRepository;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.auth.service.DataScopeService;
import com.attendance.module.chatbot.engine.context.ConversationEntityMemory;
import com.attendance.module.chatbot.engine.subject.*;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.text.Normalizer;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Bộ giải chuỗi quan hệ bắc cầu SubjectPipeline trong đồ thị tổ chức nhân sự:
 * Thực thi biến đổi tập hợp S_0 -> S_1 -> ... -> S_n (hỗ trợ N bước nhảy, tối đa MAX_HOPS = 5).
 */
@Slf4j
@Component
public class SubjectPipelineResolver {

    private final UserRepository userRepository;
    private final DepartmentRepository departmentRepository;
    private final BranchRepository branchRepository;
    private final DataScopeService dataScopeService;
    private ConversationEntityMemory conversationEntityMemory;

    public record PipelineResolutionResult(
            SubjectPipeline pipeline,
            Set<EntityRef> initialSeedEntities,
            Set<EntityRef> finalEntities,
            Set<Long> resolvedUserIds,
            String scopeDescription
    ) {}

    public SubjectPipelineResolver(
            UserRepository userRepository,
            DepartmentRepository departmentRepository,
            BranchRepository branchRepository,
            DataScopeService dataScopeService) {
        this(userRepository, departmentRepository, branchRepository, dataScopeService, new ConversationEntityMemory());
    }

    @Autowired
    public SubjectPipelineResolver(
            UserRepository userRepository,
            @Autowired(required = false) DepartmentRepository departmentRepository,
            @Autowired(required = false) BranchRepository branchRepository,
            @Autowired(required = false) DataScopeService dataScopeService,
            @Autowired(required = false) ConversationEntityMemory conversationEntityMemory) {
        this.userRepository = userRepository;
        this.departmentRepository = departmentRepository;
        this.branchRepository = branchRepository;
        this.dataScopeService = dataScopeService;
        this.conversationEntityMemory = conversationEntityMemory != null ? conversationEntityMemory : new ConversationEntityMemory();
    }

    public ConversationEntityMemory getConversationEntityMemory() {
        return conversationEntityMemory;
    }

    public DepartmentRepository getDepartmentRepository() {
        return departmentRepository;
    }

    public BranchRepository getBranchRepository() {
        return branchRepository;
    }

    public void setConversationEntityMemory(ConversationEntityMemory conversationEntityMemory) {
        if (conversationEntityMemory != null) {
            this.conversationEntityMemory = conversationEntityMemory;
        }
    }

    public PipelineResolutionResult resolve(SubjectPipeline pipeline, User currentUser) {
        if (pipeline == null || currentUser == null) {
            EntityRef selfRef = EntityRef.user(currentUser != null ? currentUser.getId() : 0L, currentUser != null ? currentUser.getFullName() : "");
            return new PipelineResolutionResult(
                    SubjectPipeline.self(),
                    Set.of(selfRef),
                    Set.of(selfRef),
                    currentUser != null ? Set.of(currentUser.getId()) : Collections.emptySet(),
                    "Bản thân"
            );
        }

        // Bước 1: Khởi tạo tập thực thể hạt giống (Seed Resolution)
        Set<EntityRef> currentEntities = resolveSeed(pipeline.seed(), currentUser);
        Set<EntityRef> initialSeedEntities = new LinkedHashSet<>(currentEntities);

        // Bước 2: Duyệt qua chuỗi quan hệ (Multi-hop Relation Traversal)
        List<RelationOp> steps = pipeline.steps();
        try {
            pipeline.relationConditions();
        } catch (IllegalArgumentException invalidRelation) {
            return new PipelineResolutionResult(pipeline, initialSeedEntities, Collections.emptySet(),
                    Collections.emptySet(), "Quan hệ truy vấn không hợp lệ");
        }
        int hops = Math.min(steps.size(), SubjectPipeline.MAX_HOPS);

        for (int i = 0; i < hops; i++) {
            RelationOp op = steps.get(i);
            currentEntities = applyRelation(currentEntities, op);
            if (currentEntities.isEmpty()) {
                log.debug("SubjectPipeline terminated early at step {}: {}", i, op);
                break;
            }
        }

        // Bước 3: Chuẩn hóa tập thực thể đích về Set<Long> resolvedUserIds
        Set<Long> resolvedUserIds = extractUserIds(currentEntities);
        String scopeDesc = describePipeline(pipeline, currentEntities);

        return new PipelineResolutionResult(
                pipeline,
                initialSeedEntities,
                currentEntities,
                resolvedUserIds,
                scopeDesc
        );
    }

    private Set<EntityRef> resolveSeed(SeedSpec seed, User currentUser) {
        Set<EntityRef> result = new LinkedHashSet<>();
        if (seed == null) {
            result.add(EntityRef.user(currentUser.getId(), currentUser.getFullName()));
            return result;
        }

        // Phân giải theo 2 trục trực giao GỐC: SeedOrigin & EntityType
        switch (seed.origin()) {
            case SELF -> result.add(EntityRef.user(currentUser.getId(), currentUser.getFullName()));

            case EXPLICIT_NAME -> {
                String filter = normalizeText(seed.nameFilter());
                if (!filter.isBlank()) {
                    if (seed.targetType() == EntityType.USER && userRepository != null) {
                        List<User> all = userRepository.findAll();
                        if (all != null) {
                            for (User u : all) {
                                boolean nameMatch = u.getFullName() != null && normalizeText(u.getFullName()).contains(filter);
                                boolean emailMatch = u.getEmail() != null && normalizeText(u.getEmail()).equals(filter);
                                if (nameMatch || emailMatch) {
                                    result.add(EntityRef.user(u.getId(), u.getFullName()));
                                }
                            }
                        }
                    } else if (seed.targetType() == EntityType.DEPARTMENT && departmentRepository != null) {
                        List<Department> allDepts = departmentRepository.findAll();
                        if (allDepts != null) {
                            String cleanTask = filter.replaceAll("^(?iu)(?:phòng|ban|bộ phận|bo phan|đơn vị)?\\s*(?:làm\\s+nhiệm\\s+vụ|nhiệm\\s+vụ|phụ\\s+trách|chức\\s+năng|làm\\s+về|chuyên\\s+về|trách\\s+nhiệm|vai\\s+trò)?\\s*", "").trim();
                            for (Department d : allDepts) {
                                String normName = d.getDepartmentName() != null ? normalizeText(d.getDepartmentName()) : "";
                                String normDomain = d.getDomain() != null ? normalizeText(d.getDomain()) : "";
                                String normCode = d.getDepartmentCode() != null ? normalizeText(d.getDepartmentCode()) : "";
                                String normDesc = d.getDescription() != null ? normalizeText(d.getDescription()) : "";

                                boolean matchesNameOrCode = normName.contains(filter) || normDomain.equals(filter) || normCode.equals(filter);
                                boolean matchesDesc = (!cleanTask.isEmpty() && normDesc.contains(cleanTask)) || normDesc.contains(filter);

                                // Hỗ trợ từ khóa nhiệm vụ chuyên biệt: ví dụ "tính lương" khớp với "tính toán bảng lương"
                                if (!matchesDesc && cleanTask.contains("tinh luong") && (normDesc.contains("bang luong") || normDesc.contains("luong"))) {
                                    matchesDesc = true;
                                }

                                if (matchesNameOrCode || matchesDesc) {
                                    result.add(EntityRef.department(d.getId(), d.getDepartmentName()));
                                }
                            }
                        }
                    } else if (seed.targetType() == EntityType.BRANCH && branchRepository != null) {
                        List<Branch> allBranches = branchRepository.findAll();
                        if (allBranches != null) {
                            for (Branch b : allBranches) {
                                if ((b.getBranchName() != null && normalizeText(b.getBranchName()).contains(filter))
                                        || (b.getBranchCode() != null && normalizeText(b.getBranchCode()).equals(filter))) {
                                    result.add(EntityRef.branch(b.getId(), b.getBranchName()));
                                }
                            }
                        }
                    }
                }
            }

            case AUTHORIZED_SCOPE -> {
                if (dataScopeService != null) {
                    try {
                        Set<Long> visible = dataScopeService.visibleUserIds("user:read");
                        if (visible != null && !visible.isEmpty() && userRepository != null) {
                            userRepository.findAllById(visible).forEach(u ->
                                    result.add(EntityRef.user(u.getId(), u.getFullName())));
                        }
                    } catch (Exception e) {
                        result.add(EntityRef.user(currentUser.getId(), currentUser.getFullName()));
                    }
                }
            }

            case ALL -> {
                result.add(EntityRef.tenant(1L, "Toàn công ty"));
            }

            case CONVERSATION_CONTEXT -> {
                if (conversationEntityMemory != null && currentUser != null) {
                    if (seed.targetType() == EntityType.DEPARTMENT) {
                        conversationEntityMemory.getSnapshot(currentUser.getId())
                                .map(ConversationEntityMemory.TurnSnapshot::resolvedDepartment)
                                .ifPresent(result::add);
                    } else if (seed.targetType() == EntityType.BRANCH) {
                        conversationEntityMemory.getSnapshot(currentUser.getId())
                                .map(ConversationEntityMemory.TurnSnapshot::resolvedBranch)
                                .ifPresent(result::add);
                    } else {
                        conversationEntityMemory.getSnapshot(currentUser.getId())
                                .map(ConversationEntityMemory.TurnSnapshot::resolvedUsers)
                                .ifPresent(result::addAll);
                    }
                }
            }
        }

        if (result.isEmpty()
                && seed.origin() != SeedOrigin.EXPLICIT_NAME
                && seed.origin() != SeedOrigin.CONVERSATION_CONTEXT) {
            result.add(EntityRef.user(currentUser.getId(), currentUser.getFullName()));
        }
        return result;
    }

    private Set<EntityRef> applyRelation(Set<EntityRef> sourceEntities, RelationOp op) {
        Set<EntityRef> next = new LinkedHashSet<>();
        boolean membersOfDepartments = op == RelationOp.MEMBERS
                && sourceEntities.stream().allMatch(ref -> ref.type() == EntityType.DEPARTMENT);
        List<User> allUsers = (op == RelationOp.MANAGER || op == RelationOp.BRANCH_MANAGER
                || op == RelationOp.DEPARTMENT
                || op == RelationOp.BRANCH || op == RelationOp.DEPARTMENTS || membersOfDepartments)
                ? Collections.emptyList() : (userRepository != null ? userRepository.findAll() : Collections.emptyList());

        for (EntityRef ref : sourceEntities) {
            switch (op) {
                case MANAGER -> {
                    if (ref.type() == EntityType.USER && userRepository != null) {
                        User u = userRepository.findById(ref.id()).orElse(null);
                        if (u != null && u.getDepartmentEntity() != null && u.getDepartmentEntity().getManager() != null) {
                            User mgr = u.getDepartmentEntity().getManager();
                            next.add(EntityRef.user(mgr.getId(), mgr.getFullName()));
                        }
                    } else if (ref.type() == EntityType.DEPARTMENT) {
                        boolean foundMgr = false;
                        if (departmentRepository != null) {
                            Optional<Department> dOpt = departmentRepository.findById(ref.id());
                            if (dOpt.isPresent() && dOpt.get().getManager() != null) {
                                User mgr = dOpt.get().getManager();
                                next.add(EntityRef.user(mgr.getId(), mgr.getFullName()));
                                foundMgr = true;
                            }
                        }
                        if (!foundMgr) log.debug("Department {} has no assigned manager", ref.id());
                    }
                }

                case SUBORDINATES -> {
                    if (ref.type() == EntityType.USER) {
                        Set<Long> managedDeptIds = new HashSet<>();
                        if (departmentRepository != null) {
                            List<Department> depts = departmentRepository.findAll();
                            if (depts != null) {
                                depts.stream()
                                        .filter(d -> d.getManager() != null && Objects.equals(d.getManager().getId(), ref.id()))
                                        .forEach(d -> managedDeptIds.add(d.getId()));
                            }
                        }
                        if (allUsers != null) {
                            for (User u : allUsers) {
                                if (u.getDepartmentEntity() != null
                                        && u.getDepartmentEntity().getManager() != null
                                        && Objects.equals(u.getDepartmentEntity().getManager().getId(), ref.id())) {
                                    managedDeptIds.add(u.getDepartmentEntity().getId());
                                }
                            }
                        }
                        if (allUsers != null) {
                            for (User u : allUsers) {
                                if (u.getDepartmentEntity() != null && managedDeptIds.contains(u.getDepartmentEntity().getId())
                                        && !Objects.equals(u.getId(), ref.id())) {
                                    next.add(EntityRef.user(u.getId(), u.getFullName()));
                                }
                            }
                        }
                    } else if (ref.type() == EntityType.DEPARTMENT) {
                        if (allUsers != null) {
                            for (User u : allUsers) {
                                if (u.getDepartmentEntity() != null && Objects.equals(u.getDepartmentEntity().getId(), ref.id())) {
                                    next.add(EntityRef.user(u.getId(), u.getFullName()));
                                }
                            }
                        }
                    }
                }

                case DEPARTMENT -> {
                    if (ref.type() == EntityType.USER && userRepository != null) {
                        User u = userRepository.findById(ref.id()).orElse(null);
                        if (u != null && u.getDepartmentEntity() != null) {
                            Department d = u.getDepartmentEntity();
                            next.add(EntityRef.department(d.getId(), d.getDepartmentName()));
                        }
                    }
                }

                case BRANCH -> {
                    if (ref.type() == EntityType.USER && userRepository != null) {
                        User u = userRepository.findById(ref.id()).orElse(null);
                        Branch b = u == null ? null : u.getBranch();
                        if (b == null && u != null && u.getDepartmentEntity() != null) {
                            b = u.getDepartmentEntity().getBranch();
                        }
                        if (b != null) {
                            next.add(EntityRef.branch(b.getId(), b.getBranchName()));
                        }
                    } else if (ref.type() == EntityType.DEPARTMENT) {
                        if (departmentRepository != null) {
                            departmentRepository.findById(ref.id()).ifPresent(d -> {
                                if (d.getBranch() != null) {
                                    next.add(EntityRef.branch(d.getBranch().getId(), d.getBranch().getBranchName()));
                                }
                            });
                        }
                    }
                }

                case BRANCH_MANAGER -> {
                    if (ref.type() == EntityType.BRANCH && branchRepository != null) {
                        branchRepository.findById(ref.id()).ifPresent(branch -> {
                            User manager = branch.getManager();
                            if (manager != null && manager.getId() != null) {
                                next.add(EntityRef.user(manager.getId(), manager.getFullName()));
                            }
                        });
                    }
                }

                case DEPARTMENTS -> {
                    if (ref.type() == EntityType.BRANCH && departmentRepository != null) {
                        departmentRepository.findAll().stream()
                                .filter(d -> d.getBranch() != null && Objects.equals(d.getBranch().getId(), ref.id()))
                                .forEach(d -> next.add(EntityRef.department(d.getId(), d.getDepartmentName())));
                    }
                }

                case MEMBERS -> {
                    if (ref.type() == EntityType.DEPARTMENT) {
                        List<User> members = userRepository != null ? userRepository.findByDepartmentEntityId(ref.id()) : null;
                        if ((members == null || members.isEmpty()) && userRepository != null) members = userRepository.findAll();
                        if (members != null) {
                            for (User u : members) {
                                if (u.getDepartmentEntity() != null && Objects.equals(u.getDepartmentEntity().getId(), ref.id())) {
                                    next.add(EntityRef.user(u.getId(), u.getFullName()));
                                }
                            }
                        }
                    } else if (ref.type() == EntityType.BRANCH) {
                        if (allUsers != null) {
                            for (User u : allUsers) {
                                boolean directBranch = u.getBranch() != null
                                        && Objects.equals(u.getBranch().getId(), ref.id());
                                boolean viaDepartment = u.getDepartmentEntity() != null
                                        && u.getDepartmentEntity().getBranch() != null
                                        && Objects.equals(u.getDepartmentEntity().getBranch().getId(), ref.id());
                                if (directBranch || viaDepartment) {
                                    next.add(EntityRef.user(u.getId(), u.getFullName()));
                                }
                            }
                        }
                        if (branchRepository != null) {
                            branchRepository.findById(ref.id()).ifPresent(branch -> {
                                User manager = branch.getManager();
                                if (manager != null && manager.getId() != null) {
                                    next.add(EntityRef.user(manager.getId(), manager.getFullName()));
                                }
                            });
                        }
                    } else if (ref.type() == EntityType.TENANT) {
                        if (allUsers != null) {
                            allUsers.forEach(u -> next.add(EntityRef.user(u.getId(), u.getFullName())));
                        }
                    }
                }

                case COLLEAGUES -> {
                    if (ref.type() == EntityType.USER) {
                        User u = findUserById(allUsers, ref.id());
                        if (u != null && u.getDepartmentEntity() != null) {
                            Long deptId = u.getDepartmentEntity().getId();
                            for (User col : allUsers) {
                                if (col.getDepartmentEntity() != null && Objects.equals(col.getDepartmentEntity().getId(), deptId)
                                        && !Objects.equals(col.getId(), ref.id())) {
                                    next.add(EntityRef.user(col.getId(), col.getFullName()));
                                }
                            }
                        }
                    }
                }
            }
        }
        return next;
    }

    private Set<Long> extractUserIds(Set<EntityRef> entities) {
        Set<Long> userIds = new LinkedHashSet<>();

        for (EntityRef ref : entities) {
            if (ref.type() == EntityType.USER) {
                userIds.add(ref.id());
            } else if (ref.type() == EntityType.DEPARTMENT) {
                List<User> members = userRepository != null ? userRepository.findByDepartmentEntityId(ref.id()) : null;
                if ((members == null || members.isEmpty()) && userRepository != null) members = userRepository.findAll();
                if (members != null) {
                    members.stream()
                            .filter(u -> u.getDepartmentEntity() != null && Objects.equals(u.getDepartmentEntity().getId(), ref.id()))
                            .forEach(u -> userIds.add(u.getId()));
                }
            } else if (ref.type() == EntityType.BRANCH) {
                if (userRepository != null) {
                    List<User> branchUsers = userRepository.findByBranchId(ref.id());
                    if (branchUsers != null) {
                        branchUsers.forEach(u -> userIds.add(u.getId()));
                    }
                    userRepository.findAll().stream()
                            .filter(u -> (u.getBranch() != null && Objects.equals(u.getBranch().getId(), ref.id()))
                                    || (u.getDepartmentEntity() != null && u.getDepartmentEntity().getBranch() != null
                                    && Objects.equals(u.getDepartmentEntity().getBranch().getId(), ref.id())))
                            .forEach(u -> userIds.add(u.getId()));
                }
                if (branchRepository != null) {
                    branchRepository.findById(ref.id()).ifPresent(branch -> {
                        User manager = branch.getManager();
                        if (manager != null && manager.getId() != null) {
                            userIds.add(manager.getId());
                        }
                    });
                }
            } else if (ref.type() == EntityType.TENANT) {
                if (userRepository != null) {
                    userRepository.findAll().forEach(u -> userIds.add(u.getId()));
                }
            }
        }
        return userIds;
    }

    private User findUserById(List<User> users, Long id) {
        if (id == null || users == null) return null;
        for (User u : users) {
            if (id.equals(u.getId())) return u;
        }
        return null;
    }

    private String describePipeline(SubjectPipeline pipeline, Set<EntityRef> currentEntities) {
        if (pipeline.steps().isEmpty() && pipeline.seed().origin() == SeedOrigin.SELF) {
            return "Bản thân";
        }
        if (pipeline.steps().contains(RelationOp.MANAGER)) {
            return "Quản lý trực tiếp (Trưởng phòng)";
        }
        if (pipeline.steps().contains(RelationOp.BRANCH_MANAGER)) {
            return "Giám đốc chi nhánh";
        }
        if (pipeline.steps().contains(RelationOp.SUBORDINATES)) {
            return "Nhân viên cấp dưới trực thuộc";
        }
        if (pipeline.steps().contains(RelationOp.COLLEAGUES)) {
            return "Đồng nghiệp cùng phòng ban";
        }
        if (pipeline.seed().origin() == SeedOrigin.ALL) {
            return "Toàn bộ nhân sự công ty";
        }
        if (pipeline.seed().origin() == SeedOrigin.EXPLICIT_NAME && pipeline.seed().targetType() == EntityType.DEPARTMENT) {
            return "Nhân sự phòng " + pipeline.seed().nameFilter();
        }
        if (!currentEntities.isEmpty()) {
            return currentEntities.stream().map(EntityRef::displayName).collect(Collectors.joining(", "));
        }
        return "Đối tượng truy vấn";
    }

    public static String normalizeText(String input) {
        if (input == null) return "";
        String nfd = Normalizer.normalize(input.toLowerCase().trim(), Normalizer.Form.NFD);
        return nfd.replaceAll("\\p{InCombiningDiacriticalMarks}+", "").replace("đ", "d");
    }
}

package com.attendance.module.chatbot.engine.tool;

import com.attendance.enums.AccountStatus;
import com.attendance.module.auth.model.Branch;
import com.attendance.module.auth.model.Department;
import com.attendance.module.auth.model.Permission;
import com.attendance.module.auth.model.PermissionGrant;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.BranchRepository;
import com.attendance.module.auth.repository.DepartmentRepository;
import com.attendance.module.auth.repository.PermissionGrantRepository;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.auth.service.DataScopeService;
import com.attendance.module.chatbot.engine.cache.QueryEmbeddingCache;
import com.attendance.module.chatbot.engine.context.ConversationEntityMemory;
import com.attendance.module.chatbot.engine.kg.GraphSecurityGate;
import com.attendance.module.chatbot.engine.schema.EntitySchemaRegistry;
import com.attendance.module.chatbot.engine.subject.EntityRef;
import com.attendance.module.chatbot.engine.subject.EntityType;
import com.attendance.module.chatbot.service.client.EmbeddingClient;
import com.attendance.module.chatbot.service.client.EmbeddingClientFactory;
import com.attendance.security.ResourceContext;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.text.Normalizer;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.regex.Pattern;

/**
 * Tiện ích dùng chung cho các ReAct Query Tool chuyên biệt:
 * chuẩn hóa tham số, kiểm quyền RBAC cứng ({@link DataScopeService}),
 * đối chiếu tên thực thể tiếng Việt và ghi nhớ {@link ConversationEntityMemory}.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ChatbotQuerySupport {

    public static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    public static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm");
    private static final Pattern COMBINING_MARKS = Pattern.compile("\\p{InCombiningDiacriticalMarks}+");

    private final ObjectMapper objectMapper;

    @Autowired(required = false)
    private UserRepository userRepository;

    @Autowired(required = false)
    private DepartmentRepository departmentRepository;

    @Autowired(required = false)
    private BranchRepository branchRepository;

    @Autowired(required = false)
    private PermissionGrantRepository permissionGrantRepository;

    @Autowired(required = false)
    private EmbeddingClientFactory embeddingClientFactory;

    @Autowired(required = false)
    private QueryEmbeddingCache queryEmbeddingCache;

    private final java.util.concurrent.ConcurrentHashMap<String, float[]> permissionVectorCache =
            new java.util.concurrent.ConcurrentHashMap<>();

    @Autowired(required = false)
    private DataScopeService dataScopeService;

    @Autowired(required = false)
    private EntitySchemaRegistry entitySchemaRegistry;

    @Autowired(required = false)
    private ConversationEntityMemory conversationEntityMemory;

    public Long parsePositiveLong(Object raw) {
        if (raw == null) return null;
        long val;
        if (raw instanceof Number n) {
            val = n.longValue();
        } else {
            try {
                String s = String.valueOf(raw).trim();
                if (s.isEmpty()) return null;
                val = Long.parseLong(s);
            } catch (Exception e) {
                return null;
            }
        }
        return val > 0 ? val : null;
    }

    public Integer parsePositiveInt(Object raw) {
        Long val = parsePositiveLong(raw);
        return val != null ? val.intValue() : null;
    }

    public String asString(Object raw) {
        if (raw == null) return null;
        String s = String.valueOf(raw).trim();
        return (s.isEmpty() || "null".equalsIgnoreCase(s)) ? null : s;
    }

    public boolean asBoolean(Object raw) {
        return Boolean.TRUE.equals(raw) || "true".equalsIgnoreCase(String.valueOf(raw));
    }

    public LocalDate parseDate(Object raw, LocalDate fallback) {
        String s = asString(raw);
        if (s == null) return fallback;
        try {
            return LocalDate.parse(s);
        } catch (Exception ignored) {
            return fallback;
        }
    }

    /** Trả về true nếu người dùng có truyền chuỗi ngày nhưng sai định dạng YYYY-MM-DD. */
    public boolean hasInvalidDate(Object raw) {
        String s = asString(raw);
        if (s == null) return false;
        try {
            LocalDate.parse(s);
            return false;
        } catch (Exception e) {
            return true;
        }
    }

    public String fold(String input) {
        if (input == null || input.isBlank()) return "";
        String norm = Normalizer.normalize(input.trim().toLowerCase(Locale.ROOT), Normalizer.Form.NFD);
        return COMBINING_MARKS.matcher(norm).replaceAll("").replace('đ', 'd').replaceAll("\\s+", " ").trim();
    }

    public String formatDayOfWeek(DayOfWeek dow) {
        if (dow == null) return "";
        return switch (dow) {
            case MONDAY -> "Thứ Hai";
            case TUESDAY -> "Thứ Ba";
            case WEDNESDAY -> "Thứ Tư";
            case THURSDAY -> "Thứ Năm";
            case FRIDAY -> "Thứ Sáu";
            case SATURDAY -> "Thứ Bảy";
            case SUNDAY -> "Chủ Nhật";
        };
    }

    @Autowired(required = false)
    private GraphSecurityGate graphSecurityGate;

    private GraphSecurityGate securityGate() {
        return graphSecurityGate != null ? graphSecurityGate : new GraphSecurityGate(dataScopeService, null);
    }

    public boolean canAccessPrivateUser(Long targetUserId, User currentUser, String permission) {
        return securityGate().canAccessPrivateUser(targetUserId, currentUser, permission);
    }

    public boolean canAccessPrivateUserAny(Long targetUserId, User currentUser, String... permissions) {
        return securityGate().canAccessPrivateUserAny(targetUserId, currentUser, permissions);
    }

    public boolean canAccessDepartment(Long departmentId, User currentUser, String permission) {
        return securityGate().canAccessDepartment(departmentId, currentUser, permission);
    }

    public boolean canAccessBranch(Long branchId, User currentUser, String permission) {
        return securityGate().canAccessBranch(branchId, currentUser, permission);
    }

    public boolean canAccessCompany(User currentUser, String permission) {
        return securityGate().canAccessCompany(currentUser, permission);
    }

    public List<User> resolveUsersInUnit(Long departmentId, Long branchId) {
        return resolveUsersInScope(null, departmentId, branchId);
    }

    public List<User> resolveUsersInScope(String scope, Long departmentId, Long branchId) {
        if (userRepository == null) return List.of();
        List<User> all = userRepository.findAll();
        boolean company = "COMPANY".equalsIgnoreCase(scope);
        List<User> out = new ArrayList<>();
        for (User u : all) {
            if (u == null || u.getId() == null) continue;
            if (company) {
                if (u.getStatus() == null || u.getStatus() == AccountStatus.ACTIVE) {
                    out.add(u);
                }
            } else if (departmentId != null) {
                if (u.getDepartmentEntity() != null && Objects.equals(u.getDepartmentEntity().getId(), departmentId)) {
                    out.add(u);
                }
            } else if (branchId != null) {
                Branch eff = resolveEffectiveBranch(u);
                if (eff != null && Objects.equals(eff.getId(), branchId)) {
                    out.add(u);
                }
            }
        }
        return out;
    }

    public record TargetResolution(
            String status,
            String message,
            User singleUser,
            String unitScope,
            Long departmentId,
            Long branchId,
            List<User> unitUsers
    ) {
        public boolean isOk() { return "OK".equals(status); }
        public boolean isPermissionDenied() { return "PERMISSION_DENIED".equals(status); }
        public boolean isUnit() { return unitUsers != null; }
    }

    /**
     * Phân giải đối tượng & kiểm tra RBAC cứng dùng chung cho mọi Query Tool:
     * - Không fallback ngầm về currentUser khi thiếu đối tượng.
     * - Không tự chọn người đầu tiên khi trùng tên.
     * - Hỗ trợ thống nhất cá nhân (self/userId/userName) và tập thể (scope=DEPARTMENT/BRANCH/COMPANY).
     */
    public TargetResolution resolveTarget(Map<String, Object> args, User currentUser, String permission) {
        Map<String, Object> safeArgs = args != null ? args : Map.of();
        boolean self = asBoolean(safeArgs.get("self"));
        Long userId = parsePositiveLong(safeArgs.get("userId"));
        String userName = asString(safeArgs.get("userName"));
        String scope = asString(safeArgs.get("scope"));
        Long departmentId = parsePositiveLong(safeArgs.get("departmentId"));
        Long branchId = parsePositiveLong(safeArgs.get("branchId"));
        String departmentName = asString(safeArgs.get("departmentName"));
        String branchName = asString(safeArgs.get("branchName"));

        boolean explicitUnitScope = scope != null && (
                "COMPANY".equalsIgnoreCase(scope)
                        || "DEPARTMENT".equalsIgnoreCase(scope)
                        || "BRANCH".equalsIgnoreCase(scope));

        // 1. Phạm vi tập thể (COMPANY / DEPARTMENT / BRANCH)
        if (explicitUnitScope
                || (!self && userId == null && userName == null
                && (departmentId != null || branchId != null || departmentName != null || branchName != null))) {
            String effectiveScope = explicitUnitScope ? scope.toUpperCase(Locale.ROOT)
                    : ((departmentId != null || departmentName != null) ? "DEPARTMENT" : "BRANCH");

            if ("DEPARTMENT".equals(effectiveScope) && departmentId == null && departmentName != null && departmentRepository != null) {
                List<Department> matchedDepts = departmentRepository.findAll().stream()
                        .filter(d -> matchesDepartmentName(d, departmentName))
                        .toList();
                if (matchedDepts.size() == 1) {
                    departmentId = matchedDepts.get(0).getId();
                } else if (matchedDepts.size() > 1) {
                    String candidates = matchedDepts.stream().limit(5)
                            .map(Department::getDepartmentName)
                            .collect(java.util.stream.Collectors.joining(", "));
                    return new TargetResolution("EMPTY",
                            "Tìm thấy nhiều phòng ban khớp '" + departmentName + "': " + candidates + ". Vui lòng chọn rõ phòng ban.",
                            null, effectiveScope, null, null, null);
                } else {
                    return new TargetResolution("EMPTY",
                            "Không tìm thấy phòng ban khớp với '" + departmentName + "'.",
                            null, effectiveScope, null, null, null);
                }
            }

            if ("BRANCH".equals(effectiveScope) && branchId == null && branchName != null && branchRepository != null) {
                List<Branch> matchedBranches = branchRepository.findAll().stream()
                        .filter(b -> matchesBranchName(b, branchName))
                        .toList();
                if (matchedBranches.size() == 1) {
                    branchId = matchedBranches.get(0).getId();
                } else if (matchedBranches.size() > 1) {
                    String candidates = matchedBranches.stream().limit(5)
                            .map(Branch::getBranchName)
                            .collect(java.util.stream.Collectors.joining(", "));
                    return new TargetResolution("EMPTY",
                            "Tìm thấy nhiều chi nhánh khớp '" + branchName + "': " + candidates + ". Vui lòng chọn rõ chi nhánh.",
                            null, effectiveScope, null, null, null);
                } else {
                    return new TargetResolution("EMPTY",
                            "Không tìm thấy chi nhánh khớp với '" + branchName + "'.",
                            null, effectiveScope, null, null, null);
                }
            }

            boolean authorized;
            if ("COMPANY".equals(effectiveScope)) {
                authorized = canAccessCompany(currentUser, permission);
            } else if ("DEPARTMENT".equals(effectiveScope) && departmentId != null) {
                authorized = canAccessDepartment(departmentId, currentUser, permission);
            } else if ("BRANCH".equals(effectiveScope) && branchId != null) {
                authorized = canAccessBranch(branchId, currentUser, permission);
            } else {
                return new TargetResolution("EMPTY",
                        "Chưa xác định rõ mã phòng ban hoặc chi nhánh cần thống kê.", null, null, null, null, null);
            }
            if (!authorized) {
                String scopeLabel = "COMPANY".equals(effectiveScope) ? "toàn công ty"
                        : ("DEPARTMENT".equals(effectiveScope) ? "phòng ban được yêu cầu" : "chi nhánh được yêu cầu");
                return new TargetResolution("PERMISSION_DENIED",
                        "Bạn không có quyền xem dữ liệu của " + scopeLabel + ".", null, effectiveScope, departmentId, branchId, null);
            }
            List<User> users = resolveUsersInScope(effectiveScope, departmentId, branchId);
            return new TargetResolution("OK", null, null, effectiveScope, departmentId, branchId, users);
        }

        // 2. Cá nhân: bắt buộc có self=true, userId hoặc userName (KHÔNG fallback ngầm về currentUser)
        if (!self && userId == null && userName == null) {
            return new TargetResolution("EMPTY",
                    "Chưa xác định rõ đối tượng cần tra cứu (cá nhân, phòng ban, chi nhánh hay toàn công ty). Vui lòng hỏi lại người dùng để làm rõ.",
                    null, null, null, null, null);
        }

        if (!self && userId == null && userName != null && userRepository != null) {
            List<User> matched = userRepository.findAll().stream()
                    .filter(u -> matchesUserName(u, userName))
                    .toList();
            if (matched.size() > 1) {
                String candidates = matched.stream().limit(5)
                        .map(u -> u.getFullName() + (u.getDepartmentEntity() != null ? " (" + u.getDepartmentEntity().getDepartmentName() + ")" : ""))
                        .collect(java.util.stream.Collectors.joining(", "));
                return new TargetResolution("EMPTY",
                        "Tìm thấy nhiều nhân sự trùng tên '" + userName + "': " + candidates + ". Vui lòng hỏi lại người dùng chọn đúng người.",
                        null, null, null, null, null);
            }
        }

        Optional<User> targetOpt = resolveTargetUser(userId, self, userName, currentUser);
        if (targetOpt.isEmpty()) {
            return new TargetResolution("EMPTY", "Không tìm thấy nhân sự phù hợp.", null, null, null, null, null);
        }
        User target = targetOpt.get();
        if (permission != null && !permission.isBlank() && !canAccessPrivateUser(target.getId(), currentUser, permission)) {
            return new TargetResolution("PERMISSION_DENIED",
                    "Bạn không có quyền xem dữ liệu của nhân sự được yêu cầu.", null, null, null, null, null);
        }
        return new TargetResolution("OK", null, target, null, null, null, null);
    }

    public Optional<User> resolveTargetUser(Long userId, boolean self, User currentUser) {
        return resolveTargetUser(userId, self, null, currentUser);
    }

    public Optional<User> resolveTargetUser(Long userId, boolean self, String userName, User currentUser) {
        if (self) {
            return resolveCurrentUser(currentUser);
        }
        String name = asString(userName);
        if (userId != null && userRepository != null) {
            Optional<User> byId = userRepository.findById(userId);
            if (byId.isPresent() && (name == null || matchesUserName(byId.get(), name))) {
                return byId;
            }
            if (name == null) {
                return Optional.empty();
            }
        }
        if (name != null && userRepository != null) {
            List<User> matched = userRepository.findAll().stream()
                    .filter(u -> matchesUserName(u, name))
                    .toList();
            if (matched.size() == 1) {
                return Optional.of(matched.get(0));
            }
            return Optional.empty();
        }
        return Optional.empty();
    }

    private Optional<User> resolveCurrentUser(User currentUser) {
        if (currentUser == null) return Optional.empty();
        if (userRepository != null && currentUser.getId() != null) {
            return userRepository.findById(currentUser.getId()).or(() -> Optional.of(currentUser));
        }
        return Optional.of(currentUser);
    }

    public Branch resolveEffectiveBranch(User u) {
        if (u == null) return null;
        if (u.getBranch() != null) return u.getBranch();
        if (u.getDepartmentEntity() != null && u.getDepartmentEntity().getBranch() != null) {
            return u.getDepartmentEntity().getBranch();
        }
        return null;
    }

    public String resolveJobTitleDisplay(User u) {
        if (u == null) return null;
        if (u.getJobTitleEntity() != null && u.getJobTitleEntity().getTitleName() != null) {
            return u.getJobTitleEntity().getTitleName();
        }
        return u.getJobTitle();
    }

    public boolean matchesDepartmentName(Department d, String query) {
        String q = fold(query);
        if (q.isEmpty()) return true;
        String name = fold(d.getDepartmentName());
        String code = fold(d.getDepartmentCode());
        if (name.contains(q) || q.contains(name) || (!code.isEmpty() && code.equals(q))) return true;
        String core = name.replaceAll("^(?:phong|ban|bo phan)\\s+", "").trim();
        return core.length() >= 3 && q.contains(core);
    }

    public boolean matchesBranchName(Branch b, String query) {
        String q = fold(query);
        if (q.isEmpty()) return true;
        String name = fold(b.getBranchName());
        String code = fold(b.getBranchCode());
        if (name.contains(q) || q.contains(name) || (!code.isEmpty() && code.equals(q))) return true;
        return Boolean.TRUE.equals(b.getIsHeadquarters()) && (q.contains("tru so") || q.equals("tsc"));
    }

    public boolean matchesUserName(User u, String query) {
        String q = fold(query);
        if (q.isEmpty()) return true;
        String full = fold(u.getFullName());
        String email = fold(u.getEmail());
        return full.contains(q) || q.contains(full) || (!email.isEmpty() && email.contains(q));
    }

    public boolean matchesJobTitle(User u, String query) {
        String q = fold(query);
        if (q.isEmpty()) return true;
        String title = fold(resolveJobTitleDisplay(u));
        if (title.contains(q) || q.contains(title)) return true;
        if (u.getJobTitleEntity() != null) {
            var jt = u.getJobTitleEntity();
            String code = fold(jt.getTitleCode());
            if (!code.isEmpty() && code.equals(q)) return true;
            boolean isMgr = "dept_head".equals(code);
            boolean isDir = "ceo".equals(code) || "director".equals(code)
                    || (jt.getLevel() != null && jt.getLevel() >= 2)
                    || fold(jt.getTitleName()).contains("giam doc");
            if ((q.contains("truong phong") || q.contains("lanh dao") || q.contains("quan ly")) && isMgr) {
                return true;
            }
            if ((q.contains("giam doc") || q.contains("lanh dao")) && isDir) {
                return true;
            }
        }
        return false;
    }

    public Long resolveBranchIdByName(String branchName) {
        if (branchRepository == null || branchName == null || branchName.isBlank()) return null;
        for (Branch b : branchRepository.findAll()) {
            if (matchesBranchName(b, branchName)) return b.getId();
        }
        if (entitySchemaRegistry != null) {
            return entitySchemaRegistry.findEntity(EntityType.BRANCH, branchName)
                    .map(EntitySchemaRegistry.EntityLookupResult::id).orElse(null);
        }
        return null;
    }

    public Long resolveDepartmentIdByName(String deptName) {
        if (departmentRepository == null || deptName == null || deptName.isBlank()) return null;
        for (Department d : departmentRepository.findAll()) {
            if (matchesDepartmentName(d, deptName)) return d.getId();
        }
        if (entitySchemaRegistry != null) {
            return entitySchemaRegistry.findEntity(EntityType.DEPARTMENT, deptName)
                    .map(EntitySchemaRegistry.EntityLookupResult::id).orElse(null);
        }
        return null;
    }

    public Optional<EntitySchemaRegistry.EntityLookupResult> findSchemaAlias(EntityType type, String name) {
        if (entitySchemaRegistry == null || type == null || name == null || name.isBlank()) {
            return Optional.empty();
        }
        return entitySchemaRegistry.findEntity(type, name);
    }

    public void recordMemory(User currentUser, List<EntityRef> refs, Map<String, EntityRef> relations) {
        if (conversationEntityMemory == null || currentUser == null || currentUser.getId() == null || refs == null || refs.isEmpty()) {
            return;
        }
        if (refs.size() == 1) {
            conversationEntityMemory.recordFocusAnchor(currentUser.getId(), refs.get(0), relations);
        } else {
            conversationEntityMemory.recordListMentions(currentUser.getId(), refs);
        }
    }

    public Map<String, Object> buildUserBrief(User u) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", u.getId());
        m.put("fullName", u.getFullName());
        if (u.getDepartmentEntity() != null) {
            m.put("departmentName", u.getDepartmentEntity().getDepartmentName());
        }
        return m;
    }

    public String toJson(Object obj) {
        try {
            return objectMapper.writeValueAsString(obj);
        } catch (Exception e) {
            return String.valueOf(obj);
        }
    }

    // ==================== DYNAMIC PERMISSION OVERLAY (Zanzibar / ReBAC) ====================

    private static final int MAX_FILTERED_PERMISSIONS = 8;
    private static final int EMBEDDING_BATCH_CHUNK_SIZE = 25;
    private static final double MIN_PERMISSION_SEMANTIC_SIMILARITY = 0.38;

    /**
     * Lọc thẳng quyền hiệu lực theo 1 {@code permissions.module} ngay tại MySQL
     * (không load cả 120 quyền), kết hợp xếp hạng nếu có thêm {@code keywordOrPrefix}.
     */
    public List<Map<String, Object>> myActivePermissionsByModule(
            User currentUser, String module, String keywordOrPrefix) {
        if (currentUser == null || currentUser.getId() == null || module == null || module.isBlank()
                || permissionGrantRepository == null) {
            return List.of();
        }
        String normModule = module.trim().toUpperCase(Locale.ROOT);
        List<PermissionGrant> grants = permissionGrantRepository.findActiveGrantsForSubjectAndModule(
                currentUser.getId(), normModule, java.time.LocalDateTime.now());
        boolean hasKw = keywordOrPrefix != null && !keywordOrPrefix.isBlank();
        return filterAndRankGrants(grants, keywordOrPrefix, hasKw);
    }

    /**
     * Đọc trực tiếp các quyền hiệu lực từ {@code permission_grants} của CHÍNH {@code currentUser}.
     * Khi có {@code keywordOrPrefix}: dùng Semantic Vector ({@link EmbeddingClientFactory} + {@link QueryEmbeddingCache})
     * kết hợp so khớp token thuần trên {@code code/name/description/module} trong DB (KHÔNG hardcode từ điển từ khóa),
     * xếp hạng giảm dần và trả tối đa {@value #MAX_FILTERED_PERMISSIONS} quyền liên quan nhất.
     */
    public List<Map<String, Object>> myActivePermissions(User currentUser, String keywordOrPrefix) {
        if (currentUser == null || currentUser.getId() == null || permissionGrantRepository == null) {
            return List.of();
        }
        List<PermissionGrant> grants = permissionGrantRepository.findActiveGrantsForSubject(
                currentUser.getId(), java.time.LocalDateTime.now());
        return filterAndRankGrants(grants, keywordOrPrefix, keywordOrPrefix != null && !keywordOrPrefix.isBlank());
    }

    /**
     * Tóm tắt số lượng quyền hiệu lực theo từng nhóm tiếng Việt (không lộ mã kỹ thuật tiếng Anh
     * và không xả hàng trăm quyền thô vào prompt).
     */
    public Map<String, Integer> myPermissionSummaryByModule(User currentUser) {
        List<Map<String, Object>> all = myActivePermissions(currentUser, null);
        Map<String, Integer> byModule = new LinkedHashMap<>();
        for (Map<String, Object> item : all) {
            String modLabel = String.valueOf(item.getOrDefault("moduleLabel", "Khác"));
            byModule.merge(modLabel, 1, Integer::sum);
        }
        return byModule;
    }

    /**
     * Lọc các quyền hiệu lực của {@code currentUser} có tác dụng trên một {@code departmentId} cụ thể
     * (gồm {@code SCOPE_TENANT} và {@code SCOPE_DEPT_DIRECT} khớp phòng ban).
     */
    public List<Map<String, Object>> myPermissionsOnDepartment(User currentUser, Long departmentId) {
        return myPermissionsOnDepartment(currentUser, departmentId, null);
    }

    public List<Map<String, Object>> myPermissionsOnDepartment(User currentUser, Long departmentId, String keywordOrPrefix) {
        if (currentUser == null || currentUser.getId() == null || departmentId == null || permissionGrantRepository == null) {
            return List.of();
        }
        List<PermissionGrant> grants = permissionGrantRepository.findActiveGrantsForSubject(
                currentUser.getId(), java.time.LocalDateTime.now());
        if (grants == null || grants.isEmpty()) {
            return List.of();
        }
        Long userDeptId = currentUser.getDepartmentEntity() != null ? currentUser.getDepartmentEntity().getId() : null;
        List<PermissionGrant> applicable = new ArrayList<>();
        for (PermissionGrant g : grants) {
            if (g == null || g.getPermission() == null || g.getPermission().getCode() == null) continue;
            String scope = g.getScopeType() != null ? g.getScopeType().trim().toUpperCase(Locale.ROOT) : "";
            boolean applies = "SCOPE_TENANT".equals(scope)
                    || ("SCOPE_DEPT_DIRECT".equals(scope) && (Objects.equals(g.getDepartmentId(), departmentId)
                    || (g.getDepartmentId() == null && Objects.equals(userDeptId, departmentId))));
            if (applies) {
                applicable.add(g);
            }
        }
        return filterAndRankGrants(applicable, keywordOrPrefix, keywordOrPrefix != null && !keywordOrPrefix.isBlank());
    }

    /**
     * Lọc các quyền hiệu lực của {@code currentUser} liên quan đến một hoặc nhiều tiền tố mã quyền
     * (ví dụ: {@code "shift:"}, {@code "schedule:"}, {@code "leave:approve_ot"}).
     */
    public List<Map<String, Object>> myActivePermissionsByPrefixes(User currentUser, Collection<String> prefixes) {
        if (currentUser == null || currentUser.getId() == null || prefixes == null || prefixes.isEmpty()
                || permissionGrantRepository == null) {
            return List.of();
        }
        List<Map<String, Object>> all = myActivePermissions(currentUser, null);
        if (all.isEmpty()) return List.of();
        List<String> lowerPrefixes = prefixes.stream()
                .filter(Objects::nonNull)
                .map(s -> s.trim().toLowerCase(Locale.ROOT))
                .filter(s -> !s.isEmpty())
                .toList();
        return all.stream()
                .filter(item -> {
                    String code = String.valueOf(item.getOrDefault("code", "")).toLowerCase(Locale.ROOT);
                    return lowerPrefixes.stream().anyMatch(p -> code.startsWith(p) || code.equals(p));
                })
                .limit(MAX_FILTERED_PERMISSIONS)
                .toList();
    }

    private List<Map<String, Object>> filterAndRankGrants(List<PermissionGrant> grants, String rawQuery, boolean applyCap) {
        if (grants == null || grants.isEmpty()) {
            return List.of();
        }
        String kw = fold(rawQuery);
        Map<String, PermissionGrant> widestByCode = new LinkedHashMap<>();
        for (PermissionGrant g : grants) {
            if (g == null || g.getPermission() == null || g.getPermission().getCode() == null) continue;
            String code = g.getPermission().getCode();
            PermissionGrant existing = widestByCode.get(code);
            if (existing == null || scopeRank(g.getScopeType()) > scopeRank(existing.getScopeType())) {
                widestByCode.put(code, g);
            }
        }

        if (kw.isEmpty()) {
            List<Map<String, Object>> all = new ArrayList<>(widestByCode.size());
            for (PermissionGrant g : widestByCode.values()) {
                all.add(toPermissionView(g));
            }
            return all;
        }

        List<PermissionGrant> uniqueGrants = new ArrayList<>(widestByCode.values());
        Map<String, Double> semanticScores = computeSemanticPermissionScores(rawQuery, uniqueGrants);
        List<String> tokens = extractRawTokens(kw);

        record ScoredGrant(PermissionGrant grant, double score) {}
        List<ScoredGrant> scored = new ArrayList<>();
        for (PermissionGrant g : uniqueGrants) {
            double lexical = computeLexicalPermissionScore(g.getPermission(), kw, tokens);
            double semantic = semanticScores.getOrDefault(g.getPermission().getCode(), 0.0);
            boolean semanticHit = semantic >= MIN_PERMISSION_SEMANTIC_SIMILARITY;
            if (lexical > 0.0 || semanticHit) {
                double combined = lexical + (semanticHit ? semantic : 0.0);
                scored.add(new ScoredGrant(g, combined));
            }
        }
        scored.sort((a, b) -> {
            int cmp = Double.compare(b.score(), a.score());
            if (cmp != 0) return cmp;
            return Integer.compare(scopeRank(b.grant().getScopeType()), scopeRank(a.grant().getScopeType()));
        });

        int limit = applyCap ? Math.min(MAX_FILTERED_PERMISSIONS, scored.size()) : scored.size();
        List<Map<String, Object>> result = new ArrayList<>(limit);
        for (int i = 0; i < limit; i++) {
            result.add(toPermissionView(scored.get(i).grant()));
        }
        return result;
    }

    private Map<String, Double> computeSemanticPermissionScores(String rawQuery, List<PermissionGrant> grants) {
        if (embeddingClientFactory == null || rawQuery == null || rawQuery.isBlank() || grants.isEmpty()) {
            return Map.of();
        }
        EmbeddingClient client = embeddingClientFactory.getClient();
        if (client == null || !client.isAvailable() || "mock".equalsIgnoreCase(client.getProviderName())) {
            return Map.of();
        }
        String provider = client.getProviderName();
        try {
            float[] queryVec = queryEmbeddingCache != null
                    ? queryEmbeddingCache.getOrCompute(provider, rawQuery, () -> client.embedQuery(rawQuery))
                    : client.embedQuery(rawQuery);
            if (queryVec == null || queryVec.length == 0) {
                return Map.of();
            }

            // Batch-embed một lần duy nhất cho các quyền chưa có trong RAM cache
            List<Permission> uncached = new ArrayList<>();
            List<String> uncachedKeys = new ArrayList<>();
            List<String> uncachedTexts = new ArrayList<>();
            for (PermissionGrant g : grants) {
                Permission p = g.getPermission();
                String cacheKey = provider + ":" + p.getCode();
                if (!permissionVectorCache.containsKey(cacheKey)) {
                    uncached.add(p);
                    uncachedKeys.add(cacheKey);
                    uncachedTexts.add(buildPermissionEmbeddingText(p));
                }
            }
            if (!uncachedTexts.isEmpty()) {
                // Chia nhỏ tối đa 25 câu/batch để không bao giờ vượt timeout 5s của local embedding service
                for (int start = 0; start < uncachedTexts.size(); start += EMBEDDING_BATCH_CHUNK_SIZE) {
                    int end = Math.min(start + EMBEDDING_BATCH_CHUNK_SIZE, uncachedTexts.size());
                    List<float[]> vectors = client.embedBatch(uncachedTexts.subList(start, end));
                    if (vectors != null) {
                        int n = Math.min(vectors.size(), end - start);
                        for (int i = 0; i < n; i++) {
                            float[] v = vectors.get(i);
                            if (v != null && v.length > 0) {
                                permissionVectorCache.put(uncachedKeys.get(start + i), v);
                            }
                        }
                    }
                }
            }

            Map<String, Double> scores = new HashMap<>();
            for (PermissionGrant g : grants) {
                String code = g.getPermission().getCode();
                float[] pVec = permissionVectorCache.get(provider + ":" + code);
                if (pVec != null && pVec.length == queryVec.length) {
                    scores.put(code, cosineSimilarity(queryVec, pVec));
                }
            }
            return scores;
        } catch (Exception e) {
            log.debug("[PERMISSION_SEMANTIC] Bỏ qua semantic scoring do lỗi embedding: {}", e.getMessage());
            return Map.of();
        }
    }

    private String buildPermissionEmbeddingText(Permission p) {
        StringBuilder sb = new StringBuilder();
        if (p.getName() != null) sb.append(p.getName());
        if (p.getDescription() != null && !p.getDescription().isBlank()) {
            sb.append(" - ").append(p.getDescription());
        }
        if (p.getCode() != null) sb.append(" [").append(p.getCode()).append("]");
        if (p.getModule() != null) sb.append(" (").append(p.getModule()).append(")");
        return sb.toString();
    }

    private double cosineSimilarity(float[] a, float[] b) {
        double dot = 0.0, normA = 0.0, normB = 0.0;
        for (int i = 0; i < a.length; i++) {
            dot += (double) a[i] * b[i];
            normA += (double) a[i] * a[i];
            normB += (double) b[i] * b[i];
        }
        if (normA == 0.0 || normB == 0.0) return 0.0;
        return dot / (Math.sqrt(normA) * Math.sqrt(normB));
    }

    private List<String> extractRawTokens(String foldedKw) {
        if (foldedKw == null || foldedKw.isBlank()) return List.of();
        List<String> out = new ArrayList<>();
        for (String raw : foldedKw.split("[^a-z0-9:_]+")) {
            if (raw.length() >= 2) {
                out.add(raw);
            }
        }
        return out;
    }

    private double computeLexicalPermissionScore(Permission p, String foldedKw, List<String> tokens) {
        String code = fold(p.getCode());
        String name = fold(p.getName());
        String module = fold(p.getModule());
        String desc = fold(p.getDescription());

        double score = 0.0;
        if (code.equals(foldedKw)) score += 2.0;
        else if (code.contains(foldedKw)) score += 1.2;
        if (name.contains(foldedKw)) score += 1.0;
        if (!desc.isEmpty() && desc.contains(foldedKw)) score += 0.6;
        if (module.equals(foldedKw)) score += 0.8;

        if (!tokens.isEmpty()) {
            int hits = 0;
            for (String tok : tokens) {
                if (code.contains(tok) || name.contains(tok) || (!desc.isEmpty() && desc.contains(tok)) || module.equals(tok)) {
                    hits++;
                }
            }
            if (hits > 0) {
                score += ((double) hits / tokens.size()) * 0.6;
            }
        }
        return score;
    }

    private int scopeRank(String scopeType) {
        if (scopeType == null) return 0;
        return switch (scopeType.trim().toUpperCase(Locale.ROOT)) {
            case "SCOPE_TENANT" -> 4;
            case "SCOPE_ASSIGNED_BRANCH" -> 3;
            case "SCOPE_DEPT_DIRECT" -> 2;
            case "SCOPE_SELF" -> 1;
            default -> 0;
        };
    }

    public String scopeLabel(String scopeType) {
        if (scopeType == null) return "Chưa xác định";
        return switch (scopeType.trim().toUpperCase(Locale.ROOT)) {
            case "SCOPE_TENANT" -> "Toàn công ty";
            case "SCOPE_ASSIGNED_BRANCH" -> "Chi nhánh được giao";
            case "SCOPE_DEPT_DIRECT" -> "Phòng ban trực tiếp";
            case "SCOPE_SELF" -> "Cá nhân";
            default -> scopeType;
        };
    }

    public String moduleLabel(String module) {
        if (module == null || module.isBlank()) return "Khác";
        return switch (module.trim().toUpperCase(Locale.ROOT)) {
            case "POLICY" -> "Chính sách & Quy chế";
            case "LEAVE" -> "Nghỉ phép & Tăng ca";
            case "ATTENDANCE" -> "Chấm công";
            case "CORRECTION" -> "Giải trình công";
            case "SHIFT" -> "Ca làm việc";
            case "SCHEDULE" -> "Lịch phân ca";
            case "PAYROLL" -> "Bảng lương & Tạm ứng";
            case "ORGANIZATION" -> "Cơ cấu tổ chức";
            case "USER" -> "Nhân sự & Hồ sơ";
            case "SYSTEM" -> "Quản trị hệ thống";
            default -> "Khác";
        };
    }

    private Map<String, Object> toPermissionView(PermissionGrant g) {
        Permission p = g.getPermission();
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("code", p.getCode());
        m.put("name", p.getName());
        m.put("module", p.getModule());
        m.put("moduleLabel", moduleLabel(p.getModule()));
        m.put("scopeType", g.getScopeType());
        m.put("scopeLabel", scopeLabel(g.getScopeType()));
        if (g.getDepartmentId() != null) {
            m.put("departmentId", g.getDepartmentId());
        }
        return m;
    }
}

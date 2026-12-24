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
import com.attendance.module.chatbot.engine.context.ConversationEntityMemory;
import com.attendance.module.chatbot.engine.schema.EntitySchemaRegistry;
import com.attendance.module.chatbot.engine.subject.EntityRef;
import com.attendance.module.chatbot.engine.subject.EntityType;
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

    private static final Set<String> PAYROLL_READ_EQUIVALENTS = Set.of(
            "payroll:read",
            "payroll:read_all",
            "payroll:calculate",
            "payroll:verify",
            "payroll:hr_confirm",
            "payroll:approve",
            "contract:salary_read",
            "contract:salary_propose",
            "salary:change_approve"
    );

    public boolean canAccessPrivateUser(Long targetUserId, User currentUser, String permission) {
        if (currentUser == null || targetUserId == null) return false;
        if (Objects.equals(targetUserId, currentUser.getId())) return true;
        if ("payroll:read".equals(permission)) {
            return canAccessPrivateUserAny(targetUserId, currentUser, PAYROLL_READ_EQUIVALENTS.toArray(String[]::new));
        }
        if (dataScopeService != null && permission != null && !permission.isBlank()) {
            return dataScopeService.canAccessUser(targetUserId, permission);
        }
        return false;
    }

    public boolean canAccessPrivateUserAny(Long targetUserId, User currentUser, String... permissions) {
        if (currentUser == null || targetUserId == null) return false;
        if (Objects.equals(targetUserId, currentUser.getId())) return true;
        if (dataScopeService == null || permissions == null) return false;
        for (String permission : permissions) {
            if (permission != null && !permission.isBlank() && dataScopeService.canAccessUser(targetUserId, permission)) {
                return true;
            }
        }
        return false;
    }

    public boolean canAccessDepartment(Long departmentId, User currentUser, String permission) {
        if (currentUser == null || departmentId == null) return false;
        if (dataScopeService != null && permission != null && !permission.isBlank()) {
            return dataScopeService.canAccessDepartment(departmentId, permission);
        }
        return false;
    }

    public boolean canAccessBranch(Long branchId, User currentUser, String permission) {
        if (currentUser == null || branchId == null) return false;
        if (dataScopeService != null && permission != null && !permission.isBlank()) {
            ResourceContext rc = ResourceContext.builder()
                    .resourceKind("BRANCH")
                    .resourceId(branchId)
                    .branchId(branchId)
                    .build();
            return dataScopeService.authorize(permission, rc);
        }
        return false;
    }

    public boolean canAccessCompany(User currentUser, String permission) {
        if (currentUser == null) return false;
        if (dataScopeService != null && permission != null && !permission.isBlank()) {
            ResourceContext rc = ResourceContext.builder()
                    .resourceKind("COMPANY")
                    .build();
            return dataScopeService.authorize(permission, rc);
        }
        return false;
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

        // 1. Phạm vi tập thể (COMPANY / DEPARTMENT / BRANCH)
        if (!self && userId == null && userName == null
                && (scope != null || departmentId != null || branchId != null)) {
            String effectiveScope = scope != null ? scope.toUpperCase(Locale.ROOT)
                    : (departmentId != null ? "DEPARTMENT" : "BRANCH");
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

    /**
     * Đọc trực tiếp các quyền hiệu lực từ {@code permission_grants} của CHÍNH {@code currentUser}.
     * Không cache vào đồ thị tổ chức dùng chung để đảm bảo cô lập quyền giữa các user.
     */
    public List<Map<String, Object>> myActivePermissions(User currentUser, String keywordOrPrefix) {
        if (currentUser == null || currentUser.getId() == null || permissionGrantRepository == null) {
            return List.of();
        }
        List<PermissionGrant> grants = permissionGrantRepository.findActiveGrantsForSubject(
                currentUser.getId(), java.time.LocalDateTime.now());
        if (grants == null || grants.isEmpty()) {
            return List.of();
        }
        String kw = fold(keywordOrPrefix);
        Map<String, PermissionGrant> widestByCode = new LinkedHashMap<>();
        for (PermissionGrant g : grants) {
            if (g == null || g.getPermission() == null || g.getPermission().getCode() == null) continue;
            Permission p = g.getPermission();
            if (!kw.isEmpty() && !matchesPermissionKeyword(p, kw)) {
                continue;
            }
            String code = p.getCode();
            PermissionGrant existing = widestByCode.get(code);
            if (existing == null || scopeRank(g.getScopeType()) > scopeRank(existing.getScopeType())) {
                widestByCode.put(code, g);
            }
        }
        List<Map<String, Object>> result = new ArrayList<>();
        for (PermissionGrant g : widestByCode.values()) {
            result.add(toPermissionView(g));
        }
        return result;
    }

    /**
     * Lọc các quyền hiệu lực của {@code currentUser} có tác dụng trên một {@code departmentId} cụ thể
     * (gồm {@code SCOPE_TENANT} và {@code SCOPE_DEPT_DIRECT} khớp phòng ban).
     */
    public List<Map<String, Object>> myPermissionsOnDepartment(User currentUser, Long departmentId) {
        if (currentUser == null || currentUser.getId() == null || departmentId == null || permissionGrantRepository == null) {
            return List.of();
        }
        List<PermissionGrant> grants = permissionGrantRepository.findActiveGrantsForSubject(
                currentUser.getId(), java.time.LocalDateTime.now());
        if (grants == null || grants.isEmpty()) {
            return List.of();
        }
        Long userDeptId = currentUser.getDepartmentEntity() != null ? currentUser.getDepartmentEntity().getId() : null;
        Map<String, PermissionGrant> widestByCode = new LinkedHashMap<>();
        for (PermissionGrant g : grants) {
            if (g == null || g.getPermission() == null || g.getPermission().getCode() == null) continue;
            String scope = g.getScopeType() != null ? g.getScopeType().trim().toUpperCase(Locale.ROOT) : "";
            boolean applies = "SCOPE_TENANT".equals(scope)
                    || ("SCOPE_DEPT_DIRECT".equals(scope) && (Objects.equals(g.getDepartmentId(), departmentId)
                    || (g.getDepartmentId() == null && Objects.equals(userDeptId, departmentId))));
            if (!applies) continue;
            String code = g.getPermission().getCode();
            PermissionGrant existing = widestByCode.get(code);
            if (existing == null || scopeRank(scope) > scopeRank(existing.getScopeType())) {
                widestByCode.put(code, g);
            }
        }
        List<Map<String, Object>> result = new ArrayList<>();
        for (PermissionGrant g : widestByCode.values()) {
            result.add(toPermissionView(g));
        }
        return result;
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
                .toList();
    }

    private boolean matchesPermissionKeyword(Permission p, String foldedKw) {
        if (foldedKw.isEmpty()) return true;
        String code = fold(p.getCode());
        String name = fold(p.getName());
        String module = fold(p.getModule());
        String desc = fold(p.getDescription());
        if (code.contains(foldedKw) || name.contains(foldedKw) || module.contains(foldedKw) || desc.contains(foldedKw)) {
            return true;
        }
        // Đồng nghĩa nghiệp vụ phổ biến (OT / ca / lịch / phép / công / lương)
        if ((foldedKw.contains("ot") || foldedKw.contains("tang ca") || foldedKw.contains("lam them"))
                && (code.contains("ot") || code.startsWith("shift:") || code.startsWith("schedule:"))) {
            return true;
        }
        if ((foldedKw.contains("ca") || foldedKw.contains("lich") || foldedKw.contains("phan ca"))
                && (code.startsWith("shift:") || code.startsWith("schedule:"))) {
            return true;
        }
        return false;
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

    private Map<String, Object> toPermissionView(PermissionGrant g) {
        Permission p = g.getPermission();
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("code", p.getCode());
        m.put("name", p.getName());
        m.put("module", p.getModule());
        m.put("scopeType", g.getScopeType());
        m.put("scopeLabel", scopeLabel(g.getScopeType()));
        if (g.getDepartmentId() != null) {
            m.put("departmentId", g.getDepartmentId());
        }
        return m;
    }
}

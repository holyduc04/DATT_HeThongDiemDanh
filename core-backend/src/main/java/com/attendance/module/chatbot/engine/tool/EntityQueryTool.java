package com.attendance.module.chatbot.engine.tool;

import com.attendance.module.auth.model.Branch;
import com.attendance.module.auth.model.Department;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.BranchRepository;
import com.attendance.module.auth.repository.DepartmentRepository;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.auth.service.DataScopeService;
import com.attendance.module.chatbot.engine.context.ConversationEntityMemory;
import com.attendance.module.chatbot.engine.evaluator.AttributeDataProvider;
import com.attendance.module.chatbot.engine.logic.AttributeKey;
import com.attendance.module.chatbot.engine.schema.EntitySchemaRegistry;
import com.attendance.module.chatbot.engine.subject.EntityRef;
import com.attendance.module.chatbot.engine.subject.EntityType;
import com.attendance.module.chatbot.engine.temporal.TimeWindow;
import com.attendance.module.schedule.model.Shift;
import com.attendance.module.schedule.repository.ShiftRepository;
import com.attendance.module.chatbot.service.client.ToolSpec;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.text.Normalizer;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Tool #1 (ReAct Core): Truy vấn CSDL mỏng, trung thực, trả JSON có cấu trúc kèm khóa ngoại {@code id}
 * và thực thi RBAC cứng ({@link DataScopeService}).
 * <p>
 * Nguyên tắc:
 * - Không tự ý đổi {@code entity} của Model; không dùng regex đoán mò.
 * - Mọi thực thể đều gắn với {@code id}; {@code self = true} quy thẳng về {@code currentUser.getId()}.
 * - Mọi bản ghi trả về đều kèm khóa ngoại ({@code branchId}, {@code departmentId}, {@code managerId}, ...)
 *   để LLM tự suy luận gọi bước tiếp theo trong vòng lặp ReAct khi cần thông tin liên kết.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class EntityQueryTool implements ChatbotTool {

    public static final String TOOL_NAME = "query_entity";
    private static final Pattern COMBINING_MARKS = Pattern.compile("\\p{InCombiningDiacriticalMarks}+");
    private static final Pattern ISO_RANGE = Pattern.compile("(\\d{4}-\\d{2}-\\d{2})\\s*(?:\\.\\.|to|-)\\s*(\\d{4}-\\d{2}-\\d{2})");
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final ObjectMapper objectMapper;

    @Autowired(required = false)
    private UserRepository userRepository;

    @Autowired(required = false)
    private DepartmentRepository departmentRepository;

    @Autowired(required = false)
    private BranchRepository branchRepository;

    @Autowired(required = false)
    private ShiftRepository shiftRepository;

    @Autowired(required = false)
    private AttributeDataProvider attributeDataProvider;

    @Autowired(required = false)
    private DataScopeService dataScopeService;

    @Autowired(required = false)
    private EntitySchemaRegistry entitySchemaRegistry;

    @Autowired(required = false)
    private ConversationEntityMemory conversationEntityMemory;

    @Override
    public String getName() {
        return TOOL_NAME;
    }

    @Override
    public ToolSpec specForUser(User currentUser) {
        Map<String, Object> filterProps = new LinkedHashMap<>();
        filterProps.put("name", Map.of("type", "string", "description", "Tên thực thể cần tìm (họ tên người, tên phòng ban, tên chi nhánh hoặc mã)."));
        filterProps.put("departmentId", Map.of("type", "integer", "description", "ID phòng ban (ưu tiên dùng khi bước trước đã trả về departmentId)."));
        filterProps.put("departmentName", Map.of("type", "string", "description", "Tên phòng ban để lọc."));
        filterProps.put("branchId", Map.of("type", "integer", "description", "ID chi nhánh (ưu tiên dùng khi bước trước đã trả về branchId)."));
        filterProps.put("branchName", Map.of("type", "string", "description", "Tên chi nhánh để lọc (vd: 'Trụ sở chính', 'Chi nhánh Hà Nội')."));
        filterProps.put("managerId", Map.of("type", "integer", "description", "ID người quản lý / trưởng phòng / người phụ trách chi nhánh."));
        filterProps.put("jobTitle", Map.of("type", "string", "description", "Chức danh trên entity='USER' (vd: 'Trưởng phòng', 'Giám đốc Chi nhánh', 'Nhân viên')."));

        Map<String, Object> props = new LinkedHashMap<>();
        props.put("entity", Map.of(
                "type", "string",
                "enum", List.of("USER", "DEPARTMENT", "BRANCH", "SHIFT", "ATTENDANCE", "LEAVE", "PAYROLL", "ADJUSTMENT"),
                "description", "Loại thực thể cần truy vấn. Mỗi kết quả trả về đều kèm khóa ngoại id (branchId, departmentId, managerId) để bạn gọi tiếp bước sau nếu cần thông tin liên kết (vd: hỏi địa chỉ phòng ban -> bước 1 query DEPARTMENT lấy branchId -> bước 2 query BRANCH theo branchId)."
        ));
        props.put("op", Map.of(
                "type", "string",
                "enum", List.of("GET", "LIST", "COUNT"),
                "description", "Phép toán: GET (chi tiết 1 thực thể), LIST (danh sách), COUNT (đếm số lượng kèm danh sách tóm tắt)."
        ));
        props.put("id", Map.of(
                "type", "integer",
                "description", "ID chính xác của thực thể (ưu tiên dùng khi bước trước hoặc ngữ cảnh đã có id)."
        ));
        props.put("self", Map.of(
                "type", "boolean",
                "description", "Đặt true khi người dùng hỏi về CHÍNH BẢN THÂN ('của tôi', 'tôi', 'mình'). Hệ thống tự gắn id = currentUser.id."
        ));
        props.put("filter", Map.of(
                "type", "object",
                "properties", filterProps,
                "description", "Bộ lọc tùy chọn. Bỏ trống {} khi hỏi toàn bộ danh sách của entity đó."
        ));
        props.put("timeScope", Map.of(
                "type", "string",
                "description", "Khung thời gian cho SHIFT/ATTENDANCE/LEAVE/PAYROLL/ADJUSTMENT: TODAY, YESTERDAY, TOMORROW, THIS_WEEK, NEXT_WEEK, LAST_WEEK, THIS_MONTH, THIS_YEAR, hoặc YYYY-MM-DD / YYYY-MM-DD..YYYY-MM-DD."
        ));

        return new ToolSpec(
                TOOL_NAME,
                "Truy vấn CSDL nội bộ trung thực theo (entity, id/self/filter, op, timeScope) có kiểm quyền RBAC cứng. Trả JSON có cấu trúc kèm khóa ngoại id để suy luận nhiều bước.",
                Map.of(
                        "type", "object",
                        "properties", props,
                        "required", List.of("entity")
                )
        );
    }

    @Override
    @Transactional(readOnly = true)
    @SuppressWarnings("unchecked")
    public String execute(ToolExecutionContext context, Map<String, Object> arguments) {
        Map<String, Object> args = arguments != null ? arguments : Map.of();
        EntityType entity = parseEntity(args.get("entity"));
        if (entity == null) {
            return toJson(Map.of("status", "INVALID_ENTITY", "message", "Thiếu hoặc sai loại thực thể (entity)."));
        }
        String op = args.get("op") != null ? String.valueOf(args.get("op")).trim().toUpperCase(Locale.ROOT) : "LIST";
        Long explicitId = asLong(args.get("id"));
        boolean self = Boolean.TRUE.equals(args.get("self")) || "true".equalsIgnoreCase(String.valueOf(args.get("self")));
        Map<String, Object> filter = args.get("filter") instanceof Map<?, ?> m ? (Map<String, Object>) m : Map.of();
        TimeWindow window = parseTimeWindow(args.get("timeScope"), context.getToday());
        User currentUser = context.getCurrentUser();

        log.info("[REACT_QUERY] entity={} op={} id={} self={} filter={} timeScope={}",
                entity, op, explicitId, self, filter, args.get("timeScope"));

        Map<String, Object> payload = switch (entity) {
            case DEPARTMENT -> queryDepartments(explicitId, filter, op, currentUser);
            case BRANCH -> queryBranches(explicitId, filter, op, currentUser);
            case USER -> queryUsers(explicitId, self, filter, op, currentUser);
            case SHIFT -> queryShifts(explicitId, self, filter, op, window, args.get("timeScope") != null, currentUser, context);
            case ATTENDANCE, LEAVE, PAYROLL, ADJUSTMENT ->
                    queryPersonalLedger(entity, explicitId, self, filter, op, window, currentUser, context);
            default -> Map.of("status", "UNSUPPORTED_ENTITY", "entity", entity.name());
        };

        String json = toJson(payload);
        if (!"PERMISSION_DENIED".equals(payload.get("status"))) {
            context.addDatabaseFact(json);
        }
        return json;
    }

    // ==================== 1. DEPARTMENT ====================

    private Map<String, Object> queryDepartments(Long id, Map<String, Object> filter, String op, User currentUser) {
        if (departmentRepository == null) {
            return Map.of("status", "UNAVAILABLE", "entity", "DEPARTMENT");
        }
        String name = asString(filter.get("name"));
        if (name == null) name = asString(filter.get("departmentName"));
        Long branchId = asLong(filter.get("branchId"));
        String branchName = asString(filter.get("branchName"));
        Long managerId = asLong(filter.get("managerId"));

        if (branchId == null && branchName != null) {
            branchId = resolveBranchIdByName(branchName);
            if (branchId == null) {
                return Map.of("status", "EMPTY", "entity", "DEPARTMENT", "count", 0,
                        "message", "Không tìm thấy chi nhánh khớp với '" + branchName + "'.");
            }
        }

        List<Department> all = departmentRepository.findAll();
        List<Department> matched = new ArrayList<>();
        for (Department d : all) {
            if (id != null && !Objects.equals(d.getId(), id)) continue;
            if (branchId != null && (d.getBranch() == null || !Objects.equals(d.getBranch().getId(), branchId))) continue;
            if (managerId != null && (d.getManager() == null || !Objects.equals(d.getManager().getId(), managerId))) continue;
            if (name != null && !matchesDepartmentName(d, name)) continue;
            matched.add(d);
        }
        // Fallback tìm alias qua EntitySchemaRegistry nếu khớp tên trực tiếp rỗng (vd: "phòng hành chính nhân sự" -> "Phòng Nhân sự")
        if (matched.isEmpty() && name != null && id == null && entitySchemaRegistry != null) {
            var found = entitySchemaRegistry.findEntity(EntityType.DEPARTMENT, name);
            if (found.isPresent()) {
                Long matchedId = found.get().id();
                for (Department d : all) {
                    if (Objects.equals(d.getId(), matchedId)
                            && (branchId == null || (d.getBranch() != null && Objects.equals(d.getBranch().getId(), branchId)))
                            && (managerId == null || (d.getManager() != null && Objects.equals(d.getManager().getId(), managerId)))) {
                        matched.add(d);
                    }
                }
            }
        }

        List<User> allUsers = userRepository != null ? userRepository.findAll() : List.of();
        List<Map<String, Object>> items = new ArrayList<>(matched.size());
        List<EntityRef> refs = new ArrayList<>(matched.size());
        for (Department d : matched) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", d.getId());
            row.put("code", d.getDepartmentCode());
            row.put("name", d.getDepartmentName());
            row.put("description", d.getDescription());
            if (d.getBranch() != null) {
                row.put("branchId", d.getBranch().getId());
                row.put("branchName", d.getBranch().getBranchName());
            }
            if (d.getManager() != null) {
                row.put("managerId", d.getManager().getId());
                row.put("managerName", d.getManager().getFullName());
                row.put("managerEmail", d.getManager().getEmail());
            }
            long memberCount = allUsers.stream()
                    .filter(u -> u.getDepartmentEntity() != null && Objects.equals(u.getDepartmentEntity().getId(), d.getId()))
                    .count();
            row.put("memberCount", memberCount);
            items.add(row);
            refs.add(EntityRef.department(d.getId(), d.getDepartmentName()));
        }

        recordMemory(currentUser, refs, matched.size() == 1 ? buildDepartmentRelations(matched.get(0)) : Map.of());
        return buildCollectionResponse("DEPARTMENT", op, items);
    }

    // ==================== 2. BRANCH ====================

    private Map<String, Object> queryBranches(Long id, Map<String, Object> filter, String op, User currentUser) {
        if (branchRepository == null) {
            return Map.of("status", "UNAVAILABLE", "entity", "BRANCH");
        }
        String name = asString(filter.get("name"));
        if (name == null) name = asString(filter.get("branchName"));
        Long managerId = asLong(filter.get("managerId"));

        List<Branch> all = branchRepository.findAll();
        List<Branch> matched = new ArrayList<>();
        for (Branch b : all) {
            if (id != null && !Objects.equals(b.getId(), id)) continue;
            if (managerId != null && (b.getManager() == null || !Objects.equals(b.getManager().getId(), managerId))) continue;
            if (name != null && !matchesBranchName(b, name)) continue;
            matched.add(b);
        }
        if (matched.isEmpty() && name != null && id == null && entitySchemaRegistry != null) {
            var found = entitySchemaRegistry.findEntity(EntityType.BRANCH, name);
            if (found.isPresent()) {
                Long matchedId = found.get().id();
                all.stream().filter(b -> Objects.equals(b.getId(), matchedId)).forEach(matched::add);
            }
        }

        List<Department> allDepts = departmentRepository != null ? departmentRepository.findAll() : List.of();
        List<Map<String, Object>> items = new ArrayList<>(matched.size());
        List<EntityRef> refs = new ArrayList<>(matched.size());
        for (Branch b : matched) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", b.getId());
            row.put("code", b.getBranchCode());
            row.put("name", b.getBranchName());
            row.put("address", b.getAddress());
            row.put("radiusMeters", b.getRadiusMeters());
            row.put("isHeadquarters", Boolean.TRUE.equals(b.getIsHeadquarters()));
            if (b.getManager() != null) {
                row.put("managerId", b.getManager().getId());
                row.put("managerName", b.getManager().getFullName());
                row.put("managerEmail", b.getManager().getEmail());
            }
            long deptCount = allDepts.stream()
                    .filter(d -> d.getBranch() != null && Objects.equals(d.getBranch().getId(), b.getId()))
                    .count();
            row.put("departmentCount", deptCount);
            items.add(row);
            refs.add(EntityRef.branch(b.getId(), b.getBranchName()));
        }

        recordMemory(currentUser, refs, matched.size() == 1 ? buildBranchRelations(matched.get(0)) : Map.of());
        return buildCollectionResponse("BRANCH", op, items);
    }

    // ==================== 3. USER (PUBLIC DIRECTORY + PRIVATE RBAC) ====================

    private Map<String, Object> queryUsers(Long id, boolean self, Map<String, Object> filter, String op, User currentUser) {
        if (userRepository == null) {
            return Map.of("status", "UNAVAILABLE", "entity", "USER");
        }
        List<User> matched = resolveTargetUsers(id, self, filter, currentUser);
        List<Map<String, Object>> items = new ArrayList<>(matched.size());
        List<EntityRef> refs = new ArrayList<>(matched.size());

        for (User u : matched) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", u.getId());
            row.put("fullName", u.getFullName());
            row.put("email", u.getEmail());
            row.put("jobTitle", resolveJobTitleDisplay(u));
            if (u.getDepartmentEntity() != null) {
                row.put("departmentId", u.getDepartmentEntity().getId());
                row.put("departmentName", u.getDepartmentEntity().getDepartmentName());
                if (u.getDepartmentEntity().getManager() != null
                        && !Objects.equals(u.getDepartmentEntity().getManager().getId(), u.getId())) {
                    row.put("lineManagerId", u.getDepartmentEntity().getManager().getId());
                    row.put("lineManagerName", u.getDepartmentEntity().getManager().getFullName());
                    row.put("lineManagerEmail", u.getDepartmentEntity().getManager().getEmail());
                }
            }
            Branch effectiveBranch = resolveEffectiveBranch(u);
            if (effectiveBranch != null) {
                row.put("branchId", effectiveBranch.getId());
                row.put("branchName", effectiveBranch.getBranchName());
                if (effectiveBranch.getManager() != null
                        && !Objects.equals(effectiveBranch.getManager().getId(), u.getId())) {
                    row.put("branchManagerId", effectiveBranch.getManager().getId());
                    row.put("branchManagerName", effectiveBranch.getManager().getFullName());
                    row.put("branchManagerEmail", effectiveBranch.getManager().getEmail());
                }
            }
            if (canAccessPrivateUser(u.getId(), currentUser, "user:read")) {
                if (u.getEmployeeCode() != null) row.put("employeeCode", u.getEmployeeCode());
                if (u.getBankName() != null) row.put("bankName", u.getBankName());
            }
            items.add(row);
            refs.add(EntityRef.user(u.getId(), u.getFullName()));
        }

        recordMemory(currentUser, refs, matched.size() == 1 ? buildUserRelations(matched.get(0)) : Map.of());
        return buildCollectionResponse("USER", op, items);
    }

    // ==================== 4. SHIFT (CATALOG OR PERSONAL SCHEDULE) ====================

    private Map<String, Object> queryShifts(
            Long id,
            boolean self,
            Map<String, Object> filter,
            String op,
            TimeWindow window,
            boolean hasTimeScope,
            User currentUser,
            ToolExecutionContext context) {
        boolean isPersonalSchedule = self || hasTimeScope
                || filter.containsKey("departmentId") || filter.containsKey("departmentName")
                || filter.containsKey("branchId") || filter.containsKey("branchName")
                || (filter.containsKey("name") && userRepository != null && !resolveTargetUsers(null, false, filter, currentUser).isEmpty());

        if (isPersonalSchedule) {
            return queryPersonalLedger(EntityType.SHIFT, id, self, filter, op, window, currentUser, context);
        }
        if (shiftRepository == null) {
            return Map.of("status", "UNAVAILABLE", "entity", "SHIFT");
        }
        String name = asString(filter.get("name"));
        List<Shift> matched = shiftRepository.findAll().stream()
                .filter(s -> id == null || Objects.equals(s.getId(), id))
                .filter(s -> name == null || fold(s.getShiftName()).contains(fold(name)) || fold(s.getShiftCode()).contains(fold(name)))
                .toList();
        List<Map<String, Object>> items = new ArrayList<>(matched.size());
        for (Shift s : matched) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", s.getId());
            row.put("code", s.getShiftCode());
            row.put("name", s.getShiftName());
            if (s.getStartTime() != null) row.put("startTime", s.getStartTime().format(TIME_FMT));
            if (s.getEndTime() != null) row.put("endTime", s.getEndTime().format(TIME_FMT));
            items.add(row);
        }
        return buildCollectionResponse("SHIFT", op, items);
    }

    // ==================== 5. PERSONAL LEDGERS (HARD MDO-RBAC) ====================

    private Map<String, Object> queryPersonalLedger(
            EntityType ledgerType,
            Long id,
            boolean self,
            Map<String, Object> filter,
            String op,
            TimeWindow window,
            User currentUser,
            ToolExecutionContext context) {
        if (attributeDataProvider == null) {
            return Map.of("status", "UNAVAILABLE", "entity", ledgerType.name());
        }
        boolean hasFilter = id != null || self || !filter.isEmpty();
        List<User> targets;
        if (!hasFilter) {
            if ("LIST".equals(op) || "COUNT".equals(op)) {
                targets = userRepository != null ? userRepository.findAll() : (currentUser != null ? List.of(currentUser) : List.of());
            } else {
                targets = currentUser != null ? List.of(currentUser) : List.of();
            }
        } else {
            targets = resolveTargetUsers(id, self, filter, currentUser);
        }

        if (targets.isEmpty()) {
            return Map.of("status", "EMPTY", "entity", ledgerType.name(), "count", 0,
                    "message", "Không tìm thấy nhân sự phù hợp để tra cứu " + ledgerType.name() + ".");
        }

        String requiredPerm = requiredPermissionForLedger(ledgerType);
        List<User> authorized = new ArrayList<>();
        int deniedCount = 0;
        for (User u : targets) {
            if (canAccessPrivateUser(u.getId(), currentUser, requiredPerm)) {
                authorized.add(u);
            } else {
                deniedCount++;
            }
        }

        if (authorized.isEmpty()) {
            String deniedMsg = "Bạn không có quyền xem dữ liệu " + ledgerVietnameseLabel(ledgerType) + " của nhân sự được yêu cầu.";
            context.markPermissionDenied(deniedMsg);
            return Map.of("status", "PERMISSION_DENIED", "entity", ledgerType.name(), "message", deniedMsg);
        }

        List<AttributeKey> attrs = ledgerAttributes(ledgerType);
        List<Map<String, Object>> items = new ArrayList<>(authorized.size());
        for (User u : authorized) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("userId", u.getId());
            row.put("fullName", u.getFullName());
            if (u.getDepartmentEntity() != null) {
                row.put("departmentName", u.getDepartmentEntity().getDepartmentName());
            }
            row.put("timeWindow", formatTimeWindow(window));
            for (AttributeKey attr : attrs) {
                Object val = attributeDataProvider.getAttributeValue(u.getId(), attr, window);
                if (val != null) {
                    row.put(attr.aspectKey(), formatObjectValue(val));
                }
            }
            items.add(row);
        }

        Map<String, Object> resp = new LinkedHashMap<>(buildCollectionResponse(ledgerType.name(), op, items));
        if (deniedCount > 0) {
            resp.put("unauthorizedFilteredCount", deniedCount);
        }
        return resp;
    }

    // ==================== HELPERS ====================

    private List<User> resolveTargetUsers(Long id, boolean self, Map<String, Object> filter, User currentUser) {
        if (self && currentUser != null) {
            if (userRepository != null && currentUser.getId() != null) {
                return userRepository.findById(currentUser.getId()).map(List::of).orElse(List.of(currentUser));
            }
            return List.of(currentUser);
        }
        if (userRepository == null) {
            return List.of();
        }
        if (id != null) {
            return userRepository.findById(id).map(List::of).orElse(List.of());
        }

        String name = asString(filter.get("name"));
        Long deptId = asLong(filter.get("departmentId"));
        String deptName = asString(filter.get("departmentName"));
        Long branchId = asLong(filter.get("branchId"));
        String branchName = asString(filter.get("branchName"));
        Long managerId = asLong(filter.get("managerId"));
        String jobTitle = asString(filter.get("jobTitle"));

        if (deptId == null && deptName != null) {
            deptId = resolveDepartmentIdByName(deptName);
            if (deptId == null) return List.of();
        }
        if (branchId == null && branchName != null) {
            branchId = resolveBranchIdByName(branchName);
            if (branchId == null) return List.of();
        }

        final Long fDeptId = deptId;
        final Long fBranchId = branchId;
        Branch targetBranch = (fBranchId != null && branchRepository != null)
                ? branchRepository.findById(fBranchId).orElse(null)
                : null;
        Long branchMgrId = (targetBranch != null && targetBranch.getManager() != null)
                ? targetBranch.getManager().getId()
                : null;

        List<User> all = userRepository.findAll();
        List<User> result = new ArrayList<>();
        for (User u : all) {
            if (fDeptId != null && (u.getDepartmentEntity() == null || !Objects.equals(u.getDepartmentEntity().getId(), fDeptId))) {
                continue;
            }
            if (fBranchId != null) {
                Branch effBranch = resolveEffectiveBranch(u);
                boolean inBranch = (effBranch != null && Objects.equals(effBranch.getId(), fBranchId))
                        || Objects.equals(u.getId(), branchMgrId);
                if (!inBranch) continue;
            }
            if (managerId != null) {
                Long uMgrId = (u.getDepartmentEntity() != null && u.getDepartmentEntity().getManager() != null)
                        ? u.getDepartmentEntity().getManager().getId()
                        : null;
                if (!Objects.equals(uMgrId, managerId)) continue;
            }
            if (name != null && !matchesUserName(u, name)) {
                continue;
            }
            if (jobTitle != null && !matchesJobTitle(u, jobTitle)) {
                continue;
            }
            result.add(u);
        }
        return result;
    }

    private boolean canAccessPrivateUser(Long targetUserId, User currentUser, String permission) {
        if (currentUser == null || targetUserId == null) return false;
        if (Objects.equals(targetUserId, currentUser.getId())) return true;
        if ("ROLE_ADMIN".equalsIgnoreCase(currentUser.getRole()) || "ROLE_HR".equalsIgnoreCase(currentUser.getRole())) {
            return true;
        }
        return dataScopeService != null && dataScopeService.canAccessUser(targetUserId, permission);
    }

    private String requiredPermissionForLedger(EntityType type) {
        return switch (type) {
            case ATTENDANCE -> "attendance:read";
            case LEAVE -> "leave:read";
            case PAYROLL -> "payroll:read";
            case SHIFT -> "schedule:read";
            case ADJUSTMENT -> "correction:approve";
            default -> "user:read";
        };
    }

    private String ledgerVietnameseLabel(EntityType type) {
        return switch (type) {
            case ATTENDANCE -> "chấm công";
            case LEAVE -> "nghỉ phép";
            case PAYROLL -> "lương";
            case SHIFT -> "lịch ca làm việc";
            case ADJUSTMENT -> "đơn giải trình";
            default -> "cá nhân";
        };
    }

    private List<AttributeKey> ledgerAttributes(EntityType type) {
        return switch (type) {
            case ATTENDANCE -> List.of(AttributeKey.CHECKIN_STATUS, AttributeKey.CHECKIN_TIME,
                    AttributeKey.CHECKOUT_TIME, AttributeKey.WORKING_DAYS, AttributeKey.LATE_COUNT);
            case LEAVE -> List.of(AttributeKey.LEAVE_BALANCE, AttributeKey.LEAVE_REQUESTS);
            case PAYROLL -> List.of(AttributeKey.BASE_SALARY, AttributeKey.PAYSLIP_SUMMARY, AttributeKey.STANDARD_WORKING_DAYS);
            case SHIFT -> List.of(AttributeKey.ASSIGNED_SHIFT);
            case ADJUSTMENT -> List.of(AttributeKey.ADJUSTMENT_REQUESTS);
            default -> List.of();
        };
    }

    private Branch resolveEffectiveBranch(User u) {
        if (u == null) return null;
        if (u.getBranch() != null) return u.getBranch();
        if (u.getDepartmentEntity() != null && u.getDepartmentEntity().getBranch() != null) {
            return u.getDepartmentEntity().getBranch();
        }
        return null;
    }

    private String resolveJobTitleDisplay(User u) {
        if (u == null) return null;
        if (u.getJobTitleEntity() != null && u.getJobTitleEntity().getTitleName() != null) {
            return u.getJobTitleEntity().getTitleName();
        }
        return u.getJobTitle();
    }

    private Long resolveBranchIdByName(String branchName) {
        if (branchRepository == null || branchName == null || branchName.isBlank()) return null;
        for (Branch b : branchRepository.findAll()) {
            if (matchesBranchName(b, branchName)) return b.getId();
        }
        if (entitySchemaRegistry != null) {
            return entitySchemaRegistry.findEntity(EntityType.BRANCH, branchName).map(EntitySchemaRegistry.EntityLookupResult::id).orElse(null);
        }
        return null;
    }

    private Long resolveDepartmentIdByName(String deptName) {
        if (departmentRepository == null || deptName == null || deptName.isBlank()) return null;
        for (Department d : departmentRepository.findAll()) {
            if (matchesDepartmentName(d, deptName)) return d.getId();
        }
        if (entitySchemaRegistry != null) {
            return entitySchemaRegistry.findEntity(EntityType.DEPARTMENT, deptName).map(EntitySchemaRegistry.EntityLookupResult::id).orElse(null);
        }
        return null;
    }

    private boolean matchesDepartmentName(Department d, String query) {
        String q = fold(query);
        if (q.isEmpty()) return true;
        String name = fold(d.getDepartmentName());
        String code = fold(d.getDepartmentCode());
        if (name.contains(q) || q.contains(name) || (!code.isEmpty() && code.equals(q))) return true;
        String core = name.replaceAll("^(?:phong|ban|bo phan)\\s+", "").trim();
        return core.length() >= 3 && q.contains(core);
    }

    private boolean matchesBranchName(Branch b, String query) {
        String q = fold(query);
        if (q.isEmpty()) return true;
        String name = fold(b.getBranchName());
        String code = fold(b.getBranchCode());
        if (name.contains(q) || q.contains(name) || (!code.isEmpty() && code.equals(q))) return true;
        return Boolean.TRUE.equals(b.getIsHeadquarters()) && (q.contains("tru so") || q.equals("tsc"));
    }

    private boolean matchesUserName(User u, String query) {
        String q = fold(query);
        if (q.isEmpty()) return true;
        String full = fold(u.getFullName());
        String email = fold(u.getEmail());
        return full.contains(q) || q.contains(full) || (!email.isEmpty() && email.contains(q));
    }

    private boolean matchesJobTitle(User u, String query) {
        String q = fold(query);
        if (q.isEmpty()) return true;
        String title = fold(resolveJobTitleDisplay(u));
        if (title.contains(q) || q.contains(title)) return true;
        if (u.getJobTitleEntity() != null) {
            String code = fold(u.getJobTitleEntity().getTitleCode());
            if (!code.isEmpty() && code.equals(q)) return true;
            if ((q.contains("truong phong") || q.contains("lanh dao") || q.contains("quan ly")) && u.getJobTitleEntity().isManager()) {
                return true;
            }
            if ((q.contains("giam doc") || q.contains("lanh dao")) && u.getJobTitleEntity().isDirector()) {
                return true;
            }
        }
        return false;
    }

    private Map<String, Object> buildCollectionResponse(String entity, String op, List<Map<String, Object>> items) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("status", items.isEmpty() ? "EMPTY" : "OK");
        out.put("entity", entity);
        out.put("op", op);
        out.put("count", items.size());
        out.put("items", items);
        return out;
    }

    private void recordMemory(User currentUser, List<EntityRef> refs, Map<String, EntityRef> relations) {
        if (conversationEntityMemory == null || currentUser == null || currentUser.getId() == null || refs == null || refs.isEmpty()) {
            return;
        }
        if (refs.size() == 1) {
            conversationEntityMemory.recordFocusAnchor(currentUser.getId(), refs.get(0), relations);
        } else {
            conversationEntityMemory.recordListMentions(currentUser.getId(), refs);
        }
    }

    private Map<String, EntityRef> buildDepartmentRelations(Department d) {
        Map<String, EntityRef> rel = new LinkedHashMap<>();
        if (d.getBranch() != null) rel.put("branch", EntityRef.branch(d.getBranch().getId(), d.getBranch().getBranchName()));
        if (d.getManager() != null) rel.put("manager", EntityRef.user(d.getManager().getId(), d.getManager().getFullName()));
        return rel;
    }

    private Map<String, EntityRef> buildBranchRelations(Branch b) {
        Map<String, EntityRef> rel = new LinkedHashMap<>();
        if (b.getManager() != null) rel.put("manager", EntityRef.user(b.getManager().getId(), b.getManager().getFullName()));
        return rel;
    }

    private Map<String, EntityRef> buildUserRelations(User u) {
        Map<String, EntityRef> rel = new LinkedHashMap<>();
        if (u.getDepartmentEntity() != null) {
            rel.put("department", EntityRef.department(u.getDepartmentEntity().getId(), u.getDepartmentEntity().getDepartmentName()));
            if (u.getDepartmentEntity().getManager() != null && !Objects.equals(u.getDepartmentEntity().getManager().getId(), u.getId())) {
                rel.put("lineManager", EntityRef.user(u.getDepartmentEntity().getManager().getId(), u.getDepartmentEntity().getManager().getFullName()));
            }
        }
        Branch b = resolveEffectiveBranch(u);
        if (b != null) {
            rel.put("branch", EntityRef.branch(b.getId(), b.getBranchName()));
            if (b.getManager() != null && !Objects.equals(b.getManager().getId(), u.getId())) {
                rel.put("branchManager", EntityRef.user(b.getManager().getId(), b.getManager().getFullName()));
            }
        }
        return rel;
    }

    private TimeWindow parseTimeWindow(Object raw, LocalDate today) {
        LocalDate base = today != null ? today : LocalDate.now();
        if (raw == null) return TimeWindow.today();
        String s = String.valueOf(raw).trim().toUpperCase(Locale.ROOT);
        if (s.isEmpty() || "TODAY".equals(s)) return TimeWindow.today();
        if ("YESTERDAY".equals(s)) return TimeWindow.yesterday();
        if ("TOMORROW".equals(s)) return TimeWindow.tomorrow();
        if ("THIS_WEEK".equals(s)) return TimeWindow.thisWeek();
        if ("NEXT_WEEK".equals(s)) return TimeWindow.nextWeek();
        if ("LAST_WEEK".equals(s)) return TimeWindow.lastWeek();
        if ("THIS_MONTH".equals(s)) return new TimeWindow("MONTH", base, null);
        if ("THIS_YEAR".equals(s)) return new TimeWindow("YEAR", base, null);
        Matcher range = ISO_RANGE.matcher(s);
        if (range.find()) {
            try {
                return TimeWindow.range("RANGE", LocalDate.parse(range.group(1)), LocalDate.parse(range.group(2)));
            } catch (Exception ignored) {
            }
        }
        try {
            return new TimeWindow("DATE", LocalDate.parse(s), null);
        } catch (Exception ignored) {
            return TimeWindow.today();
        }
    }

    private String formatTimeWindow(TimeWindow w) {
        if (w == null) return "Hôm nay";
        if (w.startDate() != null && w.endDate() != null) {
            return w.startDate().format(DATE_FMT) + " - " + w.endDate().format(DATE_FMT);
        }
        if (w.date() != null) return w.date().format(DATE_FMT);
        return w.scope();
    }

    private Object formatObjectValue(Object val) {
        if (val instanceof java.time.LocalTime lt) return lt.format(TIME_FMT);
        if (val instanceof LocalDate ld) return ld.format(DATE_FMT);
        return val;
    }

    private EntityType parseEntity(Object raw) {
        if (raw == null) return null;
        try {
            return EntityType.valueOf(String.valueOf(raw).trim().toUpperCase(Locale.ROOT));
        } catch (Exception e) {
            return null;
        }
    }

    private Long asLong(Object raw) {
        if (raw == null) return null;
        if (raw instanceof Number n) return n.longValue();
        try {
            String s = String.valueOf(raw).trim();
            return s.isEmpty() ? null : Long.parseLong(s);
        } catch (Exception e) {
            return null;
        }
    }

    private String asString(Object raw) {
        if (raw == null) return null;
        String s = String.valueOf(raw).trim();
        return (s.isEmpty() || "null".equalsIgnoreCase(s)) ? null : s;
    }

    private String fold(String input) {
        if (input == null || input.isBlank()) return "";
        String norm = Normalizer.normalize(input.trim().toLowerCase(Locale.ROOT), Normalizer.Form.NFD);
        return COMBINING_MARKS.matcher(norm).replaceAll("").replace('đ', 'd').replaceAll("\\s+", " ").trim();
    }

    private String toJson(Object obj) {
        try {
            return objectMapper.writeValueAsString(obj);
        } catch (Exception e) {
            return String.valueOf(obj);
        }
    }
}

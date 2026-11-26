package com.attendance.module.chatbot.engine.tool;

import com.attendance.module.auth.model.Branch;
import com.attendance.module.auth.model.Department;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.BranchRepository;
import com.attendance.module.auth.repository.DepartmentRepository;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.chatbot.engine.subject.EntityRef;
import com.attendance.module.chatbot.engine.subject.EntityType;
import com.attendance.module.chatbot.service.client.ToolSpec;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

/**
 * Tool tra cứu cơ cấu tổ chức công khai: Chi nhánh ({@code BRANCH}) và Phòng ban ({@code DEPARTMENT}).
 * Luôn trả kèm khóa ngoại ({@code id}, {@code branchId}, {@code managerId}) và số lượng trực thuộc.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class OrganizationQueryTool implements ChatbotTool {

    public static final String TOOL_NAME = "query_organization";

    private final ChatbotQuerySupport support;

    @Autowired(required = false)
    private DepartmentRepository departmentRepository;

    @Autowired(required = false)
    private BranchRepository branchRepository;

    @Autowired(required = false)
    private UserRepository userRepository;

    @Override
    public String getName() {
        return TOOL_NAME;
    }

    @Override
    public ToolSpec specForUser(User currentUser) {
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("entity", Map.of(
                "type", "string",
                "enum", List.of("BRANCH", "DEPARTMENT"),
                "description", "Loại đơn vị cần tra: BRANCH (chi nhánh, địa chỉ, bán kính chấm công, giám đốc chi nhánh) hoặc DEPARTMENT (phòng ban, mô tả, trưởng phòng, số nhân sự)."
        ));
        props.put("id", Map.of(
                "type", "integer",
                "description", "ID đơn vị (chỉ truyền khi bước trước hoặc ngữ cảnh đã có đúng id; bỏ trống nếu tìm theo tên hoặc liệt kê tất cả)."
        ));
        props.put("name", Map.of(
                "type", "string",
                "description", "Tên hoặc mã chi nhánh / phòng ban cần tìm (bỏ trống khi muốn lấy toàn bộ danh sách)."
        ));
        props.put("branchId", Map.of(
                "type", "integer",
                "description", "Chỉ dùng khi entity='DEPARTMENT': lọc các phòng ban thuộc chi nhánh có branchId này."
        ));
        props.put("branchName", Map.of(
                "type", "string",
                "description", "Chỉ dùng khi entity='DEPARTMENT': lọc các phòng ban theo tên chi nhánh (vd: 'Trụ sở chính')."
        ));
        props.put("managerId", Map.of(
                "type", "integer",
                "description", "Lọc các đơn vị do người có managerId này phụ trách."
        ));

        return new ToolSpec(
                TOOL_NAME,
                "Tra cứu thông tin công khai về Chi nhánh (BRANCH) hoặc Phòng ban (DEPARTMENT), kèm khóa ngoại id/branchId/managerId và thống kê số phòng ban/nhân sự.",
                Map.of(
                        "type", "object",
                        "properties", props,
                        "required", List.of("entity")
                )
        );
    }

    @Override
    @Transactional(readOnly = true)
    public String execute(ToolExecutionContext context, Map<String, Object> arguments) {
        Map<String, Object> args = arguments != null ? arguments : Map.of();
        String entity = support.asString(args.get("entity"));
        if (entity == null) {
            return support.toJson(Map.of("status", "INVALID_ENTITY", "message", "Thiếu loại đơn vị (BRANCH hoặc DEPARTMENT)."));
        }
        String normalized = entity.toUpperCase(Locale.ROOT);
        Long id = support.parsePositiveLong(args.get("id"));
        String name = support.asString(args.get("name"));
        Long branchId = support.parsePositiveLong(args.get("branchId"));
        String branchName = support.asString(args.get("branchName"));
        Long managerId = support.parsePositiveLong(args.get("managerId"));

        log.info("[TOOL:query_organization] entity={} id={} name={} branchId={} branchName={} managerId={}",
                normalized, id, name, branchId, branchName, managerId);

        Map<String, Object> payload = switch (normalized) {
            case "DEPARTMENT" -> queryDepartments(id, name, branchId, branchName, managerId, context.getCurrentUser());
            case "BRANCH" -> queryBranches(id, name, managerId, context.getCurrentUser());
            default -> Map.of("status", "INVALID_ENTITY", "message", "Chỉ hỗ trợ BRANCH hoặc DEPARTMENT.");
        };

        String json = support.toJson(payload);
        context.addDatabaseFact(json);
        return json;
    }

    private Map<String, Object> queryDepartments(Long id, String name, Long branchId, String branchName, Long managerId, User currentUser) {
        if (departmentRepository == null) {
            return Map.of("status", "UNAVAILABLE", "entity", "DEPARTMENT");
        }
        Long resolvedBranchId = branchId;
        if (resolvedBranchId == null && branchName != null) {
            resolvedBranchId = support.resolveBranchIdByName(branchName);
            if (resolvedBranchId == null) {
                return Map.of("status", "EMPTY", "entity", "DEPARTMENT", "totalDepartments", 0,
                        "message", "Không tìm thấy chi nhánh khớp với '" + branchName + "'.");
            }
        }

        List<Department> all = departmentRepository.findAll();
        Long effectiveId = id;
        if (effectiveId != null && name != null) {
            boolean matches = false;
            for (Department d : all) {
                if (Objects.equals(d.getId(), effectiveId) && support.matchesDepartmentName(d, name)) {
                    matches = true;
                    break;
                }
            }
            if (!matches) effectiveId = null;
        }

        List<Department> matched = new ArrayList<>();
        for (Department d : all) {
            if (effectiveId != null && !Objects.equals(d.getId(), effectiveId)) continue;
            if (resolvedBranchId != null && (d.getBranch() == null || !Objects.equals(d.getBranch().getId(), resolvedBranchId))) continue;
            if (managerId != null && (d.getManager() == null || !Objects.equals(d.getManager().getId(), managerId))) continue;
            if (name != null && !support.matchesDepartmentName(d, name)) continue;
            matched.add(d);
        }

        if (matched.isEmpty() && name != null && effectiveId == null) {
            var alias = support.findSchemaAlias(EntityType.DEPARTMENT, name);
            if (alias.isPresent()) {
                Long aliasId = alias.get().id();
                for (Department d : all) {
                    if (Objects.equals(d.getId(), aliasId)
                            && (resolvedBranchId == null || (d.getBranch() != null && Objects.equals(d.getBranch().getId(), resolvedBranchId)))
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

        Map<String, EntityRef> rel = new LinkedHashMap<>();
        if (matched.size() == 1) {
            Department d = matched.get(0);
            if (d.getBranch() != null) rel.put("branch", EntityRef.branch(d.getBranch().getId(), d.getBranch().getBranchName()));
            if (d.getManager() != null) rel.put("manager", EntityRef.user(d.getManager().getId(), d.getManager().getFullName()));
        }
        support.recordMemory(currentUser, refs, rel);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("status", items.isEmpty() ? "EMPTY" : "OK");
        out.put("entity", "DEPARTMENT");
        out.put("totalDepartments", items.size());
        out.put("departments", items);
        return out;
    }

    private Map<String, Object> queryBranches(Long id, String name, Long managerId, User currentUser) {
        if (branchRepository == null) {
            return Map.of("status", "UNAVAILABLE", "entity", "BRANCH");
        }
        List<Branch> all = branchRepository.findAll();
        Long effectiveId = id;
        if (effectiveId != null && name != null) {
            boolean matches = false;
            for (Branch b : all) {
                if (Objects.equals(b.getId(), effectiveId) && support.matchesBranchName(b, name)) {
                    matches = true;
                    break;
                }
            }
            if (!matches) effectiveId = null;
        }

        List<Branch> matched = new ArrayList<>();
        for (Branch b : all) {
            if (effectiveId != null && !Objects.equals(b.getId(), effectiveId)) continue;
            if (managerId != null && (b.getManager() == null || !Objects.equals(b.getManager().getId(), managerId))) continue;
            if (name != null && !support.matchesBranchName(b, name)) continue;
            matched.add(b);
        }

        if (matched.isEmpty() && name != null && effectiveId == null) {
            var alias = support.findSchemaAlias(EntityType.BRANCH, name);
            if (alias.isPresent()) {
                Long aliasId = alias.get().id();
                all.stream().filter(b -> Objects.equals(b.getId(), aliasId)).forEach(matched::add);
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

        Map<String, EntityRef> rel = new LinkedHashMap<>();
        if (matched.size() == 1 && matched.get(0).getManager() != null) {
            User m = matched.get(0).getManager();
            rel.put("manager", EntityRef.user(m.getId(), m.getFullName()));
        }
        support.recordMemory(currentUser, refs, rel);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("status", items.isEmpty() ? "EMPTY" : "OK");
        out.put("entity", "BRANCH");
        out.put("totalBranches", items.size());
        out.put("branches", items);
        return out;
    }
}

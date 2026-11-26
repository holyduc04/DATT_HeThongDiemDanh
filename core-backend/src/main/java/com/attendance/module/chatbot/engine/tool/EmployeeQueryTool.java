package com.attendance.module.chatbot.engine.tool;

import com.attendance.module.auth.model.Branch;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.BranchRepository;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.chatbot.engine.subject.EntityRef;
import com.attendance.module.chatbot.service.client.ToolSpec;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

/**
 * Tool tra cứu danh bạ nhân sự công khai (họ tên, email công vụ, chức danh, phòng ban, chi nhánh, quản lý).
 * Các trường cá nhân (mã nhân viên, ngân hàng) chỉ trả về khi người gọi có quyền {@code user:read}.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class EmployeeQueryTool implements ChatbotTool {

    public static final String TOOL_NAME = "query_employee";

    private final ChatbotQuerySupport support;

    @Autowired(required = false)
    private UserRepository userRepository;

    @Autowired(required = false)
    private BranchRepository branchRepository;

    @Override
    public String getName() {
        return TOOL_NAME;
    }

    @Override
    public ToolSpec specForUser(User currentUser) {
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("self", Map.of(
                "type", "boolean",
                "description", "Đặt true khi hỏi thông tin danh bạ của CHÍNH NGƯỜI ĐANG CHAT ('tôi', 'của tôi', 'mình')."
        ));
        props.put("id", Map.of(
                "type", "integer",
                "description", "ID nhân sự (chỉ điền khi bước trước hoặc bảng thực thể đã cung cấp đúng id đó; KHÔNG tự đoán id cho tên mới)."
        ));
        props.put("name", Map.of(
                "type", "string",
                "description", "Họ tên hoặc email nhân sự cần tìm."
        ));
        props.put("departmentId", Map.of(
                "type", "integer",
                "description", "Lọc nhân sự thuộc phòng ban có departmentId này."
        ));
        props.put("departmentName", Map.of(
                "type", "string",
                "description", "Lọc nhân sự theo tên phòng ban."
        ));
        props.put("branchId", Map.of(
                "type", "integer",
                "description", "Lọc nhân sự thuộc chi nhánh có branchId này."
        ));
        props.put("branchName", Map.of(
                "type", "string",
                "description", "Lọc nhân sự theo tên chi nhánh."
        ));
        props.put("jobTitle", Map.of(
                "type", "string",
                "description", "Lọc theo chức danh (vd: 'Trưởng phòng', 'Giám đốc Chi nhánh', 'Nhân viên')."
        ));

        return new ToolSpec(
                TOOL_NAME,
                "Tra cứu danh bạ nhân sự (họ tên, email, chức danh, phòng ban, chi nhánh, quản lý trực tiếp, giám đốc chi nhánh). Trả về userId để dùng tiếp cho các tool chấm công/lịch/phép/lương.",
                Map.of(
                        "type", "object",
                        "properties", props
                )
        );
    }

    @Override
    @Transactional(readOnly = true)
    public String execute(ToolExecutionContext context, Map<String, Object> arguments) {
        if (userRepository == null) {
            return support.toJson(Map.of("status", "UNAVAILABLE", "entity", "USER"));
        }
        Map<String, Object> args = arguments != null ? arguments : Map.of();
        User currentUser = context.getCurrentUser();
        boolean self = support.asBoolean(args.get("self"));
        Long id = support.parsePositiveLong(args.get("id"));
        String name = support.asString(args.get("name"));
        Long deptId = support.parsePositiveLong(args.get("departmentId"));
        String deptName = support.asString(args.get("departmentName"));
        Long branchId = support.parsePositiveLong(args.get("branchId"));
        String branchName = support.asString(args.get("branchName"));
        String jobTitle = support.asString(args.get("jobTitle"));

        log.info("[TOOL:query_employee] self={} id={} name={} deptId={} deptName={} branchId={} branchName={} jobTitle={}",
                self, id, name, deptId, deptName, branchId, branchName, jobTitle);

        List<User> matched = resolveUsers(self, id, name, deptId, deptName, branchId, branchName, jobTitle, currentUser);
        List<Map<String, Object>> items = new ArrayList<>(matched.size());
        List<EntityRef> refs = new ArrayList<>(matched.size());

        for (User u : matched) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", u.getId());
            row.put("fullName", u.getFullName());
            row.put("email", u.getEmail());
            row.put("jobTitle", support.resolveJobTitleDisplay(u));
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
            Branch effectiveBranch = support.resolveEffectiveBranch(u);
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
            if (support.canAccessPrivateUser(u.getId(), currentUser, "user:read")) {
                if (u.getEmployeeCode() != null) row.put("employeeCode", u.getEmployeeCode());
                if (u.getBankName() != null) row.put("bankName", u.getBankName());
            }
            items.add(row);
            refs.add(EntityRef.user(u.getId(), u.getFullName()));
        }

        Map<String, EntityRef> rel = new LinkedHashMap<>();
        if (matched.size() == 1) {
            User u = matched.get(0);
            if (u.getDepartmentEntity() != null) {
                rel.put("department", EntityRef.department(u.getDepartmentEntity().getId(), u.getDepartmentEntity().getDepartmentName()));
                if (u.getDepartmentEntity().getManager() != null && !Objects.equals(u.getDepartmentEntity().getManager().getId(), u.getId())) {
                    rel.put("lineManager", EntityRef.user(u.getDepartmentEntity().getManager().getId(), u.getDepartmentEntity().getManager().getFullName()));
                }
            }
            Branch b = support.resolveEffectiveBranch(u);
            if (b != null) {
                rel.put("branch", EntityRef.branch(b.getId(), b.getBranchName()));
                if (b.getManager() != null && !Objects.equals(b.getManager().getId(), u.getId())) {
                    rel.put("branchManager", EntityRef.user(b.getManager().getId(), b.getManager().getFullName()));
                }
            }
        }
        support.recordMemory(currentUser, refs, rel);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("status", items.isEmpty() ? "EMPTY" : "OK");
        out.put("totalEmployees", items.size());
        out.put("employees", items);
        String json = support.toJson(out);
        context.addDatabaseFact(json);
        return json;
    }

    private List<User> resolveUsers(
            boolean self, Long id, String name,
            Long deptId, String deptName,
            Long branchId, String branchName,
            String jobTitle, User currentUser) {
        if (self && currentUser != null) {
            return support.resolveTargetUser(null, true, currentUser).map(List::of).orElse(List.of());
        }
        boolean mismatchedExplicitId = false;
        if (id != null) {
            Optional<User> byId = userRepository.findById(id);
            if (byId.isPresent() && (name == null || support.matchesUserName(byId.get(), name))) {
                return List.of(byId.get());
            }
            if (name == null) {
                return List.of();
            }
            mismatchedExplicitId = true;
        }

        Long resolvedDeptId = deptId;
        if (resolvedDeptId == null && deptName != null) {
            resolvedDeptId = support.resolveDepartmentIdByName(deptName);
            if (resolvedDeptId == null) return List.of();
        }
        Long resolvedBranchId = branchId;
        if (resolvedBranchId == null && branchName != null) {
            resolvedBranchId = support.resolveBranchIdByName(branchName);
            if (resolvedBranchId == null) return List.of();
        }

        Branch targetBranch = (resolvedBranchId != null && branchRepository != null)
                ? branchRepository.findById(resolvedBranchId).orElse(null)
                : null;
        Long branchMgrId = (targetBranch != null && targetBranch.getManager() != null)
                ? targetBranch.getManager().getId()
                : null;

        List<User> all = userRepository.findAll();
        List<User> result = new ArrayList<>();
        for (User u : all) {
            if (resolvedDeptId != null && (u.getDepartmentEntity() == null || !Objects.equals(u.getDepartmentEntity().getId(), resolvedDeptId))) {
                continue;
            }
            if (resolvedBranchId != null) {
                Branch effBranch = support.resolveEffectiveBranch(u);
                boolean inBranch = (effBranch != null && Objects.equals(effBranch.getId(), resolvedBranchId))
                        || Objects.equals(u.getId(), branchMgrId);
                if (!inBranch) continue;
            }
            if (name != null && !support.matchesUserName(u, name)) continue;
            if (jobTitle != null && !support.matchesJobTitle(u, jobTitle)) continue;
            result.add(u);
        }
        if (result.isEmpty() && mismatchedExplicitId && name != null && deptName == null && branchName == null) {
            for (User u : all) {
                if (support.matchesUserName(u, name)) {
                    result.add(u);
                }
            }
        }
        return result;
    }
}

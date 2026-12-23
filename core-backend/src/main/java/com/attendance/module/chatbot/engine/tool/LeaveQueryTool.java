package com.attendance.module.chatbot.engine.tool;

import com.attendance.enums.EmployeeRequestType;
import com.attendance.module.auth.model.User;
import com.attendance.module.chatbot.service.client.ToolSpec;
import com.attendance.module.leave.model.EmployeeRequest;
import com.attendance.module.leave.model.EmployeeRequestPayload;
import com.attendance.module.leave.repository.EmployeeRequestRepository;
import com.attendance.module.leave.service.AnnualLeaveService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.*;

/**
 * Tool tra cứu số ngày phép năm còn lại và danh sách đơn xin nghỉ phép của nhân sự (RBAC cứng).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class LeaveQueryTool implements ChatbotTool, DomainContextContributor {

    public static final String TOOL_NAME = "query_leave";
    public static final String DOMAIN = "LEAVE";

    private final ChatbotQuerySupport support;

    @Autowired(required = false)
    private AnnualLeaveService annualLeaveService;

    @Autowired(required = false)
    private EmployeeRequestRepository employeeRequestRepository;

    @Override
    public String getName() {
        return TOOL_NAME;
    }

    @Override
    public ToolSpec specForUser(User currentUser) {
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("self", Map.of(
                "type", "boolean",
                "description", "Đặt true khi hỏi phép năm / đơn nghỉ của chính người đang chat."
        ));
        props.put("userId", Map.of(
                "type", "integer",
                "description", "ID nhân sự cần tra cứu (khi hỏi theo đại từ/ngữ cảnh)."
        ));
        props.put("userName", Map.of(
                "type", "string",
                "description", "Họ tên nhân sự cần tra cứu (ưu tiên truyền userName khi câu hỏi nêu rõ tên người)."
        ));
        props.put("departmentId", Map.of(
                "type", "integer",
                "description", "ID phòng ban (dùng khi cần thống kê đơn nghỉ phép của cả phòng ban)."
        ));
        props.put("branchId", Map.of(
                "type", "integer",
                "description", "ID chi nhánh (dùng khi cần thống kê đơn nghỉ phép của cả chi nhánh)."
        ));
        props.put("year", Map.of(
                "type", "integer",
                "description", "Năm cần tra cứu quỹ phép (VD 2027 khi xin nghỉ tháng 1/2027). Bắt buộc truyền đúng năm của ngày nghỉ nếu khác năm hiện tại."
        ));
        props.put("startDate", Map.of(
                "type", "string",
                "description", "Tùy chọn lọc đơn nghỉ từ ngày YYYY-MM-DD (đồng thời xác định năm tính quỹ phép)."
        ));
        props.put("endDate", Map.of(
                "type", "string",
                "description", "Tùy chọn lọc đơn nghỉ đến ngày YYYY-MM-DD."
        ));

        return new ToolSpec(
                TOOL_NAME,
                "Tra cứu số ngày phép năm còn lại và danh sách đơn xin nghỉ phép của 1 nhân sự (có kiểm quyền RBAC cứng).",
                Map.of(
                        "type", "object",
                        "properties", props
                )
        );
    }

    @Override
    @Transactional(readOnly = true)
    public String execute(ToolExecutionContext context, Map<String, Object> arguments) {
        Map<String, Object> args = arguments != null ? arguments : Map.of();
        User currentUser = context.getCurrentUser();
        boolean self = support.asBoolean(args.get("self"));
        Long userId = support.parsePositiveLong(args.get("userId"));
        String userName = support.asString(args.get("userName"));
        Long departmentId = support.parsePositiveLong(args.get("departmentId"));
        Long branchId = support.parsePositiveLong(args.get("branchId"));
        LocalDate today = context.getToday() != null ? context.getToday() : LocalDate.now();
        LocalDate start = support.parseDate(args.get("startDate"), null);
        LocalDate end = support.parseDate(args.get("endDate"), start);
        Integer explicitYear = support.parsePositiveInt(args.get("year"));
        int year = (explicitYear != null && explicitYear >= 2000 && explicitYear <= 2100)
                ? explicitYear
                : (start != null ? start.getYear() : today.getYear());

        if (!self && userId == null && userName == null && (departmentId != null || branchId != null)) {
            return executeUnitLeaveStats(context, currentUser, departmentId, branchId, start, end);
        }

        Optional<User> targetOpt = support.resolveTargetUser(userId, self, userName, currentUser);
        if (targetOpt.isEmpty()) {
            return support.toJson(Map.of("status", "EMPTY", "message", "Không tìm thấy nhân sự phù hợp."));
        }
        User target = targetOpt.get();

        log.info("[TOOL:query_leave] targetUserId={} year={} range={}..{}", target.getId(), year, start, end);

        if (!support.canAccessPrivateUser(target.getId(), currentUser, "leave:read")) {
            String deniedMsg = "Bạn không có quyền xem dữ liệu nghỉ phép của nhân sự được yêu cầu.";
            context.markPermissionDenied(deniedMsg);
            return support.toJson(Map.of("status", "PERMISSION_DENIED", "message", deniedMsg));
        }

        Double availableDays = null;
        if (annualLeaveService != null) {
            try {
                AnnualLeaveService.Balance bal = annualLeaveService.balance(target.getId(), year);
                if (bal != null) availableDays = (double) bal.availableDays();
            } catch (Exception e) {
                log.debug("Không lấy được số dư phép năm của userId={}: {}", target.getId(), e.getMessage());
            }
        }

        List<Map<String, Object>> reqList = new ArrayList<>();
        if (employeeRequestRepository != null) {
            List<EmployeeRequest> all = employeeRequestRepository.findByRequestTypeInAndUserIdOrderByCreatedAtDesc(
                    List.of(EmployeeRequestType.LEAVE, EmployeeRequestType.OVERTIME), target.getId());
            if (all != null) {
                for (EmployeeRequest lr : all) {
                    LocalDate lrStart = lr.getStartDate() != null ? lr.getStartDate().toLocalDate() : null;
                    LocalDate lrEnd = lr.getEndDate() != null ? lr.getEndDate().toLocalDate() : lrStart;
                    if (start != null && lrEnd != null && lrEnd.isBefore(start)) continue;
                    if (end != null && lrStart != null && lrStart.isAfter(end)) continue;
                    String type = EmployeeRequestPayload.parseLeave(lr.getPayloadJson()).type();
                    if (type == null && lr.getRequestType() != null) type = lr.getRequestType().name();
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("id", lr.getId());
                    row.put("type", type);
                    row.put("startDate", lrStart != null ? lrStart.toString() : null);
                    row.put("endDate", lrEnd != null ? lrEnd.toString() : null);
                    row.put("status", lr.getStatus() != null ? lr.getStatus().name() : null);
                    row.put("reason", lr.getReason());
                    reqList.add(row);
                    if (reqList.size() >= 15) break;
                }
            }
        }

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("status", "OK");
        out.put("user", support.buildUserBrief(target));
        out.put("year", year);
        if (availableDays != null) out.put("annualLeaveAvailableDays", availableDays);
        if (annualLeaveService != null && start != null && end != null && start.getYear() != end.getYear()) {
            Map<String, Double> byYear = new LinkedHashMap<>();
            if (availableDays != null) byYear.put(String.valueOf(start.getYear()), availableDays);
            try {
                AnnualLeaveService.Balance endBal = annualLeaveService.balance(target.getId(), end.getYear());
                if (endBal != null) byYear.put(String.valueOf(end.getYear()), (double) endBal.availableDays());
            } catch (Exception ignored) { }
            if (!byYear.isEmpty()) out.put("annualLeaveByYear", byYear);
        }
        out.put("requests", reqList);

        String json = support.toJson(out);
        context.addDatabaseFact(json);
        return json;
    }

    private String executeUnitLeaveStats(
            ToolExecutionContext context,
            User currentUser,
            Long departmentId,
            Long branchId,
            LocalDate start,
            LocalDate end) {
        boolean authorized = departmentId != null
                ? support.canAccessDepartment(departmentId, currentUser, "leave:read")
                : support.canAccessBranch(branchId, currentUser, "leave:read");
        if (!authorized) {
            String deniedMsg = "Bạn không có quyền xem thống kê nghỉ phép của đơn vị được yêu cầu.";
            context.markPermissionDenied(deniedMsg);
            return support.toJson(Map.of("status", "PERMISSION_DENIED", "message", deniedMsg));
        }

        List<User> unitUsers = support.resolveUsersInUnit(departmentId, branchId);
        int approved = 0;
        int pending = 0;
        int rejected = 0;
        List<Map<String, Object>> reqList = new ArrayList<>();

        if (employeeRequestRepository != null) {
            for (User u : unitUsers) {
                List<EmployeeRequest> list = employeeRequestRepository.findByRequestTypeInAndUserIdOrderByCreatedAtDesc(
                        List.of(EmployeeRequestType.LEAVE, EmployeeRequestType.OVERTIME), u.getId());
                if (list == null) continue;
                for (EmployeeRequest lr : list) {
                    LocalDate lrStart = lr.getStartDate() != null ? lr.getStartDate().toLocalDate() : null;
                    LocalDate lrEnd = lr.getEndDate() != null ? lr.getEndDate().toLocalDate() : lrStart;
                    if (start != null && lrEnd != null && lrEnd.isBefore(start)) continue;
                    if (end != null && lrStart != null && lrStart.isAfter(end)) continue;
                    String st = lr.getStatus() != null ? lr.getStatus().name() : "UNKNOWN";
                    if ("APPROVED".equalsIgnoreCase(st)) approved++;
                    else if ("PENDING".equalsIgnoreCase(st)) pending++;
                    else if ("REJECTED".equalsIgnoreCase(st)) rejected++;

                    String type = EmployeeRequestPayload.parseLeave(lr.getPayloadJson()).type();
                    if (type == null && lr.getRequestType() != null) type = lr.getRequestType().name();
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("id", lr.getId());
                    row.put("fullName", u.getFullName());
                    row.put("type", type);
                    row.put("startDate", lrStart != null ? lrStart.toString() : null);
                    row.put("endDate", lrEnd != null ? lrEnd.toString() : null);
                    row.put("status", st);
                    reqList.add(row);
                }
            }
        }

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("status", "OK");
        if (departmentId != null) out.put("departmentId", departmentId);
        if (branchId != null) out.put("branchId", branchId);
        out.put("unitSummary", Map.of(
                "totalEmployees", unitUsers.size(),
                "totalRequests", approved + pending + rejected,
                "approvedCount", approved,
                "pendingCount", pending,
                "rejectedCount", rejected
        ));
        out.put("requests", reqList);
        String json = support.toJson(out);
        context.addDatabaseFact(json);
        return json;
    }

    @Override
    public String domain() {
        return DOMAIN;
    }

    @Override
    public String requiredPermission() {
        return "leave:read";
    }

    @Override
    public Set<String> enrichesDomains() {
        return Set.of("ATTENDANCE");
    }

    @Override
    public int causalOrder() {
        return 20;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Map<String, Object>> contribute(DomainContextRequest request) {
        if (request == null || request.executionContext() == null) {
            return Optional.empty();
        }
        Long targetUserId = request.getLong(DomainContextRequest.KEY_USER_ID);
        LocalDate start = request.getDate(DomainContextRequest.KEY_START_DATE);
        LocalDate end = request.getDate(DomainContextRequest.KEY_END_DATE);
        if (targetUserId == null || start == null) {
            return Optional.empty();
        }
        if (end == null || end.isBefore(start)) end = start;
        User currentUser = request.executionContext().getCurrentUser();
        if (!support.canAccessPrivateUser(targetUserId, currentUser, "leave:read")) {
            return Optional.empty();
        }
        int approved = 0;
        int pending = 0;
        if (employeeRequestRepository != null) {
            List<EmployeeRequest> all = employeeRequestRepository.findByRequestTypeInAndUserIdOrderByCreatedAtDesc(
                    List.of(EmployeeRequestType.LEAVE, EmployeeRequestType.OVERTIME), targetUserId);
            if (all != null) {
                for (EmployeeRequest lr : all) {
                    LocalDate lrStart = lr.getStartDate() != null ? lr.getStartDate().toLocalDate() : null;
                    LocalDate lrEnd = lr.getEndDate() != null ? lr.getEndDate().toLocalDate() : lrStart;
                    if (lrEnd != null && lrEnd.isBefore(start)) continue;
                    if (lrStart != null && lrStart.isAfter(end)) continue;
                    if (lr.getStatus() != null && "APPROVED".equalsIgnoreCase(lr.getStatus().name())) approved++;
                    else if (lr.getStatus() != null && "PENDING".equalsIgnoreCase(lr.getStatus().name())) pending++;
                }
            }
        }
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("approvedLeaveRequestsInPeriod", approved);
        summary.put("pendingLeaveRequestsInPeriod", pending);
        return Optional.of(summary);
    }
}

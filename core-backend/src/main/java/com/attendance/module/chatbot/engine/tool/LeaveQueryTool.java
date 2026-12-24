package com.attendance.module.chatbot.engine.tool;

import com.attendance.enums.EmployeeRequestType;
import com.attendance.module.auth.model.User;
import com.attendance.module.chatbot.engine.common.PeriodInfo;
import com.attendance.module.chatbot.engine.common.PeriodLookup;
import com.attendance.module.chatbot.engine.common.ToolResponse;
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

    @Autowired(required = false)
    private PeriodLookup periodLookup;

    @Override
    public String getName() {
        return TOOL_NAME;
    }

    @Override
    public boolean exposeToChatAgent() {
        return false;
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
        props.put("scope", Map.of(
                "type", "string",
                "enum", List.of("DEPARTMENT", "BRANCH", "COMPANY"),
                "description", "Phạm vi thống kê tập thể: DEPARTMENT (kèm departmentId), BRANCH (kèm branchId), hoặc COMPANY (toàn công ty)."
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
        if (support.hasInvalidDate(args.get("startDate")) || support.hasInvalidDate(args.get("endDate"))) {
            return support.toJson(Map.of("status", "EMPTY", "message", "Định dạng ngày không hợp lệ, cần định dạng YYYY-MM-DD."));
        }
        LocalDate today = context.getToday() != null ? context.getToday() : LocalDate.now();
        LocalDate start = support.parseDate(args.get("startDate"), null);
        LocalDate end = support.parseDate(args.get("endDate"), start);
        Integer explicitYear = support.parsePositiveInt(args.get("year"));
        int year = (explicitYear != null && explicitYear >= 2000 && explicitYear <= 2100)
                ? explicitYear
                : (start != null ? start.getYear() : today.getYear());

        ChatbotQuerySupport.TargetResolution resolved = support.resolveTarget(args, currentUser, "leave:read");
        if (!resolved.isOk()) {
            if (resolved.isPermissionDenied()) {
                context.markPermissionDenied(resolved.message());
            }
            return support.toJson(Map.of("status", resolved.status(), "message", resolved.message()));
        }
        if (resolved.isUnit()) {
            return executeUnitLeaveStats(context, resolved, start, end);
        }
        User target = resolved.singleUser();

        log.info("[TOOL:query_leave] targetUserId={} year={} range={}..{}", target.getId(), year, start, end);

        AnnualLeaveService.Balance balance = null;
        String balanceError = null;
        if (annualLeaveService != null) {
            try {
                balance = annualLeaveService.balance(target.getId(), year);
            } catch (Exception e) {
                log.debug("Không lấy được số dư phép năm của userId={}: {}", target.getId(), e.getMessage());
                balanceError = e.getMessage();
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
        PeriodInfo leaveInfo = (periodLookup != null ? periodLookup : new PeriodLookup())
                .leavePeriod(balance, balanceError, year);
        if (balance != null || balanceError != null) {
            out.put("annualLeavePeriodInitialized", leaveInfo.exists());
            if (balance != null && balance.periodInitialized()) {
                out.put("annualLeaveAvailableDays", (double) balance.availableDays());
            }
        }
        if (annualLeaveService != null && start != null && end != null && start.getYear() != end.getYear()) {
            Map<String, Object> byYear = new LinkedHashMap<>();
            if (balance != null) {
                byYear.put(String.valueOf(start.getYear()),
                        balance.periodInitialized() ? (double) balance.availableDays() : "CHUA_KHOI_TAO");
            }
            try {
                AnnualLeaveService.Balance endBal = annualLeaveService.balance(target.getId(), end.getYear());
                if (endBal != null) {
                    byYear.put(String.valueOf(end.getYear()),
                            endBal.periodInitialized() ? (double) endBal.availableDays() : "CHUA_KHOI_TAO");
                }
            } catch (Exception ignored) { }
            if (!byYear.isEmpty()) out.put("annualLeaveByYear", byYear);
        }
        out.put("requests", reqList);

        String json = support.toJson(ToolResponse.from(leaveInfo, out).toMap());
        context.addDatabaseFact(json);
        return json;
    }

    private String executeUnitLeaveStats(
            ToolExecutionContext context,
            ChatbotQuerySupport.TargetResolution resolved,
            LocalDate start,
            LocalDate end) {
        List<User> unitUsers = resolved.unitUsers() != null ? resolved.unitUsers() : List.of();
        Long departmentId = resolved.departmentId();
        Long branchId = resolved.branchId();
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

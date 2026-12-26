package com.attendance.module.chatbot.engine.tool;

import com.attendance.module.auth.model.User;
import com.attendance.module.chatbot.service.client.ToolSpec;
import com.attendance.module.system.dto.WorkflowNotificationDTO;
import com.attendance.module.system.service.WorkflowNotificationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

/**
 * Tool Chatbot tra cứu nhắc việc nghiệp vụ đang chờ xử lý của người dùng hiện tại
 * và tiến độ chuỗi xử lý bảng lương / lệnh chi (đang dừng ở bước nào, ai phụ trách bước tiếp theo).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PendingRemindersTool implements ChatbotTool {

    public static final String TOOL_NAME = "query_pending_reminders";

    private final ChatbotQuerySupport support;

    @Autowired(required = false)
    private WorkflowNotificationService notificationService;

    @Autowired(required = false)
    private JdbcTemplate jdbc;

    @Override
    public String getName() {
        return TOOL_NAME;
    }

    @Override
    public boolean exposeToChatAgent() {
        return true;
    }

    @Override
    public ToolSpec specForUser(User currentUser) {
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("month", Map.of(
                "type", "integer",
                "description", "Tháng (1..12) nếu người dùng hỏi tiến độ luồng lương/lệnh chi của một kỳ cụ thể (tùy chọn)."
        ));
        props.put("year", Map.of(
                "type", "integer",
                "description", "Năm (vd 2026) nếu hỏi tiến độ kỳ lương cụ thể (tùy chọn)."
        ));
        return new ToolSpec(
                TOOL_NAME,
                "Tra cứu danh sách đầu việc nghiệp vụ đang chờ người dùng hiện tại xử lý (tính lương, thẩm tra, HR xác nhận, duyệt lương, tạo/ký/gửi/đối soát lệnh chi, khóa công, duyệt đơn từ) và tiến độ luồng lương kèm người phụ trách bước tiếp theo.",
                Map.of("type", "object", "properties", props)
        );
    }

    @Override
    @Transactional(readOnly = true)
    public String execute(ToolExecutionContext context, Map<String, Object> arguments) {
        User current = context.getCurrentUser();
        if (current == null || notificationService == null) {
            return support.toJson(Map.of("status", "UNAVAILABLE"));
        }
        Map<String, Object> args = arguments != null ? arguments : Map.of();
        WorkflowNotificationDTO.PendingRemindersResponse reminders = notificationService.getPendingReminders(current);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("status", "OK");
        out.put("user", current.getFullName());
        out.put("totalPendingForMe", reminders.totalPending());
        out.put("myPendingReminders", reminders.items());

        Integer month = parseInteger(args.get("month"));
        Integer year = parseInteger(args.get("year"));
        if (month != null && year != null && jdbc != null) {
            out.put("payrollPipelineStatus", inspectPayrollPipeline(month, year));
        }

        String json = support.toJson(out);
        context.addDatabaseFact(json);
        return json;
    }

    private Map<String, Object> inspectPayrollPipeline(int month, int year) {
        Map<String, Object> info = new LinkedHashMap<>();
        info.put("month", month);
        info.put("year", year);
        List<Map<String, Object>> periods = jdbc.queryForList(
                "SELECT id, status, current_revision FROM timesheet_periods WHERE month = ? AND year = ?",
                month, year);
        if (periods.isEmpty()) {
            info.put("stage", "NO_TIMESHEET_PERIOD");
            info.put("summary", String.format("Chưa khởi tạo kỳ bảng công Tháng %02d/%d.", month, year));
            return info;
        }
        Map<String, Object> tp = periods.get(0);
        long tpId = ((Number) tp.get("id")).longValue();
        String tsStatus = String.valueOf(tp.get("status"));
        info.put("timesheetStatus", tsStatus);
        if (!"LOCKED".equalsIgnoreCase(tsStatus)) {
            info.put("stage", "TIMESHEET_OPEN");
            info.put("nextAction", "Xác nhận phòng ban và Khóa bảng công");
            info.put("nextOwners", notificationService.findActiveUserNamesWithPermission("timesheet:lock_company", List.of()));
            return info;
        }

        List<Map<String, Object>> revs = jdbc.queryForList("""
                SELECT r.id, r.revision_number, r.state, r.maker_id, r.checker_id, r.hr_confirmer_id, r.approver_id
                FROM payroll_revisions r
                JOIN payroll_runs pr ON pr.id = r.run_id
                WHERE pr.timesheet_period_id = ?
                ORDER BY CASE WHEN r.state IN ('PAID','APPROVED') THEN 0 ELSE 1 END, r.revision_number DESC
                LIMIT 1
                """, tpId);
        if (revs.isEmpty() || "INVALIDATED".equals(revs.get(0).get("state")) || "DRAFT".equals(revs.get(0).get("state"))) {
            info.put("stage", "AWAITING_PAYROLL_CALCULATION");
            info.put("nextAction", "Tính lương kỳ");
            info.put("nextOwners", notificationService.findActiveUserNamesWithPermission("payroll:calculate", List.of()));
            return info;
        }
        Map<String, Object> rev = revs.get(0);
        long revId = ((Number) rev.get("id")).longValue();
        String revState = String.valueOf(rev.get("state"));
        Long makerId = rev.get("maker_id") != null ? ((Number) rev.get("maker_id")).longValue() : null;
        Long checkerId = rev.get("checker_id") != null ? ((Number) rev.get("checker_id")).longValue() : null;
        Long hrId = rev.get("hr_confirmer_id") != null ? ((Number) rev.get("hr_confirmer_id")).longValue() : null;
        info.put("payrollRevisionNumber", rev.get("revision_number"));
        info.put("payrollState", revState);

        switch (revState) {
            case "CALCULATED" -> {
                info.put("stage", "AWAITING_VERIFY");
                info.put("nextAction", "Thẩm tra bảng lương");
                info.put("nextOwners", notificationService.findActiveUserNamesWithPermission("payroll:verify", nonNullList(makerId)));
                return info;
            }
            case "VERIFIED" -> {
                info.put("stage", "AWAITING_HR_CONFIRM");
                info.put("nextAction", "Nhân sự xác nhận bảng lương");
                info.put("nextOwners", notificationService.findActiveUserNamesWithPermission("payroll:hr_confirm", nonNullList(makerId, checkerId)));
                return info;
            }
            case "HR_CONFIRMED" -> {
                info.put("stage", "AWAITING_APPROVE");
                info.put("nextAction", "Tổng Giám đốc phê duyệt bảng lương");
                info.put("nextOwners", notificationService.findActiveUserNamesWithPermission("payroll:approve", nonNullList(makerId, checkerId, hrId)));
                return info;
            }
            case "PAID" -> {
                info.put("stage", "COMPLETED_PAID");
                info.put("nextAction", "Hoàn tất chi trả lương");
                return info;
            }
            default -> {
                // APPROVED -> kiểm tra lệnh chi
                List<Map<String, Object>> orders = jdbc.queryForList(
                        "SELECT id, order_code, status, created_by_user_id FROM bank_disbursement_orders WHERE payroll_revision_id = ? ORDER BY id DESC LIMIT 1",
                        revId);
                if (orders.isEmpty()) {
                    info.put("stage", "AWAITING_DISBURSEMENT_CREATE");
                    info.put("nextAction", "Tạo Lệnh chi lương nháp");
                    info.put("nextOwners", notificationService.findActiveUserNamesWithPermission("disbursement:create", List.of()));
                    return info;
                }
                Map<String, Object> order = orders.get(0);
                String orderStatus = String.valueOf(order.get("status"));
                Long creatorId = order.get("created_by_user_id") != null ? ((Number) order.get("created_by_user_id")).longValue() : null;
                info.put("disbursementOrderCode", order.get("order_code"));
                info.put("disbursementStatus", orderStatus);
                switch (orderStatus) {
                    case "DRAFT" -> {
                        info.put("stage", "AWAITING_DISBURSEMENT_SIGN");
                        info.put("nextAction", "Ký số PKI lệnh chi lương");
                        info.put("nextOwners", notificationService.findActiveUserNamesWithPermission("disbursement:sign_approve", nonNullList(creatorId)));
                    }
                    case "SIGNED" -> {
                        info.put("stage", "AWAITING_DISBURSEMENT_DISPATCH");
                        info.put("nextAction", "Xuất UNC / Gửi ngân hàng xử lý");
                        info.put("nextOwners", notificationService.findActiveUserNamesWithPermission("payroll:export_unc", List.of()));
                    }
                    case "EXPORTED_PENDING_RECONCILIATION", "PROCESSING" -> {
                        info.put("stage", "AWAITING_BANK_RECONCILE");
                        info.put("nextAction", "Đối soát kết quả ngân hàng");
                        info.put("nextOwners", notificationService.findActiveUserNamesWithPermission("payroll:reconcile_paid", List.of()));
                    }
                    case "SUCCESS" -> {
                        info.put("stage", "COMPLETED_PAID");
                        info.put("nextAction", "Hoàn tất chi trả lương");
                    }
                    default -> {
                        info.put("stage", "DISBURSEMENT_" + orderStatus);
                        info.put("nextAction", "Kiểm tra và lập lại khoản chi thất bại");
                        info.put("nextOwners", notificationService.findActiveUserNamesWithPermission("disbursement:create", List.of()));
                    }
                }
                return info;
            }
        }
    }

    private static Integer parseInteger(Object raw) {
        if (raw == null) return null;
        if (raw instanceof Number n) return n.intValue();
        try {
            return Integer.parseInt(String.valueOf(raw).trim());
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private static List<Long> nonNullList(Long... ids) {
        List<Long> out = new ArrayList<>();
        for (Long id : ids) {
            if (id != null) out.add(id);
        }
        return out;
    }
}

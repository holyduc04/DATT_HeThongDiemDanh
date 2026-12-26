package com.attendance.module.chatbot.engine.tool;

import com.attendance.module.auth.model.User;
import com.attendance.module.chatbot.engine.graph.DomainGraphQueryService;
import com.attendance.module.chatbot.service.client.ToolSpec;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.*;

/**
 * Tool MCP đọc duy nhất của toàn hệ thống ({@code query_domain_graph}):
 * chạy trên nền Base Graph tổ chức (tĩnh) kết hợp Lớp Cạnh Động (DAG nhân-quả gồm quyền hạn,
 * quy chế/thông báo, lịch làm việc, nghỉ phép/OT, chấm công và bảng lương).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DomainGraphQueryTool implements ChatbotTool {

    public static final String TOOL_NAME = "query_domain_graph";

    private final DomainGraphQueryService graphQueryService;
    private final ChatbotQuerySupport support;

    @Override
    public String getName() {
        return TOOL_NAME;
    }

    @Override
    public ToolSpec specForUser(User currentUser) {
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("focus", Map.of(
                "type", "array",
                "items", Map.of(
                        "type", "string",
                        "enum", List.of("ORG", "PERMISSION", "POLICY", "SCHEDULE", "ATTENDANCE", "LEAVE", "PAYROLL", "OVERVIEW")
                ),
                "description", "BẮT BUỘC. Chọn 1 hoặc nhiều miền trọng tâm cần tra cứu trên đồ thị liên kết: "
                        + "ORG (cơ cấu chi nhánh/phòng ban/nhân sự/chức danh), "
                        + "PERMISSION (quyền thực tế của người đang chat trong DB), "
                        + "POLICY (quy chế & thông báo, cả hiệu lực lẫn bị thay thế), "
                        + "SCHEDULE (ca làm việc, ngày lễ, làm bù/hoán đổi), "
                        + "ATTENDANCE (chấm công, thống kê công), "
                        + "LEAVE (quỹ phép năm, đơn nghỉ/OT/đổi ca/giải trình), "
                        + "PAYROLL (lương cơ bản hợp đồng, phụ cấp, bảo hiểm BHXH/BHYT/BHTN, tỷ lệ % đóng bảo hiểm, trần lương vùng, hợp đồng lao động, phiếu lương, trạng thái lệnh chi trả ngân hàng, kỳ lương), "
                        + "OVERVIEW (tổng quan điều hành, KPI điểm danh hôm nay, xu hướng chuyên cần 7 ngày, tiến độ xác nhận bảng công phòng ban, trạng thái kỳ lương và danh sách đầu việc đang chờ duyệt — dành cho quản lý/HR/Giám đốc). "
                        + "Ví dụ: hỏi quyền thêm ca OT -> ['ORG','PERMISSION','SCHEDULE']; hỏi tạo đơn nghỉ -> ['SCHEDULE','LEAVE']; hỏi tổng quan hôm nay / việc chờ duyệt -> ['OVERVIEW']."
        ));
        props.put("self", Map.of(
                "type", "boolean",
                "description", "Đặt true khi hỏi về chính người đang trò chuyện ('tôi', 'của tôi', 'mình')."
        ));
        props.put("scope", Map.of(
                "type", "string",
                "enum", List.of("SELF", "DEPARTMENT", "BRANCH", "COMPANY"),
                "description", "Phạm vi tra cứu khi hỏi cấp đơn vị: COMPANY (toàn công ty), DEPARTMENT (phòng ban), BRANCH (chi nhánh), SELF (cá nhân)."
        ));
        props.put("name", Map.of(
                "type", "string",
                "description", "Tên nhân sự / phòng ban / chi nhánh / chức danh cụ thể nêu trong câu hỏi."
        ));
        props.put("nodeType", Map.of(
                "type", "string",
                "enum", List.of("USER", "DEPARTMENT", "BRANCH", "JOB_TITLE"),
                "description", "Loại nút trên đồ thị tổ chức khi focus chứa ORG (dùng để liệt kê hoặc lọc theo loại)."
        ));
        props.put("departmentName", Map.of(
                "type", "string",
                "description", "Tên phòng ban cần lọc hoặc tra cứu (vd: 'Phòng Nhân sự')."
        ));
        props.put("branchName", Map.of(
                "type", "string",
                "description", "Tên chi nhánh cần lọc hoặc tra cứu (vd: 'Chi nhánh Hà Nội')."
        ));
        props.put("date", Map.of(
                "type", "string",
                "description", "Một ngày cụ thể chuẩn ISO YYYY-MM-DD (vd: '2027-01-01')."
        ));
        props.put("startDate", Map.of(
                "type", "string",
                "description", "Ngày bắt đầu chuẩn ISO YYYY-MM-DD (khi tra cứu theo khoảng ngày)."
        ));
        props.put("endDate", Map.of(
                "type", "string",
                "description", "Ngày kết thúc chuẩn ISO YYYY-MM-DD."
        ));
        props.put("month", Map.of(
                "type", "integer",
                "description", "Tháng (1-12) khi hỏi theo tháng (thông báo tháng 12, bảng lương tháng 11...)."
        ));
        props.put("year", Map.of(
                "type", "integer",
                "description", "Năm (vd: 2026, 2027)."
        ));
        props.put("permissionModule", Map.of(
                "type", "string",
                "enum", List.of("POLICY", "LEAVE", "ATTENDANCE", "CORRECTION", "SHIFT", "SCHEDULE", "PAYROLL", "ORGANIZATION", "USER", "SYSTEM"),
                "description", "BẮT BUỘC truyền khi focus chứa PERMISSION và người dùng hỏi chi tiết quyền của 1 nhóm/nghiệp vụ cụ thể: "
                        + "POLICY (chính sách & quy chế), LEAVE (nghỉ phép, khởi tạo phép năm, OT), ATTENDANCE (chấm công), "
                        + "CORRECTION (giải trình công), SHIFT (ca làm việc), SCHEDULE (phân ca), PAYROLL (lương/tạm ứng), "
                        + "ORGANIZATION (phòng ban/chi nhánh), USER (nhân sự/hồ sơ), SYSTEM (quản trị hệ thống)."
        ));
        props.put("query", Map.of(
                "type", "string",
                "description", "Từ khóa tìm kiếm nội dung quy chế/thông báo (khi focus chứa POLICY) hoặc lọc thêm quyền cụ thể trong nhóm (khi focus chứa PERMISSION)."
        ));
        props.put("documentType", Map.of(
                "type", "string",
                "enum", List.of("ALL", "POLICY", "ANNOUNCEMENT"),
                "description", "Loại văn bản khi focus chứa POLICY: ANNOUNCEMENT (thông báo), POLICY (quy chế), ALL (cả hai)."
        ));
        props.put("onlySuperseded", Map.of(
                "type", "boolean",
                "description", "Đặt true khi hỏi các quy chế/thông báo đã hết hiệu lực hoặc bị thay thế bởi văn bản mới."
        ));
        props.put("traceTo", Map.of(
                "type", "string",
                "description", "Tên hoặc nodeId đích khi cần kiểm tra quan hệ trực tiếp giữa 2 nút tổ chức (vd: 'Nguyễn Hoàng Phúc')."
        ));
        props.put("detail", Map.of(
                "type", "string",
                "enum", List.of("summary", "records"),
                "description", "Mức chi tiết: 'summary' (tổng hợp mặc định) hoặc 'records' (liệt kê chi tiết từng dòng chấm công/đơn từ)."
        ));

        return new ToolSpec(
                TOOL_NAME,
                "Truy vấn Đồ thị Nghiệp vụ thống nhất (Tổ chức, Quyền thực tế, Quy chế/Thông báo, Lịch/Ca, Nghỉ phép/OT, Chấm công, Lương) "
                        + "và tự động trả kèm các ngữ cảnh liên kết xuyên miền.",
                Map.of(
                        "type", "object",
                        "properties", props,
                        "required", List.of("focus")
                )
        );
    }

    @Override
    public String execute(ToolExecutionContext context, Map<String, Object> arguments) {
        Map<String, Object> args = arguments != null ? arguments : Map.of();
        log.info("[TOOL:query_domain_graph] args={}", args);
        Map<String, Object> result = graphQueryService.query(context, args);
        return support.toJson(result);
    }
}

package com.attendance.module.chatbot.engine.meta;

import com.attendance.module.auth.model.User;
import com.attendance.module.auth.service.DataScopeService;
import com.attendance.module.chatbot.engine.tool.ChatbotTool;
import com.attendance.module.chatbot.engine.tool.ToolExecutionContext;
import com.attendance.module.chatbot.service.client.ToolSpec;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.*;

/**
 * Meta-Tool #1 (Read-only / Plan Mode): Khám phá danh mục REST API được phép dùng theo quyền RBAC
 * và xem JSON Schema chính xác từ DTO/Controller gốc của hệ thống.
 */
@Component
@RequiredArgsConstructor
public class InspectApiCatalogTool implements ChatbotTool {

    public static final String TOOL_NAME = "inspect_api_catalog";

    private final ApiCatalogRegistry apiCatalogRegistry;

    @Autowired(required = false)
    private DataScopeService dataScopeService;

    @Override
    public String getName() {
        return TOOL_NAME;
    }

    @Override
    public ToolSpec specForUser(User currentUser) {
        List<ApiCatalogRegistry.ApiOperationSpec> allowed =
                apiCatalogRegistry.getAuthorizedOperations(currentUser, dataScopeService);
        StringBuilder opsSummary = new StringBuilder();
        for (ApiCatalogRegistry.ApiOperationSpec op : allowed) {
            opsSummary.append("\n- ").append(op.operationId())
                    .append(" (").append(op.title()).append("): ").append(op.description());
        }

        Map<String, Object> props = new LinkedHashMap<>();
        props.put("operationId", Map.of(
                "type", "string",
                "description", "Mã operationId muốn xem chi tiết schema các trường bắt buộc/tùy chọn (bỏ trống để xem toàn bộ danh sách API được phép)."
        ));

        return new ToolSpec(
                TOOL_NAME,
                "CHẾ ĐỘ PLAN (CHỈ ĐỌC): Tra cứu danh sách nghiệp vụ tạo/sửa/hủy đơn được phép theo quyền hiện tại và đọc schema trường dữ liệu gốc từ Backend trước khi hỏi thông tin hoặc giải thích cho người dùng."
                        + (opsSummary.isEmpty() ? "" : "\nCác nghiệp vụ khả dụng:" + opsSummary),
                Map.of("type", "object", "properties", props)
        );
    }

    @Override
    public String execute(ToolExecutionContext context, Map<String, Object> arguments) {
        User user = context.getCurrentUser();
        String opId = arguments != null && arguments.get("operationId") != null
                ? String.valueOf(arguments.get("operationId")).trim() : "";

        if (!opId.isEmpty()) {
            Optional<ApiCatalogRegistry.ApiOperationSpec> specOpt = apiCatalogRegistry.findById(opId);
            if (specOpt.isEmpty()) {
                return "NOT_FOUND: Không tìm thấy nghiệp vụ '" + opId + "' trong danh mục API hỗ trợ.";
            }
            ApiCatalogRegistry.ApiOperationSpec spec = specOpt.get();
            if (!apiCatalogRegistry.isAuthorized(spec, user, dataScopeService)) {
                String msg = "Bạn không có quyền thực hiện nghiệp vụ " + spec.title() + ".";
                context.markPermissionDenied(msg);
                return "PERMISSION_DENIED: " + msg;
            }
            return renderDetailedSchema(spec);
        }

        List<ApiCatalogRegistry.ApiOperationSpec> allowed =
                apiCatalogRegistry.getAuthorizedOperations(user, dataScopeService);
        if (allowed.isEmpty()) {
            return "Hiện tại không có nghiệp vụ API tạo/sửa/hủy nào khả dụng trong phạm vi quyền của bạn.";
        }
        StringBuilder sb = new StringBuilder("DANH MỤC NGHIỆP VỤ API ĐƯỢC PHÉP (đã lọc theo quyền RBAC):\n");
        for (ApiCatalogRegistry.ApiOperationSpec op : allowed) {
            sb.append("- ").append(op.operationId())
                    .append(" | ").append(op.title())
                    .append(" | ").append(op.httpMethod()).append(" ").append(op.pathTemplate())
                    .append(" — ").append(op.description()).append("\n");
        }
        return sb.toString().trim();
    }

    private String renderDetailedSchema(ApiCatalogRegistry.ApiOperationSpec spec) {
        StringBuilder sb = new StringBuilder();
        sb.append("OPERATION: ").append(spec.operationId()).append(" (").append(spec.title()).append(")\n");
        sb.append("ENDPOINT: ").append(spec.httpMethod()).append(" ").append(spec.pathTemplate()).append("\n");
        sb.append("DESCRIPTION: ").append(spec.description()).append("\n");
        if (!spec.pathParams().isEmpty()) {
            sb.append("PATH_PARAMS:\n");
            for (var p : spec.pathParams()) {
                sb.append("  - ").append(p.name()).append(" (").append(p.type()).append(", ")
                        .append(p.required() ? "BẮT BUỘC" : "tùy chọn").append("): ").append(p.description()).append("\n");
            }
        }
        if (!spec.bodyFields().isEmpty()) {
            sb.append("PAYLOAD_FIELDS:\n");
            for (var f : spec.bodyFields()) {
                sb.append("  - ").append(f.name()).append(" (").append(f.type()).append(", ")
                        .append(f.required() ? "BẮT BUỘC" : "tùy chọn").append("): ").append(f.description()).append("\n");
            }
        }
        return sb.toString().trim();
    }
}

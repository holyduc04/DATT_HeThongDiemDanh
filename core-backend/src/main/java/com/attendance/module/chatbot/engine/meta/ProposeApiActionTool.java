package com.attendance.module.chatbot.engine.meta;

import com.attendance.module.auth.model.User;
import com.attendance.module.auth.service.DataScopeService;
import com.attendance.module.chatbot.dto.ChatResponse;
import com.attendance.module.chatbot.engine.action.ActionEvaluationResult;
import com.attendance.module.chatbot.engine.tool.ChatbotTool;
import com.attendance.module.chatbot.engine.tool.ToolExecutionContext;
import com.attendance.module.chatbot.engine.validation.ActionValidationContext;
import com.attendance.module.chatbot.engine.validation.ActionValidator;
import com.attendance.module.chatbot.engine.validation.ValidationResult;
import com.attendance.module.chatbot.service.client.ToolSpec;
import com.attendance.module.chatbot.service.contract.ActionStateEnvelope;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.*;

/**
 * Meta-Tool #2 (Execute Gate): 1 công cụ duy nhất đề xuất thực thi bất kỳ REST Endpoint nào
 * được gắn {@link ChatbotCapable}. Tự động kiểm tra quyền RBAC, kiểm tra trường bắt buộc theo DTO gốc,
 * lưu bản nháp server-side ({@link PendingApiDraftStore}) và trả thẻ ActionDraft cho người dùng bấm xác nhận.
 */
@Component
@RequiredArgsConstructor
public class ProposeApiActionTool implements ChatbotTool {

    public static final String TOOL_NAME = "propose_api_action";
    public static final String META_ACTION_TYPE = "META_API_ACTION";

    private final ApiCatalogRegistry apiCatalogRegistry;
    private final PendingApiDraftStore draftStore;

    @Autowired(required = false)
    private DataScopeService dataScopeService;

    @Autowired(required = false)
    private ActionValidator actionValidator;

    @Override
    public String getName() {
        return TOOL_NAME;
    }

    @Override
    public ToolSpec specForUser(User currentUser) {
        List<ApiCatalogRegistry.ApiOperationSpec> allowed =
                apiCatalogRegistry.getAuthorizedOperations(currentUser, dataScopeService);
        List<String> opIds = allowed.stream().map(ApiCatalogRegistry.ApiOperationSpec::operationId).toList();

        Map<String, Object> opProp = new LinkedHashMap<>();
        opProp.put("type", "string");
        if (!opIds.isEmpty()) {
            opProp.put("enum", opIds);
        }
        opProp.put("description", "Mã operationId lấy từ inspect_api_catalog.");

        Map<String, Object> props = new LinkedHashMap<>();
        props.put("operationId", opProp);
        props.put("pathParams", Map.of(
                "type", "object",
                "description", "Các tham số trên đường dẫn (vd: {\"id\": 123} cho /api/v1/leaves/{id}/cancel)."
        ));
        props.put("payload", Map.of(
                "type", "object",
                "description", "Dữ liệu gửi lên API khớp chính xác schema của inspect_api_catalog. CẤM tự bịa 'reason' nếu người dùng chưa cung cấp."
        ));
        props.put("displayFields", Map.of(
                "type", "array",
                "items", Map.of(
                        "type", "object",
                        "properties", Map.of(
                                "label", Map.of("type", "string"),
                                "value", Map.of("type", "string")
                        )
                ),
                "description", "Danh sách nhãn tiếng Việt (label, value) tóm tắt rõ ràng nội dung hiển thị trên thẻ xác nhận."
        ));
        props.put("summaryNote", Map.of(
                "type", "string",
                "description", "Ghi chú ngắn gọn về điều kiện/ảnh hưởng (vd: quỹ phép, vượt quỹ không lương, người duyệt)."
        ));

        return new ToolSpec(
                TOOL_NAME,
                "CHẾ ĐỘ EXECUTE (TẠO THẺ XÁC NHẬN): CHỈ GỌI khi người dùng ĐÃ đồng ý tạo/hủy/cập nhật sau khi được giải thích điều kiện VÀ đã cung cấp đủ thông tin thật (kể cả lý do). Không gọi khi người dùng mới hỏi thăm dò hoặc thiếu lý do.",
                Map.of(
                        "type", "object",
                        "properties", props,
                        "required", List.of("operationId", "payload")
                )
        );
    }

    @Override
    @SuppressWarnings("unchecked")
    public String execute(ToolExecutionContext context, Map<String, Object> arguments) {
        User currentUser = context.getCurrentUser();
        if (currentUser == null || currentUser.getId() == null) {
            return "UNAUTHENTICATED: Không xác định được người dùng hiện tại.";
        }
        Map<String, Object> args = arguments != null ? arguments : Collections.emptyMap();
        String opId = args.get("operationId") != null ? String.valueOf(args.get("operationId")).trim() : "";

        Optional<ApiCatalogRegistry.ApiOperationSpec> specOpt = apiCatalogRegistry.findById(opId);
        if (specOpt.isEmpty()) {
            return "UNSUPPORTED_OPERATION: Nghiệp vụ '" + opId + "' không nằm trong danh sách API hỗ trợ.";
        }
        ApiCatalogRegistry.ApiOperationSpec spec = specOpt.get();
        if (!apiCatalogRegistry.isAuthorized(spec, currentUser, dataScopeService)) {
            String msg = "Bạn không có quyền thực hiện nghiệp vụ " + spec.title() + ".";
            context.markPermissionDenied(msg);
            return "PERMISSION_DENIED: " + msg;
        }

        Map<String, Object> pathParams = args.get("pathParams") instanceof Map<?, ?> m
                ? new LinkedHashMap<>((Map<String, Object>) m)
                : new LinkedHashMap<>();
        Map<String, Object> payload = args.get("payload") instanceof Map<?, ?> m
                ? new LinkedHashMap<>((Map<String, Object>) m)
                : new LinkedHashMap<>();

        // Tự động điền userId hiện tại nếu endpoint yêu cầu userId và chưa có
        boolean hasUserIdField = spec.bodyFields().stream().anyMatch(f -> "userId".equals(f.name()));
        if (hasUserIdField && !payload.containsKey("userId")) {
            payload.put("userId", currentUser.getId());
        }

        // Kiểm tra pathParams bắt buộc
        List<String> missing = new ArrayList<>();
        String resolvedPath = spec.pathTemplate();
        for (var pp : spec.pathParams()) {
            Object val = pathParams.get(pp.name());
            if (val == null || String.valueOf(val).isBlank()) {
                missing.add(pp.name());
            } else {
                String safeVal = String.valueOf(val).trim();
                if (safeVal.contains("/") || safeVal.contains("..")) {
                    return "INVALID_PATH_PARAM: Giá trị tham số đường dẫn không hợp lệ.";
                }
                resolvedPath = resolvedPath.replace("{" + pp.name() + "}", safeVal);
            }
        }

        // Kiểm tra bodyFields bắt buộc từ DTO/@RequestParam gốc
        for (var bf : spec.bodyFields()) {
            if (!bf.required()) {
                continue;
            }
            Object val = payload.get(bf.name());
            if (val == null || String.valueOf(val).isBlank()) {
                missing.add(bf.name());
            }
        }

        if (!missing.isEmpty()) {
            return "MISSING_REQUIRED_FIELDS: Chưa thể lập thẻ xác nhận vì còn thiếu trường bắt buộc: "
                    + String.join(", ", missing) + ". Hãy hỏi người dùng bổ sung đúng các thông tin này.";
        }

        if (actionValidator != null) {
            LocalDate today = context.getToday() != null ? context.getToday() : LocalDate.now();
            ActionValidationContext validationCtx = new ActionValidationContext(
                    currentUser, spec.operationId(), pathParams, payload, today);
            ValidationResult checkResult = actionValidator.validate(validationCtx);
            if (checkResult != null && !checkResult.allowed()) {
                return "ACTION_BLOCKED: " + checkResult.reason();
            }
        }

        PendingApiDraftStore.PendingApiDraft saved = draftStore.save(
                currentUser.getId(),
                spec.operationId(),
                spec.title(),
                spec.httpMethod(),
                resolvedPath,
                spec.multipart(),
                payload
        );

        List<ActionEvaluationResult.DisplayField> displayFields = parseDisplayFields(args.get("displayFields"), payload);
        String summaryNote = args.get("summaryNote") != null ? String.valueOf(args.get("summaryNote")).trim() : null;

        Map<String, Object> draftPayload = new LinkedHashMap<>();
        draftPayload.put("draftId", saved.draftId());
        draftPayload.put("operationId", spec.operationId());

        ChatResponse.ActionDraft draft = ChatResponse.ActionDraft.builder()
                .actionType(META_ACTION_TYPE)
                .title(spec.title())
                .status("READY_TO_SUBMIT")
                .payload(draftPayload)
                .actionUrl("/api/v1/chatbot/actions/execute")
                .confirmButtonText("Xác nhận gửi")
                .cancelButtonText("Hủy bỏ")
                .note(summaryNote)
                .displayFields(displayFields)
                .build();

        ActionStateEnvelope env = new ActionStateEnvelope(
                META_ACTION_TYPE,
                spec.title(),
                "READY_TO_SUBMIT",
                draft,
                List.of(),
                List.of(),
                "Đã chuẩn bị thẻ xác nhận cho " + spec.title() + "."
        );
        context.setActionEnvelope(env);
        return "DRAFT_READY: Đã tạo thẻ xác nhận '" + spec.title() + "' (draftId=" + saved.draftId()
                + "). Hãy tóm tắt ngắn gọn và mời người dùng kiểm tra thẻ bên dưới rồi bấm xác nhận.";
    }

    private List<ActionEvaluationResult.DisplayField> parseDisplayFields(Object raw, Map<String, Object> fallbackPayload) {
        List<ActionEvaluationResult.DisplayField> out = new ArrayList<>();
        if (raw instanceof List<?> list) {
            for (Object item : list) {
                if (item instanceof Map<?, ?> map) {
                    Object label = map.get("label");
                    Object value = map.get("value");
                    if (label != null && value != null && !String.valueOf(value).isBlank()) {
                        out.add(new ActionEvaluationResult.DisplayField(String.valueOf(label), String.valueOf(value)));
                    }
                }
            }
        }
        if (out.isEmpty()) {
            fallbackPayload.forEach((k, v) -> {
                if (v != null && !"userId".equals(k) && !String.valueOf(v).isBlank()) {
                    out.add(new ActionEvaluationResult.DisplayField(k, String.valueOf(v)));
                }
            });
        }
        return out;
    }
}

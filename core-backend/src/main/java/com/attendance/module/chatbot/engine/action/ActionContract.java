package com.attendance.module.chatbot.engine.action;

import com.attendance.module.auth.model.User;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Bản giao kèo chuẩn tắc tự mô tả (Self-Describing Contract) cho từng loại hành động.
 * Định nghĩa mô tả nghiệp vụ, Schema các Slot bắt buộc/tùy chọn, quy tắc làm giàu tham số
 * và cơ chế thẩm định điều kiện tiên quyết đa hình từ CSDL.
 */
public interface ActionContract {

    default ActionType getActionType() {
        return null;
    }

    /**
     * Mã định danh duy nhất của tác vụ (thoát phụ thuộc enum ActionType cho các Adapter mở rộng mới).
     */
    default String getActionCode() {
        return getActionType() != null ? getActionType().name() : getClass().getSimpleName();
    }

    /**
     * Quyền tối thiểu để nhìn thấy và kích hoạt tác vụ này (null nếu mọi nhân viên đều được dùng).
     */
    default String getRequiredPermission() {
        return null;
    }

    /**
     * Các cụm từ / mẫu câu kích hoạt tự nhiên (tùy chọn).
     */
    default List<String> getSemanticTriggers() {
        return List.of();
    }

    /**
     * Chuỗi 0..N vai trò/bên cần đồng thuận trước khi chốt tác vụ (mô hình đa chiều tổng quát).
     */
    default List<String> resolveRequiredParticipantRoles(User actor, Map<String, Object> payload) {
        return List.of();
    }

    String getTitle();

    /**
     * Mô tả ngữ nghĩa nghiệp vụ để NLU phân biệt chính xác ý định người dùng.
     */
    default String getDescription() {
        return getTitle();
    }

    List<String> getRequiredSlots();

    default List<String> getOptionalSlots() {
        return List.of();
    }

    /**
     * Khai báo danh mục Slot kèm nhãn tiếng Việt, kiểu dữ liệu và gợi ý trích xuất cho LLM.
     */
    default List<SlotDefinition> getSlotDefinitions() {
        List<SlotDefinition> defs = new ArrayList<>();
        for (String req : getRequiredSlots()) {
            defs.add(SlotDefinition.required(req, req, SlotDefinition.SlotDataType.TEXT, req));
        }
        for (String opt : getOptionalSlots()) {
            defs.add(SlotDefinition.optional(opt, opt, SlotDefinition.SlotDataType.TEXT, opt));
        }
        return defs;
    }

    /**
     * Kiểm tra tổng quát danh sách các Slot bắt buộc còn thiếu theo Schema.
     */
    default List<SlotDefinition> getMissingRequiredSlots(Map<String, Object> payload) {
        List<SlotDefinition> missing = new ArrayList<>();
        for (SlotDefinition slot : getSlotDefinitions()) {
            if (!slot.required()) {
                continue;
            }
            Object val = payload != null ? payload.get(slot.key()) : null;
            if (val == null || (val instanceof String s && s.isBlank())) {
                missing.add(slot);
            }
        }
        return missing;
    }

    /**
     * Trả về true nếu kết quả thẩm định có tác động/cảnh báo đặc biệt cần giải thích
     * và chờ người dùng đồng ý ở chế độ PLAN trước khi sinh thẻ ActionDraft.
     */
    default boolean requiresPlanApproval(ActionEvaluationResult eval) {
        return false;
    }

    /**
     * Kiểm tra xem các Slot bắt buộc đã được điền đủ chưa.
     */
    default boolean isComplete(Map<String, Object> payload) {
        return getMissingRequiredSlots(payload).isEmpty();
    }

    /**
     * Bổ sung tham số mặc định từ hồ sơ người dùng (ví dụ: thông tin quản lý duyệt).
     */
    default Map<String, Object> enrichDefaults(User user, Map<String, Object> payload) {
        Map<String, Object> enriched = payload != null ? new LinkedHashMap<>(payload) : new LinkedHashMap<>();
        if (user != null) {
            if (user.getDepartmentEntity() != null && user.getDepartmentEntity().getManager() != null) {
                enriched.putIfAbsent("managerName", user.getDepartmentEntity().getManager().getFullName());
                enriched.putIfAbsent("managerEmail", user.getDepartmentEntity().getManager().getEmail());
                enriched.putIfAbsent("managerDepartment", user.getDepartmentEntity().getDepartmentName());
            } else if (user.getBranch() != null && user.getBranch().getManager() != null) {
                enriched.putIfAbsent("managerName", user.getBranch().getManager().getFullName());
                enriched.putIfAbsent("managerEmail", user.getBranch().getManager().getEmail());
                enriched.putIfAbsent("managerDepartment", user.getBranch().getBranchName());
            }
        }
        return enriched;
    }

    /**
     * Thẩm định điều kiện tiên quyết trên CSDL thực tế trước khi trình bày dự thảo.
     */
    default ActionEvaluationResult evaluatePrerequisites(User user, Map<String, Object> slots) {
        Map<String, Object> enriched = enrichDefaults(user, slots);
        List<ActionEvaluationResult.DisplayField> fields = buildDefaultDisplayFields(enriched);
        return ActionEvaluationResult.ready(
                getTitle(),
                "Dự thảo " + getTitle().toLowerCase() + " đã sẵn sàng gửi phê duyệt.",
                enriched,
                fields
        );
    }

    default String getActionUrl(Map<String, Object> slots) {
        return "/chatbot/actions";
    }

    default String getConfirmButtonText() {
        return "Xác nhận gửi duyệt";
    }

    default List<ActionEvaluationResult.DisplayField> buildDefaultDisplayFields(Map<String, Object> slots) {
        List<ActionEvaluationResult.DisplayField> fields = new ArrayList<>();
        if (slots == null) return fields;
        for (SlotDefinition def : getSlotDefinitions()) {
            Object val = slots.get(def.key());
            if (val != null && !(val instanceof String s && s.isBlank())) {
                fields.add(new ActionEvaluationResult.DisplayField(def.label(), String.valueOf(val)));
            }
        }
        Object managerName = slots.get("managerName");
        if (managerName != null && !String.valueOf(managerName).isBlank()) {
            fields.add(new ActionEvaluationResult.DisplayField("Người tiếp nhận duyệt", String.valueOf(managerName)));
        }
        return fields;
    }
}

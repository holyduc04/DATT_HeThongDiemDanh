package com.attendance.module.chatbot.engine.action.contract;

import com.attendance.enums.ErrorCode;
import com.attendance.exception.AppException;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.chatbot.engine.action.ActionContract;
import com.attendance.module.chatbot.engine.action.ActionEvaluationResult;
import com.attendance.module.chatbot.engine.action.ActionExecutionPort;
import com.attendance.module.chatbot.engine.action.ActionType;
import com.attendance.module.chatbot.engine.action.SlotDefinition;
import com.attendance.module.chatbot.model.ChatbotHandoff;
import com.attendance.module.chatbot.service.ChatbotHandoffService;
import lombok.NoArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.*;

/**
 * Bộ định tuyến 1 cửa (Data-Driven) xử lý mọi yêu cầu cập nhật thông tin & điều phối hỗ trợ nghiệp vụ:
 * 1. Check quyền thực tế của NGƯỜI HỎI trên đối tượng đích qua {@code RbacService + DataScopeService}.
 * 2. Có quyền + cho phép qua chat -> sinh thẻ xác nhận cập nhật trực tiếp ({@code DIRECT_UPDATE}).
 * 3. Có quyền + chỉ thao tác trên UI -> hướng dẫn thẳng tới màn hình quản trị tương ứng (không đẩy đi nhờ người khác).
 * 4. Không có quyền -> tự động định tuyến chuyển yêu cầu hỗ trợ ({@code SUPPORT_HANDOFF}) tới đúng người phụ trách.
 */
@Component
@NoArgsConstructor
public class ProfileAndSupportRouterContract extends AbstractChatbotActionContract {

    @Autowired(required = false)
    private ChatbotHandoffService handoffService;

    @Override
    public ActionType getActionType() {
        return ActionType.MANAGE_PROFILE_OR_SUPPORT;
    }

    @Override
    public String getTitle() {
        return "Cập nhật thông tin & Hỗ trợ nghiệp vụ";
    }

    @Override
    public String getDescription() {
        return "Xử lý cập nhật thông tin hồ sơ (của bản thân hoặc nhân sự khác nếu có quyền), điều hướng màn hình quản trị hoặc chuyển yêu cầu hỗ trợ tới đúng người có thẩm quyền.";
    }

    @Override
    public String getRequiredPermission() {
        return "user:read_own";
    }

    @Override
    public List<String> getRequiredSlots() {
        return List.of("targetField");
    }

    @Override
    public List<String> getOptionalSlots() {
        return List.of("proposedValue", "targetUserName", "summary", "preferredAssigneeName");
    }

    @Override
    public List<SlotDefinition> getSlotDefinitions() {
        return List.of(
                SlotDefinition.required("targetField", "Hạng mục thông tin / nghiệp vụ", SlotDefinition.SlotDataType.TEXT,
                        "Tên trường hoặc hạng mục cụ thể (vd: phoneNumber/SĐT, personalEmail/Email cá nhân, fullName/Họ tên, citizenId/CCCD, dateOfBirth/Ngày sinh, gender/Giới tính, department/Phòng ban, branch/Chi nhánh, jobTitle/Chức danh, faceId/Khuôn mặt, salary/Lương, role/Vai trò, schedule/Phân ca, policy/Quy chế, systemConfig/Cấu hình)")
                        .withAliases("field", "category", "mucCanSua"),
                SlotDefinition.optional("proposedValue", "Giá trị mới đề nghị", SlotDefinition.SlotDataType.TEXT,
                        "Giá trị mới muốn cập nhật (nếu người dùng đã nêu rõ)")
                        .withAliases("newValue", "value", "giaTriMoi", "phoneNumber", "personalEmail"),
                SlotDefinition.optional("targetUserName", "Nhân sự cần cập nhật", SlotDefinition.SlotDataType.TEXT,
                        "Họ tên hoặc email nhân sự cần cập nhật hồ sơ (để trống nếu là của chính người đang trò chuyện)")
                        .withAliases("employeeName", "userName", "nhanVien"),
                SlotDefinition.optional("summary", "Nội dung / Lý do", SlotDefinition.SlotDataType.TEXT,
                        "Mô tả ngắn gọn vấn đề cần hỗ trợ hoặc lý do điều chỉnh")
                        .withAliases("reason", "description", "noiDung"),
                SlotDefinition.optional("preferredAssigneeName", "Người phụ trách muốn gửi tới", SlotDefinition.SlotDataType.TEXT,
                        "Tên người phụ trách cụ thể nếu nhân viên muốn chuyển yêu cầu hỗ trợ cho người đó (KHÔNG điền tên nhân sự cần sửa vào đây)")
                        .withAliases("assigneeName", "nguoiHoTro")
        );
    }

    @Override
    protected ActionEvaluationResult evaluateBusinessRules(User freshActor, Map<String, Object> enriched) {
        if (handoffService == null) {
            return ActionEvaluationResult.rejected("Bộ điều phối cập nhật & hỗ trợ hiện chưa sẵn sàng.");
        }

        String rawField = trimStr(enriched.get("targetField"));
        String proposedValue = trimStr(enriched.get("proposedValue"));
        String targetUserName = trimStr(enriched.get("targetUserName"));
        String summary = trimStr(enriched.get("summary"));
        String preferredAssignee = trimStr(enriched.get("preferredAssigneeName"));

        if (rawField.isEmpty() || handoffService.isAmbiguousField(rawField)) {
            return ActionEvaluationResult.rejected(
                    "Vui lòng cho biết cụ thể thông tin hoặc hạng mục nào cần cập nhật (ví dụ: Số điện thoại, Email cá nhân, Họ tên, Số CCCD, Ngày sinh, Giới tính, Phòng ban, Chi nhánh, Chức danh, Lương, Vai trò hoặc Ảnh khuôn mặt) và giá trị mới (nếu có).");
        }

        ChatbotHandoffService.TargetUserResolution targetRes = handoffService.resolveTargetUser(freshActor, targetUserName);
        if (targetRes.targetUser() == null) {
            return ActionEvaluationResult.rejected(targetRes.errorMessage());
        }
        User targetUser = targetRes.targetUser();
        boolean isSelf = freshActor.getId().equals(targetUser.getId());

        ChatbotHandoffService.FieldSpec spec = handoffService.classifyField(rawField);
        boolean actorHasPermission = handoffService.canActorOperateOnTarget(freshActor, targetUser, spec);

        // NHÁNH 1 & 2: NGƯỜI HỎI CÓ THẨM QUYỀN TRÊN ĐỐI TƯỢNG ĐÍCH
        if (actorHasPermission) {
            // Nhánh 2: Có quyền nhưng hạng mục thuộc UI_ONLY -> hướng dẫn thẳng màn hình quản trị
            if (!spec.autoUpdatable()) {
                String targetSuffix = isSelf ? "" : " cho " + targetUser.getFullName();
                return ActionEvaluationResult.rejected(
                        "Bạn có thẩm quyền thực hiện mục " + spec.fieldLabel() + targetSuffix
                                + ". Vì đây là dữ liệu cấu trúc/quản trị, vui lòng thao tác trực tiếp tại màn hình "
                                + spec.uiScreenLabel() + " (" + spec.managementRoute() + ").");
            }

            // Nhánh 1: Có quyền + được phép sửa trực tiếp qua Chatbot
            String currentVal = handoffService.readCurrentValue(targetUser, spec.normalizedField());
            if (proposedValue.isEmpty()) {
                String currentHint = currentVal != null && !currentVal.isBlank() ? " (hiện tại: " + currentVal + ")" : "";
                return ActionEvaluationResult.rejected(
                        "Vui lòng cho biết giá trị mới cho " + spec.fieldLabel()
                                + (isSelf ? "" : " của " + targetUser.getFullName()) + currentHint + ".");
            }

            String normalizedProposed;
            try {
                normalizedProposed = handoffService.validateAndNormalizeFieldValue(
                        spec.normalizedField(), proposedValue, targetUser.getId());
            } catch (AppException ex) {
                return ActionEvaluationResult.rejected(ex.getMessage());
            }
            if (handoffService.isSameAsCurrentValue(targetUser, spec.normalizedField(), normalizedProposed)) {
                return ActionEvaluationResult.rejected(
                        spec.fieldLabel() + (isSelf ? " của bạn" : " của " + targetUser.getFullName())
                                + " hiện đã là \"" + normalizedProposed + "\", không cần cập nhật.");
            }

            enriched.put("executionKind", "DIRECT_UPDATE");
            enriched.put("targetUserId", targetUser.getId());
            enriched.put("targetField", spec.normalizedField());
            enriched.put("proposedValue", normalizedProposed);

            List<ActionEvaluationResult.DisplayField> fields = new ArrayList<>();
            if (!isSelf) {
                fields.add(new ActionEvaluationResult.DisplayField("Nhân sự", targetUser.getFullName()));
            }
            fields.add(new ActionEvaluationResult.DisplayField("Hạng mục", spec.fieldLabel()));
            fields.add(new ActionEvaluationResult.DisplayField(
                    "Thay đổi",
                    (currentVal != null && !currentVal.isBlank() ? currentVal : "Chưa có") + " → " + normalizedProposed));

            String cardTitle = isSelf
                    ? "Cập nhật " + spec.fieldLabel()
                    : "Cập nhật " + spec.fieldLabel() + " cho " + targetUser.getFullName();
            String note = isSelf
                    ? "Kiểm tra lại thông tin thay đổi và bấm xác nhận để cập nhật ngay vào hồ sơ của bạn."
                    : "Kiểm tra lại thông tin thay đổi và bấm xác nhận để cập nhật trực tiếp vào hồ sơ nhân sự.";
            return ActionEvaluationResult.ready(cardTitle, note, enriched, fields);
        }

        // NHÁNH 3: NGƯỜI HỎI KHÔNG CÓ THẨM QUYỀN
        if (!isSelf) {
            return ActionEvaluationResult.rejected(
                    "Bạn không có thẩm quyền cập nhật mục " + spec.fieldLabel() + " cho " + targetUser.getFullName() + ".");
        }

        // Tự báo sai hồ sơ của chính mình -> chuyển yêu cầu hỗ trợ tới đúng người phụ trách
        if (spec.autoUpdatable() && proposedValue.isEmpty()) {
            String currentVal = handoffService.readCurrentValue(freshActor, spec.normalizedField());
            String currentHint = currentVal != null && !currentVal.isBlank() ? " (hiện tại: " + currentVal + ")" : "";
            return ActionEvaluationResult.rejected(
                    "Vui lòng cho biết giá trị đúng của " + spec.fieldLabel() + currentHint + " để tôi chuyển yêu cầu hỗ trợ rõ ràng tới người phụ trách.");
        }

        String normalizedProposed = proposedValue;
        if (!proposedValue.isEmpty() && spec.autoUpdatable()) {
            try {
                normalizedProposed = handoffService.validateAndNormalizeFieldValue(
                        spec.normalizedField(), proposedValue, freshActor.getId());
            } catch (AppException ex) {
                return ActionEvaluationResult.rejected(ex.getMessage());
            }
            if (handoffService.isSameAsCurrentValue(freshActor, spec.normalizedField(), normalizedProposed)) {
                return ActionEvaluationResult.rejected(
                        spec.fieldLabel() + " trên hệ thống hiện đã là \"" + normalizedProposed + "\", bạn không cần gửi yêu cầu chỉnh sửa.");
            }
        }

        ChatbotHandoffService.AssigneeResolution resolution =
                handoffService.resolveEligibleAssignees(freshActor, spec, preferredAssignee);
        if (resolution.selectedAssignee() == null) {
            return ActionEvaluationResult.rejected(resolution.rejectionMessage());
        }

        User assignee = resolution.selectedAssignee();
        String currentVal = handoffService.readCurrentValue(freshActor, spec.normalizedField());
        String cleanSummary = !summary.isEmpty()
                ? summary
                : (!normalizedProposed.isEmpty()
                        ? "Đề nghị cập nhật " + spec.fieldLabel() + " thành " + normalizedProposed
                        : "Đề nghị hỗ trợ kiểm tra mục " + spec.fieldLabel());

        enriched.put("executionKind", "SUPPORT_HANDOFF");
        enriched.put("assigneeId", assignee.getId());
        enriched.put("targetField", spec.normalizedField());
        enriched.put("proposedValue", normalizedProposed.isEmpty() ? null : normalizedProposed);
        enriched.put("summary", cleanSummary);

        String assigneeDisplay = assignee.getFullName()
                + (assignee.getJobTitle() != null && !assignee.getJobTitle().isBlank() ? " (" + assignee.getJobTitle() + ")" : "");
        List<ActionEvaluationResult.DisplayField> fields = new ArrayList<>();
        fields.add(new ActionEvaluationResult.DisplayField("Người tiếp nhận", assigneeDisplay));
        fields.add(new ActionEvaluationResult.DisplayField("Hạng mục", spec.fieldLabel()));
        if (currentVal != null && !currentVal.isBlank()) {
            fields.add(new ActionEvaluationResult.DisplayField("Hiện tại", currentVal));
        }
        if (!normalizedProposed.isEmpty()) {
            fields.add(new ActionEvaluationResult.DisplayField("Đề nghị sửa thành", normalizedProposed));
        }
        fields.add(new ActionEvaluationResult.DisplayField("Nội dung", cleanSummary));

        String note = "Yêu cầu hỗ trợ sẽ được chuyển tới " + assigneeDisplay + " (lưu trong hệ thống kể cả khi họ đang ngoại tuyến).";
        return ActionEvaluationResult.ready("Chuyển yêu cầu hỗ trợ tới người phụ trách", note, enriched, fields);
    }

    @Override
    protected Long executeBusinessAction(User freshActor, Map<String, Object> payload) {
        if (handoffService == null) {
            throw new IllegalStateException("Dịch vụ cập nhật & hỗ trợ chưa sẵn sàng.");
        }

        String executionKind = trimStr(payload.get("executionKind"));
        String targetField = trimStr(payload.get("targetField"));
        String proposedValue = trimStr(payload.get("proposedValue"));

        if ("DIRECT_UPDATE".equalsIgnoreCase(executionKind)) {
            Object rawTargetId = payload.get("targetUserId");
            Long targetUserId = rawTargetId != null ? Long.parseLong(String.valueOf(rawTargetId)) : freshActor.getId();
            User saved = handoffService.applyDirectFieldUpdate(freshActor, targetUserId, targetField, proposedValue);
            return saved.getId();
        }

        Object rawAssigneeId = payload.get("assigneeId");
        if (rawAssigneeId == null) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Thiếu thông tin người tiếp nhận hỗ trợ.");
        }
        Long assigneeId = Long.parseLong(String.valueOf(rawAssigneeId));
        String summary = trimStr(payload.get("summary"));
        ChatbotHandoff created = handoffService.createHandoff(
                freshActor,
                assigneeId,
                targetField,
                proposedValue.isEmpty() ? null : proposedValue,
                summary
        );
        return created.getId();
    }
}

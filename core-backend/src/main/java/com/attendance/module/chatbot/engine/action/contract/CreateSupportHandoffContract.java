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

@Component
@NoArgsConstructor
public class CreateSupportHandoffContract implements ActionContract, ActionExecutionPort {

    @Autowired(required = false)
    private ChatbotHandoffService handoffService;

    @Autowired(required = false)
    private UserRepository userRepository;

    @Override
    public ActionType getActionType() {
        return ActionType.CREATE_SUPPORT_HANDOFF;
    }

    @Override
    public String getTitle() {
        return "Chuyển yêu cầu hỗ trợ tới người phụ trách";
    }

    @Override
    public String getDescription() {
        return "Chuyển yêu cầu đính chính / hỗ trợ các thông tin không thể tự sửa (CCCD, họ tên, ngày sinh, giới tính, phòng ban, chi nhánh, chức danh, lương, vai trò, Face ID...) tới đúng nhân sự có thẩm quyền.";
    }

    @Override
    public String getRequiredPermission() {
        return "user:read_own";
    }

    @Override
    public List<String> getRequiredSlots() {
        return List.of("targetField", "summary");
    }

    @Override
    public List<String> getOptionalSlots() {
        return List.of("proposedValue", "preferredAssigneeName");
    }

    @Override
    public List<SlotDefinition> getSlotDefinitions() {
        return List.of(
                SlotDefinition.required("targetField", "Hạng mục cần hỗ trợ", SlotDefinition.SlotDataType.TEXT,
                        "Tên trường hoặc mục bị sai cần hỗ trợ (vd: citizenId/CCCD, fullName/Họ tên, dateOfBirth/Ngày sinh, gender/Giới tính, department/Phòng ban, branch/Chi nhánh, jobTitle/Chức danh, salary/Lương, role/Quyền, faceId/Khuôn mặt)")
                        .withAliases("field", "category", "mucCanSua"),
                SlotDefinition.required("summary", "Nội dung cần hỗ trợ", SlotDefinition.SlotDataType.TEXT,
                        "Mô tả ngắn gọn, rõ ràng vấn đề cần hỗ trợ hoặc lý do đính chính")
                        .withAliases("reason", "description", "noiDung"),
                SlotDefinition.optional("proposedValue", "Giá trị đề nghị mới", SlotDefinition.SlotDataType.TEXT,
                        "Giá trị đúng muốn đề nghị cập nhật (nếu có)")
                        .withAliases("newValue", "value", "giaTriMoi"),
                SlotDefinition.optional("preferredAssigneeName", "Người phụ trách muốn gửi tới", SlotDefinition.SlotDataType.TEXT,
                        "Tên người hỗ trợ cụ thể mà nhân viên đề cập (hệ thống sẽ kiểm tra người đó có thẩm quyền hay không)")
                        .withAliases("assigneeName", "nguoiHoTro", "targetUserName")
        );
    }

    @Override
    public ActionEvaluationResult evaluatePrerequisites(User user, Map<String, Object> slots) {
        if (user == null || user.getId() == null) {
            return ActionEvaluationResult.rejected("Không xác định được tài khoản đang đăng nhập.");
        }
        if (handoffService == null) {
            return ActionEvaluationResult.rejected("Dịch vụ chuyển tiếp hỗ trợ hiện chưa sẵn sàng.");
        }

        Map<String, Object> enriched = enrichDefaults(user, slots);
        String rawField = trimStr(enriched.get("targetField"));
        String summary = trimStr(enriched.get("summary"));
        String proposedValue = trimStr(enriched.get("proposedValue"));
        String preferredName = trimStr(enriched.get("preferredAssigneeName"));

        if (rawField.isEmpty() || handoffService.isAmbiguousField(rawField)) {
            return ActionEvaluationResult.rejected(
                    "Vui lòng cho biết cụ thể thông tin nào đang bị sai (ví dụ: Số điện thoại, Email cá nhân, Họ và tên, Số CCCD, Ngày sinh, Giới tính, Phòng ban, Chi nhánh, Chức danh, Lương, Vai trò hoặc Ảnh khuôn mặt) và giá trị đúng cần điều chỉnh (nếu có).");
        }

        User freshRequester = userRepository != null ? userRepository.findById(user.getId()).orElse(user) : user;
        ChatbotHandoffService.FieldSpec spec = handoffService.classifyField(rawField);

        // Nếu là SĐT / Email cá nhân mà không chỉ định đích danh người hỗ trợ -> hướng dẫn tự cập nhật trực tiếp
        if (handoffService.isSelfServiceContactField(spec.normalizedField()) && preferredName.isEmpty()) {
            return ActionEvaluationResult.rejected(
                    spec.fieldLabel() + " là thông tin liên hệ cá nhân mà bạn có thể tự cập nhật trực tiếp ngay tại đây (không cần chuyển cho bộ phận Nhân sự). Vui lòng cho tôi biết "
                            + spec.fieldLabel().toLowerCase() + " mới để tôi cập nhật giúp bạn.");
        }

        // Trường hồ sơ định danh có thể cập nhật tự động (CCCD, họ tên, ngày sinh, giới tính) -> bắt buộc có giá trị đề nghị cụ thể
        if (spec.autoUpdatable() && proposedValue.isEmpty()) {
            String currentVal = handoffService.readCurrentValue(freshRequester, spec.normalizedField());
            String currentHint = currentVal != null && !currentVal.isBlank() ? " (hiện tại trên hệ thống đang là: " + currentVal + ")" : "";
            return ActionEvaluationResult.rejected(
                    "Vui lòng cho biết giá trị đúng của " + spec.fieldLabel() + currentHint + " để tôi gửi yêu cầu đính chính rõ ràng tới người phụ trách.");
        }

        if (summary.isEmpty()) {
            summary = proposedValue.isEmpty()
                    ? "Đề nghị hỗ trợ kiểm tra lại mục " + spec.fieldLabel()
                    : "Đề nghị cập nhật " + spec.fieldLabel() + " thành " + proposedValue;
        }

        // Validate & chuẩn hóa ngay trước khi sinh thẻ xác nhận (bắt lỗi tức thì trên khung chat)
        String normalizedProposed = proposedValue;
        if (!proposedValue.isEmpty() && spec.autoUpdatable()) {
            try {
                normalizedProposed = handoffService.validateAndNormalizeFieldValue(
                        spec.normalizedField(), proposedValue, freshRequester.getId());
            } catch (AppException ex) {
                return ActionEvaluationResult.rejected(ex.getMessage());
            }
            if (handoffService.isSameAsCurrentValue(freshRequester, spec.normalizedField(), normalizedProposed)) {
                return ActionEvaluationResult.rejected(
                        "Thông tin " + spec.fieldLabel() + " trên hệ thống hiện đã là \"" + normalizedProposed + "\", bạn không cần gửi yêu cầu chỉnh sửa.");
            }
        }

        ChatbotHandoffService.AssigneeResolution resolution = handoffService.resolveEligibleAssignees(freshRequester, spec, preferredName);

        if (resolution.selectedAssignee() == null) {
            return ActionEvaluationResult.rejected(resolution.rejectionMessage());
        }

        User assignee = resolution.selectedAssignee();
        String currentVal = handoffService.readCurrentValue(freshRequester, spec.normalizedField());

        enriched.put("assigneeId", assignee.getId());
        enriched.put("targetField", spec.normalizedField());
        enriched.put("proposedValue", normalizedProposed.isEmpty() ? null : normalizedProposed);
        enriched.put("summary", summary);

        List<ActionEvaluationResult.DisplayField> fields = new ArrayList<>();
        String assigneeDisplay = assignee.getFullName()
                + (assignee.getJobTitle() != null && !assignee.getJobTitle().isBlank() ? " (" + assignee.getJobTitle() + ")" : "");
        fields.add(new ActionEvaluationResult.DisplayField("Người tiếp nhận", assigneeDisplay));
        fields.add(new ActionEvaluationResult.DisplayField("Hạng mục", spec.fieldLabel()));
        if (currentVal != null && !currentVal.isBlank()) {
            fields.add(new ActionEvaluationResult.DisplayField("Hiện tại", currentVal));
        }
        if (!normalizedProposed.isEmpty()) {
            fields.add(new ActionEvaluationResult.DisplayField("Đề nghị sửa thành", normalizedProposed));
        }
        fields.add(new ActionEvaluationResult.DisplayField("Nội dung", summary));

        String modeHint = spec.autoUpdatable() && !normalizedProposed.isEmpty()
                ? "Người phụ trách có thể xác nhận để Trợ lý AI cập nhật trực tiếp hoặc tự cập nhật trên hệ thống."
                : "Hạng mục này thuộc dữ liệu tổ chức/quản trị nên người phụ trách sẽ tiếp nhận và tự cập nhật trên trang quản lý tương ứng.";

        String note = "Yêu cầu hỗ trợ sẽ được chuyển tới **" + assigneeDisplay + "** (lưu trong hệ thống kể cả khi họ đang ngoại tuyến). " + modeHint;
        return ActionEvaluationResult.ready(getTitle(), note, enriched, fields);
    }

    @Override
    public Long execute(User actor, Map<String, Object> payload) {
        if (actor == null || actor.getId() == null) {
            throw new AppException(ErrorCode.UNAUTHENTICATED, "Thiếu thông tin người gửi.");
        }
        if (handoffService == null) {
            throw new IllegalStateException("Dịch vụ chuyển tiếp hỗ trợ chưa sẵn sàng.");
        }
        Object rawAssigneeId = payload != null ? payload.get("assigneeId") : null;
        if (rawAssigneeId == null) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Thiếu thông tin người tiếp nhận hỗ trợ.");
        }
        Long assigneeId = Long.parseLong(String.valueOf(rawAssigneeId));
        String targetField = trimStr(payload.get("targetField"));
        String proposedValue = trimStr(payload.get("proposedValue"));
        String summary = trimStr(payload.get("summary"));

        User freshActor = userRepository != null ? userRepository.findById(actor.getId()).orElse(actor) : actor;
        ChatbotHandoff created = handoffService.createHandoff(
                freshActor,
                assigneeId,
                targetField,
                proposedValue.isEmpty() ? null : proposedValue,
                summary
        );
        return created.getId();
    }

    private String trimStr(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }
}

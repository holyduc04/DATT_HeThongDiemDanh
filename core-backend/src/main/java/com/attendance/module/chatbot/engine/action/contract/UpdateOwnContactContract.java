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
import com.attendance.module.system.service.AuditLogService;
import lombok.NoArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.regex.Pattern;

@Component
@NoArgsConstructor
public class UpdateOwnContactContract implements ActionContract, ActionExecutionPort {

    private static final Pattern PHONE_PATTERN = Pattern.compile("^\\+?[0-9]{9,15}$");
    private static final Pattern EMAIL_PATTERN = Pattern.compile("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$");

    @Autowired(required = false)
    private UserRepository userRepository;

    @Autowired(required = false)
    private AuditLogService auditLogService;

    @Override
    public ActionType getActionType() {
        return ActionType.UPDATE_OWN_CONTACT;
    }

    @Override
    public String getTitle() {
        return "Cập nhật thông tin liên hệ cá nhân";
    }

    @Override
    public String getDescription() {
        return "Tự cập nhật số điện thoại cá nhân và/hoặc email cá nhân của chính nhân viên đang trò chuyện.";
    }

    @Override
    public String getRequiredPermission() {
        return "user:update_contact_own";
    }

    @Override
    public List<String> getRequiredSlots() {
        return List.of();
    }

    @Override
    public List<String> getOptionalSlots() {
        return List.of("phoneNumber", "personalEmail");
    }

    @Override
    public List<SlotDefinition> getSlotDefinitions() {
        return List.of(
                SlotDefinition.optional("phoneNumber", "Số điện thoại mới", SlotDefinition.SlotDataType.TEXT,
                        "Số điện thoại cá nhân mới (9–15 chữ số, ví dụ: 0912345678)")
                        .withAliases("phone", "sdt", "soDienThoai"),
                SlotDefinition.optional("personalEmail", "Email cá nhân mới", SlotDefinition.SlotDataType.TEXT,
                        "Email cá nhân mới (ví dụ: nguyenvana@gmail.com)")
                        .withAliases("email", "emailCaNhan")
        );
    }

    @Override
    public ActionEvaluationResult evaluatePrerequisites(User user, Map<String, Object> slots) {
        if (user == null || user.getId() == null) {
            return ActionEvaluationResult.rejected("Không xác định được tài khoản đang đăng nhập.");
        }
        Map<String, Object> enriched = enrichDefaults(user, slots);
        String phone = normalizePhone(enriched.get("phoneNumber"));
        String email = trimStr(enriched.get("personalEmail"));

        if (phone.isEmpty() && email.isEmpty()) {
            return ActionEvaluationResult.rejected(
                    "Vui lòng cho biết số điện thoại mới hoặc email cá nhân mới bạn muốn cập nhật.");
        }
        if (!phone.isEmpty() && !PHONE_PATTERN.matcher(phone).matches()) {
            return ActionEvaluationResult.rejected(
                    "Số điện thoại không hợp lệ (cần gồm 9 đến 15 chữ số, có thể bắt đầu bằng +).");
        }
        if (!email.isEmpty() && (email.length() > 150 || !EMAIL_PATTERN.matcher(email).matches())) {
            return ActionEvaluationResult.rejected("Địa chỉ email cá nhân không hợp lệ.");
        }

        User fresh = userRepository != null ? userRepository.findById(user.getId()).orElse(user) : user;
        boolean samePhone = phone.isEmpty() || Objects.equals(fresh.getPhoneNumber(), phone);
        boolean sameEmail = email.isEmpty() || (fresh.getPersonalEmail() != null && fresh.getPersonalEmail().equalsIgnoreCase(email));
        if (samePhone && sameEmail) {
            return ActionEvaluationResult.rejected("Thông tin liên hệ bạn nhập giống hệt thông tin hiện có trên hệ thống, không cần cập nhật.");
        }
        List<ActionEvaluationResult.DisplayField> fields = new ArrayList<>();
        if (!phone.isEmpty()) {
            enriched.put("phoneNumber", phone);
            String oldPhone = fresh.getPhoneNumber() != null && !fresh.getPhoneNumber().isBlank() ? fresh.getPhoneNumber() : "Chưa có";
            fields.add(new ActionEvaluationResult.DisplayField("Số điện thoại", oldPhone + " → " + phone));
        }
        if (!email.isEmpty()) {
            String normalizedEmail = email.toLowerCase(Locale.ROOT);
            enriched.put("personalEmail", normalizedEmail);
            String oldEmail = fresh.getPersonalEmail() != null && !fresh.getPersonalEmail().isBlank() ? fresh.getPersonalEmail() : "Chưa có";
            fields.add(new ActionEvaluationResult.DisplayField("Email cá nhân", oldEmail + " → " + normalizedEmail));
        }

        String note = "Vui lòng kiểm tra kỹ thông tin thay đổi bên dưới trước khi bấm xác nhận cập nhật hồ sơ cá nhân.";
        return ActionEvaluationResult.ready(getTitle(), note, enriched, fields);
    }

    @Override
    public Long execute(User actor, Map<String, Object> payload) {
        if (actor == null || actor.getId() == null) {
            throw new AppException(ErrorCode.UNAUTHENTICATED, "Thiếu thông tin người thực hiện.");
        }
        if (userRepository == null) {
            throw new IllegalStateException("Hệ thống chưa sẵn sàng cập nhật hồ sơ.");
        }
        User fresh = userRepository.findById(actor.getId())
                .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy tài khoản."));

        String phone = normalizePhone(payload != null ? payload.get("phoneNumber") : null);
        String email = trimStr(payload != null ? payload.get("personalEmail") : null);
        if (phone.isEmpty() && email.isEmpty()) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Không có thông tin liên hệ nào để cập nhật.");
        }
        boolean phoneChanged = false;
        boolean emailChanged = false;
        if (!phone.isEmpty()) {
            if (!PHONE_PATTERN.matcher(phone).matches()) {
                throw new AppException(ErrorCode.VALIDATION_FAILED, "Số điện thoại không hợp lệ.");
            }
            phoneChanged = !Objects.equals(fresh.getPhoneNumber(), phone);
            fresh.setPhoneNumber(phone);
        }
        if (!email.isEmpty()) {
            String normalizedEmail = email.toLowerCase(Locale.ROOT);
            if (normalizedEmail.length() > 150 || !EMAIL_PATTERN.matcher(normalizedEmail).matches()) {
                throw new AppException(ErrorCode.VALIDATION_FAILED, "Email cá nhân không hợp lệ.");
            }
            emailChanged = !Objects.equals(fresh.getPersonalEmail(), normalizedEmail);
            fresh.setPersonalEmail(normalizedEmail);
        }
        User updated = userRepository.save(fresh);
        if (auditLogService != null) {
            auditLogService.record("UPDATE_OWN_CONTACT_CHATBOT", "User", updated.getId(), updated,
                    null, "phoneChanged=" + phoneChanged + ",personalEmailChanged=" + emailChanged);
        }
        return updated.getId();
    }

    private String normalizePhone(Object value) {
        return trimStr(value).replaceAll("[\\s\\-.]", "");
    }

    private String trimStr(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }
}

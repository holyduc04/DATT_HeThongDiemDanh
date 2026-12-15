package com.attendance.module.chatbot.engine.action.contract;

import com.attendance.exception.AppException;
import com.attendance.enums.ErrorCode;
import com.attendance.module.auth.model.User;
import com.attendance.module.chatbot.engine.action.ActionContract;
import com.attendance.module.chatbot.engine.action.ActionEvaluationResult;
import com.attendance.module.chatbot.engine.action.ActionExecutionPort;
import com.attendance.module.chatbot.engine.action.ActionType;
import com.attendance.module.chatbot.engine.action.SlotDefinition;
import com.attendance.module.payroll.dto.SalaryAdvanceRequestDTO;
import com.attendance.module.payroll.dto.SalaryAdvanceResponseDTO;
import com.attendance.module.payroll.service.SalaryAdvanceService;
import lombok.NoArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.text.NumberFormat;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Component
@NoArgsConstructor
public class SalaryAdvanceRequestContract implements ActionContract, ActionExecutionPort {

    @Autowired(required = false)
    private SalaryAdvanceService salaryAdvanceService;

    @Override
    public ActionType getActionType() {
        return ActionType.CREATE_SALARY_ADVANCE_REQUEST;
    }

    @Override
    public String getTitle() {
        return "Đơn đề nghị tạm ứng lương";
    }

    @Override
    public String getDescription() {
        return "Tạo yêu cầu tạm ứng lương theo số tiền và lý do cụ thể cho kỳ lương hiện tại hoặc kỳ lương chỉ định.";
    }

    @Override
    public String getRequiredPermission() {
        return "salary-advance:submit_own";
    }

    @Override
    public List<String> getRequiredSlots() {
        return List.of("amount", "reason");
    }

    @Override
    public List<String> getOptionalSlots() {
        return List.of("month", "year");
    }

    @Override
    public List<SlotDefinition> getSlotDefinitions() {
        return List.of(
                SlotDefinition.required("amount", "Số tiền tạm ứng (VNĐ)", SlotDefinition.SlotDataType.NUMBER,
                        "Số tiền muốn tạm ứng tính bằng VNĐ (ví dụ: 2000000 cho 2 triệu đồng)")
                        .withAliases("money", "advanceAmount", "soTien"),
                SlotDefinition.required("reason", "Lý do tạm ứng", SlotDefinition.SlotDataType.TEXT,
                        "Lý do đề nghị tạm ứng lương cụ thể (bắt buộc hỏi nếu chưa nêu rõ)"),
                SlotDefinition.optional("month", "Tháng kỳ lương", SlotDefinition.SlotDataType.NUMBER,
                        "Tháng kỳ lương cần tạm ứng (1-12, mặc định tháng hiện tại)"),
                SlotDefinition.optional("year", "Năm kỳ lương", SlotDefinition.SlotDataType.NUMBER,
                        "Năm kỳ lương cần tạm ứng (mặc định năm hiện tại)")
        );
    }

    @Override
    public ActionEvaluationResult evaluatePrerequisites(User user, Map<String, Object> slots) {
        Map<String, Object> enriched = enrichDefaults(user, slots);
        long amount = parseAmount(enriched.get("amount"));
        if (amount <= 0) {
            return ActionEvaluationResult.rejected("Số tiền tạm ứng không hợp lệ. Vui lòng nêu rõ số tiền muốn tạm ứng (VNĐ).");
        }
        String reason = enriched.get("reason") != null ? String.valueOf(enriched.get("reason")).trim() : "";
        if (reason.isBlank()) {
            return ActionEvaluationResult.rejected("Vui lòng nêu rõ lý do đề nghị tạm ứng lương.");
        }

        LocalDate now = LocalDate.now();
        int month = parsePositiveInt(enriched.get("month"), now.getMonthValue());
        int year = parsePositiveInt(enriched.get("year"), now.getYear());
        if (month < 1 || month > 12) {
            return ActionEvaluationResult.rejected("Tháng tạm ứng phải nằm trong khoảng từ 1 đến 12.");
        }

        enriched.put("amount", amount);
        enriched.put("month", month);
        enriched.put("year", year);

        String formattedAmount = NumberFormat.getInstance(Locale.forLanguageTag("vi-VN")).format(amount) + " VNĐ";
        List<ActionEvaluationResult.DisplayField> fields = new ArrayList<>();
        fields.add(new ActionEvaluationResult.DisplayField("Số tiền tạm ứng", formattedAmount));
        fields.add(new ActionEvaluationResult.DisplayField("Kỳ lương", String.format("Tháng %02d/%d", month, year)));
        fields.add(new ActionEvaluationResult.DisplayField("Lý do", reason));

        String note = String.format("Đề nghị tạm ứng **%s** cho kỳ lương **Tháng %02d/%d** (hệ thống sẽ đối chiếu hạn mức chính sách tạm ứng của kỳ này khi gửi). Vui lòng kiểm tra kỹ thông tin trên thẻ bên dưới trước khi bấm xác nhận gửi duyệt.",
                formattedAmount, month, year);

        return ActionEvaluationResult.ready(getTitle(), note, enriched, fields);
    }

    @Override
    public Long execute(User actor, Map<String, Object> payload) {
        if (actor == null || actor.getId() == null) {
            throw new AppException(ErrorCode.UNAUTHENTICATED, "Thiếu thông tin người thực hiện.");
        }
        if (salaryAdvanceService == null) {
            throw new IllegalStateException("Hệ thống chưa sẵn sàng xử lý đơn tạm ứng lương.");
        }
        long amount = parseAmount(payload.get("amount"));
        if (amount <= 0) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Số tiền tạm ứng phải lớn hơn 0.");
        }
        LocalDate now = LocalDate.now();
        int month = parsePositiveInt(payload.get("month"), now.getMonthValue());
        int year = parsePositiveInt(payload.get("year"), now.getYear());
        String reason = payload.get("reason") != null ? String.valueOf(payload.get("reason")).trim() : "";

        SalaryAdvanceRequestDTO dto = SalaryAdvanceRequestDTO.builder()
                .userId(actor.getId())
                .month(month)
                .year(year)
                .amount(amount)
                .reason(reason)
                .build();

        SalaryAdvanceResponseDTO created = salaryAdvanceService.createAdvance(actor, dto);
        return created != null ? created.getId() : null;
    }

    private long parseAmount(Object raw) {
        if (raw == null) {
            return 0L;
        }
        if (raw instanceof Number num) {
            return num.longValue();
        }
        String text = String.valueOf(raw).trim().toLowerCase(Locale.ROOT).replace(",", "").replace(".", "");
        try {
            if (text.endsWith("tr") || text.endsWith("triệu") || text.endsWith("trieu")) {
                String digits = text.replaceAll("[^0-9]", "");
                return digits.isEmpty() ? 0L : Long.parseLong(digits) * 1_000_000L;
            }
            if (text.endsWith("k") || text.endsWith("nghìn") || text.endsWith("nghin")) {
                String digits = text.replaceAll("[^0-9]", "");
                return digits.isEmpty() ? 0L : Long.parseLong(digits) * 1_000L;
            }
            String digits = text.replaceAll("[^0-9]", "");
            return digits.isEmpty() ? 0L : Long.parseLong(digits);
        } catch (Exception e) {
            return 0L;
        }
    }

    private int parsePositiveInt(Object raw, int fallback) {
        if (raw instanceof Number num) {
            return num.intValue();
        }
        if (raw != null) {
            try {
                return Integer.parseInt(String.valueOf(raw).trim());
            } catch (Exception ignored) {
            }
        }
        return fallback;
    }

    @Override
    public String getActionUrl(Map<String, Object> slots) {
        return "/employee/salary-advances";
    }

    @Override
    public String getConfirmButtonText() {
        return "Xác nhận gửi tạm ứng";
    }
}

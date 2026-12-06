package com.attendance.module.chatbot.engine.guard;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * Kết quả thẩm định an toàn của Guard.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class GuardResult {

    public enum Status {
        PASSED,   // Thẩm định thành công, không có vi phạm
        WARNING,  // Có cảnh báo nhưng cho phép tiếp tục (cần xác nhận của user)
        FATAL     // Vi phạm luật cứng/chính sách, chặn đứng hành động (Short-circuit)
    }

    private Status status;
    private String ruleCode;
    private String message;
    @Builder.Default
    private List<String> details = new ArrayList<>();

    public static GuardResult passed() {
        return GuardResult.builder()
                .status(Status.PASSED)
                .message("Thẩm định an toàn đạt chuẩn")
                .build();
    }

    public static GuardResult warning(String ruleCode, String message) {
        return GuardResult.builder()
                .status(Status.WARNING)
                .ruleCode(ruleCode)
                .message(message)
                .build();
    }

    public static GuardResult fatal(String ruleCode, String message) {
        return GuardResult.builder()
                .status(Status.FATAL)
                .ruleCode(ruleCode)
                .message(message)
                .build();
    }

    public boolean isPassed() {
        return status == Status.PASSED;
    }

    public boolean isWarning() {
        return status == Status.WARNING;
    }

    public boolean isFatal() {
        return status == Status.FATAL;
    }
}

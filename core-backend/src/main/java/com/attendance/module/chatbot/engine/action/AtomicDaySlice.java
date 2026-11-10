package com.attendance.module.chatbot.engine.action;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;

/**
 * Đơn vị lát cắt nguyên tử đại diện cho 1 ngày/ca trong khoảng tác động.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AtomicDaySlice {

    public enum SliceType {
        WORKING_DAY,          // Có ca làm việc thực tế, tính công/trừ phép
        EXEMPT_NO_SHIFT,      // Đục lỗ: Ngày nghỉ ca xoay vòng, miễn trừ không tính
        EXEMPT_HOLIDAY,       // Đục lỗ: Ngày lễ toàn quốc, miễn trừ không tính
        STATUTORY_PAID        // Chế độ luật quy định (kết hôn, tang chế), không trừ phép năm
    }

    private LocalDate date;
    private Long shiftId;
    private String shiftName;
    private String startTime;
    private String endTime;
    private boolean isOvernight;
    private SliceType type;
    private String reason;
}

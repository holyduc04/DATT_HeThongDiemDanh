package com.attendance.module.chatbot.engine.action;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Kết quả phân đoạn nguyên tử và phát hiện đục lỗ.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SlicingResult {

    private int totalCalendarDays;
    private int actualDeductibleDays;
    @Builder.Default
    private List<AtomicDaySlice> slices = new ArrayList<>();
    @Builder.Default
    private List<LocalDate> exemptDates = new ArrayList<>();
    private String exemptExplanation;

    public boolean hasHoles() {
        return exemptDates != null && !exemptDates.isEmpty();
    }

    public boolean isAllHoles() {
        return actualDeductibleDays == 0 && totalCalendarDays > 0;
    }
}

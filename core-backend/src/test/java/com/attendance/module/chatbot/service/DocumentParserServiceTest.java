package com.attendance.module.chatbot.service;

import com.attendance.module.chatbot.service.client.ChatModelClient;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class DocumentParserServiceTest {

    @Test
    void returnsEmptyWithAiExtractedFalseWhenLlmUnavailable() {
        DocumentParserService parser = new DocumentParserService((ChatModelClient) null, new ObjectMapper());
        var res = parser.extractParameters("Tết Dương lịch: Nghỉ hưởng nguyên lương ngày 1/1/2027");

        assertFalse(res.aiExtracted());
        assertTrue(res.suggestedHolidays().isEmpty());
        assertTrue(res.suggestedWorkingDayOverrides().isEmpty());
    }

    @Test
    void parsesLlmJsonWithHolidaysSundayOverrideAndSnippets() {
        ChatModelClient llm = mock(ChatModelClient.class);
        when(llm.isAvailable()).thenReturn(true);
        when(llm.generateResponse(anyString(), anyString())).thenReturn("""
                ```json
                {
                  "category": "NGHỈ PHÉP",
                  "effectiveFrom": "2026-12-19",
                  "holidays": [
                    {
                      "holidayName": "Tết Dương lịch",
                      "startDate": "2027-01-01",
                      "endDate": "2027-01-01",
                      "payMultiplier": 3.0,
                      "sourceSnippet": "Tết Dương lịch: Nghỉ hưởng nguyên lương ngày 1/1/2027."
                    },
                    {
                      "holidayName": "Tết Âm lịch",
                      "startDate": "2027-01-30",
                      "endDate": "2027-02-10",
                      "payMultiplier": 3.0,
                      "sourceSnippet": "Tết Âm lịch: Nghỉ từ 30/01/2027 đến 10/02/2027"
                    }
                  ],
                  "workingDayOverrides": [
                    {
                      "workDate": "2027-01-10",
                      "isWorkingDay": true,
                      "reason": "Đi làm bù Chủ Nhật",
                      "sourceSnippet": "Đi làm bù vào Chủ Nhật ngày 10/01/2027"
                    }
                  ],
                  "overtimeRatePolicies": []
                }
                ```
                """);

        DocumentParserService parser = new DocumentParserService(llm, new ObjectMapper());
        var res = parser.extractParameters("Lịch nghỉ Tết...");

        assertTrue(res.aiExtracted());
        assertEquals(2, res.suggestedHolidays().size());
        assertEquals("Tết Dương lịch", res.suggestedHolidays().get(0).holidayName());
        assertEquals(LocalDate.of(2027, 1, 1), res.suggestedHolidays().get(0).startDate());
        assertEquals("Tết Dương lịch: Nghỉ hưởng nguyên lương ngày 1/1/2027.", res.suggestedHolidays().get(0).sourceSnippet());
        assertEquals(LocalDate.of(2027, 1, 30), res.suggestedHolidays().get(1).startDate());
        assertEquals(LocalDate.of(2027, 2, 10), res.suggestedHolidays().get(1).endDate());

        assertEquals(1, res.suggestedWorkingDayOverrides().size());
        assertEquals(LocalDate.of(2027, 1, 10), res.suggestedWorkingDayOverrides().get(0).workDate());
        assertEquals(Boolean.TRUE, res.suggestedWorkingDayOverrides().get(0).isWorkingDay());
        assertEquals("Đi làm bù Chủ Nhật", res.suggestedWorkingDayOverrides().get(0).reason());
    }

    @Test
    void extractsPlainTextFileBytes() {
        DocumentParserService parser = new DocumentParserService();
        String text = parser.extractText("  Thông báo nghỉ lễ  ".getBytes(StandardCharsets.UTF_8), "notice.txt");
        assertEquals("Thông báo nghỉ lễ", text);
    }
}

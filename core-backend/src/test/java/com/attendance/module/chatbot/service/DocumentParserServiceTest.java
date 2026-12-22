package com.attendance.module.chatbot.service;

import com.attendance.enums.AccountStatus;
import com.attendance.module.auth.model.Branch;
import com.attendance.module.auth.repository.BranchRepository;
import com.attendance.module.chatbot.engine.tool.ChatbotToolRegistry;
import com.attendance.module.chatbot.engine.tool.OrgGraphInspectTool;
import com.attendance.module.chatbot.service.client.AgentMessage;
import com.attendance.module.chatbot.service.client.ChatModelClient;
import com.attendance.module.chatbot.service.client.ModelTurnResult;
import com.attendance.module.chatbot.service.client.ToolCall;
import com.attendance.module.chatbot.service.client.ToolSpec;
import com.attendance.module.schedule.model.Shift;
import com.attendance.module.schedule.repository.ShiftRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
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

    @Test
    void mcpToolCallingInfersCentralBranchesAndWarnsOnMissingDatesForRemoteAnnouncement() {
        ChatModelClient llm = mock(ChatModelClient.class);
        ChatbotToolRegistry registry = mock(ChatbotToolRegistry.class);
        when(llm.isAvailable()).thenReturn(true);

        ToolSpec orgSpec = new ToolSpec(OrgGraphInspectTool.TOOL_NAME, "Inspect org graph", Map.of("type", "object"));
        ToolSpec writeSpec = new ToolSpec("propose_api_action", "Write action", Map.of("type", "object"));
        when(registry.getSpecsForUser(null)).thenReturn(List.of(orgSpec, writeSpec));

        // Lượt 1: LLM gọi org_graph_inspect(type=BRANCH) để tra chi nhánh miền Trung
        ToolCall call1 = new ToolCall("tc-1", OrgGraphInspectTool.TOOL_NAME, Map.of("type", "BRANCH"));
        when(registry.execute(eq(OrgGraphInspectTool.TOOL_NAME), any(), eq(Map.of("type", "BRANCH"))))
                .thenReturn("BRANCH:1 Hà Nội (Cầu Giấy, Hà Nội); BRANCH:2 Đà Nẵng (Hải Châu, Đà Nẵng); BRANCH:4 Huế (TP Huế)");

        // Lượt 2: LLM trả JSON đề xuất với branchIds=[2, 4], workDate=null, allowRemoteWithoutGps=true
        when(llm.generateWithTools(anyString(), anyList(), anyList()))
                .thenReturn(new ModelTurnResult(null, List.of(call1)))
                .thenReturn(new ModelTurnResult("""
                        {
                          "category": "CHẤM CÔNG",
                          "warnings": ["Phạm vi suy luận từ 'khu vực Miền Trung' -> Đà Nẵng, Huế"],
                          "holidays": [],
                          "workingDayOverrides": [
                            {
                              "workDate": null,
                              "endDate": null,
                              "isWorkingDay": true,
                              "reason": "Làm việc remote do mưa bão miền Trung",
                              "branchIds": [2, 4],
                              "countsInNominalWorkdays": true,
                              "excusePayRate": 1.0,
                              "allowRemoteWithoutGps": true,
                              "scopeWarning": "Suy luận từ khu vực Miền Trung — vui lòng chọn ngày áp dụng",
                              "sourceSnippet": "DO TÌNH HÌNH MƯA BÃO Ở MIỀN TRUNG, NÊN CÁC CHI NHÁNH THUỘC KHU VỰC NÀY ĐƯỢC PHÉP LÀM VIỆC REMOTE."
                            }
                          ],
                          "overtimeRatePolicies": []
                        }
                        """, List.of()));

        DocumentParserService parser = new DocumentParserService(llm, new ObjectMapper());
        ReflectionTestUtils.setField(parser, "toolRegistry", registry);

        var res = parser.extractParameters("DO TÌNH HÌNH MƯA BÃO Ở MIỀN TRUNG, NÊN CÁC CHI NHÁNH THUỘC KHU VỰC NÀY ĐƯỢC PHÉP LÀM VIỆC REMOTE.");

        assertTrue(res.aiExtracted());
        // Tự tách thành 2 đề xuất riêng cho chi nhánh 2 (Đà Nẵng) và chi nhánh 4 (Huế)
        assertEquals(2, res.suggestedWorkingDayOverrides().size());
        assertEquals(2L, res.suggestedWorkingDayOverrides().get(0).branchId());
        assertEquals(4L, res.suggestedWorkingDayOverrides().get(1).branchId());
        assertNull(res.suggestedWorkingDayOverrides().get(0).workDate());
        assertEquals(Boolean.TRUE, res.suggestedWorkingDayOverrides().get(0).allowRemoteWithoutGps());
        assertTrue(res.warnings().stream().anyMatch(w -> w.contains("chưa có ngày áp dụng")));
        assertTrue(res.warnings().stream().anyMatch(w -> w.contains("Miền Trung")));
        verify(registry).execute(eq(OrgGraphInspectTool.TOOL_NAME), any(), eq(Map.of("type", "BRANCH")));
    }

    @Test
    void mcpToolCallingBlocksNonWhitelistedWriteTool() {
        ChatModelClient llm = mock(ChatModelClient.class);
        ChatbotToolRegistry registry = mock(ChatbotToolRegistry.class);
        when(llm.isAvailable()).thenReturn(true);

        ToolSpec orgSpec = new ToolSpec(OrgGraphInspectTool.TOOL_NAME, "Inspect org graph", Map.of("type", "object"));
        when(registry.getSpecsForUser(null)).thenReturn(List.of(orgSpec));

        // LLM cố gọi tool ghi trái phép
        ToolCall maliciousCall = new ToolCall("tc-bad", "propose_api_action", Map.of("action", "DELETE"));
        when(llm.generateWithTools(anyString(), anyList(), anyList()))
                .thenReturn(new ModelTurnResult(null, List.of(maliciousCall)))
                .thenReturn(new ModelTurnResult("""
                        {"category":"QUY CHẾ CHUNG","holidays":[],"workingDayOverrides":[],"overtimeRatePolicies":[]}
                        """, List.of()));

        DocumentParserService parser = new DocumentParserService(llm, new ObjectMapper());
        ReflectionTestUtils.setField(parser, "toolRegistry", registry);

        var res = parser.extractParameters("Thông báo thử nghiệm");
        assertTrue(res.aiExtracted());
        verify(registry, never()).execute(eq("propose_api_action"), any(), any());
    }

    @Test
    void parsesFull13FieldV121ComposableRulesFromLlmJson() {
        ChatModelClient llm = mock(ChatModelClient.class);
        when(llm.isAvailable()).thenReturn(true);
        when(llm.generateResponse(anyString(), anyString())).thenReturn("""
                {
                  "category": "CHẤM CÔNG",
                  "holidays": [],
                  "workingDayOverrides": [
                    {
                      "workDate": "2026-07-11",
                      "endDate": "2026-07-11",
                      "isWorkingDay": false,
                      "reason": "Ngừng việc bão Đà Nẵng hưởng 70%",
                      "branchId": 2,
                      "countsInNominalWorkdays": true,
                      "excusePayRate": 0.70,
                      "exemptAnnualLeave": true,
                      "otDayType": "REST_DAY"
                    },
                    {
                      "workDate": "2026-07-12",
                      "endDate": "2026-07-12",
                      "isWorkingDay": true,
                      "reason": "Vào muộn 09:00 về sớm 15:00 miễn phạt trễ & miễn GPS",
                      "overrideStartTime": "09:00",
                      "overrideEndTime": "15:00",
                      "countsInNominalWorkdays": true,
                      "excusePayRate": 1.00,
                      "otDayType": "WORKDAY",
                      "waiveLate": true,
                      "waiveEarlyLeave": false,
                      "allowRemoteWithoutGps": true
                    }
                  ],
                  "overtimeRatePolicies": []
                }
                """);

        DocumentParserService parser = new DocumentParserService(llm, new ObjectMapper());
        var res = parser.extractParameters("Thông báo bão số 3...");

        assertEquals(2, res.suggestedWorkingDayOverrides().size());
        var storm = res.suggestedWorkingDayOverrides().get(0);
        assertEquals(2L, storm.branchId());
        assertEquals(Boolean.FALSE, storm.isWorkingDay());
        assertEquals(Boolean.TRUE, storm.countsInNominalWorkdays());
        assertEquals(0, new BigDecimal("0.70").compareTo(storm.excusePayRate()));
        assertEquals(Boolean.TRUE, storm.exemptAnnualLeave());
        assertEquals("REST_DAY", storm.otDayType());

        var flexible = res.suggestedWorkingDayOverrides().get(1);
        assertNull(flexible.branchId());
        assertEquals(LocalTime.of(9, 0), flexible.overrideStartTime());
        assertEquals(LocalTime.of(15, 0), flexible.overrideEndTime());
        assertEquals(Boolean.TRUE, flexible.waiveLate());
        assertEquals(Boolean.TRUE, flexible.allowRemoteWithoutGps());
    }

    @Test
    void resolvesSessionScopeFromRealShiftAndStripsRedundantCompanyWideWarning() {
        ChatModelClient llm = mock(ChatModelClient.class);
        when(llm.isAvailable()).thenReturn(true);
        when(llm.generateResponse(anyString(), anyString())).thenReturn("""
                {
                  "category": "CHẤM CÔNG",
                  "warnings": ["Văn bản không nêu rõ phạm vi chi nhánh, hệ thống mặc định áp dụng toàn công ty."],
                  "holidays": [],
                  "workingDayOverrides": [
                    {
                      "workDate": "2026-12-26",
                      "endDate": "2026-12-26",
                      "isWorkingDay": true,
                      "reason": "Làm 1 buổi thứ 7 ngày 26",
                      "sessionScope": "HALF_DAY_UNSPECIFIED",
                      "scopeWarning": "Không nêu rõ chi nhánh, áp dụng toàn công ty."
                    },
                    {
                      "workDate": "2026-12-27",
                      "endDate": "2026-12-27",
                      "isWorkingDay": true,
                      "reason": "Làm buổi sáng Chủ Nhật",
                      "sessionScope": "MORNING"
                    }
                  ],
                  "overtimeRatePolicies": []
                }
                """);

        ShiftRepository shiftRepo = mock(ShiftRepository.class);
        Shift officeShift = Shift.builder()
                .id(1L)
                .shiftName("Ca hành chính")
                .startTime(LocalTime.of(8, 30))
                .breakStartTime(LocalTime.of(12, 0))
                .breakEndTime(LocalTime.of(13, 30))
                .endTime(LocalTime.of(17, 30))
                .isOvernight(false)
                .status(AccountStatus.ACTIVE)
                .build();
        when(shiftRepo.findAll()).thenReturn(List.of(officeShift));

        DocumentParserService parser = new DocumentParserService(llm, new ObjectMapper());
        ReflectionTestUtils.setField(parser, "shiftRepository", shiftRepo);

        var res = parser.extractParameters("Tháng này sẽ làm 1 buổi thứ 7 là ngày 26");
        assertTrue(res.warnings().isEmpty(), "Cảnh báo thừa 'áp dụng toàn công ty' phải bị loại bỏ");
        assertEquals(2, res.suggestedWorkingDayOverrides().size());

        var sat = res.suggestedWorkingDayOverrides().get(0);
        assertNull(sat.overrideStartTime());
        assertNull(sat.overrideEndTime());
        assertNotNull(sat.scopeWarning());
        assertTrue(sat.scopeWarning().contains("chưa rõ buổi sáng hay chiều"));

        var sun = res.suggestedWorkingDayOverrides().get(1);
        assertEquals(LocalTime.of(8, 30), sun.overrideStartTime());
        assertEquals(LocalTime.of(12, 0), sun.overrideEndTime());
        assertNull(sun.scopeWarning());
    }

    @Test
    void normalizesAllActiveBranchesToCompanyWideScope() {
        ChatModelClient llm = mock(ChatModelClient.class);
        when(llm.isAvailable()).thenReturn(true);
        when(llm.generateResponse(anyString(), anyString())).thenReturn("""
                {
                  "category": "CHẤM CÔNG",
                  "holidays": [],
                  "workingDayOverrides": [
                    {
                      "workDate": "2026-12-26",
                      "endDate": "2026-12-26",
                      "isWorkingDay": true,
                      "reason": "Điều chỉnh ngày làm việc tháng 12/2026",
                      "branchIds": [1, 4]
                    }
                  ],
                  "overtimeRatePolicies": []
                }
                """);

        BranchRepository branchRepo = mock(BranchRepository.class);
        Branch b1 = new Branch(); b1.setId(1L); b1.setStatus(AccountStatus.ACTIVE);
        Branch b4 = new Branch(); b4.setId(4L); b4.setStatus(AccountStatus.ACTIVE);
        when(branchRepo.findByStatus(AccountStatus.ACTIVE)).thenReturn(List.of(b1, b4));

        DocumentParserService parser = new DocumentParserService(llm, new ObjectMapper());
        ReflectionTestUtils.setField(parser, "branchRepository", branchRepo);

        var res = parser.extractParameters("Tháng này toàn bộ công ty đi làm vào thứ 7 ngày 26/12/2026");
        assertEquals(1, res.suggestedWorkingDayOverrides().size(), "Phủ hết chi nhánh active phải gom thành 1 dòng Toàn công ty");
        assertNull(res.suggestedWorkingDayOverrides().get(0).branchId());
    }
}

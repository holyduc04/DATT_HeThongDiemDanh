package com.attendance.module.chatbot.engine.learning;

import com.attendance.module.auth.model.User;
import com.attendance.module.chatbot.dto.ChatResponse;
import com.attendance.module.chatbot.engine.executor.QueryPlanExecutor;
import com.attendance.module.chatbot.engine.tool.ChatbotToolRegistry;
import com.attendance.module.chatbot.engine.tool.StructuredQueryTool;
import com.attendance.module.chatbot.model.ChatbotResponsePattern;
import com.attendance.module.chatbot.repository.ChatbotResponsePatternRepository;
import com.attendance.module.chatbot.service.UnifiedAgentOrchestrator;
import com.attendance.module.chatbot.service.client.ChatModelClient;
import com.attendance.module.chatbot.service.client.ModelTurnResult;
import com.attendance.module.chatbot.service.client.ToolCall;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class SinglePassStructuredTemplateTest {

    private final StructuredTemplateRenderer renderer = new StructuredTemplateRenderer();

    @Test
    @DisplayName("Case A1 & A2: Có dữ liệu -> Single-Pass chỉ gọi LLM đúng 1 lần, điền đủ clauses và tự nối thêm field bị Model quên (Zero-Fact-Loss)")
    void singlePassHasDataRendersInOneLlmCallWithZeroFactLoss() {
        User currentUser = User.builder().id(1L).fullName("Lê Hoàng Nam").role("ROLE_EMPLOYEE").build();
        QueryPlanExecutor executor = mock(QueryPlanExecutor.class);
        when(executor.execute(any(com.attendance.module.chatbot.engine.ast.StructuredQueryPlan.class), eq(currentUser)))
                .thenReturn(new QueryPlanExecutor.ExecutionResult(
                        null, Set.of(99L), Set.of(99L), Set.of(),
                        """
                        Mình tìm được thông tin công vụ của **Nguyễn Minh Anh**:
                        - **Họ và tên:** Nguyễn Minh Anh
                        - **Email công vụ:** ceo@demo.local
                        - **Chức danh:** Tổng Giám đốc
                        - **Chi nhánh:** Trụ sở chính
                        """
                ));

        StructuredQueryTool queryTool = new StructuredQueryTool(new ObjectMapper());
        ReflectionTestUtils.setField(queryTool, "queryPlanExecutor", executor);
        ReflectionTestUtils.setField(queryTool, "templateRenderer", renderer);

        ChatModelClient client = mock(ChatModelClient.class);
        when(client.isAvailable()).thenReturn(true);
        // Model trả phân tích + responseTemplate ngay ở bước 0 (cố tình quên khai báo BRANCH.name trong clauses để test Zero-Fact-Loss)
        Map<String, Object> toolArgs = Map.of(
                "question", "cho tôi xin liên hệ của anh/chị này",
                "entity", "USER",
                "origin", "EXPLICIT_NAME",
                "targetName", "Nguyễn Minh Anh",
                "aspects", List.of("USER.fullName", "USER.email", "USER.jobTitle"),
                "responseTemplate", Map.of(
                        "hasDataTemplate", Map.of(
                                "intro", "Dưới đây là thông tin liên hệ của {{USER.fullName}}:",
                                "clauses", Map.of(
                                        "USER.email", "Email công vụ: {{USER.email}}",
                                        "USER.jobTitle", "Chức vụ: {{USER.jobTitle}}"
                                ),
                                "outro", "Bạn cần hỗ trợ thêm gì không?"
                        ),
                        "noDataTemplate", Map.of(
                                "emptyText", "Chưa tìm thấy thông tin của {{TARGET_NAME}}."
                        )
                )
        );
        when(client.generateWithTools(anyString(), anyList(), anyList()))
                .thenReturn(new ModelTurnResult(null, List.of(new ToolCall("c1", "execute_structured_query", toolArgs))));

        ApplicationEventPublisher publisher = mock(ApplicationEventPublisher.class);
        UnifiedAgentOrchestrator orchestrator = new UnifiedAgentOrchestrator(new ChatbotToolRegistry(List.of(queryTool)));
        orchestrator.setOverrideChatClient(client);
        ReflectionTestUtils.setField(orchestrator, "eventPublisher", publisher);

        Optional<ChatResponse> respOpt = orchestrator.runLoop("cho tôi xin liên hệ của anh/chị này", currentUser, Set.of(), null);

        assertTrue(respOpt.isPresent());
        String reply = respOpt.get().getReply();
        assertTrue(reply.contains("Dưới đây là thông tin liên hệ của Nguyễn Minh Anh:"));
        assertTrue(reply.contains("Email công vụ: ceo@demo.local"));
        assertTrue(reply.contains("Chức vụ: Tổng Giám đốc"));
        assertTrue(reply.contains("Trụ sở chính"), "Zero-Fact-Loss phải tự nối thêm Chi nhánh bị Model quên: " + reply);
        assertTrue(reply.contains("Bạn cần hỗ trợ thêm gì không?"));
        assertFalse(reply.contains("{{"));

        // Bắt buộc chỉ gọi LLM ĐÚNG 1 LẦN (Single-Pass)!
        verify(client, times(1)).generateWithTools(anyString(), anyList(), anyList());

        ArgumentCaptor<ChatbotTurnCompletedEvent> eventCaptor = ArgumentCaptor.forClass(ChatbotTurnCompletedEvent.class);
        verify(publisher).publishEvent(eventCaptor.capture());
        assertNotNull(eventCaptor.getValue().responseTemplateSpec());
        assertEquals(StructuredTemplateRenderer.RenderOutcome.HAS_DATA, eventCaptor.getValue().templateOutcome());
    }

    @Test
    @DisplayName("Case B1: Không có dữ liệu thật trong DB (EMPTY_RESULT) -> Dùng noDataTemplate.emptyText + suggestion trong 1 lượt LLM")
    void singlePassEmptyResultUsesNoDataTemplate() {
        var result = new QueryPlanExecutor.ExecutionResult(
                null, Set.of(), Set.of(), Set.of(),
                "Không tìm thấy dữ liệu chấm công ngày hôm nay."
        );
        var spec = new ResponseTemplateSpec(
                new ResponseTemplateSpec.HasDataTemplate("Thông tin của {{USER.fullName}}:", Map.of("USER.email", "{{USER.email}}"), null, null),
                new ResponseTemplateSpec.NoDataTemplate(
                        "Hiện hệ thống chưa ghi nhận dữ liệu chấm công cho {{TARGET_NAME}} trong {{TIME_WINDOW}}.",
                        "Bạn có thể kiểm tra lại lịch làm việc hoặc gửi đơn giải trình nếu cần."
                )
        );

        var renderedOpt = renderer.render(result, spec, "Lê Hoàng Nam", "hôm nay");
        assertTrue(renderedOpt.isPresent());
        assertEquals(StructuredTemplateRenderer.RenderOutcome.EMPTY_RESULT, renderedOpt.get().outcome());
        assertTrue(renderedOpt.get().text().contains("chưa ghi nhận dữ liệu chấm công cho Lê Hoàng Nam trong hôm nay"));
        assertTrue(renderedOpt.get().text().contains("đơn giải trình"));
        assertFalse(renderedOpt.get().text().contains("{{"));
    }

    @Test
    @DisplayName("Case B2 & B3: UNAUTHORIZED toàn phần hoặc CLARIFICATION -> Bỏ qua hoàn toàn template của Model, dùng câu chuẩn của sys")
    void unauthorizedAndClarificationBypassTemplateCompletely() {
        var spec = new ResponseTemplateSpec(
                new ResponseTemplateSpec.HasDataTemplate("Lương của {{USER.fullName}}:", Map.of("PAYROLL.baseSalary", "{{PAYROLL.baseSalary}}"), null, null),
                new ResponseTemplateSpec.NoDataTemplate("Không có dữ liệu của {{TARGET_NAME}}.", null)
        );

        // B2: UNAUTHORIZED toàn phần
        var unauthorizedResult = new QueryPlanExecutor.ExecutionResult(
                null, Set.of(99L), Set.of(), Set.of(99L),
                "Bạn không có quyền xem thông tin lương của người khác."
        );
        assertTrue(renderer.render(unauthorizedResult, spec, "Nguyễn Minh Anh", null).isEmpty(),
                "UNAUTHORIZED toàn phần phải bỏ qua template hoàn toàn");

        // B3: CLARIFICATION (nhập nhằng 2 phòng ban)
        var clarificationResult = new QueryPlanExecutor.ExecutionResult(
                null, Set.of(), Set.of(), Set.of(),
                "Ngữ cảnh có nhiều phòng ban: Ban Giám đốc, Phòng Nhân sự. Bạn muốn hỏi phòng nào?",
                QueryPlanExecutor.ResolutionStatus.CLARIFICATION
        );
        assertTrue(renderer.render(clarificationResult, spec, "Phòng đó", null).isEmpty(),
                "CLARIFICATION phải bỏ qua template hoàn toàn");
    }

    @Test
    @DisplayName("Case A3 (Partial RBAC) & Safety Valve (placeholder chưa điền)")
    void partialRbacAppendsNoticeAndUnresolvedPlaceholderFallsBack() {
        // Partial RBAC: có dữ kiện công khai + có unauthorizedUserIds
        var partialResult = new QueryPlanExecutor.ExecutionResult(
                null, Set.of(99L), Set.of(99L), Set.of(99L),
                "- **Họ và tên:** Nguyễn Minh Anh\n- **Email công vụ:** ceo@demo.local"
        );
        var spec = new ResponseTemplateSpec(
                new ResponseTemplateSpec.HasDataTemplate(
                        "Thông tin của {{USER.fullName}}:",
                        Map.of("USER.email", "Email: {{USER.email}}", "PAYROLL.baseSalary", "Lương: {{PAYROLL.baseSalary}}"),
                        null, null),
                null
        );
        var rendered = renderer.render(partialResult, spec, "Nguyễn Minh Anh", null);
        assertTrue(rendered.isPresent());
        assertTrue(rendered.get().text().contains("Email: ceo@demo.local"));
        assertFalse(rendered.get().text().contains("Lương:"));
        assertTrue(rendered.get().text().contains("phân quyền"));

        // Safety Valve: Model bịa placeholder {{USER.secretPin}} trong intro -> trả empty để fallback về sys
        var badSpec = new ResponseTemplateSpec(
                new ResponseTemplateSpec.HasDataTemplate("Mã bí mật là {{USER.secretPin}}", Map.of(), null, null),
                null
        );
        assertTrue(renderer.render(partialResult, badSpec, "Nguyễn Minh Anh", null).isEmpty());
    }

    @Test
    @DisplayName("Tự học tách từng mảnh ý (Distill Pieces -> Compose linh hoạt cho Offline & xoay vòng biến thể)")
    void pieceByPieceDistillationAndOfflineVariation() {
        List<ChatbotResponsePattern> store = new ArrayList<>();
        ChatbotResponsePatternRepository repo = mock(ChatbotResponsePatternRepository.class);
        when(repo.findFirstBySituationSignatureAndTemplateTextAndIsActiveTrue(anyString(), anyString()))
                .thenAnswer(inv -> {
                    String sig = inv.getArgument(0);
                    String tpl = inv.getArgument(1);
                    return store.stream().filter(p -> sig.equals(p.getSituationSignature()) && tpl.equals(p.getTemplateText())).findFirst();
                });
        when(repo.save(any(ChatbotResponsePattern.class))).thenAnswer(inv -> {
            ChatbotResponsePattern p = inv.getArgument(0);
            if (p.getId() == null) {
                p.setId((long) (store.size() + 1));
                store.add(p);
            }
            return p;
        });
        when(repo.findBySituationSignatureAndIsVerifiedTrueAndIsActiveTrueOrderByQualityScoreDesc(anyString()))
                .thenAnswer(inv -> {
                    String sig = inv.getArgument(0);
                    return store.stream()
                            .filter(p -> sig.equals(p.getSituationSignature()) && Boolean.TRUE.equals(p.getIsVerified()))
                            .toList();
                });

        var distiller = new ResponseStyleDistiller(new PrivacyEntityScrubber());
        ReflectionTestUtils.setField(distiller, "patternRepository", repo);

        var spec = new ResponseTemplateSpec(
                new ResponseTemplateSpec.HasDataTemplate(
                        "Thông tin công vụ của {{USER.fullName}}:",
                        Map.of("USER.email", "Email: {{USER.email}}", "DEPARTMENT.name", "Phòng ban: {{DEPARTMENT.name}}"),
                        null,
                        "Bạn cần xem thêm gì không?"
                ),
                new ResponseTemplateSpec.NoDataTemplate("Chưa có dữ liệu cho {{TARGET_NAME}}.", null)
        );

        // Chưng cất 3 lần để đạt ngưỡng AUTO_VERIFY_THRESHOLD = 3
        for (int i = 0; i < 3; i++) {
            distiller.distillStructuredTemplate("USER", StructuredTemplateRenderer.RenderOutcome.HAS_DATA, spec);
        }

        var learnedRenderer = new LearnedResponseRenderer(repo);
        // Lần sau ở Offline chỉ hỏi mỗi USER.email (tập con của các mảnh đã học) -> vẫn ghép mượt!
        Optional<String> composed = learnedRenderer.composeFromLearnedPieces(
                "USER",
                Map.of("USER.fullName", "Trần Thị Lan", "USER.email", "hr@demo.local"),
                false,
                0
        );
        assertTrue(composed.isPresent());
        assertTrue(composed.get().contains("Thông tin công vụ của Trần Thị Lan:"));
        assertTrue(composed.get().contains("- Email: hr@demo.local"));
        assertTrue(composed.get().contains("Bạn cần xem thêm gì không?"));
        assertFalse(composed.get().contains("Phòng ban:"));

        // Kiểm chứng nhánh EMPTY_RESULT học từ noDataTemplate
        Optional<String> emptyComposed = learnedRenderer.composeFromLearnedPieces(
                "USER",
                Map.of("TARGET_NAME", "Nguyễn Văn X"),
                true,
                0
        );
        assertTrue(emptyComposed.isPresent());
        assertTrue(emptyComposed.get().contains("Chưa có dữ liệu cho Nguyễn Văn X."));
    }
}

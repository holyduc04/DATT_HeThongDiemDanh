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

    @Test
    @DisplayName("Multi-Block câu ghép 3 nội dung song song (Virtual Threads): Có dữ liệu + Rỗng + Chặn quyền (Zero-Oracle) -> giữ thứ tự, cắt outro, học độc lập từng block")
    void multiBlockCompoundQueryMixedHasDataEmptyAndUnauthorizedZeroOracle() {
        User currentUser = User.builder().id(1L).fullName("Lê Hoàng Nam").role("ROLE_EMPLOYEE").build();
        QueryPlanExecutor executor = mock(QueryPlanExecutor.class);

        // Mock 3 kết quả tương ứng với 3 block trong câu ghép (cố tình delay nhẹ block 0 để test thứ tự trên Virtual Threads!)
        when(executor.execute(any(com.attendance.module.chatbot.engine.ast.StructuredQueryPlan.class), eq(currentUser)))
                .thenAnswer(inv -> {
                    var plan = (com.attendance.module.chatbot.engine.ast.StructuredQueryPlan) inv.getArgument(0);
                    String q = plan.rawQuery() != null ? plan.rawQuery() : "";
                    if (q.contains("chấm công")) {
                        Thread.sleep(30);
                        return new QueryPlanExecutor.ExecutionResult(
                                plan, Set.of(1L), Set.of(1L), Set.of(),
                                "- **Trạng thái chấm công:** Đã check-in lúc 08:05 (đúng giờ)"
                        );
                    }
                    if (q.contains("lịch")) {
                        return new QueryPlanExecutor.ExecutionResult(
                                plan, Set.of(), Set.of(), Set.of(),
                                "Không tìm thấy ca làm việc ngày mai."
                        );
                    }
                    return new QueryPlanExecutor.ExecutionResult(
                            plan, Set.of(99L), Set.of(), Set.of(99L),
                            "Bạn không có quyền xem lương của nhân viên Nguyễn Minh Anh (50.000.000 VNĐ)."
                    );
                });

        StructuredQueryTool queryTool = new StructuredQueryTool(new ObjectMapper());
        ReflectionTestUtils.setField(queryTool, "queryPlanExecutor", executor);
        ReflectionTestUtils.setField(queryTool, "templateRenderer", renderer);

        ChatModelClient client = mock(ChatModelClient.class);
        when(client.isAvailable()).thenReturn(true);

        ToolCall call0 = new ToolCall("c0", "execute_structured_query", Map.of(
                "question", "chấm công hôm nay của tôi",
                "entity", "ATTENDANCE",
                "origin", "SELF",
                "aspects", List.of("ATTENDANCE.status"),
                "responseTemplate", Map.of(
                        "hasDataTemplate", Map.of(
                                "intro", "1. Chấm công hôm nay:",
                                "clauses", Map.of("ATTENDANCE.status", "Trạng thái: {{ATTENDANCE.status}}"),
                                "outro", "Chúc bạn làm việc hiệu quả!"
                        ),
                        "noDataTemplate", Map.of("emptyText", "Hôm nay bạn chưa chấm công.")
                )
        ));
        ToolCall call1 = new ToolCall("c1", "execute_structured_query", Map.of(
                "question", "lịch làm việc ngày mai của tôi",
                "entity", "SHIFT",
                "origin", "SELF",
                "targetName", "Lê Hoàng Nam",
                "timeScope", "TOMORROW",
                "aspects", List.of("SHIFT.assignedShift"),
                "responseTemplate", Map.of(
                        "hasDataTemplate", Map.of("intro", "2. Lịch ngày mai:", "clauses", Map.of("SHIFT.assignedShift", "{{SHIFT.assignedShift}}")),
                        "noDataTemplate", Map.of("emptyText", "2. Lịch làm việc ngày mai: Hiện chưa có ca làm việc nào được phân công cho {{TARGET_NAME}}.")
                )
        ));
        ToolCall call2 = new ToolCall("c2", "execute_structured_query", Map.of(
                "question", "lương của Nguyễn Minh Anh",
                "entity", "PAYROLL",
                "origin", "EXPLICIT_NAME",
                "targetName", "Nguyễn Minh Anh",
                "aspects", List.of("PAYROLL.baseSalary"),
                "responseTemplate", Map.of(
                        "hasDataTemplate", Map.of("intro", "3. Lương:", "clauses", Map.of("PAYROLL.baseSalary", "{{PAYROLL.baseSalary}}")),
                        "noDataTemplate", Map.of("emptyText", "Chưa có lương.")
                )
        ));
        when(client.generateWithTools(anyString(), anyList(), anyList()))
                .thenReturn(new ModelTurnResult(null, List.of(call0, call1, call2)));

        ApplicationEventPublisher publisher = mock(ApplicationEventPublisher.class);
        UnifiedAgentOrchestrator orchestrator = new UnifiedAgentOrchestrator(new ChatbotToolRegistry(List.of(queryTool)));
        orchestrator.setOverrideChatClient(client);
        ReflectionTestUtils.setField(orchestrator, "eventPublisher", publisher);
        ReflectionTestUtils.setField(orchestrator, "parallelExecutor", java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor());

        Optional<ChatResponse> respOpt = orchestrator.runLoop(
                "chấm công hôm nay, lịch ngày mai và lương của Nguyễn Minh Anh", currentUser, Set.of(), null);

        assertTrue(respOpt.isPresent());
        String reply = respOpt.get().getReply();

        // 1. Giữ đúng thứ tự Block 0 -> Block 1 -> Block 2 dù chạy song song trên Virtual Threads!
        int idx0 = reply.indexOf("1. Chấm công hôm nay:");
        int idx1 = reply.indexOf("2. Lịch làm việc ngày mai:");
        int idx2 = reply.indexOf("Bạn không có quyền truy cập thông tin lương ngoài phạm vi được cấp phép.");
        assertTrue(idx0 >= 0 && idx1 > idx0 && idx2 > idx1, "Phải giữ đúng thứ tự 3 block: " + reply);

        // 2. Zero-Oracle: Block 2 KHÔNG lộ tên Nguyễn Minh Anh hay số tiền nào
        assertFalse(reply.contains("Nguyễn Minh Anh"), "Block UNAUTHORIZED phải trung tính, không lộ tên mục tiêu: " + reply);
        assertFalse(reply.contains("50.000.000"), "Tuyệt đối không lộ số lương: " + reply);

        // 3. Cắt bỏ outro trung gian khi có block bị chặn phân quyền
        assertFalse(reply.contains("Chúc bạn làm việc hiệu quả!"), "Không được để outro chúc mừng lẫn với câu chặn phân quyền: " + reply);

        // 4. Chỉ gọi LLM đúng 1 lần!
        verify(client, times(1)).generateWithTools(anyString(), anyList(), anyList());

        // 5. Tự học độc lập từng block: Block 0 & Block 1 được distill, Block 2 (UNAUTHORIZED_FULL) bị bỏ qua hoàn toàn!
        ArgumentCaptor<ChatbotTurnCompletedEvent> eventCaptor = ArgumentCaptor.forClass(ChatbotTurnCompletedEvent.class);
        verify(publisher).publishEvent(eventCaptor.capture());

        ResponseStyleDistiller distillerMock = mock(ResponseStyleDistiller.class);
        ToolRecipeDistiller recipeMock = mock(ToolRecipeDistiller.class);
        AsyncLearningListener listener = new AsyncLearningListener(recipeMock, distillerMock);
        listener.onTurnCompleted(eventCaptor.getValue());

        verify(distillerMock, times(1)).distillStructuredTemplate(eq("ATTENDANCE"), eq(StructuredTemplateRenderer.RenderOutcome.HAS_DATA), any());
        verify(distillerMock, times(1)).distillStructuredTemplate(eq("SHIFT"), eq(StructuredTemplateRenderer.RenderOutcome.EMPTY_RESULT), any());
        verify(distillerMock, never()).distillStructuredTemplate(eq("PAYROLL"), any(), any());
    }

    @Test
    @DisplayName("Multi-Block: Toàn bộ Block bị UNAUTHORIZED_FULL -> gộp thành 1 câu từ chối trung tính duy nhất; toàn bộ an toàn -> chỉ giữ 1 outro cuối")
    void multiBlockAllUnauthorizedCollapsesAndAllSafeKeepsSingleFinalOutro() {
        var b1 = new StructuredTemplateRenderer.RenderedBlock("c1", 0, "PAYROLL",
                StructuredTemplateRenderer.BlockOutcome.UNAUTHORIZED_FULL,
                renderer.buildNeutralUnauthorizedMessage("PAYROLL"), null, null);
        var b2 = new StructuredTemplateRenderer.RenderedBlock("c2", 1, "LEAVE",
                StructuredTemplateRenderer.BlockOutcome.UNAUTHORIZED_FULL,
                renderer.buildNeutralUnauthorizedMessage("LEAVE"), null, null);

        String collapsed = renderer.assembleBlocks(List.of(b1, b2)).orElseThrow();
        assertEquals("Bạn không có quyền truy cập thông tin lương, thông tin nghỉ phép ngoài phạm vi được cấp phép.", collapsed);

        var safe1 = new StructuredTemplateRenderer.RenderedBlock("s1", 0, "USER",
                StructuredTemplateRenderer.BlockOutcome.HAS_DATA,
                "Email: ceo@demo.local", "Outro trung gian cần cắt!", null);
        var safe2 = new StructuredTemplateRenderer.RenderedBlock("s2", 1, "BRANCH",
                StructuredTemplateRenderer.BlockOutcome.HAS_DATA,
                "Chi nhánh: Trụ sở chính", "Bạn cần xem thêm gì không?", null);

        String mergedSafe = renderer.assembleBlocks(List.of(safe1, safe2)).orElseThrow();
        assertTrue(mergedSafe.contains("Email: ceo@demo.local"));
        assertTrue(mergedSafe.contains("Chi nhánh: Trụ sở chính"));
        assertFalse(mergedSafe.contains("Outro trung gian cần cắt!"), "Phải cắt outro trung gian: " + mergedSafe);
        assertTrue(mergedSafe.endsWith("Bạn cần xem thêm gì không?"), "Chỉ giữ 1 outro cuối cùng: " + mergedSafe);
    }

    @Test
    @DisplayName("AsyncConfig.chatbotParallelExecutor: truyền cả SecurityContext + conversationId sang Virtual Thread con để DataScopeService không báo 'Nguoi dung chua dang nhap!'")
    void virtualThreadExecutorPropagatesSecurityContextAndConversationId() {
        var memory = new com.attendance.module.chatbot.engine.context.ConversationEntityMemory();
        var executor = new com.attendance.config.AsyncConfig().chatbotParallelExecutor(memory);

        var auth = new org.springframework.security.authentication.UsernamePasswordAuthenticationToken("admin@congty.com", null, List.of());
        var ctx = org.springframework.security.core.context.SecurityContextHolder.createEmptyContext();
        ctx.setAuthentication(auth);
        org.springframework.security.core.context.SecurityContextHolder.setContext(ctx);
        memory.useConversation("conv-sec-1");
        try {
            var childPrincipal = new java.util.concurrent.atomic.AtomicReference<String>();
            var childConvId = new java.util.concurrent.atomic.AtomicReference<String>();
            java.util.concurrent.CompletableFuture.runAsync(() -> {
                var childAuth = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
                childPrincipal.set(childAuth != null ? String.valueOf(childAuth.getPrincipal()) : null);
                childConvId.set(memory.currentConversationId());
            }, executor).join();

            assertEquals("admin@congty.com", childPrincipal.get(), "Virtual Thread con phải nhận đúng Authentication của HTTP thread cha");
            assertEquals("conv-sec-1", childConvId.get(), "Virtual Thread con phải nhận đúng conversationId của HTTP thread cha");
        } finally {
            memory.useConversation(null);
            org.springframework.security.core.context.SecurityContextHolder.clearContext();
        }
    }

    @Test
    @DisplayName("UNAUTHORIZED_FULL khi Core trả matching=1, unauthorized=0 kèm câu từ chối dữ liệu riêng tư + khối danh bạ công vụ (\\n- ...): không bọc intro/outro của Model và không tự học")
    void privateDataDenialWithAppendedPublicDirectoryIsClassifiedAsUnauthorizedFull() {
        String salaryDenialWithDirectory = """
                Bạn không có quyền truy cập dữ liệu riêng tư về Mức lương cơ bản của **Nguyễn Minh Anh**.

                Thông tin danh bạ công vụ của **Nguyễn Minh Anh**:
                - **Họ và tên:** Nguyễn Minh Anh
                - **Email công vụ:** ceo@demo.local
                - **Phòng ban:** Ban Giám đốc
                *(Nếu cần xem thêm dữ liệu này, vui lòng liên hệ Trưởng phòng hoặc Quản trị viên để được cấp quyền)*
                """;
        var salaryResult = new QueryPlanExecutor.ExecutionResult(
                null, Set.of(99L), Set.of(99L), Set.of(), salaryDenialWithDirectory);

        String leaveDenialWithDirectory = """
                Bạn không có quyền truy cập dữ liệu riêng tư về Số ngày phép còn lại của **Nguyễn Minh Anh**.

                Thông tin danh bạ công vụ của **Nguyễn Minh Anh**:
                - **Họ và tên:** Nguyễn Minh Anh
                - **Email công vụ:** ceo@demo.local
                """;
        var leaveResult = new QueryPlanExecutor.ExecutionResult(
                null, Set.of(99L), Set.of(99L), Set.of(), leaveDenialWithDirectory);

        var salarySpec = new ResponseTemplateSpec(
                new ResponseTemplateSpec.HasDataTemplate(
                        "Dưới đây là thông tin lương của {{USER.fullName}}:",
                        Map.of("PAYROLL.baseSalary", "Lương cơ bản: {{PAYROLL.baseSalary}}"),
                        null,
                        "Bạn cần xem thêm thông tin nào khác không?"
                ),
                new ResponseTemplateSpec.NoDataTemplate("Chưa có dữ liệu lương của {{TARGET_NAME}}.", null)
        );

        // 1. render() phải bỏ qua hoàn toàn template của Model
        assertTrue(renderer.render(salaryResult, salarySpec, "Nguyễn Minh Anh", null).isEmpty(),
                "Từ chối truy cập lương kèm danh bạ công vụ phải bypass template");
        assertTrue(renderer.render(leaveResult, salarySpec, "Nguyễn Minh Anh", null).isEmpty(),
                "Từ chối truy cập ngày phép kèm danh bạ công vụ phải bypass template");

        // 2. renderBlock() phải phân loại UNAUTHORIZED_FULL, không bọc intro/outro, templateSpec=null (không lưu kho tự học)
        var salaryBlockOpt = renderer.renderBlock("c-sal", 0, "PAYROLL", salaryResult, salarySpec, "Nguyễn Minh Anh", null);
        assertTrue(salaryBlockOpt.isPresent());
        var salaryBlock = salaryBlockOpt.get();
        assertEquals(StructuredTemplateRenderer.BlockOutcome.UNAUTHORIZED_FULL, salaryBlock.outcome());
        assertEquals("Bạn không có quyền truy cập thông tin lương ngoài phạm vi được cấp phép.", salaryBlock.bodyText());
        assertNull(salaryBlock.outroText(), "Block UNAUTHORIZED_FULL không được mang theo outro của Model");
        assertNull(salaryBlock.templateSpec(), "Block UNAUTHORIZED_FULL không được lưu templateSpec vào kho tự học");

        var leaveBlockOpt = renderer.renderBlock("c-leave", 0, "LEAVE", leaveResult, salarySpec, "Nguyễn Minh Anh", null);
        assertTrue(leaveBlockOpt.isPresent());
        assertEquals(StructuredTemplateRenderer.BlockOutcome.UNAUTHORIZED_FULL, leaveBlockOpt.get().outcome());
        assertEquals("Bạn không có quyền truy cập thông tin nghỉ phép ngoài phạm vi được cấp phép.", leaveBlockOpt.get().bodyText());
        assertNull(leaveBlockOpt.get().outroText());
        assertNull(leaveBlockOpt.get().templateSpec());

        // 3. Kiểm chứng end-to-end qua StructuredQueryTool + UnifiedAgentOrchestrator + AsyncLearningListener
        User currentUser = User.builder().id(1L).fullName("Lê Hoàng Nam").role("ROLE_EMPLOYEE").build();
        QueryPlanExecutor executor = mock(QueryPlanExecutor.class);
        when(executor.execute(any(com.attendance.module.chatbot.engine.ast.StructuredQueryPlan.class), eq(currentUser)))
                .thenReturn(salaryResult);

        StructuredQueryTool queryTool = new StructuredQueryTool(new ObjectMapper());
        ReflectionTestUtils.setField(queryTool, "queryPlanExecutor", executor);
        ReflectionTestUtils.setField(queryTool, "templateRenderer", renderer);

        ChatModelClient client = mock(ChatModelClient.class);
        when(client.isAvailable()).thenReturn(true);
        Map<String, Object> toolArgs = Map.of(
                "question", "tôi có thể xem lương cơ bản của người này không??",
                "entity", "PAYROLL",
                "origin", "EXPLICIT_NAME",
                "targetName", "Nguyễn Minh Anh",
                "aspects", List.of("PAYROLL.baseSalary"),
                "responseTemplate", Map.of(
                        "hasDataTemplate", Map.of(
                                "intro", "Dưới đây là thông tin lương của {{USER.fullName}}:",
                                "clauses", Map.of("PAYROLL.baseSalary", "Lương cơ bản: {{PAYROLL.baseSalary}}"),
                                "outro", "Bạn cần hỗ trợ thêm gì không?"
                        )
                )
        );
        when(client.generateWithTools(anyString(), anyList(), anyList()))
                .thenReturn(new ModelTurnResult(null, List.of(new ToolCall("c1", "execute_structured_query", toolArgs))));

        ApplicationEventPublisher publisher = mock(ApplicationEventPublisher.class);
        UnifiedAgentOrchestrator orchestrator = new UnifiedAgentOrchestrator(new ChatbotToolRegistry(List.of(queryTool)));
        orchestrator.setOverrideChatClient(client);
        ReflectionTestUtils.setField(orchestrator, "eventPublisher", publisher);

        Optional<ChatResponse> respOpt = orchestrator.runLoop("tôi có thể xem lương cơ bản của người này không??", currentUser, Set.of(), null);
        assertTrue(respOpt.isPresent());
        String reply = respOpt.get().getReply();
        assertEquals("Bạn không có quyền truy cập thông tin lương ngoài phạm vi được cấp phép.", reply);
        assertFalse(reply.contains("Dưới đây là thông tin lương"), "Tuyệt đối không được bọc intro của Model: " + reply);
        assertFalse(reply.contains("Bạn cần hỗ trợ thêm gì không"), "Tuyệt đối không được bọc outro của Model: " + reply);

        ArgumentCaptor<ChatbotTurnCompletedEvent> eventCaptor = ArgumentCaptor.forClass(ChatbotTurnCompletedEvent.class);
        verify(publisher).publishEvent(eventCaptor.capture());

        ResponseStyleDistiller distillerMock = mock(ResponseStyleDistiller.class);
        ToolRecipeDistiller recipeMock = mock(ToolRecipeDistiller.class);
        new AsyncLearningListener(recipeMock, distillerMock).onTurnCompleted(eventCaptor.getValue());
        verify(distillerMock, never()).distillStructuredTemplate(anyString(), any(), any());
        verify(recipeMock, never()).distill(anyString(), anyList(), anyString());
        verify(recipeMock, never()).distill(anyString(), anyList(), anyString(), anyBoolean());
    }

    @Test
    @DisplayName("Truy vấn ghép 1 call (danh bạ công khai + dữ liệu riêng tư bị chặn, matching=1, unauthorized=0) -> phân loại PARTIAL_RBAC, giữ dữ liệu công khai và gắn lưu ý phân quyền")
    void mixedPublicDirectoryAndPrivateDataDenialInSingleCallStaysPartialRbac() {
        String mixedRawAnswer = """
                Thông tin danh bạ công vụ của **Nguyễn Minh Anh**:
                - **Họ và tên:** Nguyễn Minh Anh
                - **Email công vụ:** ceo@demo.local
                - **Phòng ban:** Ban Giám đốc

                Bạn không có quyền truy cập dữ liệu riêng tư về Mức lương cơ bản của **Nguyễn Minh Anh**.

                *(Nếu cần xem thêm dữ liệu bảo mật này, vui lòng liên hệ Trưởng phòng hoặc Quản trị viên để được cấp quyền)*
                """;
        var mixedResult = new QueryPlanExecutor.ExecutionResult(
                null, Set.of(99L), Set.of(99L), Set.of(), mixedRawAnswer);
        var mixedSpec = new ResponseTemplateSpec(
                new ResponseTemplateSpec.HasDataTemplate(
                        "Thông tin của {{USER.fullName}}:",
                        Map.of(
                                "USER.email", "Email công vụ: {{USER.email}}",
                                "PAYROLL.baseSalary", "Lương cơ bản: {{PAYROLL.baseSalary}}"
                        ),
                        null,
                        "Bạn cần xem thêm thông tin nào khác không?"
                ),
                new ResponseTemplateSpec.NoDataTemplate("Không có dữ liệu của {{TARGET_NAME}}.", null)
        );

        var blockOpt = renderer.renderBlock("c-mix", 0, "PAYROLL", mixedResult, mixedSpec, "Nguyễn Minh Anh", null);
        assertTrue(blockOpt.isPresent());
        var block = blockOpt.get();
        assertEquals(StructuredTemplateRenderer.BlockOutcome.PARTIAL_RBAC, block.outcome(),
                "Truy vấn ghép có danh bạ công khai hợp lệ đứng trước phần từ chối quyền phải là PARTIAL_RBAC");
        assertTrue(block.bodyText().contains("Email công vụ: ceo@demo.local"),
                "Phải giữ nguyên dữ liệu danh bạ công khai được phép xem: " + block.bodyText());
        assertFalse(block.bodyText().contains("Lương cơ bản:"),
                "Không được render clause lương bị chặn quyền: " + block.bodyText());
        assertTrue(block.bodyText().toLowerCase(Locale.ROOT).contains("phân quyền"),
                "Phải gắn thông báo hạn chế phân quyền: " + block.bodyText());
        assertNull(block.outroText(), "PARTIAL_RBAC phải cắt bỏ outro của Model");
    }
}

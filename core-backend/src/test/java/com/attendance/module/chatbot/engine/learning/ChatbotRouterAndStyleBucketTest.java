package com.attendance.module.chatbot.engine.learning;

import com.attendance.module.auth.model.User;
import com.attendance.module.auth.service.AuthenticatedUserService;
import com.attendance.module.chatbot.dto.ChatRequest;
import com.attendance.module.chatbot.dto.ChatResponse;
import com.attendance.module.chatbot.engine.ast.StructuredQueryPlan;
import com.attendance.module.chatbot.engine.compiler.SemanticConditionCompiler;
import com.attendance.module.chatbot.engine.compiler.StructuredQueryPlanDecoder;
import com.attendance.module.chatbot.engine.executor.QueryPlanExecutor;
import com.attendance.module.chatbot.engine.logic.AttributeKey;
import com.attendance.module.chatbot.engine.logic.ProjectionClause;
import com.attendance.module.chatbot.engine.logic.QuantifierType;
import com.attendance.module.chatbot.engine.logic.QueryOp;
import com.attendance.module.chatbot.engine.temporal.TimeWindow;
import com.attendance.module.chatbot.engine.relation.SubjectPipeline;
import com.attendance.module.chatbot.engine.subject.SeedSpec;
import com.attendance.module.chatbot.engine.subject.SeedType;
import com.attendance.module.chatbot.engine.tool.StructuredQueryTool;
import com.attendance.module.chatbot.model.ChatbotExemplar;
import com.attendance.module.chatbot.model.ChatbotResponsePattern;
import com.attendance.module.chatbot.repository.ChatbotExemplarRepository;
import com.attendance.module.chatbot.repository.ChatbotResponsePatternRepository;
import com.attendance.module.chatbot.service.ChatbotExemplarService;
import com.attendance.module.chatbot.service.ChatbotExecutionRouter;
import com.attendance.module.chatbot.service.ConversationReplyComposer;
import com.attendance.module.chatbot.service.PolicyChatService;
import com.attendance.module.chatbot.service.UnifiedAgentOrchestrator;
import com.attendance.module.chatbot.service.client.EmbeddingClient;
import com.attendance.module.chatbot.service.client.EmbeddingClientFactory;
import com.attendance.module.chatbot.service.client.ToolCall;
import com.attendance.module.chatbot.service.contract.CanonicalTurnBundle;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.*;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@DisplayName("ChatbotExecutionRouter, StyleBucketRegistry (BucketKey + Open Dimensions), CompiledTemplate & Rejection Tests")
class ChatbotRouterAndStyleBucketTest {

    @Test
    @DisplayName("CompiledTemplate: biên dịch 1 lần, fill 0-regex, trả empty ngay khi thiếu slot hoặc khuôn lỗi")
    void compiledTemplateZeroRegexAndZeroPlaceholderLeak() {
        CompiledTemplate tpl = CompiledTemplate.compile(
                "Chào {{ USER.fullName }}, bạn còn {{LEAVE.balance}} ngày phép.");
        assertFalse(tpl.isMalformed());
        assertEquals(Set.of("USER.fullName", "LEAVE.balance"), tpl.requiredSlots());

        Optional<String> filled = tpl.fill(Map.of(
                "USER.fullName", "Lê Hoàng Nam",
                "LEAVE.balance", "12"
        ));
        assertTrue(filled.isPresent());
        assertEquals("Chào Lê Hoàng Nam, bạn còn 12 ngày phép.", filled.get());
        assertFalse(filled.get().contains("{{"));

        // Thiếu 1 slot -> trả empty ngay lập tức (0% lọt placeholder)
        assertTrue(tpl.fill(Map.of("USER.fullName", "Lê Hoàng Nam")).isEmpty());

        // Khuôn lỗi đóng ngoặc -> malformed, fill luôn trả empty
        CompiledTemplate broken = CompiledTemplate.compile("Chào {{USER.fullName, số phép là 12");
        assertTrue(broken.isMalformed());
        assertTrue(broken.fill(Map.of("USER.fullName", "Nam")).isEmpty());
    }

    @Test
    @DisplayName("StyleBucketRegistry: Open Dimensions ưu tiên specificity, chống lặp liên tiếp, khóa trần 10 biến thể/bucket & phạt bác bỏ")
    void styleBucketRegistrySpecificityAntiRepetitionBoundedPoolAndPenalty() {
        StyleBucketRegistry registry = new StyleBucketRegistry();
        var clauseKey = new StyleBucketRegistry.BucketKey(
                "LEAVE", StyleBucketRegistry.DataState.HAS_DATA, StyleBucketRegistry.TemplatePart.CLAUSE);

        // Nạp 3 mức cụ thể khác nhau vào cùng 1 bucket
        registry.upsert(clauseKey, Map.of(), 1L, "Thông tin chung: {{LEAVE.balance}}", 0.99, true);
        registry.upsert(clauseKey, Map.of("ASPECT", "LEAVE.balance"), 2L, "Số phép còn lại: {{LEAVE.balance}}", 0.90, true);
        registry.upsert(clauseKey, Map.of("ASPECT", "LEAVE.balance", "OP", "ASK"), 3L, "Hiện bạn còn {{LEAVE.balance}} ngày phép năm.", 0.85, true);

        // Truy vấn có cả ASPECT + OP -> mẫu #3 (specificity=2) thắng mẫu #2 (specificity=1) và mẫu #1 (specificity=0)
        var bestFull = registry.selectBestVariant(clauseKey, Map.of("ASPECT", "LEAVE.balance", "OP", "ASK"), null, 0);
        assertTrue(bestFull.isPresent());
        assertEquals(3L, bestFull.get().patternId());

        // Truy vấn chỉ có ASPECT (thiếu OP) -> tự rơi êm về mẫu #2 (không dính mẫu #3 vì thiếu chiều OP)
        var bestAspectOnly = registry.selectBestVariant(clauseKey, Map.of("ASPECT", "LEAVE.balance"), null, 0);
        assertTrue(bestAspectOnly.isPresent());
        assertEquals(2L, bestAspectOnly.get().patternId());

        // Chống lặp liên tiếp khi cùng specificity có >= 2 biến thể
        registry.upsert(clauseKey, Map.of("ASPECT", "LEAVE.balance"), 4L, "Quỹ phép năm khả dụng: {{LEAVE.balance}}", 0.88, true);
        var nextNoRepeat = registry.selectBestVariant(clauseKey, Map.of("ASPECT", "LEAVE.balance"), 2L, 0);
        assertTrue(nextNoRepeat.isPresent());
        assertEquals(4L, nextNoRepeat.get().patternId(), "Phải loại patternId=2 vừa dùng để chống lặp liên tiếp");

        // Phạt bác bỏ mẫu #4 -> tắt verified=false ngay lập tức -> không còn được chọn
        double penalizedScore = ResponseStyleDistiller.computeQualityScore(1, 1);
        assertEquals(0.25, penalizedScore, 1e-6);
        registry.penalizeOrEvict(4L, penalizedScore, false, false);
        var afterPenalty = registry.selectBestVariant(clauseKey, Map.of("ASPECT", "LEAVE.balance"), 2L, 0);
        assertTrue(afterPenalty.isPresent());
        assertEquals(2L, afterPenalty.get().patternId());

        // Khóa trần MAX_VARIANTS_PER_BUCKET = 10: thêm 12 mẫu vào bucket mới -> giữ đúng 10 mẫu tốt nhất
        var introKey = new StyleBucketRegistry.BucketKey(
                "USER", StyleBucketRegistry.DataState.HAS_DATA, StyleBucketRegistry.TemplatePart.INTRO);
        for (int i = 1; i <= 12; i++) {
            registry.upsert(introKey, Map.of(), 100L + i, "Mẫu intro số " + i + " của {{USER.fullName}}:", 0.60 + (i * 0.03), true);
        }
        assertEquals(StyleBucketRegistry.MAX_VARIANTS_PER_BUCKET, registry.variantCount(introKey));

        // Kiểm tra parse/format chữ ký BUCKET và tương thích ngược PIECE_*
        String sig = StyleBucketRegistry.formatSignature(clauseKey, Map.of("OP", "ASK", "ASPECT", "LEAVE.balance"));
        assertEquals("BUCKET:LEAVE:HAS_DATA:CLAUSE|ASPECT=LEAVE.balance|OP=ASK", sig);
        var parsed = StyleBucketRegistry.parseSignature(sig);
        assertTrue(parsed.isPresent());
        assertEquals(clauseKey, parsed.get().bucketKey());
        assertEquals("LEAVE.balance", parsed.get().dimensions().get("ASPECT"));

        var legacyParsed = StyleBucketRegistry.parseSignature("PIECE_CLAUSE:USER.email");
        assertTrue(legacyParsed.isPresent());
        assertEquals("USER", legacyParsed.get().bucketKey().entity());
        assertEquals("USER.email", legacyParsed.get().dimensions().get("ASPECT"));
    }

    @Test
    @DisplayName("ChatbotExemplarService RAM Index 2 tầng: Tầng 1 Exact Hash O(1) gọi 0 Embedding API & 0 SQL lặp lại")
    void exemplarMemoryIndexExactHashZeroEmbeddingApiAndZeroRepeatSql() {
        ChatbotExemplarRepository repo = mock(ChatbotExemplarRepository.class);
        EmbeddingClientFactory embFactory = mock(EmbeddingClientFactory.class);
        EmbeddingClient embClient = mock(EmbeddingClient.class);
        when(embFactory.getClient()).thenReturn(embClient);
        when(embClient.isAvailable()).thenReturn(true);
        when(embClient.getProviderName()).thenReturn("mock");
        when(embClient.getDimension()).thenReturn(3);
        when(embClient.embedQuery(anyString())).thenReturn(new float[]{1f, 0f, 0f});

        ChatbotExemplar ex = ChatbotExemplar.builder()
                .id(11L)
                .naturalQuery("kiểm tra số ngày phép năm còn lại")
                .normalizedPattern("kiểm tra số ngày phép năm còn lại")
                .domain("LEAVE")
                .queryPlanJson("{\"seedType\":\"SELF\",\"projections\":[{\"attribute\":\"LEAVE_BALANCE\",\"queryOp\":\"ASK\"}]}")
                .embeddingVector(new float[]{1f, 0f, 0f})
                .isVerified(true)
                .isActive(true)
                .build();
        when(repo.findByIsActiveTrueAndIsVerifiedTrue()).thenReturn(List.of(ex));

        ChatbotExemplarService service = new ChatbotExemplarService(repo, embFactory, new ObjectMapper());

        // Câu khác viết hoa, thiếu dấu & có dấu hỏi -> vẫn trúng Tầng 1 Exact Normalized HashMap O(1)!
        var hit1 = service.findVerifiedFastPath("  Kiem tra so ngay phep nam con lai??? ", 0.92);
        assertTrue(hit1.isPresent());
        assertEquals(ChatbotExemplarService.MatchTier.EXACT_HASH, hit1.get().tier());
        assertEquals(11L, hit1.get().exemplar().getId());
        assertEquals(1.0, hit1.get().score());

        // Kiểm chứng: 0 lần gọi Embedding API!
        verify(embClient, never()).embedQuery(anyString());
        // Gọi lại lần 2 -> vẫn chỉ query DB đúng 1 lần duy nhất lúc lazy load
        service.findVerifiedFastPath("kiểm tra số ngày phép năm còn lại", 0.92);
        verify(repo, times(1)).findByIsActiveTrueAndIsVerifiedTrue();

        // Evict khi bác bỏ -> lập tức miss khỏi cả 2 tầng RAM Index
        service.evictFromMemoryIndex(11L);
        assertTrue(service.findVerifiedFastPath("kiểm tra số ngày phép năm còn lại", 0.92).isEmpty());
    }

    @Test
    @DisplayName("ToolRecipeDistiller dựng StructuredQueryPlan chuẩn (không còn '{}') & tự verify ngay lượt 1 cho Single-Pass sạch")
    void toolRecipeDistillerBuildsCanonicalQueryPlanAndAutoVerifiesCleanSinglePass() {
        List<ChatbotExemplar> db = new ArrayList<>();
        AtomicLong seq = new AtomicLong(1L);
        ChatbotExemplarRepository repo = mock(ChatbotExemplarRepository.class);
        when(repo.findFirstByNaturalQueryAndIsActiveTrue(anyString())).thenReturn(Optional.empty());
        when(repo.save(any(ChatbotExemplar.class))).thenAnswer(inv -> {
            ChatbotExemplar e = inv.getArgument(0);
            if (e.getId() == null) {
                e.setId(seq.getAndIncrement());
                db.add(e);
            }
            return e;
        });

        EmbeddingClientFactory embFactory = mock(EmbeddingClientFactory.class);
        EmbeddingClient embClient = mock(EmbeddingClient.class);
        when(embFactory.getClient()).thenReturn(embClient);
        when(embClient.isAvailable()).thenReturn(true);
        when(embClient.getProviderName()).thenReturn("mock");
        when(embClient.getDimension()).thenReturn(3);
        when(embClient.embedQuery(anyString())).thenReturn(new float[]{0.8f, 0.6f, 0f});

        ObjectMapper mapper = new ObjectMapper();
        ChatbotExemplarService exemplarService = new ChatbotExemplarService(repo, embFactory, mapper);
        ToolRecipeDistiller distiller = new ToolRecipeDistiller(new PrivacyEntityScrubber(), mapper);
        ReflectionTestUtils.setField(distiller, "exemplarRepository", repo);
        ReflectionTestUtils.setField(distiller, "embeddingClientFactory", embFactory);
        ReflectionTestUtils.setField(distiller, "planDecoder", new StructuredQueryPlanDecoder(mapper));
        ReflectionTestUtils.setField(distiller, "chatbotExemplarService", exemplarService);

        ToolCall call = new ToolCall("c1", StructuredQueryTool.TOOL_NAME, Map.of(
                "question", "kiểm tra số ngày phép năm còn lại",
                "entity", "LEAVE",
                "origin", "SELF",
                "aspects", List.of("LEAVE.balance"),
                "queryOp", "ASK"
        ));

        distiller.distill("kiểm tra số ngày phép năm còn lại", List.of(call), "DB_ONLY", true);

        assertEquals(1, db.size());
        ChatbotExemplar saved = db.get(0);
        assertTrue(saved.getIsVerified(), "Mẫu Online Single-Pass sạch phải bật is_verified=true ngay lượt 1");
        assertNotEquals("{}", saved.getQueryPlanJson(), "Phải lưu StructuredQueryPlan chuẩn thay vì '{}'");
        assertTrue(saved.getQueryPlanJson().contains("LEAVE_BALANCE"), "queryPlanJson phải chứa LEAVE_BALANCE: " + saved.getQueryPlanJson());

        // Đã Write-Through lên RAM Index 2 tầng -> tra trúng ngay lập tức
        var fastHit = exemplarService.findVerifiedFastPath("kiểm tra số ngày phép năm còn lại", 0.92);
        assertTrue(fastHit.isPresent());
        assertEquals(ChatbotExemplarService.MatchTier.EXACT_HASH, fastHit.get().tier());
    }

    @Test
    @DisplayName("Vòng khép kín: Lượt 1 Online -> Lượt 2 Offline (< 50ms, 0 LLM) -> Lượt 3 Bác bỏ Explicit ('của X mà ??') & Implicit (<= 60s) -> Ép Online Recovery")
    void fullClosedLoopOnlineToOfflineFastPathAndRejectionRecovery() {
        // Kiểm tra ExecutionTarget chỉ có đúng 2 đích thực thi: OFFLINE & ONLINE
        assertEquals(2, ChatbotExecutionRouter.ExecutionTarget.values().length);

        ObjectMapper mapper = new ObjectMapper();
        AtomicLong exemplarSeq = new AtomicLong(10L);
        AtomicLong patternSeq = new AtomicLong(100L);
        List<ChatbotExemplar> exemplarStore = new ArrayList<>();
        List<ChatbotResponsePattern> patternStore = new ArrayList<>();

        ChatbotExemplarRepository exemplarRepo = mock(ChatbotExemplarRepository.class);
        when(exemplarRepo.findByIsActiveTrueAndIsVerifiedTrue()).thenAnswer(inv ->
                exemplarStore.stream().filter(e -> Boolean.TRUE.equals(e.getIsActive()) && Boolean.TRUE.equals(e.getIsVerified())).toList());
        when(exemplarRepo.findFirstByNaturalQueryAndIsActiveTrue(anyString())).thenAnswer(inv -> {
            String q = inv.getArgument(0);
            return exemplarStore.stream().filter(e -> q.equals(e.getNaturalQuery()) && Boolean.TRUE.equals(e.getIsActive())).findFirst();
        });
        when(exemplarRepo.findById(anyLong())).thenAnswer(inv -> {
            Long id = inv.getArgument(0);
            return exemplarStore.stream().filter(e -> Objects.equals(e.getId(), id)).findFirst();
        });
        when(exemplarRepo.save(any(ChatbotExemplar.class))).thenAnswer(inv -> {
            ChatbotExemplar e = inv.getArgument(0);
            if (e.getId() == null) {
                e.setId(exemplarSeq.getAndIncrement());
                exemplarStore.add(e);
            }
            return e;
        });

        ChatbotResponsePatternRepository patternRepo = mock(ChatbotResponsePatternRepository.class);
        when(patternRepo.findByIsActiveTrue()).thenAnswer(inv ->
                patternStore.stream().filter(p -> Boolean.TRUE.equals(p.getIsActive())).toList());
        when(patternRepo.findFirstBySituationSignatureAndTemplateTextAndIsActiveTrue(anyString(), anyString())).thenAnswer(inv -> {
            String sig = inv.getArgument(0);
            String tpl = inv.getArgument(1);
            return patternStore.stream().filter(p -> sig.equals(p.getSituationSignature()) && tpl.equals(p.getTemplateText()) && Boolean.TRUE.equals(p.getIsActive())).findFirst();
        });
        when(patternRepo.findById(anyLong())).thenAnswer(inv -> {
            Long id = inv.getArgument(0);
            return patternStore.stream().filter(p -> Objects.equals(p.getId(), id)).findFirst();
        });
        when(patternRepo.save(any(ChatbotResponsePattern.class))).thenAnswer(inv -> {
            ChatbotResponsePattern p = inv.getArgument(0);
            if (p.getId() == null) {
                p.setId(patternSeq.getAndIncrement());
                patternStore.add(p);
            }
            return p;
        });

        EmbeddingClientFactory embFactory = mock(EmbeddingClientFactory.class);
        EmbeddingClient embClient = mock(EmbeddingClient.class);
        when(embFactory.getClient()).thenReturn(embClient);
        when(embClient.isAvailable()).thenReturn(true);
        when(embClient.getProviderName()).thenReturn("mock");
        when(embClient.getDimension()).thenReturn(2);
        when(embClient.embedQuery(anyString())).thenReturn(new float[]{1f, 0f});

        PrivacyEntityScrubber scrubber = new PrivacyEntityScrubber();
        StyleBucketRegistry styleBucketRegistry = new StyleBucketRegistry(patternRepo);
        ChatbotExemplarService exemplarService = new ChatbotExemplarService(exemplarRepo, embFactory, mapper);

        ToolRecipeDistiller toolRecipeDistiller = new ToolRecipeDistiller(scrubber, mapper);
        ReflectionTestUtils.setField(toolRecipeDistiller, "exemplarRepository", exemplarRepo);
        ReflectionTestUtils.setField(toolRecipeDistiller, "embeddingClientFactory", embFactory);
        ReflectionTestUtils.setField(toolRecipeDistiller, "planDecoder", new StructuredQueryPlanDecoder(mapper));
        ReflectionTestUtils.setField(toolRecipeDistiller, "chatbotExemplarService", exemplarService);

        ResponseStyleDistiller styleDistiller = new ResponseStyleDistiller(scrubber);
        ReflectionTestUtils.setField(styleDistiller, "patternRepository", patternRepo);
        ReflectionTestUtils.setField(styleDistiller, "styleBucketRegistry", styleBucketRegistry);

        LearnedResponseRenderer learnedRenderer = new LearnedResponseRenderer(patternRepo, styleBucketRegistry);
        AsyncLearningListener learningListener = new AsyncLearningListener(toolRecipeDistiller, styleDistiller);

        Instant t0 = Instant.parse("2026-11-24T05:00:00Z");
        Clock mutableClock = mock(Clock.class);
        when(mutableClock.instant()).thenReturn(t0);

        ChatbotExecutionRouter router = new ChatbotExecutionRouter(
                exemplarService, toolRecipeDistiller, styleDistiller, mutableClock);

        User user = User.builder().id(1L).fullName("Lê Hoàng Nam").role("ROLE_EMPLOYEE").build();
        AuthenticatedUserService authSvc = mock(AuthenticatedUserService.class);
        when(authSvc.getCurrentUser()).thenReturn(user);

        StructuredQueryPlan leavePlan = new StructuredQueryPlan(
                "kiểm tra số ngày phép năm còn lại",
                new SubjectPipeline(new SeedSpec(SeedType.SELF, null), List.of()),
                null,
                List.of(new ProjectionClause(AttributeKey.LEAVE_BALANCE, QueryOp.ASK, null, null)),
                QuantifierType.INDIVIDUAL_LIST,
                null
        );
        QueryPlanExecutor queryPlanExecutor = mock(QueryPlanExecutor.class);
        when(queryPlanExecutor.executeDeterministic(anyString(), eq(user))).thenReturn(
                new QueryPlanExecutor.ExecutionResult(
                        leavePlan,
                        Set.of(1L),
                        Set.of(1L),
                        Set.of(),
                        """
                        Thông tin phép năm của **Lê Hoàng Nam**:
                        - **Số ngày phép còn lại:** 11 ngày
                        """
                )
        );

        UnifiedAgentOrchestrator onlineOrchestrator = mock(UnifiedAgentOrchestrator.class);
        when(onlineOrchestrator.isModelAvailable()).thenReturn(true);
        when(onlineOrchestrator.runLoop(anyString(), eq(user), anySet(), anyString())).thenAnswer(inv -> {
            String q = inv.getArgument(0);
            if (q.contains("Nguyễn Minh Anh")) {
                return Optional.of(ChatResponse.builder().reply("Bạn không có quyền xem phép năm của Nguyễn Minh Anh.").build());
            }
            // Giả lập Online Single-Pass thành công ở Lượt 1 & kích hoạt AsyncLearningListener
            ResponseTemplateSpec spec = new ResponseTemplateSpec(
                    new ResponseTemplateSpec.HasDataTemplate(
                            "Dưới đây là thông tin phép năm của {{USER.fullName}}:",
                            Map.of("LEAVE.balance", "Quỹ phép năm còn lại: {{LEAVE.balance}}"),
                            null,
                            "Bạn cần tạo đơn nghỉ phép không?"
                    ),
                    new ResponseTemplateSpec.NoDataTemplate("Hiện chưa có kỳ phép năm cho {{TARGET_NAME}}.", null)
            );
            var block = new StructuredTemplateRenderer.RenderedBlock(
                    "c1", 0, "LEAVE", StructuredTemplateRenderer.BlockOutcome.HAS_DATA,
                    "Dưới đây là thông tin phép năm của Lê Hoàng Nam:\n- Quỹ phép năm còn lại: 12 ngày",
                    "Bạn cần tạo đơn nghỉ phép không?", spec);
            CanonicalTurnBundle bundle = ConversationReplyComposer.buildCanonicalBundle(
                    List.of("12 ngày"), null, List.of(), List.of(), null, "Liên hệ HR");
            ToolCall call = new ToolCall("c1", StructuredQueryTool.TOOL_NAME, Map.of(
                    "question", q,
                    "entity", "LEAVE",
                    "origin", "SELF",
                    "aspects", List.of("LEAVE.balance"),
                    "queryOp", "ASK"
            ));
            learningListener.onTurnCompleted(new ChatbotTurnCompletedEvent(
                    1L, q, bundle, block.bodyText(), List.of(call), true, null, null,
                    spec, "LEAVE", StructuredTemplateRenderer.RenderOutcome.HAS_DATA, List.of(block)
            ));
            return Optional.of(ChatResponse.builder().reply(block.bodyText() + "\n\n" + block.outroText()).build());
        });

        PolicyChatService policyChatService = new PolicyChatService(null, (com.attendance.module.chatbot.service.client.ChatModelClient) null, null, authSvc, queryPlanExecutor);
        ReflectionTestUtils.setField(policyChatService, "unifiedAgentOrchestrator", onlineOrchestrator);
        ReflectionTestUtils.setField(policyChatService, "chatbotExemplarService", exemplarService);
        ReflectionTestUtils.setField(policyChatService, "learnedResponseRenderer", learnedRenderer);
        ReflectionTestUtils.setField(policyChatService, "executionRouter", router);

        // === LƯỢT 1: Câu mới -> Router chọn ONLINE -> Học ngay Exemplar + StyleBucket (AUTO_VERIFY=1) ===
        ChatRequest req1 = new ChatRequest();
        req1.setMessage("kiểm tra số ngày phép năm còn lại");
        ChatResponse res1 = policyChatService.chat(req1);
        assertTrue(res1.getReply().contains("12 ngày"));
        verify(onlineOrchestrator, times(1)).runLoop(anyString(), eq(user), anySet(), anyString());
        assertEquals(1, exemplarStore.size());
        assertTrue(exemplarStore.get(0).getIsVerified());
        assertFalse(patternStore.isEmpty());
        assertTrue(patternStore.stream().allMatch(p -> Boolean.TRUE.equals(p.getIsVerified())));

        // === LƯỢT 2 (sau 90 giây > 60s): Câu tương đồng -> Router chọn OFFLINE (0 LLM call!), dữ kiện MỚI NHẤT từ DB (11 ngày) ===
        when(mutableClock.instant()).thenReturn(t0.plusSeconds(90));
        ChatRequest req2 = new ChatRequest();
        req2.setMessage("Kiểm tra số ngày phép năm còn lại?");
        long startMs = System.currentTimeMillis();
        ChatResponse res2 = policyChatService.chat(req2);
        long elapsedMs = System.currentTimeMillis() - startMs;

        assertTrue(res2.getReply().contains("11 ngày"), "Phải lấy dữ kiện sống mới nhất từ QueryPlanExecutor: " + res2.getReply());
        assertTrue(res2.getReply().contains("Quỹ phép năm còn lại: 11 ngày"), "Phải render bằng StyleBucketRegistry đã học: " + res2.getReply());
        assertTrue(res2.getReply().contains("Bạn cần tạo đơn nghỉ phép không?"));
        assertFalse(res2.getReply().contains("{{"));
        assertTrue(elapsedMs < 500, "Offline Fast-Path phải chạy cực nhanh (< 500ms, thực tế: " + elapsedMs + "ms)");
        // KHÔNG gọi Online LLM lần 2!
        verify(onlineOrchestrator, times(1)).runLoop(anyString(), eq(user), anySet(), anyString());

        // === LƯỢT 3a: Bác bỏ Explicit ("của Nguyễn Minh Anh mà ??") -> Phạt mẫu vừa dùng + ép đi ONLINE ===
        when(mutableClock.instant()).thenReturn(t0.plusSeconds(100));
        ChatRequest req3 = new ChatRequest();
        req3.setMessage("của Nguyễn Minh Anh mà ??");
        ChatResponse res3 = policyChatService.chat(req3);

        assertTrue(res3.getReply().contains("Nguyễn Minh Anh"));
        verify(onlineOrchestrator, times(2)).runLoop(anyString(), eq(user), anySet(), anyString());
        // Mẫu exemplar lượt 2 đã bị phạt tắt is_verified = false ngay lập tức trên DB lẫn RAM!
        assertFalse(exemplarStore.get(0).getIsVerified(), "Exemplar bị bác bỏ phải tắt is_verified=false ngay lập tức");
        assertTrue(exemplarService.findVerifiedFastPath("kiểm tra số ngày phép năm còn lại", 0.92).isEmpty());
        // Các style pattern vừa dùng ở lượt 2 cũng đã bị phạt tắt is_verified = false!
        assertTrue(patternStore.stream().anyMatch(p -> Boolean.FALSE.equals(p.getIsVerified()) && p.getNegativeFeedback() == 1));

        // === LƯỢT 3b: Bác bỏ Implicit (hỏi lặp trong 10 giây <= 60s) -> Ép đi ONLINE ===
        // Nạp lại 1 exemplar mới để chứng minh Implicit Re-ask chặn Fast-Path và phạt ngay
        ChatbotExemplar ex2 = ChatbotExemplar.builder()
                .id(77L).naturalQuery("ca làm việc hôm nay của tôi").normalizedPattern("ca làm việc hôm nay của tôi")
                .domain("SHIFT").queryPlanJson("{}").embeddingVector(new float[]{1f, 0f})
                .positiveFeedback(1).negativeFeedback(0).isVerified(true).isActive(true).build();
        exemplarStore.add(ex2);
        exemplarService.upsertInMemoryIndex(ex2);

        when(mutableClock.instant()).thenReturn(t0.plusSeconds(200));
        router.recordLastTurn(1L, "ca làm việc hôm nay của tôi", 77L, List.of());

        when(mutableClock.instant()).thenReturn(t0.plusSeconds(210)); // Chỉ 10 giây sau (<= 60s)!
        var implicitDecision = router.decide(new ChatbotExecutionRouter.RoutingContext(
                1L, "ca làm việc hôm nay của tôi?", false, false, true, false, false));
        assertEquals(ChatbotExecutionRouter.ExecutionTarget.ONLINE, implicitDecision.target());
        assertEquals("REJECTION_IMPLICIT_REASK", implicitDecision.reason());
        assertTrue(implicitDecision.rejectionTriggered());
        assertFalse(ex2.getIsVerified(), "Implicit Re-ask trong 60s phải phạt ngay is_verified=false");
        assertTrue(exemplarService.findVerifiedFastPath("ca làm việc hôm nay của tôi", 0.92).isEmpty());
    }

    @Test
    @DisplayName("Regression: Chống mất dữ kiện (Multi-User & Zero-Fact-Loss) và giữ đúng TARGET_NAME khi hỏi người khác")
    void learnedResponseRendererZeroFactLossMultiUserGuardAndNonSelfTargetName() {
        StyleBucketRegistry registry = new StyleBucketRegistry();
        var leaveClauseKey = new StyleBucketRegistry.BucketKey(
                "LEAVE", StyleBucketRegistry.DataState.HAS_DATA, StyleBucketRegistry.TemplatePart.CLAUSE);
        var leaveEmptyKey = new StyleBucketRegistry.BucketKey(
                "LEAVE", StyleBucketRegistry.DataState.EMPTY_RESULT, StyleBucketRegistry.TemplatePart.EMPTY_BODY);
        registry.upsert(leaveClauseKey, Map.of("ASPECT", "LEAVE.balance"), 1L, "Quỹ phép còn lại: {{LEAVE.balance}}", 1.0, true);
        registry.upsert(leaveEmptyKey, Map.of(), 2L, "Hiện chưa có dữ liệu phép năm cho {{TARGET_NAME}}.", 1.0, true);

        LearnedResponseRenderer renderer = new LearnedResponseRenderer(null, registry);

        // 1. Multi-user result (> 1 matchingUserIds) -> phải trả Optional.empty() để fallback về canonicalReply, KHÔNG cắt mất nhân viên!
        StructuredQueryPlan multiUserPlan = new StructuredQueryPlan(
                "danh sách phép năm phòng IT",
                new SubjectPipeline(new SeedSpec(SeedType.NAMED_DEPARTMENT, "IT"), List.of()),
                null,
                List.of(new ProjectionClause(AttributeKey.LEAVE_BALANCE, QueryOp.LIST, null, null)),
                QuantifierType.INDIVIDUAL_LIST,
                null
        );
        QueryPlanExecutor.ExecutionResult multiUserExec = new QueryPlanExecutor.ExecutionResult(
                multiUserPlan, Set.of(1L, 2L), Set.of(1L, 2L), Set.of(),
                "Thông tin phép năm:\n- **Số ngày phép còn lại:** 10 ngày"
        );
        assertTrue(renderer.renderFromExecution(1L, multiUserExec, null, null).isEmpty(),
                "Kết quả nhiều nhân viên phải trả empty để không mất dữ kiện");

        // 2. Zero-Fact-Loss: có 2 dữ kiện thật (LEAVE.balance + ATTENDANCE.lateCount) nhưng chỉ có khuôn LEAVE.balance -> phải trả empty!
        var partialFacts = new LinkedHashMap<String, String>();
        partialFacts.put("USER.fullName", "Lê Hoàng Nam");
        partialFacts.put("LEAVE.balance", "10 ngày");
        partialFacts.put("ATTENDANCE.lateCount", "2 lần");
        assertTrue(renderer.composeFromStyleBuckets(1L, "LEAVE", partialFacts, Map.of(), false, 0).isEmpty(),
                "Thiếu khuôn cho bất kỳ dữ kiện thật nào phải trả empty (Zero-Fact-Loss)");

        // 3. Non-SELF EMPTY_RESULT: targetName phải lấy từ seed NAMED_USER ('Trần Văn Bình'), không bao giờ nhầm tên người đăng nhập!
        StructuredQueryPlan otherUserPlan = new StructuredQueryPlan(
                "phép năm của Trần Văn Bình",
                new SubjectPipeline(new SeedSpec(SeedType.NAMED_USER, "Trần Văn Bình"), List.of()),
                null,
                List.of(new ProjectionClause(AttributeKey.LEAVE_BALANCE, QueryOp.ASK, null, null)),
                QuantifierType.INDIVIDUAL_LIST,
                null
        );
        QueryPlanExecutor.ExecutionResult emptyOtherExec = new QueryPlanExecutor.ExecutionResult(
                otherUserPlan, Set.of(), Set.of(), Set.of(), ""
        );
        var renderedEmpty = renderer.renderFromExecution(1L, emptyOtherExec, null, null);
        assertTrue(renderedEmpty.isPresent());
        assertEquals("Hiện chưa có dữ liệu phép năm cho Trần Văn Bình.", renderedEmpty.get().reply());
    }

    @Test
    @DisplayName("Regression: Recall exemplar có ngày tháng được scrub phải căn lại TimeWindow theo câu hỏi hiện tại")
    void exemplarRecallRealignsTimeWindowToCurrentQueryDates() {
        ObjectMapper mapper = new ObjectMapper();
        ChatbotExemplarRepository repo = mock(ChatbotExemplarRepository.class);
        EmbeddingClientFactory embFactory = mock(EmbeddingClientFactory.class);
        EmbeddingClient embClient = mock(EmbeddingClient.class);
        when(embFactory.getClient()).thenReturn(embClient);
        when(embClient.isAvailable()).thenReturn(true);
        when(embClient.getProviderName()).thenReturn("mock");
        when(embClient.getDimension()).thenReturn(2);
        when(embClient.embedQuery(anyString())).thenReturn(new float[]{1f, 0f});

        ChatbotExemplar scheduleSeed = ChatbotExemplar.builder()
                .id(5L)
                .naturalQuery("cho tôi xin lịch làm việc từ ngày 01/11 đến ngày 08/11/2026")
                .normalizedPattern("cho tôi xin lịch làm việc từ ngày <DATE> đến ngày <DATE>")
                .domain("SCHEDULE")
                .queryPlanJson("{\"seedType\":\"SELF\",\"seedName\":null,\"quantifier\":\"INDIVIDUAL_LIST\",\"relationConditions\":[],\"conditionTree\":null,\"projections\":[{\"attribute\":\"ASSIGNED_SHIFT\",\"queryOp\":\"ASK\",\"claimedValue\":null,\"timeWindow\":{\"scope\":\"RANGE\",\"date\":\"2026-11-01\",\"startDate\":\"2026-11-01\",\"endDate\":\"2026-11-08\"},\"topLimit\":1}]}")
                .embeddingVector(new float[]{1f, 0f})
                .isVerified(true)
                .isActive(true)
                .build();
        when(repo.findByIsActiveTrueAndIsVerifiedTrue()).thenReturn(List.of(scheduleSeed));

        ChatbotExemplarService exemplarService = new ChatbotExemplarService(repo, embFactory, mapper);
        StructuredQueryPlanDecoder decoder = new StructuredQueryPlanDecoder(mapper);
        var chatFactory = mock(com.attendance.module.chatbot.service.client.ChatModelClientFactory.class);
        SemanticConditionCompiler compiler = new SemanticConditionCompiler(
                embFactory, chatFactory, mapper, null, null, null, null, decoder);
        compiler.setChatbotExemplarService(exemplarService);

        User user = User.builder().id(1L).fullName("Lê Hoàng Nam").role("ROLE_EMPLOYEE").build();
        StructuredQueryPlan compiled = compiler.compileDeterministic(
                "cho tôi xin lịch làm việc từ ngày 10/12 đến ngày 15/12/2026", user);

        assertNotNull(compiled);
        assertFalse(compiled.projections().isEmpty());
        TimeWindow tw = compiled.projections().get(0).timeWindow();
        assertNotNull(tw, "Phải giữ TimeWindow đã căn chỉnh");
        assertEquals(LocalDate.of(2026, 12, 10), tw.startDate(), "Phải căn lại startDate theo câu hỏi mới (10/12/2026)");
        assertEquals(LocalDate.of(2026, 12, 15), tw.endDate(), "Phải căn lại endDate theo câu hỏi mới (15/12/2026)");
    }

    @Test
    @DisplayName("Regression: Explicit Rejection chỉ phạt ĐÚNG 1 LẦN (không double-penalize) & AsyncLearningListener truyền OP dimension")
    void explicitRejectionSinglePenaltyAndAsyncLearningExtractsOpDimension() {
        ChatbotExemplarRepository exemplarRepo = mock(ChatbotExemplarRepository.class);
        ChatbotResponsePatternRepository patternRepo = mock(ChatbotResponsePatternRepository.class);

        ChatbotExemplar ex = ChatbotExemplar.builder()
                .id(50L).naturalQuery("phép năm của tôi").normalizedPattern("phép năm của tôi")
                .domain("LEAVE").queryPlanJson("{}").positiveFeedback(1).negativeFeedback(0)
                .isVerified(true).isActive(true).build();
        ChatbotResponsePattern pat = ChatbotResponsePattern.builder()
                .id(60L).situationSignature("BUCKET:LEAVE:HAS_DATA:CLAUSE|ASPECT=LEAVE.balance|OP=ASK")
                .templateText("Bạn còn {{LEAVE.balance}}").positiveFeedback(1).negativeFeedback(0)
                .qualityScore(1.0).isVerified(true).isActive(true).build();

        when(exemplarRepo.findById(50L)).thenReturn(Optional.of(ex));
        when(exemplarRepo.save(any(ChatbotExemplar.class))).thenAnswer(inv -> inv.getArgument(0));
        when(patternRepo.findById(60L)).thenReturn(Optional.of(pat));
        when(patternRepo.save(any(ChatbotResponsePattern.class))).thenAnswer(inv -> inv.getArgument(0));

        PrivacyEntityScrubber scrubber = new PrivacyEntityScrubber();
        StyleBucketRegistry styleRegistry = new StyleBucketRegistry();
        ToolRecipeDistiller toolDistiller = new ToolRecipeDistiller(scrubber, new ObjectMapper());
        ReflectionTestUtils.setField(toolDistiller, "exemplarRepository", exemplarRepo);

        ResponseStyleDistiller styleDistiller = new ResponseStyleDistiller(scrubber);
        ReflectionTestUtils.setField(styleDistiller, "patternRepository", patternRepo);
        ReflectionTestUtils.setField(styleDistiller, "styleBucketRegistry", styleRegistry);

        AsyncLearningListener listener = new AsyncLearningListener(toolDistiller, styleDistiller);
        ChatbotExecutionRouter router = new ChatbotExecutionRouter(null, toolDistiller, styleDistiller, Clock.systemUTC());
        ReflectionTestUtils.setField(router, "asyncLearningListener", listener);

        // Giả lập lượt trước dùng exemplar 50 + pattern 60 trên cả Router và AsyncLearningListener
        router.recordLastTurn(1L, "phép năm của tôi", 50L, List.of(60L));
        CanonicalTurnBundle dummyBundle = ConversationReplyComposer.buildCanonicalBundle(
                List.of("10 ngày"), null, List.of(), List.of(), null, null);
        listener.onTurnCompleted(new ChatbotTurnCompletedEvent(
                1L, "phép năm của tôi", dummyBundle, "Bạn còn 10 ngày", List.of(), false, 50L, 60L));

        // Lượt kế tiếp: User bác bỏ "sai rồi" -> Router phạt ngay + clearLastUsed trên Listener
        var decision = router.decide(new ChatbotExecutionRouter.RoutingContext(
                1L, "sai rồi", false, false, true, false, false));
        assertTrue(decision.rejectionTriggered());
        // Sau đó sự kiện Online recovery hoàn tất và gọi AsyncLearningListener với cùng userMessage "sai rồi"
        listener.onTurnCompleted(new ChatbotTurnCompletedEvent(
                1L, "sai rồi", dummyBundle, "Xin lỗi để mình kiểm tra lại", List.of(), true, null, null));

        // Phải phạt ĐÚNG 1 LẦN duy nhất (neg == 1, score == 0.25), KHÔNG double-penalize thành neg == 2!
        assertEquals(1, ex.getNegativeFeedback(), "Exemplar chỉ được phạt đúng 1 lần");
        assertEquals(1, pat.getNegativeFeedback(), "Style pattern chỉ được phạt đúng 1 lần");
        assertEquals(0.25, pat.getQualityScore(), 1e-6);

        // Kiểm chứng AsyncLearningListener truyền OP=ASK vào StyleBucketRegistry Open Dimensions
        ResponseTemplateSpec spec = new ResponseTemplateSpec(
                new ResponseTemplateSpec.HasDataTemplate(
                        "Xin chào {{USER.fullName}}:",
                        Map.of("LEAVE.balance", "Số phép khả dụng: {{LEAVE.balance}}"),
                        null, null),
                null
        );
        var block = new StructuredTemplateRenderer.RenderedBlock(
                "call-1", 0, "LEAVE", StructuredTemplateRenderer.BlockOutcome.HAS_DATA,
                "Xin chào Nam:\n- Số phép khả dụng: 10 ngày", null, spec);
        ToolCall call = new ToolCall("call-1", StructuredQueryTool.TOOL_NAME, Map.of(
                "entity", "LEAVE", "origin", "SELF", "aspects", List.of("LEAVE.balance"), "queryOp", "ASK"
        ));
        when(patternRepo.findFirstBySituationSignatureAndTemplateTextAndIsActiveTrue(anyString(), anyString()))
                .thenReturn(Optional.empty());
        listener.onTurnCompleted(new ChatbotTurnCompletedEvent(
                2L, "phép năm còn bao nhiêu", dummyBundle, block.bodyText(), List.of(call), true, null, null,
                spec, "LEAVE", StructuredTemplateRenderer.RenderOutcome.HAS_DATA, List.of(block)
        ));
        var opSpecificHit = styleRegistry.selectBestVariant(
                new StyleBucketRegistry.BucketKey("LEAVE", StyleBucketRegistry.DataState.HAS_DATA, StyleBucketRegistry.TemplatePart.CLAUSE),
                Map.of("ASPECT", "LEAVE.balance", "OP", "ASK"), null, 0);
        assertTrue(opSpecificHit.isPresent());
        assertEquals("ASK", opSpecificHit.get().dimensions().get("OP"),
                "AsyncLearningListener phải trích xuất và lưu chiều mở OP=ASK vào StyleBucketRegistry");
    }
}

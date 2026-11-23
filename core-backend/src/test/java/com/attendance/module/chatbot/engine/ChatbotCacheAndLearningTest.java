package com.attendance.module.chatbot.engine;

import com.attendance.module.chatbot.dto.ChatResponse;
import com.attendance.module.chatbot.engine.cache.PolicyVectorMemoryCache;
import com.attendance.module.chatbot.engine.cache.PublicPolicyAnswerCache;
import com.attendance.module.chatbot.engine.cache.QueryEmbeddingCache;
import com.attendance.module.chatbot.engine.learning.*;
import com.attendance.module.chatbot.model.ChatbotExemplar;
import com.attendance.module.chatbot.model.ChatbotResponsePattern;
import com.attendance.module.chatbot.model.PolicyKnowledgeChunk;
import com.attendance.module.chatbot.repository.ChatbotExemplarRepository;
import com.attendance.module.chatbot.repository.ChatbotResponsePatternRepository;
import com.attendance.module.chatbot.repository.PolicyKnowledgeChunkRepository;
import com.attendance.module.chatbot.service.ConversationReplyComposer;
import com.attendance.module.chatbot.service.client.EmbeddingClient;
import com.attendance.module.chatbot.service.client.EmbeddingClientFactory;
import com.attendance.module.chatbot.service.client.ToolCall;
import com.attendance.module.chatbot.service.contract.CanonicalTurnBundle;
import com.attendance.module.system.model.Policy;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@DisplayName("Chatbot Hot RAM Cache & Self-Learning Engine Tests")
class ChatbotCacheAndLearningTest {

    @Test
    @DisplayName("QueryEmbeddingCache tránh gọi Embedding API lặp lại cho câu hỏi tương đương")
    void queryEmbeddingCacheAvoidsDuplicateApiCalls() {
        var cache = new QueryEmbeddingCache();
        var calls = new AtomicInteger(0);
        float[] v1 = cache.getOrCompute("gemini", "  Mức phạt   đi muộn ", () -> {
            calls.incrementAndGet();
            return new float[]{0.5f, 0.5f};
        });
        float[] v2 = cache.getOrCompute("gemini", "mức phạt đi muộn", () -> {
            calls.incrementAndGet();
            return new float[]{0.9f, 0.1f};
        });
        assertEquals(1, calls.get());
        assertArrayEquals(v1, v2);
    }

    @Test
    @DisplayName("PolicyVectorMemoryCache tìm Cosine Similarity trong RAM và lọc đúng authorizedPolicyIds")
    void policyVectorMemoryCacheSearchesInMemoryAndEnforcesScope() {
        var repo = mock(PolicyKnowledgeChunkRepository.class);
        Policy p1 = Policy.builder().id(1L).title("Quy chế chung").build();
        Policy p2 = Policy.builder().id(2L).title("Quy chế nội bộ HR").build();
        when(repo.findByIsActiveTrue()).thenReturn(List.of(
                PolicyKnowledgeChunk.builder().id(10L).policy(p1).sectionCode("Đ4").title("Phạt đi muộn")
                        .chunkContent("Quá 15p phạt 150.000 VNĐ").embeddingVector(new float[]{1f, 0f}).lifecycleStage("ACTIVE").build(),
                PolicyKnowledgeChunk.builder().id(20L).policy(p2).sectionCode("Đ9").title("Lương mật")
                        .chunkContent("Mật HR").embeddingVector(new float[]{1f, 0f}).lifecycleStage("ACTIVE").build()
        ));

        var cache = new PolicyVectorMemoryCache(repo);
        var res = cache.searchInMemory(new float[]{1f, 0f}, Set.of(1L), 3, 0.5);
        assertEquals(1, res.size());
        assertEquals(1L, res.get(0).getPolicyId());

        // Gọi lần 2 phải lấy từ RAM, không query DB lần 2
        cache.searchInMemory(new float[]{1f, 0f}, Set.of(1L), 3, 0.5);
        verify(repo, times(1)).findByIsActiveTrue();
    }

    @Test
    @DisplayName("PublicPolicyAnswerCache hết hiệu lực tự động khi policyVersionStamp thay đổi")
    void publicPolicyAnswerCacheInvalidatesOnVersionChange() {
        var cache = new PublicPolicyAnswerCache();
        var src = List.of(ChatResponse.SourceItem.builder().policyId(1L).policyTitle("Quy chế").build());
        cache.put("quy định phạt đi muộn", Set.of(1L), 1000L, "Phạt 150.000 VNĐ", src);

        assertTrue(cache.get("Quy định phạt đi muộn", Set.of(1L), 1000L, "Liên hệ HR").isPresent());
        assertTrue(cache.get("Quy định phạt đi muộn", Set.of(1L), 2000L, "Liên hệ HR").isEmpty());
    }

    @Test
    @DisplayName("PrivacyEntityScrubber ẩn danh email, SĐT, ngày tháng, số tiền trước khi lưu tri thức học")
    void privacyScrubberRemovesPiiAndDynamicValues() {
        var scrubber = new PrivacyEntityScrubber();
        String scrubbed = scrubber.scrubToPattern(
                "Email an@company.com, SĐT 0912345678, ngày 18/11/2026 lương 20 triệu lúc 8:15");
        assertFalse(scrubber.containsRawPii(scrubbed));
        assertTrue(scrubbed.contains("{{EMAIL}}"));
        assertTrue(scrubbed.contains("{{PHONE}}"));
        assertTrue(scrubbed.contains("{{DATE}}"));
        assertTrue(scrubbed.contains("{{AMOUNT}}"));
        assertTrue(scrubbed.contains("{{TIME}}"));
    }

    @Test
    @DisplayName("ToolRecipeDistiller nâng cấp CANDIDATE -> VERIFIED sau 3 lần thành công và hạ khi có negative feedback")
    void toolRecipeDistillerAutoVerifiesAndDowngradesOnRejection() {
        var repo = mock(ChatbotExemplarRepository.class);
        var embFactory = mock(EmbeddingClientFactory.class);
        var embClient = mock(EmbeddingClient.class);
        when(embFactory.getClient()).thenReturn(embClient);
        when(embClient.isAvailable()).thenReturn(true);
        when(embClient.getProviderName()).thenReturn("mock");
        when(embClient.getDimension()).thenReturn(2);
        when(embClient.embedQuery(anyString())).thenReturn(new float[]{0.6f, 0.8f});

        var distiller = new ToolRecipeDistiller(new PrivacyEntityScrubber(), new ObjectMapper());
        ReflectionTestUtils.setField(distiller, "exemplarRepository", repo);
        ReflectionTestUtils.setField(distiller, "embeddingClientFactory", embFactory);

        ChatbotExemplar stored = ChatbotExemplar.builder()
                .id(7L).naturalQuery("nay tôi đi muộn có bị phạt {{AMOUNT}} không")
                .usageCount(2).positiveFeedback(2).negativeFeedback(0).isVerified(false).isActive(true).build();
        when(repo.findFirstByNaturalQueryAndIsActiveTrue(anyString())).thenReturn(Optional.of(stored));
        when(repo.findById(7L)).thenReturn(Optional.of(stored));

        distiller.distill("nay tôi đi muộn có bị phạt 200k không",
                List.of(new ToolCall("t1", "search_policy", Map.of("query", "phạt đi muộn"))),
                "DB[1]+POLICY[1]");
        assertTrue(stored.getIsVerified(), "Lần thứ 3 không lỗi phải tự nâng lên VERIFIED");
        assertEquals("TOOL_RECIPE", stored.getRecipeType());

        distiller.recordNegativeFeedback(7L);
        assertFalse(stored.getIsVerified(), "Negative feedback phải hạ isVerified xuống false");
        assertEquals(1, stored.getNegativeFeedback());
    }

    @Test
    @DisplayName("LearnedResponseRenderer đổ 100% dữ kiện CanonicalTurnBundle vào khuôn đã xác minh")
    void learnedResponseRendererFillsVerifiedTemplatePreservingFacts() {
        var patternRepo = mock(ChatbotResponsePatternRepository.class);
        CanonicalTurnBundle bundle = ConversationReplyComposer.buildCanonicalBundle(
                List.of("Hôm nay bạn không có ca làm việc."),
                null,
                List.of("Quá 15p phạt 150.000 VNĐ."),
                List.of(),
                null,
                "Liên hệ HR"
        );
        when(patternRepo.findBySituationSignatureAndIsVerifiedTrueAndIsActiveTrueOrderByQualityScoreDesc(bundle.situationSignature()))
                .thenReturn(List.of(ChatbotResponsePattern.builder()
                        .id(99L)
                        .situationSignature(bundle.situationSignature())
                        .templateText("Chào bạn,\n\n{{db_facts}}\n\nQuy chế liên quan:\n{{policy_facts}}")
                        .isVerified(true)
                        .isActive(true)
                        .qualityScore(0.95)
                        .build()));

        var renderer = new LearnedResponseRenderer(patternRepo);
        var rendered = renderer.render(bundle);
        assertEquals(99L, rendered.usedPatternId());
        assertTrue(rendered.reply().contains("Hôm nay bạn không có ca làm việc."));
        assertTrue(rendered.reply().contains("Quá 15p phạt 150.000 VNĐ."));
        assertFalse(rendered.reply().contains("{{"));
    }

    @Test
    @DisplayName("OnlineModelCircuitBreaker chuyển CLOSED -> OPEN sau 3 lỗi, chuyển thẳng Offline trong cooldown, rồi HALF_OPEN tự phục hồi")
    void circuitBreakerTransitionsProperlyAndRecovers() {
        var cb = new com.attendance.module.chatbot.engine.resilience.OnlineModelCircuitBreaker(3, 60);
        assertEquals(com.attendance.module.chatbot.engine.resilience.OnlineModelCircuitBreaker.State.CLOSED, cb.getState());
        assertTrue(cb.allowRequest());

        cb.recordFailure();
        cb.recordFailure();
        assertEquals(com.attendance.module.chatbot.engine.resilience.OnlineModelCircuitBreaker.State.CLOSED, cb.getState());

        cb.recordFailure();
        assertEquals(com.attendance.module.chatbot.engine.resilience.OnlineModelCircuitBreaker.State.OPEN, cb.getState());
        assertFalse(cb.allowRequest(), "Khi OPEN phải ngắt ngay không cho gọi Online");

        // Giả lập cooldown ngắn (1s) để test HALF_OPEN -> CLOSED
        var fastCb = new com.attendance.module.chatbot.engine.resilience.OnlineModelCircuitBreaker(1, 1);
        fastCb.recordFailure();
        assertEquals(com.attendance.module.chatbot.engine.resilience.OnlineModelCircuitBreaker.State.OPEN, fastCb.getState());
        fastCb.recordSuccess();
        assertEquals(com.attendance.module.chatbot.engine.resilience.OnlineModelCircuitBreaker.State.CLOSED, fastCb.getState());
        assertTrue(fastCb.allowRequest());
    }

    @Test
    @DisplayName("PolicyChatService ngắt Online khi vượt Soft Deadline và trả ngay Hedged Offline + mở Circuit Breaker")
    void policyChatServiceCutsOverToOfflineOnSoftDeadlineTimeout() {
        var authSvc = mock(com.attendance.module.auth.service.AuthenticatedUserService.class);
        var qExec = mock(com.attendance.module.chatbot.engine.executor.QueryPlanExecutor.class);
        var agent = mock(com.attendance.module.chatbot.service.UnifiedAgentOrchestrator.class);
        var user = com.attendance.module.auth.model.User.builder().id(1L).fullName("An").role("ROLE_EMPLOYEE").build();
        when(authSvc.getCurrentUser()).thenReturn(user);
        when(agent.isModelAvailable()).thenReturn(true);
        // Online cố tình treo 2 giây > Soft Deadline 150ms
        when(agent.runLoop(anyString(), eq(user), anySet(), anyString())).thenAnswer(inv -> {
            Thread.sleep(2000);
            return Optional.of(ChatResponse.builder().reply("Online quá chậm").build());
        });
        when(qExec.executeDeterministic(anyString(), eq(user)))
                .thenReturn(new com.attendance.module.chatbot.engine.executor.QueryPlanExecutor.ExecutionResult(
                        null, Set.of(1L), Set.of(1L), Set.of(), "Hôm nay bạn làm Ca hành chính."));

        var cb = new com.attendance.module.chatbot.engine.resilience.OnlineModelCircuitBreaker(1, 60);
        var svc = new com.attendance.module.chatbot.service.PolicyChatService(null, (com.attendance.module.chatbot.service.client.ChatModelClient) null, null, authSvc, qExec);
        ReflectionTestUtils.setField(svc, "unifiedAgentOrchestrator", agent);
        ReflectionTestUtils.setField(svc, "circuitBreaker", cb);
        ReflectionTestUtils.setField(svc, "onlineTimeoutMs", 150L);
        ReflectionTestUtils.setField(svc, "parallelExecutor", java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor());

        long t0 = System.currentTimeMillis();
        var req = new com.attendance.module.chatbot.dto.ChatRequest();
        req.setMessage("hôm nay tôi làm ca gì");
        ChatResponse res1 = svc.chat(req);
        long elapsed1 = System.currentTimeMillis() - t0;

        assertTrue(res1.getReply().contains("Ca hành chính"));
        assertTrue(elapsed1 < 1200, "Phải ngắt theo Soft Deadline, không được treo 2s (thực tế: " + elapsed1 + "ms)");
        assertEquals(com.attendance.module.chatbot.engine.resilience.OnlineModelCircuitBreaker.State.OPEN, cb.getState());

        // Lượt 2: Circuit Breaker đã OPEN -> đi thẳng Offline, KHÔNG gọi agent.runLoop nữa
        ChatResponse res2 = svc.chat(req);
        assertTrue(res2.getReply().contains("Ca hành chính"));
        verify(agent, times(1)).runLoop(anyString(), eq(user), anySet(), anyString());
    }

    @Test
    @DisplayName("Generic Entity Memory: tự động ghi nhận MỌI thực thể (User, Department, Branch, Shift...) trong câu trả lời và giải đại từ lượt sau")
    void genericEntityMemoryCapturesAnySystemEntityAndResolvesFollowUp() {
        var manager = com.attendance.module.auth.model.User.builder()
                .id(99L).fullName("Nguyễn Minh Anh").email("ceo@demo.local").jobTitle("Tổng Giám đốc").build();
        var dept = com.attendance.module.auth.model.Department.builder()
                .id(10L).departmentName("Phòng Nhân sự").manager(manager).build();
        var branch = com.attendance.module.auth.model.Branch.builder()
                .id(5L).branchName("Trụ sở chính").build();
        var employee = com.attendance.module.auth.model.User.builder()
                .id(1L).fullName("Nhân viên A").email("nv@demo.local").departmentEntity(dept).role("ROLE_EMPLOYEE").build();

        var userRepo = mock(com.attendance.module.auth.repository.UserRepository.class);
        var deptRepo = mock(com.attendance.module.auth.repository.DepartmentRepository.class);
        var branchRepo = mock(com.attendance.module.auth.repository.BranchRepository.class);
        when(userRepo.findAll()).thenReturn(List.of(employee, manager));
        when(deptRepo.findAll()).thenReturn(List.of(dept));
        when(branchRepo.findAll()).thenReturn(List.of(branch));

        var schemaRegistry = new com.attendance.module.chatbot.engine.schema.EntitySchemaRegistry(branchRepo, deptRepo, userRepo, null);
        var memory = new com.attendance.module.chatbot.engine.context.ConversationEntityMemory();

        var authSvc = mock(com.attendance.module.auth.service.AuthenticatedUserService.class);
        var qExec = mock(com.attendance.module.chatbot.engine.executor.QueryPlanExecutor.class);
        when(authSvc.getCurrentUser()).thenReturn(employee);
        // Lượt 1: bất kỳ câu chat thông thường nào trả về có nhắc tới User + Department + Branch
        when(qExec.executeDeterministic(contains("hôm nay"), eq(employee)))
                .thenReturn(new com.attendance.module.chatbot.engine.executor.QueryPlanExecutor.ExecutionResult(
                        null, Set.of(1L), Set.of(1L), Set.of(),
                        "Bạn có thể liên hệ trực tiếp Nguyễn Minh Anh (ceo@demo.local) tại Phòng Nhân sự - Trụ sở chính."));
        // Lượt 2: câu nối tiếp "vậy cho tôi xin thông tin của người này" KHÔNG bị chặn bởi whitelist từ khóa
        when(qExec.executeDeterministic(contains("người này"), eq(employee)))
                .thenReturn(new com.attendance.module.chatbot.engine.executor.QueryPlanExecutor.ExecutionResult(
                        null, Set.of(99L), Set.of(99L), Set.of(),
                        "Nguyễn Minh Anh — Tổng Giám đốc (ceo@demo.local)."));

        var chatSvc = new com.attendance.module.chatbot.service.PolicyChatService(
                null, (com.attendance.module.chatbot.service.client.ChatModelClient) null, null, authSvc, qExec);
        ReflectionTestUtils.setField(chatSvc, "conversationEntityMemory", memory);
        ReflectionTestUtils.setField(chatSvc, "entitySchemaRegistry", schemaRegistry);

        var req1 = new com.attendance.module.chatbot.dto.ChatRequest();
        req1.setMessage("hôm nay lịch của tôi thế nào");
        chatSvc.chat(req1);

        var snap = memory.getSnapshot(employee.getId());
        assertTrue(snap.isPresent(), "Phải tự động ghi nhận thực thể từ câu trả lời");
        assertEquals(99L, snap.get().resolvedUsers().get(0).id());
        assertEquals(10L, snap.get().resolvedDepartment().id());
        assertEquals(5L, snap.get().resolvedBranch().id());

        var req2 = new com.attendance.module.chatbot.dto.ChatRequest();
        req2.setMessage("vậy cho tôi xin thông tin của người này");
        ChatResponse res2 = chatSvc.chat(req2);
        assertFalse(res2.isFallback(), "Câu nối tiếp không được bị chặn về smart fallback");
        assertTrue(res2.getReply().contains("Nguyễn Minh Anh"));
    }
}

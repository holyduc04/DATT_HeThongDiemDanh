package com.attendance.module.chatbot.service;

import com.attendance.module.auth.model.User;
import com.attendance.module.chatbot.engine.cache.PolicyVectorMemoryCache;
import com.attendance.module.chatbot.engine.tool.PolicySearchTool;
import com.attendance.module.chatbot.engine.tool.ToolExecutionContext;
import com.attendance.module.chatbot.model.PolicyKnowledgeChunk;
import com.attendance.module.chatbot.repository.PolicyKnowledgeChunkRepository;
import com.attendance.module.chatbot.service.client.EmbeddingClient;
import com.attendance.module.chatbot.service.client.EmbeddingClientFactory;
import com.attendance.module.chatbot.service.client.MockEmbeddingClient;
import com.attendance.module.system.model.Policy;
import com.attendance.module.system.model.PolicyVisibility;
import com.attendance.module.system.repository.PolicyRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PolicyEmbeddingServiceTest {

    @Mock
    private PolicyRepository policyRepository;

    @Mock
    private PolicyKnowledgeChunkRepository chunkRepository;

    @Mock
    private EmbeddingClientFactory clientFactory;

    private final EmbeddingClient mockClient = new MockEmbeddingClient();
    private final PolicyChunkingService chunkingService = new PolicyChunkingService();
    private PolicyEmbeddingService service;

    @BeforeEach
    void setUp() {
        when(clientFactory.getClient()).thenReturn(mockClient);
        service = new PolicyEmbeddingService(policyRepository, chunkRepository, chunkingService, clientFactory);
    }

    @Test
    @DisplayName("Nên index chính sách thành công và lưu chunks vào repository")
    void shouldIndexPolicySuccessfully() {
        Policy policy = Policy.builder()
                .id(1L)
                .title("Quy chế Đi muộn")
                .content("## Điều 1. Quy định đi muộn\nĐi muộn quá 5 phút bị phạt 50.000 VNĐ.")
                .visibility(PolicyVisibility.PUBLIC)
                .isActive(true)
                .build();

        when(chunkRepository.findByPolicyIdAndContentHash(eq(1L), anyString())).thenReturn(Optional.empty());

        int count = service.indexPolicy(policy);

        assertEquals(1, count);
        verify(chunkRepository, times(1)).saveAll(anyList());
    }

    @Test
    @DisplayName("Nên thực thi bảo mật RBAC: chỉ tìm kiếm các chunks thuộc policy_id được cấp quyền")
    void shouldEnforceRbacDocumentLevelSecurity() {
        Policy publicPolicy = Policy.builder().id(10L).title("Quy chế Công khai").build();

        float[] v1 = mockClient.embedDocument("Nội dung công khai về đi muộn và ân hạn 5 phút");

        PolicyKnowledgeChunk chunkPublic = PolicyKnowledgeChunk.builder()
                .id(101L)
                .policy(publicPolicy)
                .sectionCode("DIEU_1")
                .title("Điều 1. Đi muộn")
                .chunkContent("Nội dung công khai về đi muộn và ân hạn 5 phút")
                .embeddingVector(v1)
                .isActive(true)
                .build();

        Set<Long> authorizedIds = Set.of(10L);

        when(chunkRepository.findByPolicyIdInAndIsActiveTrue(authorizedIds))
                .thenReturn(List.of(chunkPublic));

        List<PolicyEmbeddingService.ScoredChunk> results =
                service.searchRelevantChunks("đi muộn có bị phạt không", authorizedIds, 5, 0.0);

        assertFalse(results.isEmpty(), "Kết quả tìm kiếm không được rỗng");
        assertEquals(101L, results.get(0).getChunkId());
        assertEquals(10L, results.get(0).getPolicyId());
        assertTrue(results.get(0).getScore() > 0.0, "Score tương đồng phải dương do có chung từ khóa 'đi muộn'");

        verify(chunkRepository).findByPolicyIdInAndIsActiveTrue(authorizedIds);
    }

    @Test
    @DisplayName("Nên trả về rỗng ngay lập tức khi danh sách policy_id được cấp quyền là rỗng")
    void shouldReturnEmptyWhenAuthorizedIdsEmpty() {
        List<PolicyEmbeddingService.ScoredChunk> results =
                service.searchRelevantChunks("câu hỏi", Collections.emptySet(), 5, 0.0);

        assertTrue(results.isEmpty());
        verifyNoInteractions(chunkRepository);
    }

    @Test
    @DisplayName("Hybrid Score (0.80*cosine + 0.20*lexical): cứu câu hỏi liên quan có cosine sát ngưỡng và không gây false positive cho câu ngoài quy chế (cả DB lẫn RAM cache)")
    void hybridScoreBoostsRelevantQueriesWithoutFalsePositives() {
        String title = "Quy chế Chấm công & Đi muộn";
        String content = "1. Nhân viên có thể đến muộn tối đa 15 phút. Nếu quá 15 phút sẽ bị phạt 150.000 đồng.";

        // 1. Câu hỏi cùng chủ đề: "quy chế về việc đi muộn thì như nào" -> token có nghĩa {"quy", "che", "di", "muon"} trùng 4/4 (1.0)
        double relevantLexical = PolicyEmbeddingService.computeLexicalOverlap(
                "quy chế về việc đi muộn thì như nào", title, content);
        assertEquals(1.0, relevantLexical, 0.001, "Tất cả token có nghĩa phải khớp tiêu đề/nội dung chunk");
        double relevantHybrid = PolicyEmbeddingService.computeHybridScore(
                "quy chế về việc đi muộn thì như nào", 0.50, title, content);
        assertEquals(0.60, relevantHybrid, 0.001, "0.80 * 0.50 + 0.20 * 1.0 = 0.60 >= 0.55");

        // 2. Câu hỏi ngoài quy chế: "công ty có hỗ trợ gửi xe máy miễn phí không" -> không gây false positive
        double outOfPolicyLexical = PolicyEmbeddingService.computeLexicalOverlap(
                "công ty có hỗ trợ gửi xe máy miễn phí không", title, content);
        assertTrue(outOfPolicyLexical < 0.20, "Câu hỏi gửi xe máy không được có lexical overlap cao: " + outOfPolicyLexical);
        double outOfPolicyHybrid = PolicyEmbeddingService.computeHybridScore(
                "công ty có hỗ trợ gửi xe máy miễn phí không", 0.25, title, content);
        assertTrue(outOfPolicyHybrid < 0.30, "Câu ngoài quy chế phải rớt xa dưới cả ngưỡng mềm 0.38: " + outOfPolicyHybrid);

        // 3. Kiểm chứng PolicyVectorMemoryCache trên RAM dùng chung công thức Hybrid Score
        Policy policy = Policy.builder().id(35L).title(title).build();
        PolicyKnowledgeChunk chunk = PolicyKnowledgeChunk.builder()
                .id(35L)
                .policy(policy)
                .sectionCode("DIEU_1")
                .title(title)
                .chunkContent(content)
                .embeddingVector(new float[]{1.0f, 0.0f})
                .lifecycleStage("ACTIVE")
                .isActive(true)
                .build();
        when(chunkRepository.findByIsActiveTrue()).thenReturn(List.of(chunk));

        // Vector có cosine = 0.50 với [1, 0] -> [0.5, sqrt(0.75)]
        float[] queryVecCos050 = new float[]{0.5f, (float) Math.sqrt(0.75)};
        PolicyVectorMemoryCache ramCache = new PolicyVectorMemoryCache(chunkRepository);

        var ramHit = ramCache.searchInMemory("quy chế về việc đi muộn thì như nào", queryVecCos050, Set.of(35L), 3, 0.55);
        assertEquals(1, ramHit.size(), "RAM cache phải trả về chunk khi Hybrid Score (0.60) >= 0.55");
        assertEquals(0.60, ramHit.get(0).getScore(), 0.01);

        var ramNoFalsePositive = ramCache.searchInMemory("thời tiết hôm nay ở Hà Nội thế nào", queryVecCos050, Set.of(35L), 3, 0.55);
        assertTrue(ramNoFalsePositive.isEmpty(), "Câu ngoài quy chế (lexical=0, hybrid=0.40) không được vượt ngưỡng Offline 0.55");

        // Edge case: danh sách policyId trùng lặp không được trả trùng chunk và topK <= 0 trả rỗng an toàn
        var ramDedup = ramCache.searchInMemory("quy chế về việc đi muộn thì như nào", queryVecCos050, List.of(35L, 35L), 3, 0.55);
        assertEquals(1, ramDedup.size(), "RAM cache phải khử trùng lặp authorizedPolicyIds");
        assertTrue(ramCache.searchInMemory("quy chế về việc đi muộn thì như nào", queryVecCos050, Set.of(35L), 0, 0.55).isEmpty());
    }

    @Test
    @DisplayName("PolicySearchTool 2 tầng: Tầng 1 (0.55) trả trực tiếp; chỉ khi Tầng 1 rỗng mới tìm Tầng 2 (0.38) kèm header cảnh báo Judge")
    void policySearchToolTwoTierWithJudgeWarningHeader() {
        PolicyEmbeddingService mockEmbedding = mock(PolicyEmbeddingService.class);
        PolicyRepository mockPolicyRepo = mock(PolicyRepository.class);
        PolicySearchTool tool = new PolicySearchTool();
        ReflectionTestUtils.setField(tool, "embeddingService", mockEmbedding);
        ReflectionTestUtils.setField(tool, "policyRepository", mockPolicyRepo);

        Policy policy = Policy.builder().id(35L).title("Quy định chấm công").build();
        when(mockPolicyRepo.findAllById(any())).thenReturn(List.of(policy));

        PolicyEmbeddingService.ScoredChunk chunk = PolicyEmbeddingService.ScoredChunk.builder()
                .chunkId(35L)
                .policyId(35L)
                .sectionCode("1")
                .title("Quy định đi muộn")
                .content("1. Nhân viên có thể đến muộn tối đa 15 phút. Nếu quá 15 phút sẽ bị phạt 150.000 đồng.")
                .score(0.45)
                .build();

        User user = User.builder().id(1L).fullName("Nhân viên A").role("ROLE_EMPLOYEE").build();

        // Case 1: Tầng 1 (0.55) rỗng -> rơi xuống Tầng 2 (0.38) -> bắt buộc có header [CANDIDATE_MATCHES ...]
        when(mockEmbedding.searchRelevantChunks(eq("thời gian ân hạn đầu ca là bao nhiêu"), eq(Set.of(35L)), eq(3), eq(0.55)))
                .thenReturn(Collections.emptyList());
        when(mockEmbedding.searchRelevantChunks(eq("thời gian ân hạn đầu ca là bao nhiêu"), eq(Set.of(35L)), eq(3), eq(0.38)))
                .thenReturn(List.of(chunk));

        ToolExecutionContext ctxTier2 = new ToolExecutionContext(user, java.time.LocalDate.now(), Set.of(35L), null);
        String tier2Output = tool.execute(ctxTier2, Map.of("query", "thời gian ân hạn đầu ca là bao nhiêu"));
        assertTrue(tier2Output.startsWith(PolicySearchTool.CANDIDATE_MATCHES_HEADER),
                "Kết quả Tầng 2 phải mở đầu bằng header cảnh báo Judge: " + tier2Output);
        assertTrue(tier2Output.contains("đến muộn tối đa 15 phút"));
        assertTrue(ctxTier2.getPolicyChunkBlocks().isEmpty(),
                "Kết quả Tầng 2 chưa qua LLM Judge không được ghi vào policyChunkBlocks fallback");
        assertTrue(ctxTier2.getCollectedSources().isEmpty(),
                "Kết quả Tầng 2 chưa qua LLM Judge không được gắn source trích dẫn trước khi Judge duyệt");
        verify(mockEmbedding).searchRelevantChunks("thời gian ân hạn đầu ca là bao nhiêu", Set.of(35L), 3, 0.38);

        // Case 2: Tầng 1 (0.55) có kết quả -> trả trực tiếp KHÔNG có header cảnh báo và KHÔNG gọi Tầng 2
        when(mockEmbedding.searchRelevantChunks(eq("đi muộn quá bao nhiêu phút thì bị phạt"), eq(Set.of(35L)), eq(3), eq(0.55)))
                .thenReturn(List.of(chunk));

        ToolExecutionContext ctxTier1 = new ToolExecutionContext(user, java.time.LocalDate.now(), Set.of(35L), null);
        String tier1Output = tool.execute(ctxTier1, Map.of("query", "đi muộn quá bao nhiêu phút thì bị phạt"));
        assertFalse(tier1Output.contains("CANDIDATE_MATCHES"),
                "Kết quả Tầng 1 (0.55) không được gắn header cảnh báo mềm: " + tier1Output);
        assertTrue(tier1Output.contains("150.000 đồng"));
        assertEquals(1, ctxTier1.getPolicyChunkBlocks().size(), "Kết quả Tầng 1 (0.55) phải ghi vào policyChunkBlocks");
        assertEquals(1, ctxTier1.getCollectedSources().size(), "Kết quả Tầng 1 (0.55) phải ghi vào collectedSources");
        verify(mockEmbedding, never()).searchRelevantChunks("đi muộn quá bao nhiêu phút thì bị phạt", Set.of(35L), 3, 0.38);

        // Case 3: Cả Tầng 1 và Tầng 2 đều rỗng -> trả NO_POLICY_MATCH
        when(mockEmbedding.searchRelevantChunks(eq("công ty có hỗ trợ gửi xe máy không"), eq(Set.of(35L)), eq(3), eq(0.55)))
                .thenReturn(Collections.emptyList());
        when(mockEmbedding.searchRelevantChunks(eq("công ty có hỗ trợ gửi xe máy không"), eq(Set.of(35L)), eq(3), eq(0.38)))
                .thenReturn(Collections.emptyList());

        ToolExecutionContext ctxEmpty = new ToolExecutionContext(user, java.time.LocalDate.now(), Set.of(35L), null);
        String emptyOutput = tool.execute(ctxEmpty, Map.of("query", "công ty có hỗ trợ gửi xe máy không"));
        assertTrue(emptyOutput.startsWith("NO_POLICY_MATCH:"), "Khi cả 2 tầng đều rỗng phải trả NO_POLICY_MATCH: " + emptyOutput);
    }
}

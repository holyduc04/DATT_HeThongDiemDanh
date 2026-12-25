package com.attendance.module.chatbot.service;

import com.attendance.module.auth.model.User;
import com.attendance.module.chatbot.engine.cache.PolicyVectorMemoryCache;
import com.attendance.module.chatbot.engine.tool.PolicySearchTool;
import com.attendance.module.chatbot.engine.tool.ToolExecutionContext;
import com.attendance.module.chatbot.model.PolicyKnowledgeChunk;
import com.attendance.module.chatbot.repository.PolicyKnowledgeChunkRepository;
import com.attendance.module.chatbot.service.client.ChatModelClient;
import com.attendance.module.chatbot.service.client.ChatModelClientFactory;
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
        when(mockEmbedding.searchRelevantChunks(eq("thời gian ân hạn đầu ca là bao nhiêu"), eq(Set.of(35L)), eq(PolicySearchTool.TOP_K), eq(0.55)))
                .thenReturn(Collections.emptyList());
        when(mockEmbedding.searchRelevantChunks(eq("thời gian ân hạn đầu ca là bao nhiêu"), eq(Set.of(35L)), eq(PolicySearchTool.TOP_K), eq(0.38)))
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
        verify(mockEmbedding).searchRelevantChunks("thời gian ân hạn đầu ca là bao nhiêu", Set.of(35L), PolicySearchTool.TOP_K, 0.38);

        // Case 2: Tầng 1 (0.55) có kết quả -> trả trực tiếp KHÔNG có header cảnh báo và KHÔNG gọi Tầng 2
        when(mockEmbedding.searchRelevantChunks(eq("đi muộn quá bao nhiêu phút thì bị phạt"), eq(Set.of(35L)), eq(PolicySearchTool.TOP_K), eq(0.55)))
                .thenReturn(List.of(chunk));

        ToolExecutionContext ctxTier1 = new ToolExecutionContext(user, java.time.LocalDate.now(), Set.of(35L), null);
        String tier1Output = tool.execute(ctxTier1, Map.of("query", "đi muộn quá bao nhiêu phút thì bị phạt"));
        assertFalse(tier1Output.contains("CANDIDATE_MATCHES"),
                "Kết quả Tầng 1 (0.55) không được gắn header cảnh báo mềm: " + tier1Output);
        assertTrue(tier1Output.contains("150.000 đồng"));
        assertEquals(1, ctxTier1.getPolicyChunkBlocks().size(), "Kết quả Tầng 1 (0.55) phải ghi vào policyChunkBlocks");
        assertEquals(1, ctxTier1.getCollectedSources().size(), "Kết quả Tầng 1 (0.55) phải ghi vào collectedSources");
        verify(mockEmbedding, never()).searchRelevantChunks("đi muộn quá bao nhiêu phút thì bị phạt", Set.of(35L), PolicySearchTool.TOP_K, 0.38);

        // Case 3: Cả Tầng 1 và Tầng 2 đều rỗng -> trả NO_POLICY_MATCH
        when(mockEmbedding.searchRelevantChunks(eq("công ty có hỗ trợ gửi xe máy không"), eq(Set.of(35L)), eq(PolicySearchTool.TOP_K), eq(0.55)))
                .thenReturn(Collections.emptyList());
        when(mockEmbedding.searchRelevantChunks(eq("công ty có hỗ trợ gửi xe máy không"), eq(Set.of(35L)), eq(PolicySearchTool.TOP_K), eq(0.38)))
                .thenReturn(Collections.emptyList());

        ToolExecutionContext ctxEmpty = new ToolExecutionContext(user, java.time.LocalDate.now(), Set.of(35L), null);
        String emptyOutput = tool.execute(ctxEmpty, Map.of("query", "công ty có hỗ trợ gửi xe máy không"));
        assertTrue(emptyOutput.startsWith("NO_POLICY_MATCH:"), "Khi cả 2 tầng đều rỗng phải trả NO_POLICY_MATCH: " + emptyOutput);
    }

    @Test
    @DisplayName("Dynamic Clause Lineage (LLM Batch): nối chuỗi supersededByChunkId (#1 -> #4 -> #5) không cần regex hardcode và truy vết xuôi/ngược khi hỏi mức phạt cũ 50k")
    void dynamicClauseLineageAndForwardBackwardResolution() {
        ChatModelClientFactory chatFactory = mock(ChatModelClientFactory.class);
        ChatModelClient chatClient = mock(ChatModelClient.class);
        when(chatFactory.getClient()).thenReturn(chatClient);
        when(chatClient.isAvailable()).thenReturn(true);
        ReflectionTestUtils.setField(service, "chatModelClientFactory", chatFactory);

        Policy p1 = Policy.builder()
                .id(1L)
                .title("Quy chế Kiểm soát Thời gian Làm việc, Đi muộn và Làm thêm giờ (OT)")
                .category("CHẤM CÔNG")
                .effectiveFrom(java.time.LocalDate.of(2026, 1, 1))
                .content("""
                        Điều 1. Mục đích và Phạm vi áp dụng
                        Quy chế này quy định về việc quản lý kỷ luật điểm danh trong doanh nghiệp.
                        Điều 2. Thời gian làm việc tiêu chuẩn
                        Thời gian làm việc tiêu chuẩn của công ty là 8 giờ/ngày.
                        Điều 3. Thời gian ân hạn đầu ca (Grace Period)
                        Nhân viên được phép đi muộn tối đa 05 phút đầu ca.
                        Điều 4. Xử lý vi phạm đi muộn và về sớm
                        Nhân viên đi muộn sau thời gian ân hạn sẽ áp dụng mức phạt 50.000 VNĐ / lần vi phạm.
                        Điều 5. Chế độ làm thêm giờ (Overtime - OT)
                        Làm thêm giờ vào ngày thường tính hệ số 1.5 lần đơn giá lương.
                        Điều 6. Hiệu lực thi hành
                        Quy chế này có hiệu lực kể từ ngày 01/01/2026.
                        """)
                .visibility(PolicyVisibility.PUBLIC)
                .isActive(true)
                .build();

        Policy p4 = Policy.builder()
                .id(4L)
                .title("Quy chế Chấm công và Kỷ luật Lao động Mới 2026")
                .category("CHẤM CÔNG")
                .effectiveFrom(java.time.LocalDate.of(2026, 11, 1))
                .content("""
                        Điều 1. Thời gian làm việc tiêu chuẩn là 8 giờ/ngày.
                        Điều 2. Thời gian ân hạn đầu ca được nâng lên là 10 phút cho toàn thể nhân viên.
                        Điều 3. Nhân viên đi muộn sau thời gian ân hạn sẽ áp dụng mức khấu trừ chế tài là 120.000 VNĐ / lần vi phạm.
                        Điều 4. Làm thêm giờ vào ngày thường tính hệ số 1.5 lần đơn giá lương.
                        """)
                .visibility(PolicyVisibility.PUBLIC)
                .isActive(true)
                .build();

        Policy p5 = Policy.builder()
                .id(5L)
                .title("Quy chế mới về thời gian làm việc")
                .category("CHẤM CÔNG")
                .effectiveFrom(java.time.LocalDate.of(2026, 11, 5))
                .content("1. Nhân viên có thể đến muộn tối đa 15 phút. Nếu quá 15 phút sẽ bị phạt 150.000 nghìn đồng")
                .visibility(PolicyVisibility.PUBLIC)
                .isActive(true)
                .build();

        List<PolicyKnowledgeChunk> store = new ArrayList<>();
        java.util.concurrent.atomic.AtomicLong idGen = new java.util.concurrent.atomic.AtomicLong(100L);

        when(chunkRepository.findByPolicyId(anyLong())).thenAnswer(inv -> {
            Long pid = inv.getArgument(0);
            return store.stream().filter(c -> c.getPolicy() != null && pid.equals(c.getPolicy().getId())).toList();
        });
        when(chunkRepository.findFirstByPolicyIdAndContentHash(anyLong(), anyString())).thenAnswer(inv -> {
            Long pid = inv.getArgument(0);
            String hash = inv.getArgument(1);
            return store.stream()
                    .filter(c -> c.getPolicy() != null && pid.equals(c.getPolicy().getId()) && hash.equals(c.getContentHash()))
                    .findFirst();
        });
        when(chunkRepository.findByIsActiveTrue()).thenAnswer(inv ->
                store.stream().filter(c -> Boolean.TRUE.equals(c.getIsActive())).toList()
        );
        when(chunkRepository.findBySupersededByChunkIdIn(anyCollection())).thenAnswer(inv -> {
            Collection<Long> ids = inv.getArgument(0);
            return store.stream().filter(c -> c.getSupersededByChunkId() != null && ids.contains(c.getSupersededByChunkId())).toList();
        });
        when(chunkRepository.saveAll(anyList())).thenAnswer(inv -> {
            List<PolicyKnowledgeChunk> list = inv.getArgument(0);
            for (PolicyKnowledgeChunk c : list) {
                if (c.getId() == null) {
                    c.setId(idGen.incrementAndGet());
                    store.add(c);
                }
            }
            return list;
        });

        // Lần 1: index Policy #1 -> IDs 101..106
        service.indexPolicy(p1);

        // Lần 2: index Policy #4 -> IDs 107..110; LLM xác nhận #4 thay toàn bộ nội dung + vỏ hành chính của #1
        when(chatClient.generateResponse(anyString(), anyString())).thenReturn("""
                {
                  "replacements": [
                    {"oldChunkId": 101, "newChunkId": 107},
                    {"oldChunkId": 102, "newChunkId": 107},
                    {"oldChunkId": 103, "newChunkId": 108},
                    {"oldChunkId": 104, "newChunkId": 109},
                    {"oldChunkId": 105, "newChunkId": 110},
                    {"oldChunkId": 106, "newChunkId": 107}
                  ]
                }
                """);
        service.indexPolicy(p4);

        // Lần 3: index Policy #5 -> ID 111; LLM xác nhận #5 chỉ thay Điều 2 (108) và Điều 3 (109) của #4, giữ nguyên Điều 1 (107) & Điều 4 (110)
        when(chatClient.generateResponse(anyString(), anyString())).thenReturn("""
                {
                  "replacements": [
                    {"oldChunkId": 108, "newChunkId": 111},
                    {"oldChunkId": 109, "newChunkId": 111}
                  ]
                }
                """);
        service.indexPolicy(p5);

        List<PolicyKnowledgeChunk> p1Chunks = store.stream().filter(c -> c.getPolicy().getId().equals(1L)).toList();
        List<PolicyKnowledgeChunk> p4Chunks = store.stream().filter(c -> c.getPolicy().getId().equals(4L)).toList();
        List<PolicyKnowledgeChunk> p5Chunks = store.stream().filter(c -> c.getPolicy().getId().equals(5L)).toList();

        // 1. Toàn bộ 6 điều khoản của Policy #1 đều đã bị thay thế và nối con trỏ sang Policy #4
        assertEquals(6, p1Chunks.size());
        assertTrue(p1Chunks.stream().noneMatch(PolicyKnowledgeChunk::getIsActive),
                "Toàn bộ điều khoản của Policy #1 phải chuyển sang ARCHIVED");
        assertTrue(p1Chunks.stream().allMatch(c -> c.getSupersededByChunkId() != null),
                "Mọi điều khoản của Policy #1 phải có con trỏ supersededByChunkId");

        // 2. Policy #4 chỉ bị Policy #5 thay thế Điều 2 (ân hạn 10p) và Điều 3 (phạt 120k), giữ nguyên Điều 1 (8h/ngày) và Điều 4 (OT 1.5)
        assertEquals(4, p4Chunks.size());
        PolicyKnowledgeChunk p5Muc1 = p5Chunks.get(0);
        assertTrue(p5Muc1.getIsActive());

        Map<String, PolicyKnowledgeChunk> p4BySec = new LinkedHashMap<>();
        p4Chunks.forEach(c -> p4BySec.put(c.getSectionCode(), c));

        assertTrue(p4BySec.get("DIEU_1").getIsActive(), "Điều 1 (8 giờ/ngày) của Policy #4 phải giữ nguyên hiệu lực");
        assertTrue(p4BySec.get("DIEU_4").getIsActive(), "Điều 4 (OT 1.5) của Policy #4 phải giữ nguyên hiệu lực");
        assertFalse(p4BySec.get("DIEU_2").getIsActive(), "Điều 2 (ân hạn 10 phút) của Policy #4 phải bị Policy #5 thay thế");
        assertEquals(p5Muc1.getId(), p4BySec.get("DIEU_2").getSupersededByChunkId());
        assertFalse(p4BySec.get("DIEU_3").getIsActive(), "Điều 3 (phạt 120.000 VNĐ) của Policy #4 phải bị Policy #5 thay thế");
        assertEquals(p5Muc1.getId(), p4BySec.get("DIEU_3").getSupersededByChunkId());

        // 3. Kiểm chứng Forward Pointer Chasing & Backward Lineage trong PolicyVectorMemoryCache khi user hỏi theo trí nhớ cũ "50.000 VNĐ"
        PolicyVectorMemoryCache ramCache = new PolicyVectorMemoryCache(chunkRepository);
        String oldMemoryQuery = "Nhân viên đi muộn sau thời gian ân hạn sẽ áp dụng mức phạt 50.000 VNĐ";
        float[] queryVec = mockClient.embedQuery(oldMemoryQuery);
        List<PolicyEmbeddingService.ScoredChunk> hits =
                ramCache.searchInMemory(oldMemoryQuery, queryVec, Set.of(1L, 4L, 5L), 3, 0.35);

        assertFalse(hits.isEmpty(), "Truy vấn theo mức phạt cũ 50.000 VNĐ phải tìm ra điều khoản hiện hành thông qua chuỗi liên kết");
        PolicyEmbeddingService.ScoredChunk topHit = hits.stream()
                .filter(h -> h.getPolicyId().equals(5L))
                .findFirst()
                .orElseThrow(() -> new AssertionError("Kết quả phải trỏ về điều khoản hiện hành của Policy #5"));
        assertFalse(topHit.getSupersedesHistory().isEmpty(), "Kết quả hiện hành phải đính kèm lịch sử các điều khoản cũ đã bị thay thế");
        assertTrue(topHit.getSupersedesHistory().stream().anyMatch(h -> h.getPolicyId().equals(4L) && h.getCleanContent().contains("120.000")),
                "Phả hệ phải chứa mức phạt 120.000 VNĐ của Policy #4");
        assertTrue(topHit.getSupersedesHistory().stream().anyMatch(h -> h.getPolicyId().equals(1L) && h.getCleanContent().contains("50.000")),
                "Phả hệ bắc cầu phải chứa mức phạt 50.000 VNĐ của Policy #1");
    }

    @Test
    @DisplayName("Dynamic Clause Lineage (Offline Fallback): khi không có LLM vẫn đối chiếu thuần ngữ nghĩa không cần regex đơn vị/từ khóa")
    void dynamicClauseLineageOfflineSemanticFallbackWithoutHardcodedRegex() {
        Policy oldPolicy = Policy.builder()
                .id(20L)
                .title("Quy chế Chấm công 2025")
                .category("CHẤM CÔNG")
                .effectiveFrom(java.time.LocalDate.of(2025, 1, 1))
                .content("""
                        Điều 1. Xử lý vi phạm đi muộn
                        Nhân viên đi muộn sau thời gian ân hạn sẽ áp dụng mức khấu trừ chế tài là 50.000 VNĐ mỗi lần vi phạm.
                        Điều 2. Chế độ làm thêm giờ tăng ca
                        Làm thêm giờ vào ngày lễ được tính hệ số thưởng theo quy định pháp luật lao động.
                        """)
                .visibility(PolicyVisibility.PUBLIC)
                .isActive(true)
                .build();

        Policy newPolicy = Policy.builder()
                .id(21L)
                .title("Quy chế Chấm công 2026")
                .category("CHẤM CÔNG")
                .effectiveFrom(java.time.LocalDate.of(2026, 1, 1))
                .content("""
                        Điều 1. Xử lý vi phạm đi muộn
                        Nhân viên đi muộn sau thời gian ân hạn sẽ áp dụng mức khấu trừ chế tài là 120.000 VNĐ mỗi lần vi phạm.
                        """)
                .visibility(PolicyVisibility.PUBLIC)
                .isActive(true)
                .build();

        List<PolicyKnowledgeChunk> store = new ArrayList<>();
        java.util.concurrent.atomic.AtomicLong idGen = new java.util.concurrent.atomic.AtomicLong(200L);

        when(chunkRepository.findByPolicyId(anyLong())).thenAnswer(inv -> {
            Long pid = inv.getArgument(0);
            return store.stream().filter(c -> c.getPolicy() != null && pid.equals(c.getPolicy().getId())).toList();
        });
        when(chunkRepository.findFirstByPolicyIdAndContentHash(anyLong(), anyString())).thenReturn(Optional.empty());
        when(chunkRepository.findByIsActiveTrue()).thenAnswer(inv ->
                store.stream().filter(c -> Boolean.TRUE.equals(c.getIsActive())).toList()
        );
        when(chunkRepository.saveAll(anyList())).thenAnswer(inv -> {
            List<PolicyKnowledgeChunk> list = inv.getArgument(0);
            for (PolicyKnowledgeChunk c : list) {
                if (c.getId() == null) {
                    c.setId(idGen.incrementAndGet());
                    store.add(c);
                }
            }
            return list;
        });

        service.indexPolicy(oldPolicy);
        service.indexPolicy(newPolicy);

        Map<String, PolicyKnowledgeChunk> oldBySec = new LinkedHashMap<>();
        store.stream().filter(c -> c.getPolicy().getId().equals(20L)).forEach(c -> oldBySec.put(c.getSectionCode(), c));
        PolicyKnowledgeChunk newClause = store.stream().filter(c -> c.getPolicy().getId().equals(21L)).findFirst().orElseThrow();

        assertFalse(oldBySec.get("DIEU_1").getIsActive(), "Điều 1 (đi muộn) cũ phải bị thay thế trong chế độ fallback thuần ngữ nghĩa");
        assertEquals(newClause.getId(), oldBySec.get("DIEU_1").getSupersededByChunkId());
        assertTrue(oldBySec.get("DIEU_2").getIsActive(), "Điều 2 (làm thêm giờ) khác chủ đề phải giữ nguyên hiệu lực");
    }
}

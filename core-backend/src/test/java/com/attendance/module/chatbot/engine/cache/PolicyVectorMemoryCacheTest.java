package com.attendance.module.chatbot.engine.cache;

import com.attendance.module.chatbot.model.PolicyKnowledgeChunk;
import com.attendance.module.chatbot.repository.PolicyKnowledgeChunkRepository;
import com.attendance.module.chatbot.service.PolicyEmbeddingService;
import com.attendance.module.system.model.Policy;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("PolicyVectorMemoryCache — RoaringBitmap Inverted Index, Tombstone Upsert & Lexical Degradation")
class PolicyVectorMemoryCacheTest {

    @Mock
    private PolicyKnowledgeChunkRepository chunkRepository;

    private static float[] unitVec(int dim, int hotIdx) {
        float[] v = new float[dim];
        v[hotIdx] = 3.0f; // cố tình chưa chuẩn hóa L2 để kiểm chứng Pre-normalize L2
        return v;
    }

    @Test
    @DisplayName("IL-134: Khi Embedding timeout (vector rỗng) hoặc fallback Mock (lệch chiều 768 vs 384), RoaringBitmap IDF vẫn tìm trúng Policy #13")
    void shouldDegradeToRoaringBitmapLexicalIdfWhenEmbeddingTimeoutOrDimensionMismatch() {
        Policy p13 = Policy.builder().id(13L).title("Hủy bỏ lịch làm việc ngày thứ 7 26/12/2026").build();
        Policy p12 = Policy.builder().id(12L).title("Điều chỉnh ngày làm việc của tháng 12/2026").build();
        Policy p1 = Policy.builder().id(1L).title("Quy chế Kiểm soát Thời gian Làm việc và OT").build();

        PolicyKnowledgeChunk c13 = PolicyKnowledgeChunk.builder()
                .id(130L).policy(p13).sectionCode("1")
                .title("Hủy bỏ lịch làm việc ngày thứ 7 26/12/2026")
                .chunkContent("Hủy bỏ lịch làm việc ngày thứ 7 26/12/2026 cho toàn công ty")
                .embeddingVector(unitVec(384, 0))
                .lifecycleStage("ACTIVE").isActive(true).build();
        PolicyKnowledgeChunk c12 = PolicyKnowledgeChunk.builder()
                .id(120L).policy(p12).sectionCode("1")
                .title("Điều chỉnh ngày làm việc của tháng 12/2026")
                .chunkContent("Tháng này toàn bộ công ty đi làm vào thứ 7 ngày 26/12/2026")
                .embeddingVector(unitVec(384, 1))
                .lifecycleStage("ACTIVE").isActive(true).build();
        PolicyKnowledgeChunk c1 = PolicyKnowledgeChunk.builder()
                .id(10L).policy(p1).sectionCode("4")
                .title("Điều 4: Mức phạt đi muộn")
                .chunkContent("Đi muộn quá 15 phút phạt 150.000 VNĐ")
                .embeddingVector(unitVec(384, 2))
                .lifecycleStage("ACTIVE").isActive(true).build();

        when(chunkRepository.findByIsActiveTrue()).thenReturn(List.of(c13, c12, c1));
        when(chunkRepository.findBySupersededByChunkIdIn(anyCollection())).thenReturn(List.of());

        PolicyVectorMemoryCache cache = new PolicyVectorMemoryCache(chunkRepository);

        // Case 1: Embedding timeout -> queryVector rỗng (length=0)
        List<PolicyEmbeddingService.ScoredChunk> emptyVecRes = cache.searchInMemory(
                "hủy lịch làm ngày 26/12/2026", new float[0], Set.of(1L, 12L, 13L), 5, 0.55);
        assertFalse(emptyVecRes.isEmpty(), "Phải degrade sang RoaringBitmap Lexical IDF thay vì trả rỗng");
        assertEquals(13L, emptyVecRes.get(0).getPolicyId(), "Policy #13 có chữ 'hủy' hiếm phải đứng top 1 nhờ trọng số IDF");

        // Case 2: Fallback sang MockEmbeddingClient (768-D != 384-D) -> vẫn tìm trúng Policy #13
        List<PolicyEmbeddingService.ScoredChunk> mockDimRes = cache.searchInMemory(
                "hủy lịch làm ngày 26/12/2026", unitVec(768, 5), Set.of(1L, 12L, 13L), 5, 0.55);
        assertFalse(mockDimRes.isEmpty(), "Lệch chiều vector không được làm tụt điểm xuống 0.20 < 0.38");
        assertEquals(13L, mockDimRes.get(0).getPolicyId());

        // Case 3: Chế độ Hybrid bình thường (vector 384-D khớp ngữ nghĩa dù không trùng từ)
        List<PolicyEmbeddingService.ScoredChunk> semanticRes = cache.searchInMemory(
                "đi trễ trừ tiền", unitVec(384, 2), Set.of(1L, 12L, 13L), 5, 0.55);
        assertEquals(1, semanticRes.size());
        assertEquals(1L, semanticRes.get(0).getPolicyId());

        // Case 4: Lọc quyền tuyệt đối bằng RoaringBitmap — user không có quyền policy 13 không bao giờ thấy policy 13
        List<PolicyEmbeddingService.ScoredChunk> restrictedRes = cache.searchInMemory(
                "hủy lịch làm ngày 26/12/2026", new float[0], Set.of(1L), 5, 0.38);
        assertTrue(restrictedRes.stream().noneMatch(r -> Long.valueOf(13L).equals(r.getPolicyId())));
    }

    @Test
    @DisplayName("Incremental Upsert + Tombstone RoaringBitmap: sửa 1 quy chế không full rebuild và loại sạch bản cũ")
    void shouldUpdateSinglePolicyIncrementallyWithTombstoneWithoutFullReload() {
        Policy p13 = Policy.builder().id(13L).title("Thông báo cũ").build();
        Policy p1 = Policy.builder().id(1L).title("Quy chế chung").build();

        PolicyKnowledgeChunk c13Old = PolicyKnowledgeChunk.builder()
                .id(130L).policy(p13).sectionCode("1")
                .title("Lịch cũ").chunkContent("Đi làm bù ngày chủ nhật 27/12/2026")
                .embeddingVector(unitVec(384, 0)).lifecycleStage("ACTIVE").isActive(true).build();
        PolicyKnowledgeChunk c1 = PolicyKnowledgeChunk.builder()
                .id(10L).policy(p1).sectionCode("1")
                .title("Quy định trang phục").chunkContent("Mặc áo sơ mi gọn gàng")
                .embeddingVector(unitVec(384, 1)).lifecycleStage("ACTIVE").isActive(true).build();

        when(chunkRepository.findByIsActiveTrue()).thenReturn(List.of(c13Old, c1));
        when(chunkRepository.findBySupersededByChunkIdIn(anyCollection())).thenReturn(List.of());

        PolicyVectorMemoryCache cache = new PolicyVectorMemoryCache(chunkRepository);
        assertTrue(cache.isPopulated());
        assertEquals(2, cache.getLiveSlotCount());
        assertEquals(0, cache.getTombstoneCount());

        // Cập nhật riêng Policy #13 -> chỉ đọc findByPolicyId(13L), KHÔNG gọi lại findByIsActiveTrue()
        PolicyKnowledgeChunk c13New = PolicyKnowledgeChunk.builder()
                .id(131L).policy(p13).sectionCode("1")
                .title("Hủy lịch làm thứ 7").chunkContent("Hủy bỏ lịch làm việc ngày thứ 7 26/12/2026")
                .embeddingVector(unitVec(384, 0)).lifecycleStage("ACTIVE").isActive(true).build();
        when(chunkRepository.findByPolicyId(13L)).thenReturn(List.of(c13New));

        cache.upsertPolicies(List.of(13L));

        verify(chunkRepository, times(1)).findByIsActiveTrue();
        verify(chunkRepository, times(1)).findByPolicyId(13L);
        assertEquals(2, cache.getLiveSlotCount());
        assertEquals(1, cache.getTombstoneCount());

        // Từ khóa của bản cũ ("chủ nhật 27/12/2026") bị Tombstone lọc sạch
        List<PolicyEmbeddingService.ScoredChunk> oldRes = cache.searchInMemory(
                "chủ nhật 27/12/2026", new float[0], Set.of(1L, 13L), 5, 0.55);
        assertTrue(oldRes.isEmpty(), "Slot cũ đã bị tombstone không được xuất hiện lại");

        // Từ khóa bản mới tìm trúng ngay
        List<PolicyEmbeddingService.ScoredChunk> newRes = cache.searchInMemory(
                "hủy lịch làm thứ 7 26/12/2026", new float[0], Set.of(1L, 13L), 5, 0.55);
        assertEquals(1, newRes.size());
        assertEquals(131L, newRes.get(0).getChunkId());
    }

    @Test
    @DisplayName("IL-135: PolicySearchTool không nhồi nguyên văn mức phạt cũ (50.000đ / phút thứ 6) từ supersedesHistory vào context hiện hành")
    void shouldNotLeakSupersededPenaltyTextIntoActivePolicySearchOutput() {
        var policyRepo = mock(com.attendance.module.system.repository.PolicyRepository.class);
        var embService = mock(PolicyEmbeddingService.class);

        Policy p1 = Policy.builder().id(1L).title("Quy chế Kiểm soát Thời gian Làm việc 2026")
                .effectiveFrom(java.time.LocalDate.of(2026, 1, 1)).build();
        Policy p5 = Policy.builder().id(5L).title("Quy chế mới về thời gian làm việc")
                .effectiveFrom(java.time.LocalDate.of(2026, 11, 5)).build();
        when(policyRepo.findAllById(anyCollection())).thenReturn(List.of(p1, p5));

        PolicyEmbeddingService.SupersededClauseRef oldRef = PolicyEmbeddingService.SupersededClauseRef.builder()
                .chunkId(64L).policyId(1L).sectionCode("DIEU_4").title("Điều 4")
                .cleanContent("Đi muộn từ phút thứ 6 trở đi bị phạt 50.000 VNĐ mỗi lần vi phạm").build();
        PolicyEmbeddingService.ScoredChunk activeChunk = PolicyEmbeddingService.ScoredChunk.builder()
                .chunkId(67L).policyId(5L).sectionCode("MUC_1").title("Mục 1")
                .content("Nhân viên có thể đến muộn tối đa 15 phút. Nếu quá 15 phút sẽ bị phạt 150.000 nghìn đồng")
                .score(0.88).supersedesHistory(List.of(oldRef)).build();
        when(embService.searchRelevantChunks(anyString(), anyCollection(), anyInt(), anyDouble()))
                .thenReturn(List.of(activeChunk));

        com.attendance.module.chatbot.engine.tool.PolicySearchTool tool =
                new com.attendance.module.chatbot.engine.tool.PolicySearchTool();
        org.springframework.test.util.ReflectionTestUtils.setField(tool, "policyRepository", policyRepo);
        org.springframework.test.util.ReflectionTestUtils.setField(tool, "embeddingService", embService);

        com.attendance.module.chatbot.engine.tool.ToolExecutionContext ctx =
                new com.attendance.module.chatbot.engine.tool.ToolExecutionContext(
                        null, java.time.LocalDate.of(2026, 12, 26), Set.of(1L, 5L), null);
        String out = tool.execute(ctx, java.util.Map.of("query", "đi muộn 5 phút phạt bao nhiêu"));

        assertTrue(out.contains("15 phút") && out.contains("150.000"), "Phải chứa quy định hiện hành");
        assertTrue(out.contains("DIEU_4") && out.contains("HẾT HIỆU LỰC"), "Phải ghi nhận nguồn bị bãi bỏ");
        assertFalse(out.contains("phạt 50.000"), "Không được nhồi mức phạt cũ 50.000 vào ngữ cảnh tra cứu hiện hành");
        assertFalse(out.contains("phút thứ 6"), "Không được nhồi mốc phút cũ vào ngữ cảnh tra cứu hiện hành");
    }
}

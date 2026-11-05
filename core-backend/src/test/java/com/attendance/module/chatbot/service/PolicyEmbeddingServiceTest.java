package com.attendance.module.chatbot.service;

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
}

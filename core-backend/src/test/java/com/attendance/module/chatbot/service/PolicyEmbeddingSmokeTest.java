package com.attendance.module.chatbot.service;

import com.attendance.module.chatbot.model.PolicyKnowledgeChunk;
import com.attendance.module.chatbot.repository.PolicyKnowledgeChunkRepository;
import com.attendance.module.chatbot.service.client.EmbeddingClient;
import com.attendance.module.chatbot.service.client.EmbeddingClientFactory;
import com.attendance.module.chatbot.service.client.MockEmbeddingClient;
import com.attendance.module.system.model.Policy;
import com.attendance.module.system.model.PolicyVisibility;
import com.attendance.module.system.repository.PolicyRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PolicyEmbeddingSmokeTest {

    @Mock
    private PolicyRepository policyRepository;

    @Mock
    private PolicyKnowledgeChunkRepository chunkRepository;

    @Mock
    private EmbeddingClientFactory clientFactory;

    private final EmbeddingClient client = new MockEmbeddingClient();
    private final PolicyChunkingService chunkingService = new PolicyChunkingService();

    private final String v82PolicyContent = """
            ## Điều 1. Mục đích và Phạm vi áp dụng
            Quy chế này quy định về việc quản lý thời gian làm việc, kiểm soát giờ giấc ra vào ca, xử lý vi phạm đi muộn, về sớm và chế độ làm thêm giờ (Overtime - OT) áp dụng cho toàn thể cán bộ nhân viên trong công ty.

            ## Điều 2. Thời gian làm việc tiêu chuẩn
            1. Thời gian làm việc tiêu chuẩn được xác định là 8 giờ / ngày và 48 giờ / tuần.
            2. Ca làm việc tiêu chuẩn buổi sáng bắt đầu từ 08:00 và ca chiều kết thúc lúc 17:30 (nghỉ trưa từ 12:00 đến 13:30).

            ## Điều 3. Thời gian ân hạn đầu ca (Grace Period)
            1. Hệ thống áp dụng thời gian ân hạn cho phép nhân viên vào ca trễ tối đa 5 phút so với giờ bắt đầu ca làm việc quy định.
            2. Các trường hợp check-in trong khoảng thời gian từ phút thứ 01 đến hết phút thứ 05 được hệ thống ghi nhận là ĐÚNG GIỜ và không bị tính là vi phạm.

            ## Điều 4. Xử lý vi phạm đi muộn và về sớm
            1. Nhân viên check-in sau thời gian ân hạn (từ phút thứ 06 trở đi) bị hệ thống ghi nhận trạng thái ĐI MUỘN.
            2. Mỗi lần vi phạm đi muộn hoặc về sớm không có lý do chính đáng được phê duyệt sẽ áp dụng mức khấu trừ chế tài là 50.000 VNĐ / lần vi phạm vào kỳ lương tương ứng.
            3. Trường hợp có lý do khách quan (tai nạn, sự cố kỹ thuật, công tác đột xuất), nhân viên phải làm đơn giải trình công trong vòng 48 giờ để Quản lý xem xét.

            ## Điều 5. Chế độ làm thêm giờ (Overtime - OT)
            1. Thời gian làm thêm giờ chỉ được tính lương khi có đơn đăng ký làm thêm giờ được Quản lý trực tiếp phê duyệt trước ca làm việc.
            2. Tiền lương làm thêm giờ vào ngày làm việc bình thường được tính bằng 150% (hệ số 1.5) đơn giá lương giờ tiêu chuẩn.
            3. Tiền lương làm thêm giờ vào ngày nghỉ hàng tuần (Chủ nhật) được tính bằng 200% (hệ số 2.0).
            4. Tiền lương làm thêm giờ vào các ngày Lễ, Tết có hưởng lương được tính bằng 300% (hệ số 3.0).

            ## Điều 6. Hiệu lực thi hành
            Quy chế này có hiệu lực kể từ ngày ban hành và được phổ biến công khai đến toàn thể cán bộ nhân viên trong hệ thống.
            """;

    @Test
    @DisplayName("SMOKE TEST: Mô phỏng hỏi đáp trực tiếp của nhân viên và kiểm tra RAG Vector Search")
    void liveSimulationEmployeeQuestions() {
        when(clientFactory.getClient()).thenReturn(client);
        PolicyEmbeddingService service = new PolicyEmbeddingService(policyRepository, chunkRepository, chunkingService, clientFactory);

        Policy policy = Policy.builder()
                .id(1L)
                .title("Quy chế Kiểm soát Thời gian Làm việc, Đi muộn và Làm thêm giờ (OT)")
                .content(v82PolicyContent)
                .visibility(PolicyVisibility.PUBLIC)
                .isActive(true)
                .build();

        // 1. Phân rã chunks và sinh vector nhị phân
        List<PolicyChunkingService.RawChunk> rawChunks = chunkingService.splitIntoChunks(
                policy.getTitle(), policy.getContent(), client.getProviderName(), "default");

        List<PolicyKnowledgeChunk> storedChunks = new ArrayList<>();
        long idGen = 100;
        for (PolicyChunkingService.RawChunk raw : rawChunks) {
            float[] vector = client.embedDocument(raw.getEnrichedContent());
            storedChunks.add(PolicyKnowledgeChunk.builder()
                    .id(idGen++)
                    .policy(policy)
                    .sectionCode(raw.getSectionCode())
                    .title(raw.getTitle())
                    .chunkContent(raw.getEnrichedContent())
                    .contentHash(raw.getContentHash())
                    .embeddingVector(vector)
                    .embeddingProvider(client.getProviderName())
                    .embeddingDimension(client.getDimension())
                    .isActive(true)
                    .build());
        }

        Set<Long> authorizedIds = Set.of(1L);
        when(chunkRepository.findByPolicyIdInAndIsActiveTrue(authorizedIds)).thenReturn(storedChunks);

        // 2. Danh sách các câu hỏi thực tế mà nhân viên sẽ đặt cho Chatbot
        List<String> employeeQuestions = List.of(
                "Đi muộn 10 phút thì bị phạt bao nhiêu tiền?",
                "Vào ca muộn 3 phút có bị tính đi muộn không?",
                "Làm thêm giờ ngày chủ nhật được tính lương thế nào?",
                "Một ngày làm việc chuẩn là mấy tiếng?",
                "Bị sự cố thì nộp đơn giải trình trong bao lâu?"
        );

        System.out.println("================================================================================");
        System.out.println(" KẾT QUẢ MÔ PHỎNG TRUY VẤN RAG VECTOR SEARCH THỰC TẾ CỦA NHÂN VIÊN");
        System.out.println(" Provider đang dùng: " + client.getProviderName() + " (Dimensions: " + client.getDimension() + ")");
        System.out.println(" Tổng số Điều quy chế được index: " + storedChunks.size());
        System.out.println("================================================================================");

        for (int i = 0; i < employeeQuestions.size(); i++) {
            String question = employeeQuestions.get(i);
            List<PolicyEmbeddingService.ScoredChunk> topMatches =
                    service.searchRelevantChunks(question, authorizedIds, 2, 0.05);

            System.out.printf("\n[Câu hỏi %d]: \"%s\"\n", i + 1, question);
            assertFalse(topMatches.isEmpty(), "Phải tìm thấy ít nhất 1 chunk liên quan cho câu hỏi: " + question);

            PolicyEmbeddingService.ScoredChunk bestMatch = topMatches.get(0);
            System.out.printf("  --> Khớp nhất: [%s] %s\n", bestMatch.getSectionCode(), bestMatch.getTitle());
            System.out.printf("  --> Điểm tương đồng (Cosine Similarity): %.4f\n", bestMatch.getScore());
            System.out.println("  --> Nội dung trích xuất cho LLM Prompt:");
            // In 2 dòng đầu của chunk
            String[] lines = bestMatch.getContent().split("\n");
            for (int l = 0; l < Math.min(lines.length, 4); l++) {
                System.out.println("      " + lines[l]);
            }
            if (lines.length > 4) {
                System.out.println("      ...");
            }
        }
        System.out.println("\n================================================================================");
    }
}

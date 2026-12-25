package com.attendance.module.chatbot.service;

import com.attendance.module.system.model.PolicyDocumentType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class PolicyChunkingServiceTest {

    private final PolicyChunkingService service = new PolicyChunkingService();

    private final String sampleV82Content = """
            ## Điều 1. Mục đích và Phạm vi áp dụng
            Quy chế này quy định về việc quản lý thời gian làm việc, kiểm soát giờ giấc ra vào ca, xử lý vi phạm đi muộn, về sớm và chế độ làm thêm giờ.

            ## Điều 2. Thời gian làm việc tiêu chuẩn
            1. Thời gian làm việc tiêu chuẩn được xác định là 8 giờ / ngày và 48 giờ / tuần.
            2. Ca làm việc tiêu chuẩn buổi sáng bắt đầu từ 08:00 và ca chiều kết thúc lúc 17:30.

            ## Điều 3. Thời gian ân hạn đầu ca (Grace Period)
            1. Hệ thống áp dụng thời gian ân hạn cho phép nhân viên vào ca trễ tối đa 5 phút.
            2. Các trường hợp check-in trong khoảng thời gian từ phút thứ 01 đến hết phút thứ 05 được hệ thống ghi nhận là ĐÚNG GIỜ.

            ## Điều 4. Xử lý vi phạm đi muộn và về sớm
            1. Nhân viên check-in sau thời gian ân hạn (từ phút thứ 06 trở đi) bị hệ thống ghi nhận trạng thái ĐI MUỘN.
            2. Mỗi lần vi phạm đi muộn hoặc về sớm không có lý do chính đáng sẽ áp dụng mức khấu trừ chế tài là 50.000 VNĐ / lần vi phạm.

            ## Điều 5. Chế độ làm thêm giờ (Overtime - OT)
            1. Thời gian làm thêm giờ chỉ được tính lương khi có đơn đăng ký làm thêm giờ được Quản lý phê duyệt.
            2. Tiền lương làm thêm giờ vào ngày làm việc bình thường được tính bằng 150% (hệ số 1.5).

            ## Điều 6. Hiệu lực thi hành
            Quy chế này có hiệu lực kể từ ngày ban hành.
            """;

    @Test
    @DisplayName("Nên bóc tách chính xác 6 Điều của văn bản quy chế V82")
    void shouldExtractAllSixArticles() {
        List<PolicyChunkingService.RawChunk> chunks = service.splitIntoChunks(
                "Quy chế Chấm công và OT",
                PolicyDocumentType.POLICY,
                sampleV82Content,
                "GEMINI",
                "text-embedding-004"
        );

        assertEquals(6, chunks.size(), "Văn bản phải được chia đúng 6 Điều");

        assertEquals("DIEU_1", chunks.get(0).getSectionCode());
        assertTrue(chunks.get(0).getTitle().contains("Mục đích"));
        assertTrue(chunks.get(0).getEnrichedContent().contains("[Quy chế: Quy chế Chấm công và OT]"));

        assertEquals("DIEU_3", chunks.get(2).getSectionCode());
        assertTrue(chunks.get(2).getEnrichedContent().contains("5 phút"));

        assertEquals("DIEU_4", chunks.get(3).getSectionCode());
        assertTrue(chunks.get(3).getEnrichedContent().contains("50.000 VNĐ"));

        for (PolicyChunkingService.RawChunk chunk : chunks) {
            assertNotNull(chunk.getContentHash(), "Content hash không được null");
            assertEquals(64, chunk.getContentHash().length(), "SHA-256 hash phải có độ dài 64 hex chars");
            assertTrue(chunk.getTokenEstimate() > 0, "Token estimate phải lớn hơn 0");
        }
    }

    @Test
    @DisplayName("Nên fallback an toàn khi văn bản không có tiền tố Điều")
    void shouldFallbackWhenNoArticleHeaders() {
        String plainText = "Đoạn văn 1 giải thích quy định công ty về an toàn thông tin và bảo mật tài liệu nội bộ.\n\n"
                + "Đoạn văn 2 quy định về việc sử dụng thiết bị làm việc và quy trình bảo trì thiết bị.";

        List<PolicyChunkingService.RawChunk> chunks = service.splitIntoChunks(
                "Quy định Chung",
                PolicyDocumentType.POLICY,
                plainText,
                "MOCK",
                "default"
        );

        assertEquals(2, chunks.size(), "Phải chia theo đoạn văn bản khi không có cấu trúc Điều");
        assertEquals("SEC_1", chunks.get(0).getSectionCode());
        assertEquals("SEC_2", chunks.get(1).getSectionCode());
    }

    @Test
    @DisplayName("Nên bóc tách cấu trúc Chương, Mục, Khoản và Phân cấp số (1., 1.1.)")
    void shouldExtractHierarchicalAndAdministrativeStructures() {
        String docWithChapters = """
                # Chương I. Quy định Chung
                Nội dung quy định chung của công ty.

                # Chương II. Quyền hạn và Nghĩa vụ
                Nội dung quyền hạn và nghĩa vụ của người lao động.
                """;

        List<PolicyChunkingService.RawChunk> chunks = service.splitIntoChunks(
                "Nội quy Lao động 2026",
                PolicyDocumentType.POLICY,
                docWithChapters,
                "MOCK",
                "default"
        );

        assertEquals(2, chunks.size());
        assertEquals("CHUONG_I", chunks.get(0).getSectionCode());
        assertEquals("CHUONG_II", chunks.get(1).getSectionCode());
        assertTrue(chunks.get(0).getEnrichedContent().contains("[Quy chế: Nội quy Lao động 2026]"));

        String docWithNumbering = """
                1. Thời gian làm việc và nghỉ ngơi
                Toàn bộ nhân viên làm việc 8 giờ mỗi ngày.

                1.1. Thời gian linh hoạt đầu giờ
                Cho phép linh hoạt 15 phút đầu ca.

                2. Chế độ lương và phụ cấp
                Thực hiện chi trả lương vào ngày 05 hàng tháng.
                """;

        List<PolicyChunkingService.RawChunk> chunksNum = service.splitIntoChunks(
                "Thông báo Nhân sự",
                PolicyDocumentType.ANNOUNCEMENT,
                docWithNumbering,
                "MOCK",
                "default"
        );

        assertEquals(3, chunksNum.size());
        assertEquals("MUC_1", chunksNum.get(0).getSectionCode());
        assertEquals("MUC_1_1", chunksNum.get(1).getSectionCode());
        assertEquals("MUC_2", chunksNum.get(2).getSectionCode());
        assertTrue(chunksNum.get(0).getEnrichedContent().contains("[Thông báo: Thông báo Nhân sự]"));
    }

    @Test
    @DisplayName("Nên dùng trực tiếp PolicyDocumentType cho nhãn loại văn bản thay vì đoán từ tiêu đề")
    void shouldResolveDocumentTypeLabelDirectly() {
        assertEquals("Quy chế", service.resolveDocumentTypeLabel(PolicyDocumentType.POLICY));
        assertEquals("Quy chế", service.resolveDocumentTypeLabel(null));
        assertEquals("Thông báo", service.resolveDocumentTypeLabel(PolicyDocumentType.ANNOUNCEMENT));
    }

    @Test
    @DisplayName("Nên tự động chia nhỏ có overlap khi một điều khoản dài vượt ngưỡng ký tự tối đa")
    void shouldRecursivelySplitOversizedSectionWithOverlap() {
        StringBuilder longBody = new StringBuilder("## Điều 1. Quy định chi tiết về chế độ công tác\n");
        for (int i = 1; i <= 45; i++) {
            longBody.append("Khoản ").append(i)
                    .append(" quy định chi tiết về định mức thanh toán lưu trú và di chuyển khi nhân sự đi công tác dài ngày tại chi nhánh. ");
        }

        List<PolicyChunkingService.RawChunk> chunks = service.splitIntoChunks(
                "Quy chế Công tác phí",
                PolicyDocumentType.POLICY,
                longBody.toString(),
                "MOCK",
                "default"
        );

        assertTrue(chunks.size() >= 3, "Điều khoản dài phải được chia thành nhiều sub-chunk");
        assertEquals("DIEU_1_P1", chunks.get(0).getSectionCode());
        assertEquals("DIEU_1_P2", chunks.get(1).getSectionCode());
        for (PolicyChunkingService.RawChunk c : chunks) {
            assertTrue(c.getEnrichedContent().length() <= PolicyChunkingService.MAX_CHUNK_CHARS + 200);
        }
    }
}

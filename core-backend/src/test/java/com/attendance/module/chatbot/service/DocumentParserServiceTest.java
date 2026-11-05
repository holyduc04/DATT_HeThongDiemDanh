package com.attendance.module.chatbot.service;

import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFRun;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

class DocumentParserServiceTest {

    private final DocumentParserService parser = new DocumentParserService();

    @Test
    @DisplayName("Nên trích xuất văn bản từ file Word (.docx) sử dụng Apache POI")
    void shouldExtractTextFromDocxFile() throws IOException {
        byte[] docxBytes;
        try (XWPFDocument document = new XWPFDocument();
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            XWPFParagraph p1 = document.createParagraph();
            XWPFRun r1 = p1.createRun();
            r1.setText("QUY CHẾ NỘI BỘ DOANH NGHIỆP");

            XWPFParagraph p2 = document.createParagraph();
            XWPFRun r2 = p2.createRun();
            r2.setText("Điều 1. Thời gian làm việc 8 tiếng một ngày.");

            document.write(out);
            docxBytes = out.toByteArray();
        }

        String extracted = parser.extractText(docxBytes, "QuyCheCongTy.docx");

        assertNotNull(extracted);
        assertTrue(extracted.contains("QUY CHẾ NỘI BỘ DOANH NGHIỆP"));
        assertTrue(extracted.contains("Điều 1. Thời gian làm việc 8 tiếng một ngày."));
    }

    @Test
    @DisplayName("Nên trích xuất chuỗi văn bản thường (.txt / .md)")
    void shouldExtractPlainText() {
        String original = "Nội dung quy chế văn bản text thuần UTF-8.";
        byte[] bytes = original.getBytes(StandardCharsets.UTF_8);

        String extracted = parser.extractText(bytes, "policy.md");

        assertEquals(original, extracted);
    }

    @Test
    @DisplayName("Nên xử lý an toàn mảng rỗng hoặc null")
    void shouldHandleNullOrEmptyBytes() {
        assertEquals("", parser.extractText(null, "test.pdf"));
        assertEquals("", parser.extractText(new byte[0], "test.docx"));
    }

    @Test
    @DisplayName("Nên bóc tách tham số vận hành từ văn bản quy chế")
    void shouldExtractOperationalParameters() {
        String text = """
            QUY CHẾ CHẤM CÔNG VÀ KỶ LUẬT LAO ĐỘNG MỚI NĂM 2026
            Điều 1. Thời gian làm việc tiêu chuẩn là 8 giờ/ngày.
            Điều 2. Thời gian ân hạn đầu ca được nâng lên là 10 phút cho toàn thể nhân viên.
            Điều 3. Nhân viên đi muộn sau thời gian ân hạn sẽ áp dụng mức khấu trừ chế tài là 120.000 VNĐ / lần vi phạm.
            Điều 4. Làm thêm giờ vào ngày thường tính hệ số 1.5 lần đơn giá lương.
        """;
        var params = parser.extractParameters(text);
        assertEquals("CHẤM CÔNG", params.detectedCategory());
        assertEquals(10, params.suggestedGracePeriodMinutes());
        assertEquals(120000L, params.suggestedPenaltyAmount());
        assertEquals(8.0, params.suggestedStandardWorkHours());
        assertEquals(1.5, params.suggestedOtRateNormal());
    }

    @Test
    @DisplayName("Nên bóc tách chính xác câu văn tự nhiên từ người dùng: đến muộn tối đa 15 phút, phạt 150.000 nghìn đồng")
    void shouldExtractUserSpecificNaturalLanguagePhrase() {
        String userText = """
            Quy chế mới về thời gian làm việc
            1. Nhân viên có thể đến muộn tối đa 15 phút. Nếu quá 15 phút sẽ bị phạt 150.000 nghìn đồng
        """;
        var params = parser.extractParameters(userText);
        assertEquals("CHẤM CÔNG", params.detectedCategory());
        assertEquals(15, params.suggestedGracePeriodMinutes());
        assertEquals(150000L, params.suggestedPenaltyAmount());
    }

    @Test
    @DisplayName("Nên bóc tách linh hoạt các biến thể ngôn ngữ tự nhiên: 150k, 150 nghìn đồng, 150 ngàn")
    void shouldExtractNaturalLanguageVariations() {
        var p1 = parser.extractParameters("Nhân viên đi muộn quá 15 phút bị phạt 150 nghìn đồng.");
        assertEquals(15, p1.suggestedGracePeriodMinutes());
        assertEquals(150000L, p1.suggestedPenaltyAmount());

        var p2 = parser.extractParameters("Quy định vào ca: cho phép trễ tối đa 15 phút, vi phạm phạt 150k.");
        assertEquals(15, p2.suggestedGracePeriodMinutes());
        assertEquals(150000L, p2.suggestedPenaltyAmount());

        var p3 = parser.extractParameters("Thời gian linh hoạt 15 phút đầu giờ. Sau thời gian này khấu trừ 150.000đ/lần.");
        assertEquals(15, p3.suggestedGracePeriodMinutes());
        assertEquals(150000L, p3.suggestedPenaltyAmount());
    }

    @Test
    @DisplayName("Nên trả về null cho các tham số không được đề cập trong văn bản")
    void shouldReturnNullForMissingParameters() {
        String cultureDoc = """
            QUY ĐỊNH VĂN HÓA DOANH NGHIỆP VÀ TÁC PHONG CÔNG SỞ
            Điều 1. Trang phục công sở: Toàn thể nhân viên mặc áo sơ mi trắng, quần âu tối màu.
            Điều 2. Tác phong làm việc văn minh, hòa nhã và bảo mật thông tin nội bộ công ty.
        """;
        var params = parser.extractParameters(cultureDoc);
        assertEquals("VĂN HÓA DOANH NGHIỆP", params.detectedCategory());
        assertNull(params.suggestedGracePeriodMinutes(), "Không được có thời gian linh hoạt trong quy định văn hóa");
        assertNull(params.suggestedPenaltyAmount(), "Không được có mức phạt trong quy định văn hóa");
        assertNull(params.suggestedStandardWorkHours(), "Không được có giờ làm chuẩn trong quy định văn hóa");
        assertNull(params.suggestedOtRateNormal(), "Không được có hệ số OT trong quy định văn hóa");
    }

    @Test
    @DisplayName("Nên phân loại chính xác các danh mục quy chế bằng Vector Semantic Anchors")
    void shouldClassifyCategoriesBySemanticAnchors() {
        String leaveDoc = "Chính sách nghỉ phép năm, chế độ nghỉ ốm đau thai sản và nghỉ việc riêng có hưởng lương.";
        assertEquals("NGHỈ PHÉP", parser.detectCategoryBySemanticAnchors(leaveDoc));

        String payrollDoc = "Quy định về thang bảng lương, phụ cấp chức vụ, tiền thưởng hiệu quả công việc và đóng bảo hiểm xã hội.";
        assertEquals("TIỀN LƯƠNG", parser.detectCategoryBySemanticAnchors(payrollDoc));

        String cultureDoc = "Quy tắc ứng xử nội bộ, chuẩn mực tác phong công sở, trang phục đi làm và bảo mật thông tin.";
        assertEquals("VĂN HÓA DOANH NGHIỆP", parser.detectCategoryBySemanticAnchors(cultureDoc));
    }
}

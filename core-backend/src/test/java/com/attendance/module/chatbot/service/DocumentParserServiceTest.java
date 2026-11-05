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
}

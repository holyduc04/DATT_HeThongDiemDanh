package com.attendance.module.chatbot.service.client;

import com.attendance.module.chatbot.context.BusinessDomain;
import com.attendance.module.chatbot.service.MultiDomainClassifier;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class MockEmbeddingClientSemanticTest {

    private final MockEmbeddingClient client = new MockEmbeddingClient();

    private double sim(String a, String b) {
        return MultiDomainClassifier.computeCosineSimilarity(client.embedQuery(a), client.embedQuery(b));
    }

    @Test
    @DisplayName("Đồng nghĩa nghiệp vụ khác mặt chữ phải gần nhau hơn câu không liên quan")
    void synonymsShouldBeCloserThanUnrelated() {
        double related = sim("bộ phận tính lương", "Phòng Kế toán - Tài chính Quản trị dòng tiền và bảng lương");
        double unrelated = sim("bộ phận tính lương", "Phòng Kỹ thuật triển khai hệ thống");
        assertTrue(related > unrelated, "related=" + related + " unrelated=" + unrelated);
    }

    @Test
    @DisplayName("Có dấu và không dấu cùng kích hoạt khái niệm nên vẫn gần nhau")
    void accentVariantsShareConcepts() {
        assertTrue(sim("quên chấm công", "quen cham cong") > 0.3);
    }

    @Test
    @DisplayName("Câu 'quên chấm công, có bị trừ phép không' kích hoạt nhiều miền thay vì chỉ ATTENDANCE")
    void forgotCheckInShouldActivateAdjustmentOrLeave() {
        MultiDomainClassifier classifier = new MultiDomainClassifier(client, null);
        classifier.initAnchors();
        var result = classifier.classify("hôm nay tôi quên chấm công, có bị trừ phép không");
        assertTrue(result.activeDomains().contains(BusinessDomain.LEAVE)
                        || result.activeDomains().contains(BusinessDomain.ADJUSTMENT),
                "Domains=" + result.activeDomains());
        assertTrue(result.activeDomains().size() > 1, "Domains=" + result.activeDomains());
    }
}

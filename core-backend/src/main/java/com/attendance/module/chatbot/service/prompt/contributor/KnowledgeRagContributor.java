package com.attendance.module.chatbot.service.prompt.contributor;

import com.attendance.module.chatbot.service.prompt.PromptAssemblyContext;
import com.attendance.module.chatbot.service.prompt.PromptContextContributor;
import com.attendance.module.chatbot.service.prompt.PromptSection;
import org.springframework.stereotype.Component;

import java.util.Optional;

/**
 * Đóng góp tri thức quy chế RAG đã được lọc theo quyền truy cập (order = 50).
 */
@Component
public class KnowledgeRagContributor implements PromptContextContributor {

    @Override
    public int order() {
        return 50;
    }

    @Override
    public Optional<PromptSection> contribute(PromptAssemblyContext context) {
        String policyText = context.policyContextText();
        if (policyText == null || policyText.isBlank()) {
            return Optional.empty();
        }
        return Optional.of(new PromptSection("KNOWLEDGE_RAG",
                "TRI THỨC QUY CHẾ LIÊN QUAN (ĐÃ LỌC QUYỀN)", policyText.trim(), order()));
    }
}

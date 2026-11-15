package com.attendance.module.chatbot.service.prompt;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * Tổng hợp các PromptContextContributor thành PromptBundle thống nhất (SRP & OCP).
 */
@Service
public class PromptContextAssembler {

    private final List<PromptContextContributor> contributors;

    @Autowired
    public PromptContextAssembler(List<PromptContextContributor> contributors) {
        this.contributors = contributors != null ? List.copyOf(contributors) : Collections.emptyList();
    }

    public PromptBundle assemble(PromptAssemblyContext context) {
        if (context == null) {
            return new PromptBundle("", Collections.emptyList(), "");
        }
        List<PromptSection> sections = contributors.stream()
                .sorted(Comparator.comparingInt(PromptContextContributor::order))
                .map(c -> c.contribute(context))
                .flatMap(Optional::stream)
                .filter(s -> s.content() != null && !s.content().isBlank())
                .toList();

        StringBuilder sb = new StringBuilder();
        for (PromptSection section : sections) {
            sb.append("=== ").append(section.title()).append(" ===\n")
                    .append(section.content().trim()).append("\n\n");
        }
        sb.append("=== CÂU HỎI / YÊU CẦU HIỆN TẠI CỦA NGƯỜI DÙNG ===\n")
                .append(context.userMessage() != null ? context.userMessage() : "");

        return new PromptBundle(context.userMessage(), sections, sb.toString().trim());
    }
}

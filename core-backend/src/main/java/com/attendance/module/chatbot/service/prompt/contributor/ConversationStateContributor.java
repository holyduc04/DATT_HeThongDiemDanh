package com.attendance.module.chatbot.service.prompt.contributor;

import com.attendance.module.chatbot.dto.ChatTurnItem;
import com.attendance.module.chatbot.engine.context.ConversationEntityMemory;
import com.attendance.module.chatbot.engine.subject.EntityRef;
import com.attendance.module.chatbot.service.prompt.PromptAssemblyContext;
import com.attendance.module.chatbot.service.prompt.PromptContextContributor;
import com.attendance.module.chatbot.service.prompt.PromptSection;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Đóng góp lịch sử hội thoại gần nhất và ngữ cảnh thực thể đang tiêu điểm (order = 10).
 */
@Component
public class ConversationStateContributor implements PromptContextContributor {

    private static final int MAX_HISTORY_TURNS = 6;

    @Override
    public int order() {
        return 10;
    }

    @Override
    public Optional<PromptSection> contribute(PromptAssemblyContext context) {
        StringBuilder sb = new StringBuilder();
        List<ChatTurnItem> history = context.conversationHistory();
        if (history != null && !history.isEmpty()) {
            int from = Math.max(0, history.size() - MAX_HISTORY_TURNS);
            sb.append("Lịch sử hội thoại gần nhất:\n");
            for (int i = from; i < history.size(); i++) {
                ChatTurnItem turn = history.get(i);
                if (turn.userMessage() != null && !turn.userMessage().isBlank()) {
                    sb.append("- Người dùng: ").append(turn.userMessage().trim()).append("\n");
                }
                if (turn.botReply() != null && !turn.botReply().isBlank()) {
                    String compactReply = turn.botReply().replaceAll("\\s+", " ").trim();
                    if (compactReply.length() > 350) {
                        compactReply = compactReply.substring(0, 350) + "...";
                    }
                    sb.append("- Trợ lý: ").append(compactReply).append("\n");
                }
            }
        }

        ConversationEntityMemory.TurnSnapshot snap = context.activeTurnSnapshot();
        if (snap != null) {
            List<String> focus = new java.util.ArrayList<>();
            if (snap.resolvedUsers() != null && !snap.resolvedUsers().isEmpty()) {
                String users = snap.resolvedUsers().stream()
                        .map(EntityRef::displayName)
                        .filter(n -> n != null && !n.isBlank())
                        .limit(5)
                        .collect(Collectors.joining(", "));
                if (!users.isBlank()) {
                    focus.add("Nhân sự đang nhắc tới: " + users);
                }
            }
            if (snap.resolvedDepartment() != null && snap.resolvedDepartment().displayName() != null) {
                focus.add("Phòng ban đang nhắc tới: " + snap.resolvedDepartment().displayName());
            }
            if (snap.resolvedBranch() != null && snap.resolvedBranch().displayName() != null) {
                focus.add("Chi nhánh đang nhắc tới: " + snap.resolvedBranch().displayName());
            }
            if (!focus.isEmpty()) {
                sb.append("Tiêu điểm ngữ cảnh hiện hành: ").append(String.join(" | ", focus)).append("\n");
            }
        }

        ConversationEntityMemory.PendingDisambiguation pending = context.pendingDisambiguation();
        if (pending != null && pending.allCandidates() != null && !pending.allCandidates().isEmpty()) {
            sb.append("Đang có danh sách ")
                    .append(pending.allCandidates().size())
                    .append(" ứng viên chờ người dùng chọn/lọc thêm từ lượt trước.\n");
        }

        String text = sb.toString().trim();
        if (text.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(new PromptSection("CONVERSATION_STATE",
                "LỊCH SỬ HỘI THOẠI & NGỮ CẢNH ĐA LƯỢT", text, order()));
    }
}

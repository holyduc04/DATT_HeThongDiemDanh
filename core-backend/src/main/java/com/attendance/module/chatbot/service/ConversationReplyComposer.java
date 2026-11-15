package com.attendance.module.chatbot.service;

import com.attendance.module.chatbot.engine.executor.QueryPlanExecutor;
import com.attendance.module.chatbot.engine.relation.RelationOp;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Gives verified query results a conversational voice without asking a model to rewrite facts. */
public final class ConversationReplyComposer {
    private static final Pattern GREETING = Pattern.compile("^Chào [^\\n]+,\\s*\\n\\s*\\n");
    private static final Pattern DIRECTORY_HEADING = Pattern.compile("^Thông tin danh bạ công vụ của \\*\\*(.+?)\\*\\*:");
    private static final Pattern HELLO = Pattern.compile("(?iu)^(?:xin chào|chào|hello|hi|hey)(?:\\s+(?:bạn|bot))?[!?.\\s]*$");
    private static final Pattern THANKS = Pattern.compile("(?iu)^(?:cảm ơn|cám ơn|thanks|thank you|ok|được rồi|rõ rồi)(?:\\s+(?:bạn|nhé|nha))?[!?.\\s]*$");

    private ConversationReplyComposer() {
    }

    static String socialReply(String message) {
        if (message == null) return null;
        if (HELLO.matcher(message).matches()) {
            return "Chào bạn! Mình có thể giúp tra cứu chấm công, quy chế hoặc thông tin công vụ. Bạn đang cần hỗ trợ việc gì?";
        }
        if (THANKS.matcher(message).matches()) {
            return "Không có gì. Khi cần tra cứu thêm, bạn cứ hỏi mình nhé.";
        }
        return null;
    }

    public static String compose(QueryPlanExecutor.ExecutionResult result) {
        if (result == null || result.renderedAnswer() == null || result.renderedAnswer().isBlank()) {
            return result != null ? result.renderedAnswer() : null;
        }

        String answer = GREETING.matcher(result.renderedAnswer().trim()).replaceFirst("");
        if (result.status() == QueryPlanExecutor.ResolutionStatus.DATA_CONFLICT
                && result.plan() != null && result.plan().subjectPipeline() != null
                && result.plan().subjectPipeline().steps().contains(RelationOp.BRANCH_MANAGER)) {
            return "Mình đã tra chi nhánh bạn hỏi, nhưng người đang được gán phụ trách có chức danh "
                    + "không khớp với giám đốc chi nhánh. Vì vậy mình chưa thể xác nhận ai là giám đốc; "
                    + "thông tin tổ chức này cần được kiểm tra lại.";
        }
        if (result.status() == QueryPlanExecutor.ResolutionStatus.CLARIFICATION
                && answer.equals("Không xác định được quan hệ cần tra cứu từ câu hỏi này.")) {
            return "Mình chưa hiểu rõ người hoặc đơn vị bạn muốn nối tới trong câu này. "
                    + "Bạn nói rõ tên phòng ban hoặc chi nhánh và vai trò cần tìm giúp mình nhé?";
        }

        Matcher heading = DIRECTORY_HEADING.matcher(answer);
        if (heading.find()) {
            return heading.replaceFirst(Matcher.quoteReplacement(
                    "Mình tìm được thông tin công vụ của **" + heading.group(1) + "**:"));
        }
        return answer;
    }
}

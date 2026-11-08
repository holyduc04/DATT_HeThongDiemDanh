package com.attendance.module.chatbot.service;

import com.attendance.module.chatbot.engine.executor.QueryPlanExecutor;
import com.attendance.module.chatbot.engine.subject.SeedSpec;
import com.attendance.module.chatbot.engine.relation.RelationOp;
import com.attendance.module.chatbot.engine.relation.SubjectPipeline;
import com.attendance.module.chatbot.engine.ast.StructuredQueryPlan;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConversationReplyComposerTest {
    @Test
    void handlesShortSocialTurnsWithoutStartingADataLookup() {
        assertTrue(ConversationReplyComposer.socialReply("chào bạn").contains("Bạn đang cần hỗ trợ"));
        assertTrue(ConversationReplyComposer.socialReply("cảm ơn nhé").contains("Không có gì"));
        assertEquals(null, ConversationReplyComposer.socialReply("chào, cho tôi xem chấm công"));
    }

    @Test
    void keepsVerifiedDirectoryFactsButRemovesRepeatedGreeting() {
        String answer = "Chào Vũ Ngọc Mai,\n\nThông tin danh bạ công vụ của **Phòng Nhân sự**:\n"
                + "- **Tên bộ phận:** Phòng Nhân sự\n- **Email công vụ:** hr@example.local";
        var result = new QueryPlanExecutor.ExecutionResult(null, Set.of(), Set.of(), Set.of(), answer);
        String reply = ConversationReplyComposer.compose(result);
        assertTrue(reply.startsWith("Mình tìm được thông tin công vụ của **Phòng Nhân sự**:"));
        assertTrue(reply.contains("hr@example.local"));
        assertFalse(reply.startsWith("Chào Vũ Ngọc Mai"));
    }

    @Test
    void explainsBranchTitleConflictWithoutNamingAnUnverifiedDirector() {
        var plan = new StructuredQueryPlan("giám đốc chi nhánh của tôi",
                SubjectPipeline.of(SeedSpec.self(), RelationOp.BRANCH, RelationOp.BRANCH_MANAGER), null, List.of());
        var result = new QueryPlanExecutor.ExecutionResult(plan, Set.of(), Set.of(), Set.of(),
                "Dữ liệu chi nhánh đang gán người phụ trách có chức danh không khớp giám đốc chi nhánh.",
                QueryPlanExecutor.ResolutionStatus.DATA_CONFLICT);
        String reply = ConversationReplyComposer.compose(result);
        assertTrue(reply.contains("chưa thể xác nhận ai là giám đốc"));
        assertFalse(reply.contains("Trần Quốc Bảo"));
    }
}

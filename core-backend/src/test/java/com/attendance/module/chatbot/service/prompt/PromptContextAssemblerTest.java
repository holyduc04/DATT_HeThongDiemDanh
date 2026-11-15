package com.attendance.module.chatbot.service.prompt;

import com.attendance.module.auth.model.User;
import com.attendance.module.chatbot.service.contract.ActionStateEnvelope;
import com.attendance.module.chatbot.service.contract.CoreFactEnvelope;
import com.attendance.module.chatbot.service.contract.FactOutcome;
import com.attendance.module.chatbot.service.prompt.contributor.ConversationStateContributor;
import com.attendance.module.chatbot.service.prompt.contributor.CoreEnvelopeContributor;
import com.attendance.module.chatbot.service.prompt.contributor.DomainSchemaCatalogContributor;
import com.attendance.module.chatbot.service.prompt.contributor.KnowledgeRagContributor;
import com.attendance.module.chatbot.service.prompt.contributor.RequesterScopeContributor;
import com.attendance.module.chatbot.service.synthesis.OfflineFallbackSynthesizer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PromptContextAssemblerTest {

    @Test
    @DisplayName("SOLID ASSEMBLER: Sắp xếp sections theo order và xuất đủ publicCandidates cho Model tự đàm phán")
    void shouldAssembleOrderedSectionsIncludingPublicCandidatesAndActionState() {
        PromptContextAssembler assembler = new PromptContextAssembler(List.of(
                new KnowledgeRagContributor(),
                new CoreEnvelopeContributor(),
                new RequesterScopeContributor(null),
                new DomainSchemaCatalogContributor(null),
                new ConversationStateContributor()
        ));

        User user = User.builder()
                .id(1L)
                .fullName("Nguyễn Văn A")
                .email("a.nv@congty.com")
                .role("ROLE_EMPLOYEE")
                .build();

        CoreFactEnvelope factEnvelope = new CoreFactEnvelope(
                FactOutcome.AMBIGUOUS_CANDIDATES,
                "USER_DIRECTORY_AMBIGUOUS",
                Map.of("departmentName", "Phòng Kỹ thuật"),
                List.of(
                        Map.of("fullName", "Lê Văn 1", "department", "Phòng Kỹ thuật"),
                        Map.of("fullName", "Lê Văn 2", "department", "Phòng Kỹ thuật")
                ),
                8,
                "Tìm thấy 8 nhân sự phù hợp."
        );

        ActionStateEnvelope actionEnvelope = new ActionStateEnvelope(
                "CREATE_LEAVE_REQUEST",
                "Đơn xin nghỉ phép",
                "AWAITING_SLOTS",
                null,
                List.of("ngày nghỉ", "lý do"),
                List.of("Quản lý trực tiếp: Trần Văn B"),
                "Bạn vui lòng cung cấp ngày nghỉ."
        );

        PromptAssemblyContext ctx = new PromptAssemblyContext(
                "hiển thị nốt số nhân sự còn lại",
                user,
                null,
                Collections.emptyList(),
                null,
                null,
                factEnvelope,
                null,
                actionEnvelope,
                "Quy chế nghỉ phép năm: tối đa 12 ngày.",
                Collections.emptyList(),
                null
        );

        PromptBundle bundle = assembler.assemble(ctx);
        String prompt = bundle.renderedPrompt();

        assertFalse(bundle.sections().isEmpty());
        assertTrue(prompt.contains("AMBIGUOUS_CANDIDATES"));
        assertTrue(prompt.contains("hiển thị 2/8"));
        assertTrue(prompt.contains("Lê Văn 1"));
        assertTrue(prompt.contains("ACTION & WORKFLOW ASSISTANCE"));
        assertTrue(prompt.contains("TUYỆT ĐỐI KHÔNG tự ý suy đoán là ngày hôm nay hay ngày mai"));
        assertTrue(prompt.contains("hiển thị nốt số nhân sự còn lại"));

        int requesterIdx = prompt.indexOf("HỒ SƠ & PHẠM VI QUYỀN CỦA NGƯỜI ĐANG HỎI");
        int coreIdx = prompt.indexOf("DỮ LIỆU SỰ THẬT & TRẠNG THÁI TÁC VỤ TỪ CORE");
        int ragIdx = prompt.indexOf("TRI THỨC QUY CHẾ LIÊN QUAN");
        assertTrue(requesterIdx >= 0);
        assertTrue(requesterIdx < coreIdx);
        assertTrue(coreIdx < ragIdx);
    }

    @Test
    @DisplayName("OFFLINE FALLBACK SYNTHESIZER: Ưu tiên CoreFactEnvelope.offlineFallbackText khi LLM offline")
    void shouldSynthesizeOfflineFallbackFromFactEnvelope() {
        OfflineFallbackSynthesizer synthesizer = new OfflineFallbackSynthesizer();
        CoreFactEnvelope fact = new CoreFactEnvelope(
                FactOutcome.RESOLVED,
                "ATTENDANCE_SUMMARY",
                Map.of(),
                List.of(),
                0,
                "Tháng này bạn đã đi làm 20 ngày."
        );
        PromptAssemblyContext ctx = new PromptAssemblyContext(
                "tháng này tôi đi làm mấy ngày",
                null, null, Collections.emptyList(), null, null,
                fact, null, null, null, Collections.emptyList(), null
        );
        var replyOpt = synthesizer.synthesize("sys", new PromptBundle("", List.of(), ""), ctx);
        assertTrue(replyOpt.isPresent());
        assertEquals("Tháng này bạn đã đi làm 20 ngày.", replyOpt.get().getReply());
    }
}

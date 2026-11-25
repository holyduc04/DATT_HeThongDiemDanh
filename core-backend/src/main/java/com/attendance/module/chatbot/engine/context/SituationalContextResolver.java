package com.attendance.module.chatbot.engine.context;

import com.attendance.module.auth.model.User;
import com.attendance.module.auth.service.DataScopeService;
import com.attendance.module.chatbot.dto.ChatTurnItem;
import com.attendance.module.chatbot.engine.action.ActionContract;
import com.attendance.module.chatbot.engine.action.ActionRegistry;
import com.attendance.module.chatbot.engine.executor.QueryPlanExecutor;
import com.attendance.module.chatbot.engine.logic.AttributeKey;
import com.attendance.module.chatbot.engine.logic.ProjectionClause;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Bộ giải quyết ngữ cảnh tình huống &amp; bồi phụ thuộc Nhịp 2 ({@code SituationalContextResolver}):
 * <ul>
 *   <li>Phân loại chế độ hội tụ ({@link InquiryResolutionMode#DIRECT_MODE} vs {@link InquiryResolutionMode#SITUATIONAL_MODE}).</li>
 *   <li>Nhịp 1: Phát hiện trạng thái chạm biên trên dữ kiện thật ({@code hitBoundaryState}, vd: {@code LEAVE_BALANCE == 0},
 *       chưa điểm danh / đi muộn / sai lệch bảng lương).</li>
 *   <li>Nhịp 2 — Phụ thuộc ngữ cảnh: Phát hiện đại từ chỉ định nối tiếp (<i>"15 phút này"</i>, <i>"quy định đó"</i>, <i>"việc này"</i>),
 *       lột vỏ từ nhiễu giả định và nối chủ đề lượt hỏi trước từ {@link ConversationEntityMemory} để tìm kiếm Hybrid RAG không bị tuột ngữ cảnh.</li>
 *   <li>Nhịp 2 — Phụ thuộc hành động (Chốt Kiểm Chứng 3): Tra động {@link ActionRegistry#getAuthorizedContracts(User, DataScopeService)}
 *       để đính kèm các {@link ActionContract} khớp Domain + Token ngữ nghĩa vào hướng xử lý hỗ trợ của {@link DraftSlot}.</li>
 * </ul>
 */
@Component
public class SituationalContextResolver {

    public static final String SIGNAL_LEAVE_BALANCE_ZERO = "LEAVE_BALANCE_ZERO";
    public static final String SIGNAL_ATTENDANCE_UNRECORDED_OR_LATE = "ATTENDANCE_UNRECORDED_OR_LATE";
    public static final String SIGNAL_SHIFT_CHANGE_NEEDED = "SHIFT_CHANGE_NEEDED";
    public static final String SIGNAL_PAYROLL_DISCREPANCY = "PAYROLL_DISCREPANCY";
    public static final String SIGNAL_SITUATIONAL_POLICY = "SITUATIONAL_POLICY";

    private static final Pattern SITUATIONAL_INQUIRY_PATTERN = Pattern.compile(
            "(?iu).*(?:\\bnếu\\b|\\bnếi\\b|nếu như|giả sử|lỡ như|chẳng may|trường hợp.*?(?:thì|sao|thế nào|xử lý)"
                    + "|thì sao\\b|thì như thế nào|xử lý thế nào|xử lý ra sao|có bị phạt|có bị trừ|có sao không"
                    + "|phải làm sao|làm thế nào|làm sao bây giờ|muốn nghỉ.*?(?:nhưng|mà|còn 0|hết phép)"
                    + "|tuần sau.*?(?:muốn nghỉ|xin nghỉ|định nghỉ)|(?:quên|chưa)\\s+(?:điểm danh|chấm công|check[-\\s]?in).*?(?:sao|thế nào|phạt)?).*"
    );

    private static final Pattern CONTEXTUAL_CARRY_OVER_CUE = Pattern.compile(
            "(?iu).*(?:\\d+\\s*phút\\s+(?:này|đó|ấy)|phút\\s+(?:này|đó|ấy)|thời gian\\s+(?:này|đó|ấy)"
                    + "|mức\\s+(?:này|đó|ấy)|quy định\\s+(?:này|đó|ấy)|quy chế\\s+(?:này|đó|ấy)|điều khoản\\s+(?:này|đó|ấy)"
                    + "|trường hợp\\s+(?:này|đó|ấy)|việc\\s+(?:này|đó|ấy)|lỗi\\s+(?:này|đó|ấy)|vi phạm\\s+(?:này|đó|ấy)"
                    + "|như vậy\\s+thì|vậy\\s+nếu|thế\\s+nếu|sau\\s+khoảng\\s+(?:này|đó)|quá\\s+mức\\s+(?:này|đó)).*"
    );

    private static final Pattern HYPOTHETICAL_NOISE_TOKENS = Pattern.compile(
            "(?iu)(?:^(?:vậy\\s+|thế\\s+|cho\\s+(?:tôi|mình|em)\\s+hỏi\\s+)?(?:nếu\\s+như|nếu|giả\\s+sử\\s+như|giả\\s+sử|lỡ\\s+như|lỡ|chẳng\\s+may)\\s+"
                    + "|\\b(?:thì\\s+sao|thì\\s+như\\s+thế\\s+nào|thì\\s+xử\\s+lý\\s+thế\\s+nào|có\\s+sao\\s+không|vậy\\s+ạ|nhé|ạ)\\b"
                    + "|\\b(?:này|đó|ấy)\\b(?=[\\s,?.!]|$)"
                    + "|\\bmà\\b(?=\\s+(?:chưa|không|quên|quá|bị)))"
    );

    private static final Pattern ZERO_LEAVE_BALANCE_VALUE = Pattern.compile(
            "(?iu)(?:số ngày phép còn lại|quỹ phép[^:\\n]*|phép năm[^:\\n]*):\\s*\\**\\s*0(?:[.,]0+)?\\s*(?:ngày)?\\b"
                    + "|\\bcòn\\s+0(?:[.,]0+)?\\s*ngày\\s*phép\\b"
                    + "|\\bphép\\s+năm\\s+còn\\s+0(?:[.,]0+)?\\s*ngày\\b"
    );

    private static final Pattern POLICY_TITLE_IN_REPLY = Pattern.compile(
            "(?:VĂN BẢN:\\s*\"([^\"]+)\"|Theo\\s+(Quy\\s+chế[^,\\n.]+))"
    );

    private static final Set<String> VIETNAMESE_STOPWORDS = Set.of(
            "của", "và", "các", "những", "cho", "khi", "nếu", "thì", "sao", "này", "đó", "ấy",
            "tôi", "mình", "bạn", "được", "không", "như", "thế", "nào", "với", "trong", "ngoài",
            "hoặc", "hay", "cần", "muốn", "xin", "hỏi", "về", "là", "có", "bị", "mà", "để", "tạo", "đơn"
    );

    public record BoundaryDetectionResult(
            boolean hitBoundaryState,
            String signalCode,
            String domain
    ) {
        public static BoundaryDetectionResult none(String domain) {
            return new BoundaryDetectionResult(false, null, domain);
        }
    }

    public record ContextualQueryResolution(
            String originalQuery,
            String cleanedQuery,
            String resolvedQuery,
            boolean contextCarriedOver,
            String carriedTopic
    ) {}

    public record ActionSupportResolution(
            List<String> matchedActionCodes,
            List<ActionContract> matchedContracts,
            String formattedGuidance
    ) {
        public static ActionSupportResolution empty() {
            return new ActionSupportResolution(Collections.emptyList(), Collections.emptyList(), null);
        }

        public boolean hasGuidance() {
            return formattedGuidance != null && !formattedGuidance.isBlank();
        }
    }

    @Autowired(required = false)
    private ConversationEntityMemory conversationEntityMemory;

    @Autowired(required = false)
    private ActionRegistry actionRegistry;

    @Autowired(required = false)
    private DataScopeService dataScopeService;

    @Autowired
    public SituationalContextResolver() {
    }

    public SituationalContextResolver(
            ConversationEntityMemory conversationEntityMemory,
            ActionRegistry actionRegistry,
            DataScopeService dataScopeService) {
        this.conversationEntityMemory = conversationEntityMemory;
        this.actionRegistry = actionRegistry;
        this.dataScopeService = dataScopeService;
    }

    /**
     * Phân loại chế độ hội tụ của lượt hội thoại ({@link InquiryResolutionMode#DIRECT_MODE} hoặc {@link InquiryResolutionMode#SITUATIONAL_MODE}).
     */
    public static InquiryResolutionMode classifyResolutionMode(String userMessage) {
        return isSituationalInquiry(userMessage)
                ? InquiryResolutionMode.SITUATIONAL_MODE
                : InquiryResolutionMode.DIRECT_MODE;
    }

    /**
     * Kiểm tra câu hỏi có cấu trúc tình huống / giả định ("nếu... thì sao", "trường hợp... xử lý thế nào")
     * hoặc đại từ nối tiếp quy chế cần suy luận áp dụng hay không.
     */
    public static boolean isSituationalInquiry(String text) {
        if (text == null || text.isBlank()) {
            return false;
        }
        String trimmed = text.trim();
        return SITUATIONAL_INQUIRY_PATTERN.matcher(trimmed).matches()
                || CONTEXTUAL_CARRY_OVER_CUE.matcher(trimmed).matches();
    }

    /**
     * Kiểm tra câu hỏi có chứa đại từ chỉ định nối tiếp ngữ cảnh quy chế/tình huống lượt trước
     * ("15 phút này", "quy định đó", "trường hợp này", "việc này"...) hay không.
     */
    public static boolean hasContextualCarryOverCue(String text) {
        if (text == null || text.isBlank()) {
            return false;
        }
        return CONTEXTUAL_CARRY_OVER_CUE.matcher(text.trim()).matches();
    }

    /**
     * Lột vỏ từ nhiễu giả định ("nếu như", "giả sử", "thì sao", "này", "đó"...) để giữ lại từ khóa nghiệp vụ cốt lõi.
     */
    public static String stripHypotheticalNoise(String text) {
        if (text == null || text.isBlank()) {
            return "";
        }
        String cleaned = HYPOTHETICAL_NOISE_TOKENS.matcher(text.trim()).replaceAll(" ");
        cleaned = cleaned.replaceAll("[?!.,;]+", " ").replaceAll("\\s+", " ").trim();
        return cleaned.isEmpty() ? text.trim() : cleaned;
    }

    /**
     * Nhịp 1: Phát hiện trạng thái chạm biên trên kết quả truy vấn CSDL hoặc câu hỏi tình huống.
     */
    public BoundaryDetectionResult detectBoundaryState(
            String entityOrTopic,
            QueryPlanExecutor.ExecutionResult execution,
            String renderedAnswer,
            String userMessage,
            String slotQuery) {
        String domain = normalizeDomain(entityOrTopic, execution);
        String effectiveSlotQuery = (slotQuery != null && !slotQuery.isBlank())
                ? slotQuery.trim()
                : (userMessage != null ? userMessage.trim() : "");
        String lowerSlotQ = effectiveSlotQuery.toLowerCase(Locale.ROOT);
        String lowerFullQ = (userMessage != null ? userMessage : effectiveSlotQuery).toLowerCase(Locale.ROOT);
        String answer = renderedAnswer != null ? renderedAnswer : (execution != null && execution.renderedAnswer() != null ? execution.renderedAnswer() : "");

        // 1. Trạng thái biên Nghỉ phép: LEAVE_BALANCE == 0 ngày
        if ("LEAVE".equals(domain) || lowerSlotQ.contains("phép") || lowerSlotQ.contains("muốn nghỉ") || lowerSlotQ.contains("xin nghỉ")) {
            if (ZERO_LEAVE_BALANCE_VALUE.matcher(answer).find()
                    || ZERO_LEAVE_BALANCE_VALUE.matcher(effectiveSlotQuery).find()
                    || (lowerSlotQ.contains("hết phép") && (lowerSlotQ.contains("nghỉ") || "LEAVE".equals(domain)))) {
                return new BoundaryDetectionResult(true, SIGNAL_LEAVE_BALANCE_ZERO, "LEAVE");
            }
        }

        // 2. Trạng thái biên Chấm công: hỏi tình huống chưa điểm danh / quên chấm công / đi muộn / lỗi thiết bị
        if (("ATTENDANCE".equals(domain) || lowerSlotQ.contains("điểm danh") || lowerSlotQ.contains("chấm công")
                || lowerSlotQ.contains("check-in") || lowerSlotQ.contains("check in") || lowerSlotQ.contains("đi muộn"))
                && (isSituationalInquiry(effectiveSlotQuery) || isSituationalInquiry(lowerFullQ)
                || lowerSlotQ.contains("chưa điểm danh") || lowerSlotQ.contains("chưa chấm công")
                || lowerSlotQ.contains("quên chấm công") || lowerSlotQ.contains("quên điểm danh")
                || lowerSlotQ.contains("lỗi thiết bị"))) {
            return new BoundaryDetectionResult(true, SIGNAL_ATTENDANCE_UNRECORDED_OR_LATE, "ATTENDANCE");
        }

        // 3. Trạng thái biên Lịch ca: muốn đổi ca / bận đột xuất trùng ca
        if (("SHIFT".equals(domain) || "SCHEDULE".equals(domain) || lowerSlotQ.contains("ca làm"))
                && (isSituationalInquiry(effectiveSlotQuery) || isSituationalInquiry(lowerFullQ))
                && (lowerSlotQ.contains("đổi ca") || lowerSlotQ.contains("bận") || lowerSlotQ.contains("chuyển ca"))) {
            return new BoundaryDetectionResult(true, SIGNAL_SHIFT_CHANGE_NEEDED, "SHIFT");
        }

        // 4. Trạng thái biên Lương: thắc mắc sai lệch lương / thiếu công tính lương
        if (("PAYROLL".equals(domain) || "ADJUSTMENT".equals(domain) || lowerSlotQ.contains("lương"))
                && (isSituationalInquiry(effectiveSlotQuery) || isSituationalInquiry(lowerFullQ))
                && (lowerSlotQ.contains("sai lệch") || lowerSlotQ.contains("thiếu lương") || lowerSlotQ.contains("điều chỉnh") || lowerSlotQ.contains("khiếu nại"))) {
            return new BoundaryDetectionResult(true, SIGNAL_PAYROLL_DISCREPANCY, "PAYROLL");
        }

        return BoundaryDetectionResult.none(domain);
    }

    /**
     * Nhịp 2 — Phụ thuộc ngữ cảnh: Lột vỏ từ nhiễu giả định và nối chủ đề lượt hỏi trước từ {@link ConversationEntityMemory}.
     */
    public ContextualQueryResolution resolveContextualPolicyQuery(
            String rawQuery,
            String fullUserMessage,
            Long requesterUserId) {
        return resolveContextualPolicyQuery(rawQuery, fullUserMessage, requesterUserId, this.conversationEntityMemory);
    }

    public ContextualQueryResolution resolveContextualPolicyQuery(
            String rawQuery,
            String fullUserMessage,
            Long requesterUserId,
            ConversationEntityMemory memory) {
        String base = (rawQuery != null && !rawQuery.isBlank())
                ? rawQuery.trim()
                : (fullUserMessage != null ? fullUserMessage.trim() : "");
        String cleaned = stripHypotheticalNoise(base);
        boolean hasCarryOver = hasContextualCarryOverCue(base) || hasContextualCarryOverCue(fullUserMessage);
        boolean situational = isSituationalInquiry(base) || isSituationalInquiry(fullUserMessage);

        String carriedTopic = null;
        if ((hasCarryOver || situational) && memory != null && requesterUserId != null) {
            List<ChatTurnItem> recentTurns = memory.getRecentTurns(requesterUserId);
            if (recentTurns != null && !recentTurns.isEmpty()) {
                for (int i = recentTurns.size() - 1; i >= 0; i--) {
                    ChatTurnItem turn = recentTurns.get(i);
                    if (turn == null) continue;
                    String prevUserMsg = turn.userMessage() != null ? turn.userMessage().trim() : "";
                    if (!prevUserMsg.isBlank() && !prevUserMsg.equalsIgnoreCase(fullUserMessage != null ? fullUserMessage.trim() : "")) {
                        carriedTopic = extractCoreTopicFromTurn(prevUserMsg, turn.botReply());
                        if (carriedTopic != null && !carriedTopic.isBlank()) {
                            break;
                        }
                    }
                }
            }
        }

        StringBuilder resolved = new StringBuilder(cleaned);
        boolean carried = false;
        if (carriedTopic != null && !carriedTopic.isBlank()
                && !cleaned.toLowerCase(Locale.ROOT).contains(carriedTopic.toLowerCase(Locale.ROOT))) {
            resolved.append(" ").append(carriedTopic.trim());
            carried = true;
        }

        // Bổ sung neo ngữ nghĩa miền chấm công/quy chế khi câu tình huống nói về "15 phút" / "chưa điểm danh" / "đi muộn"
        String lowerResolved = resolved.toString().toLowerCase(Locale.ROOT);
        if ((lowerResolved.contains("15 phút") || lowerResolved.contains("điểm danh")
                || lowerResolved.contains("chấm công") || lowerResolved.contains("đi muộn"))
                && !lowerResolved.contains("thời gian linh hoạt")) {
            resolved.append(" quy định thời gian làm việc thời gian linh hoạt đầu giờ chấm công đi muộn xử lý vi phạm");
        }

        return new ContextualQueryResolution(
                base,
                cleaned,
                resolved.toString().replaceAll("\\s+", " ").trim(),
                carried,
                carriedTopic
        );
    }

    /**
     * Nhịp 2 — Phụ thuộc hành động (Chốt Kiểm Chứng 3):
     * Tra động {@link ActionRegistry#getAuthorizedContracts(User, DataScopeService)} để tìm các {@link ActionContract}
     * mà người dùng có quyền thực thi, khớp với Domain + Token ngữ nghĩa của tình huống / trạng thái biên.
     */
    public ActionSupportResolution resolveAuthorizedActionSupport(
            User currentUser,
            String entityOrTopic,
            String boundarySignalCode,
            String userMessage,
            String primaryEvidenceText) {
        return resolveAuthorizedActionSupport(
                currentUser,
                this.actionRegistry,
                this.dataScopeService,
                entityOrTopic,
                boundarySignalCode,
                userMessage,
                primaryEvidenceText
        );
    }

    public ActionSupportResolution resolveAuthorizedActionSupport(
            User currentUser,
            ActionRegistry registry,
            DataScopeService scopeService,
            String entityOrTopic,
            String boundarySignalCode,
            String userMessage,
            String primaryEvidenceText) {
        if (registry == null) {
            return ActionSupportResolution.empty();
        }
        List<ActionContract> authorized = resolveAuthorizedContractsSafe(registry, currentUser, scopeService);
        if (authorized.isEmpty()) {
            return ActionSupportResolution.empty();
        }

        String contextText = ((userMessage != null ? userMessage : "") + " "
                + (primaryEvidenceText != null ? primaryEvidenceText : "")).toLowerCase(Locale.ROOT);
        String domain = entityOrTopic != null ? entityOrTopic.trim().toUpperCase(Locale.ROOT) : "GENERAL";

        List<ActionContract> matched = new ArrayList<>();
        for (ActionContract contract : authorized) {
            if (contract == null) continue;
            if (matchesDomainOrSemanticTokens(contract, domain, boundarySignalCode, contextText)) {
                matched.add(contract);
            }
        }

        if (matched.isEmpty()) {
            return ActionSupportResolution.empty();
        }

        List<String> codes = matched.stream()
                .map(this::resolveActionCode)
                .filter(c -> !c.isBlank())
                .toList();
        String guidance = formatGroundedActionGuidance(boundarySignalCode, domain, matched);
        return new ActionSupportResolution(codes, matched, guidance);
    }

    /**
     * Tiện ích hội tụ Nhịp 2 trực tiếp trên một {@link DraftSlot} chưa {@link SlotSealState#SEALED}.
     */
    public void enrichAndSealSlotAtPass2(
            DraftSlot slot,
            User currentUser,
            String fullUserMessage) {
        if (slot == null || slot.getSealState() == SlotSealState.SEALED) {
            return;
        }
        if (slot.isSafetyBypass()) {
            slot.tryFastSealAtPass1(InquiryResolutionMode.DIRECT_MODE);
            return;
        }

        Long uid = currentUser != null ? currentUser.getId() : null;
        ContextualQueryResolution ctxQuery = slot.getDomainType() == DraftSlot.SlotDomainType.POLICY_RAG
                ? resolveContextualPolicyQuery(slot.getRawQuery(), fullUserMessage, uid)
                : null;

        String slotFocusedMessage = (slot.getRawQuery() != null && !slot.getRawQuery().isBlank())
                ? slot.getRawQuery()
                : fullUserMessage;
        ActionSupportResolution actionSupport = resolveAuthorizedActionSupport(
                currentUser,
                slot.getEntityOrTopic(),
                slot.getBoundarySignalCode(),
                slotFocusedMessage,
                slot.getPrimaryEvidenceText()
        );

        String reason = slot.isHitBoundaryState()
                ? "BOUNDARY_STATE_CONVERGED_PASS_2"
                : "SITUATIONAL_CONVERGED_PASS_2";

        slot.enrichAndSealAtPass2(
                ctxQuery != null ? ctxQuery.resolvedQuery() : null,
                null,
                actionSupport.matchedActionCodes(),
                actionSupport.formattedGuidance(),
                reason
        );
    }

    private List<ActionContract> resolveAuthorizedContractsSafe(
            ActionRegistry registry,
            User currentUser,
            DataScopeService scopeService) {
        if (currentUser != null && scopeService != null) {
            return registry.getAuthorizedContracts(currentUser, scopeService);
        }
        // Fallback an toàn cho unit test khi không inject DataScopeService: chỉ lấy các contract công khai (requiredPermission == null)
        return registry.getAllContracts().stream()
                .filter(c -> c != null && (c.getRequiredPermission() == null || c.getRequiredPermission().isBlank()))
                .sorted(Comparator.comparing(this::resolveActionCode))
                .toList();
    }

    private boolean matchesDomainOrSemanticTokens(
            ActionContract contract,
            String domain,
            String boundarySignalCode,
            String lowerContextText) {
        String code = resolveActionCode(contract);
        String contractText = ((contract.getTitle() != null ? contract.getTitle() : "") + " "
                + (contract.getDescription() != null ? contract.getDescription() : "") + " "
                + String.join(" ", contract.getSemanticTriggers() != null ? contract.getSemanticTriggers() : List.of()))
                .toLowerCase(Locale.ROOT);

        // 1. Khớp theo tín hiệu chạm biên tường minh
        if (SIGNAL_LEAVE_BALANCE_ZERO.equals(boundarySignalCode)) {
            if (code.contains("LEAVE") || contractText.contains("nghỉ phép") || contractText.contains("nghỉ không hưởng lương")) {
                return true;
            }
        }
        if (SIGNAL_ATTENDANCE_UNRECORDED_OR_LATE.equals(boundarySignalCode)) {
            if (code.contains("ATTENDANCE") || code.contains("EXPLANATION") || contractText.contains("giải trình chấm công")) {
                return true;
            }
        }
        if (SIGNAL_SHIFT_CHANGE_NEEDED.equals(boundarySignalCode)) {
            if (code.contains("SHIFT") || contractText.contains("đổi ca")) {
                return true;
            }
        }
        if (SIGNAL_PAYROLL_DISCREPANCY.equals(boundarySignalCode)) {
            if (code.contains("PAYROLL") || contractText.contains("điều chỉnh lương") || contractText.contains("bảng lương")) {
                return true;
            }
        }

        // 2. Khớp theo Domain + từ khóa ngữ cảnh câu hỏi / bằng chứng
        if (("ATTENDANCE".equals(domain) || lowerContextText.contains("điểm danh") || lowerContextText.contains("chấm công")
                || lowerContextText.contains("đi muộn") || lowerContextText.contains("15 phút") || lowerContextText.contains("về sớm"))
                && (code.contains("ATTENDANCE") || code.contains("EXPLANATION") || contractText.contains("giải trình chấm công"))) {
            return true;
        }
        if (("LEAVE".equals(domain) || lowerContextText.contains("nghỉ phép") || lowerContextText.contains("muốn nghỉ")
                || lowerContextText.contains("xin nghỉ") || lowerContextText.contains("phép năm"))
                && (code.contains("LEAVE") || contractText.contains("nghỉ phép"))) {
            return true;
        }
        if (("SHIFT".equals(domain) || "SCHEDULE".equals(domain) || lowerContextText.contains("đổi ca") || lowerContextText.contains("chuyển ca"))
                && (code.contains("SHIFT") || contractText.contains("đổi ca"))) {
            return true;
        }
        if (("PAYROLL".equals(domain) || "ADJUSTMENT".equals(domain) || lowerContextText.contains("sai lệch lương")
                || lowerContextText.contains("điều chỉnh lương") || lowerContextText.contains("khiếu nại lương"))
                && (code.contains("PAYROLL") || contractText.contains("điều chỉnh lương"))) {
            return true;
        }

        // 3. Khớp động tổng quát theo độ phủ token ngữ nghĩa (hỗ trợ mọi ActionContract plug-and-play mới)
        Set<String> contractTokens = extractSignificantTokens(contractText);
        if (contractTokens.isEmpty()) {
            return false;
        }
        int matchedTokens = 0;
        for (String token : contractTokens) {
            if (lowerContextText.contains(token)) {
                matchedTokens++;
            }
        }
        return matchedTokens >= 2;
    }

    private String formatGroundedActionGuidance(
            String boundarySignalCode,
            String domain,
            List<ActionContract> matchedContracts) {
        StringBuilder sb = new StringBuilder();
        if (SIGNAL_LEAVE_BALANCE_ZERO.equals(boundarySignalCode)) {
            ActionContract leaveContract = matchedContracts.get(0);
            sb.append("Hướng xử lý gợi ý (từ danh mục tác vụ hệ thống): ")
              .append("Mặc dù quỹ phép năm hiện tại là **0 ngày**, hệ thống không khóa quyền xin nghỉ của bạn. ")
              .append("Bạn vẫn có thể trao đổi với quản lý hoặc tạo **")
              .append(leaveContract.getTitle())
              .append("** (`").append(resolveActionCode(leaveContract)).append("` — ")
              .append(leaveContract.getDescription())
              .append(") theo diện **Nghỉ không hưởng lương**, **Nghỉ việc riêng** hoặc **Nghỉ ốm** tùy trường hợp thực tế.");
            return sb.toString();
        }

        if (SIGNAL_ATTENDANCE_UNRECORDED_OR_LATE.equals(boundarySignalCode)) {
            ActionContract attContract = matchedContracts.get(0);
            sb.append("Hướng xử lý gợi ý (từ danh mục tác vụ hệ thống): ")
              .append("Trong trường hợp chưa kịp điểm danh, quên chấm công, lỗi thiết bị hoặc đi muộn có lý do chính đáng, ")
              .append("bạn có thể tạo **")
              .append(attContract.getTitle())
              .append("** (`").append(resolveActionCode(attContract)).append("` — ")
              .append(attContract.getDescription())
              .append(") để gửi người quản lý phê duyệt.");
            return sb.toString();
        }

        sb.append("Hướng xử lý gợi ý (từ danh mục tác vụ hệ thống hỗ trợ):");
        for (ActionContract contract : matchedContracts) {
            sb.append("\n- **").append(contract.getTitle()).append("** (`")
              .append(resolveActionCode(contract)).append("`): ")
              .append(contract.getDescription());
        }
        return sb.toString();
    }

    private String resolveActionCode(ActionContract contract) {
        if (contract == null) return "";
        if (contract.getActionCode() != null && !contract.getActionCode().isBlank()) {
            return contract.getActionCode().trim().toUpperCase(Locale.ROOT);
        }
        if (contract.getActionType() != null) {
            return contract.getActionType().name();
        }
        return "";
    }

    private static String normalizeDomain(String entityOrTopic, QueryPlanExecutor.ExecutionResult execution) {
        if (entityOrTopic != null && !entityOrTopic.isBlank() && !"USER".equalsIgnoreCase(entityOrTopic)) {
            return entityOrTopic.trim().toUpperCase(Locale.ROOT);
        }
        if (execution != null && execution.plan() != null && execution.plan().projections() != null) {
            for (ProjectionClause p : execution.plan().projections()) {
                if (p != null && p.attribute() != null) {
                    AttributeKey attr = p.attribute();
                    if (attr == AttributeKey.LEAVE_BALANCE) return "LEAVE";
                    if (attr == AttributeKey.CHECKIN_STATUS || attr == AttributeKey.CHECKIN_TIME) return "ATTENDANCE";
                    if (attr == AttributeKey.ASSIGNED_SHIFT) return "SHIFT";
                    if (attr == AttributeKey.BASE_SALARY) return "PAYROLL";
                    if (attr.getRootEntity() != null) {
                        return attr.getRootEntity().name();
                    }
                }
            }
        }
        return entityOrTopic != null ? entityOrTopic.trim().toUpperCase(Locale.ROOT) : "GENERAL";
    }

    private static String extractCoreTopicFromTurn(String prevUserMessage, String prevBotReply) {
        String cleanedPrevQ = stripHypotheticalNoise(prevUserMessage);
        StringBuilder topic = new StringBuilder(cleanedPrevQ);
        if (prevBotReply != null && !prevBotReply.isBlank()) {
            Matcher m = POLICY_TITLE_IN_REPLY.matcher(prevBotReply);
            if (m.find()) {
                String title = m.group(1) != null ? m.group(1) : m.group(2);
                if (title != null && !title.isBlank()
                        && !cleanedPrevQ.toLowerCase(Locale.ROOT).contains(title.toLowerCase(Locale.ROOT))) {
                    topic.append(" ").append(title.trim());
                }
            }
        }
        return topic.toString().replaceAll("\\s+", " ").trim();
    }

    private static Set<String> extractSignificantTokens(String text) {
        if (text == null || text.isBlank()) {
            return Collections.emptySet();
        }
        String[] parts = text.toLowerCase(Locale.ROOT).split("[^\\p{L}\\p{N}]+");
        Set<String> tokens = new LinkedHashSet<>();
        for (String p : parts) {
            if (p.length() >= 3 && !VIETNAMESE_STOPWORDS.contains(p)) {
                tokens.add(p);
            }
        }
        return tokens;
    }
}

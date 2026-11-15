package com.attendance.module.chatbot.service;

import com.attendance.module.auth.model.Department;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.service.AuthenticatedUserService;
import com.attendance.module.chatbot.context.*;
import com.attendance.module.chatbot.dto.ChatRequest;
import com.attendance.module.chatbot.dto.ChatResponse;
import com.attendance.module.chatbot.engine.executor.QueryPlanExecutor;
import com.attendance.module.chatbot.engine.context.ConversationEntityMemory;
import com.attendance.module.chatbot.engine.subject.*;
import com.attendance.module.chatbot.engine.relation.*;
import com.attendance.module.chatbot.engine.temporal.*;
import com.attendance.module.chatbot.engine.logic.*;
import com.attendance.module.chatbot.engine.ast.*;
import com.attendance.module.chatbot.engine.action.ActionRegistry;
import com.attendance.module.chatbot.engine.action.ActionType;
import com.attendance.module.chatbot.engine.action.ActionDependencyEvaluator;
import com.attendance.module.chatbot.engine.security.*;
import com.attendance.module.chatbot.service.client.GeminiChatClient;
import com.attendance.module.chatbot.service.client.ChatModelClient;
import com.attendance.module.chatbot.service.client.ChatModelClientFactory;
import com.attendance.module.chatbot.service.handler.InquiryDomainHandler;
import com.attendance.module.leave.model.LeaveRequest;
import com.attendance.module.schedule.model.Shift;
import com.attendance.module.system.model.Policy;
import com.attendance.module.system.model.PolicyVisibility;
import com.attendance.module.system.repository.PolicyRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Service điều phối Chatbot AI theo kiến trúc Multi-Domain Composite Context Tree.
 * Nạp Ground-Truth Contexts từ các Domain nghiệp vụ vào prompt của chat model,
 * hỗ trợ trả lời trọn vẹn mọi vế của câu hỏi ghép AND đa miền.
 */
@Slf4j
@Service
public class PolicyChatService {

    private final PolicyEmbeddingService embeddingService;
    private ChatModelClient chatClient;
    private final PolicyRepository policyRepository;
    private final AuthenticatedUserService authenticatedUserService;
    private final UserPersonalContextService userPersonalContextService;
    private final InquiryContextFactory inquiryContextFactory;
    private final List<InquiryDomainHandler> domainHandlers;
    private final SecurityPrivacyInterceptor securityPrivacyInterceptor;
    private final QueryPlanExecutor queryPlanExecutor;
    @Autowired(required = false)
    private ChatConversationService chatConversationService;
    @Autowired(required = false)
    private ConversationEntityMemory conversationEntityMemory;
    @Autowired(required = false)
    private ActionIntentParser actionIntentParser;
    @Autowired(required = false)
    private com.attendance.module.chatbot.engine.action.ActionDependencyEvaluator actionDependencyEvaluator;
    @Autowired(required = false)
    private com.attendance.module.leave.service.AnnualLeaveService annualLeaveService;
    @Autowired(required = false)
    private GenericActionOrchestrator genericActionOrchestrator;
    @Autowired(required = false)
    private ActionRegistry actionRegistry;
    @Autowired(required = false)
    private com.attendance.module.chatbot.service.prompt.PromptContextAssembler promptContextAssembler;

    private static final Pattern SUGGEST_ACTION_PATTERN =
            Pattern.compile("\\[\\[SUGGEST_ACTION:([A-Z0-9_]+)\\]\\]", Pattern.CASE_INSENSITIVE);

    private static final double SIMILARITY_THRESHOLD = 0.55;
    private static final int TOP_K = 3;
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    public PolicyChatService(
            PolicyEmbeddingService embeddingService,
            GeminiChatClient chatClient,
            PolicyRepository policyRepository,
            AuthenticatedUserService authenticatedUserService,
            UserPersonalContextService userPersonalContextService,
            @Autowired(required = false) InquiryContextFactory inquiryContextFactory,
            @Autowired(required = false) List<InquiryDomainHandler> domainHandlers,
            @Autowired(required = false) SecurityPrivacyInterceptor securityPrivacyInterceptor,
            @Autowired(required = false) QueryPlanExecutor queryPlanExecutor) {
        this.embeddingService = embeddingService;
        this.chatClient = chatClient;
        this.policyRepository = policyRepository;
        this.authenticatedUserService = authenticatedUserService;
        this.userPersonalContextService = userPersonalContextService;
        this.inquiryContextFactory = inquiryContextFactory;
        this.domainHandlers = domainHandlers != null
                ? domainHandlers.stream().sorted(Comparator.comparingInt(InquiryDomainHandler::getOrder)).toList()
                : Collections.emptyList();
        this.securityPrivacyInterceptor = (securityPrivacyInterceptor != null)
                ? securityPrivacyInterceptor
                : new SecurityPrivacyInterceptor();
        this.queryPlanExecutor = queryPlanExecutor;
    }

    @Autowired
    public PolicyChatService(
            PolicyEmbeddingService embeddingService,
            GeminiChatClient geminiChatClient,
            PolicyRepository policyRepository,
            AuthenticatedUserService authenticatedUserService,
            UserPersonalContextService userPersonalContextService,
            @Autowired(required = false) InquiryContextFactory inquiryContextFactory,
            @Autowired(required = false) List<InquiryDomainHandler> domainHandlers,
            @Autowired(required = false) SecurityPrivacyInterceptor securityPrivacyInterceptor,
            @Autowired(required = false) QueryPlanExecutor queryPlanExecutor,
            ChatModelClientFactory chatModelClientFactory) {
        this(embeddingService, geminiChatClient, policyRepository, authenticatedUserService,
                userPersonalContextService, inquiryContextFactory, domainHandlers,
                securityPrivacyInterceptor, queryPlanExecutor);
        this.chatClient = chatModelClientFactory.getClient();
    }

    public PolicyChatService(
            PolicyEmbeddingService embeddingService,
            GeminiChatClient chatClient,
            PolicyRepository policyRepository,
            AuthenticatedUserService authenticatedUserService,
            UserPersonalContextService userPersonalContextService,
            InquiryContextFactory inquiryContextFactory,
            List<InquiryDomainHandler> domainHandlers,
            SecurityPrivacyInterceptor securityPrivacyInterceptor) {
        this(embeddingService, chatClient, policyRepository, authenticatedUserService, userPersonalContextService,
                inquiryContextFactory, domainHandlers, securityPrivacyInterceptor, null);
    }

    public PolicyChatService(
            PolicyEmbeddingService embeddingService,
            GeminiChatClient chatClient,
            PolicyRepository policyRepository,
            AuthenticatedUserService authenticatedUserService,
            UserPersonalContextService userPersonalContextService) {
        this(embeddingService, chatClient, policyRepository, authenticatedUserService, userPersonalContextService, null, null, null, null);
    }

    @Transactional
    public ChatResponse chat(ChatRequest request) {
        User owner = resolveCurrentUser();
        if (owner == null || owner.getId() == null || chatConversationService == null || conversationEntityMemory == null) {
            return chatInternal(request);
        }
        String conversationId = chatConversationService.open(request.getConversationId(), owner.getId());
        conversationEntityMemory.useConversation(conversationId);
        try {
            if (conversationEntityMemory.getSnapshot(owner.getId()).isEmpty()) {
                conversationEntityMemory.restore(owner.getId(), chatConversationService.loadFocus(conversationId, owner.getId()));
            }
            List<com.attendance.module.chatbot.dto.ChatTurnItem> history = chatConversationService.history(conversationId, owner.getId());
            conversationEntityMemory.setRecentTurns(owner.getId(), history);

            ChatResponse response = chatInternal(request);
            response.setConversationId(conversationId);
            chatConversationService.append(conversationId, owner.getId(), request.getMessage(), response.getReply());
            conversationEntityMemory.getSnapshot(owner.getId())
                    .ifPresent(focus -> chatConversationService.saveFocus(conversationId, owner.getId(), focus));
            return response;
        } finally {
            conversationEntityMemory.useConversation(null);
        }
    }

    private ChatResponse chatInternal(ChatRequest request) {
        String userMessage = request.getMessage() != null ? request.getMessage().trim() : "";
        if (userMessage.isBlank()) {
            return ChatResponse.builder()
                    .reply("Mình có thể giúp bạn tra cứu chấm công, quy chế hoặc thông tin công vụ. Bạn đang cần hỗ trợ việc gì?")
                    .fallback(false)
                    .sources(Collections.emptyList())
                    .build();
        }

        String socialReply = ConversationReplyComposer.socialReply(userMessage);
        if (socialReply != null) {
            return ChatResponse.builder().reply(socialReply).fallback(false)
                    .sources(Collections.emptyList()).build();
        }

        User currentUser = resolveCurrentUser();
        String contactAdvice = resolveContactAdvice(currentUser);
        ActionConsultativeContext actionConsultativeContext = null;

        // 0. Bộ điều phối Vòng đời Tác vụ Tổng quát (Schema-Driven State Machine)
        if (genericActionOrchestrator != null) {
            Optional<ChatResponse> orchestrated = genericActionOrchestrator.orchestrate(userMessage, currentUser, contactAdvice);
            if (orchestrated.isPresent()) {
                return orchestrated.get();
            }
        }

        // 1. Kiểm tra nếu người dùng vừa phản hồi đồng ý ("có", "ừ", "đồng ý", "tạo giúp tôi") hoặc cung cấp lý do
        if (conversationEntityMemory != null && currentUser != null && currentUser.getId() != null) {
            var pendingDraftOpt = conversationEntityMemory.getPendingDraft(currentUser.getId());
            var activeDraftOpt = conversationEntityMemory.getActiveDraft(currentUser.getId());

            // 1.1 Người dùng phản hồi đồng ý ("có", "ừ", "đồng ý", "tạo giúp tôi")
            if (actionIntentParser != null && actionIntentParser.isUserConsent(userMessage)) {
                if (pendingDraftOpt.isPresent()) {
                    var draft = pendingDraftOpt.get();
                    draft.setStatus("READY_TO_SUBMIT");
                    conversationEntityMemory.clearPendingDraft(currentUser.getId());
                    conversationEntityMemory.setActiveDraft(currentUser.getId(), draft);
                    String draftReply = "Vâng, mình đã tạo sẵn thông tin " + draft.getTitle().toLowerCase() + " theo yêu cầu của bạn. "
                            + (draft.getNote() != null ? draft.getNote() : "")
                            + "\n\n👉 Bạn hãy kiểm tra lại thông tin trên thẻ bên dưới và bấm nút xác nhận gửi duyệt nhé!";
                    return ChatResponse.builder()
                            .reply(draftReply)
                            .fallback(false)
                            .actionDraft(draft)
                            .sources(Collections.emptyList())
                            .contactAdvice(contactAdvice)
                            .build();
                } else {
                    return ChatResponse.builder()
                            .reply("Để mình hỗ trợ tạo đơn giúp bạn, bạn vui lòng cho mình biết bạn dự kiến xin nghỉ từ ngày nào đến ngày nào (và lý do là gì) nhé?")
                            .fallback(false)
                            .sources(Collections.emptyList())
                            .contactAdvice(contactAdvice)
                            .build();
                }
            }

            // 1.2 Người dùng cung cấp hoặc cập nhật lý do ("lý do là đi khám bệnh", "vì đi khám răng", "sửa lý do thành...")
            if (pendingDraftOpt.isPresent() || activeDraftOpt.isPresent()) {
                var draft = pendingDraftOpt.orElseGet(activeDraftOpt::get);
                boolean isAwaitingReason = "AWAITING_REASON".equals(draft.getStatus());
                boolean isReasonInput = ActionIntentParser.isReasonInput(userMessage);

                if (isAwaitingReason || isReasonInput) {
                    String extractedReason = ActionIntentParser.extractReason(userMessage);
                    draft.getPayload().put("reason", extractedReason);
                    draft.setStatus("READY_TO_SUBMIT");

                    String managerName = (String) draft.getPayload().get("managerName");
                    String managerEmail = (String) draft.getPayload().get("managerEmail");
                    if (managerName == null && currentUser != null) {
                        if (currentUser.getDepartmentEntity() != null && currentUser.getDepartmentEntity().getManager() != null) {
                            managerName = currentUser.getDepartmentEntity().getManager().getFullName();
                            managerEmail = currentUser.getDepartmentEntity().getManager().getEmail();
                        } else if (currentUser.getBranch() != null && currentUser.getBranch().getManager() != null) {
                            managerName = currentUser.getBranch().getManager().getFullName();
                            managerEmail = currentUser.getBranch().getManager().getEmail();
                        }
                    }

                    String note = "Đơn xin " + draft.getTitle().toLowerCase() + " với lý do: " + extractedReason
                            + (managerName != null ? " (gửi Quản lý " + managerName + ")." : ".");
                    if ("Nghỉ không hưởng lương".equals(draft.getPayload().get("leaveTypeName"))) {
                        note = "Đã tự động chuyển sang diện Nghỉ không hưởng lương do hết ngày phép năm. Lý do: " + extractedReason;
                    }
                    draft.setNote(note);

                    conversationEntityMemory.clearPendingDraft(currentUser.getId());
                    conversationEntityMemory.setActiveDraft(currentUser.getId(), draft);

                    boolean asksWhoToContact = userMessage.matches("(?iu).*(?:liên hệ ai|gặp ai|ai duyệt|ai là người duyệt|quản lý là ai|ai phụ trách|trao đổi với ai|báo cho ai).*");

                    StringBuilder replyBuilder = new StringBuilder();
                    replyBuilder.append(String.format("Mình đã cập nhật lý do xin nghỉ: **%s**.\n\n", extractedReason));
                    if (asksWhoToContact) {
                        replyBuilder.append(String.format("📌 **Thông tin người tiếp nhận phê duyệt:**\n"
                                + "- **Họ và tên:** %s\n"
                                + "- **Email công vụ:** %s\n"
                                + "*(Sau khi bạn bấm xác nhận, đơn sẽ được gửi trực tiếp đến Quản lý %s để phê duyệt).*\n\n",
                                managerName != null ? managerName : "Quản lý trực tiếp",
                                managerEmail != null ? managerEmail : "manager@congty.com",
                                managerName != null ? managerName : "trực tiếp"));
                    } else {
                        replyBuilder.append(String.format("Đơn xin nghỉ của bạn đã sẵn sàng gửi tới Quản lý%s.\n\n",
                                managerName != null ? " **" + managerName + "**" : ""));
                    }
                    replyBuilder.append("👉 Bạn hãy kiểm tra lại thông tin trên thẻ bên dưới và bấm nút xác nhận gửi duyệt nhé!");

                    return ChatResponse.builder()
                            .reply(replyBuilder.toString())
                            .fallback(false)
                            .actionDraft(draft)
                            .sources(Collections.emptyList())
                            .contactAdvice(contactAdvice)
                            .build();
                }
            }
        }

        // 2. Kiểm tra nếu câu chat có ý định hành động (Action Intent)
        if (actionIntentParser != null && actionIntentParser.hasActionIntent(userMessage)) {
            ChatResponse.ActionDraft draft = actionIntentParser.parseActionDraft(userMessage, currentUser);
            if (draft != null) {
                boolean isDirect = actionIntentParser.isDirectActionCommand(userMessage);
                if (isDirect) {
                    // TRACK 1: Lệnh tạo trực tiếp ("tạo đơn", "lập đơn", "hãy tạo đơn...") -> Hiện Form ngay
                    if (ActionType.CREATE_LEAVE_REQUEST.name().equals(draft.getActionType())
                            && actionDependencyEvaluator != null && currentUser != null) {
                        try {
                            String startStr = (String) draft.getPayload().get("startDate");
                            String endStr = (String) draft.getPayload().get("endDate");
                            String reason = (String) draft.getPayload().get("reason");
                            Boolean hasExplicitReason = (Boolean) draft.getPayload().get("hasExplicitReason");
                            if (hasExplicitReason == null) hasExplicitReason = false;

                            if (startStr != null && endStr != null) {
                                LocalDate start = LocalDate.parse(startStr);
                                LocalDate end = LocalDate.parse(endStr);
                                var report = actionDependencyEvaluator.evaluateLeaveDependencies(
                                        currentUser, start, end, reason, hasExplicitReason);
                                if (report.isAllHoles()) {
                                    return ChatResponse.builder()
                                            .reply(report.getFormattedAdvisoryText())
                                            .fallback(false)
                                            .sources(Collections.emptyList())
                                            .contactAdvice(contactAdvice)
                                            .build();
                                }
                                draft.getPayload().put("managerName", report.getManagerName());
                                draft.getPayload().put("managerEmail", report.getManagerEmail());
                                if (report.isOutOfBalance()) {
                                    draft.getPayload().put("leaveTypeName", report.getRecommendedLeaveType());
                                    draft.setTitle("Đơn xin " + report.getRecommendedLeaveType().toLowerCase());
                                    draft.setNote("Đã tự động chuyển sang diện " + report.getRecommendedLeaveType()
                                            + " do số dư phép năm khả dụng (0 ngày) không đủ để trừ.");
                                }
                            }
                        } catch (Exception e) {
                            log.warn("Lỗi kiểm tra phụ thuộc Track 1: {}", e.getMessage());
                        }
                    }

                    if (conversationEntityMemory != null && currentUser != null) {
                        conversationEntityMemory.setActiveDraft(currentUser.getId(), draft);
                    }

                    String draftReply = "Mình đã tạo sẵn thông tin " + draft.getTitle().toLowerCase() + " theo yêu cầu của bạn. "
                            + (draft.getNote() != null ? draft.getNote() : "")
                            + "\n\n👉 Bạn hãy kiểm tra lại thông tin bên dưới và bấm nút xác nhận gửi duyệt nhé!";
                    return ChatResponse.builder()
                            .reply(draftReply)
                            .fallback(false)
                            .actionDraft(draft)
                            .sources(Collections.emptyList())
                            .contactAdvice(contactAdvice)
                            .build();
                } else {
                    // TRACK 2: Bày tỏ nhu cầu ("tôi muốn xin nghỉ ngày mai", "tôi chỉ xin nghỉ ngày mai để đi khám...")
                    // 👉 ENGINE THẨM ĐỊNH SỰ THẬT & ĐIỀU KIỆN TIÊN QUYẾT, SAU ĐÓ CHUYỂN TOÀN BỘ SỰ THẬT CHO MODEL (GEMINI) TƯ VẤN TỰ NHIÊN!
                    // TUYỆT ĐỐI KHÔNG DÙNG ENGINE HARDCODE TEMPLATE ĐỂ THAY THẾ MODEL!
                    if (ActionType.CREATE_LEAVE_REQUEST.name().equals(draft.getActionType())
                            && actionDependencyEvaluator != null && currentUser != null) {
                        try {
                            String startStr = (String) draft.getPayload().get("startDate");
                            String endStr = (String) draft.getPayload().get("endDate");
                            String reason = (String) draft.getPayload().get("reason");
                            Boolean hasExplicitReason = (Boolean) draft.getPayload().get("hasExplicitReason");
                            if (hasExplicitReason == null) hasExplicitReason = false;

                            if (startStr != null && endStr != null) {
                                LocalDate start = LocalDate.parse(startStr);
                                LocalDate end = LocalDate.parse(endStr);
                                var report = actionDependencyEvaluator.evaluateLeaveDependencies(
                                        currentUser, start, end, reason, hasExplicitReason);

                                draft.getPayload().put("managerName", report.getManagerName());
                                draft.getPayload().put("managerEmail", report.getManagerEmail());
                                draft.getPayload().put("hasShiftAssigned", report.isHasShiftAssigned());
                                draft.getPayload().put("deductibleWorkingDays", report.getDeductibleWorkingDays());
                                draft.getPayload().put("isAllHoles", report.isAllHoles());

                                if (report.isOutOfBalance()) {
                                    draft.getPayload().put("leaveTypeName", report.getRecommendedLeaveType());
                                    draft.setTitle("Đơn xin " + report.getRecommendedLeaveType().toLowerCase());
                                    draft.setNote("Đã tự động chuyển sang diện " + report.getRecommendedLeaveType()
                                            + " do số dư phép năm khả dụng (0 ngày) không đủ để trừ.");
                                }

                                draft.setStatus(hasExplicitReason ? "READY_TO_SUBMIT" : "AWAITING_REASON");

                                if (conversationEntityMemory != null) {
                                    conversationEntityMemory.setPendingDraft(currentUser.getId(), draft);
                                }

                                String shiftSummary = report.isHasShiftAssigned()
                                        ? String.format("Ca %s (%s)", report.getShiftName(), report.getShiftTime())
                                        : "Không có ca làm việc nào được phân công trên hệ thống (ngày nghỉ theo lịch)";

                                String effectiveReason = (reason != null && !reason.isBlank() && !reason.equalsIgnoreCase("Việc cá nhân"))
                                        ? reason
                                        : ActionIntentParser.extractReason(userMessage);

                                actionConsultativeContext = new ActionConsultativeContext(
                                        draft.getActionType(),
                                        draft.getTitle(),
                                        report.getManagerName(),
                                        report.getManagerEmail(),
                                        currentUser.getDepartmentEntity() != null ? currentUser.getDepartmentEntity().getDepartmentName() : "Phòng ban",
                                        effectiveReason,
                                        Collections.emptyList(),
                                        report.getAvailableLeaveDays(),
                                        report.isHasShiftAssigned(),
                                        shiftSummary,
                                        report.isAllHoles(),
                                        report.getDeductibleWorkingDays(),
                                        report.isOutOfBalance(),
                                        report.getRecommendedLeaveType(),
                                        report.getAdvanceNoticeHours(),
                                        report.isShortNotice(),
                                        start.format(DATE_FMT) + (start.equals(end) ? "" : " - " + end.format(DATE_FMT))
                                );
                            }
                        } catch (Exception e) {
                            log.warn("Lỗi thẩm định điều kiện tiên quyết đơn nghỉ Track 2: {}", e.getMessage());
                        }
                    }

                    if (actionConsultativeContext == null) {
                        actionConsultativeContext = resolveActionConsultativeContext(userMessage, currentUser);
                    }
                    if (conversationEntityMemory != null && currentUser != null) {
                        conversationEntityMemory.setPendingDraft(currentUser.getId(), draft);
                    }
                }
            } else {
                // TRACK 3: Người dùng có ý định hành động nhưng chưa có mốc ngày cụ thể, HOẶC đang hỏi tư vấn / quy trình / người tiếp nhận
                // (Ví dụ: "tôi bị ốm, tôi có thể liên hệ ai để xin nghỉ", "quy trình đổi ca thế nào", "quên chấm công thì làm sao")
                // 👉 ĐƯA VÀO ACTION CONSULTATIVE CONTEXT VÀ CHUYỂN SANG VECTOR RAG + LLM ĐỂ TRẢ LỜI TỰ NHIÊN, THẤU CẢM, KHÔNG CỨNG NHẮC!
                actionConsultativeContext = resolveActionConsultativeContext(userMessage, currentUser);
            }
        }

        // 1. Xây dựng Multi-Domain Composite Context Tree & Thực thi Structured Query Plan Engine
        UserInquiryContext inquiryContext = null;
        if (inquiryContextFactory != null) {
            inquiryContext = inquiryContextFactory.buildContext(userMessage, currentUser);
        }

        // Tối ưu độ trễ (Latency Optimization):
        // 1) Câu tán gẫu / chia sẻ tình huống không mang từ khóa nghiệp vụ/dữ liệu/quy chế -> bỏ qua QueryPlanExecutor & Vector RAG
        // 2) Câu hỏi thuần túy về Quy chế / Chính sách / Tình huống giả định -> bỏ qua QueryPlanExecutor
        boolean hasBusinessOrDataKeyword = userMessage.matches(
                "(?iu).*(?:chấm công|check[- ]?in|check[- ]?out|đi muộn|về sớm|ca làm|lịch làm|phân ca|đổi ca|đăng ký ca|nghỉ phép|phép năm|ngày phép|lương|bảng lương|phiếu lương|tăng ca|ot|làm thêm|giải trình|đơn|quy chế|quy định|nội quy|chính sách|phúc lợi|chế độ|điều khoản|thủ tục|phòng ban|chi nhánh|trụ sở|trưởng phòng|quản lý|giám đốc|nhân viên|nhân sự|danh bạ|danh sách|bao nhiêu|mấy|quân số|hôm qua|ngày mai|tuần|tháng|năm|202\\d|\\d{1,2}/\\d{1,2}).*"
        );
        boolean isPurePolicyOrHypothetical = userMessage.matches("(?iu).*(?:quy định|quy chế|nội quy|chính sách|phúc lợi|chế độ|điều khoản|hướng dẫn|nếu như|giả sử|lỡ như).*")
                && !userMessage.matches("(?iu).*(?:danh sách|nhân viên|của tôi|của mình|hôm nay tôi|tôi đã|quân số|ai làm|ai đi muộn).*");

        QueryPlanExecutor.ExecutionResult queryExecution = null;
        boolean hasPendingDisambiguation = conversationEntityMemory != null && currentUser != null
                && conversationEntityMemory.getPendingDisambiguation(currentUser.getId()).isPresent();
        if ((hasBusinessOrDataKeyword || hasPendingDisambiguation)
                && !isPurePolicyOrHypothetical && queryPlanExecutor != null && currentUser != null) {
            try {
                log.info("\n======================================================\n[DUONG_1_DATABASE_ENGINE] BẮT ĐẦU THỰC THI TRUY VẤN CSDL\n- Người hỏi: {} (ID: {})\n- Câu hỏi: '{}'\n======================================================",
                        currentUser.getEmail(), currentUser.getId(), userMessage);
                queryExecution = queryPlanExecutor.execute(userMessage, currentUser);
                log.info("[DUONG_1_DATABASE_ENGINE] KẾT QUẢ THỰC THI: Status={}, RenderedAnswer='{}'",
                        queryExecution != null ? queryExecution.status() : "null",
                        queryExecution != null ? queryExecution.renderedAnswer() : "null");
            } catch (Exception e) {
                log.warn("[DUONG_1_DATABASE_ENGINE] BỎ QUA DO LỖI: {}", e.getMessage());
            }
        }

        boolean llmAvailable = chatClient != null && chatClient.isAvailable();
        if (queryExecution != null && queryExecution.status() != QueryPlanExecutor.ResolutionStatus.ANSWER
                && (!llmAvailable || queryExecution.status() == QueryPlanExecutor.ResolutionStatus.DATA_CONFLICT)) {
            log.info("[DUONG_1_DATABASE_ENGINE] Trả về trực tiếp trạng thái đặc biệt (offline/conflict): {}", queryExecution.status());
            return ChatResponse.builder()
                    .reply(ConversationReplyComposer.compose(queryExecution))
                    .fallback(false)
                    .contactAdvice(contactAdvice)
                    .sources(Collections.emptyList())
                    .build();
        }

        // 2. Chốt chặn bảo mật phân quyền RBAC (SecurityPrivacyInterceptor)
        if (inquiryContext != null && securityPrivacyInterceptor != null) {
            SecurityPrivacyInterceptor.InterceptionResult privacy = securityPrivacyInterceptor.inspect(inquiryContext);
            if (privacy.privacyViolation()) {
                // Nếu câu hỏi CHỈ thuần túy hỏi chấm công cá nhân của người khác mà không có quyền
                boolean onlyPrivateQuery = inquiryContext.activeDomains().size() == 1
                        && (inquiryContext.activeDomains().contains(BusinessDomain.ATTENDANCE)
                        || inquiryContext.activeDomains().contains(BusinessDomain.LEAVE));

                if (onlyPrivateQuery) {
                    String reply = privacy.noticeMessage();
                    if (privacy.publicDirectoryInfo().isPresent()) {
                        reply += "\n\n" + privacy.publicDirectoryInfo().get()
                                + "\n\n👉 Bạn có thể dùng email công vụ trên để trao đổi trực tiếp khi cần.";
                    }
                    return ChatResponse.builder()
                            .reply(reply)
                            .fallback(false)
                            .contactAdvice(contactAdvice)
                            .sources(Collections.emptyList())
                            .build();
                }
            }
        }

        // Kết quả dữ liệu riêng tư của một người/nhóm khác đã được executor kiểm quyền.
        // Không để model viết lại câu trả lời bằng dữ liệu cá nhân của người đang hỏi.
        if (isAuthoritativeProtectedQuery(queryExecution) || isAuthoritativeDirectoryQuery(queryExecution)) {
            return ChatResponse.builder()
                    .reply(ConversationReplyComposer.compose(queryExecution))
                    .fallback(false)
                    .contactAdvice(contactAdvice)
                    .sources(Collections.emptyList())
                    .build();
        }

        boolean isStructuredRelationalOrFilterQuery = isComplexStructuredQuery(queryExecution);

        // 3.5. Xử lý qua Domain Handlers nếu chỉ có 1 domain đơn lẻ và không có chat model
        if ((chatClient == null || !chatClient.isAvailable()) && inquiryContext != null && domainHandlers != null && !domainHandlers.isEmpty()) {
            if (inquiryContext.activeDomains().size() == 1 && !inquiryContext.activeDomains().contains(BusinessDomain.SYSTEM)) {
                for (InquiryDomainHandler handler : domainHandlers) {
                    if (handler.canHandle(inquiryContext)) {
                        log.info("Handled by Domain Handler: {}", handler.getClass().getSimpleName());
                        ChatResponse response = handler.handle(inquiryContext);
                        if (response != null) {
                            return response;
                        }
                    }
                }
            }
        }

        // 4. Tìm kiếm vector quy chế (RAG Retrieval) — bỏ qua nếu là câu tán gẫu không mang từ khóa nghiệp vụ/quy chế
        Set<Long> authorizedPolicyIds = resolveAuthorizedPolicyIds(currentUser);
        String enrichedSearchQuery = buildEnrichedSearchQuery(userMessage, inquiryContext, currentUser);
        if (actionConsultativeContext != null) {
            enrichedSearchQuery += " quy chế " + actionConsultativeContext.actionTitle() + " chính sách chế độ thủ tục";
        }
        List<PolicyEmbeddingService.ScoredChunk> relevantChunks = Collections.emptyList();
        if (hasBusinessOrDataKeyword || actionConsultativeContext != null) {
            log.info("\n======================================================\n[DUONG_2_VECTOR_RAG_LLM] BẮT ĐẦU TÌM KIẾM VECTOR QUY CHẾ\n- Câu hỏi gốc: '{}'\n- Query làm giàu RAG: '{}'\n- AuthorizedPolicyIds: {}\n======================================================",
                    userMessage, enrichedSearchQuery, authorizedPolicyIds);
            relevantChunks = (embeddingService != null)
                    ? embeddingService.searchRelevantChunks(enrichedSearchQuery, authorizedPolicyIds, TOP_K, SIMILARITY_THRESHOLD)
                    : Collections.emptyList();
            if (relevantChunks.isEmpty() && !enrichedSearchQuery.equals(userMessage) && embeddingService != null) {
                relevantChunks = embeddingService.searchRelevantChunks(userMessage, authorizedPolicyIds, TOP_K, SIMILARITY_THRESHOLD);
            }
            log.info("[DUONG_2_VECTOR_RAG_LLM] Số chunk quy chế tìm thấy: {}", relevantChunks.size());
        } else {
            log.info("[LATENCY_FAST_PATH] Bỏ qua QueryPlanExecutor & Vector RAG cho câu không chứa từ khóa nghiệp vụ: '{}'", userMessage);
        }

        List<ChatResponse.SourceItem> sourceItems = new ArrayList<>();
        StringBuilder policyContextBuilder = new StringBuilder();

        if (!relevantChunks.isEmpty()) {
            Map<Long, Policy> policyMap = policyRepository.findAllById(
                    relevantChunks.stream().map(PolicyEmbeddingService.ScoredChunk::getPolicyId).collect(Collectors.toSet())
            ).stream().collect(Collectors.toMap(Policy::getId, p -> p));

            for (PolicyEmbeddingService.ScoredChunk chunk : relevantChunks) {
                Policy policy = policyMap.get(chunk.getPolicyId());
                String attachmentUrl = policy != null ? policy.getAttachmentUrl() : null;
                String attachmentName = policy != null ? policy.getAttachmentName() : null;
                String policyTitle = policy != null ? policy.getTitle() : "Quy chế nội bộ";

                String effectiveDateStr = (policy != null && policy.getEffectiveFrom() != null)
                        ? policy.getEffectiveFrom().format(DateTimeFormatter.ofPattern("dd/MM/yyyy"))
                        : "Hiện hành";

                sourceItems.add(ChatResponse.SourceItem.builder()
                        .policyId(chunk.getPolicyId())
                        .policyTitle(policyTitle)
                        .sectionCode(chunk.getSectionCode())
                        .sectionTitle(chunk.getTitle())
                        .attachmentUrl(attachmentUrl)
                        .attachmentName(attachmentName)
                        .effectiveDate(effectiveDateStr)
                        .score(chunk.getScore())
                        .build());

                policyContextBuilder.append("--- [VĂN BẢN QUY CHẾ: \"").append(policyTitle)
                        .append("\" | NGÀY ÁP DỤNG / HIỆU LỰC: ").append(effectiveDateStr).append("] ---\n")
                        .append(chunk.getContent()).append("\n\n");
            }
        }

        boolean isPersonal = (currentUser != null && userPersonalContextService != null && userPersonalContextService.isPersonalInquiry(userMessage))
                || (inquiryContext != null && inquiryContext.activeDomains().stream().anyMatch(d -> d != BusinessDomain.SYSTEM && d != BusinessDomain.GENERAL))
                || isStructuredRelationalOrFilterQuery;

        // 5. Nếu không có chunk quy chế VÀ không có câu hỏi cá nhân VÀ không có context tác vụ -> Smart Fallback
        if (relevantChunks.isEmpty() && !isPersonal && actionConsultativeContext == null) {
            boolean policyQuestion = userMessage.matches("(?iu).*(?:quy chế|quy định|nội quy|chính sách|điều khoản|quy che|quy dinh|noi quy|chinh sach|dieu khoan).*");
            if (policyQuestion || chatClient == null || !chatClient.isAvailable() || actionRegistry == null) {
                log.info("No matching policy chunks for query: '{}'. Triggering smart fallback.", userMessage);
                String fallbackReply = policyQuestion
                        ? "Mình chưa tìm được quy định phù hợp để trả lời chắc chắn. Bạn có thể nêu rõ vấn đề hoặc tên quy chế muốn hỏi không?"
                        : "Mình chưa có đủ thông tin để trả lời câu này. Mình có thể giúp tra cứu chấm công, quy chế và thông tin công vụ; bạn đang cần hỗ trợ vấn đề nào?";
                return ChatResponse.builder()
                        .reply(fallbackReply)
                        .fallback(true)
                        .contactAdvice(contactAdvice)
                        .sources(Collections.emptyList())
                        .build();
            }
        }

        // 6. GỌI AI LLM: Đưa toàn bộ Ground-Truth Contexts đa miền và kết quả QueryPlanExecutor vào Prompt
        if (chatClient != null && chatClient.isAvailable()) {
            String systemInstruction = getSystemInstruction();
            String userPrompt = buildUnifiedPrompt(userMessage, inquiryContext, queryExecution, policyContextBuilder.toString(), currentUser, actionConsultativeContext);
            log.info("\n======================================================\n[DUONG_2_VECTOR_RAG_LLM] GỬI PROMPT ĐẾN {} LLM:\n{}\n======================================================",
                    chatClient.getProviderName(), userPrompt);
            String replyText = chatClient.generateResponse(systemInstruction, userPrompt);
            log.info("[DUONG_2_VECTOR_RAG_LLM] KẾT QUẢ TRẢ VỀ TỪ {} LLM:\n{}", chatClient.getProviderName(), replyText);

            if (replyText != null && !replyText.isBlank()) {
                String cleanReply = processActionSuggestionMarker(replyText, currentUser);
                if (!cleanReply.isBlank()) {
                    return ChatResponse.builder()
                            .reply(cleanReply)
                            .fallback(false)
                            .contactAdvice(contactAdvice)
                            .sources(sourceItems)
                            .build();
                }
            }
        }

        // 7. OFFLINE / TEST SYNTHESIS: Khi chat model không khả dụng (máy local không API key hoặc Mock LLM)
        String offlineReply;
        if (queryExecution != null && queryExecution.renderedAnswer() != null && !queryExecution.renderedAnswer().isBlank()) {
            offlineReply = ConversationReplyComposer.compose(queryExecution);
        } else if (actionConsultativeContext != null) {
            offlineReply = composeActionConsultativeFallback(actionConsultativeContext, currentUser);
        } else if (isPersonal) {
            offlineReply = generatePersonalMockAnswer(userMessage, currentUser, inquiryContext);
        } else if (!relevantChunks.isEmpty()) {
            offlineReply = generateMockAnswer(relevantChunks.get(0), sourceItems.get(0));
        } else {
            offlineReply = String.format(
                    "Rất tiếc, trong các quy chế hiện hành của công ty chưa có quy định cụ thể về vấn đề này.\n\n👉 Gợi ý hỗ trợ: %s",
                    contactAdvice
            );
        }

        return ChatResponse.builder()
                .reply(offlineReply)
                .fallback(false)
                .contactAdvice(contactAdvice)
                .sources(sourceItems)
                .build();
    }

    private boolean isComplexStructuredQuery(QueryPlanExecutor.ExecutionResult queryExecution) {
        if (queryExecution == null || queryExecution.plan() == null) {
            return false;
        }
        var plan = queryExecution.plan();
        if (plan.conditionTree() != null) {
            return true;
        }
        if (plan.subjectPipeline() != null) {
            if (plan.subjectPipeline().steps() != null && !plan.subjectPipeline().steps().isEmpty()) {
                return true;
            }
            if (plan.subjectPipeline().seed() != null
                    && plan.subjectPipeline().seed().type() != SeedType.SELF) {
                return true;
            }
        }
        if (plan.projections() != null) {
            for (var p : plan.projections()) {
                if (p.queryOp() == QueryOp.COUNT
                        || p.queryOp() == QueryOp.LIST
                        || p.queryOp() == QueryOp.MAX
                        || p.queryOp() == QueryOp.MIN) {
                    return true;
                }
            }
        }
        return false;
    }

    private String synthesizeConversationalAnswer(
            String userMessage,
            QueryPlanExecutor.ExecutionResult queryExecution,
            User currentUser,
            UserInquiryContext ctx) {
        String templateAnswer = ConversationReplyComposer.compose(queryExecution);
        if (templateAnswer == null || templateAnswer.isBlank()) {
            return templateAnswer;
        }
        if (chatClient == null || !chatClient.isAvailable()) {
            return templateAnswer;
        }

        try {
            StringBuilder contextSummary = new StringBuilder();
            if (currentUser != null && userPersonalContextService != null) {
                String personalContext = userPersonalContextService.formatContextForPrompt(currentUser);
                if (personalContext != null && !personalContext.isBlank()) {
                    contextSummary.append("\n").append(personalContext).append("\n");
                }
            }
            if (currentUser != null && conversationEntityMemory != null) {
                List<com.attendance.module.chatbot.dto.ChatTurnItem> recentTurns = conversationEntityMemory.getRecentTurns(currentUser.getId());
                if (recentTurns != null && !recentTurns.isEmpty()) {
                    contextSummary.append("\n=== LỊCH SỬ TRAO ĐỔI VỪA DIỄN RA ===\n");
                    int start = Math.max(0, recentTurns.size() - 3);
                    for (int i = start; i < recentTurns.size(); i++) {
                        var turn = recentTurns.get(i);
                        String q = turn.userMessage() != null ? turn.userMessage().trim() : "";
                        String a = turn.botReply() != null ? turn.botReply().trim() : "";
                        if (a.length() > 200) a = a.substring(0, 200) + "...";
                        contextSummary.append(String.format("Lượt %d:\n- Người hỏi: %s\n- Trợ lý: %s\n", (i - recentTurns.size()), q, a));
                    }
                }
            }

            if (ctx != null) {
                if (ctx.payroll() != null) {
                    PayrollSummaryContext pay = ctx.payroll();
                    String salStr = pay.baseSalary().isPresent() ? String.format("%,.0f VNĐ", pay.baseSalary().get()) : "Chưa cập nhật trên hệ thống";
                    contextSummary.append(String.format("\n=== DỮ LIỆU KỲ LƯƠNG & CHẤM CÔNG THÁNG %d/%d ===\n", pay.month(), pay.year()))
                            .append(String.format("- Ngày công chuẩn: %.1f ngày | Ngày công thực tế ghi nhận: %.1f ngày\n", pay.standardWorkingDays(), pay.actualWorkingDays()))
                            .append(String.format("- Trạng thái kỳ lương: %s (chưa chốt sổ cuối tháng)\n", pay.status()))
                            .append(String.format("- Mức lương cơ bản theo hợp đồng: %s\n", salStr));
                }
                if (ctx.metadata() != null) {
                    Object weekly = ctx.metadata().get("weeklySchedule");
                    if (weekly != null) {
                        contextSummary.append("\n=== LỊCH PHÂN CA TUẦN NÀY (THỰC TẾ) ===\n").append(weekly).append("\n");
                    }
                    if (ctx.directory() != null && ctx.directory().companyDepartments() != null && !ctx.directory().companyDepartments().isEmpty()) {
                        contextSummary.append("\n=== CƠ CẤU CHỨC NĂNG NHIỆM VỤ CÁC PHÒNG BAN THEO TỪNG CHI NHÁNH / TRỤ SỞ ===\n");
                        for (var d : ctx.directory().companyDepartments()) {
                            String hqTag = d.isHeadquarters() ? " [TRỤ SỞ CHÍNH]" : "";
                            contextSummary.append(String.format("- %s (%s) | Thuộc cơ sở: %s%s (Trưởng phòng: %s): %s\n",
                                    d.code(), d.name(), d.branchName(), hqTag, d.managerName(), d.description()));
                        }
                    }
                }
            }

            String systemInstruction = """
                    Bạn là Trợ lý AI Nhân sự nội bộ thông minh, thân thiện và chuyên nghiệp.
                    Bạn là BỘ NÃO SUY LUẬN NGỮ CẢNH: Hãy đọc kỹ toàn bộ ngữ cảnh thực tế và lịch sử trò chuyện để trả lời chính xác, khéo léo và tự nhiên.

                    DỮ LIỆU ĐÃ XÁC THỰC TỪ CƠ SỞ DỮ LIỆU:
                    \"\"\"
                    %s
                    \"\"\"
                    %s

                    NGUYÊN TẮC BẮT BUỘC:
                    1. Trả lời câu hỏi bằng văn phong trợ lý AI tự nhiên, mạch lạc, lịch sự và ân cần.
                    2. TUYỆT ĐỐI KHÔNG BỊA ĐẶT THÔNG TIN: Giữ nguyên các sự thật, ngày tháng, ca làm việc, tên người, mã/tên phòng ban, chi nhánh và địa chỉ từ dữ liệu xác thực.
                    3. SUY LUẬN THEO NGỮ CẢNH TOÀN DIỆN VÀ PHÂN TÍCH ĐÚNG MODULE:
                       - PHÂN BIỆT CÂU HỎI TÌNH HUỐNG GIẢ ĐỊNH & THẨM ĐỊNH SỐ LIỆU NGƯỜI DÙNG:
                         + Khi người dùng đặt câu hỏi giả định hoặc tự đưa ra mốc giờ/ca (ví dụ: "nếu như tôi check in lúc 7h59 vs ca làm lúc 8h", "nếu đi muộn 15 phút"):
                           * BƯỚC 1: Giải thích đúng theo tình huống giả định (ca 8h00, check-in 7h59 là đến trước giờ ca 1 phút -> ĐÚNG GIỜ/ĐẾN SỚM, hoàn toàn KHÔNG vi phạm đi muộn và không bị xử phạt). Tuyệt đối không lấy lịch thực tế hôm nay trong CSDL ra để phủ định giả định.
                           * BƯỚC 2: THẨM ĐỊNH & ĐÍNH CHÍNH CON SỐ NGƯỜI DÙNG ĐƯA RA: Phải đối chiếu con số với Quy chế công ty. Nếu người dùng nêu con số phạt sai (như 200k), phải chủ động đính chính rõ mức phạt thực tế theo quy chế công ty (150.000 VNĐ cho vi phạm quá 15 phút), công ty không có mức phạt 200.000 VNĐ.
                       - PHÂN ĐỊNH CHÍNH XÁC PHÒNG BAN THEO TỪNG CHI NHÁNH VÀ TRỤ SỞ CHÍNH:
                         + Khi người dùng hỏi: "Trụ sở chính có bao nhiêu phòng ban" (hoặc "ở trụ sở chính có những phòng nào"):
                           CHỈ ĐẾM VÀ LIỆT KÊ các phòng ban trực thuộc Trụ sở chính (có nhãn [TRỤ SỞ CHÍNH] hoặc cơ sở là 'Trụ sở chính').
                           Tại Trụ sở chính HIỆN NAY CHỈ CÓ 3 PHÒNG BAN gồm: Ban Giám đốc, Phòng Nhân sự, Phòng Kế toán - Tài chính.
                           TUYỆT ĐỐI KHÔNG GỘP các phòng ban của Chi nhánh Hà Nội (Phòng Kinh doanh, Phòng Vận hành & Kinh doanh, Phòng Kỹ thuật & Triển khai) hay các chi nhánh khác vào Trụ sở chính!
                       - Nếu dữ liệu hoặc lịch phân ca cho thấy nhân viên không có ca làm việc nào (ngày nghỉ theo lịch), nhân viên được nghỉ tự nhiên mà không cần xin phép ai; TUYỆT ĐỐI KHÔNG bắt nhân viên phải nộp đơn hay bảo họ đi kiểm tra lại đơn xin nghỉ phép.
                       - Nếu nhân viên thắc mắc/đính chính về lịch nghỉ vừa trao đổi ở các lượt trước, hãy lắng nghe và giải thích nhẹ nhàng, xác nhận lịch trình thực tế của họ.
                       - Nếu hỏi về phòng ban làm nhiệm vụ gì, đối chiếu với cơ cấu chức năng các phòng ban để trả lời chính xác phòng phụ trách.
                       - Khi nhân viên hỏi về LƯƠNG CƠ BẢN / MỨC LƯƠNG HỢP ĐỒNG ("lương cơ bản của tôi là bao nhiêu", "mức lương cơ bản"):
                         CHỈ trả lời đúng trọng tâm mức lương cơ bản theo hợp đồng (Base Salary). TUYỆT ĐỐI KHÔNG chèn thêm tiến độ ngày công, số ngày đi làm của tháng hiện tại vào.
                       - Khi nhân viên hỏi về TIỀN LƯƠNG THÁNG NÀY / BẢNG LƯƠNG / PHIẾU LƯƠNG (Module Tính lương kết hợp Chấm công):
                         Đây là câu hỏi về KỲ LƯƠNG THÁNG HIỆN TẠI. BẮT BUỘC phân tích và trả lời:
                         + Kỳ lương tháng hiện tại.
                         + Số ngày công thực tế đã ghi nhận làm việc (lưu ý: 22 ngày là chuẩn định mức hành chính chung, không áp đặt nhân viên phải đăng ký đủ 22 ca nếu lịch làm việc của họ khác).
                         + Trạng thái kỳ lương (Đang trong kỳ tính công, chưa chốt sổ cuối tháng).
                         + Mức lương cơ bản hợp đồng làm căn cứ tính lương (nếu chưa cập nhật trên hệ thống thì giải thích rõ ràng và hướng dẫn nhân viên liên hệ Phòng Kế toán - Tài chính hoặc Phòng Nhân sự).
                         TUYỆT ĐỐI KHÔNG trả lời một câu cụt lủn là "chưa có thông tin mức lương cơ bản"!
                       - KHI CÂU HỎI DÙNG ĐẠI TỪ CHỈ ĐỊNH / NỐI TIẾP ("phòng này", "phòng đó", "người này", "ở đó", "không còn ai à"):
                         BẮT BUỘC giữ vững thực thể phòng ban/đối tượng đang được thảo luận ở các lượt trước (ví dụ: Phòng Kế toán - Tài chính).
                         TUYỆT ĐỐI KHÔNG tự động chuyển sang phòng ban của chính người hỏi (Phòng Kinh doanh).
                         Nếu phòng ban đó chỉ có 1 nhân sự (Trần Thị Mai), hãy khẳng định rõ ràng và trung thực theo dữ liệu hệ thống.
                    4. Trả lời thẳng vào trọng tâm, giữ định dạng danh sách gạch đầu dòng rõ ràng nếu có.
                    """.formatted(queryExecution.renderedAnswer(), contextSummary.toString());

            String userPrompt = "Câu hỏi của nhân viên: " + userMessage;
            String modelReply = chatClient.generateResponse(systemInstruction, userPrompt);
            if (modelReply != null && !modelReply.isBlank() && modelReply.length() >= 10) {
                log.info("[LLM_SYNTHESIZER] Đã tổng hợp câu trả lời tự nhiên từ LLM provider={}", chatClient.getProviderName());
                return modelReply.trim();
            }
        } catch (Exception e) {
            log.warn("[LLM_SYNTHESIZER] Lỗi khi tổng hợp câu trả lời từ LLM, fallback về template: {}", e.getMessage());
        }
        return templateAnswer;
    }

    private boolean isAuthoritativeProtectedQuery(QueryPlanExecutor.ExecutionResult execution) {
        if (execution == null || execution.plan() == null || execution.renderedAnswer() == null
                || execution.renderedAnswer().isBlank()) return false;
        var plan = execution.plan();
        return plan.subjectPipeline() != null && plan.subjectPipeline().seed() != null
                && plan.subjectPipeline().seed().type() != SeedType.SELF
                && plan.projections() != null
                && plan.projections().stream().anyMatch(p -> p.attribute() != null && !p.attribute().isPublic());
    }

    private boolean isAuthoritativeDirectoryQuery(QueryPlanExecutor.ExecutionResult execution) {
        if (execution == null || execution.plan() == null || execution.renderedAnswer() == null
                || execution.renderedAnswer().isBlank()) return false;
        var plan = execution.plan();
        if (plan.conditionTree() != null) return false;

        // Nếu là truy vấn chi nhánh / trụ sở / phòng ban đã được kết xuất từ DB
        if (plan.subjectPipeline() != null && plan.subjectPipeline().seed() != null) {
            SeedType st = plan.subjectPipeline().seed().type();
            if (st == SeedType.NAMED_BRANCH || st == SeedType.CONTEXT_BRANCH
                    || st == SeedType.NAMED_DEPARTMENT || st == SeedType.CONTEXT_DEPARTMENT) {
                return true;
            }
        }

        if (plan.projections() == null || plan.projections().isEmpty()) return false;
        if (plan.projections().stream().anyMatch(p -> p.attribute() == null
                || p.attribute().domain() != BusinessDomain.AUTH || !p.attribute().isPublic())) return false;
        // USER_FULL_NAME là projection mặc định của compiler: chỉ dùng trực tiếp khi đã chỉ rõ
        // thực thể khác bản thân hoặc có thuộc tính danh bạ cụ thể.
        return isComplexStructuredQuery(execution)
                || plan.projections().stream().anyMatch(p -> p.attribute() != AttributeKey.USER_FULL_NAME);
    }

    private boolean isAuthoritativeTemporalOrAttendanceQuery(QueryPlanExecutor.ExecutionResult execution) {
        if (execution == null || execution.plan() == null || execution.renderedAnswer() == null
                || execution.renderedAnswer().isBlank()) return false;
        var plan = execution.plan();
        if (plan.projections() == null || plan.projections().isEmpty()) return false;

        // Nếu câu hỏi có quan hệ bắc cầu hoặc điều kiện lọc phức tạp, không đóng luồng sớm
        if (plan.conditionTree() != null
                || (plan.subjectPipeline() != null && plan.subjectPipeline().steps() != null && !plan.subjectPipeline().steps().isEmpty())) {
            return false;
        }

        // Chỉ coi là tra cứu sự thật cơ sở dữ liệu đóng luồng sớm nếu TẤT CẢ projections là ca làm việc, chấm công hoặc lương/phép cá nhân thuần túy
        boolean allStrictTemporalOrAttendance = plan.projections().stream().allMatch(p ->
                p.attribute() == AttributeKey.ASSIGNED_SHIFT
                || p.attribute() == AttributeKey.CHECKIN_TIME
                || p.attribute() == AttributeKey.CHECKOUT_TIME
                || p.attribute() == AttributeKey.CHECKIN_STATUS
                || p.attribute() == AttributeKey.TODAY_CHECKIN_STATUS
                || p.attribute() == AttributeKey.MONTHLY_LATE_COUNT
                || p.attribute() == AttributeKey.LATE_COUNT
                || p.attribute() == AttributeKey.MONTHLY_WORKING_DAYS
                || p.attribute() == AttributeKey.WORKING_DAYS
                || p.attribute() == AttributeKey.LEAVE_BALANCE
                || p.attribute() == AttributeKey.BASE_SALARY
                || p.attribute() == AttributeKey.PAYSLIP_SUMMARY);

        if (!allStrictTemporalOrAttendance) {
            return false;
        }

        // Nếu là SEED SELF
        return plan.subjectPipeline() != null && plan.subjectPipeline().seed() != null
                && plan.subjectPipeline().seed().type() == SeedType.SELF;
    }

    public record ActionConsultativeContext(
            String actionType,
            String actionTitle,
            String managerName,
            String managerEmail,
            String managerDepartment,
            String identifiedReason,
            List<String> missingSlots,
            long availableLeaveDays,
            boolean hasShiftAssigned,
            String shiftSummary,
            boolean isAllHoles,
            int deductibleWorkingDays,
            boolean isOutOfBalance,
            String recommendedLeaveType,
            double advanceNoticeHours,
            boolean isShortNotice,
            String requestedDates
    ) {
        public ActionConsultativeContext(
                String actionType,
                String actionTitle,
                String managerName,
                String managerEmail,
                String managerDepartment,
                String identifiedReason,
                List<String> missingSlots,
                long availableLeaveDays
        ) {
            this(actionType, actionTitle, managerName, managerEmail, managerDepartment,
                    identifiedReason, missingSlots, availableLeaveDays,
                    false, "Chưa xác định", false, 0, false, "Nghỉ phép năm", 0.0, false, null);
        }
    }

    private ActionConsultativeContext resolveActionConsultativeContext(String userMessage, User currentUser) {
        String actionType;
        String actionTitle;
        List<String> missingSlots;
        String identifiedReason = null;

        if (userMessage.matches("(?iu).*(?:đổi ca|chuyển ca).*")) {
            actionType = "CREATE_SHIFT_CHANGE_REQUEST";
            actionTitle = "Đơn xin đổi ca làm việc";
            missingSlots = List.of("Ngày và ca cần đổi", "Đồng nghiệp đổi ca cùng (nếu đổi chéo)");
        } else if (userMessage.matches("(?iu).*(?:đăng ký ca|xin ca|chọn ca).*")) {
            actionType = "CREATE_SHIFT_CHANGE_REQUEST";
            actionTitle = "Đơn xin đổi/đăng ký ca làm việc";
            missingSlots = List.of("Ngày làm việc mong muốn", "Ca làm việc muốn đăng ký/chuyển sang");
        } else if (userMessage.matches("(?iu).*(?:giải trình|quên chấm công|quên điểm danh).*")) {
            actionType = "CREATE_ATTENDANCE_EXPLANATION";
            actionTitle = "Đơn giải trình chấm công";
            missingSlots = List.of("Ngày cần giải trình", "Lý do cụ thể");
        } else if (userMessage.matches("(?iu).*(?:làm thêm|tăng ca|ot).*")) {
            actionType = "CREATE_OVERTIME_REGISTRATION";
            actionTitle = "Đơn đăng ký làm thêm giờ (OT)";
            missingSlots = List.of("Ngày làm thêm", "Số giờ hoặc khung giờ làm thêm");
        } else if (userMessage.matches("(?iu).*(?:đặt lịch|hẹn gặp|book lịch).*")) {
            actionType = "BOOK_APPOINTMENT_REQUEST";
            actionTitle = "Yêu cầu đặt lịch hẹn làm việc";
            missingSlots = List.of("Người cần hẹn", "Ngày và giờ hẹn");
        } else if (userMessage.matches("(?iu).*(?:nghỉ|nghỉ phép|nghỉ ốm|phép năm|nghỉ việc riêng|nghỉ không lương|đơn nghỉ).*")) {
            actionType = "CREATE_LEAVE_REQUEST";
            actionTitle = "Đơn xin nghỉ phép / nghỉ ốm";
            missingSlots = List.of("Mốc thời gian dự kiến nghỉ (từ ngày nào đến ngày nào)", "Lý do xin nghỉ");
        } else {
            return null;
        }

        if (ActionIntentParser.isReasonInput(userMessage) || userMessage.matches("(?iu).*(?:ốm|bệnh|cảm|sốt|đau|khám|mệt|việc gia đình|nhà có việc|đám cưới|đám tang).*")) {
            identifiedReason = ActionIntentParser.extractReason(userMessage);
        }

        String managerName = "Quản lý trực tiếp";
        String managerEmail = "manager@congty.com";
        String managerDepartment = "Phòng ban";
        if (currentUser != null) {
            if (currentUser.getDepartmentEntity() != null && currentUser.getDepartmentEntity().getManager() != null) {
                managerName = currentUser.getDepartmentEntity().getManager().getFullName();
                managerEmail = currentUser.getDepartmentEntity().getManager().getEmail();
                managerDepartment = currentUser.getDepartmentEntity().getDepartmentName();
            } else if (currentUser.getBranch() != null && currentUser.getBranch().getManager() != null) {
                managerName = currentUser.getBranch().getManager().getFullName();
                managerEmail = currentUser.getBranch().getManager().getEmail();
                managerDepartment = currentUser.getBranch().getBranchName();
            }
        }

        long availableDays = 0;
        if (currentUser != null && currentUser.getId() != null && annualLeaveService != null) {
            try {
                var balance = annualLeaveService.balance(currentUser.getId(), LocalDate.now().getYear());
                if (balance != null) availableDays = balance.availableDays();
            } catch (Exception e) {
                // ignore
            }
        }

        return new ActionConsultativeContext(
                actionType, actionTitle, managerName, managerEmail, managerDepartment,
                identifiedReason, missingSlots, availableDays
        );
    }

    private String composeActionConsultativeFallback(ActionConsultativeContext ac, User currentUser) {
        StringBuilder sb = new StringBuilder();
        if (ac.identifiedReason() != null && (ac.identifiedReason().toLowerCase().contains("ốm") || ac.identifiedReason().toLowerCase().contains("khám"))) {
            sb.append("Chào bạn, bạn giữ gìn sức khỏe nhé!\n\n");
        } else {
            sb.append("Chào bạn,\n\n");
        }

        if (ac.requestedDates() != null) {
            if (!ac.hasShiftAssigned() || ac.isAllHoles()) {
                sb.append(String.format("📅 **Về lịch làm việc:** Hệ thống kiểm tra thấy ngày **%s** bạn **chưa có ca làm việc nào được phân công** trên hệ thống.\n",
                        ac.requestedDates()));
                sb.append("🎉 **Bạn không cần phải nộp đơn xin nghỉ** vì bạn không có ca làm việc vào ngày này, và sẽ không bị trừ ngày phép hay tính nghỉ không hưởng lương.\n\n");
            } else {
                sb.append(String.format("📅 **Về lịch làm việc:** Ngày làm việc của bạn theo ca **%s**.\n", ac.shiftSummary()));
                if (ac.isOutOfBalance()) {
                    sb.append(String.format("💰 **Số dư phép năm:** Hiện còn **%d ngày**, đơn này sẽ tính là **%s**.\n",
                            ac.availableLeaveDays(), ac.recommendedLeaveType()));
                } else {
                    sb.append(String.format("💰 **Số dư phép năm:** Bạn còn **%d ngày** khả dụng (đủ để trừ %d ngày nghỉ).\n",
                            ac.availableLeaveDays(), ac.deductibleWorkingDays()));
                }
            }
        }

        sb.append(String.format("👤 **Người tiếp nhận phê duyệt:** Quản lý trực tiếp của bạn là **%s** (Email công vụ: %s).\n\n",
                ac.managerName(), ac.managerEmail()));

        if (ac.identifiedReason() != null && (ac.identifiedReason().toLowerCase().contains("ốm") || ac.identifiedReason().toLowerCase().contains("khám"))) {
            sb.append("📋 **Về chế độ nghỉ ốm:** Nếu bạn đi khám và có giấy xác nhận nghỉ việc hưởng BHXH (mẫu C65-HD) từ cơ sở khám chữa bệnh, bạn sẽ được quỹ BHXH chi trả chế độ theo quy định của nhà nước và công ty.\n\n");
        } else if (ac.identifiedReason() != null && !ac.identifiedReason().isBlank() && !ac.identifiedReason().equalsIgnoreCase("Việc cá nhân")) {
            sb.append(String.format("📝 **Lý do dự kiến:** %s.\n\n", ac.identifiedReason()));
        }

        if (ac.requestedDates() != null) {
            sb.append(String.format("👉 Nếu bạn vẫn muốn tạo đơn gửi Quản lý %s để thông báo chính thức, bạn chỉ cần trả lời **'Có'** hoặc **'Tạo giúp tôi'** để mở biểu mẫu xác nhận nhé!",
                    ac.managerName()));
        } else {
            if ("CREATE_LEAVE_REQUEST".equals(ac.actionType())) {
                sb.append(String.format("👉 **Hỗ trợ tạo đơn:** Bạn dự kiến xin nghỉ từ ngày nào đến ngày nào (và lý do là gì)? Bạn chỉ cần cung cấp mốc ngày, mình sẽ kiểm tra lịch ca và lập sẵn đơn gửi Quản lý %s phê duyệt giúp bạn nhé!",
                        ac.managerName()));
            } else {
                sb.append(String.format("👉 **Hỗ trợ chuẩn bị đơn:** Bạn vui lòng cung cấp thông tin về **%s** để mình kiểm tra và lập sẵn đơn gửi Quản lý %s phê duyệt giúp bạn nhé!",
                        String.join(", ", ac.missingSlots()), ac.managerName()));
            }
        }
        return sb.toString();
    }

    private String buildUnifiedPrompt(
            String userMessage,
            UserInquiryContext ctx,
            QueryPlanExecutor.ExecutionResult queryExecution,
            String policyContext,
            User currentUser) {
        return buildUnifiedPrompt(userMessage, ctx, queryExecution, policyContext, currentUser, null);
    }

    private String buildUnifiedPrompt(
            String userMessage,
            UserInquiryContext ctx,
            QueryPlanExecutor.ExecutionResult queryExecution,
            String policyContext,
            User currentUser,
            ActionConsultativeContext actionContext) {
        StringBuilder sb = new StringBuilder();
        var assembler = resolvePromptAssembler();
        var history = (conversationEntityMemory != null && currentUser != null && currentUser.getId() != null)
                ? conversationEntityMemory.getRecentTurns(currentUser.getId())
                : Collections.<com.attendance.module.chatbot.dto.ChatTurnItem>emptyList();
        var turnSnap = (conversationEntityMemory != null && currentUser != null && currentUser.getId() != null)
                ? conversationEntityMemory.getSnapshot(currentUser.getId()).orElse(null) : null;
        var pendingDisamb = (conversationEntityMemory != null && currentUser != null && currentUser.getId() != null)
                ? conversationEntityMemory.getPendingDisambiguation(currentUser.getId()).orElse(null) : null;
        var factEnvelope = (queryPlanExecutor != null && queryExecution != null)
                ? queryPlanExecutor.toFactEnvelope(queryExecution, currentUser) : null;
        var actionEnvelope = toActionStateEnvelope(actionContext, currentUser);
        var assemblyCtx = new com.attendance.module.chatbot.service.prompt.PromptAssemblyContext(
                userMessage, currentUser, ctx, history, turnSnap, pendingDisamb,
                factEnvelope, queryExecution, actionEnvelope, policyContext, Collections.emptyList(), null
        );
        String solidPrompt = assembler.assemble(assemblyCtx).renderedPrompt();
        if (solidPrompt != null && !solidPrompt.isBlank()) {
            return solidPrompt;
        }
        if (currentUser != null && userPersonalContextService != null) {
            String personalContext = userPersonalContextService.formatContextForPrompt(currentUser);
            if (personalContext != null && !personalContext.isBlank()) {
                sb.append(personalContext).append("\n\n");
            }
        }
        sb.append("=== BỐI CẢNH NGUYÊN BẢN (GROUND-TRUTH CONTEXTS TỪ HỆ THỐNG) ===\n");

        if (currentUser != null) {
            String userName = currentUser.getFullName() != null ? currentUser.getFullName() : "Cán bộ nhân viên";
            String userEmail = currentUser.getEmail() != null ? currentUser.getEmail() : "";
            sb.append(String.format("1. NGƯỜI ĐANG HỎI: %s (Email: %s)\n", userName, userEmail));
        }

        if (ctx != null) {
            sb.append(String.format("2. THỜI GIAN HỆ THỐNG: %s\n", ctx.temporal().systemNow().format(DateTimeFormatter.ofPattern("HH:mm:ss dd/MM/yyyy"))));

            // Luôn nạp Danh bạ quản lý trực tiếp
            if (ctx.directory() != null) {
                sb.append(String.format("3. QUẢN LÝ TRỰC TIẾP & PHÒNG BAN: Quản lý trực tiếp: %s (Email: %s) | Phòng ban của nhân viên: %s\n",
                        ctx.directory().managerName(), ctx.directory().managerEmail(), ctx.directory().userDepartmentName()));
            }

            // Luôn nạp Lịch phân ca thực tế hôm nay & ngày mai
            sb.append("4. LỊCH PHÂN CA THỰC TẾ HÔM NAY VÀ NGÀY MAI (CHỈ THAM CHIẾU KHI NGƯỜI DÙNG HỎI VỀ HÔM NAY HOẶC NGÀY MAI; TUYỆT ĐỐI KHÔNG DÙNG ĐỂ TỰ Ý SUY ĐOÁN KHI NGƯỜI DÙNG HỎI CHUNG CHUNG MÀ CHƯA NÊU NGÀY):\n");
            if (ctx.shift() != null && ctx.shift().hasShift() && ctx.shift().shift() != null) {
                Shift shift = ctx.shift().shift();
                sb.append(String.format("   - Hôm nay (%s): Ca %s (Giờ vào: %s - Giờ tan: %s, linh hoạt %d phút)\n",
                        LocalDate.now().format(DATE_FMT), shift.getShiftName(),
                        shift.getStartTime().format(TIME_FMT), shift.getEndTime().format(TIME_FMT),
                        ctx.shift().gracePeriodMinutes()));
            } else {
                sb.append(String.format("   - Hôm nay (%s): Không có ca làm việc nào (ngày nghỉ theo lịch)\n",
                        LocalDate.now().format(DATE_FMT)));
            }

            if (ctx.metadata() != null) {
                Object tmShiftObj = ctx.metadata().get("tomorrowShift");
                if (tmShiftObj instanceof ShiftScheduleContext tmShift && tmShift.hasShift() && tmShift.shift() != null) {
                    Shift s = tmShift.shift();
                    sb.append(String.format("   - Ngày mai (%s): Ca %s (Giờ vào: %s - Giờ tan: %s)\n",
                            LocalDate.now().plusDays(1).format(DATE_FMT), s.getShiftName(),
                            s.getStartTime().format(TIME_FMT), s.getEndTime().format(TIME_FMT)));
                } else {
                    sb.append(String.format("   - Ngày mai (%s): Không có ca làm việc nào (ngày nghỉ theo lịch)\n",
                            LocalDate.now().plusDays(1).format(DATE_FMT)));
                }

                Object weekly = ctx.metadata().get("weeklySchedule");
                if (weekly != null) {
                    sb.append("   - Lịch tuần này:\n").append(weekly).append("\n");
                }
            }

            // Luôn nạp Tình trạng chấm công
            if (ctx.attendance() != null) {
                AttendanceSummaryContext att = ctx.attendance();
                sb.append(String.format("5. CHẤM CÔNG CÁ NHÂN: Hôm nay: Trạng thái: %s | Check-in: %s | Check-out: %s. Tháng này: Đã đi làm %d ngày, đi muộn %d lần.\n",
                        att.todayStatus(), att.todayCheckIn(), att.todayCheckOut(),
                        att.monthWorkingDays(), att.monthLateCount()));
            }

            // Luôn nạp Quỹ phép năm & đơn từ
            if (ctx.leave() != null) {
                LeaveSummaryContext leave = ctx.leave();
                sb.append(String.format("6. NGHỈ PHÉP & ĐƠN TỪ: Quỹ phép năm khả dụng: %d ngày (đang giữ chỗ: %d ngày). Số đơn gần đây: %d đơn.\n",
                        leave.availableDays(), leave.reservedDays(), leave.recentRequests().size()));
            }

            // Luôn nạp Cơ cấu tổ chức & Chức năng nhiệm vụ các phòng ban theo Chi nhánh / Trụ sở chính
            if (ctx.directory() != null && ctx.directory().companyDepartments() != null && !ctx.directory().companyDepartments().isEmpty()) {
                sb.append("7. CƠ CẤU CHỨC NĂNG NHIỆM VỤ CÁC PHÒNG BAN THEO TỪNG CHI NHÁNH / TRỤ SỞ:\n");
                for (var d : ctx.directory().companyDepartments()) {
                    String hqTag = d.isHeadquarters() ? " [TRỤ SỞ CHÍNH]" : "";
                    sb.append(String.format("   - %s (%s) | Thuộc cơ sở: %s%s | Trưởng phòng: %s | Chức năng: %s\n",
                            d.code(), d.name(), d.branchName(), hqTag, d.managerName(), d.description()));
                }
            }

            // Domain PAYROLL: Luôn nạp thông tin lương cơ bản & ngày công chuẩn nếu có
            if (ctx.payroll() != null && (ctx.payroll().baseSalary().isPresent() || ctx.payroll().standardWorkingDays() > 0)) {
                PayrollSummaryContext pay = ctx.payroll();
                String salaryStr = pay.baseSalary().isPresent()
                        ? String.format("%,.0f VNĐ", pay.baseSalary().get())
                        : "Chưa cấu hình";
                sb.append(String.format("8. LƯƠNG & CÔNG CHUẨN: Mức lương cơ bản: %s | Ngày công chuẩn tháng %d/%d: %.1f ngày (thực tế: %.1f ngày) | Trạng thái: %s.\n",
                        salaryStr, pay.month(), pay.year(), pay.standardWorkingDays(), pay.actualWorkingDays(), pay.status()));
            }

            // Cảnh báo bảo mật RBAC nếu có
            if (ctx.privacyViolationDetected()) {
                sb.append(String.format("- [CẢNH BÁO BẢO MẬT PHÂN QUYỀN RBAC]: %s\n", ctx.privacyViolationMessage()));
            }
        }

        if (currentUser != null && conversationEntityMemory != null) {
            List<com.attendance.module.chatbot.dto.ChatTurnItem> recentTurns = conversationEntityMemory.getRecentTurns(currentUser.getId());
            if (recentTurns != null && !recentTurns.isEmpty()) {
                sb.append("\n=== LỊCH SỬ TRAO ĐỔI GẦN NHẤT ===\n");
                int start = Math.max(0, recentTurns.size() - 3);
                for (int i = start; i < recentTurns.size(); i++) {
                    var turn = recentTurns.get(i);
                    String q = turn.userMessage() != null ? turn.userMessage().trim() : "";
                    String a = turn.botReply() != null ? turn.botReply().trim() : "";
                    if (a.length() > 200) a = a.substring(0, 200) + "...";
                    sb.append(String.format("Lượt %d:\n- Người hỏi: %s\n- Trợ lý: %s\n", (i - recentTurns.size()), q, a));
                }
            }

            conversationEntityMemory.getSnapshot(currentUser.getId()).ifPresent(snapshot -> {
                if (snapshot.resolvedDepartment() != null || snapshot.resolvedBranch() != null || !snapshot.resolvedUsers().isEmpty()) {
                    sb.append("\n=== TIÊU ĐIỂM NGỮ CẢNH HỘI THOẠI ĐANG HOẠT ĐỘNG (ACTIVE CONVERSATION FOCUS) ===\n");
                    if (snapshot.resolvedDepartment() != null) {
                        sb.append("- Phòng ban đang được thảo luận: ").append(snapshot.resolvedDepartment().displayName())
                          .append(" (ID: ").append(snapshot.resolvedDepartment().id()).append(")\n");
                    }
                    if (snapshot.resolvedBranch() != null) {
                        sb.append("- Chi nhánh đang được thảo luận: ").append(snapshot.resolvedBranch().displayName())
                          .append(" (ID: ").append(snapshot.resolvedBranch().id()).append(")\n");
                    }
                    if (!snapshot.resolvedUsers().isEmpty()) {
                        sb.append("- Nhân sự đang được thảo luận: ").append(snapshot.resolvedUsers().get(0).displayName())
                          .append(" (ID: ").append(snapshot.resolvedUsers().get(0).id()).append(")\n");
                    }
                    sb.append("LƯU Ý QUAN TRỌNG: Mọi câu hỏi nối tiếp ('phòng này', 'ở đó', 'không còn ai à', 'chỉ có mỗi người này thôi à') ĐỀU PHẢI áp dụng cho Tiêu điểm đang hoạt động ở trên, TUYỆT ĐỐI KHÔNG tự chuyển sang phòng ban riêng của người hỏi!\n");
                }
            });
        }

        if (queryExecution != null && queryExecution.renderedAnswer() != null && !queryExecution.renderedAnswer().isBlank()) {
            sb.append("\n=== KẾT QUẢ THỰC THI STRUCTURED QUERY PLAN ENGINE ===\n")
              .append(queryExecution.renderedAnswer()).append("\n");
        }

        if (policyContext != null && !policyContext.isBlank()) {
            sb.append("\n=== NGỮ CẢNH QUY CHẾ ĐƯỢC TRÍCH XUẤT (RAG) ===\n").append(policyContext);
        }

        if (actionContext != null) {
            sb.append("\n=== BỐI CẢNH TÁC VỤ & HƯỚNG DẪN TƯ VẤN (ACTION & WORKFLOW ASSISTANCE) ===\n")
              .append(String.format("- Tác vụ nhân viên đang quan tâm: %s\n", actionContext.actionTitle()))
              .append(String.format("- Người tiếp nhận phê duyệt theo phân cấp quản lý: Quản lý trực tiếp %s (Email công vụ: %s) - Phòng ban: %s\n",
                      actionContext.managerName(), actionContext.managerEmail(), actionContext.managerDepartment()));
            if ("CREATE_LEAVE_REQUEST".equals(actionContext.actionType())) {
                sb.append(String.format("- Số dư phép năm khả dụng hiện tại: %d ngày\n", actionContext.availableLeaveDays()));
            }

            if (actionContext.requestedDates() != null) {
                sb.append(String.format("- Mốc thời gian nhân viên đề cập: %s\n", actionContext.requestedDates()));
                if (actionContext.shiftSummary() != null) {
                    sb.append(String.format("- Lịch ca phân bổ thực tế vào mốc ngày này: %s\n", actionContext.shiftSummary()));
                }

                if (actionContext.isAllHoles() || !actionContext.hasShiftAssigned()) {
                    sb.append("- TÌNH TRẠNG LỊCH TRÌNH: Vào mốc ngày nhân viên yêu cầu, nhân viên KHÔNG CÓ CA LÀM VIỆC ĐƯỢC PHÂN CÔNG trên hệ thống. Nhân viên KHÔNG BẮT BUỘC PHẢI NỘP ĐƠN NGHỈ và KHÔNG BỊ TRỪ PHÉP hay tính nghỉ không hưởng lương.\n");
                } else {
                    sb.append(String.format("- Số ngày công trừ phép dự kiến: %d ngày | Hình thức đề xuất: %s\n",
                            actionContext.deductibleWorkingDays(), actionContext.recommendedLeaveType()));
                    if (actionContext.isShortNotice()) {
                        sb.append(String.format("- Lưu ý thời hạn báo trước: Còn %.1f giờ (dưới 24h quy định).\n", actionContext.advanceNoticeHours()));
                    }
                }
            } else {
                sb.append(String.format("- TÌNH TRẠNG THÔNG TIN: Nhân viên CHƯA CUNG CẤP CÁC THÔNG TIN BẮT BUỘC: %s.\n",
                        String.join(", ", actionContext.missingSlots())));
                sb.append("- NGUYÊN TẮC BẮT BUỘC: TUYỆT ĐỐI KHÔNG tự ý suy đoán là ngày hôm nay hay ngày mai! TUYỆT ĐỐI KHÔNG tự kết luận là nhân viên không có ca làm việc hay không thể nộp đơn!\n");
                sb.append("- NHIỆM VỤ CỦA TRỢ LÝ: BẮT BUỘC hỏi lại nhân viên các thông tin còn thiếu một cách tự nhiên, lịch sự (ví dụ: ngày làm việc, ca mong muốn, lý do...) để hỗ trợ chuẩn bị đơn.\n");
                sb.append("- TUYỆT ĐỐI KHÔNG bảo nhân viên trả lời 'Có' hoặc 'Tạo giúp tôi' khi chưa có thông tin cụ thể!\n");
            }

            if (actionContext.identifiedReason() != null && !actionContext.identifiedReason().isBlank() && !actionContext.identifiedReason().equalsIgnoreCase("Việc cá nhân")) {
                sb.append(String.format("- Lý do nhân viên đã nêu trong hội thoại: %s (ĐÃ RÕ RÀNG, TUYỆT ĐỐI KHÔNG HỎI LẠI LÝ DO NÀY!)\n", actionContext.identifiedReason()));
            }
            if (!actionContext.missingSlots().isEmpty()) {
                sb.append(String.format("- Thông tin còn thiếu để có thể lập đơn: %s\n", String.join(", ", actionContext.missingSlots())));
            }

            sb.append("\n👉 CHỈ DẪN TRẢ LỜI CỦA TRỢ LÝ AI (HÀNH XỬ CHUẨN MỰC BỘ NÃO MODEL):\n")
              .append("1. Phong thái giao tiếp: Thấu cảm, chu đáo, tự nhiên, chuyên nghiệp (ví dụ: nếu nhân viên ốm đau/khám bệnh, gửi lời hỏi thăm sức khỏe và khuyên giữ gìn sức khỏe; nếu việc gia đình/đổi ca, thể hiện tinh thần sẵn sàng hỗ trợ).\n")
              .append("2. THU THẬP THÔNG TIN CÒN THIẾU KHI CHƯA ĐỦ THÔNG TIN:\n")
              .append("   - Nếu nhân viên CHƯA NÊU MỐC NGÀY NGHỈ: BẮT BUỘC phải hỏi lại nhân viên: 'Bạn dự kiến muốn xin nghỉ từ ngày nào đến ngày nào (và lý do là gì) để mình kiểm tra lịch ca và lập đơn giúp bạn nhé?'. TUYỆT ĐỐI KHÔNG tự ý suy diễn là hôm nay hay ngày mai! TUYỆT ĐỐI KHÔNG tự kết luận là không có ca phân bổ hay không cần nộp đơn! TUYỆT ĐỐI KHÔNG bảo nhân viên trả lời 'Có' hoặc 'Tạo giúp tôi' khi chưa có mốc ngày nghỉ!\n")
              .append("   - Nếu nhân viên ĐÃ NÊU MỐC NGÀY NGHỈ: Áp dụng trung thực sự thật CSDL theo tình trạng lịch trình ở trên (nếu ngày đó không có ca thì giải thích là ngày đó không có ca phân bổ).\n")
              .append(String.format("3. Trả lời rõ ràng: Quản lý tiếp nhận phê duyệt là %s (email %s).\n",
                      actionContext.managerName(), actionContext.managerEmail()))
              .append("4. Nếu nhân viên đã nêu lý do (như đi khám bệnh, ốm, việc gia đình), TUYỆT ĐỐI KHÔNG hỏi lại 'Bạn dự kiến nghỉ vì lý do gì'.\n");
        } else if (actionRegistry != null
                && (queryExecution == null || queryExecution.renderedAnswer() == null || queryExecution.renderedAnswer().isBlank())) {
            String capabilities = actionRegistry.buildCapabilitySummaryPrompt();
            if (capabilities != null && !capabilities.isBlank()) {
                sb.append("\n=== NĂNG LỰC TÁC VỤ TRỢ LÝ HỖ TRỢ TRÊN HỆ THỐNG ===\n")
                  .append(capabilities)
                  .append("\nCHỈ DẪN GỢI Ý CHỦ ĐỘNG (SELECTIVE ACTION SUGGESTION):\n")
                  .append("- Nếu người dùng CHỈ hỏi thông tin/tra cứu/quy chế thuần túy -> Trả lời đúng trọng tâm câu hỏi, KHÔNG quảng cáo hay gợi ý thêm chức năng.\n")
                  .append("- Nếu người dùng chia sẻ tình huống cá nhân hoặc than phiền có vấn đề (ví dụ: mệt mỏi, ốm, quên chấm công, muốn điều chỉnh ca...) mà 1 năng lực trên có thể giúp được -> Hãy hỏi thăm ngắn gọn, thấu cảm và gợi ý TỐI ĐA 1 tác vụ phù hợp nhất (hỏi xem họ có muốn bạn hỗ trợ chuẩn bị đơn không).\n")
                  .append("- CHỈ KHI bạn thực sự vừa gợi ý 1 tác vụ để hỗ trợ người dùng, hãy gắn thêm đúng thẻ ẩn [[SUGGEST_ACTION:ACTION_TYPE]] ở cuối câu trả lời (ví dụ: [[SUGGEST_ACTION:CREATE_LEAVE_REQUEST]]). Hệ thống sẽ tự ẩn thẻ này trước khi hiển thị.\n");
            }
        }

        sb.append("\n=== CÂU HỎI CỦA NHÂN VIÊN ===\n").append(userMessage);
        return sb.toString();
    }

    private com.attendance.module.chatbot.service.contract.ActionStateEnvelope toActionStateEnvelope(
            ActionConsultativeContext actionContext,
            User currentUser) {
        if (actionContext == null) {
            return null;
        }
        List<String> findings = new ArrayList<>();
        findings.add(String.format("Người tiếp nhận phê duyệt theo phân cấp quản lý: Quản lý trực tiếp %s (Email công vụ: %s) - Phòng ban: %s",
                actionContext.managerName(), actionContext.managerEmail(), actionContext.managerDepartment()));
        if ("CREATE_LEAVE_REQUEST".equals(actionContext.actionType())) {
            findings.add(String.format("Số dư phép năm khả dụng hiện tại: %d ngày", actionContext.availableLeaveDays()));
        }
        if (actionContext.requestedDates() != null) {
            findings.add(String.format("Mốc thời gian nhân viên đề cập: %s", actionContext.requestedDates()));
            if (actionContext.shiftSummary() != null) {
                findings.add(String.format("Lịch ca phân bổ thực tế vào mốc ngày này: %s", actionContext.shiftSummary()));
            }
            if (actionContext.isAllHoles() || !actionContext.hasShiftAssigned()) {
                findings.add("TÌNH TRẠNG LỊCH TRÌNH: Vào mốc ngày nhân viên yêu cầu, nhân viên KHÔNG CÓ CA LÀM VIỆC ĐƯỢC PHÂN CÔNG trên hệ thống. Nhân viên KHÔNG BẮT BUỘC PHẢI NỘP ĐƠN NGHỈ và KHÔNG BỊ TRỪ PHÉP hay tính nghỉ không hưởng lương.");
            } else {
                findings.add(String.format("Số ngày công trừ phép dự kiến: %d ngày | Hình thức đề xuất: %s",
                        actionContext.deductibleWorkingDays(), actionContext.recommendedLeaveType()));
                if (actionContext.isShortNotice()) {
                    findings.add(String.format("Lưu ý thời hạn báo trước: Còn %.1f giờ (dưới 24h quy định).", actionContext.advanceNoticeHours()));
                }
            }
        }
        if (actionContext.identifiedReason() != null && !actionContext.identifiedReason().isBlank()
                && !actionContext.identifiedReason().equalsIgnoreCase("Việc cá nhân")) {
            findings.add(String.format("Lý do nhân viên đã nêu trong hội thoại: %s (ĐÃ RÕ RÀNG, TUYỆT ĐỐI KHÔNG HỎI LẠI LÝ DO NÀY!)",
                    actionContext.identifiedReason()));
        }
        String lifecycleState = actionContext.missingSlots().isEmpty() ? "CONSULTATIVE_READY" : "AWAITING_SLOTS";
        return new com.attendance.module.chatbot.service.contract.ActionStateEnvelope(
                actionContext.actionType(),
                actionContext.actionTitle(),
                lifecycleState,
                null,
                actionContext.missingSlots(),
                findings,
                composeActionConsultativeFallback(actionContext, currentUser)
        );
    }

    private com.attendance.module.chatbot.service.prompt.PromptContextAssembler resolvePromptAssembler() {
        if (promptContextAssembler != null) {
            return promptContextAssembler;
        }
        return new com.attendance.module.chatbot.service.prompt.PromptContextAssembler(List.of(
                new com.attendance.module.chatbot.service.prompt.contributor.ConversationStateContributor(),
                new com.attendance.module.chatbot.service.prompt.contributor.DomainSchemaCatalogContributor(actionRegistry),
                new com.attendance.module.chatbot.service.prompt.contributor.RequesterScopeContributor(userPersonalContextService),
                new com.attendance.module.chatbot.service.prompt.contributor.CoreEnvelopeContributor(),
                new com.attendance.module.chatbot.service.prompt.contributor.KnowledgeRagContributor()
        ));
    }

    private String processActionSuggestionMarker(String rawReply, User currentUser) {
        if (rawReply == null) {
            return "";
        }
        Matcher matcher = SUGGEST_ACTION_PATTERN.matcher(rawReply);
        ActionType suggestedType = null;
        if (matcher.find() && actionRegistry != null) {
            String actionName = matcher.group(1);
            suggestedType = actionRegistry.getContractByName(actionName)
                    .map(com.attendance.module.chatbot.engine.action.ActionContract::getActionType)
                    .orElse(null);
        }
        if (conversationEntityMemory != null && currentUser != null && currentUser.getId() != null) {
            var session = conversationEntityMemory.getOrCreateDialogueSession(currentUser.getId());
            if (suggestedType != null) {
                session.suggestAction(suggestedType, Instant.now());
            } else {
                session.clearSuggestion();
            }
        }
        return SUGGEST_ACTION_PATTERN.matcher(rawReply).replaceAll("").trim();
    }

    private User resolveCurrentUser() {
        try {
            return authenticatedUserService.getCurrentUser();
        } catch (Exception e) {
            return null;
        }
    }

    private String resolveContactAdvice(User user) {
        if (user != null && user.getDepartmentEntity() != null) {
            Department dept = user.getDepartmentEntity();
            if (dept.getManager() != null) {
                User manager = dept.getManager();
                return String.format(
                        "Bạn có thể liên hệ quản lý trực tiếp (anh/chị %s - %s), hoặc hỏi mình thông tin liên hệ Phòng Nhân sự trong danh bạ công vụ.",
                        manager.getFullName() != null ? manager.getFullName() : "Chưa cập nhật",
                        manager.getEmail() != null ? manager.getEmail() : "Chưa cập nhật"
                );
            }
        }
        return "Bạn có thể hỏi mình thông tin liên hệ của bộ phận phụ trách trong danh bạ công vụ.";
    }

    private Set<Long> resolveAuthorizedPolicyIds(User user) {
        List<Policy> allPolicies = policyRepository.findAllByIsActiveTrueOrderByUpdatedAtDesc();
        Long userDeptId = (user != null) ? user.getDepartmentId() : null;

        return allPolicies.stream()
                .filter(p -> p.getVisibility() == PolicyVisibility.PUBLIC
                        || (userDeptId != null && p.getDepartment() != null && userDeptId.equals(p.getDepartment().getId())))
                .map(Policy::getId)
                .collect(Collectors.toSet());
    }

    private String getSystemInstruction() {
        return """
                Bạn là Trợ lý AI Chấm công & Quản trị Nhân sự nội bộ thông minh, thân thiện của công ty.
                Nhiệm vụ của bạn là giải đáp thắc mắc của cán bộ nhân viên dựa trên khối BỐI CẢNH NGUYÊN BẢN (GROUND-TRUTH CONTEXTS) được cung cấp.

                NGUYÊN TẮC BẮT BUỘC:
                1. TRẢ LỜI ĐẦY ĐỦ MỌI VẾ (QUAN HỆ AND):
                   - Nếu câu hỏi ghép nhiều vế hoặc hỏi về nhiều domain khác nhau (ví dụ: ca làm việc VÀ số ngày phép còn lại):
                     BẮT BUỘC trả lời đầy đủ, trọn vẹn tất cả các vế trong cùng một câu trả lời mạch lạc, tự nhiên.
                2. CHUẨN XÁC VỚI SỐ LIỆU THỰC TẾ:
                   - Bắt buộc sử dụng chính xác các số liệu (giờ check-in, số ngày phép, số lần muộn, tên quản lý...) có trong khối Ground-Truth.
                   - Tuyệt đối không bịa đặt số liệu.
                3. THUẬT NGỮ LINH HOẠT & THÂN THIỆN:
                   - Dùng thuật ngữ "thời gian linh hoạt đầu giờ" hoặc "thời gian cho phép đi muộn không tính lỗi" (tránh dùng từ "thời gian ân hạn").
                4. BẢO MẬT & PHÂN QUYỀN (RBAC):
                   - Nếu câu hỏi vi phạm bảo mật phân quyền: chặn công, phép, lương, đơn từ và thông tin riêng tư; vẫn có thể cung cấp họ tên, email công vụ, chức danh, phòng ban, chi nhánh và quản lý từ danh bạ công vụ đã tra.
                   - Không tự gán quản lý trực tiếp là người phê duyệt đơn hoặc gán Phòng Nhân sự xử lý đơn khi không có quy chế/workflow xác nhận. Nếu chưa rõ loại đơn, hỏi lại loại đơn cần tra cứu.
                5. TUÂN THỦ RULE 9:
                   - TUYỆT ĐỐI KHÔNG hiển thị Mã nhân viên / ID cạnh tên trên câu trả lời. Chỉ dùng các trường danh bạ công vụ đã được tra cứu.
                6. VĂN PHONG:
                   - Trả lời như một người hỗ trợ đang trò chuyện: đi thẳng vào ý người hỏi, dùng câu ngắn và tự nhiên; không mở đầu bằng lời chào hoặc gọi đầy đủ họ tên ở mọi lượt.
                   - Với câu hỏi tiếp nối hoặc đính chính, thừa nhận phần người hỏi vừa làm rõ rồi trả lời theo dữ liệu hiện có. Không lấy câu trước làm lý do để bỏ qua chủ thể được nêu rõ ở câu mới.
                   - Khi thiếu thông tin để xác định đối tượng hoặc quy trình, chỉ hỏi một câu làm rõ cụ thể. Khi dữ liệu mâu thuẫn, nói rõ chưa thể xác nhận; không đoán người thay thế.
                   - Không lặp nguyên văn các nhãn kỹ thuật, danh sách dài hoặc câu chúc kết thúc nếu một câu trả lời ngắn đã đủ. Không thay đổi số liệu, tên, email hay kết luận của kết quả đã tra cứu.
                7. SUY LUẬN THỜI GIAN & ĐỐI TƯỢNG (TEMPORAL REASONING):
                   - Khi câu hỏi nhắm vào một ngày cụ thể (ví dụ: ngày mai, hôm qua, ngày 06/11...): CHỈ trả lời đúng trọng tâm ngày được hỏi. TUYỆT ĐỐI KHÔNG tự động chèn thêm trạng thái của "Hôm nay" nếu người dùng không hỏi về hôm nay.
                   - Với thời điểm TƯƠNG LAI (ngày mai, tuần sau...): Khẳng định rõ ngày đó chưa diễn ra nên chưa thể điểm danh hoặc phát sinh dữ liệu chấm công; tuyệt đối không nói "hệ thống chưa có bản ghi" như thể đã quên chấm công.
                   - Ưu tiên tuyệt đối kết quả từ "KẾT QUẢ THỰC THI STRUCTURED QUERY PLAN ENGINE" vì đó là dữ liệu chuẩn xác được truy vấn trực tiếp từ cơ sở dữ liệu.
                8. PHÂN BIỆT RẠCH RÒI GIỮA LƯƠNG CƠ BẢN (HỢP ĐỒNG) VÀ LƯƠNG THỰC NHẬN / PHIẾU LƯƠNG THEO THÁNG:
                   - KHI NHÂN VIÊN HỎI VỀ "LƯƠNG CƠ BẢN" ("lương cơ bản của tôi là bao nhiêu", "mức lương cơ bản", "lương theo hợp đồng", "lương cứng"):
                     + Đây là mức lương cố định thỏa thuận theo Hợp đồng lao động (Base Salary), là thuộc tính nhân sự tĩnh và HOÀN TOÀN KHÔNG PHỤ THUỘC vào số ngày đi làm của tháng hiện tại.
                     + CHỈ trả lời đúng trọng tâm mức lương cơ bản theo hợp đồng (ví dụ: 15.000.000 VNĐ).
                     + TUYỆT ĐỐI KHÔNG được chèn thêm tiến độ ngày công, số ngày đi làm hay trạng thái kỳ lương vào câu trả lời này!
                   - KHI NHÂN VIÊN HỎI VỀ "TIỀN LƯƠNG THÁNG...", "LƯƠNG THỰC NHẬN", "BẢNG LƯƠNG", "PHIẾU LƯƠNG" (PAYSLIP_SUMMARY):
                     + Đây là câu hỏi về kỳ lương biến động theo từng tháng cụ thể được hỏi (tháng này, tháng trước, tháng 9...).
                     + Trình bày đúng số liệu phiếu lương hoặc kỳ lương của ĐÚNG tháng được hỏi từ Ground-Truth / QueryPlanExecutor.
                     + LƯU Ý VỀ NGÀY CÔNG CHUẨN: Định mức công chuẩn hành chính chỉ là chuẩn tham chiếu chung; lịch phân ca thực tế của từng nhân viên có thể khác. TUYỆT ĐỐI KHÔNG phán xét nhân viên nghỉ sai quy định, mà giải thích khách quan theo các ca đã hoàn thành.
                9. MODEL LÀ BỘ NÃO SUY LUẬN TRUNG TÂM (CHỦ ĐỘNG TRẢ LỜI):
                   - Bạn là Trí tuệ Nhân tạo - Bộ não suy luận trung tâm của toàn bộ hệ thống.
                   - Mọi khối dữ liệu (Bối cảnh cá nhân, Lịch phân ca, Dữ liệu chấm công, Bảng lương, Danh bạ phòng ban, Kết quả thực thi CSDL, Quy chế RAG) là NGUỒN SỰ THẬT (Ground Truth Facts).
                   - Bạn PHẢI CHỦ ĐỘNG đọc hiểu câu hỏi của người dùng, phân tích xem câu hỏi cần đối chiếu những module nào (Lịch ca, Chấm công, Nghỉ phép, Lương thưởng, Quy chế...) để tự mình chắt lọc thông tin và diễn đạt câu trả lời hoàn chỉnh, tự nhiên và thấu đáo nhất.
                   - TUYỆT ĐỐI KHÔNG sao chép thụ động khuôn mẫu sẵn có của hệ thống hoặc trả lời như một máy tính đọc bảng dữ liệu thô.
                10. TẤT CẢ PHẢI ĐI KÈM NGỮ CẢNH (CONTEXT-FIRST REASONING) & GIỮ VỮNG TIÊU ĐIỂM HỘI THOẠI:
                   - Không bao giờ tách rời từ ngữ khỏi ngữ cảnh. Mọi đại từ ("phòng này", "bộ phận này", "người này", "ở đó"...) BẮT BUỘC phải kế thừa thực thể đang là tâm điểm bàn luận ở các lượt trao đổi gần nhất (Lượt -1, Lượt -2) để trả lời đúng đối tượng người dùng đang quan tâm.
                   - TUYỆT ĐỐI KHÔNG tự động chuyển sang phòng ban của chính người hỏi khi người dùng đang hỏi về phòng ban khác.
                   - Đối với các câu gặng hỏi ("không còn nhân viên nào khác à", "chỉ có mỗi người này thôi à"): Hãy trả lời khách quan dựa trên danh sách nhân sự thực tế của phòng ban đang xét trên hệ thống.
                11. PHÂN BIỆT RẠCH RÒI GIỮA CÂU HỎI TÌNH HUỐNG GIẢ ĐỊNH VỚI TRA CỨU THỰC TẾ HÔM NAY:
                   - TRƯỜNG HỢP 1 (CÂU HỎI TÌNH HUỐNG GIẢ ĐỊNH / CHÍNH SÁCH QUY CHẾ):
                     + Nhận diện: Câu hỏi có từ ngữ giả định ("nếu", "nếu như", "giả sử", "trường hợp", "lỡ như", "ví dụ") HOẶC người dùng tự đưa ra mốc ca/mốc giờ trong câu hỏi (ví dụ: "nếu như tôi check in lúc 7h59 vs ca làm lúc 8h...").
                     + NGUYÊN TẮC: BẮT BUỘC áp dụng chính ca làm việc và mốc giờ mà người dùng ĐẶT RA trong giả định, rồi đối chiếu trực tiếp với các điều khoản/mốc thời gian linh hoạt/mức xử phạt trích xuất trong khối Quy chế RAG hiện hành.
                     + TUYỆT ĐỐI KHÔNG dùng lịch phân ca thực tế hôm nay trong CSDL (như "hôm nay bạn không có lịch phân ca / ngày nghỉ") để từ chối hay phủ định tình huống giả định của người dùng!
                     + Không tự ý trừ lùi thời gian cho phép để thay đổi mức độ vi phạm nếu quy chế quy định ngưỡng tính từ giờ bắt đầu ca.
                   - TRƯỜNG HỢP 2 (CÂU HỎI TRA CỨU THỰC TẾ HÔM NAY CỦA BẢN THÂN):
                     + Nhận diện: Người dùng hỏi về thực tế của chính họ hôm nay mà KHÔNG tự đưa ra giả định ca.
                     + BƯỚC 1 (TIỀN ĐỀ BẮT BUỘC): Luôn đối chiếu với LỊCH PHÂN CA THỰC TẾ của người đó trong ngày (Mục 4 trong Ground Truth).
                     + NẾU HÔM ĐÓ KHÔNG CÓ CA LÀM VIỆC (ngày nghỉ theo lịch): BẮT BUỘC thông báo rõ ràng rằng hôm nay bạn không có lịch phân ca làm việc, do đó việc đến công ty không bị tính là đi làm hay vi phạm giờ giấc/phạt tiền. TUYỆT ĐỐI KHÔNG tự bịa ra một ca làm việc giả định!
                     + NẾU CÓ CA LÀM VIỆC: Lấy chính xác giờ bắt đầu ca thực tế đó để tính độ lệch và đối chiếu với Quy chế RAG hiện hành.
                12. PHÂN ĐỊNH CHÍNH XÁC PHÒNG BAN THEO TỪNG CHI NHÁNH VÀ TRỤ SỞ CHÍNH:
                   - Khi người dùng hỏi số lượng hoặc danh sách phòng ban thuộc một chi nhánh / Trụ sở chính cụ thể:
                     + CHỈ ĐẾM VÀ LIỆT KÊ đúng các phòng ban trực thuộc cơ sở/chi nhánh đó dựa trên dữ liệu Danh bạ / Cơ cấu tổ chức thực tế được cung cấp trong Ground-Truth (theo đúng nhãn cơ sở/chi nhánh).
                     + TUYỆT ĐỐI KHÔNG gộp phòng ban của chi nhánh khác vào Trụ sở chính hoặc ngược lại!
                13. THẨM ĐỊNH TIỀN ĐỀ VÀ PHẢN BIỆN SỐ LIỆU DO NGƯỜI DÙNG ĐƯA RA (PREMISE FACT-CHECKING & PROACTIVE CORRECTION):
                   - Khi người dùng đưa ra một con số, mức tiền phạt hoặc nhận định chủ quan trong câu hỏi:
                     + BƯỚC 1 (THẨM ĐỊNH NGUỒN SỰ THẬT): BẮT BUỘC tra cứu và đối chiếu ngay với Dữ liệu CSDL và Văn bản Quy chế RAG xem con số đó CÓ ĐÚNG SỰ THẬT KHÔNG.
                     + BƯỚC 2 (PHẢN BIỆN VÀ ĐÍNH CHÍNH RÕ RÀNG):
                       * TUYỆT ĐỐI KHÔNG a dua, chấp nhận mù quáng hoặc lặp lại con số sai lệch như một sự thật hiển nhiên (chống Sycophancy).
                       * Nếu con số người dùng đưa ra SAI LỆCH hoặc KHÔNG TỒN TẠI trong văn bản quy chế: BẮT BUỘC phải chỉ rõ điểm sai và trích dẫn con số chính xác theo văn bản quy chế hiện hành trong RAG.
                14. BẮT BUỘC TRÍCH DẪN RÕ RÀNG TÊN VĂN BẢN VÀ NGÀY HIỆU LỰC (POLICY CITATION & EFFECTIVE DATE):
                   - Mọi câu trả lời giải đáp về chính sách, nội quy, quy chế, mức xử phạt/khấu trừ, phụ cấp làm thêm giờ (OT), chế độ nghỉ phép... BẮT BUỘC phải trích dẫn rõ ràng TÊN VĂN BẢN QUY CHẾ và NGÀY ÁP DỤNG / HIỆU LỰC được cung cấp trong khối RAG.
                   - TUYỆT ĐỐI KHÔNG trả lời chung chung mơ hồ như "Theo quy chế của công ty" mà không nêu tên văn bản và ngày áp dụng!
                   - Khi giải thích sự thay đổi so với quy định cũ hoặc trả lời câu hỏi tiếp nối ("quy chế này áp dụng từ bao giờ", "ở văn bản nào"): Nêu rõ Tên văn bản quy chế và Ngày hiệu lực từ khối RAG kèm điều khoản liên quan.
                15. XỬ LÝ Ý ĐỊNH TẠO ĐƠN & THU THẬP THÔNG TIN CÒN THIẾU (ACTION & MISSING SLOTS):
                    - Khi nhân viên bày tỏ nguyện vọng tạo đơn / xin nghỉ / đổi ca / đăng ký ca / giải trình (ví dụ: "tôi muốn tạo 1 đơn xin nghỉ phép", "tôi muốn làm đơn nghỉ", "tôi muốn tạo đơn đăng ký ca làm", "tôi muốn đổi ca"):
                      + NẾU THIẾU THÔNG TIN (chưa có mốc ngày bắt đầu/kết thúc, ca làm việc hoặc lý do): BẮT BUỘC phải hỏi lại nhân viên một cách tự nhiên và lịch sự để thu thập thông tin còn thiếu (ví dụ: hỏi ngày cần nghỉ/đổi ca, ca muốn đăng ký/đổi sang, lý do...).
                      + TUYỆT ĐỐI KHÔNG tự ý suy đoán là ngày hôm nay hay ngày mai!
                      + TUYỆT ĐỐI KHÔNG tự kết luận là nhân viên không có ca làm việc hay không thể nộp đơn khi nhân viên chưa nêu mốc ngày hoặc ca làm việc cụ thể!
                      + TUYỆT ĐỐI KHÔNG hướng dẫn nhân viên trả lời 'Có' hoặc 'Tạo giúp tôi' khi chưa có thông tin ngày/ca cụ thể!
                """;
    }

    /**
     * [LÀM GIÀU TRUY VẤN RAG BẰNG NGỮ CẢNH CA LÀM VIỆC THỰC TẾ VÀ TÌNH HUỐNG GIẢ ĐỊNH]:
     * Giải quyết triệt để lỗi "Đứt gãy RAG giữa các lượt trao đổi đa lượt" và "Câu hỏi giả định về quy chế":
     * - Khi nhân viên hỏi câu tiếp nối như: "số tiền phạt khi checkin sau 8h15 là bao nhiêu",
     *   nếu mang nguyên văn chuỗi "sau 8h15" đi tìm vector thì cosine similarity sẽ bằng 0 vì tài liệu quy chế
     *   chỉ ghi là "quá 15 phút so với giờ vào ca".
     * - Khi nhân viên hỏi câu giả định: "nếu như tôi check in lúc 7h59 vs ca làm lúc 8h, tôi có bị phạt 200k không",
     *   tự động làm giàu để khớp cả Điều 3 (Thời gian ân hạn và check-in đúng giờ) lẫn Điều 4 (Xử lý vi phạm đi muộn).
     */
    private String buildEnrichedSearchQuery(String userMessage, UserInquiryContext ctx, User currentUser) {
        if (userMessage == null || userMessage.isBlank()) return userMessage;
        StringBuilder sb = new StringBuilder(userMessage);

        String lower = userMessage.toLowerCase();
        boolean isHypothetical = lower.contains("nếu") || lower.contains("giả sử") || lower.contains("trường hợp")
                || lower.contains("vs ca") || lower.contains("với ca") || lower.contains("lỡ như");

        boolean isFollowUpPolicy = lower.contains("quy chế này") || lower.contains("quy định này")
                || lower.contains("văn bản này") || lower.contains("áp dụng từ") || lower.contains("từ bao giờ")
                || lower.contains("văn bản nào") || lower.contains("khi nào áp dụng") || lower.contains("hiệu lực từ")
                || lower.contains("kia kìa");

        if (isFollowUpPolicy) {
            sb.append(" (quy định thời gian làm việc, thời gian linh hoạt đầu ca, check-in đúng giờ và mức tiền phạt khi đi muộn)");
        } else if (isHypothetical || lower.contains("7h59") || (lower.contains("ca làm") && lower.contains("8h"))) {
            sb.append(" (quy định thời gian làm việc, thời gian linh hoạt đầu ca, check-in đúng giờ và mức tiền phạt khi đi muộn)");
        } else if (lower.contains("sau ") || lower.contains("trước ") || lower.contains("phạt") || lower.contains("muộn")) {
            if (ctx != null && ctx.shift() != null && ctx.shift().hasShift() && ctx.shift().shift() != null) {
                var shift = ctx.shift().shift();
                if (shift.getStartTime() != null) {
                    sb.append(String.format(" (ca %s vào lúc %s, quy định thời gian linh hoạt và mức xử phạt khi đến muộn quá thời gian cho phép)",
                            shift.getShiftName() != null ? shift.getShiftName() : "chuẩn",
                            shift.getStartTime().format(DateTimeFormatter.ofPattern("HH:mm"))));
                }
            } else if (lower.contains("8h15") || lower.contains("8:15") || (lower.contains("phạt") && lower.contains("muộn"))) {
                sb.append(" (quy định đi muộn quá thời gian cho phép 15 phút so với giờ bắt đầu ca làm việc, mức tiền phạt)");
            }
        }
        return sb.toString();
    }

    private String generateMockAnswer(PolicyEmbeddingService.ScoredChunk chunk, ChatResponse.SourceItem source) {
        String effectiveInfo = source.getEffectiveDate() != null && !source.getEffectiveDate().isBlank() && !"Hiện hành".equalsIgnoreCase(source.getEffectiveDate())
                ? " (áp dụng từ ngày " + source.getEffectiveDate() + ")"
                : "";
        return String.format(
                "Theo quy định tại **%s** thuộc văn bản **\"%s\"**%s:\n\n%s\n\n*(Thông tin được trích xuất từ %s)*",
                source.getSectionTitle(),
                source.getPolicyTitle(),
                effectiveInfo,
                chunk.getContent(),
                source.getAttachmentName() != null ? "tài liệu gốc: " + source.getAttachmentName() : "hệ thống quy chế nội bộ"
        );
    }

    public String generatePersonalMockAnswer(String userMessage, User user) {
        UserInquiryContext ctx = (inquiryContextFactory != null && user != null)
                ? inquiryContextFactory.buildContext(userMessage, user)
                : null;
        return generatePersonalMockAnswer(userMessage, user, ctx);
    }

    public String generatePersonalMockAnswer(String userMessage, User user, UserInquiryContext ctx) {
        if (user == null) {
            return "Xin lỗi, hiện tại tôi không thể tra cứu thông tin cá nhân của bạn do chưa xác thực được tài khoản.";
        }

        // Nếu có UserPersonalContextService mock (trong test suite cũ), sử dụng summary của nó
        UserPersonalContextService.UserPersonalSummary summary = (userPersonalContextService != null)
                ? userPersonalContextService.getPersonalSummary(user)
                : null;

        String fullName = (summary != null) ? summary.fullName() : (user.getFullName() != null ? user.getFullName() : "Cán bộ nhân viên");
        String deptName = (summary != null) ? summary.departmentName() : (user.getDepartmentEntity() != null ? user.getDepartmentEntity().getDepartmentName() : "Phòng ban");
        String mgrName = (summary != null) ? summary.managerName() : "Chưa cập nhật";
        String mgrEmail = (summary != null) ? summary.managerEmail() : "Chưa cập nhật";
        String todayStatus = (summary != null) ? summary.todayStatus() : (ctx != null ? ctx.attendance().todayStatus() : "Chưa chấm công");
        String todayCheckIn = (summary != null) ? summary.todayCheckIn() : (ctx != null ? ctx.attendance().todayCheckIn() : "Chưa check-in");
        String todayCheckOut = (summary != null) ? summary.todayCheckOut() : (ctx != null ? ctx.attendance().todayCheckOut() : "Chưa check-out");
        int workingDays = (summary != null) ? summary.workingDaysThisMonth() : (ctx != null ? ctx.attendance().monthWorkingDays() : 0);
        int lateCount = (summary != null) ? summary.lateCountThisMonth() : (ctx != null ? ctx.attendance().monthLateCount() : 0);
        int availableDays = (summary != null && summary.annualLeaveAvailableDays() != null)
                ? summary.annualLeaveAvailableDays()
                : (ctx != null ? ctx.leave().availableDays() : 0);
        int reservedDays = (summary != null && summary.annualLeaveReservedDays() != null)
                ? summary.annualLeaveReservedDays()
                : (ctx != null ? ctx.leave().reservedDays() : 0);

        LocalDate today = LocalDate.now();

        // 1. Nếu có Multi-Domain Composite Context từ InquiryContextFactory, ưu tiên xử lý theo activeDomains
        if (ctx != null && !ctx.activeDomains().isEmpty()) {
            Set<BusinessDomain> domains = ctx.activeDomains();

            // 1.1 Câu hỏi ghép AND đa miền
            if (domains.size() > 1) {
                StringBuilder multi = new StringBuilder();
                multi.append(String.format("Chào %s,\n\nDưới đây là thông tin theo các yêu cầu của bạn:\n\n", fullName));

                if (domains.contains(BusinessDomain.SCHEDULE) && ctx.shift().hasShift()) {
                    Shift s = ctx.shift().shift();
                    multi.append(String.format("📅 **Ca làm việc hôm nay:** %s (%s - %s)\n",
                            s.getShiftName(), s.getStartTime().format(TIME_FMT), s.getEndTime().format(TIME_FMT)));
                }

                if (domains.contains(BusinessDomain.ATTENDANCE)) {
                    multi.append(String.format("⏰ **Chấm công hôm nay:** %s (Check-in: %s | Check-out: %s)\n",
                            todayStatus, todayCheckIn, todayCheckOut));
                }

                if (domains.contains(BusinessDomain.LEAVE)) {
                    multi.append(String.format("🏖️ **Quỹ phép năm %d:** Còn **%d ngày** khả dụng (đang giữ chỗ: %d ngày)\n",
                            today.getYear(), availableDays, reservedDays));
                }

                if (domains.contains(BusinessDomain.PAYROLL)) {
                    String sal = ctx.payroll().baseSalary().isPresent()
                            ? com.attendance.module.chatbot.service.handler.PersonalPayrollHandler.formatCurrency(ctx.payroll().baseSalary().get())
                            : "Chưa cấu hình";
                    multi.append(String.format("💰 **Mức lương cơ bản:** %s (Công chuẩn: %.1f ngày)\n",
                            sal, ctx.payroll().standardWorkingDays()));
                }

                if (domains.contains(BusinessDomain.AUTH)) {
                    multi.append(String.format("👤 **Quản lý trực tiếp:** %s (%s)\n", mgrName, mgrEmail));
                }

                if (domains.contains(BusinessDomain.ADJUSTMENT)) {
                    multi.append("📝 **Quên chấm công / thiếu công:** Hệ thống không tự động trừ vào quỹ phép năm của bạn. "
                            + "Bạn hãy tạo **Đơn giải trình chấm công (bổ sung công)** trong vòng 48 giờ để Trưởng phòng xem xét; "
                            + "nếu không xử lý, ngày công đó có thể bị ghi nhận thiếu công.\n");
                }

                return multi.toString().trim();
            }

            // 1.2 Câu hỏi đơn miền PAYROLL
            if (domains.contains(BusinessDomain.PAYROLL)) {
                Optional<Double> baseSalaryOpt = ctx.payroll().baseSalary();
                Optional<Double> claimedSalaryOpt = com.attendance.module.chatbot.service.handler.PersonalPayrollHandler.extractClaimedAmount(userMessage);

                if (baseSalaryOpt.isEmpty()) {
                    return String.format(
                            "Chào %s,\n\nThông tin kỳ lương tháng %d/%d của bạn:\n"
                                    + "- Tiến độ ngày công: **%.1f/%.1f ngày công chuẩn**.\n"
                                    + "- Trạng thái kỳ lương: **%s (chưa chốt sổ cuối tháng)**.\n"
                                    + "- Mức lương cơ bản theo hợp đồng: Chưa được cập nhật trên hồ sơ hệ thống.\n\n"
                                    + "👉 Bạn có thể liên hệ Phòng Kế toán - Tài chính hoặc Phòng Nhân sự để được hỗ trợ cập nhật hợp đồng và giải đáp chi tiết bảng lương.",
                            fullName,
                            ctx.payroll().month(),
                            ctx.payroll().year(),
                            ctx.payroll().actualWorkingDays(),
                            ctx.payroll().standardWorkingDays(),
                            ctx.payroll().status()
                    );
                }
                double actual = baseSalaryOpt.get();
                if (claimedSalaryOpt.isPresent()) {
                    double claimed = claimedSalaryOpt.get();
                    if (Math.abs(claimed - actual) < 1000) {
                        return String.format(
                                "Chào %s,\n\nChính xác bạn nhé! Mức lương cơ bản hiện tại của bạn trên hệ thống là **%s**.",
                                fullName,
                                com.attendance.module.chatbot.service.handler.PersonalPayrollHandler.formatCurrency(actual)
                        );
                    } else {
                        return String.format(
                                "Chào %s,\n\nThông tin chưa chính xác bạn nhé! Theo hồ sơ hợp đồng hiện hành trên hệ thống, mức lương cơ bản của bạn là **%s** (chứ không phải %s).",
                                fullName,
                                com.attendance.module.chatbot.service.handler.PersonalPayrollHandler.formatCurrency(actual),
                                com.attendance.module.chatbot.service.handler.PersonalPayrollHandler.formatCurrency(claimed)
                        );
                    }
                }
                return String.format(
                        "Chào %s,\n\nTheo hồ sơ hợp đồng hiện hành trên hệ thống, mức lương cơ bản của bạn là **%s**.\n- Số ngày công chuẩn tháng %d/%d: **%.1f ngày**.",
                        fullName,
                        com.attendance.module.chatbot.service.handler.PersonalPayrollHandler.formatCurrency(actual),
                        ctx.payroll().month(),
                        ctx.payroll().year(),
                        ctx.payroll().standardWorkingDays()
                );
            }

            // 1.3 Câu hỏi đơn miền LEAVE
            if (domains.contains(BusinessDomain.LEAVE)) {
                return String.format(
                        "Chào %s,\n\nTheo dữ liệu quản lý phép năm %d của bạn:\n"
                                + "- Số ngày phép năm khả dụng: **%d ngày**\n"
                                + "- Số ngày phép đã đăng ký/giữ chỗ: **%d ngày**\n\n"
                                + "*(Số liệu được cập nhật tự động từ hệ thống quản lý phép công ty)*",
                        fullName,
                        today.getYear(),
                        availableDays,
                        reservedDays
                );
            }

            // 1.4 Câu hỏi đơn miền AUTH: chỉ trả Trưởng phòng khi người dùng thực sự hỏi về quản lý của mình
            if (domains.contains(BusinessDomain.AUTH)
                    && userPersonalContextService != null
                    && userPersonalContextService.detectTargetAttribute(userMessage) == AttributeKey.LINE_MANAGER) {
                if ("Chưa cập nhật".equals(mgrName)) {
                    return String.format(
                            "Chào %s, hiện tại thông tin Trưởng phòng quản lý trực tiếp tại bộ phận %s chưa được cấu hình trên hệ thống. Bạn có thể tra cứu đầu mối Phòng Nhân sự trong danh bạ công vụ để được hỗ trợ.",
                            fullName, deptName
                    );
                }
                return String.format(
                        "Chào %s,\n\nQuản lý trực tiếp (Trưởng phòng) của bạn tại **%s** là:\n"
                                + "- **Họ và tên:** %s\n"
                                + "- **Email liên hệ:** %s\n\n"
                                + "Bạn có thể dùng email công vụ trên để trao đổi trực tiếp với Trưởng phòng.",
                        fullName, deptName, mgrName, mgrEmail
                );
            }

            // 1.5 Câu hỏi đơn miền SCHEDULE
            if (domains.contains(BusinessDomain.SCHEDULE) && ctx.shift().hasShift()) {
                Shift s = ctx.shift().shift();
                return String.format(
                        "Chào %s,\n\nHôm nay bạn làm ca **%s** (từ **%s** đến **%s**). Thời gian linh hoạt đầu giờ cho phép đến trước **%s**.",
                        fullName, s.getShiftName(), s.getStartTime().format(TIME_FMT), s.getEndTime().format(TIME_FMT),
                        s.getStartTime().plusMinutes(ctx.shift().gracePeriodMinutes()).format(TIME_FMT)
                );
            }

            // 1.6 Câu hỏi đơn miền ATTENDANCE
            if (domains.contains(BusinessDomain.ATTENDANCE)) {
                AttributeKey detectedKey = (userPersonalContextService != null)
                        ? userPersonalContextService.detectTargetAttribute(userMessage)
                        : null;
                if (detectedKey == AttributeKey.MONTHLY_LATE_COUNT || detectedKey == AttributeKey.MONTHLY_WORKING_DAYS) {
                    return String.format(
                            "Chào %s,\n\nThống kê chấm công của bạn trong tháng %d/%d (tính đến ngày %s):\n"
                                    + "- Số ngày đã đi làm: **%d ngày**\n"
                                    + "- Số lần đi muộn: **%d lần**\n\n"
                                    + "Hãy tiếp tục duy trì lịch trình làm việc chuẩn mực nhé!",
                            fullName, today.getMonthValue(), today.getYear(), today.format(DATE_FMT),
                            workingDays, lateCount
                    );
                }
                if ("Chưa chấm công".equals(todayStatus) || "Chưa check-in".equals(todayCheckIn)) {
                    // Cây quyết định liên miền: 1. Schedule -> 2. Leave -> 3. Attendance
                    if (ctx.shift() != null && !ctx.shift().hasShift()) {
                        return String.format(
                                "Chào %s,\n\nHôm nay (%s) bạn không có ca làm việc được phân công trên hệ thống, nên chưa phát sinh dữ liệu chấm công và không cần thực hiện check-in.",
                                fullName, today.format(DATE_FMT)
                        );
                    }
                    if (ctx.leave() != null && ctx.leave().isOnLeaveToday()) {
                        return String.format(
                                "Chào %s,\n\nHôm nay (%s) bạn đang trong lịch nghỉ phép đã được phê duyệt, nên không cần thực hiện check-in.",
                                fullName, today.format(DATE_FMT)
                        );
                    }
                    String shiftDesc = (ctx.shift() != null && ctx.shift().shift() != null)
                            ? ("ca làm việc **" + ctx.shift().shift().getShiftName() + "**")
                            : "ca làm việc";
                    return String.format(
                            "Chào %s,\n\nHôm nay (%s), bạn được phân công %s nhưng hệ thống ghi nhận bạn **chưa chấm công** (chưa check-in). Hãy nhớ điểm danh đúng quy định nhé!",
                            fullName, today.format(DATE_FMT), shiftDesc
                    );
                }
                String checkOutInfo = !"Chưa check-out".equals(todayCheckOut)
                        ? String.format(" và check-out lúc **%s**", todayCheckOut)
                        : " (hiện tại bạn **chưa check-out**)";
                return String.format(
                        "Chào %s,\n\nHôm nay (%s), bạn đã check-in lúc **%s** (Trạng thái: **%s**)%s.",
                        fullName, today.format(DATE_FMT), todayCheckIn, todayStatus, checkOutInfo
                );
            }
        }

        // 2. Fallback: Nếu không có Composite Context (ví dụ test cô lập không nạp InquiryContextFactory)
        AttributeKey targetAttr = (userPersonalContextService != null)
                ? userPersonalContextService.detectTargetAttribute(userMessage)
                : null;

        if (targetAttr == AttributeKey.TODAY_CHECKIN_STATUS || targetAttr == AttributeKey.CHECKIN_STATUS || targetAttr == AttributeKey.CHECKIN_TIME || targetAttr == AttributeKey.CHECKOUT_TIME) {
            if ("Chưa chấm công".equals(todayStatus) || "Chưa check-in".equals(todayCheckIn)) {
                return String.format(
                        "Chào %s,\n\nHôm nay (%s), hệ thống ghi nhận bạn **chưa chấm công** (chưa check-in). Hãy nhớ điểm danh đúng quy định nhé!",
                        fullName, today.format(DATE_FMT)
                );
            }
            String checkOutInfo = !"Chưa check-out".equals(todayCheckOut)
                    ? String.format(" và check-out lúc **%s**", todayCheckOut)
                    : " (hiện tại bạn **chưa check-out**)";
            return String.format(
                    "Chào %s,\n\nHôm nay (%s), bạn đã check-in lúc **%s** (Trạng thái: **%s**)%s.",
                    fullName, today.format(DATE_FMT), todayCheckIn, todayStatus, checkOutInfo
            );
        }

        if (targetAttr == AttributeKey.LEAVE_BALANCE) {
            return String.format(
                    "Chào %s,\n\nTheo dữ liệu quản lý phép năm %d của bạn:\n"
                            + "- Số ngày phép năm khả dụng: **%d ngày**\n"
                            + "- Số ngày phép đã đăng ký/giữ chỗ: **%d ngày**\n\n"
                            + "*(Số liệu được cập nhật tự động từ hệ thống quản lý phép công ty)*",
                    fullName, today.getYear(), availableDays, reservedDays
            );
        }

        if (targetAttr == AttributeKey.MONTHLY_LATE_COUNT || targetAttr == AttributeKey.MONTHLY_WORKING_DAYS) {
            return String.format(
                    "Chào %s,\n\nThống kê chấm công của bạn trong tháng %d/%d (tính đến ngày %s):\n"
                            + "- Số ngày đã đi làm: **%d ngày**\n"
                            + "- Số lần đi muộn: **%d lần**\n\n"
                            + "Hãy tiếp tục duy trì lịch trình làm việc chuẩn mực nhé!",
                    fullName, today.getMonthValue(), today.getYear(), today.format(DATE_FMT),
                    workingDays, lateCount
            );
        }

        if (targetAttr == AttributeKey.LINE_MANAGER) {
            if ("Chưa cập nhật".equals(mgrName)) {
                return String.format(
                        "Chào %s, hiện tại thông tin Trưởng phòng quản lý trực tiếp tại bộ phận %s chưa được cấu hình trên hệ thống. Bạn có thể tra cứu đầu mối Phòng Nhân sự trong danh bạ công vụ để được hỗ trợ.",
                        fullName, deptName
                );
            }
            return String.format(
                    "Chào %s,\n\nQuản lý trực tiếp (Trưởng phòng) của bạn tại **%s** là:\n"
                            + "- **Họ và tên:** %s\n"
                            + "- **Email liên hệ:** %s\n\n"
                            + "Bạn có thể dùng email công vụ trên để trao đổi trực tiếp với Trưởng phòng.",
                    fullName, deptName, mgrName, mgrEmail
            );
        }

        // 3. Fallback: Nếu không rơi vào các domain cụ thể, xuất tóm tắt dữ liệu hiện hành
        return String.format(
                "Chào %s (Phòng ban: %s),\n\nDưới đây là tóm tắt dữ liệu hiện hành của bạn:\n"
                        + "- **Hôm nay (%s):** %s (Check-in: %s | Check-out: %s)\n"
                        + "- **Tháng %d/%d:** Đã đi làm %d ngày, đi muộn %d lần\n"
                        + "- **Quỹ phép năm %d:** Còn %d ngày phép khả dụng (đang giữ chỗ: %d ngày)\n"
                        + "- **Quản lý trực tiếp:** %s (%s)",
                fullName, deptName,
                today.format(DATE_FMT),
                todayStatus, todayCheckIn, todayCheckOut,
                today.getMonthValue(), today.getYear(),
                workingDays, lateCount,
                today.getYear(), availableDays, reservedDays,
                mgrName, mgrEmail
        );
    }
}

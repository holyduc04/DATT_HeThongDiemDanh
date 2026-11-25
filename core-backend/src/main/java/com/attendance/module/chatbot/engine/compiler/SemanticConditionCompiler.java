package com.attendance.module.chatbot.engine.compiler;

import com.attendance.enums.AttendanceStatus;
import com.attendance.module.auth.model.Branch;
import com.attendance.module.auth.model.Department;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.BranchRepository;
import com.attendance.module.auth.repository.DepartmentRepository;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.chatbot.engine.ast.*;
import com.attendance.module.chatbot.engine.context.ConversationEntityMemory;
import com.attendance.module.chatbot.engine.grammar.GrammaticalFrame;
import com.attendance.module.chatbot.engine.grammar.GrammaticalQueryAnalyzer;
import com.attendance.module.chatbot.engine.logic.*;
import com.attendance.module.chatbot.engine.relation.*;
import com.attendance.module.chatbot.engine.schema.EntitySchemaRegistry;
import com.attendance.module.chatbot.engine.security.*;
import com.attendance.module.chatbot.engine.subject.*;
import com.attendance.module.chatbot.engine.temporal.*;
import com.attendance.module.chatbot.service.client.EmbeddingClient;
import com.attendance.module.chatbot.service.client.EmbeddingClientFactory;
import com.attendance.module.chatbot.service.client.ChatModelClient;
import com.attendance.module.chatbot.service.client.ChatModelClientFactory;
import com.attendance.module.chatbot.service.client.GeminiChatClient;
import com.attendance.module.chatbot.service.client.MockEmbeddingClient;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.text.Normalizer;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Slf4j
@Component
public class SemanticConditionCompiler {

    private final EmbeddingClient embeddingClient;
    private final ChatModelClient chatClient;
    private final StructuredQueryPlanDecoder planDecoder;
    private final UserRepository userRepository;
    private final DepartmentRepository departmentRepository;
    private final BranchRepository branchRepository;
    private ConversationEntityMemory conversationEntityMemory;
    @Autowired(required = false)
    private EntitySchemaRegistry entitySchemaRegistry;
    @Autowired(required = false)
    private GrammaticalQueryAnalyzer grammaticalQueryAnalyzer = new GrammaticalQueryAnalyzer();

    private static final Pattern DIACRITICS = Pattern.compile("\\p{InCombiningDiacriticalMarks}+");
    private static final Pattern DEPARTMENT_CUE_PATTERN = Pattern.compile(
            "(?iu)(?:\\s|^)(?:phòng|phong|bộ phận|bo phan|bộ phần|ban|đơn vị|don vi|bên|ben)(?=\\s|[?!.,;:]|$)"
    );
    private static final Pattern BRANCH_CUE_PATTERN = Pattern.compile(
            "(?iu)(?:\\s|^)(?:chi nhánh|chi nhanh|cơ sở|co so)(?=\\s|[?!.,;:]|$)"
    );
    private static final Pattern MONEY_MILLION_PATTERN = Pattern.compile("(?iu)(\\d+(?:[.,]\\d+)?)\\s*(?:triệu|trieu|tr|m|củ|cu)\\b");
    private static final Pattern MONEY_RAW_PATTERN = Pattern.compile("(?iu)(\\d{1,3}(?:[.,]\\d{3})+)\\s*(?:vnđ|vnd|đ|d)?\\b");
    private static final Pattern TIME_PATTERN = Pattern.compile("(?iu)\\b(\\d{1,2})(?:[h:](?:(\\d{1,2}))?)\\b");
    private static final Pattern LATE_COUNT_UNIT_PATTERN = Pattern.compile("(?iu)\\b(\\d+(?:[.,]\\d+)?)\\s*(?:lần|lan|buổi|buoi)\\b");
    private static final Pattern LEAVE_DAYS_UNIT_PATTERN = Pattern.compile("(?iu)\\b(\\d+(?:[.,]\\d+)?)\\s*(?:ngày|ngay|buổi|buoi|phép|phep)\\b");
    private static final Pattern DISTRACTOR_LOC_PATTERN = Pattern.compile("(?iu)\\b(?:tầng|tang|lầu|lau|khu|tòa|toa|nhà|nha|quận|quan|phường|phuong|đường|duong|ngõ|ngo|hẻm|hem|số|so)\\s*[a-zA-Z]*\\d+[a-zA-Z0-9-]*\\b");
    private static final Pattern BRANCH_DIRECTOR_CUE = Pattern.compile("(?iu)(?:^|\\W)(?:giám đốc chi nhánh|giam doc chi nhanh|người phụ trách chi nhánh|nguoi phu trach chi nhanh|lãnh đạo chi nhánh|lanh dao chi nhanh)(?=\\W|$)");
    private static final Pattern COMPANY_CEO_CUE = Pattern.compile("(?iu)(?:^|\\W)(?:tổng giám đốc|tong giam doc|ceo)(?=\\W|$)");
    private static final Pattern NUMBER_PATTERN = Pattern.compile("(?iu)\\b(\\d+(?:[.,]\\d+)?)\\s*(?:lần|ngày|người|h|tiếng)?\\b");

    // Contextual Pronoun Patterns — Quy tắc ngữ pháp chỉ từ tiếng Việt tổng quát: [Danh từ thực thể] + [này|đó|ấy|kia|trên|vừa nêu|vừa nhắc] (có dấu & không dấu)
    // Giữ capturing group 1 (...) cho cụm đại từ để tương thích với các lệnh matcher.group(1).
    private static final Pattern CONTEXT_DEPT_PATTERN = Pattern.compile(
            "(?iu)(?:\\s|^)((?:phòng(?:\\s+ban)?|bộ\\s+phận|đơn\\s+vị|ban|phong(?:\\s+ban)?|bo\\s+phan|don\\s+vi)\\s+(?:này|đó|ấy|kia|trên|vừa\\s+nêu|vừa\\s+nhắc|nay|do|ay|tren|vua\\s+neu|vua\\s+nhac))(?=\\s|[?!.,;:]|$)"
    );
    private static final Pattern DEPARTMENT_POSSESSIVE_PATTERN = Pattern.compile(
            "(?iu)(?:\\s|^)(?:phòng|bộ phận|ban|đơn vị)\\s*(?:của\\s*)?(?:tôi|mình|em|anh|chị|chúng tôi|chúng mình|ca nhan|cá nhân)(?=\\s|[?!.,;:]|$)"
    );
    private static final Pattern CONTEXT_BRANCH_PATTERN = Pattern.compile(
            "(?iu)(?:\\s|^)((?:chi\\s+nhánh|cơ\\s+sở|trụ\\s+sở|chi\\s+nhanh|co\\s+so|tru\\s+so)\\s+(?:này|đó|ấy|kia|trên|vừa\\s+nêu|vừa\\s+nhắc|nay|do|ay|tren|vua\\s+neu|vua\\s+nhac)|bên trong nó|trong đó|bên trong đó|ở đó|tại đó|của nó|thuộc đó|trong này|bên trong này|ở đây|tại đây|ben trong no|trong do|ben trong do|o do|tai do|cua no|thuoc do|trong nay|ben trong nay|o day|tai day)(?=\\s|[?!.,;:]|$)"
    );
    private static final Pattern CONTEXT_USER_PATTERN = Pattern.compile(
            "(?iu)(?:\\s|^)((?:những\\s+|các\\s+|nhung\\s+|cac\\s+)?(?:người|anh(?:\\s*/\\s*chị)?|chị(?:\\s*/\\s*anh)?|ông|bà|bạn|vị|sếp|nhân\\s+viên|nhân\\s+sự|trưởng\\s+phòng|quản\\s+lý|giám\\s+đốc|đồng\\s+nghiệp|nguoi|anh(?:\\s*/\\s*chi)?|chi(?:\\s*/\\s*anh)?|ong|ba|ban|vi|sep|nhan\\s+vien|nhan\\s+su|truong\\s+phong|quan\\s+ly|giam\\s+doc|dong\\s+nghiep)\\s+(?:này|đó|ấy|kia|trên|vừa\\s+nêu|vừa\\s+nhắc|nay|do|ay|tren|vua\\s+neu|vua\\s+nhac)|họ)(?=\\s|[?!.,;:]|$)"
    );
    private static final Pattern CARDINALITY_ANAPHORA_PATTERN = Pattern.compile(
            "(?iu)(?:^|\\s)(?:(?:cả\\s+hai|hai|2)\\s+(?:người|bạn|nhân\\s+viên|nhân\\s+sự)|(\\d+)\\s+(?:người|bạn|nhân\\s+viên|nhân\\s+sự))\\s+(?:này|đó|ấy)(?=\\s|[?!.,;:]|$)"
    );
    private static final Pattern EXPLICIT_CHECKIN = Pattern.compile("(?iu)(?:^|\\W)check[\\s_-]*in(?=\\W|$)");
    private static final Pattern EXPLICIT_CHECKOUT = Pattern.compile("(?iu)(?:^|\\W)check[\\s_-]*out(?=\\W|$)");

    // Elliptical Follow-up Pattern
    private static final Pattern ELLIPTICAL_PATTERN = Pattern.compile(
            "(?iu)(?:^\\s*(?:thế còn|vậy còn|còn|the con|vay con|con)(?:\\s+|$).*|.*(?:\\s+|^)(?:thì sao|thế nào|ra sao|thi sao|the nao|ra sao|đâu|ở đâu|o dau|dau|chỗ nào|cho nao|mấy|bao nhiêu)\\s*[?!.]*$)"
    );
    private static final Pattern SHORT_ENTITY_INQUIRY_PATTERN = Pattern.compile(
            "(?iu)^\\s*(?:phòng|phòng ban|bộ phận|ban|chi nhánh|trụ sở|địa chỉ|chức danh|quy chế|ca làm việc|phong|phong ban|bo phan|chi nhanh|tru so|dia chi|chuc danh|quy che|ca lam viec)\\s*[?!.]*$"
    );

    // Extremum Ranking Patterns (MAX / MIN / TOP_N)
    private static final Pattern MAX_CUE_PATTERN = Pattern.compile(
            "(?iu)(?:\\s|^)(?:nhiều(?:\\s+\\S+){0,2}\\s+nhất|cao(?:\\s+\\S+){0,2}\\s+nhất|lớn(?:\\s+\\S+){0,2}\\s+nhất|muộn\\s+nhất|trễ\\s+nhất|dài\\s+nhất|lâu\\s+nhất|nhieu(?:\\s+\\S+){0,2}\\s+nhat|cao(?:\\s+\\S+){0,2}\\s+nhat|lon(?:\\s+\\S+){0,2}\\s+nhat|muon\\s+nhat|tre\\s+nhat|dai\\s+nhat|lau\\s+nhat)(?=\\s|[?!.,;:]|$)"
    );
    private static final Pattern MIN_CUE_PATTERN = Pattern.compile(
            "(?iu)(?:\\s|^)(?:(?:ít(?:\\s+\\S+){0,2}\\s+nhất|it(?:\\s+\\S+){0,2}\\s+nhat)(?!\\s*\\d)|thấp(?:\\s+\\S+){0,2}\\s+nhất|nhỏ(?:\\s+\\S+){0,2}\\s+nhất|sớm\\s+nhất|ngắn\\s+nhất|thap(?:\\s+\\S+){0,2}\\s+nhat|nho(?:\\s+\\S+){0,2}\\s+nhat|som\\s+nhat|ngan\\s+nhat)(?=\\s|[?!.,;:]|$)"
    );
    private static final Pattern TOP_N_PATTERN_1 = Pattern.compile("(?iu)(?:\\s|^)top\\s*(\\d+)\\b");
    private static final Pattern TOP_N_PATTERN_2 = Pattern.compile("(?iu)(?:\\s|^)(\\d+)\\s*(?:người|nguoi|nhân viên|nhan vien|nhân sự|nhan su|cán bộ|can bo|thành viên|thanh vien)\\b.*(?:nhất|nhat)(?=\\s|[?!.,;:]|$)");

    private static final Pattern ALL_PATTERN = Pattern.compile(
            "(?iu)(?:\\s|^)(?:tất\\s+cả|toàn\\s+bộ|toàn\\s+thể|mọi\\s+người|mọi\\s+nhân\\s+viên|tat\\s+ca|toan\\s+bo|moi\\s+nguoi|moi\\s+nhan\\s+vien)\\b"
    );
    private static final Pattern ANY_PATTERN = Pattern.compile(
            "(?iu)(?:\\s|^)(?:có\\s+ai|co\\s+ai|có\\s+người\\s+nào|co\\s+nguoi\\s+nao|có\\s+nhân\\s+viên\\s+nào|co\\s+nhan\\s+vien\\s+nao)\\b"
    );
    private static final Pattern COUNT_PATTERN = Pattern.compile(
            "(?iu)(?:\\s|^)(?:(?:có\\s+)?bao\\s+nhiêu\\s+(?:người|nhân\\s+viên|nhân\\s+sự|cán\\s+bộ|thành\\s+viên|bạn|đồng\\s+nghiệp)|mấy\\s+người|mấy\\s+nhân\\s+viên|đếm\\s+(?:số|nhân\\s+viên|người)|tổng\\s+số\\s+(?:người|nhân\\s+viên|nhân\\s+sự)|(?:co\\s+)?bao\\s+nhieu\\s+(?:nguoi|nhan\\s+vien|nhan\\s+su|can\\s+bo|thanh\\s+vien|ban|dong\\s+nghiep)|may\\s+nguoi|dem\\s+(?:so|nhan\\s+vien|nguoi)|tong\\s+so\\s+(?:nguoi|nhan\\s+vien|nhan\\s+su))\\b"
    );

    // Semantic Vector Anchors
    private static final String ANCHOR_SELF = "tôi bản thân của tôi của mình chính tôi thông tin cá nhân của em";
    private static final String ANCHOR_SCOPE = "nhân viên cấp dưới của tôi bộ phận do tôi quản lý danh sách phòng ban của tôi";
    private static final String ANCHOR_ALL = "toàn bộ nhân viên tất cả mọi người toàn công ty trong toàn hệ thống";

    // Relation Anchors
    private static final String ANCHOR_REL_MANAGER = "quản lý trực tiếp sếp trưởng phòng người phê duyệt lãnh đạo line manager";
    private static final String ANCHOR_REL_SUBORDINATES = "cấp dưới nhân viên dưới quyền trực thuộc đệ tử";
    private static final String ANCHOR_REL_COLLEAGUES = "đồng nghiệp cùng phòng ban làm việc chung bộ phận";
    private static final String ANCHOR_REL_DEPARTMENT = "phòng ban bộ phận cơ quan thuộc phòng";
    private static final String ANCHOR_REL_BRANCH = "chi nhánh cơ sở làm việc địa điểm";
    private static final String ANCHOR_REL_DEPT_IN = "các phòng ban thuộc chi nhánh các đơn vị cơ sở";
    private static final String ANCHOR_REL_MEMBERS = "nhân viên thành viên quân số người cán bộ";

    // QueryOp Anchors
    private static final String ANCHOR_OP_COUNT = "bao nhiêu người mấy người tổng số lượng đếm số nhân viên";
    private static final String ANCHOR_OP_LIST = "danh sách liệt kê những ai ai đã gồm những người nào";
    private static final String ANCHOR_OP_VERIFY = "có đúng là xác minh kiểm tra có phải như vậy không đúng không phải không";

    // Condition Domain Anchors
    private static final String ANCHOR_COND_LATE = "đi muộn đi trễ vi phạm thời gian vào ca trễ giờ muộn lần";
    private static final String ANCHOR_COND_NOT_CHECKED_IN = "chưa chấm công chưa điểm danh chưa quét mặt chưa tới";
    private static final String ANCHOR_COND_ON_TIME = "đúng giờ điểm danh chuẩn giờ";
    private static final String ANCHOR_COND_SCHEDULE = "ca làm việc ca sáng ca chiều ca hành chính ca tối ca kíp";
    private static final String ANCHOR_COND_LEAVE_DAYS = "số ngày phép còn lại quỹ phép khả dụng ngày phép năm còn phép hết phép còn ngày phép";
    private static final String ANCHOR_COND_LEAVE_REQ = "nghỉ phép xin nghỉ việc nghỉ không lương nghỉ chế độ đơn nghỉ phép đăng ký vắng mặt";
    private static final String ANCHOR_COND_SALARY = "mức lương cơ bản tiền lương lương triệu thu nhập thực nhận triệu vnđ";
    private static final String ANCHOR_COND_ADJUSTMENT = "đơn giải trình chấm công bổ sung công quên check-in giải trình";

    private volatile Map<AttributeKey, float[]> attributeVectors;
    private volatile Map<AttributeKey, float[]> attributeVectorsNoAccent;
    private volatile float[] vecSelf;
    private volatile float[] vecScope;
    private volatile float[] vecAll;

    private volatile float[] vecRelManager;
    private volatile float[] vecRelSubordinates;
    private volatile float[] vecRelColleagues;
    private volatile float[] vecRelDepartment;
    private volatile float[] vecRelBranch;
    private volatile float[] vecRelDeptIn;
    private volatile float[] vecRelMembers;

    private volatile float[] vecRelManagerNoAccent;
    private volatile float[] vecRelSubordinatesNoAccent;
    private volatile float[] vecRelColleaguesNoAccent;
    private volatile float[] vecRelDepartmentNoAccent;
    private volatile float[] vecRelBranchNoAccent;
    private volatile float[] vecRelDeptInNoAccent;
    private volatile float[] vecRelMembersNoAccent;

    private volatile float[] vecOpCount;
    private volatile float[] vecOpList;
    private volatile float[] vecOpVerify;

    private volatile float[] vecCondLate;
    private volatile float[] vecCondNotCheckedIn;
    private volatile float[] vecCondOnTime;
    private volatile float[] vecCondSchedule;
    private volatile float[] vecCondLeaveDays;
    private volatile float[] vecCondLeaveReq;
    private volatile float[] vecCondSalary;
    private volatile float[] vecCondAdjustment;

    public SemanticConditionCompiler(
            EmbeddingClientFactory embeddingClientFactory,
            GeminiChatClient geminiChatClient,
            ObjectMapper objectMapper,
            UserRepository userRepository,
            DepartmentRepository departmentRepository,
            BranchRepository branchRepository) {
        this(embeddingClientFactory, geminiChatClient, objectMapper, userRepository, departmentRepository, branchRepository, new ConversationEntityMemory());
    }

    public SemanticConditionCompiler(
            @Autowired(required = false) EmbeddingClientFactory embeddingClientFactory,
            @Autowired(required = false) GeminiChatClient geminiChatClient,
            ObjectMapper objectMapper,
            UserRepository userRepository,
            DepartmentRepository departmentRepository,
            BranchRepository branchRepository,
            @Autowired(required = false) ConversationEntityMemory conversationEntityMemory) {
        this(embeddingClientFactory, (ChatModelClient) geminiChatClient, objectMapper, userRepository,
                departmentRepository, branchRepository, conversationEntityMemory,
                new StructuredQueryPlanDecoder(objectMapper != null ? objectMapper : new ObjectMapper()));
    }

    @Autowired
    public SemanticConditionCompiler(
            @Autowired(required = false) EmbeddingClientFactory embeddingClientFactory,
            ChatModelClientFactory chatModelClientFactory,
            ObjectMapper objectMapper,
            UserRepository userRepository,
            DepartmentRepository departmentRepository,
            BranchRepository branchRepository,
            @Autowired(required = false) ConversationEntityMemory conversationEntityMemory,
            StructuredQueryPlanDecoder planDecoder) {
        this(embeddingClientFactory, chatModelClientFactory.getClient(), objectMapper, userRepository,
                departmentRepository, branchRepository, conversationEntityMemory, planDecoder);
    }

    private SemanticConditionCompiler(
            EmbeddingClientFactory embeddingClientFactory,
            ChatModelClient chatClient,
            ObjectMapper objectMapper,
            UserRepository userRepository,
            DepartmentRepository departmentRepository,
            BranchRepository branchRepository,
            ConversationEntityMemory conversationEntityMemory,
            StructuredQueryPlanDecoder planDecoder) {
        this.embeddingClient = (embeddingClientFactory != null) ? embeddingClientFactory.getClient() : new MockEmbeddingClient();
        this.chatClient = chatClient;
        this.planDecoder = planDecoder;
        this.userRepository = userRepository;
        this.departmentRepository = departmentRepository;
        this.branchRepository = branchRepository;
        this.conversationEntityMemory = conversationEntityMemory != null ? conversationEntityMemory : new ConversationEntityMemory();
    }

    public ConversationEntityMemory getConversationEntityMemory() {
        return conversationEntityMemory;
    }

    public void setConversationEntityMemory(ConversationEntityMemory conversationEntityMemory) {
        if (conversationEntityMemory != null) {
            this.conversationEntityMemory = conversationEntityMemory;
        }
    }

    public void setEntitySchemaRegistry(EntitySchemaRegistry entitySchemaRegistry) {
        this.entitySchemaRegistry = entitySchemaRegistry;
    }

    public void setGrammaticalQueryAnalyzer(GrammaticalQueryAnalyzer grammaticalQueryAnalyzer) {
        if (grammaticalQueryAnalyzer != null) {
            this.grammaticalQueryAnalyzer = grammaticalQueryAnalyzer;
        }
    }

    @Autowired(required = false)
    private com.attendance.module.chatbot.service.ChatbotExemplarService chatbotExemplarService;

    public void setChatbotExemplarService(com.attendance.module.chatbot.service.ChatbotExemplarService chatbotExemplarService) {
        this.chatbotExemplarService = chatbotExemplarService;
    }

    public StructuredQueryPlan compile(String rawQuery, User currentUser) {
        if (rawQuery == null || rawQuery.isBlank()) {
            StructuredQueryPlan emptyPlan = new StructuredQueryPlan(
                    "",
                    new SubjectPipeline(new SeedSpec(SeedType.SELF, null), List.of()),
                    null,
                    List.of(new ProjectionClause(AttributeKey.USER_FULL_NAME, QueryOp.ASK, null, null))
            );
            logParsedPlan("EMPTY", rawQuery, emptyPlan);
            return emptyPlan;
        }

        // Tầng 1: Model được cấu hình chỉ phân tích cú pháp; plan phải qua validator chung.
        if (chatClient != null && chatClient.isAvailable()) {
            StructuredQueryPlan modelPlan = tryCompileWithModel(rawQuery, currentUser);
            if (modelPlan != null) {
                if (modelPlan.isCannotParse()) {
                    log.info("CHATBOT_PARSE: Model từ chối cấu trúc CSDL cho câu hội thoại/đính chính: '{}'. Nhường quyền xử lý hoàn toàn cho Bộ não LLM.", rawQuery);
                    return null;
                }
                Integer detectedCardinality = extractTargetCardinality(rawQuery);
                QuantifierType detected = detectQuantifier(rawQuery);
                QuantifierType finalQuantifier = modelPlan.quantifier() != QuantifierType.INDIVIDUAL_LIST
                        ? modelPlan.quantifier() : detected;
                Integer finalCardinality = modelPlan.targetCardinality() != null
                        ? modelPlan.targetCardinality() : detectedCardinality;

                TimeWindow expectedWindow = extractTimeWindow(rawQuery);
                boolean hasExplicitTime = !expectedWindow.isToday()
                        || rawQuery.matches("(?iu).*(?:\\s|^)(?:hôm nay|hom nay|sáng nay|chiều nay|tối nay)(?:\\s|[?!.,;:]|$).*");
                List<ProjectionClause> alignedProjections = modelPlan.projections();
                if (hasExplicitTime && modelPlan.projections() != null) {
                    alignedProjections = new ArrayList<>();
                    for (ProjectionClause p : modelPlan.projections()) {
                        alignedProjections.add(new ProjectionClause(p.attribute(), p.queryOp(), p.claimedValue(), expectedWindow, p.topLimit()));
                    }
                }

                if (alignedProjections != modelPlan.projections()
                        || finalQuantifier != modelPlan.quantifier()
                        || !Objects.equals(finalCardinality, modelPlan.targetCardinality())) {
                    modelPlan = new StructuredQueryPlan(
                            modelPlan.rawQuery(),
                            modelPlan.subjectPipeline(),
                            modelPlan.conditionTree(),
                            alignedProjections,
                            finalQuantifier,
                            finalCardinality
                    );
                }
                logParsedPlan("MODEL:" + chatClient.getProviderName(), rawQuery, modelPlan);
                recordSolutionEnrichment(rawQuery, modelPlan, "MODEL_COMPILED");
                return modelPlan;
            }
        }

        // Tầng 2: Semantic Vector Parser
        StructuredQueryPlan vectorPlan = compileWithVectorNlu(rawQuery, currentUser);
        logParsedPlan("VECTOR_FALLBACK", rawQuery, vectorPlan);
        recordSolutionEnrichment(rawQuery, vectorPlan, "VECTOR_COMPILED");
        return vectorPlan;
    }

    /**
     * Biên dịch hoàn toàn nội bộ trong hệ thống (Deterministic / Vector NLU, KHÔNG gọi LLM).
     * [TEACHER_STUDENT_LEARNING] Ưu tiên tái sử dụng giải pháp đã được Online Model dạy & xác minh (is_verified=true, sim >= 0.88)
     * trong {@code chatbot_exemplars} trước khi rơi về bộ phân tích regex/vector mặc định.
     */
    public StructuredQueryPlan compileDeterministic(String rawQuery, User currentUser) {
        if (rawQuery == null || rawQuery.isBlank()) {
            return new StructuredQueryPlan(
                    "",
                    new SubjectPipeline(new SeedSpec(SeedType.SELF, null), List.of()),
                    null,
                    List.of(new ProjectionClause(AttributeKey.USER_FULL_NAME, QueryOp.ASK, null, null))
            );
        }
        StructuredQueryPlan learnedPlan = tryRecallVerifiedExemplarPlan(rawQuery);
        if (learnedPlan != null) {
            logParsedPlan("LEARNED_EXEMPLAR", rawQuery, learnedPlan);
            return learnedPlan;
        }
        StructuredQueryPlan vectorPlan = compileWithVectorNlu(rawQuery, currentUser);
        logParsedPlan("DETERMINISTIC_FAST", rawQuery, vectorPlan);
        return vectorPlan;
    }

    private StructuredQueryPlan tryRecallVerifiedExemplarPlan(String rawQuery) {
        if (chatbotExemplarService == null || planDecoder == null) {
            return null;
        }
        try {
            var matches = chatbotExemplarService.findSimilarExemplars(rawQuery, 1, 0.88);
            if (matches == null || matches.isEmpty()) {
                return null;
            }
            var ex = matches.get(0).exemplar();
            if (ex == null || !Boolean.TRUE.equals(ex.getIsVerified())) {
                return null;
            }
            String planJson = ex.getQueryPlanJson();
            if (planJson != null && !planJson.isBlank() && !"{}".equals(planJson.trim())) {
                StructuredQueryPlan decoded = planDecoder.decode(planJson, rawQuery);
                if (decoded != null && !decoded.isCannotParse()
                        && decoded.subjectPipeline() != null
                        && decoded.subjectPipeline().seed() != null
                        && decoded.subjectPipeline().seed().origin() != SeedOrigin.EXPLICIT_NAME) {
                    TimeWindow expectedWindow = extractTimeWindow(rawQuery);
                    boolean hasExplicitTime = !expectedWindow.isToday()
                            || rawQuery.matches("(?iu).*(?:\\s|^)(?:hôm nay|hom nay|sáng nay|chiều nay|tối nay)(?:\\s|[?!.,;:]|$).*");
                    boolean exemplarHasFixedDate = decoded.projections() != null && decoded.projections().stream()
                            .anyMatch(p -> p != null && p.timeWindow() != null && !p.timeWindow().isToday());
                    if (exemplarHasFixedDate && !hasExplicitTime) {
                        return null;
                    }
                    if (hasExplicitTime && decoded.projections() != null) {
                        List<ProjectionClause> alignedProjections = new ArrayList<>(decoded.projections().size());
                        for (ProjectionClause p : decoded.projections()) {
                            alignedProjections.add(new ProjectionClause(
                                    p.attribute(), p.queryOp(), p.claimedValue(), expectedWindow, p.topLimit()));
                        }
                        return new StructuredQueryPlan(
                                decoded.rawQuery(),
                                decoded.subjectPipeline(),
                                decoded.conditionTree(),
                                alignedProjections,
                                decoded.quantifier(),
                                decoded.targetCardinality()
                        );
                    }
                    return decoded;
                }
            }
        } catch (Exception e) {
            log.debug("[TEACHER_STUDENT_LEARNING] Bỏ qua recall exemplar: {}", e.getMessage());
        }
        return null;
    }

    private void logParsedPlan(String source, String rawQuery, StructuredQueryPlan plan) {
        SubjectPipeline pipeline = plan.subjectPipeline();
        log.info("CHATBOT_PARSE source={} query={} quantifier={} targetCardinality={} seed={} steps={} conditions={} projections={}",
                source, oneLine(rawQuery), plan.quantifier(), plan.targetCardinality(),
                pipeline != null ? pipeline.seed() : null,
                pipeline != null ? pipeline.steps() : null, plan.conditionTree(), plan.projections());
    }

    private String oneLine(String text) {
        if (text == null) return null;
        String cleaned = text.replaceAll("[\\r\\n\\t]+", " ");
        return cleaned.length() <= 500 ? cleaned : cleaned.substring(0, 500) + "…";
    }

    private void recordSolutionEnrichment(String rawQuery, StructuredQueryPlan plan, String intentLabel) {
        if (chatbotExemplarService != null && plan != null && rawQuery != null && !rawQuery.isBlank()) {
            try {
                String planJson = planDecoder.encode(plan);
                if (planJson != null) {
                    String domain = detectDomain(plan);
                    chatbotExemplarService.recordOrEnrichSolution(rawQuery, planJson, domain, intentLabel);
                }
            } catch (Exception ignored) {
            }
        }
    }

    private String detectDomain(StructuredQueryPlan plan) {
        if (plan == null) return "GENERAL";
        if (plan.projections() != null && !plan.projections().isEmpty()) {
            for (var p : plan.projections()) {
                if (p.attribute() != null && p.attribute().domain() != null) {
                    return p.attribute().domain().name();
                }
            }
        }
        return "GENERAL";
    }

    private StructuredQueryPlan tryCompileWithModel(String rawQuery, User currentUser) {
        try {
            com.attendance.module.chatbot.engine.context.ConversationEntityMemory.TurnSnapshot focus = null;
            List<com.attendance.module.chatbot.dto.ChatTurnItem> recentTurns = Collections.emptyList();
            if (conversationEntityMemory != null && currentUser != null && currentUser.getId() != null) {
                var snapOpt = conversationEntityMemory.getSnapshot(currentUser.getId());
                focus = snapOpt.orElse(null);
                recentTurns = conversationEntityMemory.getRecentTurns(currentUser.getId());
            }
            String dynamicExemplarsBlock = "";
            if (chatbotExemplarService != null) {
                var similar = chatbotExemplarService.findSimilarExemplars(rawQuery, 2, 0.55);
                dynamicExemplarsBlock = chatbotExemplarService.formatExemplarsForPrompt(similar);
            }
            String instruction = planDecoder.instruction(focus, recentTurns, dynamicExemplarsBlock);
            String response = chatClient.generateResponse(instruction, rawQuery);
            log.info("GEMINI_RAW_RESPONSE query='{}' response='{}'", rawQuery, response);
            if (planDecoder.isExplicitlyCannotParse(response)) {
                log.info("CHATBOT_PARSE: Model explicitly signaled cannotParse for query='{}'", rawQuery);
                return StructuredQueryPlan.CANNOT_PARSE;
            }
            StructuredQueryPlan plan = planDecoder.decode(response, rawQuery);
            plan = correctContextualProjections(rawQuery, plan);
            if (plan != null && (!isConsistentWithNamedEntities(rawQuery, plan)
                    || !isConsistentWithRequestedRoles(rawQuery, plan)
                    || !isConsistentWithContextAndAttendance(rawQuery, plan, focus))) {
                log.info("CHATBOT_PARSE_REJECTED provider={} reason=QUERY_PLAN_MISMATCH seed={} steps={} conditions={} projections={}",
                        chatClient.getProviderName(), plan.subjectPipeline().seed(), plan.subjectPipeline().steps(),
                        plan.conditionTree(), plan.projections());
                return null;
            }
            if (plan == null) {
                log.info("CHATBOT_PARSE_REJECTED provider={} reason=INVALID_MODEL_PLAN", chatClient.getProviderName());
            }
            return plan;
        } catch (Exception e) {
            log.warn("CHATBOT_PARSE_REJECTED provider={} reason=MODEL_ERROR errorType={}",
                    chatClient.getProviderName(), e.getClass().getSimpleName());
            return null;
        }
    }

    private StructuredQueryPlan correctContextualProjections(String rawQuery, StructuredQueryPlan plan) {
        if (rawQuery == null || plan == null || plan.projections() == null || plan.projections().isEmpty()) {
            return plan;
        }
        String lower = rawQuery.toLowerCase();
        boolean mentionsOffOrShift = lower.contains("nghỉ") || lower.contains("nghi") || lower.contains("đi làm") || lower.contains("di lam") || lower.contains("ca làm") || lower.contains("ca lam");
        boolean mentionsFormOrApproval = lower.contains("đơn") || lower.contains("don") || lower.contains("duyệt") || lower.contains("duyet") || lower.contains("nộp") || lower.contains("nop") || lower.contains("phiếu") || lower.contains("phieu");

        // Nếu nói về nghỉ / không có lịch mà không phải là nộp đơn xin nghỉ, mà model lại gán LEAVE_REQUESTS:
        // Chuyển sang ASSIGNED_SHIFT vì người dùng đang hỏi/xác nhận lịch phân ca
        boolean hasLeaveRequestProjection = plan.projections().stream().anyMatch(p -> p.attribute() == AttributeKey.LEAVE_REQUESTS);
        if (hasLeaveRequestProjection && mentionsOffOrShift && !mentionsFormOrApproval) {
            List<ProjectionClause> fixed = plan.projections().stream()
                    .map(p -> p.attribute() == AttributeKey.LEAVE_REQUESTS
                            ? new ProjectionClause(AttributeKey.ASSIGNED_SHIFT, QueryOp.ASK, p.claimedValue(), p.timeWindow(), p.topLimit())
                            : p)
                    .toList();
            return new StructuredQueryPlan(plan.rawQuery(), plan.subjectPipeline(), plan.conditionTree(), fixed, plan.quantifier(), plan.targetCardinality());
        }

        // Nếu hỏi phòng ban theo nhiệm vụ (ví dụ "phòng làm nhiệm vụ tính lương", "bộ phận phụ trách tuyển dụng")
        // mà model lại gán seedType sai (như ALL_TENANT) hoặc nhầm sang BASE_SALARY:
        boolean asksDeptTask = lower.contains("phòng") || lower.contains("phong") || lower.contains("bộ phận") || lower.contains("bo phan");
        boolean hasTaskCue = lower.contains("nhiệm vụ") || lower.contains("nhiem vu") || lower.contains("phụ trách") || lower.contains("phu trach") || lower.contains("chức năng") || lower.contains("chuc nang") || lower.contains("làm về") || lower.contains("lam ve");
        if (asksDeptTask && hasTaskCue) {
            boolean hasSalaryAttr = plan.projections().stream().anyMatch(p -> p.attribute() == AttributeKey.BASE_SALARY);
            if (hasSalaryAttr || plan.subjectPipeline() == null || plan.subjectPipeline().seed() == null || plan.subjectPipeline().seed().type() == SeedType.ALL_TENANT) {
                SubjectPipeline deptPipeline = new SubjectPipeline(new SeedSpec(SeedType.NAMED_DEPARTMENT, null), List.of());
                List<ProjectionClause> deptProjections = List.of(new ProjectionClause(AttributeKey.DEPARTMENT_NAME, QueryOp.ASK, null, null));
                return new StructuredQueryPlan(plan.rawQuery(), deptPipeline, null, deptProjections, QuantifierType.INDIVIDUAL_LIST, null);
            }
        }

        return plan;
    }

    private boolean isConsistentWithRequestedRoles(String rawQuery, StructuredQueryPlan plan) {
        if (rawQuery == null) return true;
        boolean hasBranchRole = (plan.projections().stream().anyMatch(p -> p.attribute() == AttributeKey.BRANCH_MANAGER)
                && plan.subjectPipeline().steps().isEmpty())
                || plan.subjectPipeline().steps().contains(RelationOp.BRANCH_MANAGER);
        boolean hasCeoRole = plan.projections().stream().anyMatch(p -> p.attribute() == AttributeKey.COMPANY_CEO);
        return (!BRANCH_DIRECTOR_CUE.matcher(rawQuery).find() || hasBranchRole)
                && (!COMPANY_CEO_CUE.matcher(rawQuery).find() || hasCeoRole);
    }

    private boolean isConsistentWithContextAndAttendance(
            String rawQuery,
            StructuredQueryPlan plan,
            com.attendance.module.chatbot.engine.context.ConversationEntityMemory.TurnSnapshot focus) {
        if (rawQuery == null || plan.subjectPipeline() == null || plan.subjectPipeline().seed() == null) return true;
        SeedType seedType = plan.subjectPipeline().seed().type();
        if (CONTEXT_USER_PATTERN.matcher(rawQuery).find()
                && seedType != SeedType.CONTEXT_USER && seedType != SeedType.NAMED_USER) return false;

        // Nếu câu hỏi có đại từ chi nhánh ("trong này", "trong đó", "bên trong nó",...) mà model lại gán ALL_TENANT hoặc SELF
        if (CONTEXT_BRANCH_PATTERN.matcher(rawQuery).find()
                && (seedType == SeedType.ALL_TENANT || seedType == SeedType.SELF)) {
            return false;
        }

        // Nếu câu hỏi có đại từ phòng ban ("phòng đó", "phòng này",...) mà model lại gán ALL_TENANT
        if (CONTEXT_DEPT_PATTERN.matcher(rawQuery).find()
                && seedType == SeedType.ALL_TENANT) {
            return false;
        }

        // Nếu là câu hỏi lược giản nối tiếp (ELLIPTICAL) hoặc câu hỏi rút gọn (SHORT_ENTITY_INQUIRY) không có từ chỉ bản thân mà model lại gán SELF
        // và bộ nhớ hội thoại đang có thực thể tiêu điểm (Branch, Department, User)
        boolean hasSelfWord = rawQuery.matches("(?iu).*(?:\\s|^)(?:tôi|mình|em|cá nhân|toi|minh|ca nhan)(?:\\s|[?!.,;:]|$).*");
        boolean isEllipticalOrShort = ELLIPTICAL_PATTERN.matcher(rawQuery).matches() || SHORT_ENTITY_INQUIRY_PATTERN.matcher(rawQuery).matches();
        if (!hasSelfWord && isEllipticalOrShort && seedType == SeedType.SELF && focus != null) {
            return false;
        }

        boolean asksCheckIn = EXPLICIT_CHECKIN.matcher(rawQuery).find();
        boolean asksCheckOut = EXPLICIT_CHECKOUT.matcher(rawQuery).find();
        if (asksCheckIn != asksCheckOut) {
            AttributeKey opposite = asksCheckIn ? AttributeKey.CHECKOUT_TIME : AttributeKey.CHECKIN_TIME;
            return plan.projections().stream().noneMatch(p -> p.attribute() == opposite);
        }
        return true;
    }

    private boolean isConsistentWithNamedEntities(String rawQuery, StructuredQueryPlan plan) {
        if (rawQuery == null || plan.subjectPipeline() == null || plan.subjectPipeline().seed() == null) return true;
        String normalizedQuery = stripAccents(rawQuery.toLowerCase());
        SeedSpec seed = plan.subjectPipeline().seed();
        String normalizedSeedName = seed.nameFilter() != null
                ? stripAccents(seed.nameFilter().toLowerCase()) : "";
        List<SeedSpec> named = new ArrayList<>();

        if (userRepository != null) {
            List<User> users = userRepository.findAll();
            if (users != null) for (User user : users) {
                addExplicitName(named, normalizedQuery, SeedType.NAMED_USER, user.getFullName());
            }
        }
        if (departmentRepository != null) {
            List<Department> departments = departmentRepository.findAll();
            if (departments != null) for (Department department : departments) {
                addExplicitName(named, normalizedQuery, SeedType.NAMED_DEPARTMENT, department.getDepartmentName());
                String alias = mentionedDepartmentAlias(rawQuery, department);
                if (alias != null) {
                    named.add(new SeedSpec(SeedType.NAMED_DEPARTMENT, alias));
                    named.add(new SeedSpec(SeedType.NAMED_DEPARTMENT, department.getDepartmentName()));
                }
            }
        }
        if (branchRepository != null) {
            List<Branch> branches = branchRepository.findAll();
            if (branches != null) for (Branch branch : branches) {
                addExplicitName(named, normalizedQuery, SeedType.NAMED_BRANCH, branch.getBranchName());
                if (branch.getBranchName() != null) {
                    String coreBranch = stripAccents(branch.getBranchName().toLowerCase()).replaceAll("\\s*\\(.*\\)", "").trim();
                    if (!coreBranch.isEmpty() && normalizedQuery.contains(coreBranch)) {
                        named.add(new SeedSpec(SeedType.NAMED_BRANCH, branch.getBranchName()));
                    }
                }
                if (Boolean.TRUE.equals(branch.getIsHeadquarters())) {
                    if (normalizedQuery.contains("tru so chinh") || normalizedQuery.contains("tsc") || normalizedQuery.contains("tru so")) {
                        named.add(new SeedSpec(SeedType.NAMED_BRANCH, branch.getBranchName()));
                    }
                }
                if (isCodeAliasMentioned(rawQuery, branch.getBranchCode(), BRANCH_CUE_PATTERN)) {
                    named.add(new SeedSpec(SeedType.NAMED_BRANCH, branch.getBranchCode()));
                    named.add(new SeedSpec(SeedType.NAMED_BRANCH, branch.getBranchName()));
                }
            }
        }
        // Một tên do model tự tạo không được xem là thực thể đã được người hỏi chỉ định.
        // Truy vấn theo chức năng (ví dụ bộ phận phụ trách lương) chuyển sang compiler
        // dự phòng để đối chiếu với dữ liệu phòng ban hiện có.
        if (named.isEmpty()) {
            if (seed.type() == SeedType.NAMED_USER || seed.type() == SeedType.NAMED_DEPARTMENT
                    || seed.type() == SeedType.NAMED_BRANCH) {
                return !normalizedSeedName.isBlank() && normalizedQuery.contains(normalizedSeedName);
            }
            return true;
        }
        return named.stream().anyMatch(explicit -> explicit.type() == seed.type()
                && (stripAccents(explicit.nameFilter().toLowerCase()).contains(normalizedSeedName)
                || normalizedSeedName.contains(stripAccents(explicit.nameFilter().toLowerCase()))));
    }

    private void addExplicitName(List<SeedSpec> matches, String normalizedQuery, SeedType type, String name) {
        if (name == null || name.length() < 3) return;
        String normalizedName = stripAccents(name.toLowerCase());
        if (normalizedQuery.contains(normalizedName)) {
            matches.add(new SeedSpec(type, name));
        }
    }

    private boolean isDepartmentCodeAliasMentioned(String rawQuery, Department department) {
        return mentionedDepartmentAlias(rawQuery, department) != null;
    }

    private String mentionedDepartmentAlias(String rawQuery, Department department) {
        if (department == null) return null;
        if (isCodeAliasMentioned(rawQuery, department.getDomain(), DEPARTMENT_CUE_PATTERN)) {
            return department.getDomain();
        }
        if (isCodeAliasMentioned(rawQuery, department.getDepartmentCode(), DEPARTMENT_CUE_PATTERN)) {
            return department.getDepartmentCode();
        }
        return null;
    }

    private boolean isCodeAliasMentioned(String rawQuery, String alias, Pattern cue) {
        if (rawQuery == null || alias == null || alias.isBlank() || !cue.matcher(rawQuery).find()) return false;
        String normalizedQuery = stripAccents(rawQuery.toLowerCase());
        String code = stripAccents(alias.toLowerCase());
        return Pattern.compile("(?<![a-z0-9])" + Pattern.quote(code) + "(?![a-z0-9])")
                .matcher(normalizedQuery).find();
    }
    /**
     * [PERF - STARTUP WARM-UP] Khởi tạo sẵn toàn bộ vector thuộc tính & anchor trên chatbotAsyncExecutor
     * ngay khi ứng dụng sẵn sàng -> xóa bỏ hoàn toàn cú treo ~18s ở lần gọi chat đầu tiên.
     */
    @Async("chatbotAsyncExecutor")
    @EventListener(ApplicationReadyEvent.class)
    public void warmUpVectorsOnStartup() {
        try {
            long t0 = System.currentTimeMillis();
            ensureVectors();
            log.info("[SEMANTIC_COMPILER] Startup vector warm-up hoàn tất trong {}ms.", System.currentTimeMillis() - t0);
        } catch (Exception e) {
            log.debug("[SEMANTIC_COMPILER] Bỏ qua startup vector warm-up: {}", e.getMessage());
        }
    }

    private synchronized void ensureVectors() {
        if (attributeVectors == null) {
            AttributeKey[] keys = AttributeKey.values();
            List<String> batchTexts = new ArrayList<>(keys.length * 2 + 28);
            for (AttributeKey key : keys) {
                batchTexts.add(key.semanticDescription());
                batchTexts.add(stripAccents(key.semanticDescription()));
            }
            List<String> anchors = List.of(
                    ANCHOR_SELF, ANCHOR_SCOPE, ANCHOR_ALL,
                    ANCHOR_REL_MANAGER, ANCHOR_REL_SUBORDINATES, ANCHOR_REL_COLLEAGUES,
                    ANCHOR_REL_DEPARTMENT, ANCHOR_REL_BRANCH, ANCHOR_REL_DEPT_IN, ANCHOR_REL_MEMBERS,
                    stripAccents(ANCHOR_REL_MANAGER), stripAccents(ANCHOR_REL_SUBORDINATES), stripAccents(ANCHOR_REL_COLLEAGUES),
                    stripAccents(ANCHOR_REL_DEPARTMENT), stripAccents(ANCHOR_REL_BRANCH), stripAccents(ANCHOR_REL_DEPT_IN), stripAccents(ANCHOR_REL_MEMBERS),
                    ANCHOR_OP_COUNT, ANCHOR_OP_LIST, ANCHOR_OP_VERIFY,
                    ANCHOR_COND_LATE, ANCHOR_COND_NOT_CHECKED_IN, ANCHOR_COND_ON_TIME,
                    ANCHOR_COND_SCHEDULE, ANCHOR_COND_LEAVE_DAYS, ANCHOR_COND_LEAVE_REQ,
                    ANCHOR_COND_SALARY, ANCHOR_COND_ADJUSTMENT
            );
            batchTexts.addAll(anchors);

            // [PERF] Gọi 1 lần embedBatch thay vì 80+ HTTP embedQuery nối tiếp (giảm ~18.7s xuống ~0.3s)
            List<float[]> vectors = null;
            try {
                vectors = embeddingClient.embedBatch(batchTexts);
            } catch (Exception ignored) {
            }
            if (vectors == null || vectors.size() < batchTexts.size()) {
                vectors = new ArrayList<>(batchTexts.size());
                for (String txt : batchTexts) {
                    vectors.add(embeddingClient.embedQuery(txt));
                }
            }

            int idx = 0;
            Map<AttributeKey, float[]> map = new EnumMap<>(AttributeKey.class);
            Map<AttributeKey, float[]> mapNoAccent = new EnumMap<>(AttributeKey.class);
            for (AttributeKey key : keys) {
                map.put(key, vectors.get(idx++));
                mapNoAccent.put(key, vectors.get(idx++));
            }
            this.attributeVectors = map;
            this.attributeVectorsNoAccent = mapNoAccent;

            this.vecSelf = vectors.get(idx++);
            this.vecScope = vectors.get(idx++);
            this.vecAll = vectors.get(idx++);

            this.vecRelManager = vectors.get(idx++);
            this.vecRelSubordinates = vectors.get(idx++);
            this.vecRelColleagues = vectors.get(idx++);
            this.vecRelDepartment = vectors.get(idx++);
            this.vecRelBranch = vectors.get(idx++);
            this.vecRelDeptIn = vectors.get(idx++);
            this.vecRelMembers = vectors.get(idx++);

            this.vecRelManagerNoAccent = vectors.get(idx++);
            this.vecRelSubordinatesNoAccent = vectors.get(idx++);
            this.vecRelColleaguesNoAccent = vectors.get(idx++);
            this.vecRelDepartmentNoAccent = vectors.get(idx++);
            this.vecRelBranchNoAccent = vectors.get(idx++);
            this.vecRelDeptInNoAccent = vectors.get(idx++);
            this.vecRelMembersNoAccent = vectors.get(idx++);

            this.vecOpCount = vectors.get(idx++);
            this.vecOpList = vectors.get(idx++);
            this.vecOpVerify = vectors.get(idx++);

            this.vecCondLate = vectors.get(idx++);
            this.vecCondNotCheckedIn = vectors.get(idx++);
            this.vecCondOnTime = vectors.get(idx++);
            this.vecCondSchedule = vectors.get(idx++);
            this.vecCondLeaveDays = vectors.get(idx++);
            this.vecCondLeaveReq = vectors.get(idx++);
            this.vecCondSalary = vectors.get(idx++);
            this.vecCondAdjustment = vectors.get(idx++);
        }
    }

    private StructuredQueryPlan compileWithVectorNlu(String rawQuery, User currentUser) {
        ensureVectors();

        float[] queryVec = embeddingClient.embedQuery(rawQuery);

        // 1. Nhận diện Seed qua Fuzzy Entity DB Lookup, Đại từ ngữ cảnh (Context Pronouns) và Vector Neo
        SeedSpec seedSpec = detectSeed(rawQuery, queryVec, currentUser);

        // Các chức danh lãnh đạo là thuộc tính danh bạ của chủ thể, không phải phép nhảy tới trưởng phòng.
        List<ProjectionClause> projections = detectProjections(rawQuery, queryVec, seedSpec, currentUser);
        boolean leadershipDirectory = projections.stream().anyMatch(p -> p.attribute() == AttributeKey.BRANCH_MANAGER
                || p.attribute() == AttributeKey.COMPANY_CEO);

        // 2. Nhận diện chuỗi quan hệ bắc cầu RelationOp steps (hỗ trợ N bước nhảy duyệt từ phải sang trái)
        List<RelationOp> steps;
        if (projections.size() == 1 && projections.get(0).attribute() == AttributeKey.BRANCH_MANAGER) {
            steps = switch (seedSpec.type()) {
                case NAMED_BRANCH, CONTEXT_BRANCH -> List.of(RelationOp.BRANCH_MANAGER);
                case NAMED_DEPARTMENT, CONTEXT_DEPARTMENT -> List.of(RelationOp.BRANCH, RelationOp.BRANCH_MANAGER);
                default -> List.of(RelationOp.BRANCH, RelationOp.BRANCH_MANAGER);
            };
            projections = List.of(new ProjectionClause(AttributeKey.USER_FULL_NAME, QueryOp.ASK, null, null));
        } else {
            steps = leadershipDirectory ? List.of() : detectRelationSteps(rawQuery, queryVec, seedSpec);
        }

        // 3. Nhận diện Điều kiện lọc ConditionNode (đa mệnh đề AND, OR, NOT xuyên qua các Domain)
        ConditionNode conditionNode = detectConditions(rawQuery, seedSpec, steps);
        QuantifierType quantifier = detectQuantifier(rawQuery);
        Integer targetCardinality = extractTargetCardinality(rawQuery);

        return new StructuredQueryPlan(
                rawQuery,
                new SubjectPipeline(seedSpec, steps),
                conditionNode,
                projections,
                quantifier,
                targetCardinality
        );
    }

    private Integer extractTargetCardinality(String rawQuery) {
        if (rawQuery == null || rawQuery.isBlank()) return null;
        Matcher m = CARDINALITY_ANAPHORA_PATTERN.matcher(rawQuery);
        if (m.find()) {
            String digitGroup = m.group(1);
            if (digitGroup != null && !digitGroup.isBlank()) {
                try {
                    return Integer.parseInt(digitGroup.trim());
                } catch (Exception ignored) {}
            }
            String matched = m.group().toLowerCase();
            if (matched.contains("cả hai") || matched.contains("hai") || matched.contains(" 2 ") || matched.startsWith("2 ")) {
                return 2;
            }
        }
        return null;
    }

    private QuantifierType detectQuantifier(String rawQuery) {
        if (rawQuery == null || rawQuery.isBlank()) {
            return QuantifierType.INDIVIDUAL_LIST;
        }
        if (ALL_PATTERN.matcher(rawQuery).find()) {
            return QuantifierType.UNIVERSAL_ALL;
        }
        if (ANY_PATTERN.matcher(rawQuery).find()) {
            return QuantifierType.EXISTS_ANY;
        }
        if (COUNT_PATTERN.matcher(rawQuery).find()) {
            return QuantifierType.COUNT;
        }
        return QuantifierType.INDIVIDUAL_LIST;
    }

    private SeedSpec detectSeed(String rawQuery, float[] queryVec, User currentUser) {
        String normalizedQuery = stripAccents(rawQuery.toLowerCase());

        // Ưu tiên cao nhất: Đại từ sở hữu phòng ban ("phòng của tôi", "phòng mình", "bộ phận của tôi") -> SELF
        if (DEPARTMENT_POSSESSIVE_PATTERN.matcher(rawQuery).find()) {
            return SeedSpec.self();
        }

        // A. Tra cứu Thực thể đích danh thông qua EntitySchemaRegistry tổng quát (chỉ nhận BRANCH, DEPARTMENT, USER;
        //    tuyệt đối không biến JOB_TITLE như "Nhân viên" hay danh từ chung thành NAMED_USER!)
        if (entitySchemaRegistry != null) {
            var lookupOpt = entitySchemaRegistry.findEntity(rawQuery);
            if (lookupOpt.isPresent()) {
                var res = lookupOpt.get();
                String cleanName = DomainScopePolicy.sanitizeExplicitTargetName(res.displayName());
                if (cleanName != null) {
                    SeedType st = switch (res.type()) {
                        case BRANCH -> SeedType.NAMED_BRANCH;
                        case DEPARTMENT -> SeedType.NAMED_DEPARTMENT;
                        case USER -> SeedType.NAMED_USER;
                        default -> null;
                    };
                    if (st != null) {
                        return new SeedSpec(st, cleanName);
                    }
                }
            }
        }

        // B. Thử tìm tên User cụ thể trong DB (Fallback)
        if (userRepository != null) {
            List<User> users = userRepository.findAll();
            for (User u : users) {
                if (u.getFullName() != null && u.getFullName().length() >= 3) {
                    String normName = stripAccents(u.getFullName().toLowerCase());
                    if (normalizedQuery.contains(normName)) {
                        return new SeedSpec(SeedType.NAMED_USER, u.getFullName());
                    }
                }
            }
        }

        // B. Thử tìm tên Department cụ thể trong DB (khớp tên chính xác hoặc khớp theo chức năng/nghiệp vụ phụ trách)
        if (departmentRepository != null) {
            List<Department> departments = departmentRepository.findAll();
            if (departments != null) {
                for (Department d : departments) {
                    if (d.getDepartmentName() != null && d.getDepartmentName().length() >= 3) {
                        String normDept = stripAccents(d.getDepartmentName().toLowerCase());
                        if (normalizedQuery.contains(normDept)) {
                            return new SeedSpec(SeedType.NAMED_DEPARTMENT, d.getDepartmentName());
                        }
                    }
                }
                for (Department d : departments) {
                    String alias = mentionedDepartmentAlias(rawQuery, d);
                    if (alias != null) {
                        return new SeedSpec(SeedType.NAMED_DEPARTMENT, alias);
                    }
                }
                Department functionalDept = matchDepartmentByFunctionOrAlias(rawQuery, normalizedQuery, departments);
                if (functionalDept != null) {
                    return new SeedSpec(SeedType.NAMED_DEPARTMENT, functionalDept.getDepartmentName());
                }
            }
        }

        // C. Thử tìm tên Branch cụ thể trong DB
        if (branchRepository != null) {
            List<Branch> branches = branchRepository.findAll();
            if (branches != null) {
                for (Branch b : branches) {
                    if (b.getBranchName() != null && b.getBranchName().length() >= 3) {
                        String normBranch = stripAccents(b.getBranchName().toLowerCase());
                        String coreBranch = normBranch.replaceAll("\\s*\\(.*\\)", "").trim();
                        if (normalizedQuery.contains(normBranch) || (!coreBranch.isEmpty() && normalizedQuery.contains(coreBranch))) {
                            return new SeedSpec(SeedType.NAMED_BRANCH, b.getBranchName());
                        }
                    }
                    if (Boolean.TRUE.equals(b.getIsHeadquarters())) {
                        if (normalizedQuery.contains("tru so chinh") || normalizedQuery.contains("tsc") || normalizedQuery.contains("tru so")) {
                            return new SeedSpec(SeedType.NAMED_BRANCH, b.getBranchName());
                        }
                    }
                    if (isCodeAliasMentioned(rawQuery, b.getBranchCode(), BRANCH_CUE_PATTERN)) {
                        return new SeedSpec(SeedType.NAMED_BRANCH, b.getBranchCode());
                    }
                }
            }
        }

        // D. Kiểm tra Đại từ ngữ cảnh lượt trước (CONTEXT_DEPARTMENT, CONTEXT_BRANCH, CONTEXT_USER)
        if (CARDINALITY_ANAPHORA_PATTERN.matcher(rawQuery).find()) {
            return SeedSpec.contextUser();
        }
        if (CONTEXT_DEPT_PATTERN.matcher(rawQuery).find()) {
            return SeedSpec.contextDepartment();
        }
        if (CONTEXT_BRANCH_PATTERN.matcher(rawQuery).find()) {
            return SeedSpec.contextBranch();
        }
        if (CONTEXT_USER_PATTERN.matcher(rawQuery).find()) {
            return SeedSpec.contextUser();
        }

        // D2. Kiểm tra Đại từ tập hợp ("mọi người", "tất cả mọi người", "các bạn")
        boolean isAllPeopleCue = rawQuery.matches("(?iu).*(?:mọi người|moi nguoi|tất cả mọi người|tat ca moi nguoi|các bạn|cac ban).*");
        boolean isExplicitCompany = rawQuery.matches("(?iu).*(?:toàn công ty|toan cong ty|toàn thể công ty|toan the cong ty|cả công ty|ca cong ty|toàn hệ thống|toan he thong).*");
        if (isAllPeopleCue && !isExplicitCompany) {
            if (conversationEntityMemory != null && currentUser != null) {
                var snapOpt = conversationEntityMemory.getSnapshot(currentUser.getId());
                if (snapOpt.isPresent()) {
                    var snap = snapOpt.get();
                    if (snap.resolvedDepartment() != null) {
                        return SeedSpec.contextDepartment();
                    } else if (!snap.resolvedUsers().isEmpty()) {
                        return SeedSpec.contextUser();
                    } else if (snap.resolvedBranch() != null) {
                        return SeedSpec.contextBranch();
                    }
                }
            }
            // Nếu không có ngữ cảnh nhưng người hỏi là Quản lý -> Scope tự nhiên là phòng ban mình quản lý
            if (currentUser != null && "ROLE_MANAGER".equalsIgnoreCase(currentUser.getRole())) {
                return SeedSpec.self();
            }
        }

        // E. Nếu là câu hỏi lược giản nối tiếp ("Thế còn số ngày phép thì sao?", "địa chỉ đâu", "ở đâu", "phòng ban ??") không có chủ ngữ mới và không nhắc "tôi/mình/em"
        boolean hasSelfWord = rawQuery.matches("(?iu).*(?:\\s|^)(?:tôi|mình|em|cá nhân|toi|minh|ca nhan)(?:\\s|[?!.,;:]|$).*");
        boolean isEllipticalOrShort = ELLIPTICAL_PATTERN.matcher(rawQuery).matches() || SHORT_ENTITY_INQUIRY_PATTERN.matcher(rawQuery).matches();
        if (!hasSelfWord && isEllipticalOrShort
                && conversationEntityMemory != null && currentUser != null) {
            var snapOpt = conversationEntityMemory.getSnapshot(currentUser.getId());
            if (snapOpt.isPresent()) {
                var snap = snapOpt.get();
                boolean asksLocation = rawQuery.matches("(?iu).*(?:địa chỉ|dia chi|ở đâu|o dau|vị trí|vi tri|chỗ nào|cho nao|trụ sở|tọa lạc).*");
                boolean asksDepts = rawQuery.matches("(?iu).*(?:phòng|phòng ban|bộ phận|ban|phong|phong ban|bo phan).*");
                if (asksLocation && snap.resolvedBranch() != null) {
                    return SeedSpec.contextBranch();
                } else if (asksDepts && snap.resolvedBranch() != null) {
                    return SeedSpec.contextBranch();
                } else if (!snap.resolvedUsers().isEmpty()) {
                    return SeedSpec.contextUser();
                } else if (snap.resolvedDepartment() != null) {
                    return SeedSpec.contextDepartment();
                } else if (snap.resolvedBranch() != null) {
                    return SeedSpec.contextBranch();
                }
            }
        }

        // F. So sánh Vector Neo
        double simSelf = cosine(queryVec, vecSelf);
        double simScope = cosine(queryVec, vecScope);
        double simAll = cosine(queryVec, vecAll);

        if (simScope > 0.40 && simScope > simSelf && simScope > simAll) {
            return new SeedSpec(SeedType.MY_AUTHORIZED_SCOPE, null);
        }
        if (simAll > 0.40 && simAll > simSelf && simAll > simScope) {
            return new SeedSpec(SeedType.ALL_TENANT, null);
        }

        // Nếu câu hỏi mang tín hiệu tập thể ("toàn bộ nhân viên", "tất cả phòng ban", "danh sách chi nhánh"...)
        // và không gắn sở hữu cá nhân -> ALL_TENANT (không bao giờ tự rơi về SELF)
        if (DomainScopePolicy.hasCollectiveCue(rawQuery) && !DomainScopePolicy.hasFirstPersonCue(rawQuery)) {
            return SeedSpec.allTenant();
        }

        // Nếu câu hỏi xếp hạng cực trị (MAX / MIN / TOP N) mà không chỉ định cá nhân -> Mặc định xét toàn công ty (ALL_TENANT)
        if (!hasSelfWord && (MAX_CUE_PATTERN.matcher(rawQuery).find() || MIN_CUE_PATTERN.matcher(rawQuery).find())) {
            return SeedSpec.allTenant();
        }

        // Mặc định là SELF
        return new SeedSpec(SeedType.SELF, null);
    }

    /**
     * Đối chiếu thông minh tên gọi tắt hoặc chức năng nghiệp vụ phụ trách (description / domain) của phòng ban
     * khi câu hỏi đề cập đến "bộ phận / phòng / ban / đơn vị / bên ...".
     */
    private Department matchDepartmentByFunctionOrAlias(String rawQuery, String normalizedQuery, List<Department> departments) {
        if (rawQuery == null || departments == null || departments.isEmpty()) {
            return null;
        }
        // Kiểm tra xem câu hỏi có nhắc tới từ chỉ đơn vị tổ chức (kể cả lỗi gõ phím phổ biến như "bộ phần")
        boolean hasDeptCue = DEPARTMENT_CUE_PATTERN.matcher(rawQuery).find();
        if (!hasDeptCue) {
            return null;
        }
        // Nếu đang hỏi đại từ ngữ cảnh hoặc đại từ sở hữu "phòng của tôi / phòng mình" thì để bước sau xử lý
        if (CONTEXT_DEPT_PATTERN.matcher(rawQuery).find()
                || DEPARTMENT_POSSESSIVE_PATTERN.matcher(rawQuery).find()
                || rawQuery.matches("(?iu).*(?:phòng|bộ phận|ban|đơn vị)\\s*(?:của\\s*)?(?:tôi|mình|em|anh|chị|chúng tôi|chúng mình).*")
                || rawQuery.matches("(?iu).*(?:phong|bo phan|ban|don vi)\\s*(?:cua\\s*)?(?:toi|minh|em|anh|chi).*")
                || rawQuery.matches("(?iu).*(?:các|những|danh sách|tất cả|liệt kê|toàn bộ|cac|nhung|danh sach|tat ca|liet ke|toan bo)\\s+(?:các\\s+)?(?:phòng|phòng ban|bộ phận|ban|đơn vị|phong|phong ban|bo phan|don vi).*")) {
            return null;
        }

        // 1. Thử khớp tên cốt lõi của phòng ban (bỏ tiền tố "phòng / ban / bộ phận")
        boolean isMembershipReference = rawQuery.matches("(?iu).*(?:nhân sự|nhan su|nhân viên|nhan vien|thành viên|thanh vien)\\s+(?:trong|ở|tại|thuộc|của|o|tai|thuoc|cua)\\s+.*");
        for (Department d : departments) {
            if (d.getDepartmentName() == null) continue;
            String coreName = stripAccents(d.getDepartmentName().toLowerCase())
                    .replaceAll("^(?:phong|ban|bo phan|don vi)\\s+", "")
                    .trim();
            if (isMembershipReference && (coreName.equals("nhan su") || coreName.equals("nhân sự"))) {
                continue; // "nhân sự trong phòng..." là từ chỉ quan hệ thành viên, không phải Phòng Nhân sự
            }
            if (coreName.length() >= 4 && normalizedQuery.contains(coreName)) {
                return d;
            }
            // Nếu tên phòng có dấu "-" hoặc "&" (ví dụ: "Kế toán - Tài chính"), tách từng vế chính
            String[] subParts = coreName.split("\\s*[-&/]+\\s*");
            for (String part : subParts) {
                String cleanPart = part.trim();
                if (cleanPart.length() >= 5 && normalizedQuery.contains(cleanPart)) {
                    return d;
                }
            }
        }

        // 2. Đối chiếu ngữ nghĩa và từ khóa nghiệp vụ với description + domain + departmentName của từng phòng ban
        Set<String> stopWords = Set.of(
                "cho", "toi", "minh", "em", "xin", "hoi", "thong", "tin", "cua", "ve", "bo", "phan", "phong", "ban",
                "don", "vi", "ben", "phu", "trach", "lien", "he", "den", "voi", "mot", "vai", "noi", "dung", "can",
                "dang", "co", "khong", "la", "ai", "nhung", "nao", "o", "tai", "trong", "thuoc", "cong", "ty", "the"
        );
        String[] queryTokens = normalizedQuery.replaceAll("[^a-z0-9\\s]", " ").trim().split("\\s+");
        List<String> meaningfulTokens = new ArrayList<>();
        for (String tk : queryTokens) {
            if (tk.length() >= 3 && !stopWords.contains(tk)) {
                meaningfulTokens.add(tk);
            }
        }
        if (meaningfulTokens.isEmpty()) {
            return null;
        }

        Department bestDept = null;
        double bestScore = 0.0;

        for (Department d : departments) {
            String desc = d.getDescription() != null ? d.getDescription() : "";
            String dom = d.getDomain() != null ? d.getDomain() : "";
            String domainKeywords = switch (dom.toUpperCase()) {
                case "PAYROLL" -> "tính lương bảng lương tiền lương kế toán tài chính thu nhập hạch toán thuế";
                case "HR" -> "nhân sự tuyển dụng chấm công phúc lợi hợp đồng lao động bảo hiểm nghỉ phép";
                case "TECH" -> "kỹ thuật công nghệ thông tin phần mềm hệ thống mạng triển khai it";
                case "BUSINESS" -> "kinh doanh bán hàng chăm sóc khách hàng thị trường vận hành sales";
                case "GENERAL" -> "ban giám đốc điều hành lãnh đạo tổng giám đốc";
                default -> "";
            };

            String combinedDoc = (d.getDepartmentName() != null ? d.getDepartmentName() : "")
                    + " " + desc + " " + domainKeywords;
            String normDoc = stripAccents(combinedDoc.toLowerCase());

            int matchedTokenCount = 0;
            for (String tk : meaningfulTokens) {
                if (normDoc.matches(".*\\b" + Pattern.quote(tk) + "\\b.*")) {
                    matchedTokenCount++;
                }
            }

            float[] docVec = embeddingClient.embedDocument(combinedDoc);
            float[] docVecNoAccent = embeddingClient.embedDocument(normDoc);
            float[] qVec = embeddingClient.embedQuery(String.join(" ", meaningfulTokens));
            double vecSim = Math.max(cosine(qVec, docVec), cosine(qVec, docVecNoAccent));

            double totalScore = (matchedTokenCount * 0.35) + vecSim;
            if (totalScore > bestScore && (matchedTokenCount >= 1 || vecSim >= 0.28)) {
                bestScore = totalScore;
                bestDept = d;
            }
        }

        return bestDept;
    }

    private static final Pattern RELATION_CUE_PATTERN = Pattern.compile(
            "(?iu)(?:trưởng phòng|truong phong|quản lý|quan ly|sếp|sep|cấp dưới|cap duoi|thuộc cấp|thuoc cap|"
            + "đồng nghiệp|dong nghiep|cùng phòng|cung phong|bạn làm chung|phòng ban|phong ban|bộ phận|bo phan|phòng|phong|"
            + "chi nhánh|chi nhanh|thành viên|thanh vien|nhân sự|nhan su|nhân viên|nhan vien|giám đốc|giam doc|lãnh đạo|lanh dao|ceo)"
    );

    /**
     * Tách cụm quan hệ theo giới từ/từ nối và duyệt TỪ PHẢI SANG TRÁI (từ Seed gốc hướng ra ngoài).
     * Hỗ trợ tự động chèn bước chuyển đổi thực thể (Entity Type Coercion) để sinh chuỗi N bước nhảy chuẩn xác.
     */
    private List<RelationOp> detectRelationSteps(String rawQuery, float[] queryVec, SeedSpec seedSpec) {
        List<RelationOp> steps = new ArrayList<>();

        // Xác định vị trí của Seed trong câu hỏi
        String queryLower = rawQuery.toLowerCase();
        String prefixBeforeSeed = queryLower;

        if (seedSpec.nameFilter() != null) {
            String normQueryLower = stripAccents(queryLower);
            String normSeedFilter = stripAccents(seedSpec.nameFilter().toLowerCase());
            int seedIdx = normQueryLower.indexOf(normSeedFilter);
            if (seedIdx >= 0 && seedIdx <= queryLower.length()) {
                prefixBeforeSeed = queryLower.substring(0, seedIdx);
                // [GRAMMAR_FIX] Trong tiếng Việt, danh từ phân loại/chức danh đứng NGAY TRƯỚC tên riêng không có giới từ "của"
                // (vd: "thông tin của nhân viên Nguyễn Minh Anh", "email của giám đốc Nguyễn Minh Anh", "quản lý Trần A")
                // là đồng vị ngữ (apposition) của chính người đó, KHÔNG phải quan hệ [DEPARTMENT, MEMBERS] hay [MANAGER]!
                if (seedSpec.type() == SeedType.NAMED_USER) {
                    prefixBeforeSeed = prefixBeforeSeed.replaceAll(
                            "(?iu)(?:^|\\s+)(?:nhân viên|nhan vien|nhân sự|nhan su|cán bộ|can bo|thành viên|thanh vien|quản lý|quan ly|trưởng phòng|truong phong|giám đốc|giam doc|tổng giám đốc|tong giam doc|ceo|sếp|sep|anh|chị|chi|ông|ong|bà|ba|bạn|ban)\\s*$",
                            ""
                    ).trim();
                }
            } else if (seedSpec.type() == SeedType.NAMED_DEPARTMENT) {
                Matcher deptCue = Pattern.compile("(?iu)(?:\\s|^)(phòng|phong|bộ phận|bo phan|bộ phần|ban|đơn vị|don vi|bên|ben)(?:\\s|$)").matcher(queryLower);
                if (deptCue.find()) {
                    prefixBeforeSeed = queryLower.substring(0, deptCue.start(1));
                }
            }
        } else if (seedSpec.type() == SeedType.CONTEXT_DEPARTMENT) {
            Matcher m = CONTEXT_DEPT_PATTERN.matcher(queryLower);
            if (m.find() && m.start(1) > 0) {
                prefixBeforeSeed = queryLower.substring(0, m.start(1));
            } else if (m.find(0) && m.start(1) == 0) {
                prefixBeforeSeed = "";
            }
        } else if (seedSpec.type() == SeedType.CONTEXT_BRANCH) {
            Matcher m = CONTEXT_BRANCH_PATTERN.matcher(queryLower);
            if (m.find() && m.start(1) > 0) {
                prefixBeforeSeed = queryLower.substring(0, m.start(1));
            } else if (m.find(0) && m.start(1) == 0) {
                prefixBeforeSeed = "";
            }
        } else if (seedSpec.type() == SeedType.CONTEXT_USER) {
            Matcher m = CONTEXT_USER_PATTERN.matcher(queryLower);
            if (m.find() && m.start(1) > 0) {
                prefixBeforeSeed = queryLower.substring(0, m.start(1));
            } else if (m.find(0) && m.start(1) == 0) {
                prefixBeforeSeed = "";
            }
        } else if (seedSpec.type() == SeedType.SELF) {
            int selfIdx = queryLower.lastIndexOf("tôi");
            if (selfIdx < 0) selfIdx = queryLower.lastIndexOf("mình");
            if (selfIdx < 0) selfIdx = queryLower.lastIndexOf("em");
            if (selfIdx > 0) {
                prefixBeforeSeed = queryLower.substring(0, selfIdx);
            }
        }

        // 1. Loại bỏ các trạng ngữ chỉ thời gian đứng trước chủ thể (ví dụ: "hôm nay tôi...", "ngày mai tôi...", "ngày 06/11 tôi...", "hôm qua...")
        prefixBeforeSeed = prefixBeforeSeed.replaceAll(
                "(?iu)(?:^|\\s+)(?:hôm nay|hom nay|hôm qua|hom qua|ngày mai|ngay mai|sáng nay|sang nay|chiều nay|chieu nay|tối nay|toi nay|sáng mai|sang mai|chiều mai|chieu mai|tối mai|toi mai"
                        + "|ngày\\s+\\d{1,2}[/-]\\d{1,2}(?:[/-]\\d{4})?|ngay\\s+\\d{1,2}[/-]\\d{1,2}(?:[/-]\\d{4})?"
                        + "|tháng\\s+\\d{1,2}(?:[/-]\\d{4})?|thang\\s+\\d{1,2}(?:[/-]\\d{4})?"
                        + "|tuần này|tuan nay|tuần trước|tuan truoc|tuần sau|tuan sau)(?=\\s+|$)",
                " "
        ).trim();

        // 2. Tách các phân đoạn quan hệ theo các giới từ tiếng Việt (hỗ trợ cả có dấu và không dấu)
        String[] rawSegments = prefixBeforeSeed.split("(?i)(?:\\s+|^)(?:của|cua|trong|thuộc|thuoc|ở|o|tại|tai)(?:\\s+|$)");
        List<String> segments = new ArrayList<>();
        for (String seg : rawSegments) {
            String s = seg.replaceAll("(?iu)^(?:thế còn|vậy còn|thế thì|vậy thì|thế|vậy|còn|cho hỏi|cho tôi hỏi|cho em hỏi|bác cho hỏi|ad cho hỏi|bot cho hỏi|the con|vay con|the thi|vay thi|the|vay|con)\\s+", "").trim();
            if (s.length() >= 2 && RELATION_CUE_PATTERN.matcher(s).find()) {
                segments.add(s);
            }
        }

        EntityType currentType = switch (seedSpec.type()) {
            case NAMED_DEPARTMENT, CONTEXT_DEPARTMENT -> EntityType.DEPARTMENT;
            case NAMED_BRANCH, CONTEXT_BRANCH -> EntityType.BRANCH;
            case ALL_TENANT -> EntityType.TENANT;
            default -> EntityType.USER;
        };

        // Duyệt từ PHẢI SANG TRÁI (từ phân đoạn gần Seed nhất ra phía trước)
        for (int i = segments.size() - 1; i >= 0; i--) {
            String seg = segments.get(i);
            float[] segVec = embeddingClient.embedQuery(seg);

            RelationOp matchedOp = matchRelationOp(segVec);
            if (matchedOp == null) {
                continue;
            }

            // Type Coercion: Đảm bảo chuyển tiếp thực thể hợp lệ
            if (currentType == EntityType.USER) {
                if (matchedOp == RelationOp.MEMBERS) {
                    if (seedSpec.type() == SeedType.CONTEXT_USER && steps.isEmpty()) {
                        // Ví dụ: "nhân viên của người đó" -> SUBORDINATES
                        steps.add(RelationOp.SUBORDINATES);
                        currentType = EntityType.USER;
                    } else {
                        // USER không có members, chèn DEPARTMENT trước
                        steps.add(RelationOp.DEPARTMENT);
                        steps.add(RelationOp.MEMBERS);
                        currentType = EntityType.USER;
                    }
                } else if (matchedOp == RelationOp.DEPARTMENTS) {
                    steps.add(RelationOp.BRANCH);
                    steps.add(RelationOp.DEPARTMENTS);
                    currentType = EntityType.DEPARTMENT;
                } else {
                    steps.add(matchedOp);
                    currentType = resolveNextType(matchedOp, currentType);
                }
            } else if (currentType == EntityType.DEPARTMENT) {
                if (matchedOp == RelationOp.MANAGER) {
                    steps.add(RelationOp.MANAGER);
                    currentType = EntityType.USER;
                } else if (matchedOp == RelationOp.MEMBERS) {
                    steps.add(RelationOp.MEMBERS);
                    currentType = EntityType.USER;
                } else if (matchedOp == RelationOp.BRANCH) {
                    steps.add(RelationOp.BRANCH);
                    currentType = EntityType.BRANCH;
                } else {
                    steps.add(matchedOp);
                    currentType = resolveNextType(matchedOp, currentType);
                }
            } else if (currentType == EntityType.BRANCH) {
                if (matchedOp == RelationOp.MANAGER || matchedOp == RelationOp.BRANCH_MANAGER) {
                    steps.add(RelationOp.BRANCH_MANAGER);
                    currentType = EntityType.USER;
                } else if (matchedOp == RelationOp.DEPARTMENT || matchedOp == RelationOp.DEPARTMENTS) {
                    steps.add(RelationOp.DEPARTMENTS);
                    currentType = EntityType.DEPARTMENT;
                } else {
                    steps.add(matchedOp);
                    currentType = resolveNextType(matchedOp, currentType);
                }
            }

            if (steps.size() >= SubjectPipeline.MAX_HOPS) {
                break;
            }
        }

        // Nếu Seed là CONTEXT_DEPARTMENT / CONTEXT_BRANCH / NAMED_BRANCH mà người dùng hỏi về thành viên / người phụ trách / phòng ban
        boolean asksMembers = rawQuery.matches("(?iu).*(?:nhân sự|nhan su|nhân viên|nhan vien|thành viên|thanh vien|quân số|\\bai\\b|những ai|nhung ai).*");
        boolean asksManager = rawQuery.matches("(?iu).*(?:trưởng phòng|quản lý|truong phong|quan ly|phụ trách|phu trach|giám đốc|giam doc).*");
        boolean asksDepartments = rawQuery.matches("(?iu).*(?:các|những|danh sách|tất cả|liệt kê|toàn bộ|cac|nhung|danh sach|tat ca|liet ke|toan bo)?\\s*(?:phòng|phòng ban|bộ phận|ban|đơn vị|phong|phong ban|bo phan|don vi).*");
        if (steps.isEmpty() && (seedSpec.type() == SeedType.CONTEXT_DEPARTMENT || seedSpec.type() == SeedType.CONTEXT_BRANCH || seedSpec.type() == SeedType.NAMED_BRANCH)) {
            if (asksManager) {
                steps.add(RelationOp.MANAGER);
            } else if (asksMembers) {
                steps.add(RelationOp.MEMBERS);
            } else if (asksDepartments && (seedSpec.type() == SeedType.CONTEXT_BRANCH || seedSpec.type() == SeedType.NAMED_BRANCH)) {
                steps.add(RelationOp.DEPARTMENTS);
            }
        }

        return steps;
    }

    private RelationOp matchRelationOp(float[] vec) {
        double simManager = Math.max(cosine(vec, vecRelManager), cosine(vec, vecRelManagerNoAccent));
        double simSubordinates = Math.max(cosine(vec, vecRelSubordinates), cosine(vec, vecRelSubordinatesNoAccent));
        double simColleagues = Math.max(cosine(vec, vecRelColleagues), cosine(vec, vecRelColleaguesNoAccent));
        double simDept = Math.max(cosine(vec, vecRelDepartment), cosine(vec, vecRelDepartmentNoAccent));
        double simBranch = Math.max(cosine(vec, vecRelBranch), cosine(vec, vecRelBranchNoAccent));
        double simDeptIn = Math.max(cosine(vec, vecRelDeptIn), cosine(vec, vecRelDeptInNoAccent));
        double simMembers = Math.max(cosine(vec, vecRelMembers), cosine(vec, vecRelMembersNoAccent));

        double maxSim = Math.max(simManager, Math.max(simSubordinates, Math.max(simColleagues,
                Math.max(simDept, Math.max(simBranch, Math.max(simDeptIn, simMembers))))));

        if (maxSim < 0.25) {
            return null;
        }

        if (maxSim == simManager) return RelationOp.MANAGER;
        if (maxSim == simSubordinates) return RelationOp.SUBORDINATES;
        if (maxSim == simColleagues) return RelationOp.COLLEAGUES;
        if (maxSim == simDept) return RelationOp.DEPARTMENT;
        if (maxSim == simBranch) return RelationOp.BRANCH;
        if (maxSim == simDeptIn) return RelationOp.DEPARTMENTS;
        return RelationOp.MEMBERS;
    }

    private EntityType resolveNextType(RelationOp op, EntityType current) {
        return switch (op) {
            case MANAGER, SUBORDINATES, COLLEAGUES, MEMBERS, BRANCH_MANAGER -> EntityType.USER;
            case DEPARTMENT, DEPARTMENTS -> EntityType.DEPARTMENT;
            case BRANCH -> EntityType.BRANCH;
        };
    }

    /**
     * Bóc tách Cây điều kiện đa mệnh đề (AND, OR, NOT) xuyên qua các Domain:
     * SCHEDULE, ATTENDANCE, LEAVE, PAYROLL, ADJUSTMENT.
     */
    private ConditionNode detectConditions(String rawQuery, SeedSpec seedSpec, List<RelationOp> steps) {
        // Áp dụng Bộ Phân tích Cú pháp & Ngữ dụng Tổng quát S-V-O:
        // Nếu Hành động là INQUIRY / VERIFY trên Chủ thể đơn lẻ -> Cây điều kiện (ConditionNode) là NULL!
        if (grammaticalQueryAnalyzer == null) {
            grammaticalQueryAnalyzer = new GrammaticalQueryAnalyzer();
        }
        var frame = grammaticalQueryAnalyzer.analyze(rawQuery, seedSpec, steps);
        if (!frame.requiresConditionTree()) {
            return null;
        }

        // Tách các mệnh đề điều kiện theo liên từ logic
        LogicalOp groupOp = rawQuery.matches("(?i).*(?:\\s|^)(?:hoặc|hay)(?:\\s|$).*") ? LogicalOp.OR : LogicalOp.AND;

        String[] clauses = rawQuery.split("(?i)\\s+(?:vừa|và|đồng thời|kèm theo|mà|nhưng|hoặc|hay)\\s+|;|,");
        List<ConditionNode> predicates = new ArrayList<>();

        for (String clause : clauses) {
            String trimmed = clause.trim();
            if (trimmed.length() < 3) continue;

            // Nếu mệnh đề là câu hỏi xác minh VERIFY (đúng không / phải không) cho 1 cá nhân -> không tạo điều kiện lọc
            if (trimmed.matches("(?i).*(?:\\s|^)(?:đúng không|phải không|có phải|đúng chưa)(?:\\s|[?!.]|$).*")
                    && seedSpec != null && (seedSpec.type() == SeedType.SELF || seedSpec.type() == SeedType.NAMED_USER || seedSpec.type() == SeedType.CONTEXT_USER)
                    && (steps == null || steps.isEmpty())) {
                continue;
            }

            // Nếu mệnh đề là mệnh đề xếp hạng cực trị (MAX / MIN) -> xử lý ở ProjectionClause, không biến thành điều kiện lọc cứng
            if (MAX_CUE_PATTERN.matcher(trimmed).find() || MIN_CUE_PATTERN.matcher(trimmed).find()) {
                continue;
            }

            // Loại bỏ các cụm vị trí gây nhiễu, đại từ ngữ cảnh, tên Seed, số lượng và từ đệm so sánh/thời gian để vector điều kiện hội tụ chính xác
            String cleanedForVec = DISTRACTOR_LOC_PATTERN.matcher(trimmed).replaceAll(" ");
            cleanedForVec = CONTEXT_USER_PATTERN.matcher(cleanedForVec).replaceAll(" ");
            cleanedForVec = CONTEXT_DEPT_PATTERN.matcher(cleanedForVec).replaceAll(" ");
            cleanedForVec = CONTEXT_BRANCH_PATTERN.matcher(cleanedForVec).replaceAll(" ");
            if (seedSpec != null && seedSpec.nameFilter() != null) {
                cleanedForVec = cleanedForVec.replaceAll("(?iu)" + Pattern.quote(seedSpec.nameFilter()), " ");
            }
            cleanedForVec = cleanedForVec
                    .replaceAll("(?iu)(?:\\s|^)(?:thế|vậy|nhân viên|cấp dưới|trưởng phòng|quản lý|đồng nghiệp|của|ở|tại|trong|thuộc|tháng này|năm nay|hôm nay|sáng nay|không)(?=\\s|[?!.,;:]|$)", " ")
                    .replaceAll("\\b\\d+(?:[.,]\\d+)?\\b", " ")
                    .replaceAll("[?!.,;:]+", " ")
                    .replaceAll("\\s+", " ")
                    .trim();
            if (cleanedForVec.length() < 2) {
                cleanedForVec = trimmed;
            }

            float[] clauseVec = embeddingClient.embedQuery(cleanedForVec);
            boolean isNegated = trimmed.matches("(?iu).*(?:\\s|^)(?:chưa|chưa từng|không phải|không có|chua|chua tung|khong phai|khong co)(?:\\s|$).*");

            double simLate = cosine(clauseVec, vecCondLate);
            double simNotCheckedIn = cosine(clauseVec, vecCondNotCheckedIn);
            double simOnTime = cosine(clauseVec, vecCondOnTime);
            double simSchedule = cosine(clauseVec, vecCondSchedule);
            double simLeaveDays = cosine(clauseVec, vecCondLeaveDays);
            double simLeaveReq = cosine(clauseVec, vecCondLeaveReq);
            double simSalary = cosine(clauseVec, vecCondSalary);
            double simAdj = cosine(clauseVec, vecCondAdjustment);

            double maxSim = Math.max(simLate, Math.max(simNotCheckedIn, Math.max(simOnTime,
                    Math.max(simSchedule, Math.max(simLeaveDays, Math.max(simLeaveReq,
                            Math.max(simSalary, simAdj)))))));

            if (maxSim < 0.20) {
                continue;
            }

            // 1. ATTENDANCE DOMAIN
            TimeWindow attTimeWindow = extractTimeWindow(trimmed.isEmpty() ? rawQuery : trimmed);
            if (maxSim == simLate) {
                if (!trimmed.matches("(?iu).*(?:đi muộn|đi trễ|di muon|di tre|muộn|trễ).*")) {
                    continue;
                }
                String cleanClause = DISTRACTOR_LOC_PATTERN.matcher(trimmed).replaceAll(" ");
                Matcher unitMatcher = LATE_COUNT_UNIT_PATTERN.matcher(cleanClause);
                Matcher numMatcher = NUMBER_PATTERN.matcher(cleanClause);
                String matchedNumber = null;
                if (unitMatcher.find()) {
                    matchedNumber = unitMatcher.group(1);
                } else if (numMatcher.find()) {
                    matchedNumber = numMatcher.group(1);
                }
                if (matchedNumber != null) {
                    try {
                        double count = Double.parseDouble(matchedNumber.replace(",", "."));
                        predicates.add(new ConditionNode.AtomicPredicateNode(
                                AttributeKey.MONTHLY_LATE_COUNT,
                                ComparisonOp.GT,
                                count,
                                new TimeWindow("MONTH", LocalDate.now(), null)
                        ));
                    } catch (Exception ignored) {
                        predicates.add(new ConditionNode.AtomicPredicateNode(
                                AttributeKey.CHECKIN_STATUS,
                                ComparisonOp.EQ,
                                AttendanceStatus.LATE.name(),
                                attTimeWindow
                        ));
                    }
                } else {
                    predicates.add(new ConditionNode.AtomicPredicateNode(
                            AttributeKey.CHECKIN_STATUS,
                            ComparisonOp.EQ,
                            AttendanceStatus.LATE.name(),
                            attTimeWindow
                    ));
                }
                continue;
            }
            if (maxSim == simNotCheckedIn) {
                if (!trimmed.matches("(?iu).*(?:chưa chấm công|chưa điểm danh|chưa check|chua cham cong|chua diem danh|chua check).*")) {
                    continue;
                }
                predicates.add(new ConditionNode.AtomicPredicateNode(
                        AttributeKey.CHECKIN_STATUS,
                        ComparisonOp.IS_EMPTY,
                        null,
                        attTimeWindow
                ));
                continue;
            }
            if (maxSim == simOnTime && simOnTime > 0.30) {
                if (!trimmed.matches("(?iu).*(?:đúng giờ|dung gio|chuẩn giờ|chuan gio).*")) {
                    continue;
                }
                predicates.add(new ConditionNode.AtomicPredicateNode(
                        AttributeKey.CHECKIN_STATUS,
                        ComparisonOp.EQ,
                        AttendanceStatus.ON_TIME.name(),
                        attTimeWindow
                ));
                continue;
            }

            // 2. SCHEDULE DOMAIN
            if (maxSim == simSchedule) {
                if (!trimmed.matches("(?iu).*(?:ca\\s+(?:sáng|chiều|tối|đêm|hành chính|làm)|lịch làm|phân ca).*")) {
                    continue;
                }
                String shiftName = "Ca hành chính";
                if (trimmed.matches("(?i).*ca sáng.*")) shiftName = "Ca sáng";
                else if (trimmed.matches("(?i).*ca chiều.*")) shiftName = "Ca chiều";
                else if (trimmed.matches("(?i).*ca tối.*|.*ca đêm.*")) shiftName = "Ca tối";

                predicates.add(new ConditionNode.AtomicPredicateNode(
                        AttributeKey.ASSIGNED_SHIFT,
                        ComparisonOp.EQ,
                        shiftName,
                        new TimeWindow("TODAY", LocalDate.now(), null)
                ));
                continue;
            }

            // 3. LEAVE DOMAIN
            if (maxSim == simLeaveDays) {
                String cleanClause = DISTRACTOR_LOC_PATTERN.matcher(trimmed).replaceAll(" ");
                Matcher unitMatcher = LEAVE_DAYS_UNIT_PATTERN.matcher(cleanClause);
                Matcher numMatcher = NUMBER_PATTERN.matcher(cleanClause);
                String matchedDays = null;
                if (unitMatcher.find()) {
                    matchedDays = unitMatcher.group(1);
                } else if (numMatcher.find()) {
                    matchedDays = numMatcher.group(1);
                }
                if (matchedDays != null) {
                    try {
                        double days = Double.parseDouble(matchedDays.replace(",", "."));
                        ComparisonOp op = trimmed.matches("(?i).*dưới|nhỏ hơn|<.*") ? ComparisonOp.LT : ComparisonOp.GT;
                        predicates.add(new ConditionNode.AtomicPredicateNode(
                                AttributeKey.LEAVE_BALANCE,
                                op,
                                days,
                                null
                        ));
                    } catch (Exception ignored) {
                        predicates.add(new ConditionNode.AtomicPredicateNode(
                                AttributeKey.LEAVE_BALANCE,
                                ComparisonOp.GT,
                                0.0,
                                null
                        ));
                    }
                } else if (trimmed.matches("(?i).*hết phép|không còn phép.*")) {
                    predicates.add(new ConditionNode.AtomicPredicateNode(
                            AttributeKey.LEAVE_BALANCE,
                            ComparisonOp.LTE,
                            0.0,
                            null
                    ));
                } else {
                    predicates.add(new ConditionNode.AtomicPredicateNode(
                            AttributeKey.LEAVE_BALANCE,
                            ComparisonOp.GT,
                            0.0,
                            null
                    ));
                }
                continue;
            }
            if (maxSim == simLeaveReq) {
                // Động từ trong mệnh đề điều kiện phải đi kèm ngữ nghĩa nghỉ phép/vắng mặt
                boolean hasLeaveSemantics = trimmed.matches("(?iu).*(?:nghỉ|nghi|phép|phep|vắng|vang).*");
                if (!hasLeaveSemantics) {
                    continue;
                }
                ComparisonOp op = isNegated ? ComparisonOp.IS_EMPTY : ComparisonOp.IS_NOT_EMPTY;
                predicates.add(new ConditionNode.AtomicPredicateNode(
                        AttributeKey.LEAVE_REQUESTS,
                        op,
                        null,
                        null
                ));
                continue;
            }

            // 4. PAYROLL DOMAIN
            if (maxSim == simSalary) {
                BigDecimal amount = extractMoneyAmount(trimmed);
                if (amount != null) {
                    ComparisonOp op = trimmed.matches("(?i).*dưới|nhỏ hơn|<.*") ? ComparisonOp.LT : ComparisonOp.GT;
                    predicates.add(new ConditionNode.AtomicPredicateNode(
                            AttributeKey.BASE_SALARY,
                            op,
                            amount.doubleValue(),
                            null
                    ));
                } else {
                    predicates.add(new ConditionNode.AtomicPredicateNode(
                            AttributeKey.BASE_SALARY,
                            ComparisonOp.IS_NOT_EMPTY,
                            null,
                            null
                    ));
                }
                continue;
            }

            // 5. ADJUSTMENT DOMAIN
            if (maxSim == simAdj) {
                ComparisonOp op = isNegated ? ComparisonOp.IS_EMPTY : ComparisonOp.IS_NOT_EMPTY;
                predicates.add(new ConditionNode.AtomicPredicateNode(
                        AttributeKey.ADJUSTMENT_REQUESTS,
                        op,
                        null,
                        null
                ));
            }
        }

        if (predicates.isEmpty()) {
            return null;
        }
        if (predicates.size() == 1) {
            return predicates.get(0);
        }
        return new ConditionNode.LogicalGroupNode(groupOp, predicates);
    }

    /**
     * Hỗ trợ Multi-Projection, toán tử xếp hạng cực trị (MAX / MIN / TOP_N),
     * kế thừa thuộc tính cho câu hỏi lược giản nối tiếp ("Còn Nguyễn Văn B thì sao?")
     * và trích xuất claimedValue cho QueryOp.VERIFY.
     */
    private List<ProjectionClause> detectProjections(String rawQuery, float[] queryVec, SeedSpec seedSpec, User currentUser) {
        List<ProjectionClause> projections = new ArrayList<>();

        // 1. Kiểm tra câu hỏi lược giản nối tiếp (Elliptical Follow-up): "Còn Nguyễn Văn B thì sao?", "Thế còn người đó?"
        if (ELLIPTICAL_PATTERN.matcher(rawQuery).matches() && conversationEntityMemory != null && currentUser != null) {
            String stripped = rawQuery;
            if (seedSpec != null && seedSpec.nameFilter() != null) {
                stripped = stripped.replaceAll("(?iu)" + Pattern.quote(seedSpec.nameFilter()), " ");
            }
            stripped = CONTEXT_USER_PATTERN.matcher(stripped).replaceAll(" ");
            stripped = CONTEXT_DEPT_PATTERN.matcher(stripped).replaceAll(" ");
            stripped = CONTEXT_BRANCH_PATTERN.matcher(stripped).replaceAll(" ");
            stripped = stripped.replaceAll("(?iu)(?:^|\\s+)(?:thế còn|vậy còn|còn|thì sao|thế nào|ra sao|như thế nào|the con|vay con|con|thi sao|the nao)(?=\\s|[?!.,;:]|$)", " ")
                    .replaceAll("[?!.,;:]+", " ")
                    .trim();

            boolean hasExplicitAttribute = false;
            if (stripped.length() >= 3) {
                float[] strippedVec = embeddingClient.embedQuery(stripped);
                double maxSim = getMaxAttributeSimilarity(strippedVec);
                hasExplicitAttribute = (maxSim >= 0.25);
            }

            if (!hasExplicitAttribute) {
                var snapOpt = conversationEntityMemory.getSnapshot(currentUser.getId());
                if (snapOpt.isPresent() && !snapOpt.get().projections().isEmpty()) {
                    return new ArrayList<>(snapOpt.get().projections());
                }
            }
        }

        QueryOp globalOp = detectQueryOp(queryVec);
        boolean hasExplicitListCue = rawQuery.matches("(?iu).*(?:danh sách|liệt kê|những ai|nhung ai|danh sach|liet ke|các ai).*");
        boolean hasExplicitCountCue = rawQuery.matches("(?iu).*(?:bao nhiêu|mấy|số lượng|tổng số|đếm|bao nhieu|may|so luong|tong so|dem).*");
        if (globalOp == QueryOp.COUNT && !hasExplicitCountCue) {
            globalOp = QueryOp.ASK;
        }
        if (seedSpec != null && (seedSpec.origin() == SeedOrigin.SELF || seedSpec.origin() == SeedOrigin.EXPLICIT_NAME || seedSpec.origin() == SeedOrigin.CONVERSATION_CONTEXT)) {
            if (globalOp == QueryOp.LIST && !hasExplicitListCue) {
                globalOp = QueryOp.ASK;
            }
        }
        int globalTopLimit = extractTopLimit(rawQuery);

        // Phân tách câu hỏi theo liên từ để tìm các vế chiếu
        String[] parts = rawQuery.split("(?i)\\s+(?:và|hoặc|đồng thời|cùng với|với lại)\\s+");

        for (String part : parts) {
            String trimmed = part.trim();
            if (trimmed.length() < 3) continue;

            boolean isMax = MAX_CUE_PATTERN.matcher(trimmed).find();
            boolean isMin = !isMax && MIN_CUE_PATTERN.matcher(trimmed).find();

            if (isMax || isMin) {
                QueryOp extOp = isMax ? QueryOp.MAX : QueryOp.MIN;
                int topLimit = extractTopLimit(trimmed);
                if (topLimit == 1 && globalTopLimit > 1) {
                    topLimit = globalTopLimit;
                }
                AttributeKey extAttr = detectExtremumAttribute(trimmed);
                TimeWindow extWindow = resolveExtremumTimeWindow(extAttr, trimmed);
                projections.add(new ProjectionClause(extAttr, extOp, null, extWindow, topLimit));
                continue;
            }

            float[] partVec = embeddingClient.embedQuery(trimmed);
            boolean asksCheckIn = EXPLICIT_CHECKIN.matcher(trimmed).find();
            boolean asksCheckOut = EXPLICIT_CHECKOUT.matcher(trimmed).find();
            boolean asksSchedule = trimmed.matches("(?iu).*(?:lịch|lich|ca làm việc|ca lam viec|phân ca|phan ca).*")
                    && !trimmed.matches("(?iu).*(?:phép|nghỉ phép|phep|nghi phep|đơn|don).*");
            AttributeKey attr;
            if (asksCheckIn != asksCheckOut) {
                attr = asksCheckIn ? AttributeKey.CHECKIN_TIME : AttributeKey.CHECKOUT_TIME;
            } else if (asksSchedule) {
                attr = AttributeKey.ASSIGNED_SHIFT;
            } else {
                attr = detectAttributeForKey(partVec);
            }

            QueryOp clauseOp = globalOp;
            Object claimedValue = null;

            // Kiểm tra xem vế này có phải là câu hỏi xác minh VERIFY không
            boolean isVerifyClause = trimmed.matches("(?i).*(?:\\s|^)(?:đúng không|phải không|có phải|đúng chưa)(?:\\s|[?!.]|$).*");
            if (isVerifyClause) {
                clauseOp = QueryOp.VERIFY;
                claimedValue = extractClaimedValue(trimmed, attr);
            }

            TimeWindow projWindow = extractTimeWindow(trimmed.isEmpty() ? rawQuery : trimmed);
            projections.add(new ProjectionClause(attr, clauseOp, claimedValue, projWindow));
        }

        if (projections.isEmpty()) {
            projections.add(new ProjectionClause(AttributeKey.USER_FULL_NAME, globalOp, null, null));
        }

        return projections;
    }

    private int extractTopLimit(String text) {
        if (text == null) return 1;
        Matcher m1 = TOP_N_PATTERN_1.matcher(text);
        if (m1.find()) {
            try {
                int n = Integer.parseInt(m1.group(1));
                return Math.max(1, Math.min(20, n));
            } catch (NumberFormatException ignored) {}
        }
        Matcher m2 = TOP_N_PATTERN_2.matcher(text);
        if (m2.find()) {
            try {
                int n = Integer.parseInt(m2.group(1));
                return Math.max(1, Math.min(20, n));
            } catch (NumberFormatException ignored) {}
        }
        return 1;
    }

    private static final List<AttributeKey> RANKABLE_ATTRIBUTES = List.of(
            AttributeKey.BASE_SALARY,
            AttributeKey.LEAVE_BALANCE,
            AttributeKey.MONTHLY_LATE_COUNT,
            AttributeKey.MONTHLY_WORKING_DAYS,
            AttributeKey.CHECKIN_TIME,
            AttributeKey.CHECKOUT_TIME
    );

    private AttributeKey detectExtremumAttribute(String clause) {
        String cleaned = MAX_CUE_PATTERN.matcher(clause).replaceAll(" ");
        cleaned = MIN_CUE_PATTERN.matcher(cleaned).replaceAll(" ");
        cleaned = TOP_N_PATTERN_1.matcher(cleaned).replaceAll(" ");
        cleaned = TOP_N_PATTERN_2.matcher(cleaned).replaceAll(" ");
        cleaned = CONTEXT_DEPT_PATTERN.matcher(cleaned).replaceAll(" ");
        cleaned = CONTEXT_BRANCH_PATTERN.matcher(cleaned).replaceAll(" ");
        cleaned = CONTEXT_USER_PATTERN.matcher(cleaned).replaceAll(" ");
        cleaned = cleaned
                .replaceAll("(?iu)(?:\\s|^)(?:trong|ở|tại|thuộc|của|phòng|ban|bộ phận|chi nhánh|ai|những ai|người nào|nhân viên nào|nhân sự nào|có|là|tháng này|năm nay|công ty|toàn công ty|trong|o|tai|thuoc|cua|phong|bo phan|chi nhanh|nguoi nao|nhan vien nao|co|la|thang nay|nam nay)(?=\\s|[?!.,;:]|$)", " ")
                .replaceAll("[?!.,;:]+", " ")
                .replaceAll("\\s+", " ")
                .trim();

        float[] vec = embeddingClient.embedQuery(cleaned.isEmpty() ? clause : cleaned);
        AttributeKey bestRankable = AttributeKey.MONTHLY_LATE_COUNT;
        double bestSim = -1.0;

        for (AttributeKey candidate : RANKABLE_ATTRIBUTES) {
            double simAccent = cosine(vec, attributeVectors.get(candidate));
            double simNoAccent = attributeVectorsNoAccent != null ? cosine(vec, attributeVectorsNoAccent.get(candidate)) : 0.0;
            double sim = Math.max(simAccent, simNoAccent);
            if (sim > bestSim) {
                bestSim = sim;
                bestRankable = candidate;
            }
        }

        // Nếu mệnh đề có nhắc tới hôm nay/sáng nay kèm muộn/sớm thì ưu tiên CHECKIN_TIME
        float[] fullVec = embeddingClient.embedQuery(clause);
        double simCheckIn = Math.max(
                cosine(fullVec, attributeVectors.get(AttributeKey.CHECKIN_TIME)),
                attributeVectorsNoAccent != null ? cosine(fullVec, attributeVectorsNoAccent.get(AttributeKey.CHECKIN_TIME)) : 0.0
        );
        if (bestRankable == AttributeKey.MONTHLY_LATE_COUNT && simCheckIn > bestSim) {
            return AttributeKey.CHECKIN_TIME;
        }

        return bestRankable;
    }

    private TimeWindow resolveExtremumTimeWindow(AttributeKey attr, String clause) {
        if (attr == AttributeKey.MONTHLY_LATE_COUNT || attr == AttributeKey.MONTHLY_WORKING_DAYS) {
            return new TimeWindow("MONTH", LocalDate.now(), null);
        }
        if (attr == AttributeKey.CHECKIN_TIME || attr == AttributeKey.CHECKOUT_TIME) {
            return extractTimeWindow(clause);
        }
        return null;
    }

    public TimeWindow extractTimeWindow(String text) {
        if (text == null || text.isBlank()) return TimeWindow.today();
        String lower = text.toLowerCase(Locale.ROOT);

        // 0. Tuần này / Tuần sau / Tuần trước
        if (lower.matches("(?iu).*(?:\\s|^)(?:tuần này|tuan nay|trong tuần này|trong tuan nay|tuần hiện tại)(?:\\s|[?!.,;:]|$).*")) {
            return TimeWindow.thisWeek();
        }
        if (lower.matches("(?iu).*(?:\\s|^)(?:tuần sau|tuan sau|tuần tới|tuan toi|tuần kế tiếp)(?:\\s|[?!.,;:]|$).*")) {
            return TimeWindow.nextWeek();
        }
        if (lower.matches("(?iu).*(?:\\s|^)(?:tuần trước|tuan truoc|tuần vừa rồi)(?:\\s|[?!.,;:]|$).*")) {
            return TimeWindow.lastWeek();
        }

        // 1. Hôm qua
        if (lower.matches("(?iu).*(?:\\s|^)(?:hôm qua|hom qua|ngay hom qua|ngày hôm qua)(?:\\s|[?!.,;:]|$).*")) {
            return TimeWindow.yesterday();
        }
        // 2. Ngày mai
        if (lower.matches("(?iu).*(?:\\s|^)(?:ngày mai|ngay mai|sáng mai|chiều mai|toi mai|tối mai)(?:\\s|[?!.,;:]|$).*")) {
            return TimeWindow.tomorrow();
        }

        // 3a. Dải ngày cụ thể: "từ ngày 01/11 đến ngày 08/11/2026", "từ 01/11 đến 08/11/2026", "01/11/2026 - 08/11/2026"
        Matcher rangeMatcher = Pattern.compile("(?iu)(?:từ|tu)?\\s*(?:ngày|ngay)?\\s*(\\d{1,2})[/-](\\d{1,2})(?:[/-](\\d{4}))?\\s*(?:đến|den|tới|toi|-)\\s*(?:ngày|ngay)?\\s*(\\d{1,2})[/-](\\d{1,2})(?:[/-](\\d{4}))?").matcher(text);
        if (rangeMatcher.find()) {
            try {
                int day1 = Integer.parseInt(rangeMatcher.group(1));
                int month1 = Integer.parseInt(rangeMatcher.group(2));
                int day2 = Integer.parseInt(rangeMatcher.group(4));
                int month2 = Integer.parseInt(rangeMatcher.group(5));
                int year2 = rangeMatcher.group(6) != null ? Integer.parseInt(rangeMatcher.group(6)) : LocalDate.now().getYear();
                int year1 = rangeMatcher.group(3) != null ? Integer.parseInt(rangeMatcher.group(3)) : year2;
                LocalDate d1 = LocalDate.of(year1, month1, day1);
                LocalDate d2 = LocalDate.of(year2, month2, day2);
                if (d1.isAfter(d2)) {
                    LocalDate tmp = d1; d1 = d2; d2 = tmp;
                }
                return TimeWindow.range("RANGE", d1, d2);
            } catch (Exception ignored) {}
        }

        // 3b. Ngày cụ thể (dd/MM/yyyy hoặc dd/MM hoặc dd-MM)
        Matcher dateMatcher = Pattern.compile("(?i)(?:ngày|ngay)\\s+(\\d{1,2})[/-](\\d{1,2})(?:[/-](\\d{4}))?").matcher(text);
        if (dateMatcher.find()) {
            try {
                int day = Integer.parseInt(dateMatcher.group(1));
                int month = Integer.parseInt(dateMatcher.group(2));
                int year = dateMatcher.group(3) != null ? Integer.parseInt(dateMatcher.group(3)) : LocalDate.now().getYear();
                return TimeWindow.at(LocalDate.of(year, month, day), null);
            } catch (Exception ignored) {}
        }
        // 4. Tháng
        if (lower.matches("(?iu).*(?:\\s|^)(?:tháng này|thang nay|trong tháng)(?:\\s|[?!.,;:]|$).*")) {
            return TimeWindow.thisMonth();
        }
        Matcher monthMatcher = Pattern.compile("(?i)(?:tháng|thang)\\s+(\\d{1,2})(?:[/-](\\d{4}))?").matcher(text);
        if (monthMatcher.find()) {
            try {
                int month = Integer.parseInt(monthMatcher.group(1));
                int year = monthMatcher.group(2) != null ? Integer.parseInt(monthMatcher.group(2)) : LocalDate.now().getYear();
                return new TimeWindow("MONTH", LocalDate.of(year, month, 1), null);
            } catch (Exception ignored) {}
        }
        return TimeWindow.today();
    }

    private double getMaxAttributeSimilarity(float[] vec) {
        double maxSim = -1.0;
        for (Map.Entry<AttributeKey, float[]> entry : attributeVectors.entrySet()) {
            double simAccent = cosine(vec, entry.getValue());
            double simNoAccent = attributeVectorsNoAccent != null ? cosine(vec, attributeVectorsNoAccent.get(entry.getKey())) : 0.0;
            double sim = Math.max(simAccent, simNoAccent);
            if (sim > maxSim) {
                maxSim = sim;
            }
        }
        return maxSim;
    }

    private Object extractClaimedValue(String text, AttributeKey attr) {
        if (attr == AttributeKey.BASE_SALARY) {
            BigDecimal money = extractMoneyAmount(text);
            if (money != null) return money.doubleValue();
        }

        if (attr == AttributeKey.CHECKIN_TIME || attr == AttributeKey.CHECKOUT_TIME || attr == AttributeKey.SHIFT_STANDARD_HOURS) {
            Matcher timeMatcher = TIME_PATTERN.matcher(text);
            if (timeMatcher.find()) {
                try {
                    int hour = Integer.parseInt(timeMatcher.group(1));
                    int minute = timeMatcher.group(2) != null ? Integer.parseInt(timeMatcher.group(2)) : 0;
                    return LocalTime.of(hour, minute);
                } catch (Exception ignored) {}
            }
        }

        if (attr == AttributeKey.LEAVE_BALANCE || attr == AttributeKey.MONTHLY_LATE_COUNT || attr == AttributeKey.MONTHLY_WORKING_DAYS) {
            Matcher numMatcher = NUMBER_PATTERN.matcher(text);
            if (numMatcher.find()) {
                try {
                    return Double.parseDouble(numMatcher.group(1).replace(",", "."));
                } catch (Exception ignored) {}
            }
        }

        return null;
    }

    private BigDecimal extractMoneyAmount(String text) {
        Matcher milMatcher = MONEY_MILLION_PATTERN.matcher(text);
        if (milMatcher.find()) {
            try {
                double val = Double.parseDouble(milMatcher.group(1).replace(",", "."));
                return BigDecimal.valueOf((long) (val * 1_000_000));
            } catch (Exception ignored) {}
        }

        Matcher rawMatcher = MONEY_RAW_PATTERN.matcher(text);
        if (rawMatcher.find()) {
            try {
                String clean = rawMatcher.group(1).replace(".", "").replace(",", "");
                return new BigDecimal(clean);
            } catch (Exception ignored) {}
        }
        return null;
    }

    private QueryOp detectQueryOp(float[] queryVec) {
        double simCount = cosine(queryVec, vecOpCount);
        double simList = cosine(queryVec, vecOpList);
        double simVerify = cosine(queryVec, vecOpVerify);

        if (simCount > 0.35 && simCount > simList && simCount > simVerify) {
            return QueryOp.COUNT;
        }
        if (simList > 0.35 && simList > simCount) {
            return QueryOp.LIST;
        }
        if (simVerify > 0.35) {
            return QueryOp.VERIFY;
        }
        return QueryOp.ASK;
    }

    private AttributeKey detectAttributeForKey(float[] vec) {
        AttributeKey bestKey = AttributeKey.USER_FULL_NAME;
        double maxSim = -1.0;

        for (Map.Entry<AttributeKey, float[]> entry : attributeVectors.entrySet()) {
            double simAccent = cosine(vec, entry.getValue());
            double simNoAccent = attributeVectorsNoAccent != null ? cosine(vec, attributeVectorsNoAccent.get(entry.getKey())) : 0.0;
            double sim = Math.max(simAccent, simNoAccent);
            if (sim > maxSim) {
                maxSim = sim;
                bestKey = entry.getKey();
            }
        }
        return bestKey;
    }

    private double cosine(float[] v1, float[] v2) {
        if (v1 == null || v2 == null || v1.length == 0 || v2.length == 0) return 0.0;
        int len = Math.min(v1.length, v2.length);
        double dot = 0.0, n1 = 0.0, n2 = 0.0;
        for (int i = 0; i < len; i++) {
            dot += v1[i] * v2[i];
            n1 += v1[i] * v1[i];
            n2 += v2[i] * v2[i];
        }
        if (n1 <= 0.0 || n2 <= 0.0) return 0.0;
        return dot / (Math.sqrt(n1) * Math.sqrt(n2));
    }

    private String stripAccents(String s) {
        if (s == null) return "";
        String normalized = Normalizer.normalize(s, Normalizer.Form.NFD);
        return DIACRITICS.matcher(normalized).replaceAll("").replace('đ', 'd').replace('Đ', 'D');
    }
}

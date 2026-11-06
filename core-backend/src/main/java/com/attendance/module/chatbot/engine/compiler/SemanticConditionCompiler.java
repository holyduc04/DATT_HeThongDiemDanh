package com.attendance.module.chatbot.engine.compiler;

import com.attendance.enums.AttendanceStatus;
import com.attendance.module.auth.model.Branch;
import com.attendance.module.auth.model.Department;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.BranchRepository;
import com.attendance.module.auth.repository.DepartmentRepository;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.chatbot.engine.model.*;
import com.attendance.module.chatbot.service.client.EmbeddingClient;
import com.attendance.module.chatbot.service.client.EmbeddingClientFactory;
import com.attendance.module.chatbot.service.client.GeminiChatClient;
import com.attendance.module.chatbot.service.client.MockEmbeddingClient;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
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
    private final GeminiChatClient geminiChatClient;
    private final ObjectMapper objectMapper;
    private final UserRepository userRepository;
    private final DepartmentRepository departmentRepository;
    private final BranchRepository branchRepository;

    private static final Pattern DIACRITICS = Pattern.compile("\\p{InCombiningDiacriticalMarks}+");
    private static final Pattern MONEY_MILLION_PATTERN = Pattern.compile("(?iu)(\\d+(?:[.,]\\d+)?)\\s*(?:triệu|trieu|tr|m|củ|cu)\\b");
    private static final Pattern MONEY_RAW_PATTERN = Pattern.compile("(?iu)(\\d{1,3}(?:[.,]\\d{3})+)\\s*(?:vnđ|vnd|đ|d)?\\b");
    private static final Pattern TIME_PATTERN = Pattern.compile("(?iu)\\b(\\d{1,2})(?:[h:](?:(\\d{1,2}))?)\\b");
    private static final Pattern LATE_COUNT_UNIT_PATTERN = Pattern.compile("(?iu)\\b(\\d+(?:[.,]\\d+)?)\\s*(?:lần|lan|buổi|buoi)\\b");
    private static final Pattern LEAVE_DAYS_UNIT_PATTERN = Pattern.compile("(?iu)\\b(\\d+(?:[.,]\\d+)?)\\s*(?:ngày|ngay|buổi|buoi|phép|phep)\\b");
    private static final Pattern DISTRACTOR_LOC_PATTERN = Pattern.compile("(?iu)\\b(?:tầng|tang|lầu|lau|khu|tòa|toa|nhà|nha|quận|quan|phường|phuong|đường|duong|ngõ|ngo|hẻm|hem|số|so)\\s*[a-zA-Z]*\\d+[a-zA-Z0-9-]*\\b");
    private static final Pattern NUMBER_PATTERN = Pattern.compile("(?iu)\\b(\\d+(?:[.,]\\d+)?)\\s*(?:lần|ngày|người|h|tiếng)?\\b");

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
    private static final String ANCHOR_COND_LEAVE_REQ = "đơn xin nghỉ phép đơn nghỉ việc riêng có đơn nghỉ";
    private static final String ANCHOR_COND_SALARY = "mức lương cơ bản tiền lương lương triệu thu nhập thực nhận triệu vnđ";
    private static final String ANCHOR_COND_ADJUSTMENT = "đơn giải trình chấm công bổ sung công quên check-in giải trình";

    private volatile Map<AttributeKey, float[]> attributeVectors;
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

    @Autowired
    public SemanticConditionCompiler(
            @Autowired(required = false) EmbeddingClientFactory embeddingClientFactory,
            @Autowired(required = false) GeminiChatClient geminiChatClient,
            ObjectMapper objectMapper,
            UserRepository userRepository,
            DepartmentRepository departmentRepository,
            BranchRepository branchRepository) {
        this.embeddingClient = (embeddingClientFactory != null) ? embeddingClientFactory.getClient() : new MockEmbeddingClient();
        this.geminiChatClient = geminiChatClient;
        this.objectMapper = (objectMapper != null) ? objectMapper : new ObjectMapper();
        this.userRepository = userRepository;
        this.departmentRepository = departmentRepository;
        this.branchRepository = branchRepository;
    }

    public StructuredQueryPlan compile(String rawQuery, User currentUser) {
        if (rawQuery == null || rawQuery.isBlank()) {
            return new StructuredQueryPlan(
                    "",
                    new SubjectPipeline(new SeedSpec(SeedType.SELF, null), List.of()),
                    null,
                    List.of(new ProjectionClause(AttributeKey.USER_FULL_NAME, QueryOp.ASK, null, null))
            );
        }

        // Tầng 1: Nếu Gemini LLM có sẵn, thử parse structured JSON NLU
        if (geminiChatClient != null && geminiChatClient.isAvailable()) {
            StructuredQueryPlan planFromGemini = tryCompileWithGemini(rawQuery);
            if (planFromGemini != null) {
                return planFromGemini;
            }
        }

        // Tầng 2: Semantic Vector Parser
        return compileWithVectorNlu(rawQuery, currentUser);
    }

    private StructuredQueryPlan tryCompileWithGemini(String rawQuery) {
        try {
            String systemInstruction = """
                    Bạn là Semantic Query Plan Compiler cho hệ thống quản trị nhân sự và chấm công.
                    Phân tích câu hỏi của người dùng và dịch sang định dạng JSON theo schema:
                    {
                      "seedType": "SELF" | "NAMED_USER" | "NAMED_DEPARTMENT" | "NAMED_BRANCH" | "MY_AUTHORIZED_SCOPE" | "ALL_TENANT",
                      "seedName": string hoặc null,
                      "pipelineSteps": ["MANAGER_OF" | "SUBORDINATES_OF" | "DEPARTMENT_OF" | "BRANCH_OF" | "DEPARTMENTS_IN" | "MEMBERS_OF" | "COLLEAGUES_OF"],
                      "conditions": [
                        {
                          "attribute": "TODAY_CHECKIN_STATUS" | "CHECKIN_TIME" | "CHECKOUT_TIME" | "MONTHLY_LATE_COUNT" | "LEAVE_BALANCE" | "BASE_SALARY" | "ASSIGNED_SHIFT" | "LEAVE_REQUESTS" | "ADJUSTMENT_REQUESTS",
                          "operator": "EQ" | "NEQ" | "GT" | "GTE" | "LT" | "LTE" | "IS_EMPTY" | "IS_NOT_EMPTY",
                          "targetValue": string | number | null
                        }
                      ],
                      "conditionLogicalOp": "AND" | "OR",
                      "projections": [
                        {
                          "attribute": "TODAY_CHECKIN_STATUS" | "USER_FULL_NAME" | "LEAVE_BALANCE" | "USER_EMAIL" | "BASE_SALARY" | "CHECKIN_TIME" | "LINE_MANAGER",
                          "queryOp": "ASK" | "VERIFY" | "LIST" | "COUNT" | "ELIGIBILITY",
                          "claimedValue": string | number | null
                        }
                      ]
                    }
                    Chỉ trả về JSON thuần túy, không có markdown hoặc giải thích nào khác.
                    """;

            String response = geminiChatClient.generateResponse(systemInstruction, rawQuery);
            if (response != null && !response.isBlank()) {
                String cleanJson = response.trim();
                if (cleanJson.startsWith("```json")) {
                    cleanJson = cleanJson.substring(7);
                } else if (cleanJson.startsWith("```")) {
                    cleanJson = cleanJson.substring(3);
                }
                if (cleanJson.endsWith("```")) {
                    cleanJson = cleanJson.substring(0, cleanJson.length() - 3);
                }
                cleanJson = cleanJson.trim();

                JsonNode root = objectMapper.readTree(cleanJson);
                SeedType seedType = SeedType.valueOf(root.path("seedType").asText("SELF"));
                String seedName = root.path("seedName").isNull() ? null : root.path("seedName").asText(null);

                List<RelationOp> steps = new ArrayList<>();
                if (root.has("pipelineSteps") && root.get("pipelineSteps").isArray()) {
                    for (JsonNode stepNode : root.get("pipelineSteps")) {
                        steps.add(RelationOp.valueOf(stepNode.asText()));
                    }
                }

                ConditionNode conditionTree = null;
                if (root.has("conditions") && root.get("conditions").isArray() && !root.get("conditions").isEmpty()) {
                    List<ConditionNode> predicates = new ArrayList<>();
                    for (JsonNode cond : root.get("conditions")) {
                        AttributeKey attr = AttributeKey.valueOf(cond.path("attribute").asText("TODAY_CHECKIN_STATUS"));
                        ComparisonOp op = ComparisonOp.valueOf(cond.path("operator").asText("EQ"));
                        Object val = cond.has("targetValue") ? cond.get("targetValue").asText() : null;
                        predicates.add(new ConditionNode.AtomicPredicateNode(attr, op, val, null));
                    }
                    LogicalOp logicalOp = LogicalOp.valueOf(root.path("conditionLogicalOp").asText("AND"));
                    conditionTree = (predicates.size() == 1) ? predicates.get(0) : new ConditionNode.LogicalGroupNode(logicalOp, predicates);
                }

                List<ProjectionClause> projections = new ArrayList<>();
                if (root.has("projections") && root.get("projections").isArray()) {
                    for (JsonNode pNode : root.get("projections")) {
                        AttributeKey pAttr = AttributeKey.valueOf(pNode.path("attribute").asText("USER_FULL_NAME"));
                        QueryOp pOp = QueryOp.valueOf(pNode.path("queryOp").asText("ASK"));
                        Object claimedVal = pNode.has("claimedValue") && !pNode.get("claimedValue").isNull()
                                ? pNode.get("claimedValue").asText() : null;
                        projections.add(new ProjectionClause(pAttr, pOp, claimedVal, null));
                    }
                }
                if (projections.isEmpty()) {
                    projections.add(new ProjectionClause(AttributeKey.USER_FULL_NAME, QueryOp.ASK, null, null));
                }

                return new StructuredQueryPlan(
                        rawQuery,
                        new SubjectPipeline(new SeedSpec(seedType, seedName), steps),
                        conditionTree,
                        projections
                );
            }
        } catch (Exception e) {
            log.debug("Gemini NLU compile failed: {}, falling back to Vector Compiler", e.getMessage());
        }
        return null;
    }

    private synchronized void ensureVectors() {
        if (attributeVectors == null) {
            Map<AttributeKey, float[]> map = new EnumMap<>(AttributeKey.class);
            for (AttributeKey key : AttributeKey.values()) {
                map.put(key, embeddingClient.embedQuery(key.semanticDescription()));
            }
            this.attributeVectors = map;

            this.vecSelf = embeddingClient.embedQuery(ANCHOR_SELF);
            this.vecScope = embeddingClient.embedQuery(ANCHOR_SCOPE);
            this.vecAll = embeddingClient.embedQuery(ANCHOR_ALL);

            this.vecRelManager = embeddingClient.embedQuery(ANCHOR_REL_MANAGER);
            this.vecRelSubordinates = embeddingClient.embedQuery(ANCHOR_REL_SUBORDINATES);
            this.vecRelColleagues = embeddingClient.embedQuery(ANCHOR_REL_COLLEAGUES);
            this.vecRelDepartment = embeddingClient.embedQuery(ANCHOR_REL_DEPARTMENT);
            this.vecRelBranch = embeddingClient.embedQuery(ANCHOR_REL_BRANCH);
            this.vecRelDeptIn = embeddingClient.embedQuery(ANCHOR_REL_DEPT_IN);
            this.vecRelMembers = embeddingClient.embedQuery(ANCHOR_REL_MEMBERS);

            this.vecRelManagerNoAccent = embeddingClient.embedQuery(stripAccents(ANCHOR_REL_MANAGER));
            this.vecRelSubordinatesNoAccent = embeddingClient.embedQuery(stripAccents(ANCHOR_REL_SUBORDINATES));
            this.vecRelColleaguesNoAccent = embeddingClient.embedQuery(stripAccents(ANCHOR_REL_COLLEAGUES));
            this.vecRelDepartmentNoAccent = embeddingClient.embedQuery(stripAccents(ANCHOR_REL_DEPARTMENT));
            this.vecRelBranchNoAccent = embeddingClient.embedQuery(stripAccents(ANCHOR_REL_BRANCH));
            this.vecRelDeptInNoAccent = embeddingClient.embedQuery(stripAccents(ANCHOR_REL_DEPT_IN));
            this.vecRelMembersNoAccent = embeddingClient.embedQuery(stripAccents(ANCHOR_REL_MEMBERS));

            this.vecOpCount = embeddingClient.embedQuery(ANCHOR_OP_COUNT);
            this.vecOpList = embeddingClient.embedQuery(ANCHOR_OP_LIST);
            this.vecOpVerify = embeddingClient.embedQuery(ANCHOR_OP_VERIFY);

            this.vecCondLate = embeddingClient.embedQuery(ANCHOR_COND_LATE);
            this.vecCondNotCheckedIn = embeddingClient.embedQuery(ANCHOR_COND_NOT_CHECKED_IN);
            this.vecCondOnTime = embeddingClient.embedQuery(ANCHOR_COND_ON_TIME);
            this.vecCondSchedule = embeddingClient.embedQuery(ANCHOR_COND_SCHEDULE);
            this.vecCondLeaveDays = embeddingClient.embedQuery(ANCHOR_COND_LEAVE_DAYS);
            this.vecCondLeaveReq = embeddingClient.embedQuery(ANCHOR_COND_LEAVE_REQ);
            this.vecCondSalary = embeddingClient.embedQuery(ANCHOR_COND_SALARY);
            this.vecCondAdjustment = embeddingClient.embedQuery(ANCHOR_COND_ADJUSTMENT);
        }
    }

    private StructuredQueryPlan compileWithVectorNlu(String rawQuery, User currentUser) {
        ensureVectors();

        float[] queryVec = embeddingClient.embedQuery(rawQuery);

        // 1. Nhận diện Seed qua Fuzzy Entity DB Lookup và Vector Neo
        SeedSpec seedSpec = detectSeed(rawQuery, queryVec);

        // 2. Nhận diện chuỗi quan hệ bắc cầu RelationOp steps (hỗ trợ N bước nhảy duyệt từ phải sang trái)
        List<RelationOp> steps = detectRelationSteps(rawQuery, queryVec, seedSpec);

        // 3. Nhận diện Điều kiện lọc ConditionNode (đa mệnh đề AND, OR, NOT xuyên qua các Domain)
        ConditionNode conditionNode = detectConditions(rawQuery, seedSpec, steps);

        // 4. Nhận diện Multi-Projection và trích xuất claimedValue cho VERIFY
        List<ProjectionClause> projections = detectProjections(rawQuery, queryVec);

        return new StructuredQueryPlan(
                rawQuery,
                new SubjectPipeline(seedSpec, steps),
                conditionNode,
                projections
        );
    }

    private SeedSpec detectSeed(String rawQuery, float[] queryVec) {
        String normalizedQuery = stripAccents(rawQuery.toLowerCase());

        // A. Thử tìm tên User cụ thể trong DB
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

        // B. Thử tìm tên Department cụ thể trong DB
        if (departmentRepository != null) {
            List<Department> departments = departmentRepository.findAll();
            for (Department d : departments) {
                if (d.getDepartmentName() != null && d.getDepartmentName().length() >= 3) {
                    String normDept = stripAccents(d.getDepartmentName().toLowerCase());
                    if (normalizedQuery.contains(normDept)) {
                        return new SeedSpec(SeedType.NAMED_DEPARTMENT, d.getDepartmentName());
                    }
                }
            }
        }

        // C. Thử tìm tên Branch cụ thể trong DB
        if (branchRepository != null) {
            List<Branch> branches = branchRepository.findAll();
            for (Branch b : branches) {
                if (b.getBranchName() != null && b.getBranchName().length() >= 3) {
                    String normBranch = stripAccents(b.getBranchName().toLowerCase());
                    if (normalizedQuery.contains(normBranch)) {
                        return new SeedSpec(SeedType.NAMED_BRANCH, b.getBranchName());
                    }
                }
            }
        }

        // D. So sánh Vector Neo
        double simSelf = cosine(queryVec, vecSelf);
        double simScope = cosine(queryVec, vecScope);
        double simAll = cosine(queryVec, vecAll);

        if (simScope > 0.40 && simScope > simSelf && simScope > simAll) {
            return new SeedSpec(SeedType.MY_AUTHORIZED_SCOPE, null);
        }
        if (simAll > 0.40 && simAll > simSelf && simAll > simScope) {
            return new SeedSpec(SeedType.ALL_TENANT, null);
        }

        // Mặc định là SELF
        return new SeedSpec(SeedType.SELF, null);
    }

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
            if (seedIdx > 0 && seedIdx <= queryLower.length()) {
                prefixBeforeSeed = queryLower.substring(0, seedIdx);
            }
        } else if (seedSpec.type() == SeedType.SELF) {
            int selfIdx = queryLower.lastIndexOf("tôi");
            if (selfIdx < 0) selfIdx = queryLower.lastIndexOf("mình");
            if (selfIdx < 0) selfIdx = queryLower.lastIndexOf("em");
            if (selfIdx > 0) {
                prefixBeforeSeed = queryLower.substring(0, selfIdx);
            }
        }

        // Tách các phân đoạn quan hệ theo các giới từ tiếng Việt (hỗ trợ cả có dấu và không dấu)
        String[] rawSegments = prefixBeforeSeed.split("(?i)(?:\\s+|^)(?:của|cua|trong|thuộc|thuoc|ở|o|tại|tai)(?:\\s+|$)");
        List<String> segments = new ArrayList<>();
        for (String seg : rawSegments) {
            String s = seg.trim();
            if (s.length() >= 2) {
                segments.add(s);
            }
        }

        EntityType currentType = switch (seedSpec.type()) {
            case NAMED_DEPARTMENT -> EntityType.DEPARTMENT;
            case NAMED_BRANCH -> EntityType.BRANCH;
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
                if (matchedOp == RelationOp.MEMBERS_OF) {
                    // USER không có members, chèn DEPARTMENT_OF trước
                    steps.add(RelationOp.DEPARTMENT_OF);
                    steps.add(RelationOp.MEMBERS_OF);
                    currentType = EntityType.USER;
                } else if (matchedOp == RelationOp.DEPARTMENTS_IN) {
                    steps.add(RelationOp.BRANCH_OF);
                    steps.add(RelationOp.DEPARTMENTS_IN);
                    currentType = EntityType.DEPARTMENT;
                } else {
                    steps.add(matchedOp);
                    currentType = resolveNextType(matchedOp, currentType);
                }
            } else if (currentType == EntityType.DEPARTMENT) {
                if (matchedOp == RelationOp.MANAGER_OF) {
                    steps.add(RelationOp.MANAGER_OF);
                    currentType = EntityType.USER;
                } else if (matchedOp == RelationOp.MEMBERS_OF) {
                    steps.add(RelationOp.MEMBERS_OF);
                    currentType = EntityType.USER;
                } else if (matchedOp == RelationOp.BRANCH_OF) {
                    steps.add(RelationOp.BRANCH_OF);
                    currentType = EntityType.BRANCH;
                } else {
                    steps.add(matchedOp);
                    currentType = resolveNextType(matchedOp, currentType);
                }
            } else if (currentType == EntityType.BRANCH) {
                if (matchedOp == RelationOp.MANAGER_OF) {
                    steps.add(RelationOp.DEPARTMENTS_IN);
                    steps.add(RelationOp.MANAGER_OF);
                    currentType = EntityType.USER;
                } else {
                    steps.add(matchedOp);
                    currentType = resolveNextType(matchedOp, currentType);
                }
            }

            if (steps.size() >= SubjectPipeline.MAX_HOPS) {
                break;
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

        if (maxSim == simManager) return RelationOp.MANAGER_OF;
        if (maxSim == simSubordinates) return RelationOp.SUBORDINATES_OF;
        if (maxSim == simColleagues) return RelationOp.COLLEAGUES_OF;
        if (maxSim == simDept) return RelationOp.DEPARTMENT_OF;
        if (maxSim == simBranch) return RelationOp.BRANCH_OF;
        if (maxSim == simDeptIn) return RelationOp.DEPARTMENTS_IN;
        return RelationOp.MEMBERS_OF;
    }

    private EntityType resolveNextType(RelationOp op, EntityType current) {
        return switch (op) {
            case MANAGER_OF, SUBORDINATES_OF, COLLEAGUES_OF, MEMBERS_OF -> EntityType.USER;
            case DEPARTMENT_OF, DEPARTMENTS_IN -> EntityType.DEPARTMENT;
            case BRANCH_OF -> EntityType.BRANCH;
        };
    }

    /**
     * Bóc tách Cây điều kiện đa mệnh đề (AND, OR, NOT) xuyên qua các Domain:
     * SCHEDULE, ATTENDANCE, LEAVE, PAYROLL, ADJUSTMENT.
     */
    private ConditionNode detectConditions(String rawQuery, SeedSpec seedSpec, List<RelationOp> steps) {
        if (seedSpec != null && seedSpec.type() == SeedType.SELF && (steps == null || steps.isEmpty())) {
            boolean hasPluralFilterCue = rawQuery.matches("(?i).*(?:những ai|có ai|danh sách|liệt kê|bao nhiêu người|mấy người).*");
            if (!hasPluralFilterCue) {
                return null;
            }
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
                    && seedSpec != null && (seedSpec.type() == SeedType.SELF || seedSpec.type() == SeedType.NAMED_USER)
                    && (steps == null || steps.isEmpty())) {
                continue;
            }

            // Loại bỏ các cụm vị trí gây nhiễu, tên Seed, số lượng và từ đệm so sánh/thời gian để vector điều kiện hội tụ chính xác
            String cleanedForVec = DISTRACTOR_LOC_PATTERN.matcher(trimmed).replaceAll(" ");
            if (seedSpec != null && seedSpec.nameFilter() != null) {
                cleanedForVec = cleanedForVec.replaceAll("(?i)" + Pattern.quote(seedSpec.nameFilter()), " ");
            }
            cleanedForVec = cleanedForVec
                    .replaceAll("(?iu)(?:\\s|^)(?:ở|tại|trong|thuộc|có ai|những ai|ai|danh sách|liệt kê|trên|dưới|hơn|quá|tháng này|năm nay|hôm nay|sáng nay|không)(?=\\s|$)", " ")
                    .replaceAll("\\b\\d+(?:[.,]\\d+)?\\b", " ")
                    .replaceAll("\\s+", " ")
                    .trim();
            if (cleanedForVec.length() < 2) {
                cleanedForVec = trimmed;
            }

            float[] clauseVec = embeddingClient.embedQuery(cleanedForVec);
            boolean isNegated = trimmed.matches("(?i).*(?:\\s|^)(?:không|chưa|chưa từng|không phải)(?:\\s|$).*");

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
            if (maxSim == simLate) {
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
                                AttributeKey.TODAY_CHECKIN_STATUS,
                                ComparisonOp.EQ,
                                AttendanceStatus.LATE.name(),
                                new TimeWindow("TODAY", LocalDate.now(), null)
                        ));
                    }
                } else {
                    predicates.add(new ConditionNode.AtomicPredicateNode(
                            AttributeKey.TODAY_CHECKIN_STATUS,
                            ComparisonOp.EQ,
                            AttendanceStatus.LATE.name(),
                            new TimeWindow("TODAY", LocalDate.now(), null)
                    ));
                }
                continue;
            }
            if (maxSim == simNotCheckedIn) {
                predicates.add(new ConditionNode.AtomicPredicateNode(
                        AttributeKey.TODAY_CHECKIN_STATUS,
                        ComparisonOp.IS_EMPTY,
                        null,
                        new TimeWindow("TODAY", LocalDate.now(), null)
                ));
                continue;
            }
            if (maxSim == simOnTime && simOnTime > 0.30) {
                predicates.add(new ConditionNode.AtomicPredicateNode(
                        AttributeKey.TODAY_CHECKIN_STATUS,
                        ComparisonOp.EQ,
                        AttendanceStatus.ON_TIME.name(),
                        new TimeWindow("TODAY", LocalDate.now(), null)
                ));
                continue;
            }

            // 2. SCHEDULE DOMAIN
            if (maxSim == simSchedule) {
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
     * Hỗ trợ Multi-Projection và trích xuất claimedValue cho QueryOp.VERIFY.
     */
    private List<ProjectionClause> detectProjections(String rawQuery, float[] queryVec) {
        List<ProjectionClause> projections = new ArrayList<>();

        QueryOp globalOp = detectQueryOp(queryVec);

        // Phân tách câu hỏi theo liên từ để tìm các vế chiếu
        String[] parts = rawQuery.split("(?i)\\s+(?:và|đồng thời|cùng với|với lại)\\s+");

        for (String part : parts) {
            String trimmed = part.trim();
            if (trimmed.length() < 3) continue;

            float[] partVec = embeddingClient.embedQuery(trimmed);
            AttributeKey attr = detectAttributeForKey(partVec);

            QueryOp clauseOp = globalOp;
            Object claimedValue = null;

            // Kiểm tra xem vế này có phải là câu hỏi xác minh VERIFY không
            boolean isVerifyClause = trimmed.matches("(?i).*(?:\\s|^)(?:đúng không|phải không|có phải|đúng chưa)(?:\\s|[?!.]|$).*");
            if (isVerifyClause) {
                clauseOp = QueryOp.VERIFY;
                claimedValue = extractClaimedValue(trimmed, attr);
            }

            projections.add(new ProjectionClause(attr, clauseOp, claimedValue, null));
        }

        if (projections.isEmpty()) {
            projections.add(new ProjectionClause(AttributeKey.USER_FULL_NAME, globalOp, null, null));
        }

        return projections;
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
            double sim = cosine(vec, entry.getValue());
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

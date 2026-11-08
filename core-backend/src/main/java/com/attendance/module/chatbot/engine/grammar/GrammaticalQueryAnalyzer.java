package com.attendance.module.chatbot.engine.grammar;

import com.attendance.module.chatbot.engine.relation.RelationOp;
import com.attendance.module.chatbot.engine.subject.SeedSpec;
import com.attendance.module.chatbot.engine.subject.SeedType;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.regex.Pattern;

/**
 * Bộ Phân tích Cú pháp & Ngữ dụng Tổng quát (Generalized S-V-O & Pragmatic Action Analyzer):
 * Phân tích cấu trúc câu tiếng Việt thành Subject (S), Verb / Action (V), Object (O), Condition (C).
 */
@Component
public class GrammaticalQueryAnalyzer {

    // Chỉ dấu lọc tập thể: "những ai", "ai đã", "ai chưa", "ai có", "danh sách", "liệt kê", "who", "list", "which employees"...
    private static final Pattern COLLECTIVE_FILTER_PATTERN = Pattern.compile(
            "(?iu)(?:\\s|^)(?:những\\s+ai|có\\s+ai|ai\\s+đã|ai\\s+chưa|ai\\s+đi|ai\\s+có|ai\\s+đang|ai\\s+bị|danh\\s+sách|liệt\\s+kê|nhân\\s+viên\\s+nào|người\\s+nào|trong\\s+số\\s+họ|nhung\\s+ai|co\\s+ai|ai\\s+da|ai\\s+chua|ai\\s+di|ai\\s+co|ai\\s+dang|danh\\s+sach|liet\\s+ke|nhan\\s+vien\\s+nao|nguoi\\s+nao|who(?:\\s+(?:is|are|has|have|did))?|list\\s+(?:of\\s+)?|which\\s+(?:employees?|people|members?)|show\\s+(?:all|list))(?=\\s|[?!.,;:]|$)"
    );

    // Chỉ dấu đếm số lượng tập hợp: "bao nhiêu người", "mấy người", "đếm số...", "how many people/employees"...
    private static final Pattern COUNT_COLLECTIVE_PATTERN = Pattern.compile(
            "(?iu)(?:\\s|^)(?:(?:có\\s+)?bao\\s+nhiêu\\s+(?:người|nhân\\s+viên|nhân\\s+sự|cán\\s+bộ|thành\\s+viên)|mấy\\s+người|mấy\\s+nhân\\s+viên|đếm\\s+số\\s+(?:người|nhân\\s+viên)|tổng\\s+số\\s+(?:người|nhân\\s+viên)|bao\\s+nhieu\\s+nguoi|may\\s+nguoi|dem\\s+so\\s+nguoi|tong\\s+so\\s+nguoi|how\\s+many\\s+(?:people|employees?|members?|staff)|count\\s+(?:of\\s+)?(?:people|employees?|members?)|total\\s+(?:number\\s+of\\s+)?(?:people|employees?))(?=\\s|[?!.,;:]|$)"
    );

    // Chỉ dấu xác minh (VERIFY): "có phải ... không", "đúng không", "đã ... chưa", "phải không", "is it...", "did..."...
    private static final Pattern VERIFY_PATTERN = Pattern.compile(
            "(?iu)(?:\\s|^)(?:có\\s+phải|đúng\\s+không|phải\\s+không|đúng\\s+chưa|chuẩn\\s+không|co\\s+phai|dung\\s+khong|phai\\s+khong|dung\\s+chua|chưa\\s*[?!.]*$|chua\\s*[?!.]*$|is\\s+(?:it|that|this)|did\\s+(?:i|he|she|they)|correct\\s*[?!.]*$|right\\s*[?!.]*$)(?=\\s|[?!.,;:]|$)"
    );

    // Chỉ dấu xếp hạng cực trị (RANK): "nhiều nhất", "cao nhất", "ít nhất", "muộn nhất", "top N", "most", "highest", "least"...
    private static final Pattern RANK_PATTERN = Pattern.compile(
            "(?iu)(?:\\s|^)(?:nhiều\\s+nhất|cao\\s+nhất|lớn\\s+nhất|ít\\s+nhất|thấp\\s+nhất|nhỏ\\s+nhất|muộn\\s+nhất|trễ\\s+nhất|sớm\\s+nhất|top\\s*\\d+|nhieu\\s+nhat|cao\\s+nhat|it\\s+nhat|muon\\s+nhat|tre\\s+nhat|most|highest|least|lowest|latest|earliest|top\\s+\\d+)(?=\\s|[?!.,;:]|$)"
    );

    /**
     * Phân tích câu hỏi người dùng thành GrammaticalFrame tổng quát.
     */
    public GrammaticalFrame analyze(String rawQuery, SeedSpec seedSpec, List<RelationOp> steps) {
        if (rawQuery == null) {
            return new GrammaticalFrame(GrammaticalFrame.SubjectRole.INDIVIDUAL_SELF, GrammaticalFrame.PragmaticAction.INQUIRY, false);
        }

        // 1. Xác định Vai trò Chủ ngữ (SubjectRole)
        GrammaticalFrame.SubjectRole subjectRole = resolveSubjectRole(seedSpec, steps);

        // 2. Xác định Hành động & Mục đích Ngữ dụng (PragmaticAction)
        boolean hasCollectiveFilter = COLLECTIVE_FILTER_PATTERN.matcher(rawQuery).find();
        boolean hasCountCollective = COUNT_COLLECTIVE_PATTERN.matcher(rawQuery).find();
        boolean hasVerify = VERIFY_PATTERN.matcher(rawQuery).find();
        boolean hasRank = RANK_PATTERN.matcher(rawQuery).find();

        GrammaticalFrame.PragmaticAction action;
        if (hasRank) {
            action = GrammaticalFrame.PragmaticAction.RANK;
        } else if (hasCountCollective) {
            action = GrammaticalFrame.PragmaticAction.COUNT;
        } else if (hasCollectiveFilter) {
            action = GrammaticalFrame.PragmaticAction.FILTER;
        } else if (hasVerify) {
            action = GrammaticalFrame.PragmaticAction.VERIFY;
        } else {
            // Mặc định là Hành động TRA CỨU / YÊU CẦU THÔNG TIN (INQUIRY)
            // (Bao gồm các câu lịch sự: "cho tôi xin...", "xin cho biết...", "xem...", "hỏi...", "ở đâu...", "mấy giờ...")
            action = GrammaticalFrame.PragmaticAction.INQUIRY;
        }

        // Nếu quan hệ bắc cầu mở rộng sang tập hợp thành viên (MEMBERS, SUBORDINATES, COLLEAGUES),
        // và có chỉ dấu lọc hoặc đếm, thì chủ thể thực tế là tập thể
        boolean isCollective = hasCollectiveFilter || hasCountCollective
                || subjectRole == GrammaticalFrame.SubjectRole.COLLECTIVE_ALL
                || subjectRole == GrammaticalFrame.SubjectRole.COLLECTIVE_SCOPE;

        return new GrammaticalFrame(subjectRole, action, isCollective);
    }

    private GrammaticalFrame.SubjectRole resolveSubjectRole(SeedSpec seedSpec, List<RelationOp> steps) {
        if (steps != null && (steps.contains(RelationOp.MEMBERS) || steps.contains(RelationOp.SUBORDINATES) || steps.contains(RelationOp.COLLEAGUES))) {
            return GrammaticalFrame.SubjectRole.COLLECTIVE_SCOPE;
        }
        if (seedSpec == null) {
            return GrammaticalFrame.SubjectRole.INDIVIDUAL_SELF;
        }
        return switch (seedSpec.type()) {
            case SELF -> GrammaticalFrame.SubjectRole.INDIVIDUAL_SELF;
            case NAMED_USER, NAMED_BRANCH, NAMED_DEPARTMENT -> GrammaticalFrame.SubjectRole.INDIVIDUAL_NAMED;
            case CONTEXT_USER, CONTEXT_BRANCH, CONTEXT_DEPARTMENT -> GrammaticalFrame.SubjectRole.INDIVIDUAL_CONTEXT;
            case MY_AUTHORIZED_SCOPE -> GrammaticalFrame.SubjectRole.COLLECTIVE_SCOPE;
            case ALL_TENANT -> GrammaticalFrame.SubjectRole.COLLECTIVE_ALL;
        };
    }
}

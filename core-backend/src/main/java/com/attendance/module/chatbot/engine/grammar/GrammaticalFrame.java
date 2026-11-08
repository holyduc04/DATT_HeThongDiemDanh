package com.attendance.module.chatbot.engine.grammar;

import com.attendance.module.chatbot.engine.relation.RelationOp;
import com.attendance.module.chatbot.engine.subject.SeedSpec;
import com.attendance.module.chatbot.engine.subject.SeedType;

import java.util.List;

/**
 * Biểu diễn Cấu trúc Ngữ pháp Tổng quát (Universal Grammatical Frame) của một câu truy vấn:
 * - Chủ ngữ (Subject - S): Đối tượng được nói tới (Cá nhân đơn vị vs Tập hợp)
 * - Động từ / Hành động (Verb / Pragmatic Action - V): Hành động phát ngôn (Tra cứu, Xác minh, Lọc, Đếm, Xếp hạng)
 * - Tân ngữ / Mục tiêu (Object - O): Thuộc tính hoặc thông tin cần trích xuất
 * - Mệnh đề điều kiện (Modifier / Condition - C): Các vị ngữ lọc điều kiện (chỉ có khi Hành động là Lọc/Đếm trên Tập hợp)
 */
public record GrammaticalFrame(
        SubjectRole subjectRole,
        PragmaticAction action,
        boolean isCollectiveFilter
) {
    public enum SubjectRole {
        INDIVIDUAL_SELF,        // S = Cá nhân người đang hỏi ("tôi", "em", "mình")
        INDIVIDUAL_NAMED,       // S = Thực thể đơn lẻ có tên cụ thể (User, Branch, Department, Shift, Policy...)
        INDIVIDUAL_CONTEXT,     // S = Thực thể đơn lẻ suy từ ngữ cảnh hội thoại trước ("người đó", "phòng ban đó", "chi nhánh đó")
        COLLECTIVE_SCOPE,       // S = Tập thể nhân viên trong phạm vi quản lý ("cấp dưới của tôi", "phòng tôi")
        COLLECTIVE_ALL          // S = Toàn thể tập hợp ("toàn bộ công ty", "tất cả nhân viên", "ai")
    }

    public enum PragmaticAction {
        INQUIRY,    // Tra cứu / Hỏi thuộc tính (xin, cho tôi xin, hỏi, xem, ở đâu, bao nhiêu, là gì, thế nào...)
        VERIFY,     // Xác minh mệnh đề đúng/sai (có phải ... không, đúng không, đã ... chưa, phải không)
        FILTER,     // Lọc tập hợp thỏa mãn điều kiện (những ai, ai đã, ai chưa, ai có, danh sách người...)
        COUNT,      // Đếm số lượng tập hợp (bao nhiêu người, mấy người, đếm số...)
        RANK        // Xếp hạng cực trị (ai nhiều nhất, ai muộn nhất, top N)
    }

    /**
     * Định lý Ngữ pháp Cốt lõi (The Grammatical Invariance Principle):
     * - Một câu hỏi chỉ có CÂY ĐIỀU KIỆN (ConditionNode) khi hành động là LỌC TẬP HỢP (FILTER)
     *   hoặc ĐẾM TẬP HỢP (COUNT) hoặc Chủ thể là Tập hợp có mệnh đề vị ngữ điều kiện.
     * - Khi Hành động là TRA CỨU THUỘC TÍNH (INQUIRY) hoặc XÁC MINH (VERIFY) trên một Chủ thể ĐƠN LẺ
     *   (Cá nhân SELF, Thực thể có tên, Thực thể ngữ cảnh):
     *   CÂY ĐIỀU KIỆN BẮT BUỘC PHẢI LÀ NULL!
     * 
     * Ví dụ:
     * - "Cho tôi xin thông tin của trụ sở chính": S = Trụ sở chính (Đơn lẻ), V = Xin (Tra cứu) -> Condition = null.
     * - "Tháng này tôi muộn bao nhiêu buổi": S = Tôi (Đơn lẻ), V = Hỏi số lượng thuộc tính -> Condition = null.
     * - "Những ai đã nộp đơn xin nghỉ phép?": S = Tập thể, V = Lọc -> Condition = LEAVE_REQUESTS != EMPTY.
     */
    public boolean requiresConditionTree() {
        if (action == PragmaticAction.FILTER || action == PragmaticAction.COUNT || isCollectiveFilter) {
            return true;
        }
        return subjectRole == SubjectRole.COLLECTIVE_ALL || subjectRole == SubjectRole.COLLECTIVE_SCOPE;
    }
}

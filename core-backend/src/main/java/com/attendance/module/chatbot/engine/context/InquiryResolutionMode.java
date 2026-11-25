package com.attendance.module.chatbot.engine.context;

/**
 * Chế độ hội tụ của lượt hội thoại trên Bản Nháp 2 Nhịp ({@link TurnDraftBoard}):
 * <ul>
 *   <li>{@link #DIRECT_MODE}: Câu hỏi tra cứu thẳng hoặc câu ghép tra cứu trực tiếp — ưu tiên khóa sổ sớm
 *       ({@code Fast Seal}) ngay sau Nhịp 1 nếu dữ kiện không chạm trạng thái biên nghiệp vụ,
 *       giữ tốc độ Single-Pass 1 lượt LLM ở Online và &lt; 35ms ở Offline.</li>
 *   <li>{@link #SITUATIONAL_MODE}: Câu hỏi tình huống / giả định (<i>"nếu... thì sao"</i>, <i>"trường hợp... xử lý thế nào"</i>),
 *       câu nối tiếp đại từ chỉ định quy chế (<i>"15 phút này"</i>, <i>"quy định đó"</i>) hoặc dữ kiện chạm biên
 *       (vd: {@code LEAVE_BALANCE == 0}) — kích hoạt Nhịp 2 bồi phụ thuộc ngữ cảnh &amp; {@code ActionRegistry},
 *       đồng thời không cắt non ở step 0 để Online Model tổng hợp theo Grounded Reasoning 3 tầng.</li>
 * </ul>
 */
public enum InquiryResolutionMode {
    DIRECT_MODE,
    SITUATIONAL_MODE
}

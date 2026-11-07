# Chatbot phân tích câu hỏi đa model

Luồng hiện hành cho `POST /api/v1/chatbot/chat` theo `openapi.yaml`. Model phân tích ngôn ngữ và soạn câu trả lời; Core Backend giữ quyền truy cập và đọc dữ liệu thực tế.

```mermaid
sequenceDiagram
    actor U as Nhân viên
    participant FE as Frontend
    participant BE as Core Backend
    participant NLU as SemanticConditionCompiler
    participant F as ChatModelClientFactory
    participant AI as Gemini/OpenAI/Anthropic
    participant D as StructuredQueryPlanDecoder
    participant X as QueryPlanExecutor
    participant M as ConversationEntityMemory
    participant C as ChatConversationService
    participant R as ConversationReplyComposer
    participant DB as MySQL

    Note over BE,F: Provider được chọn khi khởi tạo bean theo cấu hình
    U->>FE: Gửi câu hỏi
    FE->>BE: POST /api/v1/chatbot/chat (message, conversationId?)
    BE->>BE: Xác thực và kiểm policy:read
    alt Không xác thực hoặc không có grant
        BE-->>FE: Từ chối truy cập
    else Có quyền gọi chatbot
        BE->>C: Tạo cuộc trò chuyện hoặc kiểm owner của conversationId
        C->>DB: Đọc/lưu conversation và focus có cấu trúc
        BE->>M: Chọn focus theo userId + conversationId, khôi phục nếu còn hạn
        alt Lời chào hoặc cảm ơn ngắn
            BE->>R: Tạo phản hồi hội thoại trực tiếp
            R-->>BE: Câu trả lời ngắn
            BE-->>FE: ChatResponse, không gọi model/embedding
        else Câu hỏi nghiệp vụ
        BE->>NLU: Phân tích câu hỏi theo người hỏi
        opt Câu hỏi có đại từ trỏ người/đơn vị lượt trước
            NLU->>M: Đọc chủ thể đã trả lời ở lượt trước của người hỏi
            M-->>NLU: Chủ thể còn hạn hoặc rỗng
        end
        alt Model có sẵn
            NLU->>AI: Yêu cầu JSON kế hoạch truy vấn
            AI-->>NLU: JSON hoặc lỗi
            NLU->>D: Kiểm tra chủ thể, relationConditions OF/IN, cây AND/OR/NOT, thời gian, đầu ra
            D-->>NLU: Kế hoạch hợp lệ hoặc từ chối
            NLU->>DB: Đối chiếu tên người/phòng/chi nhánh nêu rõ trong câu hỏi
            DB-->>NLU: Tên thực thể đã ghi nhận
            NLU->>NLU: Từ chối kế hoạch chọn sai chủ thể, kể cả đổi “người này” thành SELF
        end
        opt Model không sẵn hoặc kế hoạch không hợp lệ
            NLU->>NLU: Phân tích vector dự phòng
        end
            NLU-->>X: StructuredQueryPlan
        X->>X: Kiểm tra kiểu từng cạnh quan hệ, chuẩn hóa projection, phát hiện chủ thể mơ hồ/xung đột
        alt Thiếu chủ thể hoặc có nhiều thực thể cùng khớp
            X-->>BE: Trạng thái CLARIFICATION kèm câu hỏi cần làm rõ
            BE->>R: Diễn đạt câu hỏi làm rõ
            R-->>BE: Câu hỏi ngắn, không thêm dữ kiện
            BE-->>FE: Trả câu hỏi làm rõ trực tiếp, không gọi model soạn lại
        else Có xung đột dữ liệu tổ chức
            X-->>BE: Trạng thái DATA_CONFLICT kèm thông tin cần xác minh
            BE->>R: Diễn đạt xung đột, giữ kết luận chưa xác nhận
            R-->>BE: Lời giải thích ngắn
            BE-->>FE: Trả thông báo xung đột, không suy đoán người phụ trách
        else Truy vấn đã rõ
        X->>X: Kiểm quyền từng thuộc tính; AUTH/PUBLIC cho phép xuyên phòng ban
        X->>DB: Duyệt quan hệ đã xác nhận và đọc dữ liệu mới nhất trong phạm vi được phép
        DB-->>X: Kết quả truy vấn
        X->>M: Lưu người thực sự được nêu trong kết quả, không lưu seed trung gian
        X-->>BE: Kết quả có phân quyền
        alt Chỉ hỏi danh bạ AUTH/PUBLIC
            BE->>R: Diễn đạt kết quả danh bạ đã kiểm quyền
            R-->>BE: Câu trả lời giữ nguyên dữ kiện
            BE-->>FE: Trả kết quả danh bạ từ engine
        else Hỏi dữ liệu riêng tư của người/nhóm khác
            BE->>R: Diễn đạt kết quả executor đã kiểm quyền hoặc lời từ chối
            R-->>BE: Câu trả lời giữ đúng chủ thể
            BE-->>FE: Trả trực tiếp, không để model đổi sang dữ liệu người hỏi
        else Hỏi dữ liệu khác hoặc quy chế
            BE->>DB: Tìm đoạn quy chế được phép truy cập
            DB-->>BE: Nguồn quy chế phù hợp
            opt Model có sẵn và có ngữ cảnh để trả lời
                BE->>AI: Soạn câu trả lời từ dữ liệu và nguồn
                AI-->>BE: Văn bản trả lời hoặc lỗi
            end
            BE-->>FE: ChatResponse hoặc câu trả lời dự phòng
        end
        end
        end
        FE-->>U: Hiển thị câu trả lời
    end
```

Phản hồi model không có quyền tự mở rộng tập dữ liệu hay phủ nhận kết quả danh bạ đã tra. CEO chỉ được xác định từ mã chức danh `CEO`; giám đốc/người phụ trách chi nhánh lấy từ quan hệ `Branch → BRANCH_MANAGER → User` trong bản ghi chi nhánh, không suy từ quản lý phòng. Khi model không sẵn hoặc JSON không hợp lệ, bộ phân tích vector được dùng; lỗi ở các dịch vụ bên ngoài không làm thay đổi grant của người hỏi.

Sau khi có phản hồi, backend lưu cặp câu hỏi/câu trả lời vào `chat_turns` và focus thực thể vào `chat_conversations`. `GET /api/v1/chatbot/conversations/{conversationId}/turns` chỉ trả lịch sử khi `conversationId` thuộc người gọi. Nút tạo cuộc trò chuyện mới bỏ ID cũ; câu hỏi đầu tiên tạo ID mới và không đọc focus của phiên trước.

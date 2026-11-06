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
    participant DB as MySQL

    Note over BE,F: Provider được chọn khi khởi tạo bean theo cấu hình
    U->>FE: Gửi câu hỏi
    FE->>BE: POST /api/v1/chatbot/chat
    BE->>BE: Xác thực và kiểm policy:read
    alt Không xác thực hoặc không có grant
        BE-->>FE: Từ chối truy cập
    else Có quyền gọi chatbot
        BE->>NLU: Phân tích câu hỏi theo người hỏi
        alt Model có sẵn
            NLU->>AI: Yêu cầu JSON kế hoạch truy vấn
            AI-->>NLU: JSON hoặc lỗi
            NLU->>D: Kiểm tra chủ thể, cây điều kiện, thời gian, đầu ra
            D-->>NLU: Kế hoạch hợp lệ hoặc từ chối
            NLU->>DB: Đối chiếu tên người/phòng/chi nhánh nêu rõ trong câu hỏi
            DB-->>NLU: Tên thực thể đã ghi nhận
            NLU->>NLU: Từ chối kế hoạch chọn sai chủ thể
        end
        opt Model không sẵn hoặc kế hoạch không hợp lệ
            NLU->>NLU: Phân tích vector dự phòng
        end
            NLU-->>X: StructuredQueryPlan
        X->>X: Chuẩn hóa projection và quan hệ; phát hiện chủ thể mơ hồ/xung đột
        alt Thiếu chủ thể hoặc có nhiều thực thể cùng khớp
            X-->>BE: Trạng thái CLARIFICATION kèm câu hỏi cần làm rõ
            BE-->>FE: Trả câu hỏi làm rõ trực tiếp, không gọi model soạn lại
        else Có xung đột dữ liệu tổ chức
            X-->>BE: Trạng thái DATA_CONFLICT kèm thông tin cần xác minh
            BE-->>FE: Trả thông báo xung đột, không suy đoán người phụ trách
        else Truy vấn đã rõ
        X->>X: Kiểm quyền từng thuộc tính; AUTH/PUBLIC cho phép xuyên phòng ban
        X->>DB: Đọc dữ liệu mới nhất trong phạm vi được phép
        DB-->>X: Kết quả truy vấn
        X-->>BE: Kết quả có phân quyền
        alt Chỉ hỏi danh bạ AUTH/PUBLIC
            BE-->>FE: Trả kết quả danh bạ từ engine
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
        FE-->>U: Hiển thị câu trả lời
    end
```

Phản hồi model không có quyền tự mở rộng tập dữ liệu hay phủ nhận kết quả danh bạ đã tra. CEO chỉ được xác định từ mã chức danh `CEO`; người phụ trách chi nhánh lấy từ bản ghi chi nhánh. Khi model không sẵn hoặc JSON không hợp lệ, bộ phân tích vector được dùng; lỗi ở các dịch vụ bên ngoài không làm thay đổi grant của người hỏi.

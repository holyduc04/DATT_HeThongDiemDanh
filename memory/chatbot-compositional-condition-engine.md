# Chatbot Query Architecture

## Context
Chatbot xử lý câu hỏi về quy chế và dữ liệu nhân sự. Database là nguồn sự thật cho danh bạ và dữ liệu cá nhân; kho quy chế là nguồn cho câu trả lời chính sách. LLM hỗ trợ hiểu ngôn ngữ và diễn đạt, không quyết định quyền hoặc tự xác nhận dữ liệu.

## Decision
- Mọi truy vấn ngôn ngữ tự nhiên đi qua `SemanticConditionCompiler` → `SubjectPipelineResolver` → `ConditionTreeEvaluator` → `QueryPlanExecutor`.
- Kế hoạch truy vấn có cấu trúc gồm chủ thể, quan hệ, điều kiện, khoảng thời gian và các trường cần trả lời. `StructuredQueryPlanDecoder` kiểm tra phản hồi từ model trước khi thực thi; dữ liệu thiếu hoặc sai không được tự điền thành chủ thể/thuộc tính mặc định.
- `ChatModelClientFactory` cung cấp một giao diện dùng chung cho Gemini, OpenAI và Anthropic. `CHATBOT_CHAT_PROVIDER=auto` chọn Gemini → OpenAI → Anthropic theo khóa khả dụng; nhánh offline vẫn dùng khi không có provider phù hợp.
- Khi model không khả dụng hoặc kế hoạch bị từ chối, compiler dùng bộ phân tích vector dự phòng; kế hoạch dự phòng vẫn phải qua cùng resolver, evaluator và executor.
- Resolver đối chiếu thực thể với dữ liệu hệ thống. Evaluator và executor đọc dữ liệu mới nhất, kiểm tra quyền trên từng trường và quyết định nội dung có thể trả lời.
- Thiếu chủ thể, alias khớp nhiều thực thể hoặc ngữ cảnh hội thoại không đủ rõ thì trả câu hỏi làm rõ. Dữ liệu tổ chức mâu thuẫn thì báo xung đột. Hai kết quả này không được gửi qua LLM để đoán lại.

## Data boundary
- Công khai giữa nhân viên: họ tên, email công vụ, chức danh, phòng ban, chi nhánh, quản lý trực tiếp và người phụ trách chi nhánh.
- Được bảo vệ theo quyền hiện hành: số điện thoại cá nhân, địa chỉ, ngày sinh, chấm công, phép, lương và đơn từ.
- Quyền công khai danh bạ không mở rộng quyền xem dữ liệu được bảo vệ. Thực thi kiểm tra `DataScopeService` theo từng projection.
- Với danh bạ một nhân viên, `User.branch` là chi nhánh gán trực tiếp; chỉ dùng `Department.branch` làm dự phòng khi `User.branch` trống.

## Rules
- Không khôi phục các intent enum rời rạc để phân loại câu hỏi. Mở rộng truy vấn bằng `AttributeKey`, metadata quyền và xử lý thuộc tính tương ứng.
- Model chỉ đề xuất kế hoạch. Không dùng câu trả lời model để phủ nhận dữ liệu đã tra từ database hoặc nới phạm vi quyền.
- Chỉ dùng ngữ cảnh lượt trước khi câu hỏi có tham chiếu rõ như “người đó”, “phòng ấy”; bộ nhớ phải cô lập theo người hỏi và hết hạn sau 15 phút.
- Không cache kế hoạch chỉ theo văn bản câu hỏi: chủ thể và ngữ cảnh có thể phụ thuộc lượt hội thoại.
- Câu hỏi về đơn vị xử lý/phê duyệt đơn từ cần nguồn quy chế hoặc workflow đã xác nhận; không suy ra từ chức danh quản lý.

## Impact
Thay đổi luồng chatbot phải giữ ranh giới dữ liệu trên, kiểm thử các tổ hợp chủ thể/quan hệ/projection và cập nhật sơ đồ tại `.agent/SEQUENCE_DIAGRAM/chatbot-multimodel-query.md`.

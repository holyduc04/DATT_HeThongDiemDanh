# Chatbot Query Architecture

## Context
Chatbot xử lý câu hỏi về quy chế và dữ liệu nhân sự. Database là nguồn sự thật cho danh bạ và dữ liệu cá nhân; kho quy chế là nguồn cho câu trả lời chính sách. LLM hỗ trợ hiểu ngôn ngữ và diễn đạt, không quyết định quyền hoặc tự xác nhận dữ liệu.

## Decision
- Mọi truy vấn ngôn ngữ tự nhiên đi qua `SemanticConditionCompiler` → `SubjectPipelineResolver` → `ConditionTreeEvaluator` → `QueryPlanExecutor`.
- Kế hoạch truy vấn có cấu trúc gồm chủ thể, quan hệ, cây điều kiện logic mệnh đề, các trường cần trả lời và lượng từ logic tập hợp (`QuantifierType`: `INDIVIDUAL_LIST`, `COUNT`, `EXISTS_ANY`, `UNIVERSAL_ALL`). `StructuredQueryPlanDecoder` kiểm tra phản hồi từ model trước khi thực thi; dữ liệu thiếu hoặc sai không được tự điền thành chủ thể/thuộc tính mặc định.
- Cây logic `conditionTree` hỗ trợ cả vị từ thuộc tính (`AtomicPredicateNode`) và vị từ quan hệ (`RelationPredicateNode`), cho phép thực hiện các phép đại số tập hợp: hợp nhiều phòng ban/nhánh quan hệ (`OR`), giao thoa giữa quan hệ và điều kiện chấm công/lương/phép (`AND`), và phần bù an toàn RBAC (`NOT` luôn loại trừ `unauthorizedUserIds`).
- Lượng từ tập hợp: `UNIVERSAL_ALL` xác nhận toàn bộ nhân sự thỏa mãn điều kiện hoặc chỉ ra danh sách người chưa đạt; `EXISTS_ANY` xác định có ít nhất một người thỏa mãn; `COUNT` đếm tổng số lượng nhân sự.
- Quan hệ thực thể là `relationConditions` gồm kiểu nguồn, toán tử `OF`/`IN`, loại quan hệ và kiểu đích. Tên quan hệ không chứa hậu tố `_OF`; decoder và executor kiểm tra từng cạnh theo schema kiểu trước khi đọc dữ liệu.
- “Giám đốc chi nhánh” và “người phụ trách chi nhánh” cùng là quan hệ `Branch → BRANCH_MANAGER → User`, lấy từ bản ghi gán người phụ trách của chi nhánh. `MANAGER` là quan hệ quản lý phòng riêng; không dùng làm đường thay thế. Khi thiếu bản ghi quan hệ, trả lời chưa xác định được, không chèn người khác.
- Nếu bản ghi người phụ trách có chức danh xác định nhưng trái vai trò giám đốc, báo xung đột dữ liệu để xác minh thay vì gọi người đó là giám đốc.
- `ChatModelClientFactory` cung cấp một giao diện dùng chung cho Gemini, OpenAI và Anthropic. `CHATBOT_CHAT_PROVIDER=auto` chọn Gemini → OpenAI → Anthropic theo khóa khả dụng; nhánh offline vẫn dùng khi không có provider phù hợp.
- Khi model không khả dụng hoặc kế hoạch bị từ chối, compiler dùng bộ phân tích vector dự phòng; kế hoạch dự phòng vẫn phải qua cùng resolver, evaluator và executor.
- Resolver đối chiếu thực thể với dữ liệu hệ thống. Evaluator và executor đọc dữ liệu mới nhất, kiểm tra quyền trên từng trường và quyết định nội dung có thể trả lời.
- Phân biệt rõ hai trạng thái thiếu ngữ cảnh: lượt đầu tiên mở đầu bằng đại từ ngữ cảnh (`COLD_START`) trả câu hỏi làm rõ thân thiện gợi ý phòng ban/chi nhánh của người dùng; chỉ khi phiên trước đó đã từng có đối tượng nhưng quá TTL (`EXPIRED`) mới thông báo phiên hết hạn.
- Thiếu chủ thể, alias khớp nhiều thực thể hoặc ngữ cảnh hội thoại không đủ rõ thì trả câu hỏi làm rõ. Dữ liệu tổ chức mâu thuẫn thì báo xung đột. Hai kết quả này không được gửi qua LLM để đoán lại.

## Data boundary
- Công khai giữa nhân viên: họ tên, email công vụ, chức danh, phòng ban, chi nhánh, quản lý trực tiếp và người phụ trách chi nhánh.
- Được bảo vệ theo quyền hiện hành: số điện thoại cá nhân, địa chỉ, ngày sinh, chấm công, phép, lương và đơn từ.
- Quyền công khai danh bạ không mở rộng quyền xem dữ liệu được bảo vệ. Thực thi kiểm tra `DataScopeService` theo từng projection.
- Với danh bạ một nhân viên, `User.branch` là chi nhánh gán trực tiếp; chỉ dùng `Department.branch` làm dự phòng khi `User.branch` trống.

## Rules
- **Nguyên tắc quy về Khái niệm Gốc (Canonical Root Abstraction):** Mọi khái niệm nghiệp vụ phải được bóc tách về bản chất gốc; các trường hợp cụ thể (thời gian, đối tượng, vai trò) chỉ là tham số/nhánh phát triển. Xử lý chuẩn ở tầng gốc để toàn bộ các nhánh đều hoạt động chính xác, không dùng vá víu chắp vá (ad-hoc patches).
  - *Tách biệt Thuộc tính gốc và Chiều thời gian:* Trạng thái điểm danh là `CHECKIN_STATUS` độc lập với thời gian. `TimeWindow` là chiều trực giao ($t = \text{hôm nay}$, $t = \text{hôm qua}$, $t = \text{ngày cụ thể}$). Lớp diễn đạt tự động sinh nhãn thời gian theo $t$, không gắn cứng chữ "hôm nay".
  - *Logic thời gian tương lai ($t > \text{now}$):* Hành động điểm danh không thể diễn ra trong tương lai. Khi người dùng hỏi check-in tương lai, hệ thống giải thích thời điểm chưa diễn ra và chuyển hướng gợi ý thông tin kế hoạch hợp lệ (lịch ca làm việc `ASSIGNED_SHIFT`, đơn nghỉ phép).
  - *Phân quyền theo Thẩm quyền thực tế (Scope-Aware AI):* Câu hỏi lượng từ phiếm chỉ ("mọi người đã check-in chưa") phải căn cứ theo Scope của người hỏi: `ROLE_EMPLOYEE` (chỉ kiểm tra chính mình và giải thích quyền), `ROLE_MANAGER` (mặc định kiểm tra phòng ban trực tiếp quản lý), `ROLE_DIRECTOR` (chi nhánh), `ADMIN/HR` (toàn công ty). Triệt tiêu hoàn toàn các công thức vô nghĩa như `Còn 0 nhân sự chưa thỏa mãn`.
  - *Diễn đạt tự nhiên, đúng mực văn phòng:* Lớp `ConversationReplyComposer` diễn đạt như người trợ lý nhân sự lịch thiệp, dễ hiểu; tuyệt đối loại bỏ các từ ngữ cơ sở dữ liệu/toán học khô cứng như "thỏa mãn điều kiện", "0 nhân sự", "dữ liệu chuyên sâu".
- Không khôi phục các intent enum rời rạc để phân loại câu hỏi. Mở rộng truy vấn bằng `AttributeKey`, metadata quyền và xử lý thuộc tính tương ứng.
- **Đồ thị Năng lực Ngữ nghĩa (DomainCapabilityGraph) & Kiến trúc SPI Plugin:**
  - Tầng trích xuất thuộc tính tổ chức theo Service Provider Interface (`DomainAttributeProvider`) phân rã theo miền nghiệp vụ (`Attendance`, `Payroll`, `Schedule`, `Leave`, `Adjustment`, `Auth`), bảo đảm nguyên tắc Open-Closed (OCP).
  - Siêu dữ liệu thuộc tính mô tả qua [`AttributeDescriptor`](file:///D:/DATN/DATT_HeThongDiemDanh/core-backend/src/main/java/com/attendance/module/chatbot/engine/evaluator/provider/AttributeDescriptor.java) gồm hàm xử lý functional method reference (`AttributeResolverHandler`), alias ngôn ngữ tự nhiên và danh sách liên kết ngữ cảnh:
    + `preconditionKeys`: Liên kết điều kiện tiên quyết đối soát trước khi ra kết luận (Precondition Links).
    + `companionKeys`: Liên kết đồng hành tự động nạp để làm giàu ngữ cảnh câu trả lời (Companion Links).
  - [`DomainCapabilityGraph`](file:///D:/DATN/DATT_HeThongDiemDanh/core-backend/src/main/java/com/attendance/module/chatbot/engine/evaluator/graph/DomainCapabilityGraph.java) liên kết đồ thị hai tầng (Domain Node và Satellite Capability Node), giải quyết liên kết đa chiều mà không gây phụ thuộc chéo giữa các Provider.
- **Cây Quyết định Nghiệp vụ Liên miền (Cross-Domain Decision Tree):**
  - Chấm công (`CHECKIN_STATUS`/`CHECKIN_TIME`) tuân thủ chuỗi phụ thuộc 3 tầng: `Lịch phân ca (Schedule) -> Đơn nghỉ phép (Leave) -> Bản ghi điểm danh (Attendance)`.
  - Không có ca phân công: Giải thích nhân viên không có ca làm việc trên hệ thống và không cần thực hiện chấm công/check-in (tránh phán xét máy móc gây hoang mang).
  - Đang nghỉ phép đã duyệt: Giải thích nhân viên đang trong lịch nghỉ phép được phê duyệt và không cần check-in.
  - Có ca và không nghỉ: Nhắc nhở điểm danh kèm đích danh tên ca làm việc được phân công.
  - Các nghiệp vụ khác tự động làm giàu ngữ cảnh qua companion links (Đi muộn gắn với Đơn giải trình; Phép năm gắn với Đơn chờ duyệt; Lương cơ bản gắn với Ngày công thực tế/chuẩn).
- Model chỉ đề xuất kế hoạch. Không dùng câu trả lời model để phủ nhận dữ liệu đã tra từ database hoặc nới phạm vi quyền.
- **Kiến trúc Annotation-Driven Entity Schema & Tra cứu Thực thể Tổ chức:**
  - Các JPA Entity (`Branch`, `Department`, `User`) tự mô tả metadata thông qua `@EntitySchema` (cấp class) và `@SchemaField` (cấp field).
  - Spring Bean [`EntitySchemaRegistry`](file:///D:/DATN/DATT_HeThongDiemDanh/core-backend/src/main/java/com/attendance/module/chatbot/engine/schema/EntitySchemaRegistry.java) tự động scan, lập chỉ mục và cung cấp khả năng khớp trường theo ngôn ngữ tự nhiên (`matchField`), kết xuất thông tin chi tiết (`renderEntityDetail`) và câu trả lời trường đơn lẻ (`renderSingleFieldAnswer`).
  - Khi người dùng hỏi thông tin tổ chức (ví dụ: *"địa chỉ của TSC"*, *"thông tin phòng ban"*), `QueryPlanExecutor` kết xuất trực tiếp từ DB thực tế thay vì đổ ra danh sách nhân sự hay trôi sang RAG policy.
  - Câu hỏi tỉnh lược (*"địa chỉ đâu"*) tiếp nối chính xác tiêu điểm thực thể từ `ConversationEntityMemory`.
- **Bóc tách Triệt để Phép năm (Annual Leave Decoupling):**
  - Nghiệp vụ Phép năm tuân thủ Domain-Driven Design (DDD): Single Source of Truth duy nhất là bảng riêng `annual_leave_periods` ([`AnnualLeavePeriod`](file:///D:/DATN/DATT_HeThongDiemDanh/core-backend/src/main/java/com/attendance/module/leave/model/AnnualLeavePeriod.java)) phân theo từng năm (`leave_year`), thâm niên và các đơn nghỉ đã duyệt qua [`AnnualLeaveService`](file:///D:/DATN/DATT_HeThongDiemDanh/core-backend/src/main/java/com/attendance/module/leave/service/AnnualLeaveService.java).
  - Entity `User` chỉ đại diện cho Identity / Profile nhân sự (`fullName`, `email`, `jobTitle`, `departmentEntity`, `branch`, `phoneNumber`); tuyệt đối không chứa cột hay thuộc tính `leaveBalance`.
  - Cắt bỏ toàn bộ fallback ảo sang `User.leaveBalance` trong Chatbot: nếu nhân sự chưa có kỳ phép được HR phê duyệt định mức, số phép khả dụng trả về `0` an toàn thay vì gán số mặc định 12.
- Kết quả danh bạ và trạng thái làm rõ/xung đột được diễn đạt qua lớp phản hồi tất định sau khi kiểm quyền; model không viết lại các dữ kiện này. Lời chào/cảm ơn ngắn được trả trực tiếp. Với câu hỏi thiếu nguồn, hỏi rõ một vấn đề cụ thể thay vì tự chèn người liên hệ.
- Chỉ dùng ngữ cảnh lượt trước khi câu hỏi có tham chiếu rõ như “người đó”, “phòng ấy”; bộ nhớ phải cô lập theo người hỏi và hết hạn sau 15 phút.
- Lịch sử hội thoại lưu theo `conversationId` thuộc về người dùng đã xác thực; focus thực thể tách theo cặp người dùng/cuộc trò chuyện và chỉ có hiệu lực 15 phút. Lịch sử lâu dài không tự biến câu hỏi độc lập thành câu hỏi tiếp nối. Mỗi câu vẫn truy vấn dữ liệu hiện hành và kiểm quyền lại.
- Query plan có seed rõ (`SELF`, thực thể được gọi tên hoặc phạm vi được nêu) mở focus mới trước khi thực thi. Chỉ seed `CONTEXT_USER`, `CONTEXT_DEPARTMENT`, `CONTEXT_BRANCH` được đọc focus cũ; thiếu hoặc mơ hồ thì hỏi lại.
- Bộ nhớ chủ thể lưu người thực sự xuất hiện trong câu trả lời đã tra, không lưu seed `SELF` dùng để bắt đầu truy vấn. Plan model chọn `SELF` cho câu có đại từ chỉ người trước đó phải bị từ chối; dữ liệu riêng tư về người khác dùng kết quả executor đã kiểm quyền làm câu trả lời cuối.
- Không cache kế hoạch chỉ theo văn bản câu hỏi: chủ thể và ngữ cảnh có thể phụ thuộc lượt hội thoại.
- Không tự dùng câu trả lời đã sinh làm nhãn huấn luyện. Nếu bổ sung học từ phản hồi, chỉ dùng bản phân tích đã được xác nhận và đánh giá trên tập câu hỏi độc lập trước khi áp dụng.
- Câu hỏi về đơn vị xử lý/phê duyệt đơn từ cần nguồn quy chế hoặc workflow đã xác nhận; không suy ra từ chức danh quản lý.

## Impact
Thay đổi luồng chatbot phải giữ ranh giới dữ liệu trên, kiểm thử các tổ hợp chủ thể/quan hệ/projection và cập nhật sơ đồ tại `.agent/SEQUENCE_DIAGRAM/chatbot-multimodel-query.md`.

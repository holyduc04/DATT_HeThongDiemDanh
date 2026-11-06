# Chatbot Compositional Condition & Relational Engine

## Context
Trong hệ thống Chatbot AI (`core-backend/src/main/java/com/attendance/module/chatbot`), cách tiếp cận cũ sử dụng các tập hợp `Intent Enum` phẳng theo từng miền (`ScheduleIntent`, `AttendanceIntent`, `LeaveIntent`, `PersonalIntent`...) kết hợp so khớp từ khóa cứng (`String.contains(...)`). Khi người dùng đặt câu hỏi kết hợp:
- Chuỗi quan hệ cơ cấu tổ chức bắc cầu nhiều bước ($N > 2$, ví dụ: *"nhân viên trong phòng của quản lý của Nguyễn Văn A"*),
- Nhiều điều kiện lọc giao/hợp/phủ định xuyên qua nhiều miền nghiệp vụ (`SCHEDULE`, `ATTENDANCE`, `LEAVE`, `PAYROLL`, `ADJUSTMENT`),
- Đa mệnh đề chiếu (Multi-Projection) và đối chiếu giá trị (`VERIFY`),
cách liệt kê `Intent` rời rạc dẫn đến bùng nổ tổ hợp cấp số nhân và không thể mở rộng.

## Decision
Loại bỏ hoàn toàn mô hình liệt kê `Intent Enum` rời rạc. Thay thế bằng **Core Compositional Condition & Relational Engine** (`com.attendance.module.chatbot.engine.*`) dựa trên đại số biến đổi tập hợp và cây điều kiện đa miền:

$$\text{Result} = \text{Project\_And\_Operate}\Big(\text{Filter}\big(R_n(\dots R_1(\text{Seed})),\ \text{ConditionTree}\big),\ \text{Projections}\Big)$$

### Kiến trúc 4 Tầng Cốt lõi:
1. **`SubjectPipeline` (`SeedSpec` + `List<RelationOp>`, `MAX_HOPS = 5`) & `SubjectPipelineResolver`:**
   - Giải chuỗi quan hệ bắc cầu $N$ bước từ phải sang trái ($S_0 \xrightarrow{R_1} S_1 \xrightarrow{R_2} \dots \xrightarrow{R_n} S_n$) trên tập `EntityRef` (`USER`, `DEPARTMENT`, `BRANCH`).
   - Hỗ trợ tìm kiếm thực thể mờ không dấu (Unaccented Fuzzy Lookup) từ Database.
2. **`ConditionNode` (`LogicalGroupNode(AND/OR)`, `NotNode`, `AtomicPredicateNode`) & `ConditionTreeEvaluator`:**
   - Đánh giá đệ quy cây điều kiện đa miền dựa trên dữ liệu thực tế từ `AttributeDataProvider`.
   - Áp dụng **RBAC Pre-filter** thông qua `DataScopeService.canAccessUser(targetUserId, permissionCode)` và `DataScopeService.visibleUserIds(permissionCode)`.
   - Tại `NotNode`, bắt buộc loại bỏ `unauthorizedUserIds` khỏi tập kết quả phủ định (`negatedMatching.removeAll(unauthorizedCollector)`) để chặn tấn công suy luận gián tiếp (Inference Attack).
3. **`SemanticConditionCompiler` (2-Tier NLU: model được cấu hình + Vector Cosine Similarity):**
   - Biên dịch câu hỏi ngôn ngữ tự nhiên sang `StructuredQueryPlan` mà không dùng `String.contains(...)` hardcode phân loại câu hỏi.
   - Tự động ép kiểu bước nhảy quan hệ bắc cầu (Type Coercion) khi duyệt chuỗi quan hệ từ phải sang trái.
   - `ChatModelClientFactory` chọn Gemini, OpenAI hoặc Anthropic theo `CHATBOT_CHAT_PROVIDER`; cùng một `ChatModelClient` phục vụ phân tích câu hỏi, phân loại miền, đọc quy chế và diễn đạt câu trả lời. Cấu hình `auto` chọn provider đầu tiên có khóa theo thứ tự Gemini → OpenAI → Anthropic; provider chỉ định nhưng thiếu khóa đi vào nhánh offline.
   - `StructuredQueryPlanDecoder` kiểm tra JSON từ mọi provider theo cùng schema cây `AND`/`OR`/`NOT`, `TimeWindow` và nhiều `ProjectionClause`. JSON thiếu chủ thể, thiếu đầu ra, sai enum/ngày hoặc vượt giới hạn quan hệ/cây bị từ chối; `SemanticConditionCompiler` sau đó dùng vector fallback. Không tự điền `SELF` hay thuộc tính mặc định cho phản hồi model thiếu trường.
4. **Cơ chế Phân quyền 2 Tầng (`VisibilityTier.PUBLIC` vs `VisibilityTier.PROTECTED`) trong `QueryPlanExecutor`:**
   - **Không bao giờ gắn cứng tên Role (`DIRECTOR`, `MANAGER`...) hay người dùng cụ thể trong code.** Bất kỳ ai hỏi cũng được đánh giá động theo `DataScopeService` (`SCOPE_SELF`, `SCOPE_DEPT_DIRECT`, `SCOPE_UNIT_TREE`, `SCOPE_ASSIGNED_BRANCH`, `SCOPE_TENANT`).
   - Danh bạ `AUTH/PUBLIC` gồm họ tên, email công vụ, chức danh, phòng ban, chi nhánh, quản lý trực tiếp và người phụ trách chi nhánh (`USER_FULL_NAME`, `USER_EMAIL`, `JOB_TITLE`, `DEPARTMENT_NAME`, `BRANCH_NAME`, `LINE_MANAGER`, `BRANCH_MANAGER`). Mọi nhân viên có thể tra cứu các trường này xuyên phòng ban. `COMPANY_CEO` là đầu mối công khai cấp công ty, chỉ xác định qua mã chức danh `CEO` được gán cho nhân sự; không suy từ `ROLE_DIRECTOR` hay chức danh giám đốc chi nhánh. `SHIFT_STANDARD_HOURS` và `STANDARD_WORKING_DAYS` là thông tin chung công khai.
   - Thuộc tính `PROTECTED` (`ASSIGNED_SHIFT`, `TODAY_CHECKIN_STATUS`, `CHECKIN_TIME`, `CHECKOUT_TIME`, `MONTHLY_WORKING_DAYS`, `MONTHLY_LATE_COUNT`, `LEAVE_BALANCE`, `LEAVE_REQUESTS`, `BASE_SALARY`, `PAYSLIP_SUMMARY`, `ADJUSTMENT_REQUESTS`) được kiểm tra quyền độc lập trên từng `ProjectionClause`. Nếu bị chặn, vẫn trả lời các `ProjectionClause` được phép kèm thông tin `PUBLIC` và thông báo giới hạn quyền rõ ràng.
   - Số điện thoại cá nhân, địa chỉ, ngày sinh, dữ liệu công, phép, lương và đơn từ không nằm trong danh bạ công khai. Không mở quyền các trường này chỉ vì người hỏi có thể xem danh bạ.

## Rules
- **Cấm tạo lại các file `Intent Enum` rời rạc** để biểu diễn tổ hợp chủ thể + điều kiện + câu hỏi. Khi mở rộng nghiệp vụ mới, chỉ cần bổ sung `AttributeKey` (kèm `domain`, `visibility`, `permissionCodes`, `semanticDescription`) và mở rộng `AttributeDataProvider`.
- **Cấm hardcode Role hoặc `String.contains()`** để phân loại câu hỏi/chủ thể trong Chatbot.
- **Bảo mật `NotNode` và `SeedSpec`:** Không bao giờ để phép phủ định `NOT` làm lộ danh tính nhân sự không có quyền xem (`unauthorizedUserIds`), và luôn kiểm tra `!filter.isBlank()` trước khi tìm kiếm thực thể mờ trong DB.
- **Bảo mật Ngữ cảnh Hội thoại Đa lượt (`ConversationEntityMemory`):**
  - Phải cô lập tuyệt đối theo `requesterUserId` (`ConcurrentHashMap<Long, TurnSnapshot>`) và áp dụng thời gian tự hủy `TTL = 15 phút`.
  - Khi `SeedType` là `CONTEXT_USER` / `CONTEXT_DEPARTMENT` / `CONTEXT_BRANCH` nhưng bộ nhớ rỗng hoặc đã hết hạn TTL, tuyệt đối không fallback nhầm về `currentUser`; phải trả về thông báo yêu cầu người dùng nêu rõ tên nhân sự hoặc phòng ban.
- **Bảo mật Toán tử Xếp hạng Cực trị (`QueryOp.MAX` / `QueryOp.MIN` / `TOP_N`):**
  - Luôn thực hiện RBAC Pre-filter (`isAuthorizedForAttribute`) **trước** khi xếp hạng để chống tấn công suy luận cực trị trái phép (Unauthorized Extremum Inference Attack).
  - Sau khi xếp hạng, cập nhật `ConversationEntityMemory` với `winnerUserIds` để lượt hội thoại kế tiếp (*"Hôm nay người đó đã chấm công chưa?"*) tự động trỏ đúng vào nhân sự đạt cực trị.
- **Tuân thủ Rule 9 (`AGENTS.md`):** Đầu ra của Chatbot tuyệt đối không hiển thị `Mã NV`, `ID:` cạnh họ tên hoặc mã enum kỹ thuật.
- **Ranh giới model:** Model chỉ đề xuất kế hoạch; `SubjectPipelineResolver`, `ConditionTreeEvaluator`, `QueryPlanExecutor` vẫn quyết định dữ liệu và quyền. Không cache kế hoạch theo riêng văn bản câu hỏi vì đại từ và phép chiếu có thể phụ thuộc người dùng cùng ngữ cảnh lượt trước.

## Ranh giới câu trả lời danh bạ và model
- Với kế hoạch tra cứu chỉ có các projection `AUTH/PUBLIC` và không có điều kiện, `PolicyChatService` trả trực tiếp nội dung do `QueryPlanExecutor` kết xuất sau kiểm quyền, ngay cả khi chat model đang chạy. Trường `USER_FULL_NAME` mặc định chỉ đi đường này nếu câu hỏi đã chỉ rõ thực thể/quan hệ; tránh biến câu chào thành thông tin hồ sơ.
- LLM từ Gemini, OpenAI hoặc Anthropic có thể đề xuất kế hoạch theo cùng schema; không được quyết định rằng phòng ban/người phụ trách “không tồn tại” khi engine đã tra được. Câu hỏi nhiều vế về lãnh đạo trả lời từng đầu mối riêng; thiếu bản ghi CEO không được kéo theo phủ nhận giám đốc chi nhánh.
- Nếu model xuất JSON hợp lệ nhưng chọn chủ thể không khớp tên người/phòng/chi nhánh đã nêu rõ trong câu hỏi, `SemanticConditionCompiler` từ chối kế hoạch đó và phân tích vector lại. Kiểm tra này dùng tên thực thể trong DB, không suy quyền từ model.
- Quy trình xử lý đơn từ cần nguồn quy chế hoặc workflow xác nhận. Prompt yêu cầu không tự gán quản lý trực tiếp/Phòng Nhân sự làm người phê duyệt; chất lượng xử lý các câu hỏi mơ hồ về đơn từ vẫn cần kiểm thử và nguồn workflow riêng.

## Chiến lược phân tích truy vấn hội thoại
- Mỗi lượt được biên dịch thành `StructuredQueryPlan` gồm chủ thể, quan hệ, điều kiện, thời gian và projection; JSON model phải qua decoder, kiểm tra tên thực thể, sau đó mới resolver/evaluator thực thi.
- Chuẩn hóa kế hoạch trước khi render: loại bỏ projection trùng, bỏ quan hệ thành viên không được câu hỏi yêu cầu, và sửa quan hệ hai bước tự tham chiếu kiểu “trưởng phòng của tôi” thành truy vấn quản lý trực tiếp.
- Khi thiếu chủ thể, có nhiều alias khớp, hoặc câu tiếp nối dùng ngữ cảnh không rõ ràng, trả câu hỏi làm rõ có trạng thái riêng. Không chuyển câu hỏi làm rõ sang LLM để LLM đoán tiếp.
- Nếu dữ liệu tổ chức mâu thuẫn (ví dụ người được gán làm quản lý của chính mình), báo xung đột thay vì tự loại trùng rồi trình bày như sự thật.
- Với danh bạ nhân viên, `User.branch` là chi nhánh được gán trực tiếp và được ưu tiên hơn chi nhánh mặc định từ `Department.branch`; cùng một thứ tự được dùng khi phân giải quan hệ, hiển thị thuộc tính và lưu ngữ cảnh.
- Các luật ngôn ngữ trong executor chỉ dùng để phát hiện ranh giới mơ hồ hoặc loại bỏ bước suy diễn không được yêu cầu; không chọn nhân sự/phòng ban thay cho dữ liệu DB. Bổ sung case theo nhóm bất biến và tổ hợp projection, không thêm nhánh riêng theo từng tên người.

## Impact
Mọi tính năng truy vấn ngôn ngữ tự nhiên trong `com.attendance.module.chatbot` phải đi qua `SemanticConditionCompiler` $\to$ `SubjectPipelineResolver` $\to$ `ConditionTreeEvaluator` $\to$ `QueryPlanExecutor` và tuân thủ kiểm soát quyền `DataScopeService`.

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
3. **`SemanticConditionCompiler` (2-Tier NLU: Gemini Structured JSON + Vector Cosine Similarity):**
   - Biên dịch câu hỏi ngôn ngữ tự nhiên sang `StructuredQueryPlan` mà không dùng `String.contains(...)` hardcode phân loại câu hỏi.
   - Tự động ép kiểu bước nhảy quan hệ bắc cầu (Type Coercion) khi duyệt chuỗi quan hệ từ phải sang trái.
4. **Cơ chế Phân quyền 2 Tầng (`VisibilityTier.PUBLIC` vs `VisibilityTier.PROTECTED`) trong `QueryPlanExecutor`:**
   - **Không bao giờ gắn cứng tên Role (`DIRECTOR`, `MANAGER`...) hay người dùng cụ thể trong code.** Bất kỳ ai hỏi cũng được đánh giá động theo `DataScopeService` (`SCOPE_SELF`, `SCOPE_DEPT_DIRECT`, `SCOPE_UNIT_TREE`, `SCOPE_ASSIGNED_BRANCH`, `SCOPE_TENANT`).
   - Thuộc tính `PUBLIC` (`USER_FULL_NAME`, `USER_EMAIL`, `DEPARTMENT_NAME`, `BRANCH_NAME`, `LINE_MANAGER`, `SHIFT_STANDARD_HOURS`, `STANDARD_WORKING_DAYS`) được phép hiển thị xuyên các domain như danh bạ công vụ.
   - Thuộc tính `PROTECTED` (`ASSIGNED_SHIFT`, `TODAY_CHECKIN_STATUS`, `CHECKIN_TIME`, `CHECKOUT_TIME`, `MONTHLY_WORKING_DAYS`, `MONTHLY_LATE_COUNT`, `LEAVE_BALANCE`, `LEAVE_REQUESTS`, `BASE_SALARY`, `PAYSLIP_SUMMARY`, `ADJUSTMENT_REQUESTS`) được kiểm tra quyền độc lập trên từng `ProjectionClause`. Nếu bị chặn, vẫn trả lời các `ProjectionClause` được phép kèm thông tin `PUBLIC` và thông báo giới hạn quyền rõ ràng.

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

## Impact
Mọi tính năng truy vấn ngôn ngữ tự nhiên trong `com.attendance.module.chatbot` phải đi qua `SemanticConditionCompiler` $\to$ `SubjectPipelineResolver` $\to$ `ConditionTreeEvaluator` $\to$ `QueryPlanExecutor` và tuân thủ kiểm soát quyền `DataScopeService`.

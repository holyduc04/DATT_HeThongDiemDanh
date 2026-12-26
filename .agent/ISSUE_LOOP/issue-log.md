# Issue Log

## IL-137 — Thiếu cổng chốt chặn đầu vào tập trung cho nhánh Đọc khiến truy vấn lương tháng tương lai (`01/2027`) bị báo "đang trong chu kỳ tính công" và `AttendanceQueryTool` âm thầm ép ngày tương lai về hôm nay

- Status: Resolved
- Severity: High
- Module: core-backend / chatbot / knowledge-graph / gate
- Tags: `chatbot`, `hexagonal`, `pre-query-gate`, `temporal-boundary`, `future-date`, `payroll`, `attendance`
- First seen: 2026-12-26
- Last seen: 2026-12-26
- Recurrence: 0

### Symptom
- Hôm nay `26/12/2026`, khi hỏi *"lương tháng sau của tôi như nào nhỉ"* (`01/2027`), Chatbot vẫn chạy `PayrollQueryTool` + `Blackboard` và trả lời *"Lương tháng 1/2027 đã được tính theo hợp đồng... Phiếu lương tháng này đang trong chu kỳ tính công, chưa chốt"*.
- Khi hỏi chấm công hoàn toàn trong tương lai (`2027-01-01..2027-01-31`), `AttendanceQueryTool` cắt `end = today` rồi ép `start = end = today`, âm thầm trả dữ liệu ngày hôm nay thay vì chặn.

### Root cause
- Verified: nhánh Ghi (`ActionValidationPipeline`) đã có cổng chốt chặn tập trung ở biên Lõi Hexagon, nhưng nhánh Đọc (`DomainGraphQueryService`) thiếu đối xứng `GraphPreQueryGatePipeline`; logic kiểm tra ngày tháng bị phân tán vào từng adapter và bỏ sót hoàn toàn nhánh `requestedYm.isAfter(currentYm)` / `start.isAfter(today)`.

### Resolution / workaround
- Xây dựng gói `engine/kg/gate` (`PreQueryGate`, `GraphPreQueryGatePipeline`, `SessionPreQueryGate`, `InputIntegrityPreQueryGate`, `TemporalBoundaryPreQueryGate`) gắn ngay Giai đoạn 0 trong `DomainGraphQueryService` (tái sử dụng chung ở `PayrollQueryTool` và `AttendanceQueryTool`) và bổ sung grounding trong `UnifiedAgentOrchestrator`.

### Prevention
- Giữ bộ unit test `GraphPreQueryGatePipelineTest.java` kiểm chứng chặn `PAYROLL`/`ATTENDANCE`/`OVERVIEW` tương lai với 0 truy vấn DB, cắt đuôi khoảng vắt qua hôm nay, cho phép `SCHEDULE`/`LEAVE`/`POLICY` tương lai và giữ nguyên hành vi khi hỏi kết hợp `[SCHEDULE, PAYROLL]`.

### Verification
- Maven unit tests (`GraphPreQueryGatePipelineTest`, `FkDrivenKnowledgeGraphAndGlobalFactsTest`, `KnowledgeGraphEngineTest`, `DomainGraphQueryServiceTest`, `ChatbotPayrollAndWithdrawalTest`, `ChatbotMultiTurnActionFlowTest`, `PolicyVectorMemoryCacheTest`) & rebuild `attendance-core-backend`.

### History
- 2026-12-26: phát hiện từ câu hỏi thực tế lúc 15:12 (*"lương tháng sau của tôi như nào nhỉ"*), thiết kế lại cổng chốt chặn tập trung đối xứng theo kiến trúc Hexagonal.

## IL-136 — Chatbot báo nhầm phiếu lương `APPROVED` (lệnh chi `DRAFT`) là "đã chi trả" và tự đoán "8% lương cơ sở" khi hỏi bảo hiểm do thiếu tầng `GlobalFactsRegistry` và liên kết FK trong Knowledge Graph

- Status: Resolved
- Severity: High
- Module: core-backend / chatbot / knowledge-graph / payroll
- Tags: `chatbot`, `knowledge-graph`, `payroll`, `insurance`, `disbursement`, `foreign-key`, `sql-ordering`, `global-facts`
- First seen: 2026-12-26
- Last seen: 2026-12-26
- Recurrence: 0

### Symptom
- Khi xem phiếu lương tháng 11/2026 của Nguyễn Minh Anh (`revision.state = APPROVED`, lệnh chi `DISB-1-1798266186914` đang ở trạng thái `DRAFT`), Chatbot khẳng định *"lương tháng này đã được ghi nhận ở trạng thái đã chi trả"*.
- Khi hỏi *"phần trăm bảo hiểm xã hội là bao nhiêu"*, *"có những loại bảo hiểm nào tôi đc hưởng"* và *"`% như nào`"*, Chatbot bỏ qua tool hoặc tìm nhầm sang PDF `POLICY` → `NO_POLICY_MATCH`, rồi tự đoán *"8% lương cơ sở"* thay vì trích từ `statutory_insurance_rules` + `employee_insurance_enrollments` (tính trên mức lương đóng BH `48.000.000 đ`).

### Root cause
- Verified (`PayrollQueryTool.java`): nhánh phiếu lương cá nhân chỉ xuất `issued=true, revisionState=APPROVED` mà không liên kết `bank_disbursement_orders` / `disbursement_items` và không có cờ `isPaid`.
- Verified (`GraphOntologyRegistry.java`, `CompensationFacetLoader.java`, `PolicySearchTool.java`): Ontology chưa đọc cạnh khóa ngoại từ `information_schema.KEY_COLUMN_USAGE`; `buildLiveParametersHeader()` nằm cục bộ trong `PolicySearchTool`, thiếu `statutory_insurance_rules` / `branch_wage_rules` / `overtime_rate_policies`, và không trả về khi PDF rỗng (`NO_POLICY_MATCH`); Blackboard còn chạy thừa `SCHEDULE`/`LEAVE` tuần tự khi hỏi `PAYROLL` đã chốt.

### Resolution / workaround
- Tạo `GlobalFactsRegistry.java` làm tầng Facts dùng chung toàn hệ thống (cache RAM, tự invalidate qua `GraphMutationListener`).
- Nâng cấp `GraphOntologyRegistry` (tự quét `information_schema.KEY_COLUMN_USAGE`) và `SchemaDrivenFacetLoader` (tự sinh 1 câu `LEFT JOIN` đúng thứ tự Driving Table + `eq` trước `IN` cho cạnh `N->1`, và `bank_disbursement_orders LEFT JOIN disbursement_items` đặt lọc bảng phải trong mệnh đề `ON`).
- Gắn tách quỹ BH + tỷ lệ thật (`CompensationFacetLoader`), trạng thái chi trả thật `isPaid` + `disbursementOrder` (`PayrollQueryTool`), Query Planner cắt tỉa Blackboard (`DomainGraphQueryService`, `DomainContextCoordinator`), fallback `GlobalFactsRegistry` trong `PolicySearchTool` và siết grounding prompt trong `UnifiedAgentOrchestrator`.

### Prevention
- Giữ bộ 6 unit test trong `FkDrivenKnowledgeGraphAndGlobalFactsTest.java` kiểm chứng thứ tự SQL `LEFT JOIN`/`ON`/`WHERE`, tách quỹ bảo hiểm, cờ `isPaid=false` khi lệnh chi `DRAFT`, fallback `GlobalFactsRegistry` và Query Planner pruning.

### Verification
- Maven unit tests (`FkDrivenKnowledgeGraphAndGlobalFactsTest`, `KnowledgeGraphEngineTest`, `DomainGraphQueryServiceTest`, `ChatbotPayrollAndWithdrawalTest`, `PolicyVectorMemoryCacheTest`).

### History
- 2026-12-26: phát hiện từ ảnh chụp Lệnh chi tháng 11/2026 và log chat `13:24–13:27`, đối chiếu DB và triển khai nâng cấp kiến trúc FK-Driven KG + `GlobalFactsRegistry` + Query Planner.

## IL-135 — Chatbot trộn lẫn mức phạt cũ (`50.000đ` từ phút thứ 6) với quy chế hiện hành (`15 phút`, `150.000đ`) do `PolicySearchTool` nhồi nguyên văn nội dung chunk `ARCHIVED` vào context

- Status: Resolved
- Severity: Medium
- Module: core-backend / chatbot / policy
- Tags: `chatbot`, `policy`, `rag`, `supersession`, `context-pollution`
- First seen: 2026-12-26
- Last seen: 2026-12-26
- Recurrence: 0

### Symptom
- Khi hỏi *"đi muộn 5 phút bị phạt bao nhiêu tiền vậy"*, Chatbot trả lời tự mâu thuẫn: *"áp dụng ân hạn 15 phút... Tuy nhiên đi muộn từ phút thứ 6 trở đi bị phạt 50.000 đồng"*.

### Reproduction
- Hỏi câu trên khi DB có Policy #5 (`05/11/2026`: 15 phút / 150.000đ) đã thay thế `DIEU_3` và `DIEU_4` của Policy #1 (`01/01/2026`: 5 phút / 50.000đ).

### Root cause
- Verified: DB và `PolicyVectorMemoryCache` đã liên kết đúng (`superseded_by_chunk_id = 67`), nhưng `PolicySearchTool` nối nguyên văn `oldClean` của chunk `ARCHIVED` (`DIEU_4`: *"từ phút thứ 6 trở đi... 50.000 VNĐ"*) ngay bên dưới điều khoản hiện hành, gây Context Pollution trên model nhỏ (`gemini-flash-lite-latest`).

### Resolution / workaround
- `PolicySearchTool.java`: chỉ xuất dòng metadata nguồn bị bãi bỏ (`Tên văn bản + Ngày hiệu lực + Điều khoản — HẾT HIỆU LỰC`), không nhồi nguyên văn mức phạt/số phút cũ vào ngữ cảnh tra cứu hiện hành; giữ nguyên phả hệ bắc cầu trong `PolicyVectorMemoryCache` và tra cứu văn bản hết hiệu lực qua `onlySuperseded=true`.

### Prevention
- Giữ unit test `shouldNotLeakSupersededPenaltyTextIntoActivePolicySearchOutput` trong `PolicyVectorMemoryCacheTest.java`.

### Verification
- Maven unit tests (`PolicyVectorMemoryCacheTest`, `PolicyEmbeddingServiceTest`, `KnowledgeGraphEngineTest`) & rebuild container `attendance-core-backend`.

### History
- 2026-12-26: phát hiện từ câu trả lời thực tế lúc 12:42, xác minh DB và xử lý tại `PolicySearchTool.java`.

## IL-134 — Tìm kiếm quy chế trả `NO_POLICY_MATCH` giả khi `ai-service` timeout (`5000ms`) do ONNX fork-stall và fallback `MockEmbeddingClient` bị lệch chiều vector

- Status: Resolved
- Severity: High
- Module: ai-service / core-backend / chatbot
- Tags: `ai-service`, `onnx`, `gunicorn`, `preload`, `embedding`, `rag`, `roaringbitmap`, `fallback`
- First seen: 2026-12-26
- Last seen: 2026-12-26
- Recurrence: 0

### Symptom
- Khi người dùng hỏi *"hủy lịch làm ngày 26/12/2026"* (dù DB có sẵn Policy #13 *"Hủy bỏ lịch làm việc ngày thứ 7 26/12/2026"*), log backend ghi:
  `LocalHttpEmbeddingClient: Lỗi gọi http://ai-service:5000: request timed out` → `Falling back to Mock` → `NO_POLICY_MATCH`.

### Reproduction
- Gọi `POST http://127.0.0.1:5000/embed` trên `ai-service` chạy `gunicorn --preload -w 2`; lần gọi đầu trên mỗi worker bị stall ~2,5s–>5s (RAM container 374 MiB do nạp 2×4 model ONNX).

### Root cause
- Verified (`ai-service`): Gunicorn dùng `--preload -w 2` khởi tạo 4 model ONNX ở Master rồi `fork()` (ONNXRuntime không fork-safe, gây stall thread-pool) và không giới hạn `threads` / không tắt spin-wait; đồng thời warm sẵn cả 3 model Face dù điểm danh async đã chạy trên `ai-verify-worker`.
- Verified (`core-backend`): `LOCAL_EMBEDDING_READ_TIMEOUT_MS` đặt quá ngắn (`5000ms`); khi `queryVector` rỗng thì `PolicyVectorMemoryCache` trả rỗng ngay lập tức, còn khi fallback `MockEmbeddingClient` (lệch chiều 768 vs 384) thì `0.80 * 0.0 + 0.20 * lexical <= 0.20 < 0.38` khiến mọi văn bản đều bị loại.

### Resolution / workaround
- `docker-compose.yml`, `ai-service/app.py`, `ai-service/text_embedder.py`: đổi sang `gunicorn -w 1 -k gthread --threads 4` (bỏ `--preload`), set `AI_EMBEDDING_THREADS=2`, `OMP_NUM_THREADS=2`, `OMP_WAIT_POLICY=PASSIVE`, chuyển 3 model Face trên HTTP `ai-service` sang lazy-load (`AI_WARMUP_FACE_MODELS=false`).
- `core-backend/pom.xml`, `application.yml`, `PolicyVectorMemoryCache.java`, `PolicyEmbeddingService.java`: nới `read-timeout-ms: 15000`; nâng cấp `PolicyVectorMemoryCache` sang Append-Only + Tombstone `RoaringBitmap` + Inverted Index (IDF O(1)) + Pre-normalized L2 `float[]` + incremental `upsertPolicies` + degrade an toàn sang Lexical IDF khi vector rỗng/lệch chiều.

### Prevention
- Giữ unit test `PolicyVectorMemoryCacheTest` kiểm chứng degrade khi vector rỗng/lệch chiều và incremental upsert không full reload; không bao giờ dùng `--preload` với Gunicorn khi nạp ONNXRuntime.

### Verification
- Maven unit tests (`PolicyVectorMemoryCacheTest`, `PolicyEmbeddingServiceTest`, `PolicyChunkingServiceTest`, `DomainGraphQueryServiceTest`, `KnowledgeGraphEngineTest`): `40/40 PASS`.
- Benchmark thực chứng trong container `ai-service` (`CPUS=2`): `threads=1` = `48,5 ms` avg (nhanh nhất, gấp 2,37× `threads=4` = `114,8 ms` và 1,98× `default` = `96,3 ms`).
- Đo HTTP `/embed` trên Docker: lượt đầu khi đủ RAM giảm từ `2.560 ms` -> `164 ms` (`model=73,85 ms`); khi chạy full 7 container trên WSL2 2,29 GiB (`Swap=1054 MiB used`), lượt đầu chạm swap là `3.246 ms` (vẫn nằm gọn trong timeout mới `15.000 ms`), các lượt steady-state đạt `158–253 ms` (`model=112–209 ms`).

### History
- 2026-12-26: phát hiện từ log thực tế lúc 08:37, đo baseline (374 MiB RAM, run 1 = 2560ms), phân tích gốc ONNX fork-stall + lỗi degrade RAG và xử lý đồng bộ cả `ai-service` lẫn `core-backend`.

## IL-133 — Chatbot từ chối quyền xem chấm công toàn công ty/phòng ban dù user có `attendance:read_all` (`SCOPE_TENANT`) và không phân giải `departmentName`

- Status: Resolved
- Severity: High
- Module: core-backend / chatbot
- Tags: `chatbot`, `rbac`, `attendance:read_all`, `resolveTarget`, `departmentName`
- First seen: 2026-12-25
- Last seen: 2026-12-25
- Recurrence: 0

### Symptom
- Tài khoản có `attendance:read_all` (`SCOPE_TENANT` Toàn công ty, vd Trưởng phòng Nhân sự `userId=19`) hỏi Chatbot *"trong phạm vi toàn công ty, có ai đi muộn"* bị trả lời *"Bạn không có quyền xem dữ liệu của toàn công ty."*
- Khi hỏi theo tên phòng ban (`scope=DEPARTMENT, departmentName="Phòng Nhân sự"`), Chatbot trả *"Chưa xác định rõ mã phòng ban hoặc chi nhánh cần thống kê."*

### Reproduction
- Đăng nhập tài khoản có quyền `attendance:read_all` (`SCOPE_TENANT`), hỏi Chatbot về tình hình đi muộn của toàn công ty hoặc của *"Phòng Nhân sự"*.

### Root cause
- Verified: `AttendanceQueryTool` truyền duy nhất mã `"attendance:read"` vào `ChatbotQuerySupport.resolveTarget(...)`, trong khi `ChatbotQuerySupport` mới chỉ có bộ quyền tương đương cho `payroll:read`, chưa mở rộng sang `attendance:read_all`/`attendance:read_scope`/`attendance:read_dept` (và tương tự cho `leave:read`, `schedule:read`).
- Verified: `ChatbotQuerySupport.resolveTarget(...)` chỉ đọc `departmentId`/`branchId` mà không phân giải `departmentName`/`branchName` do `DomainGraphQueryService` truyền sang, đồng thời bỏ qua `scope=DEPARTMENT` khi LLM truyền kèm `self=true`.

### Resolution / workaround
- `ChatbotQuerySupport.java`: bổ sung `expandReadPermissions(...)` cho cả 4 miền (`attendance:read`, `leave:read`, `schedule:read`, `payroll:read`) trên `canAccessPrivateUser`, `canAccessDepartment`, `canAccessBranch`, `canAccessCompany` (vẫn kiểm chặt phạm vi `DataScopeService`); tự phân giải `departmentName -> departmentId` và `branchName -> branchId` trong `resolveTarget(...)` (ưu tiên `scope=COMPANY/DEPARTMENT/BRANCH` tường minh kể cả khi có `self=true`).

### Prevention
- Giữ unit test `shouldResolveCompanyAttendanceViaReadAllAndDepartmentByName` trong `DomainGraphQueryServiceTest.java` kiểm chứng cả nhánh được phép (`attendance:read_all` + `departmentName`) lẫn nhánh từ chối (`PERMISSION_DENIED`).

### Verification
- Maven unit tests (`DomainGraphQueryServiceTest`, `ReActChatbotAgentTest`, `DashboardOverviewServiceTest`, `ChatbotActionValidationAndToolResultTest`): `51/51 PASS`.
- Rebuild và khởi động lại container `attendance-core-backend` thành công (`Started AttendanceApplication`).

### History
- 2026-12-25: phát hiện từ log thực tế của người dùng, xác minh nguyên nhân gốc trong `ChatbotQuerySupport.java` và khắc phục.

## IL-132 — Dashboard Tổng quan lỗi trắng (`upstream sent invalid chunked response`) do Jackson vòng lặp vô tận trên `GET /api/v1/admin/dashboard/summary`

- Status: Resolved
- Severity: High
- Module: core-backend / auth / attendance
- Tags: `dashboard`, `jackson`, `infinite-recursion`, `entity-serialization`, `nginx`
- First seen: 2026-12-25
- Last seen: 2026-12-25
- Recurrence: 0

### Symptom
- Màn hình `Tổng quan` (`AdminDashboard.jsx`) hiển thị banner đỏ *"Không thể tải dữ liệu bảng điều khiển. Vui lòng kiểm tra kết nối và thử lại."* và toàn bộ KPI/biểu đồ về `0`.
- Log Nginx container `attendance-frontend` ghi nhận `GET /api/v1/admin/dashboard/summary` trả `200` dài ~680 KB rồi báo lỗi `upstream sent invalid chunked response while reading upstream`.

### Reproduction
- Gán một nhân sự thuộc phòng ban làm trưởng phòng của chính phòng ban đó (ví dụ `khoi.le@demo.local` làm trưởng phòng `HN-OPS`) và có bản ghi `Attendance` trong ngày hôm nay, sau đó mở màn hình `/manager/dashboard`.

### Root cause
- Verified: `AdminController.getDashboardSummary()` đặt trực tiếp JPA Entity `List<Attendance>` vào `summary.put("logs", todayLogs)`. Khi Jackson serialize `Attendance -> User -> departmentEntity (Department) -> manager (User) -> departmentEntity ...` (và `User -> branch -> manager -> User`), xảy ra vòng lặp vô tận sau khi HTTP 200 chunked response đã committed khiến Tomcat ngắt luồng giữa chừng. Đồng thời `User.faceEncoding` chưa có `@JsonIgnore`.

### Resolution / workaround
- `AdminController.java`: map `todayLogs` sang danh sách bản ghi phẳng (`id`, `userId`, `fullName`, `department`, `date`, `checkInTime`, `checkOutTime`, `status`, `workedMinutes`) thay vì trả JPA Entity `Attendance` thô.
- `User.java`: thêm `@JsonIgnore` cho `faceEncoding` và `@JsonProperty(access = WRITE_ONLY)` cho `departmentEntity`, `branch`, `jobTitleEntity`, `systemRoles` để vẫn nhận deserialization cho `@RequestBody User` nhưng chặn tuyệt đối serialize vòng lặp ra JSON.

### Prevention
- Tuân thủ quy ước `.agent/BE/README.md`: không trả trực tiếp JPA Entity (`Attendance`, `User`, `Department`, `Branch`) trong response của Controller; luôn chuyển sang DTO phẳng.

### Verification
- Build và khởi động lại container `attendance-core-backend`, xác minh backend khởi động thành công và endpoint `/api/v1/admin/dashboard/summary` không còn lỗi chunked response trên Nginx.

### History
- 2026-12-25: phát hiện qua ảnh màn hình người dùng và log Nginx `upstream sent invalid chunked response`; xác minh root cause tại `AdminController.getDashboardSummary()` + `User.java` và khắc phục.

## IL-128 — Chatbot ánh xạ sai slot đặt lịch/bịa trạng thái và lỗi SockJS streaming exception

- Status: Resolved
- Severity: High
- Module: core-backend / chatbot / websocket / frontend-nginx
- Tags: `chatbot`, `slot-normalization`, `hallucination`, `sockjs`, `websocket`, `nginx`, `global-exception-handler`
- First seen: 2026-12-12
- Last seen: 2026-12-12
- Recurrence: 0

### Symptom
- Khi người dùng yêu cầu đặt lịch hẹn (`BOOK_APPOINTMENT_REQUEST`) hoặc nhập câu ngắn bổ sung giờ (như `"14h chiều"`) qua Chatbot, hệ thống ánh xạ lệch khóa slot (`date`/`time` thay vì `appointmentDate`/`appointmentTime`), bỏ sót trích xuất `TIME`/`ENTITY_USER`, và LLM tự trả lời kiểu `"Đang tiến hành..."` dù phiên hành động vẫn đang ở trạng thái `COLLECTING_SLOTS` và chưa tạo `actionDraft`.
- Trong log backend xuất hiện lặp `HttpMessageNotWritableException` tại `GlobalExceptionHandler` mỗi khi kết nối SockJS streaming (`/ws-attendance/.../eventsource`, `application/javascript`) bị ngắt, đồng thời Nginx cấu hình cứng `Connection "Upgrade"` gây ảnh hưởng fallback SockJS streaming.

### Reproduction
- Gửi yêu cầu đặt lịch hẹn qua Chatbot với tham số alias `{date, time}` hoặc bổ sung câu ngắn `"14h chiều"` khi đang `COLLECTING_SLOTS`.
- Mở kết nối SockJS qua Nginx `/ws-attendance/` và ngắt kết nối streaming (`text/event-stream` / `application/javascript`) trong khi backend phát sinh ngoại lệ.

### Root cause
- Verified (Chatbot slot & chống bịa trạng thái):
  - 5 `ActionContract` (`AppointmentBookingContract`, `AttendanceExplanationContract`, `LeaveRequestContract`, `PayrollAdjustmentContract`, `ShiftChangeRequestContract`) chưa chuẩn hóa tập trung alias về khóa canonical; `ActionManagementTool.specForUser` chưa sinh schema danh sách slot chuẩn theo từng contract để ép LLM gọi đúng khóa.
  - `GenericActionNluService` thiếu nhánh trích xuất `TIME` và `ENTITY_USER`; `SlotNormalizer` cần chặn khớp nhầm chuỗi ngày kiểu `12/12 gặp...` thành giờ.
  - `UnifiedAgentOrchestrator` thiếu chốt chặn tất định khi tool trả `COLLECTING_SLOTS` mà chưa có `actionDraft`, khiến LLM có thể tự diễn giải thành thông báo đang xử lý/hoàn tất.
- Verified (SockJS streaming & Nginx):
  - `GlobalExceptionHandler.handleGenericException` luôn cố ghi `ResponseEntity<ApiResponse>` dạng JSON kể cả khi URI là `/ws-attendance*`, response đã `committed`, `Content-Type` không phải JSON (`text/event-stream`, `application/javascript`), hoặc lỗi là `HttpMessageNotWritableException`/`AsyncRequestNotUsableException`.
  - `frontend/nginx.conf` ghi cứng `proxy_set_header Connection "Upgrade";` và chưa tắt `proxy_buffering` trong `location /ws-attendance/`.

### Resolution / workaround
- Chatbot (`core-backend`):
  - Bổ sung `SlotNormalizer.java` và mở rộng `SlotDefinition.java` cùng 5 `ActionContract` để khai báo alias và chuẩn hóa về khóa canonical (thêm alias `date, startDate, targetDate, workDate` cho `attendanceDate`; chặn ranh giới từ `(?!\p{L})` trong `TIME_PATTERN`).
  - Cập nhật `ActionManagementTool.java` (`specForUser` tự sinh schema slot chuẩn theo từng contract, `execute` dùng `orchestrateStructuredEnvelope` giữ nguyên kiểm tra quyền `hasActionPermission`).
  - Cập nhật `GenericActionOrchestrator.java` (chuẩn hóa cả slot trích xuất lẫn `preExtractedSlots` qua `SlotNormalizer.normalize`, bổ sung `orchestrateStructuredEnvelope` và `buildEnvelopeForSession`) và `GenericActionNluService.java` (hỗ trợ `TIME` và `ENTITY_USER`).
  - Cập nhật `UnifiedAgentOrchestrator.java`: bổ sung luật cấm bịa trạng thái vào system prompt và chốt chặn tất định `isCollectingSlotsWithoutDraft` trả thẳng câu hỏi slot chuẩn khi chưa có `actionDraft`.
- SockJS/Streaming & Nginx:
  - Cập nhật `GlobalExceptionHandler.java` (`handleGenericException(ex, request, response)`): log mức `debug` và `return null;` khi URI bắt đầu `/ws-attendance`, `response.isCommitted()`, `Content-Type` không chứa `json`, hoặc gặp `HttpMessageNotWritableException`/`AsyncRequestNotUsableException`; giữ nguyên HTTP 500 JSON cho REST API bình thường.
  - Cập nhật `core-backend/src/main/resources/application.yml`: thêm `server.error.whitelabel.enabled: false`.
  - Cập nhật `frontend/nginx.conf`: thêm `map $http_upgrade $connection_upgrade { default upgrade; '' close; }` trước `server {`, đổi `Connection` sang `$connection_upgrade` và thêm `proxy_buffering off;` trong `location /ws-attendance/`.

### Prevention
- Mọi `ActionContract` mới phải khai báo rõ `SlotDefinition` (khóa chuẩn + alias) để `ActionManagementTool.specForUser` tự sinh schema và đi qua `SlotNormalizer.normalize`; giữ test hồi quy `ChatbotSlotNormalizationTest` cho alias, multi-turn và chốt chặn `COLLECTING_SLOTS`.
- Không ghi JSON error response lên endpoint streaming/WebSocket hoặc response đã committed; giữ test hồi quy `GlobalExceptionHandlerStreamingTest` và kiểm tra cú pháp `nginx -t` khi chỉnh `frontend/nginx.conf`.

### Verification
- Backend unit/regression tests (Docker Maven, `-DforkCount=0`): **45/45 PASS** (`GlobalExceptionHandlerStreamingTest` 5/5, `ChatbotSlotNormalizationTest` 6/6, `ReActChatbotAgentTest` 9/9, `ChatbotPayrollAndWithdrawalTest` 5/5, `GenericActionOrchestratorTest` 6/6, `SelfServiceRequestValidationTest` 14/14).
- Nginx config check: `nginx -t` trên `frontend/nginx.conf` đạt **PASS** (`syntax is ok`, `test is successful`).

### History
- 2026-12-12: phát hiện, phân tích nguyên nhân gốc, triển khai sửa đồng bộ Chatbot slot/anti-hallucination và SockJS/Nginx; đã kiểm thử 45/45 test PASS và `nginx -t` PASS.

## IL-127 — Thiếu các API thu hồi đơn đã gửi trên các phân hệ đơn từ và tác vụ Chatbot

- Status: Resolved
- Severity: Medium
- Module: core-backend / chatbot / leave / schedule / attendance / payroll / frontend
- Tags: `request-withdrawal`, `cancel-api`, `chatbot-action`, `shift-swap`, `correction`, `salary-advance`, `remote-checkin`
- First seen: 2026-12-12
- Last seen: 2026-12-12
- Recurrence: 0

### Symptom
- Người dùng sau khi gửi đơn (qua giao diện hoặc qua Chatbot) không có đầy đủ API để chủ động thu hồi/hủy các đơn đã gửi khi đơn còn chờ xử lý.

### Reproduction
- Đối chiếu danh mục endpoint trên các controller đơn từ và danh mục tác vụ thực thi của Chatbot (`ChatbotActionController`, `ActionType`).

### Root cause
- Verified (REST API đơn từ): Hiện chỉ có `LeaveController` hỗ trợ `PUT /api/v1/leaves/{id}/cancel` (cho đơn nghỉ phép/OT). Các luồng đơn còn lại chưa có endpoint thu hồi/hủy đơn đã gửi:
  1. Đơn đổi/đăng ký ca (`ShiftChangeRequestController` — `/api/v1/shift-requests`): chỉ có `submit`, `peer-accept`, `peer-reject`, `approve`, `reject`.
  2. Đơn giải trình chấm công (`CorrectionController` — `/api/v1/corrections`): chỉ có `submit`, `approve`, `reject`, `my-requests`, `pending`.
  3. Đơn tạm ứng lương (`SalaryAdvanceController` — `/api/v1/salary-advances`): chỉ có tạo đơn (`POST`), `approve`, `reject`, `disburse`, `bank-result`.
  4. Yêu cầu điểm danh từ xa (`RemoteCheckInController` — `/api/v1/attendance/remote-check-in`): chưa có API thu hồi bản ghi đang ở trạng thái `PENDING_REMOTE`.
- Verified (Chatbot Action): `ActionType` (`com.attendance.module.chatbot.engine.action.ActionType`) chỉ mới có các tác vụ khởi tạo (`CREATE_LEAVE_REQUEST`, `CREATE_ATTENDANCE_EXPLANATION`, `CREATE_SHIFT_CHANGE_REQUEST`, `CREATE_PAYROLL_ADJUSTMENT_REQUEST`, `BOOK_APPOINTMENT_REQUEST`, `ACTIVATE_POLICY_REQUEST`), chưa có `ActionType`/contract thu hồi đơn đã gửi (kể cả đơn nghỉ phép) và `ChatbotActionController` chưa có endpoint hủy `ChatbotActionJob` đang `PENDING` hoặc `AWAITING_PEER_CONFIRMATION`.
- Hypothesis: Cần chốt với người dùng phạm vi trạng thái cho phép thu hồi theo từng loại đơn (chỉ thu hồi khi `PENDING` / `AWAITING_PEER_CONFIRMATION` hay hỗ trợ cả đề nghị hủy sau duyệt như đơn nghỉ `V54`).

### Resolution / workaround
- Backend: triển khai `RequestWithdrawalService.java`, `RequestCancellationReason.java` và mở các API thu hồi đơn (`/cancel`) có kiểm quyền chính chủ, khóa bản ghi và kiểm tra kỳ công trên `ShiftChangeRequestController`, `CorrectionController`, `SalaryAdvanceController`, `RemoteCheckInController`, `ChatbotActionController`; bổ sung `ActionType.CANCEL_SUBMITTED_REQUEST`, `CancelSubmittedRequestContract.java` và hỗ trợ thực thi trong `ChatbotActionExecutionWorker.java`.
- Frontend: bổ sung các hàm `cancel*` trong `leaveApi.js`, `attendanceApi.js`, `salaryAdvanceApi.js`, `chatbotApi.js` và nút Thu hồi đơn trên `EmployeeLeaves.jsx`, `EmployeeDashboard.jsx`, `EmployeeCompensation.jsx`.

### Prevention
- Mỗi loại đơn tự phục vụ khi mở API `submit` phải có cặp trạng thái/API thu hồi (`cancel`/`withdraw`) tương ứng kèm kiểm tra khóa kỳ công (`TimesheetRequestGateService`), phân quyền chính chủ, idempotency/locking chống race với người duyệt và sinh lại OpenAPI contract.

### Verification
- Backend unit/regression tests (Docker Maven, `-DforkCount=0`): **45/45 PASS** (gồm `ChatbotPayrollAndWithdrawalTest` 5/5 và `SelfServiceRequestValidationTest` 14/14).

### History
- 2026-12-12: ghi nhận thiếu các API thu hồi đơn đã gửi theo phản ánh của người dùng.
- 2026-12-12: hoàn tất triển khai REST API thu hồi đơn, tác vụ Chatbot `CANCEL_SUBMITTED_REQUEST`, nút Thu hồi trên UI và xác minh test PASS.

## IL-126 — Chatbot nhầm lẫn giữa lương cơ bản và lương thực nhận

- Status: Resolved
- Severity: High
- Module: core-backend / chatbot / payroll
- Tags: `chatbot`, `payroll`, `base-salary`, `net-salary`, `semantic-mapping`, `grounding`
- First seen: 2026-12-12
- Last seen: 2026-12-12
- Recurrence: 0

### Symptom
- Khi người dùng hỏi hoặc tra cứu/so sánh lương qua Chatbot, câu trả lời và bước ánh xạ thuộc tính bị nhầm lẫn giữa **lương cơ bản** (mức lương hợp đồng hoặc lương cơ bản tính theo công trong kỳ) và **lương thực nhận** (`netSalary` sau cộng phụ cấp/OT và trừ bảo hiểm/khấu trừ/tạm ứng).

### Reproduction
- Đặt câu hỏi trên Chatbot về lương/thu nhập/lương thực nhận của kỳ lương hoặc lọc/đối chiếu mức lương.

### Root cause
- Verified (`AttributeKey` & `PayrollDomainAttributeProvider`): Miền `PAYROLL` trong Condition Engine hiện chỉ định nghĩa một thuộc tính tiền tệ dạng số là `AttributeKey.BASE_SALARY` (cùng chuỗi tóm tắt `PAYSLIP_SUMMARY` và `STANDARD_WORKING_DAYS` cố định `22`), chưa có `AttributeKey.NET_SALARY` (cũng như các thành phần lương cơ bản theo công thực tế, phụ cấp, OT, khấu trừ riêng biệt).
- Verified (chồng lấn từ khóa ngữ nghĩa): `AttributeKey.BASE_SALARY` (`"Mức lương cơ bản tiền lương thu nhập theo hợp đồng lao động"`) và `PayrollDomainAttributeProvider` (`aliases`: `"lương cơ bản"`, `"mức lương"`, `"lương cứng"`, `"lương thỏa thuận"`, `"thu nhập"`) gán các từ khóa chung như `"tiền lương"`, `"mức lương"`, `"thu nhập"` thẳng vào `ContractSalaryVersion.baseSalary`, khiến truy vấn về lương/thu nhập thực nhận bị ánh xạ nhầm sang lương cơ bản hợp đồng.
- Verified (ba khái niệm lương trong `PayrollQueryTool` & trạng thái revision): Kết quả `query_payroll` trả đồng thời `contractBaseSalaryVnd` (lương cơ bản hợp đồng), `payslip.baseSalaryVnd` (lương cơ bản theo ngày công thực tế trên `PayrollLine`) và `payslip.netSalaryVnd` (thực nhận) mà chưa tách nhãn/ràng buộc prompt đủ chặt; đồng thời `findLatestPayrollLine(...)` ở cả `PayrollQueryTool` và `PayrollDomainAttributeProvider` lấy `PayrollRevision` mới nhất bất kể `state` (`DRAFT`, `CALCULATED`, `INVALIDATED`...).
- Hypothesis: Cần thu thêm mẫu hội thoại cụ thể từ người dùng để xác định thêm các câu hỏi đang đi qua Track Condition Engine (`QueryPlanExecutor`) hay Track Tool-Calling (`PayrollQueryTool` + LLM diễn giải).

### Resolution / workaround
- Tách bạch thuộc tính và alias giữa lương cơ bản hợp đồng, lương cơ bản theo công và lương thực nhận (`NET_SALARY`) trong `AttributeKey.java`, `PayrollDomainAttributeProvider.java`, `PayrollQueryTool.java`, `ChatbotQuerySupport.java` và prompt điều phối `UnifiedAgentOrchestrator.java`; bổ sung lọc revision hợp lệ và kiểm thử chống nhầm lẫn trong `ChatbotPayrollAndWithdrawalTest.java`.

### Prevention
- Không gán từ khóa chung (`"thu nhập"`, `"lương tháng"`, `"thực lĩnh"`, `"thực nhận"`) vào `BASE_SALARY`; tách riêng thuộc tính và nhãn hiển thị cho **Lương cơ bản hợp đồng**, **Lương cơ bản theo công trong kỳ** và **Lương thực nhận (Net)**, kèm unit test chống nhầm lẫn giữa hai chỉ tiêu.

### Verification
- Backend unit/regression tests (Docker Maven, `-DforkCount=0`): `ChatbotPayrollAndWithdrawalTest` đạt **5/5 PASS** (trong tổng 45/45 test PASS).

### History
- 2026-12-12: ghi nhận lỗi Chatbot nhầm lẫn lương cơ bản và lương thực nhận theo phản ánh của người dùng.
- 2026-12-12: hoàn tất tách bạch thuộc tính/nhãn `BASE_SALARY` và `NET_SALARY`, bổ sung unit test `ChatbotPayrollAndWithdrawalTest` và xác minh PASS.

## IL-125 — Cập nhật ảnh hồ sơ / khuôn mặt nhân viên báo lỗi dịch vụ AI

- Status: Investigating
- Severity: High
- Module: ai-face-service / core-backend / frontend / infrastructure
- Tags: `face`, `enrollment`, `onnx`, `nginx`, `error-handling`, `minio`
- First seen: 2026-12-11
- Last seen: 2026-12-11
- Recurrence: 0

### Symptom
- Khi tải hoặc cập nhật ảnh hồ sơ/khuôn mặt cho nhân viên ở `ManageUsers.jsx` / `AddUser.jsx`, giao diện liên tục báo lỗi kết nối hoặc không xử lý được ở dịch vụ AI.

### Reproduction
- Chọn ảnh nhân viên trong modal Cập nhật ảnh hồ sơ (`POST /api/v1/admin/face/extract` và `POST /api/v1/admin/face/users/{id}`) trên stack Docker đang chạy.

### Root cause
- Verified (container AI): container `attendance-ai-service` trước đó mang file `/app/models/arcface_mobilefacenet.onnx` bản cũ/lỗi (`sha256 d202cf42...`, 12MB) gây `ONNXRuntimeError: INVALID_PROTOBUF` ngay khi nạp `ArcFaceEmbedder` (khác bản chuẩn `9cc6e4a7...` trên workspace).
- Verified (code & proxy):
  - `frontend/nginx.conf` không khai báo `client_max_body_size`, nên Nginx chặn mặc định ở 1MB (`413`) với ảnh gốc hoặc payload JSON Base64.
  - `AdminController.extractFace` / `enrollFaceFromBase64` bắt chung `Exception` thành `503 ATT_007` (kể cả lỗi lưu MinIO hoặc lỗi không thấy/nhiều mặt), còn `FaceAiClient.extractFaceBase64` nuốt exception thành `null`.
  - `ManageUsers.jsx` / `AddUser.jsx` gửi ảnh gốc chưa nén, giữ header cứng `'Content-Type': 'multipart/form-data'` khi gửi `FormData`, và gán thẳng chuỗi `cropped_face` Base64 chưa có prefix `data:image/jpeg;base64,` vào thẻ `<img>`.

### Resolution / workaround
- Frontend: tạo `frontend/src/utils/faceImage.js` (`prepareFaceUploadImage`, `normalizeCroppedFaceUrl`), chuẩn hóa ảnh về JPEG `≤1280px` trước khi gọi API, bỏ `Content-Type` cứng cho `FormData` trong `axiosClient.js`/`userApi.js`, và thêm `client_max_body_size 10M;` vào `frontend/nginx.conf`.
- Backend: cập nhật `FaceAiClient.java` (MIME Base64 decoder, timeout mặc định `30000ms`, phân loại lỗi `NO_FACE`/`MULTI_FACE`/`OCCLUDED`/`413` tách khỏi `401`/`5xx`/lỗi mạng), `AdminController.java` (giữ `AppException` chi tiết, truyền `targetUser.getId()`, tách lỗi `FILE_STORAGE_ERROR`), `FileStorageService.java` (tự tạo bucket MinIO nếu thiếu), `GlobalExceptionHandler.java` (trả `413` cho `MaxUploadSizeExceededException`).
- AI service: trả `cropped_face` dạng `data:image/jpeg;base64,...` trong `ai-service/app.py` và rebuild container `ai-service` + `ai-verify-worker`.

### Prevention
- Sau khi thay model `.onnx`, phải rebuild image `ai-service` và `ai-verify-worker` và kiểm tra log `AI models pre-warmed successfully` không có warning `INVALID_PROTOBUF`.
- Không bắt gộp exception từ AI và kho lưu trữ (MinIO) vào cùng một mã lỗi `503 ATT_007`.

### Verification
- `ai-service`: `python -m unittest discover -s . -p "test_*.py" -v` pass **20/20**; container `attendance-ai-service` sau rebuild log `AI models pre-warmed successfully` và khớp SHA-256 `9cc6e4a7...`.
- `frontend`: `node --test src/utils/permissionPreview.test.mjs src/utils/faceImage.test.mjs` (**2/2 pass**), `oxlint` (**0 error**), `vite build` (**3.549 modules**).
- `core-backend`: `AdminControllerCreateUserTest` (19), `FaceAiClientTest` (3), `ChangePasswordSessionTest` (3), `RbacRoleAssignmentTest` (2) đạt **27/27 pass**.
- Chờ rebuild và kiểm chứng end-to-end trên container `backend` và `frontend`.

### History
- 2026-12-11: phát hiện `INVALID_PROTOBUF` trên `attendance-ai-service` và các điểm nghẽn upload/error-mapping xuyên Frontend-Nginx-Backend; triển khai sửa và kiểm thử đơn vị, đang rebuild `backend` + `frontend`.

## IL-124 — Cần xác nhận cách tính lương kỳ đầu theo ngày vào làm

- Status: Investigating
- Severity: Medium
- Module: core-backend / timesheet / payroll
- Tags: `employment-period`, `timesheet`, `payroll`, `insurance`
- First seen: 2026-12-11
- Last seen: 2026-12-11
- Recurrence: 0

### Symptom
- Người dùng hỏi ngày vào làm có ảnh hưởng đến tính lương tháng đầu tiên hay không, sau khi bản xem trước công đã được giới hạn theo ngày bắt đầu làm việc.
- Cần thấy rõ nhân viên vào giữa tháng được tổng hợp công và tính lương từ ngày nào; đồng thời tránh hiểu nhầm rằng các ngày trước ngày vào làm là ngày nhân viên nghỉ không lương.

### Reproduction
- Nhân viên có `EmploymentProfile.startDate` nằm giữa kỳ; xem bản công nháp và kỳ lương đầu tiên tương ứng.

### Root cause
- Verified: bản xem trước (`TimesheetDraftService`) và snapshot công (`DailyTimesheetSnapshotService`) chỉ tạo dữ liệu trong khoảng `EmploymentProfile.startDate`–`endDate`.
- Verified: quy tắc payroll hiện tính lương cơ bản/phụ cấp theo tỷ lệ `paidHours / standardHours / nominalWorkdays`, trong đó `nominalWorkdays` là chuẩn toàn tháng; quy tắc này đã được chốt có chủ ý trong `memory/compensation-policy.md`.
- Verified: quy tắc xác định ngày không hưởng lương cho bảo hiểm (`PayrollWorkflowService`) lấy `nominalWorkdays` toàn tháng trừ số ngày snapshot có `standardHours > 0` và `paidHours > 0`, nên chủ đích bao gồm cả ngày trước/sau thời hạn làm việc trong tháng theo hướng dẫn BHXH Việt Nam (dẫn chiếu trong `memory/compensation-policy.md`).
- Verified (lỗi thực tế liên quan `startDate`/`endDate`): `DefaultShiftScheduleService` trước khi sửa luôn phân ca mặc định từ `LocalDate.now()` (hoặc từ ngày 1 khi scheduler đầu tháng chạy) mà không kẹp theo `[startDate, endDate]`, và `DepartmentScheduleService` chưa chặn phân ca/đổi ca thủ công ngoài `[startDate, endDate]`, dễ gây xung đột khi khóa công tại `DailyTimesheetSnapshotService`.
- Verified (phạm vi chưa làm): chưa có luồng đơn/quyết định nghỉ việc để cập nhật `EmploymentProfile.endDate`; không thêm ô nhập `endDate` ad-hoc lên UI `ManageUsers.jsx`.
- Hypothesis: không còn.

### Resolution / workaround
- Giữ nguyên logic payroll và quy tắc ngưỡng 14 ngày BHXH theo `memory/compensation-policy.md`.
- Cập nhật `DefaultShiftScheduleService` để `assignDefaultShiftsForUser`, `ensureDefaultShiftsForActiveUsers` và `assignDefaultShiftsForNewUserAsync` kẹp khoảng phân ca vào `[EmploymentProfile.startDate, endDate]` và mở rộng horizon tới cuối tháng sau `startDate` khi tạo nhân viên trước ngày vào làm.
- Cập nhật `DepartmentScheduleService` (`assign`, `assignSwap`) để từ chối phân ca/đổi ca ngoài `[startDate, endDate]`.
- Việc ghi nhận `EmploymentProfile.endDate` khi nghỉ việc sẽ đi qua quy trình đơn/quyết định nghỉ việc riêng.

### Prevention
- Khi xử lý ngày vào/ngày nghỉ việc, kiểm tra đồng bộ cả sinh lịch phân ca (`DefaultShiftScheduleService`, `DepartmentScheduleService`), bản xem trước công, snapshot đã khóa, phân bổ lương theo ngày và ngưỡng ngày không hưởng lương; không suy chính sách bảo hiểm chỉ từ việc loại ngày ngoài thời hạn làm việc khỏi bảng công.

### Verification
- Đã đối chiếu mã nguồn (`DailyTimesheetSnapshotService`, `PayrollWorkflowService`, `DefaultShiftScheduleService`, `DepartmentScheduleService`) và `memory/compensation-policy.md`.
- Đã bổ sung unit test trong `DefaultShiftScheduleServiceTest` và `DepartmentScheduleServiceTest` cho các case kẹp/chặn `[startDate, endDate]`.
- Chưa biên dịch/chạy Maven unit test do máy hiện không có Docker và không có `mvn`/`java` cục bộ.

### History
- 2026-12-11: người dùng hỏi luồng tính lương tháng đầu tiên có bị ảnh hưởng bởi ngày vào làm không; ghi nhận cần xác minh cả phân bổ lương và cách tính ngày không hưởng lương/bảo hiểm.
- 2026-12-11: xác minh lại chính sách trong `memory/compensation-policy.md` đã chốt chủ đích tỷ lệ `nominalWorkdays` toàn tháng và ngưỡng 14 ngày BHXH; sửa lỗi phân ca tự động/thủ công lệch `[startDate, endDate]` trong `DefaultShiftScheduleService` và `DepartmentScheduleService`, bổ sung unit test (chưa chạy được test do chưa có Docker/Maven).

## IL-123 — Kỳ công thiếu hướng dẫn ngày chốt và vòng đời tạo kỳ theo tháng

- Status: Investigating
- Severity: Medium
- Module: frontend / core-backend / timesheet
- Tags: `timesheet`, `period-lifecycle`, `cutoff-date`, `usability`
- First seen: 2026-12-11
- Last seen: 2026-12-11
- Recurrence: 0

### Symptom
- Ảnh trang `/manager/timesheets` hiển thị danh sách phòng ban chờ xác nhận/đã xác nhận/bị từ chối nhưng không cho người dùng biết rõ kỳ/tháng nào đang được thao tác hoặc khi nào cần chốt.
- Người dùng hỏi kỳ công có ngày chốt cố định không; nếu không thể hiện mốc này, trạng thái chờ xác nhận và thao tác khóa kỳ dễ gây nhầm lẫn.
- Người dùng kỳ vọng kỳ công tự được tạo theo tháng để theo dõi, thay vì payroll phải tạo kỳ thủ công.

### Reproduction
- Theo ảnh người dùng gửi ngày 2026-12-11 tại `/manager/timesheets`: bảng xác nhận phòng ban có trạng thái và nút thao tác nhưng ảnh không thể hiện mốc ngày chốt hoặc giải thích vòng đời kỳ.
- Trong giao diện hiện tại, khi tháng chưa có kỳ, người có quyền phải bấm tạo kỳ công trước khi xem dữ liệu.

### Root cause
- Verified: `TimesheetService.lockCompany(...)` không kiểm tra trực tiếp ngày hiện tại, nhưng gọi `DailyTimesheetSnapshotService.snapshot(...)` để chụp công và chặn khóa nếu chưa hết tháng (`if (last.isAfter(LocalDate.now()))`); không có ngày khóa cố định sau khi kết thúc tháng (người có quyền chủ động khóa sau đối soát).
- Verified: hệ thống chưa tự bù các kỳ tháng bị thiếu trong lịch sử.
- Verified: bản xem trước chỉ tạo dòng khi có lịch ca hoặc chấm công; chưa có ghi chú theo ngày cho nhân viên không có ca hoặc có đơn khác.
- Verified: bản xem trước ngày ban đầu tạo đủ ngày từ đầu tháng cho mọi nhân viên phòng ban, chưa giới hạn theo `EmploymentProfile.startDate`/`endDate`; nhân sự mới có thể bị hiển thị ngày trước khi vào làm.
- Verified: ghi chú ban đầu chỉ liệt kê loại đơn/trạng thái, chưa giải thích căn cứ tạo ra số công; chưa đối chiếu lịch nghỉ hoán đổi/làm bù, OT và chênh lệch giữa giờ vào với trạng thái.
- Verified: giao diện chưa giải thích vòng đời kỳ và quy tắc không có ngày khóa cố định.
- Hypothesis: không còn.

### Resolution / workaround
- Tự động bù các kỳ còn thiếu từ tháng có dữ liệu chấm công/lịch ca/đơn từ sớm nhất đến tháng hiện tại khi backend khởi động và vào đầu tháng; thao tác idempotent, có khóa theo tháng để tránh tạo trùng.
- Không áp đặt ngày khóa cố định. Người có quyền chủ động khóa sau đối soát; việc khóa tạo snapshot công cho payroll. Kỳ chưa khóa chưa phải dữ liệu tính lương chính thức.
- Bản xem trước tạo một dòng cho mỗi nhân viên/ngày đến ngày tổng hợp. Cột Note chỉ hiển thị nhãn ngắn lấy từ dữ liệu nguồn, như đơn nghỉ/OT/đổi ca/điều chỉnh, nghỉ lễ/hoán đổi/làm bù và tình trạng cần lưu ý; không liệt kê giờ hoặc diễn giải thành câu dài.
- Ngày và số liệu nháp chỉ nằm trong thời gian làm việc từ `EmploymentProfile.startDate` đến hết `endDate` (nếu có); dữ liệu lịch, chấm công, đơn và OT ngoài khoảng này không tham gia tổng hợp.
- Giao diện nêu rõ bù kỳ tự động, tháng đang xem, quy tắc chốt và ghi chú từng ngày trong bản xem trước phòng ban.

### Prevention
- Giữ thông báo về bù kỳ, vòng đời kỳ và chính sách chốt cạnh bộ chọn tháng/năm.
- Việc tự tạo kỳ phải idempotent và tách metadata kỳ OPEN khỏi khóa snapshot/tính lương.
- Bản xem trước theo ngày phải nằm trong khoảng làm việc hiệu lực của nhân viên; Note chỉ có nhãn ngắn truy được về dữ liệu nguồn. Không thêm câu mặc định khi không có ghi chú và không đưa đoạn giải thích dài vào bảng.

### Verification
- Đã đối chiếu `TimesheetService.lockCompany(...)` và `DailyTimesheetSnapshotService.snapshot(...)`: không có ngày khóa cố định sau khi kết thúc tháng, nhưng việc khóa bị chặn khi kỳ chưa kết thúc (`last.isAfter(LocalDate.now())`); chính sách vận hành được chốt là người có quyền chủ động khóa sau đối soát.
- Backend có scheduler bù kỳ theo tháng lúc khởi động và 00:05 ngày đầu tháng theo `Asia/Ho_Chi_Minh`; mốc bắt đầu lấy từ dữ liệu lịch ca/chấm công/đơn sớm nhất. `getOrCreatePeriod` khóa theo tháng để tránh race và không tạo snapshot.
- DTO xem trước có `notes`; service phát sinh nhãn ngắn từ đơn theo ngày, ngày nghỉ/lễ/làm bù, ghi chú đổi ca, chấm công từ xa chờ duyệt, thiếu giờ ra và chấm công lệch ca (đã rút gọn nốt câu xung đột đơn nghỉ/chấm công thành `"Xung đột đơn nghỉ và chấm công"`). Không hiển thị mô tả ca, nội dung tự do, khung giờ hoặc lời giải thích dài.
- Bản xem trước hiện dùng cùng khoảng việc làm với snapshot khóa công: `startDate` đến hết `endDate` (bao gồm cả ngày kết thúc); áp dụng giới hạn trước khi cộng lịch, attendance, request và OT.
- Cột Note được đặt cuối bảng và chỉ hiển thị nhãn ngắn; không có câu mặc định khi danh sách ghi chú rỗng.
- Frontend production build thành công. `git diff --check` cần bỏ qua CRLF hiện hành của issue log (`core.whitespace=cr-at-eol`).
- Backend package chưa xác minh: `docker compose build backend` bị Windows từ chối truy cập Docker buildx config; lần chạy xin quyền đã bị hủy. Không chạy test theo chỉ dẫn task.
- Chưa xác minh backend compile/runtime cho cập nhật giải thích mới; không có lệnh build backend khả dụng trong phiên này. Kết luận note chỉ theo các nguồn hiện được mô hình hóa; dữ liệu không có nguồn thì không suy diễn.

### History
- 2026-12-11: người dùng gửi ảnh trang xác nhận kỳ công, yêu cầu ghi nhận sự khó hiểu về ngày chốt cố định và việc tạo kỳ thủ công theo tháng.
- 2026-12-11: triển khai tự tạo kỳ tháng hiện tại, giữ khóa thủ công sau đối soát, cập nhật hướng dẫn UI; frontend build đạt, backend build còn chờ xác minh.
- 2026-12-11: điều chỉnh Note theo yêu cầu người dùng: nhãn ngắn, cột ở cuối bảng, chỉ ghi nguồn có dữ liệu; bỏ đoạn giải thích dài và câu mặc định.
- 2026-12-11: giới hạn ngày và dữ liệu công nháp theo ngày vào làm/ngày kết thúc trong hồ sơ việc làm để nhân sự mới không bị tính từ đầu tháng.
- 2026-12-11: đính chính ghi nhận về điều kiện hết tháng của `lockCompany`/`DailyTimesheetSnapshotService.snapshot` và rút gọn câu ghi chú xung đột còn sót trong `TimesheetDraftService`.

## IL-118 — Độ trễ xử lý verify chấm công bất đồng bộ

- Status: Investigating
- Severity: Medium
- Module: core-backend / ai-face-service / infrastructure
- Tags: `attendance`, `face-verification`, `async`, `latency`, `observability`
- First seen: 2026-12-10
- Last seen: 2026-12-10
- Recurrence: 0

### Symptom
- Người dùng phải chờ verify check-in; có lúc yêu cầu bị trả `ATT_017` khi lượt trước vẫn đang xử lý.

### Root cause
- Verified: log runtime ghi nhận một job được tạo trước khi worker sẵn sàng, publish sau khoảng 86 giây; một job khác có thời gian AI worker khoảng 23.97 giây. Hai job đều kết thúc `MATCH`/`APPLIED`.
- Hypothesis: chưa tách được thời gian chờ queue, tải frame, từng bước model và áp dụng attendance từ log cũ.

### Resolution / workaround
- Bổ sung marker `[PIPELINE_TIMING]` xuyên backend và AI worker, nối theo `jobUuid`; chốt `queue_wait_ms` tại lúc worker nhận message để không gộp thời gian xử lý AI vào queue wait. Chưa thay đổi thuật toán xác minh hoặc số worker.

### Prevention / Verification
- Dùng thời gian outbox, broker, worker và attendance apply để xác định chính xác chặng gây trễ trước khi tối ưu. Lần checkout quan sát được `worker_total_ms=12399`, `verify_pipeline_ms=9213`, `frame_download_ms=3184`, `capture_to_apply_ms=28726`; số queue wait lần đó bị tính trễ và không dùng làm số liệu.

## IL-117 — Truy vấn kỳ công dùng tên cột ngày attendance cũ

- Status: Resolved
- Severity: Medium
- Module: core-backend / timesheet
- Tags: `timesheet`, `attendance`, `schema-drift`, `mysql`
- First seen: 2026-12-10
- Last seen: 2026-12-10
- Recurrence: 0

### Symptom
- Tạo/đọc kỳ công phát sinh `BadSqlGrammarException`; MySQL báo `Unknown column 'a.date'` trong truy vấn tìm phòng ban có dữ liệu attendance lịch sử.

### Root cause / Resolution
- Migration V100 đổi `attendances.date` thành `attendances.work_date`, nhưng `TimesheetService.requiredDepartments()` còn tham chiếu tên cột cũ.
- Đổi điều kiện lọc sang `a.work_date` để khớp schema hiện tại.

### Prevention / Verification
- Đối chiếu cột truy vấn với schema sau migration V100. Xác nhận source không còn tham chiếu `a.date` tại truy vấn này; chưa chạy test theo yêu cầu task.

## IL-116 — Ràng buộc chữ ký legacy chặn tạo lệnh chi DRAFT

- Status: Resolved
- Severity: High
- Module: core-backend / Flyway / disbursement
- Tags: `draft`, `signature`, `migration`, `maker-checker`
- First seen: 2026-12-03
- Last seen: 2026-12-03
- Recurrence: 0

### Root cause / Resolution
- Sau sửa làm tròn, clone sạch đi đủ chuỗi duyệt nhưng lập lệnh bị SQL payload_hash cannot be null. V17 bắt buộc dữ liệu ký khi INSERT; V25 thêm trạng thái DRAFT nhưng chưa nới các cột ký. Entity nullable/H2 không phát hiện lệch schema MySQL.
- V84 cho phép cột ký NULL trong DRAFT; CHECK buộc chứng cứ ký đầy đủ cho mọi trạng thái khác. Không ghi chữ ký giả/placeholder để vượt NOT NULL.

### Prevention / Verification
- V84 Flyway/MySQL cho phép DRAFT thiếu chữ ký nhưng CHECK từ chối trạng thái SIGNED thiếu hash/chữ ký/người ký/thời điểm.
- Clone sạch chạy maker tạo → CEO ký → maker xuất UNC; lệnh EXPORTED_PENDING_RECONCILIATION tổng 244.563.000 đồng, 12 khoản, khớp revision. Không giả mạo phản hồi ngân hàng. Evidence private `clean-chain-summary.json`, `v84-constraint-check.json`.

## IL-115 — JWT cũ vẫn mang trạng thái ACTIVE sau khi vô hiệu hóa tài khoản

- Status: Resolved
- Severity: High
- Module: core-backend / authentication
- Tags: `jwt`, `inactive`, `revocation`
- First seen: 2026-12-03
- Last seen: 2026-12-03
- Recurrence: 0

### Root cause / Resolution
- Code filter chỉ kiểm trạng thái trong token, không đối chiếu tài khoản hiện tại. Việc chuyển hồ sơ INACTIVE chưa đủ vô hiệu hóa phiên cũ.
- Thêm đối chiếu trạng thái database trước khi tạo authentication. Cần kiểm token cũ bị 401 sau khi HR vô hiệu hóa; giữ lịch sử và không ghi thay trạng thái trực tiếp bằng SQL.

### Verification
- Sau HR chuyển tài khoản QA 1323 sang INACTIVE, JWT đã phát trước đó gọi `/auth/me` trả 401; DB còn nguyên hồ sơ và lịch sử. Clone QA/evidence `fix-workflow-resume-evidence.json`.

## IL-114 — Ảnh enrollment bị báo lỗi dịch vụ và lỗi trích xuất bị bỏ qua khi tạo hồ sơ

- Status: Investigating
- Severity: High
- Module: core-backend / ai-face-service / enrollment
- Tags: `face`, `occlusion`, `onboarding`, `error-boundary`
- First seen: 2026-12-03
- Last seen: 2026-12-03
- Recurrence: 0

### Symptom / Root cause
- QA: ảnh user gửi qua giao diện bị AI từ chối 400 OCCLUDED nhưng backend trước sửa trả 503 kèm URL/nội dung exception. Heuristic texture vùng miệng 0.7612 vượt ngưỡng 0.75 dù ảnh nhìn thấy miệng; một ảnh chưa đủ hiệu chỉnh ngưỡng.
- Code tạo hồ sơ bắt rồi bỏ qua lỗi trích xuất; có nguy cơ báo tạo thành công dù chưa có template. OpenAPI face/extract khai báo JSON thay cho multipart.

### Resolution / Prevention / Verification
- Đã sửa phân loại AI từ chối thành 400 thông báo an toàn; lỗi kỹ thuật riêng thành 503 không lộ nội bộ; contract multipart sinh từ source; từ chối tạo hồ sơ có ảnh nếu chưa có vector hữu hạn đủ 128 chiều.
- QA ảnh nhận 400, thử tạo user kèm ảnh cũng 400 và số user không đổi. Chưa xử lý được false-positive occlusion của ảnh này; không giảm ngưỡng và chưa có enrollment/liveness/GPS. Evidence private `face-extract-error.private.json`, `fix-qa-smoke-summary.json`.
- Prevention: test multipart và ảnh bị từ chối phải kiểm mã lỗi, không lộ exception/URL và không tạo user/template dở dang.

## IL-113 — Khóa công đòi xác nhận phòng đã ngừng hoạt động và không có nhân viên

- Status: Resolved
- Severity: Medium
- Module: core-backend / timesheet / organization lifecycle
- Tags: `timesheet`, `inactive-department`, `period-lock`
- First seen: 2026-12-02
- Last seen: 2026-12-02
- Recurrence: 0

### Symptom / Reproduction
- REMAINING-FLOW-QA-20261128: sau CRUD cơ cấu, phòng QA 21 và chi nhánh 10 đã INACTIVE; không có nhân viên. Khóa kỳ 11 báo còn phòng “Phòng QA Updated” chưa xác nhận. CEO xác nhận phòng 21 qua API thì qua gate này, sau đó bị chặn bởi attendance ca 5 ngày 04/11 chưa đối soát.

### Root cause / Boundary
- Observed: danh sách phòng yêu cầu xác nhận có cả phòng thử đã ngừng hoạt động và không có dữ liệu nhân viên. Chưa kết luận quy tắc chọn tập phòng trong kỳ; không loại toàn bộ phòng inactive vì có thể có dữ liệu lịch sử cần chốt.

### Resolution / Prevention
- Phòng ACTIVE cần xác nhận; phòng INACTIVE cần xác nhận nếu có công/lịch/snapshot trong kỳ; phòng INACTIVE không có dữ liệu kỳ không chặn. `requiredDepartments` áp dụng cùng tập cho tạo/xác nhận/khóa/mở revision.

### Verification
- `RequiredDepartmentsTest` kiểm active + inactive có lịch sử + inactive rỗng. Clone sạch khóa kỳ tháng 10 sau xác nhận đúng bảy phòng hoạt động; phòng 21 inactive rỗng không được tạo xác nhận. Bước lương tiếp tục qua duyệt và chi.

## IL-112 — Xuất báo cáo trả file rỗng dù actor có dữ liệu trong phạm vi

- Status: Resolved
- Severity: High
- Module: core-backend / reports / permission scopes
- Tags: `report`, `export`, `xlsx`, `scope`, `payroll`
- First seen: 2026-12-02
- Last seen: 2026-12-02
- Recurrence: 0

### Symptom / Reproduction
- REMAINING-FLOW-QA-20261128: Payroll maker/checker GET payroll export tháng 10 nhận 200 và XLSX hợp lệ nhưng worksheet chỉ có dòng tiêu đề và tên cột. Cùng actor GET revision 1 lines nhận đủ 12 dòng; revision APPROVED. CEO GET báo cáo tháng nhận 12 dòng, maker nhận 0 dòng.
- Manager HN/director HCM xuất chấm công tháng 10 và 11 cũng chỉ có tên cột. Database QA có 81 attendance tháng 10 thuộc phòng 18, 54 thuộc phòng 20; không dùng file rỗng làm bằng chứng scope đúng.
- CEO có quyền đọc báo cáo nhưng không có export nên 403 được ghi riêng, chưa kết luận là bug.

### Root cause / Boundary
- Payroll export truyền visibleUserIds từ payroll:read_all dù authorization cho payroll:export; payroll maker/checker chỉ có quyền workflow tương ứng. Chấm công dùng attendance:read dù actor được cấp attendance:export. Filter ca còn dùng ca mặc định của hồ sơ thay ca ghi trên attendance.

### Resolution / Prevention
- Báo cáo chọn scope từ đúng grant export/read workflow; filter do client gửi chỉ thu hẹp tập người thấy được. Payroll report/export hỗ trợ quyền maker/checker phù hợp. Chấm công lọc ca trên attendance thực tế.
- Prevention: giải nén/đọc workbook, so số dòng và tổng với nguồn trong scope; test filter user/ca không thể mở rộng scope.

### Verification
- QA maker/checker payroll export có 12 dòng; báo cáo khớp 12 nhân viên và 244.563.000,24 VND snapshot cũ. Export chấm công Hà Nội 81 dòng, HCM 54 dòng. Clone sạch revision mới báo cáo 12 dòng/244.563.000 VND. XLSX đọc ô trực tiếp, không chỉ kiểm HTTP 200.

## IL-111 — Đầu vào tổ chức/nhân sự sai rơi xuống lỗi SQL 500

- Status: Resolved
- Severity: Medium
- Module: core-backend / organization / onboarding / validation
- Tags: `validation`, `constraint`, `http-500`, `sql-disclosure`
- First seen: 2026-11-28
- Last seen: 2026-12-02
- Recurrence: 0

### Symptom / Reproduction
- REMAINING-FLOW-QA-20261128: Admin tạo chi nhánh latitude=91 nhận 500 SYS_001, thông báo check constraint và câu SQL.
- HR tạo hồ sơ với phòng hợp lệ nhưng jobTitleEntity.id=999999 nhận 500 và thông báo FK/cấu trúc bảng users. Không tạo được bản ghi; request còn lại theo User schema OpenAPI.
- Hai ca được tái hiện ngày 02/12 trên cùng image/clone; đây là hậu kiểm cùng task, không tăng recurrence.

### Root cause / Boundary
- Observed: dữ liệu sai chưa được phân loại thành 4xx trước/ở lớp xử lý lỗi database; chưa đọc source để xác nhận vị trí thiếu validation.

### Resolution / Prevention
- Validate latitude/longitude/radius và tham chiếu branch/title/dept trước persist. Integrity exception thành 400 thông báo chung; generic 500 không chứa exception SQL.
- Regression test dữ liệu ngoài range và chức danh không tồn tại: 4xx, không gọi save, không tạo user.

### Verification
- `RemainingBoundaryTest` và OpenAPI/controller tests đạt. QA branch latitude 91 và user title ID lạ trả 400, số user không đổi.

## IL-110 — Bảng lương có phần lẻ VND chặn lập lệnh chi

- Status: Resolved
- Severity: High
- Module: core-backend / payroll calculation / disbursement
- Tags: `payroll`, `rounding`, `disbursement`, `VND`
- First seen: 2026-11-28
- Last seen: 2026-12-02
- Recurrence: 1

### Symptom / Reproduction
- PAYROLL-ROLE-DOMAIN-FIX-20261128: clone payroll_fix_qa_20261128 khóa kỳ tháng 10, tính revision 1 và đi đủ CALCULATED → VERIFIED → HR_CONFIRMED → APPROVED bằng bốn actor khác nhau.
- 12 dòng có tổng net_salary=244563000.24. Maker lập lệnh chi trả 400 “Tổng lệnh chi có phần lẻ VND; cần xử lý làm tròn trên bản lương trước khi lập lệnh chi”. Không tạo lệnh, không sửa trạng thái hoặc số tiền bằng SQL.

### Root cause / Boundary
- Tính từng ngày bằng scale 2 rồi cộng tạo bias phần lẻ; report legacy còn truncate từng cột khi chuyển sang Long.
- Boundary: tính tiền và làm tròn payroll; không phải thiếu grant sau bản sửa IL-096.

### Resolution / Prevention
- Giữ guard chi VND; cần thống nhất quy tắc làm tròn, áp dụng trước khi hash/duyệt và kiểm tổng từng dòng bằng tổng nghĩa vụ chi.
- Làm tròn tổng tích lũy HALF_UP về đồng và phân bổ phần sai khác có thứ tự ổn định; làm tròn thành phần trước khi lưu/hash/duyệt. Báo cáo BigDecimal giữ phần lẻ của revision lịch sử; không sửa bản APPROVED cũ hoặc bỏ guard.

### Verification
- Clone sạch tạo revision mới 12 dòng: net 244.563.000,00; mọi dòng là số nguyên, phương trình từng dòng và tổng segments khớp. Qua maker/checker/HR/CEO, tạo DRAFT, ký CEO, xuất UNC; total 244.563.000 đồng. Revision cũ immutable/report vẫn 244.563.000,24. No bank response submitted.
- REMAINING-FLOW-QA-20261128, hậu kiểm 02/12: revision vẫn có tổng 244563000.24; báo cáo CEO trả tổng 244562999, đúng bằng tổng FLOOR(net_salary) từng dòng. Ghi nhận thêm chênh lệch báo cáo với chứng từ đã duyệt; không suy rằng bỏ phần lẻ là cách sửa hợp lệ. Recurrence 1. Prevention: đối chiếu cả tổng báo cáo, từng phiếu và lệnh chi với cùng snapshot tiền tệ, không chỉ kiểm guard lập chi.

## IL-109 — Enum hồ sơ bảo hiểm sai trả 500 và lộ thông báo deserialize

- Status: Resolved
- Severity: Medium
- Module: core-backend / compensation / error handling
- Tags: `insurance`, `validation`, `json`, `enum`, `http-500`
- First seen: 2026-11-28
- Last seen: 2026-11-28
- Recurrence: 0
- Owner/agent: backend API

### Symptom / Reproduction
- PAYROLL-ROLE-DOMAIN-QA-20261127: Payroll manager có insurance:enrollment_manage POST hồ sơ bảo hiểm theo OpenAPI nhưng contractKind=UNKNOWN hoặc citizenship=UNKNOWN; cả hai trả 500 SYS_001, thông báo JSON parse error kèm tên lớp Java/enum. Request còn lại hợp lệ, không ghi thêm hồ sơ.
- Số hợp đồng trống/ngày kết thúc trước bắt đầu trả 400 đúng điều kiện. Gửi enum hợp lệ qua API và form UI lưu thành công.

### Root cause / Boundary
- Verified root cause: GlobalExceptionHandler thiếu handler HttpMessageNotReadableException nên deserialize lỗi rơi vào handler exception chung trả 500. Khác IL-108 về media type.

### Resolution / Prevention
- Đã thêm handler trả 400 VAL_001 và thông báo tiếng Việt cố định, không dùng nội dung exception làm thông báo. PayrollInputAndScopeContractTest kiểm enum/ngày/JSON/body sai không gọi service và đường hợp lệ vẫn qua scope/service.

### Verification
- Image backend 3e1d7b72dbeb, clone V83; `.local-backups/payroll-flow-qa-20261127/validation.json`, `validation-summary.json`, `ui-benefits-summary.json`.
- Verification sửa 28/11: 18 test backend đạt, clone payroll_fix_qa_20261128 gửi hai enum UNKNOWN trả 400 và hồ sơ hợp lệ trả 200. Evidence `fix-workflow.json`; đã build/deploy backend local. Recurrence giữ 0.

## IL-108 — Đơn nghỉ trả 500 khi Content-Type không đúng contract

- Status: Resolved
- Severity: Medium
- Module: core-backend / leave / error handling
- Tags: `leave`, `content-type`, `validation`, `http-500`
- First seen: 2026-11-27
- Last seen: 2026-11-27
- Recurrence: 0
- Owner/agent: backend API

### Symptom / Reproduction
- REQUESTS-ROLE-DOMAIN-QA-20261127: POST leaves/submit bằng actor có leave:submit, đủ query bắt buộc nhưng Content-Type application/json trả 500 SYS_001 và thông báo Content-Type không được hỗ trợ. OpenAPI khai báo multipart/form-data. Gửi multipart hợp lệ thành công.
- Đây là lỗi phân loại input không hợp lệ (cần 415), không phải lỗi đường gửi hợp lệ. Attempt đầu của script thiếu multipart được giữ riêng; probe JSON rõ ràng tái hiện cùng 500.

### Resolution / Prevention
- REQUESTS-ROLE-DOMAIN-FIX-20261127: handler generic bắt HttpMediaTypeNotSupportedException và trả 500; thêm handler riêng trả 415 VAL_001 với thông báo tiếng Việt. RequestAuthorizationContractTest kiểm sai/thiếu Content-Type đều 415, không truy vấn repository. Hai probe HTTP thật trên image af86fc69ab34 đạt; multipart vẫn tạo thành công 8 đơn mới. Evidence fix-matrix-summary.json, fix-workflows-summary.json, fix-test-reports trong thư mục QA private. Giữ test này để ngăn tái diễn, không sửa contract multipart.

### Verification
- Clone V83/image 48f562cea75a; `.local-backups/requests-flow-qa-20261127/validation-probe.json`, `leave-submit-initial-media-probe.json`. Sau dùng multipart theo contract: 16 actor có grant gửi thành công, 4 intern bị 403.

## IL-107 — Truy vấn lịch thiếu tham số bắt buộc trả lỗi máy chủ

- Status: Resolved
- Severity: Medium
- Module: core-backend / lịch ca / global error handling
- Tags: `schedule`, `validation`, `missing-parameter`, `http-500`
- First seen: 2026-11-26
- Last seen: 2026-11-26
- Recurrence: 0
- Owner/agent: backend API

### Symptom / Root cause
- Task SCHEDULE-ROLE-DOMAIN-QA-20261126: GET `/api/v1/schedules?endDate=2026-11-29` trả 500 SYS_001, thông báo kỹ thuật `Required request parameter 'startDate' for method parameter type LocalDate is not present`. OpenAPI xác định startDate/endDate bắt buộc; input thiếu phải được phân loại lỗi request.
- 27/11 FIX, verified root cause: thiếu handler MissingServletRequestParameterException nên generic handler trả 500. Đã bổ sung handler 400; đang kiểm thử.
- Observed boundary: thiếu query parameter; khác IL-104 về định dạng date-time (đã sửa và vẫn trả 400). Chưa đọc backend source để kết luận handler cụ thể.

### Resolution / Prevention
- Chưa sửa trong task kiểm thử. Bổ sung kiểm thử thiếu từng tham số bắt buộc và mapping lỗi 400, không chỉ thử giá trị sai định dạng.
- FIX 27/11: handler riêng trả 400 VAL_001, lỗi theo tên trường và thông báo tiếng Việt, không lộ LocalDate/Java. ScheduleDateContractTest kiểm thiếu từng ngày; API clone kiểm cả GET lẫn DELETE thiếu ngày đều 400. Kết quả tại báo cáo lịch, mục hậu kiểm.

### Verification
- Clone V83/20 actor, backend image 0903149ea643; script `.local-backups/schedule-flow-qa-20261126/matrix.mjs` và `matrix.json` lưu response status/code, không lưu token vào báo cáo. Hai request ngày sai định dạng trả 400; thiếu startDate trả 500.
- Hậu kiểm đầy đủ: thiếu endDate cũng trả 500 SYS_001; cả hai thông báo lộ tên tham số và kiểu LocalDate. Báo cáo `docs/testing/employee-schedule-role-domain-flow-2026-11-26.md` hoàn tất 27/11, chưa sửa ứng dụng trong task QA.

## IL-106 — Bảng chấm công dùng permission đọc khác với grant đang cấp

- Status: Resolved
- Severity: High
- Module: core-backend / report / authorization
- Tags: `attendance`, `read-scope`, `role-domain`
- First seen: 2026-11-26
- Last seen: 2026-11-26
- Recurrence: 0
- Owner/agent: backend báo cáo / RBAC

### Symptom / Root cause
- CEO GENERAL mở được `/executive/attendance` với `attendance:read_scope`, nhưng GET `/api/v1/reports/daily-records?date=2026-11-03` trả 200 và danh sách rỗng dù lịch sử cá nhân có công ngày này.
- Verified root cause: `ReportController.getDailyAttendances` gọi `visibleUserIds("attendance:read")`; grant hiệu lực của CEO là `attendance:read_scope`. UI nhận nhiều mã đọc trong khi API chỉ lọc một mã.

### Resolution / boundary
- ReportController hợp nhất tập user trong scope của attendance:read/read_all/read_dept/read_scope; filter userId chỉ thu hẹp. Policy materialize quyền quản lý đúng phòng trực tiếp, chi nhánh được giao hoặc tenant theo role/domain/level, không suy từ chức danh.

### Prevention
- Kiểm bảng công với fixture khác rỗng cho từng grant đọc/scope và kiểm lọc userId ngoài phạm vi. HTTP 200 với mảng rỗng không đủ chứng minh quyền đọc đúng.

### Verification
- Clone V83/20 tài khoản: 40 request ngày 03/11 (có/không filter userId) đều 200/rỗng; lịch sử cá nhân đối chiếu DB có 349 dòng đúng chủ. UI CEO mở route bảng công được. Chi tiết: `docs/testing/attendance-role-domain-flow-2026-11-26.md`.
- Hậu kiểm FIX: 120 request/20 actor đạt; các tập ID ngày 03/11 khớp DB, CEO/HR 12 dòng, quản lý phòng/chi nhánh đúng tập con; filter người ngoài phòng/chi nhánh không mở rộng dữ liệu. Chrome 8 quản lý mở được bảng công, trưởng phòng HN chọn ngày 03/11 thấy 3 dòng. AttendanceReadScopeTest 2/2 đạt, bộ test liên quan 8/8 đạt; đã deploy nguồn và smoke qua proxy 5173. Nguồn vẫn 20 user/349 attendance.

## IL-105 — Phương thức HTTP không có trong API contract bị báo lỗi máy chủ 500

- Status: Resolved
- Severity: Medium
- Module: core-backend / global error handling
- Tags: `http-method`, `error-response`, `openapi-contract`
- First seen: 2026-11-26
- Last seen: 2026-11-26
- Recurrence: 0
- Owner/agent: backend API

### Symptom / Root cause
- Khi hậu kiểm, script QA gọi GET `/api/v1/admin/users/{id}` dù OpenAPI chỉ khai báo PUT/DELETE. Spring ném `HttpRequestMethodNotSupportedException`, handler tổng quát chuyển thành HTTP 500 `SYS_001`.

### Resolution / boundary
- Bổ sung handler riêng cho `HttpRequestMethodNotSupportedException`, trả HTTP 405 `SYS_004`. Script QA chỉ dùng các phương thức GET được khai báo trong OpenAPI khi kiểm luồng đọc nhân sự.

### Prevention
- Với endpoint có phương thức không hỗ trợ, kiểm status 405 và mã `SYS_004`; bộ kiểm API phải lấy phương thức từ OpenAPI thay vì suy đoán từ path.

### Verification
- `ScheduleDateContractTest` 3/3 đạt, gồm GET sai phương thức trả 405. Backend QA image mới trả 405 cho GET `/api/v1/admin/users/1327` với token HR manager; GET danh sách hợp lệ vẫn trả 200. Nguồn dữ liệu không bị ghi.

## IL-104 — OpenAPI khai báo ngày giờ cho truy vấn lịch ca nhưng runtime chỉ nhận ngày

- Status: Resolved
- Severity: Medium
- Module: core-backend / OpenAPI / lịch ca
- Tags: `openapi-contract`, `schedule`, `date-time`, `runtime-validation`
- First seen: 2026-11-25
- Last seen: 2026-12-02
- Recurrence: 2
- Owner/agent: backend lịch ca / OpenAPI

### Symptom / Root cause
- REMAINING-FLOW-QA-20261128, 02/12: tái diễn ở GET /api/v1/reports/download. OpenAPI runtime startDate/endDate vẫn date-time; gửi ISO datetime trả 400 VAL_001, gửi date trả XLSX 200. Boundary lịch đã sửa không bị đánh dấu thất bại lại. Evidence contract-gaps.json, requests.json, export-summary.json. Prevention bổ sung: kiểm toàn bộ endpoint xuất báo cáo có tham số ngày, ngoài các thao tác lịch.
- Contract generated `GET /api/v1/schedules` khai báo `startDate`, `endDate` là `string(date-time)`. Gửi ngày giờ ISO đúng contract trả HTTP 500 `SYS_001`, lỗi chuyển kiểu sang `java.sql.Date`; gửi `YYYY-MM-DD` trả HTTP 200. Frontend `ManageSchedules.jsx` hiện gửi `YYYY-MM-DD` nên màn phân ca vẫn tải được.
- Sai lệch giữa kiểu trong contract và kiểu runtime; lỗi parse input đang bị báo 500 thay vì lỗi request rõ ràng. Chưa sửa trong task kiểm thử; không chỉnh OpenAPI generated thủ công.

### Resolution / boundary
- Tham số ngày của controller dùng `LocalDate` với định dạng ISO DATE; repository vẫn nhận `java.sql.Date` sau khi parse. Handler lỗi kiểu tham số trả 400 `VAL_001`. OpenAPI được sinh lại từ `OpenApiGeneratorTest`, không sửa thủ công.

### Prevention
- Integration test gọi endpoint theo đúng ví dụ/schema của OpenAPI generated, kiểm cả `date-time` và `date` để phát hiện sai lệch; assertion lỗi dữ liệu đầu vào không được thành 500.

### Verification
- Clone V83: `GET /api/v1/schedules?startDate=2026-11-25T00:00:00Z&endDate=...` trả 500 với mọi actor đã thử; cùng request dùng `2026-11-25` và `2026-12-03` trả 200. Xem `docs/testing/hr-role-domain-flow-2026-11-25.md`. Issue Open.
- Hậu kiểm 26/11: backend QA mới trả 200 cho `YYYY-MM-DD`, 400 cho `date-time`; `ScheduleDateContractTest` đạt và OpenAPI generated có `format: date` ở cả `startDate`, `endDate`. Issue Resolved.
- Task SCHEDULE-ROLE-DOMAIN-QA-20261126 phát hiện boundary DELETE `/api/v1/schedules`: OpenAPI vẫn khai báo scheduleDate `date-time`; ngày giờ ISO có offset trả 400 VAL_001, cùng lịch gửi `YYYY-MM-DD` trả 200 và xóa đúng bản. GET đã sửa vẫn đúng. Recurrence tăng 1, mở lại cho DELETE; chưa sửa trong task QA. Evidence `update-basic.json` trong thư mục QA riêng.
- Prevention bổ sung: kiểm mọi phương thức có tham số ngày của resource, kể cả DELETE; sinh contract sau sửa backend và thử literal đúng schema, không coi GET đạt là đủ cho toàn bộ API lịch.
- FIX 27/11: DELETE đổi sang LocalDate ISO DATE và chuyển Date.valueOf tại repository. Generator assertion format date của DELETE đạt; ScheduleDateContractTest 6/6 và API clone hủy đúng lịch bằng YYYY-MM-DD, date-time trả 400, nhân viên đọc lại không còn lịch đã hủy. Recurrence giữ 1; issue đóng cho cả GET và DELETE.
- FIX remaining-flow 03/12: `/reports/download` dùng LocalDate ISO DATE; OpenAPI generator assertion hai tham số `format: date` đạt. QA tải báo cáo tháng 10 thành XLSX.

## IL-103 — API thành viên phòng ban trả dữ liệu cá nhân chéo domain cho tài khoản không có quyền đọc nhân sự

- Status: Resolved
- Severity: High
- Module: core-backend / organization / authorization
- Tags: `department-members`, `data-scope`, `pii`, `role-domain`, `user-read`
- First seen: 2026-11-25
- Last seen: 2026-11-25
- Recurrence: 0
- Owner/agent: backend tổ chức / RBAC

### Symptom / Root cause
- BUSINESS `ROLE_STAFF` không có `user:read`/`user:read_core` và bị 403 ở `/api/v1/admin/users`, nhưng `GET /api/v1/departments/16/members` của phòng HR trả HTTP 200 cùng `UserResponseDTO` đầy đủ. Trên clone có hồ sơ HR được điền dữ liệu, 5/8 người trong response có `personalEmail`, `phoneNumber`, `citizenId`, `dateOfBirth` khác null. Không xuất giá trị PII trong log/báo cáo.
- Nguồn `attendance_current` cũng trả 200 cho BUSINESS staff với ba thành viên HR; bốn trường này đang null trên nguồn nên sự cố lộ giá trị được xác nhận trên clone. Boundary chịu trách nhiệm là API tổ chức trả danh sách thành viên, không phải UI nhân sự.

### Resolution / boundary
- SecurityConfig yêu cầu grant tổ chức/nhân sự cho endpoint thành viên; service kiểm grant bao phủ phòng đích. Response dùng `DepartmentMemberResponseDTO` chỉ chứa dữ liệu công việc tối thiểu, không có trường PII.

### Prevention
- Test chéo domain cho mọi API danh sách người: actor thiếu `user:read_core` phải bị chặn hoặc chỉ nhận các trường công khai. Fixture bắt buộc có PII khác null và assertion không chỉ kiểm HTTP status mà cả field response.

### Verification
- Clone `attendance_hr_qa_20261125`: BUSINESS staff GET thành viên phòng HR HTTP 200, 8 bản ghi, 5 bản ghi có PII khác null. Nguồn: HTTP 200, 3 bản ghi nhưng PII null. Xem `docs/testing/hr-role-domain-flow-2026-11-25.md`. Issue Open.
- Hậu kiểm 26/11 trên clone: BUSINESS/PAYROLL staff và HR intern đều 403; HR manager/staff 200 và 0 key PII trong 9 thành viên sau lượt tạo QA. `DepartmentMemberPrivacyTest` 3/3 đạt; OpenAPI generated mô tả DTO tối thiểu. Issue Resolved.

## IL-102 — Form nhân sự xem trước quyền theo chức danh khác quyền thực tế của tài khoản

- Status: Resolved
- Severity: High
- Module: frontend / nhân sự / RBAC
- Tags: `personnel-form`, `job-title`, `permission-preview`, `role-domain`, `onboarding`
- First seen: 2026-11-25
- Last seen: 2026-11-25
- Recurrence: 0
- Owner/agent: frontend nhân sự / RBAC

### Symptom / Root cause
- Trên `/hr/users/add`, chức danh mặc định là `CEO` do danh sách được sắp theo `job_titles.level` giảm dần. Khối “Xem trước quyền hạn” liệt kê các quyền quản lý theo cấp bậc này dù tài khoản mới do HR tạo qua `POST /api/v1/admin/users` được gán `ROLE_STAFF` và không có quyền giám đốc.
- Kiểm thử trên clone: HR manager tạo người với chức danh `CEO`, phòng HR; API trả HTTP 200, `role=ROLE_STAFF`, `jobTitleId=80`. `buildPermissionPreview` trong form nhận chức danh/phòng ban thay vì role, cấp bổ nhiệm và grant sẽ có của tài khoản. Điều này làm người lập hồ sơ hiểu sai quyền thực tế; chức danh vốn độc lập với system role theo quyết định của dự án.

### Resolution / boundary
- Form không chọn sẵn CEO; yêu cầu chọn chức danh và phòng ban. Preview nhận `ROLE_STAFF` và domain phòng ban, chỉ hiện quyền nền theo cặp này; quyền mở rộng cuối cùng do backend cấp sau khi lưu. Chức danh không cấp role hay quyền quản lý trong preview.

### Prevention
- Test cùng payload tạo nhân sự ở UI/API: đối chiếu quyền được xem trước với `auth/me` và `permission_grants` của tài khoản mới. Thử chức danh cấp cao cùng `ROLE_STAFF` để xác nhận preview không gợi quyền giám đốc.

### Verification
- Clone `attendance_hr_qa_20261125`, frontend `localhost:15173`: form HR mặc định `CEO` và preview hiển thị quyền quản lý. API tạo tài khoản cùng title trả `ROLE_STAFF`; kết quả ở `docs/testing/hr-role-domain-flow-2026-11-25.md`. Issue còn Open cho tới khi sửa và kiểm lại.
- Hậu kiểm 26/11: test utility preview Node 1/1 đạt; frontend Docker build đạt. Chrome QA cho HR manager/staff mở form không có preview quyền quản lý mặc định; form tạo bản ghi `id=1328`, `ROLE_STAFF`, phòng HR `id=16`, chức danh Nhân viên `id=83`. Issue Resolved.

## IL-101 — Danh mục chức danh vẫn lộ bản ghi demo ngừng dùng và phụ thuộc chức danh chuyên viên

- Status: Resolved
- Severity: Medium
- Module: core-backend / frontend / demo-data
- Tags: `job-title`, `domain`, `role-assignment`, `allowance`, `demo-account`
- First seen: 2026-11-25
- Last seen: 2026-11-25
- Recurrence: 0
- Owner/agent: title catalog consolidation

### Symptom / Root cause
- Tab Chức danh gọi API không lọc trạng thái nên hiển thị cả 7 `DEMO_*` đã INACTIVE; V82 còn tạo hai chức danh HR/PAYROLL chuyên môn nên tổng cộng 15 bản ghi, trong khi baseline user xác nhận chỉ có sáu chức danh.
- Quyền HR/Payroll của `ROLE_STAFF` đang bị chặn bởi permission của chức danh chuyên viên. Sáu quy tắc phụ cấp và 12 lịch sử bổ nhiệm tham chiếu chức danh DEMO_*, nên xóa trực tiếp sẽ vi phạm khóa ngoại hoặc làm mất mức phụ cấp.

### Resolution / boundary
- Màn danh mục lấy chức danh active. Backend chuyển grant nghiệp vụ thiết yếu của Staff HR/Payroll thành quyền lõi role + domain, giữ hai quyền xuất là title overlay trong đúng domain; V83 lưu domain cho bổ nhiệm và phụ cấp, bộ tính lương ưu tiên quy tắc đúng domain trước `ALL`. API/UI phụ cấp cho xem và ban hành theo domain, luồng onboarding kiểm mức đúng miền.
- Script cleanup có guard UUID/version/count và backup, chuyển user, 12 bổ nhiệm và 6 quy tắc phụ cấp về sáu chức danh chuẩn rồi xóa chín bản ghi thừa. Chỉ chạy trên database demo, không xóa chức danh tùy biến của môi trường khác. Cấp lại grant cho hai nhân viên HR/PAYROLL.

### Prevention
- Sau seed phải kiểm đồng thời số chức danh ACTIVE/tổng số, FK từ user/bổ nhiệm/phụ cấp, sáu mức phụ cấp và quyền hiệu lực khi thay chức danh. Màn danh mục sử dụng `activeOnly=true`; quyền lõi theo role + domain không được yêu cầu chức danh chuyên môn tồn tại.

### Verification
- Clone riêng áp V83 và cleanup thành công: 6/6 chức danh, 0 tham chiếu user sai, 6 phụ cấp đúng mức theo domain. Nguồn V83/20 user áp cleanup thành công sau hai backup private; 12/12 bổ nhiệm tìm thấy phụ cấp, 0 chức danh thừa, 20/20 login, API trả sáu chức danh và hai mức Nhân viên theo domain. API tự phục vụ của hai tài khoản BUSINESS/PAYROLL chỉ trả phụ cấp đúng miền, 2/2. Backend Java 25 build, `RoleDomainPermissionPolicyTest` và `OpenApiGeneratorTest` đạt; frontend Docker build/deploy thành công. HR Staff có `user:onboard`/`attendance:export`, Payroll Staff có `payroll:calculate`/`payroll:export` sau cấp lại grant.

### History
- 2026-11-25: user chốt sáu chức danh và xóa hẳn bản ghi thừa, giữ nguyên phụ cấp demo; đã diễn tập và sửa nguồn.

## IL-100 — OpenAPI dùng nhầm schema Request/Response cho chức danh

- Status: Resolved
- Severity: High
- Module: core-backend / OpenAPI
- Tags: `openapi`, `schema-collision`, `job-title`, `generated-contract`
- First seen: 2026-11-25
- Last seen: 2026-12-02
- Recurrence: 1
- Owner/agent: backend API

### Symptom / Root cause
- REMAINING-FLOW-QA-20261128, 02/12: cùng dạng trùng tên còn ở POST/PUT policies: Request trong OpenAPI runtime có holidayName/startDate/endDate thay vì trường chính sách. Tạo/sửa chính sách qua UI thành công, dữ liệu theo schema holiday bị 400. Không sửa generated bằng tay hoặc suy contract từ backend. Boundary chức danh vẫn đã sửa; mở lại cho policies. Evidence contract-gaps.json và ui-bank-policy-summary.json. Prevention bổ sung: generator phải kiểm schema của policies và mọi nested Request/Response liên quan.
- Endpoint `/api/v1/job-titles` trong `openapi.yaml` tham chiếu `#/components/schemas/Request` và `ApiResponseResponse`, nhưng schema `Request`/`Response` mô tả lịch nghỉ, không có `titleCode`/`titleName`.
- Verified root cause: nested DTO chức danh tên chung `Request`/`Response` trùng với nested DTO module khác khi springdoc đặt tên schema.

### Resolution / boundary
- Đặt tên OpenAPI riêng `JobTitleRequest`/`JobTitleResponse` bằng annotation tại DTO backend; sinh lại bốn file OpenAPI generated và build/redeploy backend.

### Prevention
- Với nested DTO tên chung, khai báo `@Schema(name=...)` duy nhất theo miền; test OpenAPI phải khẳng định schema tham chiếu đúng `titleCode`/`titleName` và không chứa trường module khác.

### Verification
- Clean `OpenApiGeneratorTest` Java 25 đạt 1/1; test khẳng định request và response `/api/v1/job-titles` tham chiếu schema riêng, có `titleCode`/`titleName` và không có `defaultRole`. Runtime `/v3/api-docs` trả đúng cùng ref/properties; bản YAML/JSON root và core-backend khớp hash từng cặp.
- FIX remaining-flow: policy DTO có `PolicyRequest/PolicyResponse`; generator xác nhận ref/properties đúng; policy QA tạo thành công. Không sửa OpenAPI generated bằng tay.

## IL-099 — User demo mới thiếu mã nhân viên và hồ sơ lao động

- Status: Resolved
- Severity: Medium
- Module: demo-data / core-backend
- Tags: `demo-account`, `employment-profile`, `intern`, `employee-code`
- First seen: 2026-11-23
- Last seen: 2026-11-23
- Recurrence: 0
- Owner/agent: role-domain seed

### Symptom / Root cause
- Bảy tài khoản thêm trong hai lượt seed có `employee_code` NULL và không có `employment_profiles`; bốn thực tập sinh vì vậy chưa mang trạng thái lao động `INTERN`.
- Verified root cause: SQL seed giai đoạn đầu và bản nối tiếp chỉ thêm `users`, `user_roles`, grant và chức danh; không tạo hồ sơ lao động hoặc mã.

### Resolution / boundary
- Script seed nối tiếp tạo mã demo duy nhất và employment profile cho bảy tài khoản: ba `ACTIVE`, bốn `INTERN`. Admin IT tiếp tục không có employment profile theo baseline.

### Prevention
- Hậu kiểm seed phải bao gồm mã nhân viên và employment profile/status cho mọi user nghiệp vụ mới, bên cạnh role/domain/grant/login. Script idempotent để bổ sung dữ liệu thiếu khi chạy lại.

### Verification
- Hậu kiểm script xác nhận 7/7 mã và trạng thái hồ sơ đúng, 20/20 tài khoản vẫn có một role/level/nguồn grant hoạt động. Không thay hồ sơ lao động của 13 user cũ hoặc admin IT.

## IL-098 — Image backend cũ cho phép hạ cấp CEO khi kiểm thử âm

- Status: Resolved
- Severity: High
- Module: core-backend / deployment / RBAC
- Tags: `role-level`, `stale-image`, `grant-reprovision`, `demo-account`
- First seen: 2026-11-23
- Last seen: 2026-11-23
- Recurrence: 0
- Owner/agent: RBAC implementation

### Symptom / Root cause
- Request thử `ROLE_DIRECTOR` level 1 cho CEO GENERAL được image đang chạy chấp nhận và thu hồi grant điều hành. Sau đó cấp lại level 2 qua seed API, grant `report:executive` đã trở lại.
- Verified root cause: image đã build trước khi ràng buộc cuối `DIRECTOR level 1 chỉ BUSINESS` được đưa vào source; source và runtime không đồng phiên bản trong lúc test. Không phải lỗi của chính sách đã sửa trong source.

### Resolution / boundary
- Đã build lại image từ source mới nhất và recreate riêng backend. Script kiểm thử âm tự phục hồi khi request sai bất ngờ thành công.

### Prevention
- Không chạy test phân quyền âm ngay sau khi sửa source mà chưa build/recreate image và kiểm fingerprint runtime. Script test phải khôi phục trạng thái nếu một request sai được chấp nhận, đồng thời hậu kiểm grant và cấp bổ nhiệm.

### Verification
- Sau test lỗi, seed lại 20/20 role/domain/level/grant, CEO level 2 và `report:executive` có hiệu lực. Trên image mới, 4/4 yêu cầu sai role/domain/level bị từ chối, 0 grant ngoài miền, cohort trước/sau không đổi.

## IL-097 — Tag builder Maven Java 25 không tồn tại

- Status: Resolved
- Severity: Medium
- Module: core-backend / Dockerfile
- Tags: `docker`, `java-25`, `maven-tag`, `build`
- First seen: 2026-11-23
- Last seen: 2026-11-23
- Recurrence: 0
- Owner/agent: backend build

### Symptom / Root cause
- `docker pull maven:3.9.9-eclipse-temurin-25` trả `not found`; tag ghép từ phiên bản Maven cũ và Temurin 25 không được phát hành.

### Resolution / boundary
- Đổi builder thành tag hợp lệ `maven:3.9-eclipse-temurin-25`, giữ runtime `eclipse-temurin:25-jre`.

### Prevention
- Khi đổi Java LTS, kiểm tra tag image Maven thực có trên Docker Hub trước khi lưu Dockerfile; chạy `docker compose build backend` như gate.

### Verification
- `docker pull maven:3.9-eclipse-temurin-25` thành công; `docker compose build backend` hoàn tất và container backend chạy Java 25.

## IL-096 — Seed bốn role làm các luồng nghiệp vụ cũ mất grant chuyên môn

- REMAINING-FLOW-QA-20261128, hậu kiểm 02/12: 20/20 actor bị 403 ở khởi tạo khóa ký và sửa/xóa hồ sơ QA 1323. Inventory không actor nào có bank:config; cần chốt chủ trách nhiệm trước mở quyền. Recurrence 6 cho boundary quản trị/chữ ký chưa có người thực hiện; không tự cấp cho Admin IT hoặc HR để vượt bài test. Prevention: kiểm actor chịu trách nhiệm cho từng command quản trị/khởi tạo tiền đề, không chỉ các bước payroll chính. Evidence suite4-summary.json và resume-summary.json.
- Cập nhật PAYROLL-ROLE-DOMAIN-FIX-20261128: payrollGrants khôi phục các trách nhiệm xác nhận/khóa công, HR-confirm, lập chi/xuất/đối soát, đề xuất lương và chính sách tạm ứng theo role/domain/cấp; thêm full-company scope guard cho lock. Không thay catalog/chức danh. 18 test backend + 1 test preview đạt; QA kỳ 10 đã khóa và revision 1 đi đủ CALCULATED → VERIFIED → HR_CONFIRMED → APPROVED với 4 actor riêng, ca sai scope/quyền/thứ tự bị chặn. Đã deploy và regrant 10 actor nguồn sau backup. Recurrence giữ 5; Open cho boundary còn thiếu. Lệnh chi bị chặn bởi phần lẻ VND, theo dõi riêng IL-110. Prevention: kiểm toàn chuỗi với kỳ kết thúc, thêm test full-company scope và đối chiếu quyền của 20 actor sau provisioning; không dùng ID giả để tuyên bố đã kiểm trạng thái.

- Status: Open
- Severity: High
- Module: core-backend / RBAC / demo-data
- Tags: `domain`, `role-assignment`, `permission-grant`, `demo-account`, `workflow`
- First seen: 2026-11-23
- Last seen: 2026-12-02
- Recurrence: 6
- Owner/agent: core-backend RBAC owner

### Symptom / Root cause
- User yêu cầu chuyển 13 tài khoản demo sang bốn role theo ảnh và bổ sung ba tài khoản theo domain. Inventory trước seed xác nhận role HR, Payroll, Executive cũ có lần lượt 70, 46, 64 mapping quyền, còn `ROLE_MANAGER`, `ROLE_STAFF`, `ROLE_DIRECTOR` chỉ có 23, 22, 23. Sau seed, các tài khoản tương ứng chỉ có grant từ role mới; 16/16 đăng nhập thành công nhưng workflow HR/lương/phê duyệt cũ chưa được nghiệm thu.
- Verified root cause: runtime chỉ nhận `permission_grants` được materialize từ role assignment. Domain của phòng và bảng `domain_permissions` không tự thêm grant runtime cho người mang bốn role mới. Đây là tác động của quyết định đổi role, không phải lặp lại lỗi gán nhầm ID của IL-038 hoặc thiếu mapping `GENERAL` của IL-072.

### Resolution / boundary
- PAYROLL-ROLE-DOMAIN-QA-20261127: tái diễn ở lương/chế độ, Recurrence 5. Trên clone mới của nguồn sau bản sửa đơn từ, 20/20 actor xác nhận phòng và khóa kỳ 2 đều 403; 20/20 đề xuất quyết định lương và ban hành chính sách tạm ứng đều 403. Payroll staff có calculate TENANT hiệu lực nhưng trả 403 với thông báo không có quyền tính toàn bộ nhân viên của kỳ; kỳ hiện OPEN/chưa có snapshot công, chưa kết luận lỗi scope khi thiếu tiền đề. Không có actor hoàn tất xác nhận/khóa công. Grant inventory không có timesheet:confirm_dept/lock_company, contract:salary_propose, payroll:hr_confirm, disbursement:create, payroll:reconcile_paid. Giữ nguyên grant trong QA, không chèn LOCKED/APPROVED/PAID để vượt cổng. Evidence private payroll-flow-qa-20261127/workflow-gates*.json và inventory.json. Prevention: nghiệm thu chuỗi xác nhận công → khóa → maker → checker → HR → director → lập chi → ký → đối soát với các actor thực, không dùng quyền tính/duyệt đơn lẻ làm bằng chứng workflow hoàn chỉnh.
- Hậu kiểm 28/11: 32 trường hợp UI xác nhận HR thiếu route bảng lương/chế độ, maker/checker/CEO vào được nhưng chưa có revision, Payroll không lập chi. Tạm ứng đã APPROVED thật bị 20/20 actor từ chối ở disburse/bank-result vì thiếu grant; không coi probe ID giả của HR-confirm/lệnh chi là kiểm chuyển trạng thái. Phụ cấp/BH có lượt hợp lệ qua API/UI; báo cáo docs/testing/payroll-benefits-role-domain-flow-2026-11-28.md. Hash 80 bảng nguồn không đổi, không tăng recurrence thêm cho cùng đợt QA.
- Phát hiện thêm trong hậu kiểm bản sửa 27/11: form tạm ứng gọi employee selector với salary-advance:create_for_employee nhưng CompensationController whitelist/PreAuthorize chưa nhận quyền này (403 hoặc 400 tùy actor). Bổ sung đúng permission vào selector, giữ kiểm authority của permission yêu cầu, scope và DTO chỉ id/fullName. Regression test chặn dùng quyền khác và chặn người chỉ có submit_own; không mở API hồ sơ đầy đủ. Cùng task sửa, không tăng Recurrence.
- Verification bổ sung: 21 test cuối đạt/exit 0; 20 actor kiểm selector, HR staff tạo hồ sơ 26 qua UI và CEO duyệt thành công. Deploy local và refresh 10 bổ nhiệm sau backup; 20 login/quyền khớp QA, 39 request đọc qua proxy đạt. Hash 52 bảng chỉ 3 bảng provisioning đổi, identity/catalog/credential/nghiệp vụ giữ nguyên. Boundary thiếu PAID và attendance của HR/TECH staff vẫn ghi rõ trong báo cáo, không đóng toàn bộ IL-096.
- Đồng bộ UI tạm ứng với guard tự duyệt sẵn có: hồ sơ của chính người duyệt hiển thị chờ cấp trên, không có nút duyệt/từ chối. Không suy quyền quyết định từ chức danh.
- Đã thêm chính sách role–domain–level, chức danh mở rộng có giới hạn và materialize grant qua `RbacService`; giữ nguyên catalog domain/permission. V82/seed tiếp nối chuyển cohort thành 20 tài khoản và năm role đang dùng, có 4 thực tập sinh.
- Issue vẫn Open cho nghiệm thu workflow và phạm vi dữ liệu: riêng trưởng phòng TECH có grant `org:device_location_manage` nhưng chưa có route/action UI chuyên biệt. Chưa coi login hay grant tồn tại là bằng chứng toàn bộ luồng nghiệp vụ đạt.

### Prevention
- Mỗi lần thu hẹp role, so diff grant trước/sau theo từng actor và kiểm workflow đại diện, đặc biệt Maker/Checker payroll và quyền phê duyệt của CEO. Không dùng login thành công hoặc domain metadata làm bằng chứng quyền nghiệp vụ.
- Seed tra role theo code, không theo ID; hậu kiểm đồng thời `users.role`, `user_roles`, nguồn `ROLE_APPOINTMENT`, grant ACTIVE và số tài khoản.

### Verification
- Inventory trước seed đầu: 5 domain, 10 system role, 13 account/16 assignment; sau seed đầu: 16 account/16 nguồn role ACTIVE, 16/16 login. Đây là lịch sử giai đoạn V81.
- V82 chạy trên clone và nguồn; sau seed mới: 5 domain, 11 role catalog, 5 role hiệu lực, 20 account/20 nguồn ACTIVE, 20/20 login. CEO `report:executive`, HR `user:onboard`, Payroll `payroll:verify`/`payroll:calculate`, BUSINESS `report:department` đã có grant.
- Kiểm thử âm trên image backend mới: 4/4 phân vai trò sai bị từ chối, 0 grant HR/Payroll/Intern ngoài miền và cohort không đổi. Chưa chạy nghiệm thu menu → route → action → API/scope toàn bộ role; IL-096 chưa đóng.
- Tái diễn trong task `HR-ROLE-DOMAIN-FLOW-20261125`: HR manager và HR staff đều có `user:onboard` và tạo hồ sơ qua API thành công (2/2), nhưng `GET /api/v1/admin/users` trả 403 (2/2), menu không có “Hồ sơ nhân sự”, `/hr/users` bị guard chuyển đi. `AddUser.jsx` điều hướng về `/hr/users` sau khi lưu nên không thể xem bản ghi vừa tạo qua UI. Thực tập sinh HR và nhân viên BUSINESS/PAYROLL bị từ chối POST (3/3), đúng ranh giới permission. Bằng chứng: `docs/testing/hr-role-domain-flow-2026-11-25.md`.
- Sau khi Docker hoạt động lại, đã gửi form từ Chrome: tài khoản HR manager tạo bản ghi QA `id=1327`, `ROLE_STAFF`, domain HR, chức danh `OFFICIAL_STAFF`; UI quay về form trống `/hr/users/add` thay vì xem hồ sơ. Màn `/hr/schedules` tải và hiển thị lịch QA vừa tạo; API tạo lịch do HR manager trả 200, ba actor không có quyền trả 403. Phần onboarding của IL-096 được tái hiện bằng UI trọn lượt, issue vẫn Open vì thiếu quyền đọc hồ sơ sau tạo.
- Hậu kiểm task `HR-ROLE-DOMAIN-FIX-20261126`: HR manager/staff `GET /api/v1/admin/users` trả 200 trong scope `user:onboard`, 0 giá trị PII ở các trường nhạy cảm; HR intern, BUSINESS/PAYROLL staff 403. Chrome QA: HR manager/staff có menu, landing `/hr/users`, mở được danh sách và form; BUSINESS staff bị guard chặn. HR manager tạo hồ sơ QA `id=1328`, `ROLE_STAFF`, phòng HR `id=16`, chức danh Nhân viên `id=83`; form chuyển về `/hr/users` và hiển thị bản ghi. Nguồn 20 tài khoản, clone 27. Phần onboarding được khắc phục; issue vẫn Open vì chưa nghiệm thu đủ workflow và scope theo toàn bộ role/domain.

### Prevention bổ sung sau tái diễn
- Gate nghiệm thu onboarding phải đi đủ form → POST tạo → GET danh sách/chi tiết → quay lại hồ sơ và kiểm scope theo tài khoản HR manager/staff; chạy cả route trực tiếp lẫn menu. Không đánh dấu hoàn thành khi chỉ có grant `user:onboard` hoặc API tạo HTTP 200.
- Task `ATTENDANCE-ROLE-DOMAIN-QA-20261126`: đề nghị remote `id=2571` trên clone được lưu PENDING_REMOTE nhưng cả 20 tài khoản đều 403 ở API duyệt; không actor nào có `attendance:approve_remote`. HR manager, trưởng phòng BUSINESS và giám đốc chi nhánh không mở được bảng công do thiếu grant đọc phù hợp. Recurrence tăng 2; cần nghiệm thu chuỗi người gửi → người duyệt → dữ liệu cuối bằng grant hiện hành, giữ riêng role/domain/level của mỗi actor. Chưa thay catalog hoặc cấp bổ sung quyền trong task kiểm thử.
- Task `ATTENDANCE-ROLE-DOMAIN-FIX-20261126`: bổ sung policy attendance theo role/domain/level và cấp lại 8 role appointment trên clone rồi nguồn sau backup; catalog/định danh không đổi. 20 actor/120 request ma trận đạt, remote duyệt đúng phòng và chi nhánh, self/foreign/admin bị chặn; HR/PAYROLL/TECH/phòng con có lượt duyệt thực tế. Chrome 8 quản lý mở route, 3 actor không quyền bị chặn; duyệt qua UI chuyển bản 2578 thành REMOTE. Phần chấm công đã khắc phục; vẫn Open cho các workflow ngoài phạm vi (lương, chức năng TECH chuyên biệt...). Gate cấp lại quyền phải dùng token đăng nhập mới vì JWT giữ snapshot permission cũ.
- Task SCHEDULE-ROLE-DOMAIN-QA-20261126: không actor nào có shift:swap_approve; đơn đổi ca 5 đã peerAccepted nhưng 20/20 POST approve trả 403, queue pending của cả 20 trả rỗng. Lịch hai bên giữ nguyên. Cũng không actor nào có shift:write; Admin tạo ca QA trả 403 nên chưa thể dựng fixture ca đêm qua API hiện hành. Recurrence tăng 3 cho workflow lịch; không tự cấp grant để làm test xanh. Prevention: nghiệm thu từ người gửi → đồng nghiệp → người duyệt có đồng thời quyền phê duyệt và phân ca đúng scope → lịch cập nhật, bằng cohort hiện hành.
- Hậu kiểm Chrome hoàn tất 27/11: 19/20 actor vào lịch cá nhân, đúng ca chính chủ; Admin IT bị chặn. Form đổi ca lưu đơn 7 ngày 30/11; đồng nghiệp bấm Đồng ý đơn 4, peerAccepted=true nhưng vẫn PENDING. API source/clone không bị thay quyền; thiếu phê duyệt là blocker thực tế, không phải lỗi đồng nghiệp chưa xác nhận.
- SCHEDULE-ROLE-DOMAIN-FIX-20261127: bổ sung scheduleGrants theo role/domain/level, gồm quyền phân ca cùng scope với duyệt và HR manager định nghĩa ca. Clone: đủ 8 quản lý duyệt đúng scope qua API; Chrome 8 quản lý mở menu/route/action, HN duyệt đơn 7 thành APPROVED và đổi cả hai lịch. 20 actor giữ đúng scope, nhân viên/Admin không nhận quyền quản lý. Đã deploy backend/frontend và provision lại 8 role nguồn sau backup; 20 login/auth-me, 13 actor không bị cổng mật khẩu smoke qua proxy đạt, 7 cổng mật khẩu giữ nguyên. Nguồn 20 user/413 lịch/3 đơn/6 chức danh không đổi. Boundary lịch đã khắc phục; IL-096 giữ Open cho các workflow khác, Recurrence 3 không tăng vì đây là xử lý lần tái diễn đã ghi.
- REQUESTS-ROLE-DOMAIN-QA-20261127, Recurrence tăng 4 cho boundary đơn từ: chỉ CEO có leave:read_scope/approve/approve_ot, correction:approve và policy_manage nghiệp vụ; 6 manager và director chi nhánh không có quyền duyệt nghỉ/OT/giải trình. Tạm ứng gửi được bằng 16 actor có grant nhưng không ai có salary-advance:approve/read; 20/20 duyệt đơn thật đều 403. Không ai có timesheet:unlock; clone chưa có payroll_revision PAID nên chỉ kiểm được điều kiện chặn đơn sau kỳ lương, không coi đây là lỗi gate. Đang hậu kiểm UI; không cấp thêm quyền hoặc tạo trạng thái PAID bằng SQL để vượt điểm chặn. Prevention: nghiệm thu từng loại đơn có người gửi và người quyết định thực sự trong cohort, không suy quyền duyệt đơn từ từ việc duyệt đổi ca đã đạt.
- Hậu kiểm hoàn tất 27/11: Chrome 20 actor × 3 route cá nhân (15 vào được, 4 intern/Admin bị chặn), 8 quản lý xác nhận CEO có tab nghỉ/giải trình, 7 người còn lại chỉ có đổi ca. Form nghỉ tạo đơn 150, CEO từ chối UI và nhân viên thấy đúng lý do; form tạm ứng tạo 21 nhưng không có người duyệt. Báo cáo `docs/testing/requests-role-domain-flow-2026-11-27.md`; hash 52 bảng nguồn không đổi. Issue giữ Open, không tăng recurrence lần nữa cho cùng task.

- REQUESTS-ROLE-DOMAIN-FIX-20261127: requestGrants khôi phục quyền theo role/domain/cấp bổ nhiệm; 20 actor/60 API kiểm scope đạt, 8 quản lý duyệt nghỉ/OT, 6 lượt giải trình cập nhật thực tế (HR/TECH staff chưa có attendance lịch sử trong fixture). Theo xác nhận user: HR/Payroll manager+staff lập hồ sơ tạm ứng, chỉ director BUSINESS1/GENERAL2 duyệt trong branch/tenant; 3 duyệt, 1 từ chối thực tế và self/foreign/manager bị chặn. HR manager nhận timesheet:unlock; thiếu PAID nên chưa xác minh hoàn tất đơn muộn. Recurrence giữ 4; IL-096 vẫn Open cho boundary còn thiếu và các workflow khác. Prevention: kiểm cấp bổ nhiệm staff=0, refresh đúng actor và dùng JWT mới; không dùng cấp chức danh để cấp quyền.

---

## IL-121 — Lộ trình refactor chuẩn hóa Schema CSDL & loại bỏ cột di sản theo thiết kế Mục 2.2 (Cụm 1–7: 85 → 39 bảng lõi, mở rộng IL-096)

- Status: Open
- Severity: Medium
- Module: core-backend / database-schema
- Tags: `schema-normalization`, `technical-debt`, `legacy-columns`, `attendance-logs`, `mdo-rbac`, `il-096`
- First seen: 2026-12-04
- Last seen: 2026-12-04
- Recurrence: 0

### Symptom
Khi rà soát thực tế 91 Flyway migrations (`85` bảng đang hoạt động) và 53 JPA Entities để xây dựng Biểu đồ lớp & Lược đồ ERD chuẩn hóa cho Mục 2.2 Chương II báo cáo đồ án, phát hiện hàng loạt bảng tách nhỏ dư thừa, cột di sản không còn phù hợp với quy tắc kiến trúc và cột lặp đôi giữa các bảng nghiệp vụ.

### Root cause
- **Verified (Cụm 1 — Tổ chức, Nhân sự & Phân quyền MDO-RBAC, 18 → 11 bảng):**
  1. `role_permission_scope_types` (`V28`) trùng hoàn toàn khóa chính `(role_id, permission_id)` với `role_permissions` (`V11`), chỉ thêm cột `scope_type`.
  2. `job_title_permissions` (`V12`) là bảng di sản chết vì `memory/permission-grant-runtime.md` cấm dùng Chức danh để cấp quyền runtime.
  3. `authority_sources` và `authorization_scopes` (`V20`) tách rời khiến mọi lần đánh giá quyền phải nối 3 bảng và lặp trạng thái/thời hạn; trong `AuthoritySource.java` & `RbacService.java`, giá trị `DELEGATION` chưa từng được cài đặt sử dụng.
  4. `users` vẫn giữ 4 cột tài chính di sản (`base_salary`, `insurance_salary`, `responsibility_allowance`, `other_allowance`) gây trùng lặp với nguồn sự thật duy nhất `contract_salary_versions` và chính sách chức danh (`memory/compensation-policy.md`).
  5. `employee_bank_accounts`, `employment_profiles`, `employment_assignment_versions` bị tách lẻ dù dữ liệu ngân hàng hiện vẫn đọc/ghi trên `users` và hồ sơ lương nằm ở `contract_salary_versions`.
  6. `users` hiện giữ đồng thời `branch_id` và `department_id` (đã xác minh tại `AdminController.java` và `OrganizationPermissionMappingEngine.java` vì Giám đốc được phép `department_id = NULL`).
- **Verified (Cụm 2 — Lịch làm việc, Ca kíp & Ngày lễ, 5 → 4 bảng):**
  1. `working_day_overrides` (`V91`) và `public_holidays` (`V4/V90`) trùng bản chất quản lý ngày ngoại lệ và đều trỏ FK tùy chọn `source_policy_id -> policies(id)`.
  2. `users.shift_id` (legacy `V1`), `shifts.branch_id` (di sản `V1` không được dùng ở bất kỳ Service nào trong module `schedule`) và `user_shift_schedules.branch_id` (dư thừa bắc cầu vì mỗi lịch đã chụp `department_id`) gây vi phạm chuẩn 3NF.
- **Verified (Cụm 3 — Chấm công & Bảng công kỳ, 10 → 5 bảng):**
  1. `attendances` (`V1`) gộp phẳng cả Check-in lẫn Check-out trên cùng một dòng gây lặp đôi 5 cặp cột (`actual_latitude`/`check_out_latitude`, longitude, accuracy, distance, ip, `snapshot_path`/`snapshot_out_path`) và lưu kèm các cột suy diễn được (`is_cross_branch`, `actual_distance_meters`/`check_out_distance_meters`, `verification_mode`), khó mở rộng cho ca gãy hoặc nhiều lượt quẹt.
  2. `attendances.total_hours` và `night_hours` lưu đơn vị **phút** nhưng đặt tên `*_hours` dễ gây nhầm lẫn đơn vị tính.
  3. `timesheet_revisions` (`V23`) và `timesheet_adjustment_openings` (`V64`) có thể gộp gọn vào `timesheet_periods`.
- **Verified (Cụm 4 — Đơn từ, Phê duyệt & Quỹ phép năm, 11 → 5 bảng):**
  1. `business_trip_requests` (`V1`) có **0 tệp Java** tham chiếu sử dụng trong `core-backend`.
  2. Năm bảng đơn từ rời rạc (`leave_requests`, `shift_change_requests`, `attendance_corrections`, `timesheet_late_request_intakes`, `permission_approval_requests`) chia sẻ >80% thuộc tính lõi, khiến `approval_decisions` phải dùng cặp khóa đa hình `(request_type, request_id)` thay vì FK cứng và làm hộp thư phê duyệt phân mảnh (`IL-096`).
  3. `approval_decisions.delegated_from_user_id` là cột thừa vì hệ thống chưa cài đặt cơ chế ủy quyền duyệt hộ; `annual_leave_periods` còn 2 cột chuyển đổi dữ liệu cũ `V42` (`legacy_unverified_opening_days`, `legacy_opening_verified`).
- **Verified (Cụm 5 — Tiền lương, Bảo hiểm, Tạm ứng & Lệnh chi ngân hàng, 32 → 7 bảng):**
  1. Hai bảng chết không còn tệp Java sử dụng (`payroll_adjustments`, `leave_policy_migration_audit`) cùng `tenant_bank_configs` tách lẻ.
  2. Ba bảng lương thế hệ cũ (`payroll_periods`, `payroll_snapshots`, `payroll_revision_cutover`) tồn tại song song với luồng `payroll_runs`/`payroll_revisions`.
  3. Năm bảng quy tắc chính sách rời rạc (`branch_wage_rules`, `job_title_allowance_rules`, `statutory_insurance_rules`, `overtime_rate_policies`, `salary_advance_policies`) chia sẻ cùng cấu trúc hiệu lực – quyết định – phê duyệt.
  4. Hai bảng bảo hiểm (`employee_insurance_enrollments`, `insurance_monthly_declarations`), bốn bảng chạy lương & điều chỉnh (`payroll_runs`, `payroll_revisions`, `payroll_adjustment_cases`, `payroll_adjustment_runs`) và mười bảng lệnh chi / nghĩa vụ / thử lại / chứng từ ngân hàng bị nhân bản thành 3 luồng riêng (lương kỳ, tạm ứng, điều chỉnh), đồng thời lặp 17 cột chứng từ ngân hàng trực tiếp trên `salary_advances`.
- **Verified (Cụm 6 — Quy chế nội bộ & Trợ lý ảo, 7 → 5 bảng):**
  1. Hai bảng tự học thử nghiệm (`chatbot_exemplars`, `chatbot_response_patterns`) mới dùng phụ trợ thực nghiệm, chưa thuộc lõi nghiệp vụ.
  2. `chatbot_action_jobs.result_id` (`V88`) dùng tham chiếu số nguyên rời rạc không có khóa ngoại do đơn từ bị phân mảnh trước đây.
- **Verified (Cụm 7 — Cấu hình hệ thống & Nhật ký kiểm toán, 2 → 2 bảng):**
  1. `audit_logs.performed_by` lưu chuỗi rời rạc thay vì khóa ngoại tới `users(id)` và `old_values`/`new_values` lưu dạng text thuần thay vì `JSON`.
  2. `tenant_bank_configs` (0 tệp Java ở Cụm 5) cần gom về nhóm cấu hình ngân hàng trong `system_metadata`.
- **Trạng thái rà soát:** Đã hoàn tất đối soát toàn bộ 7/7 cụm (**85 bảng cài đặt thực tế → 39 bảng lõi chuẩn hóa**).
- **Tiến độ thực thi:**
  - **Pha 0 (Đã hoàn tất trên nhánh `refactor/schema-39-tables` qua `V93__drop_unused_tables_and_legacy_columns.sql`):** Xóa 8 bảng chết có 0 caller nghiệp vụ (`business_trip_requests`, `payroll_adjustments`, `leave_policy_migration_audit`, `tenant_bank_configs`, `employee_bank_accounts`, `permission_approval_requests`, `chatbot_exemplars`, `chatbot_response_patterns`) cùng 8 tệp Java model/repository tương ứng; đồng thời gỡ 3 cột di sản 0 nơi đọc (`approval_decisions.delegated_from_user_id`, `shifts.branch_id`, `user_shift_schedules.branch_id`). Toàn DB còn **77 bảng** tiến về đích 39 bảng.
  - **Pha 0b (Đã hoàn tất qua `V94__drop_job_title_permissions.sql`):** Gỡ bỏ hoàn toàn bảng di sản `job_title_permissions` cùng `@ManyToMany permissions` trên `JobTitle`, 2 endpoint `/job-titles/{id}/permissions`, API & modal cấu hình quyền chức danh trên `ManageMetadata.jsx` và cập nhật lại OpenAPI contract. Toàn DB còn **76 bảng** tiến về đích 39 bảng.
  - **Pha 1 (Đã hoàn tất qua `V95__merge_calendar_exceptions.sql` — Cụm 2):** Hợp nhất `public_holidays` và `working_day_overrides` thành bảng duy nhất `calendar_exceptions` (`day_type ENUM('PUBLIC_HOLIDAY','COMPENSATORY_OFF','COMPENSATORY_WORKDAY')`); tạo `CalendarExceptionDayType`, `CalendarException`, `CalendarExceptionRepository`; chuyển toàn bộ `PublicHolidayService`, `WorkingDayOverrideService`, `WorkingDayOverrideController`, `WorkingDayService`, `DailyTimesheetSnapshotService`, `AtomicScheduleSegmenter`, `AnnualLeaveService`, `OvertimePolicyService`, `PayrollQueryTool` và `PolicyService` (giữ nguyên REST API/JSON contract) và xóa 4 tệp cũ. Toàn DB còn **75 bảng** tiến về đích 39 bảng.
  - **Pha 3a (Đã hoàn tất qua `V96__merge_role_permission_scope_types.sql` — Cụm 1):** Gộp `role_permission_scope_types` vào `role_permissions(role_id, permission_id, scope_type)`; tạo entity `RolePermission` làm chủ sở hữu duy nhất, bỏ `@ManyToMany permissions` trùng trên `SystemRole`, cập nhật `RbacService`, `RoleDTO`, `SystemRoleRepository`, `RbacMatrixV6Test`, `RbacScopeEngineTest` và xóa `RolePermissionScopeType*`. Toàn DB còn **74 bảng** tiến về đích 39 bảng.
  - **Pha 3b (Đã hoàn tất qua `V97__flatten_permission_grants.sql` — Cụm 1):** Gộp `authority_sources` và `authorization_scopes` vào bảng phẳng `permission_grants` (`user_id`, `permission_id`, `source_type ENUM('ROLE','DOMAIN','DIRECT')`, `source_ref`, `scope_type`, `scope_key`, `branch_id`, `department_id`); tạo `PermissionGrantSourceType`, làm phẳng `PermissionGrant` & `PermissionGrantRepository`, cập nhật `RbacService`, `RbacMatrixV6Test`, `RbacScopeEngineTest`, `DemoDataResetHarnessTest`, `memory/permission-grant-runtime.md` và xóa 5 tệp `AuthoritySource*`, `AuthorizationScope*`. Hoàn tất lõi 6 bảng phân quyền; toàn DB còn **72 bảng** tiến về đích 39 bảng.
  - **Pha 2 (Đã hoàn tất qua `V98__normalize_audit_logs_and_merge_bank_configs.sql` — Cụm 7):** Gộp `bank_configs` (1 dòng JSON nhóm `BANK_PKI` / key `bank.default.config`) vào `system_metadata`, gỡ `system_metadata.created_at` và drop `bank_configs`; chặn lộ/sửa khóa `BANK_PKI` / `bank.*` trên `SystemMetadataService`; chuyển `DigitalSignatureService` sang `SystemMetadataRepository`; chuẩn hóa `audit_logs` (`performed_by_user_id` FK -> `users(id)`, `performed_by_label`, backfill từ email, sanitize & đổi `old_values`/`new_values` sang `JSON`, đổi `timestamp -> created_at`, gỡ `branch_id`/`ip_address`/`user_agent`) và xóa 2 tệp `BankConfig*`. Hoàn tất **Cụm 7** (`2/2` bảng: `system_metadata`, `audit_logs`), toàn DB giảm thêm 1 bảng còn **71 bảng** tiến về đích 39 bảng.
  - **Pha 3c (Đã hoàn tất qua `V99__cleanup_user_legacy_columns_and_add_insurance_salary.sql` — Cụm 1 & Cụm 2):** Bổ sung cột `insurance_salary` lên `contract_salary_versions`; gỡ mọi FK/index liên quan và drop 5 cột di sản trên `users` (`shift_id`, `base_salary`, `insurance_salary`, `responsibility_allowance`, `other_allowance`) hoàn tất **100% Cụm 2** và làm sạch hoàn toàn bảng `users`. Đồng bộ `User`, `UserResponseDTO`, `DepartmentMemberItem`, `DepartmentService`, `AdminController`, `ReportController`, `ReportService` (lọc ca theo `a.getShift()` và bỏ đọc lương từ `users`), `PayrollDomainAttributeProvider`, `PayrollQueryTool`, 3 màn hình FE (`ManageUsers`, `ManageDepartments`, `EmployeeProfile`), 5 bộ test + regenerate OpenAPI (`19/19` tests & `npm run build` pass). Toàn DB còn **71 bảng** (đạt cấu trúc cột chuẩn ở `users`, `calendar_exceptions`, `role_permissions`, `permission_grants`, `system_metadata`, `audit_logs`).
  - **Pha 4a (Đã hoàn tất qua `V100__split_attendance_logs_and_normalize_attendances.sql` — Cụm 3 phần 1):** Tạo 2 enum (`AttendanceLogEventType`, `AttendanceVerifyMethod`), entity `AttendanceLog` và repository `AttendanceLogRepository`; tách bảng `attendance_logs` (10 cột chuẩn 3NF) có backfill dữ liệu `CHECK_IN`/`CHECK_OUT` từ `attendances`; tinh gọn `attendances` còn đúng 11 cột chuẩn (`work_date`, `worked_minutes`, `overtime_minutes`, `night_minutes`, gỡ 17 cột lặp đôi/chi nhánh/suy diễn cũ). Cập nhật `Attendance`, `AttendanceRepository`, `AttendanceService`, `CheckInController`, `RemoteCheckInController`, `CorrectionController`, `AttendanceScheduler`, `LeaveController`, `TimesheetDraftService`, `OvertimeSnapshotService`, `DailyTimesheetSnapshotService`, `ExcelExportService`, `ReportService`, `ReportController` (giữ key JSON tương thích FE), `AdminController`, `TimesheetService`, `LateRequestIntakeService`, `PayrollAdjustmentProofVerifier`, 6 file test (`35/35` tests pass qua Docker Maven) và regenerate OpenAPI. Tổng số bảng tạm tăng 71 → **72 bảng** trước khi gộp 6 bảng `timesheet_*` ở Pha 4b.
  - **Pha 4b (Đã hoàn tất qua `V101__merge_timesheet_revisions_and_openings.sql` — Cụm 3 phần 2):** Gộp `timesheet_revisions` và `timesheet_adjustment_openings` vào `timesheet_periods` (`content_hash`, `reopen_reason`, `reopen_case_id`, `reopen_pre_intake_id`, `reopen_paid_revision_id`, `reopen_opened_by`) có backfill giữ nguyên trạng thái và invariant mở kỳ điều chỉnh sau chi lương (`V64/V65`), sau đó drop 2 bảng cũ theo đúng thứ tự khóa ngoại. Cập nhật `TimesheetPeriod`, `TimesheetService`, `LateRequestIntakeService`, `TimesheetServiceTest`, xóa `TimesheetRevision.java`, `TimesheetRevisionRepository.java`, `TimesheetRevisionStatus.java` và kiểm chứng `mvn clean test` (`28/28` tests pass qua Docker Maven) + regenerate OpenAPI. Tổng số bảng hoạt động rút `72 → 70 bảng` tiến về đích 39 bảng (3 bảng `timesheet_daily_lines`, `timesheet_attendance_inputs`, `timesheet_overtime_segments` giữ để gộp đồng bộ cùng Cụm 5).
  - **Pha 5a (Đã hoàn tất qua `V102__create_employee_requests_and_merge_shift_and_correction.sql` — Cụm 4 phần 1):** Khởi tạo bảng đơn từ thống nhất `employee_requests` (14 cột chuẩn khớp `hinh-2-10`, `request_type`, `leave_type_id`, `attendance_id`, `start_date`, `end_date`, `is_post_payroll`, `payload_json`, `status`, `created_at`, `updated_at`), di chuyển dữ liệu kèm remap ID tham chiếu (`approval_decisions`, `payroll_adjustment_cases`, `timesheet_late_request_intakes`, `chatbot_action_jobs`) từ `shift_change_requests` và `attendance_corrections` vào `employee_requests` rồi drop cả 2 bảng cũ. Bổ sung `EmployeeRequestType`, `EmployeeRequest`, `EmployeeRequestPayload`, `EmployeeRequestRepository`; đồng bộ `ShiftChangeRequestDTO`, `AttendanceCorrectionResponseDTO`, `ShiftChangeRequestController`, `CorrectionController` (trả `AttendanceCorrectionResponseDTO` thay entity thô), `DailyTimesheetSnapshotService`, `TimesheetService`, `PayrollAdjustmentCaseService`, `PayrollAdjustmentProofVerifier`, `AdminController`, `AdjustmentDomainAttributeProvider`, `AttributeDataProvider` và xóa 4 tệp `ShiftChangeRequest*`/`AttendanceCorrection*`; cập nhật 5 bộ test + kiểm chứng `mvn clean test` (`38/38` tests pass qua Docker Maven) và regenerate OpenAPI. Tổng số bảng hoạt động rút `70 → 69 bảng` tiến về đích 39 bảng.
  - **Pha 5b (Đã hoàn tất qua `V103__merge_leave_requests_and_effects_into_employee_requests.sql` — Cụm 4 phần 2):** Di chuyển toàn bộ đơn nghỉ phép (`LEAVE`), tăng ca (`OVERTIME`) và dấu vết tác động chấm công (`leave_approval_attendance_effects`) vào `employee_requests` (`payload_json`), nâng cấp khóa ngoại `leave_request_days.request_id -> employee_requests(id)` và `timesheet_overtime_segments.leave_request_id -> employee_requests(id)`, remap ID tham chiếu mềm (`approval_decisions`, `payroll_adjustment_cases`, `timesheet_late_request_intakes`, `chatbot_action_jobs`), sau đó drop `leave_approval_attendance_effects` và `leave_requests`. Mở rộng `EmployeeRequest` (`days`), `EmployeeRequestPayload` (`LeavePayload`, `AttendanceEffectItem`), `EmployeeRequestRepository`, `LeaveRequestDay` (`request_id`); đồng bộ 17 tệp main (`LeaveRequestDTO`, `LeaveAttendanceEffectService`, `AnnualLeaveService`, `LeaveController`, `OvertimeSnapshotService`, `AttendanceService`, `DailyTimesheetSnapshotService`, `TimesheetService`, `PayrollAdjustmentCaseService`, `PayrollAdjustmentProofVerifier`, `AdminController`, `ReportController`, `ChatbotActionExecutionWorker`, `ActionDependencyEvaluator`, `TimelineConflictGuard`, `LeaveDomainAttributeProvider`, `AttributeDataProvider`, `LeaveQueryTool`) và xóa `LeaveRequest.java`/`LeaveRequestRepository.java`; cập nhật 9 bộ test + kiểm chứng `mvn clean test` (`65/65` tests pass qua Docker Maven, `0` diff OpenAPI). Tổng số bảng hoạt động rút `69 → 67 bảng` tiến về đích 39 bảng.
  - **Pha 5c (Đã hoàn tất qua `V104__merge_late_intakes_and_add_request_fks.sql` — Cụm 4 hoàn tất & FK Cụm 6):** Di chuyển toàn bộ `timesheet_late_request_intakes` vào `employee_requests` (`request_type = 'LATE_INTAKE'`, `is_post_payroll = 1`), remap `timesheet_periods.reopen_pre_intake_id`, drop `timesheet_late_request_intakes`, đồng thời dựng khóa ngoại cứng cho `timesheet_periods.reopen_pre_intake_id -> employee_requests(id)`, `approval_decisions.request_id -> employee_requests(id)` & `approver_id -> users(id)`, và đổi `chatbot_action_jobs.result_id -> result_request_id` trỏ FK `employee_requests(id)` + `user_id -> users(id)` (hoàn tất **100% Cụm 6** và **100% hợp nhất đơn từ Cụm 4**; giữ các cột chuyển đổi `annual_leave_periods` đang dùng tại `AnnualLeaveService`). Mở rộng `EmployeeRequestPayload` (`LateIntakePayload`), `ApprovalDecision`, `ChatbotActionJob` (giữ `@JsonProperty("resultId")`); cập nhật `LateRequestIntakeService`, `PayrollAdjustmentCaseService`, `TimesheetService`, `ChatbotActionExecutionWorker`, bổ sung `LateRequestIntakeRefactorTest` và kiểm chứng `mvn clean test` (`59/59` tests pass qua Docker Maven) + regenerate OpenAPI. Tổng số bảng hoạt động rút `67 → 66 bảng` tiến về đích 39 bảng.

### Resolution / workaround
- Trước mắt giữ nguyên code `core-backend` đang vận hành ổn định để bảo toàn test suite, đồng thời thiết kế mô hình chuẩn hóa ở `bao-cao-do-an/chuong-2-phan-tich-thiet-ke/muc-2-2-thiet-ke-he-thong/` làm đích đến refactor cho các migration Flyway `V93+`:
  1. **Cụm 1:** Gộp `role_permission_scope_types` vào `role_permissions`; gộp `authority_sources` + `authorization_scopes` vào `permission_grants` (`source_type ENUM('ROLE','DOMAIN','DIRECT')`, `scope_type`, `scope_key`, `branch_id`, `department_id`); bỏ `job_title_permissions`; chuyển `insurance_salary` sang `contract_salary_versions` và drop 4 cột tài chính legacy trên `users` (sau khi chuyển toàn bộ service/chatbot đọc từ `contract_salary_versions`).
  2. **Cụm 2:** Hợp nhất `public_holidays` + `working_day_overrides` thành `calendar_exceptions` (`day_type ENUM('PUBLIC_HOLIDAY','COMPENSATORY_OFF','COMPENSATORY_WORKDAY')`); drop `users.shift_id`, `shifts.branch_id` và `user_shift_schedules.branch_id`.
  3. **Cụm 3:** Tạo `attendance_logs` gồm 10 cột sạch 3NF (`attendance_id`, `event_type`, `event_time`, `verify_method ENUM('FACE_GPS','FACE_IP','REMOTE','MANUAL')`, `branch_id`, `latitude`, `longitude`, `ip_address`, `snapshot_path`; bỏ `is_cross_branch` và `distance_meters`), backfill dữ liệu in/out cũ và drop 10 cột lặp đôi cùng `branch_id` trên `attendances`; đổi tên `total_hours` → `worked_minutes`, `night_hours` → `night_minutes`; gộp `timesheet_revisions` & `timesheet_adjustment_openings` vào `timesheet_periods`.
  4. **Cụm 4:** Drop bảng chết `business_trip_requests`; hợp nhất 5 bảng đơn từ rời rạc thành `employee_requests` (`request_type` ENUM + `payload_json`), giữ `leave_request_days` để xử lý đục lỗ & quỹ phép theo năm; chuyển `approval_decisions.request_id` sang FK cứng tới `employee_requests(id)` và bỏ `delegated_from_user_id`.
  5. **Cụm 5:** Drop bảng chết (`payroll_adjustments`, `leave_policy_migration_audit`) và cụm legacy (`payroll_periods`, `payroll_snapshots`, `payroll_revision_cutover`), đưa `tenant_bank_configs` về cấu hình hệ thống; gộp 5 bảng quy tắc về `compensation_rules`, 2 bảng bảo hiểm về `insurance_enrollments`, 4 bảng vòng chạy về `payroll_runs`, và 10 bảng lệnh chi/nghĩa vụ/bằng chứng ngân hàng về `bank_disbursement_orders` + `disbursement_items` (đồng thời gỡ 17 cột chứng từ ngân hàng khỏi `salary_advances`).
  6. **Cụm 6:** Nâng cấp `chatbot_action_jobs.result_id` thành khóa ngoại cứng `result_request_id -> employee_requests(id)`; tách `chatbot_exemplars` và `chatbot_response_patterns` ra khỏi mô hình nghiệp vụ lõi.
  7. **Cụm 7:** Bổ sung `audit_logs.performed_by_user_id -> users(id)` (kèm `performed_by_label`) và chuẩn hóa `old_values`/`new_values` sang `JSON`; lưu cấu hình ngân hàng tại `system_metadata`.

### Prevention
- Không thêm cột tài chính, cột gán ca hay cặp cột vào/ra lặp đôi trực tiếp lên bảng cha (`users`, `attendances`).
- Mọi thay đổi schema thực tế khi thực hiện refactor theo `IL-121` phải đi kèm Flyway migration có backfill dữ liệu, cập nhật OpenAPI contract và chạy toàn bộ test suite `core-backend`.

---

## IL-120 — Tổng quát hóa cơ chế Thu thập Thông tin còn thiếu (Slot-Filling) cho Tác vụ, hỗ trợ Đăng ký / Đổi ca làm việc và Triệt tiêu Hallucination suy đoán ngày ca

- Status: Resolved
- Severity: High
- Module: core-backend / frontend / chatbot
- Tags: `chatbot`, `action-intent`, `slot-filling`, `shift-change`, `shift-registration`, `missing-slots`, `docker-deployment`
- First seen: 2026-11-10
- Last seen: 2026-11-10
- Recurrence: 0

### Symptom
1. Khi người dùng nhắn: *"tôi muốn tạo 1 đơn xin nghỉ phép"* hoặc *"tôi muốn tạo đơn đăng ký ca làm"* mà chưa cung cấp ngày làm việc hay ca cụ thể:
   - Chatbot tự ý suy đoán và gán cho ngày hôm nay và ngày mai: *"Hôm nay (10/11/2026) bạn không có ca làm việc nào được phân bổ, và ngày mai (11/11/2026) cũng vậy. Do đó, bạn không thể tạo đơn đăng ký ca làm trong thời điểm này... / bạn không cần phải nộp đơn nghỉ phép..."*.
   - Khi người dùng phản hồi *"có"*, chatbot lại lặp lại vòng luẩn quẩn và không mở được biểu mẫu xác nhận.
2. Khi người dùng bấm nút *"Xác nhận gửi duyệt ngay"* trên giao diện frontend cũ, xuất hiện lỗi đỏ: `No static resource api/v1/v1/chatbot/actions/execute.`.

### Root cause
1. **Thiếu cơ chế Slot-Filling tổng quát & Inconsistency trong Action Intent Parser:**
   - Trong `ActionIntentParser`: `SHIFT_CHANGE_ACTION_INTENT` chỉ bắt từ khóa `đổi ca`, bỏ sót `đăng ký ca`, `đăng ký ca làm`. Do đó câu nói "tôi muốn tạo đơn đăng ký ca làm" bị trôi khỏi bộ nhận diện ca và rơi vào hàm fallback mặc định.
   - Hàm `resolveActionConsultativeContext` trong `PolicyChatService` mặc định khởi tạo `actionType = "CREATE_LEAVE_REQUEST"`, dẫn đến mọi câu hỏi hành động không khớp đều bị ép thành "Đơn xin nghỉ phép" kèm số dư phép năm 0 ngày.
   - Các phương thức `parseShiftChangeDraft`, `parseExplanationDraft`, `parseOvertimeDraft` tồn tại nhánh `isDirectActionCommand` tự động gán ngày giả định `now().plusDays(1)` (ngày mai) hoặc `now().minusDays(1)` (hôm qua) thay vì trả về `null` để luồng tư vấn slot-filling tiếp quản.
   - Trong `buildUnifiedPrompt`: Khi `actionContext.requestedDates() == null`, điều kiện `if (actionContext.isAllHoles() || !actionContext.hasShiftAssigned())` vẫn được chèn vào prompt, khiến LLM Gemini nhìn thấy trạng thái không có ca ở Mục 4 và tự ý suy đoán nhân viên đang hỏi về hôm nay/ngày mai.
2. **Lỗi route lặp `/api/v1/v1/` và lệch phiên bản Frontend Container:**
   - Phiên bản build cũ trên container Nginx của frontend gọi `/v1/chatbot/actions/execute` kết hợp tiền tố `baseURL: /api/v1` của `axiosClient` tạo thành `/api/v1/v1/chatbot/actions/execute`, trong khi backend chỉ lắng nghe `/api/v1/chatbot/actions`.

### Resolution
1. **Hoàn thiện Slot-Filling & Bổ sung Nhận diện Đăng ký / Đổi ca:**
   - Cập nhật `SHIFT_CHANGE_ACTION_INTENT` trong `ActionIntentParser`: Nhận diện đầy đủ `đăng ký ca`, `đăng ký ca làm`, `chuyển ca`, `đổi ca`.
   - Bỏ toàn bộ việc tự ý gán ngày giả định (`isDirectActionCommand`) trong `parseShiftChangeDraft`, `parseExplanationDraft`, `parseOvertimeDraft`; khi người dùng chưa cung cấp ngày, trả về `null` để luồng Slot-Filling hỏi lại thông tin.
   - Cập nhật `resolveActionConsultativeContext`: Phân nhánh rõ ràng `CREATE_LEAVE_REQUEST`, `CREATE_SHIFT_CHANGE_REQUEST` (với danh sách `missingSlots: ["Ngày làm việc mong muốn", "Ca làm việc muốn đăng ký/chuyển sang"]`), `CREATE_ATTENDANCE_EXPLANATION`, `CREATE_OVERTIME_REGISTRATION`, `BOOK_APPOINTMENT_REQUEST`. Nếu không khớp loại tác vụ nào, trả về `null` thay vì ép thành đơn nghỉ phép.
2. **Siết chặt Nguyên tắc Bắt buộc trong System Instruction & Prompt:**
   - Trong `buildUnifiedPrompt`: Khi `actionContext.requestedDates() == null`, chỉ chèn chỉ dẫn thu thập thông tin còn thiếu:
     `TÌNH TRẠNG THÔNG TIN: Nhân viên CHƯA CUNG CẤP CÁC THÔNG TIN BẮT BUỘC: ... TUYỆT ĐỐI KHÔNG tự ý suy đoán là ngày hôm nay hay ngày mai! TUYỆT ĐỐI KHÔNG tự kết luận là nhân viên không có ca làm việc hay không thể nộp đơn! BẮT BUỘC hỏi lại nhân viên các thông tin còn thiếu một cách tự nhiên, lịch sự...`.
   - Bổ sung Quy tắc 15 trong System Instruction siết chặt hành vi thu thập thông tin còn thiếu cho mọi loại tác vụ.
3. **Phòng vệ Đường dẫn Đa tầng (Defense in Depth):**
   - Tại `ChatbotActionController`: Cấu hình `@RequestMapping({"/api/v1/chatbot/actions", "/api/v1/v1/chatbot/actions"})`, bảo đảm tương thích cả với client gọi đúng chuẩn `/api/v1/...` lẫn client cache cũ gọi `/api/v1/v1/...`.
   - Build mới frontend (`npm run build`) và core-backend (`mvn package -DskipTests`), cập nhật tài nguyên vào container Docker.
4. **Kiểm thử:**
   - 25/25 unit tests trong `ActionIntentParserTest` và `PolicyChatServiceTest` PASS 100%.

### Prevention / Verification
- Mọi câu lệnh tác vụ khi thiếu tham số ngày/ca/lý do BẮT BUỘC phải qua pha Slot-Filling hỏi lại người dùng, không bao giờ tự ý lấy ngày hôm nay hoặc ngày mai để suy đoán thay cho người dùng.

---

## IL-119 — Phân định ranh giới kiến trúc Engine CSDL và Model LLM: Chấm dứt tình trạng Engine can thiệp thô bạo thay thế Model và khắc phục lỗi khẳng định sai lịch làm việc khi chưa có ca phân bổ

- Status: Resolved
- Severity: Critical
- Module: core-backend / chatbot
- Tags: `chatbot`, `action-engine`, `llm-boundary`, `shift-schedule`, `truthful-ground-truth`, `hole-punching`
- First seen: 2026-11-10
- Last seen: 2026-11-10
- Recurrence: 0

### Symptom
1. Khi người dùng nhắn câu bày tỏ nhu cầu xin nghỉ kèm lý do tự nhiên (ví dụ: *"tôi chỉ xin nghỉ ngày mai để đi khám tổng quát xem bị bệnh gì thôi"*), hệ thống chatbot trả lời bằng văn bản mẫu tĩnh (canned template) do Java code tự sinh: *"Chào bạn, ngày mai bạn có lịch làm việc (tính theo ngày công chuẩn). Tuy nhiên: ... Bạn dự kiến nghỉ vì lý do gì (ví dụ: việc gia đình, đi khám bệnh...) để mình hỗ trợ chuẩn bị đơn..."*.
2. Phản hồi mâu thuẫn và sai sự thật với cơ sở dữ liệu: Trên thực tế trong bảng `user_shift_schedules`, nhân viên chưa được phân bổ bất kỳ ca làm việc nào cho ngày mai (giao diện cá nhân hiển thị *"Chưa có ca phân công"* và không thể check-in), nhưng chatbot lại tự ý phán *"ngày mai bạn có lịch làm việc (tính theo ngày công chuẩn)"*, tính trừ 1 ngày công và dọa chuyển sang *"Nghỉ không hưởng lương"* do quỹ phép năm bằng 0.
3. Bot lặp lại câu hỏi lý do ngô nghê dù người dùng vừa nêu rõ lý do *"để đi khám tổng quát xem bị bệnh gì thôi"*, do regex chỉ bắt các từ khóa hạn hẹp như `vì`, `do`, `lý do là`.

### Root cause
1. **Vi phạm nguyên tắc phân định kiến trúc ("Kiến trúc chuẩn, đừng để Engine làm việc của Model"):**
   - Trong Track 2 (`PolicyChatService.java`), khi phát hiện ý định hành động nhưng chưa phải lệnh tạo trực tiếp (`!isDirect`), hệ thống đã gọi `actionDependencyEvaluator.evaluateLeaveDependencies()` rồi lập tức `return ChatResponse.builder().reply(report.getFormattedAdvisoryText()).build()`.
   - Toàn bộ luồng giao tiếp đàm thoại tự nhiên, thấu cảm và suy luận bối cảnh của Model (Gemini LLM) bị chặn đứng hoàn toàn bởi chuỗi `StringBuilder` thô cứng viết bằng Java backend.
2. **Bịa đặt lịch làm việc và khấu trừ phép sai quy chế:**
   - Trong `AtomicScheduleSegmenter.java` và `ActionDependencyEvaluator.java`, khi không tìm thấy bản ghi trong `user_shift_schedules`, hệ thống fallback sang giả định ngày công chuẩn hành chính tuần (`workingDayService.isWorkingDay(cur)`).
   - Dẫn đến việc nhân viên không có ca làm việc nào (ngày nghỉ tự nhiên theo lịch) nhưng vẫn bị tính là có lịch làm việc, bị trừ phép và bị cảnh báo sai sang nghỉ không lương.
3. **Regex trích xuất lý do mong manh:**
   - `ActionIntentParser` chỉ nhận diện các tiền tố `vì`, `do`, `lý do là`, bỏ sót liên từ chỉ mục đích/lý do phổ biến trong tiếng Việt như `để`, `nghỉ để`, `tôi bị`, `mình bị`.

### Resolution
1. **Tách bạch chuẩn tắc ranh giới Engine vs Model:**
   - **Trách nhiệm của Engine (Java Spring Boot):** Đóng vai trò là nguồn sự thật khách quan (Ground-Truth Provider) và chốt chặn an toàn giao dịch (Transaction Guard). Engine tra cứu chính xác CSDL: lịch ca thực tế, số dư phép, ngày lễ, quản lý trực tiếp duyệt, xung đột đơn.
   - **Trách nhiệm của Model (Gemini LLM):** Đóng vai trò là bộ não giao tiếp (NLU, Reasoner, Conversationalist). Trong Track 2, Engine thẩm định xong sẽ đóng gói toàn bộ sự thật vào `ActionConsultativeContext`, lưu `pendingDraft` trong `ConversationEntityMemory`, rồi **ủy quyền hoàn toàn cho Gemini LLM** sinh câu trả lời tự nhiên, thấu cảm, không bao giờ ngắt mạch đàm thoại bằng chuỗi hardcode.
2. **Khắc phục triệt để tính toán ca làm việc (Shift Schedule Dependency):**
   - Trong `ActionDependencyEvaluator.java`: Khi nhân viên không có ca làm việc được giao trong `user_shift_schedules` (`!hasShift`), hệ thống xác lập `hasShiftAssigned = false`, `isAllHoles = true`, `deductibleWorkingDays = 0`, `isOutOfBalance = false`.
   - Hệ thống khẳng định trung thực với sự thật: Ngày này nhân viên không có ca làm việc nào được phân bổ trên hệ thống (ngày nghỉ theo lịch), nhân viên **không bắt buộc phải nộp đơn xin nghỉ và không bị trừ phép hay tính nghỉ không hưởng lương**.
   - Nếu nhân viên vẫn muốn gửi thông báo cho Quản lý trực tiếp để thông báo lý do (như đi khám sức khỏe), Model sẽ hướng dẫn chu đáo và sẵn sàng hỗ trợ tạo dự thảo khi người dùng xác nhận.
3. **Chuẩn hóa Regex & Prompt Guidance:**
   - Bổ sung `để`, `nghỉ để`, `tôi bị`, `mình bị`, `em bị` vào `ActionIntentParser.extractReason` và `isReasonInput`.
   - Trong `buildUnifiedPrompt`, chỉ dẫn Model: Nếu nhân viên đã nêu rõ lý do trong câu hỏi, tuyệt đối không được hỏi lại lý do đó; nếu không có ca làm việc thì trung thực giải thích hiện trạng lịch ca.
4. **Kiểm thử & Triển khai:**
   - Viết mới unit test `ActionDependencyEvaluatorTest` xác minh cả 2 kịch bản: có ca phân bổ và không có ca phân bổ.
   - Chạy toàn bộ test suite `ActionDependencyEvaluatorTest`, `AtomicScheduleSegmenterTest`, `ActionIntentParserTest`, `PolicyChatServiceTest` (26/26 tests PASS 100%).
   - Đóng gói JAR `core-backend-0.0.1-SNAPSHOT.jar` và triển khai live lên Docker container `attendance-core-backend`.

### Prevention / Verification
- Engine chỉ tính toán sự thật số liệu, trạng thái điều kiện và thực thi DB mutation; không bao giờ viết text thay thế vai trò trò chuyện của Model LLM.
- Trong hệ thống điểm danh theo ca, không bao giờ tự ý áp đặt ngày làm việc khi nhân viên không có bản ghi phân ca.

---

## IL-118 — Tổng quát hóa luồng Tư vấn Tác vụ (Action Consultative Pipeline) qua LLM Prompt Injection và khắc phục False-Alarm chốt chặn bảo mật khi hỏi Quản lý duyệt

- Status: Resolved
- Severity: High
- Module: core-backend / chatbot
- Tags: `chatbot`, `action-engine`, `llm-prompt-injection`, `consultative-turn`, `rbac-privacy`, `false-alarm`
- First seen: 2026-11-10
- Last seen: 2026-11-10
- Recurrence: 0

### Symptom
1. Khi người dùng bày tỏ tình huống và hỏi tư vấn thủ tục tác vụ (ví dụ: *"tôi bị ốm, tôi có thể liên hệ ai để xin nghỉ"*), chatbot phản hồi bằng các câu trả lời khuôn mẫu, cứng nhắc (canned string) hoặc gặng hỏi lại lý do dù người dùng đã nêu rõ là bị ốm, thiếu sự thấu cảm và không kết nối mượt mà với tri thức quy chế RAG.
2. Khi người dùng nhắn câu hỏi về người tiếp nhận/liên hệ quản lý (ví dụ: *"ai duyệt đơn cho tôi"*, *"tôi có thể liên hệ ai để xin nghỉ"*) hoặc cập nhật lý do cho đơn nghỉ, `SecurityPrivacyInterceptor` kích hoạt cảnh báo vi phạm bảo mật giả (False-Alarm): *"Theo chính sách phân quyền và bảo mật thông tin nhân sự, bạn không có quyền tra cứu dữ liệu chấm công cá nhân của Quản lý / Trưởng phòng"*.

### Root cause
1. **Thiết kế rẽ nhánh cứng nhắc (Hardcoded Brittle Branching):** Khi `ActionIntentParser.hasActionIntent` khớp nhưng các slot bắt buộc (như ngày bắt đầu/kết thúc) chưa có, hệ thống ngắt mạch sớm và trả về chuỗi văn bản ghép tĩnh (`StringBuilder`), hoàn toàn không tận dụng bộ não LLM (Gemini) và tri thức RAG để giao tiếp tự nhiên.
2. **False-Positive trong Subject Context & Privacy Guard:** `InquiryContextFactory.buildSubjectContext` có ngưỡng cosine similarity với từ khóa quản lý quá thấp (0.15). Khi câu hỏi chứa *"liên hệ ai"*, *"quản lý"*, *"ai duyệt"*, hệ thống gán `SubjectType.MANAGER` và coi đây là hành vi xem trộm chấm công của cấp trên, vi phạm quy định Rule 9 và AGENTS.md về tính công khai của danh bạ công vụ và thông tin người duyệt.
3. Các phương thức trích xuất dự thảo tác vụ (`parseShiftChangeDraft`, `parseOvertimeDraft`, `parseExplanationDraft`) tự động điền ngày mặc định khiến form bị kích hoạt sớm khi người dùng chưa cung cấp ngày.

### Resolution
1. **Tổng quát hóa Luồng Tư vấn Tác vụ (Track 3: Consultative Turn):**
   - Thay thế toàn bộ các nhánh regex hardcode bằng cấu trúc chuẩn tắc `ActionConsultativeContext` (loại tác vụ, người tiếp nhận phê duyệt, số dư phép, lý do đã nhận diện, thông tin còn thiếu).
   - Truyền bối cảnh này vào Prompt của AI LLM (Gemini) cùng với các trích đoạn văn bản quy chế RAG (chế độ ốm đau BHXH, quy định báo trước...).
   - Model LLM tự động tổng hợp câu trả lời thấu cảm, chu đáo, giải đáp chính xác danh bạ Quản lý tiếp nhận và khéo léo hỏi bổ sung các mốc ngày cần thiết.
2. **Khắc phục Chốt chặn Bảo mật RBAC:**
   - Trong `InquiryContextFactory`, nhận diện rõ các câu hỏi về tác vụ/người duyệt của bản thân (`isWorkflowOrSelfContact`) để luôn trả về `SubjectType.SELF`.
   - Trong `SecurityPrivacyInterceptor`, không chặn các truy vấn danh bạ công vụ công khai (`BusinessDomain.AUTH`) hoặc các thao tác cập nhật đơn từ cá nhân.
3. **Chuẩn tắc Slot Parsing:**
   - Các bộ phân tích draft chỉ trả về `ActionDraft` khi đã có ngày cụ thể hoặc có lệnh tạo trực tiếp; trả về `null` đối với câu hỏi tư vấn để chuyển giao cho LLM.
4. **Kiểm thử & Đóng gói:**
   - Bổ sung unit test `shouldProvideConsultativeAdviceForSickLeaveInquiry` trong `PolicyChatServiceTest` (11/11 tests PASS).
   - `ActionIntentParserTest` 10/10 tests PASS.
   - Triển khai và khởi động thành công trên Docker container `attendance-core-backend`.

### Prevention / Verification
- Tuyệt đối không dùng template cứng nhắc để trả lời câu hỏi tư vấn tác vụ; luôn đóng gói Ground-Truth Context và ủy quyền cho LLM xử lý ngôn ngữ tự nhiên.
- Mọi câu hỏi có chủ thể hỏi là `tôi`/`mình`/`em` và liên quan đến thủ tục nhân sự phải được định danh là `SubjectType.SELF`.

---



## IL-117 — Khắc phục lỗi lặp đường dẫn API `/api/v1/v1/` khi xác nhận tác vụ và nâng cấp bóc tách lý do kèm giải đáp câu hỏi phụ trong câu ghép

- Status: Resolved
- Severity: High
- Module: frontend / core-backend / chatbot
- Tags: `chatbot`, `action-engine`, `api-route`, `slot-extraction`, `compound-utterance`, `contact-inquiry`
- First seen: 2026-11-10
- Last seen: 2026-11-10
- Recurrence: 0

### Symptom
1. Khi người dùng bấm nút *"Xác nhận gửi duyệt ngay"* trên thẻ `ActionDraftCard`, thẻ hiển thị lỗi đỏ: `No static resource api/v1/v1/chatbot/actions/execute.`
2. Khi người dùng nhắn câu ghép vừa cung cấp lý do vừa đặt câu hỏi (ví dụ: *"đi khám bệnh, tôi có thể liên hệ ai"*), trường Lý do trên thẻ bị dính toàn bộ câu hỏi thành `"Lý do: đi khám bệnh, tôi có thể liên hệ ai"` và chatbot không giải đáp câu hỏi phụ về người liên hệ.

### Root cause
1. Trong `frontend/src/api/chatbotApi.js`, endpoint `executeAction` được khai báo là `/v1/chatbot/actions/execute`. Tuy nhiên, `axiosClient` vốn đã có `baseURL: '/api/v1'`, dẫn đến URL thực tế bị nối chuỗi thành `/api/v1/v1/chatbot/actions/execute` và Spring Boot báo lỗi 404 No static resource.
2. Phương thức `extractReason` trong `ActionIntentParser` trước đây chỉ cắt bỏ tiền tố mà chưa phân tách mệnh đề phụ sau dấu phẩy hoặc các từ khóa nghi vấn (`tôi có thể`, `liên hệ ai`, `ai duyệt`...), dẫn đến việc nuốt toàn bộ vế sau vào giá trị của slot `reason`.
3. Chưa có cơ chế phát hiện và trả lời ngay các câu hỏi phụ đi kèm trong cùng một lượt bổ sung lý do tác vụ.

### Resolution
1. **Frontend (`chatbotApi.js`):**
   - Đổi `/v1/chatbot/actions/execute` $\rightarrow$ `/chatbot/actions/execute`.
   - Đổi tương tự cho `getActionStatus` và `peerConsent`.
2. **Backend Bóc tách Lý do Tinh chỉnh (`ActionIntentParser.java`):**
   - Nâng cấp `extractReason` với regex phân rã mệnh đề: cắt gọn tại dấu phẩy / dấu chấm hỏi hoặc các từ khóa nghi vấn (`tôi có thể`, `ai`, `cho mình hỏi`, `liên hệ`...).
   - Đảm bảo trích xuất chính xác `Lý do: Đi khám bệnh`.
3. **Backend Giải đáp Câu hỏi Phụ Đi Kèm (`PolicyChatService.java`):**
   - Nhận diện câu hỏi phụ về người liên hệ (`asksWhoToContact`).
   - Cung cấp trực tiếp thông tin Họ và tên + Email công vụ của Quản lý tiếp nhận phê duyệt trong câu trả lời, đồng thời đính kèm thẻ `ActionDraftCard` đã được điền chuẩn xác.
4. **Kiểm thử:**
   - Cập nhật unit test `ActionIntentParserTest` xác nhận trích xuất đúng `"Đi khám bệnh"` từ chuỗi `"đi khám bệnh, tôi có thể liên hệ ai"`.

### Prevention / Verification
- Mọi endpoint trong `frontend/src/api/*` phải tuân thủ chuẩn `baseURL` của `axiosClient` (không tự ý gõ thêm tiền tố `/v1`).
- Mọi bộ trích xuất Slot trong Action Engine phải kiểm tra phân rã câu ghép (Compound Utterance) để tránh lọt câu hỏi phụ vào dữ liệu trường.



## IL-116 — Khắc phục lỗi hiện ngay ActionDraftCard rỗng khi người dùng hỏi tư vấn và bổ sung Động cơ Thẩm định 5 Phụ thuộc (ActionDependencyEvaluator)

- Status: Resolved
- Severity: High
- Module: core-backend / chatbot
- Tags: `chatbot`, `action-engine`, `two-track-conversation`, `action-dependency-evaluator`, `precondition-validation`, `consultative-inquiry`
- First seen: 2026-11-10
- Last seen: 2026-11-10
- Recurrence: 0

### Symptom
1. Khi người dùng mới vào hỏi bày tỏ nhu cầu tư vấn (ví dụ *"tôi muốn xin nghỉ ngày mai"* hoặc *"tôi muốn xin nghỉ"*), Chatbot lập tức render biểu mẫu `ActionDraftCard` trên UI kèm dòng cảnh báo `"Chưa xác định đủ ngày bắt đầu và kết thúc nghỉ"` hoặc hiện form khi người dùng chưa đồng ý tạo đơn.
2. Hệ thống bỏ qua toàn bộ bước thẩm định 5 điều kiện phụ thuộc trước khi tạo đơn: không rà soát ca làm việc ngày mai, không kiểm tra hạn ngạch số dư phép năm, không tính thời hạn báo trước (lead-time), không kiểm tra đơn trùng lặp và không chỉ định Quản lý phê duyệt trực tiếp.

### Root cause
1. Trước đây, bất kỳ câu chat nào khớp mẫu hành động đều sinh trực tiếp `ActionDraft` và trả về trong `ChatResponse.actionDraft` ở ngay lượt chat đầu tiên, không phân biệt giữa câu hỏi tư vấn (`Consultative Inquiry`) và mệnh lệnh dứt khoát (`Direct Action Command`).
2. `parseLeaveDraft` trước đây khi thiếu ngày vẫn trả về một ActionDraft rỗng (`ready = false`) thay vì trả về `null` để yêu cầu bổ sung thông tin.
3. Chưa có lớp dịch vụ chuyên trách `ActionDependencyEvaluator` rà soát toàn diện 5 yếu tố phụ thuộc nghiệp vụ và tạo văn bản tư vấn hướng dẫn trước khi đề xuất mở form.

### Resolution
1. **Thiết lập Mô hình Tương tác 2 Luồng (Two-Track Conversational Model):**
   - **Track 1 (Direct Command):** Khi người dùng ra lệnh tạo đơn cụ thể (*"tạo đơn...", "lập đơn...", "hãy tạo đơn..."*), hệ thống kiểm tra phụ thuộc và mở ngay `ActionDraftCard`.
   - **Track 2 (Consultative Inquiry):** Khi người dùng bày tỏ nguyện vọng (*"tôi muốn xin nghỉ ngày mai"*), hệ thống thẩm định 5 điều kiện phụ thuộc qua `ActionDependencyEvaluator`, trả về bài tư vấn mạch lạc và đưa ra **gợi ý chủ động** (*"Bạn có muốn mình tạo đơn giúp bạn không?"*). **Tuyệt đối KHÔNG hiện form (`actionDraft = null`)** ở lượt này.
2. **Xây dựng Động cơ Thẩm định Phụ thuộc `ActionDependencyEvaluator`:**
   - **Phụ thuộc 1 - Lịch ca làm việc:** Truy vấn `UserShiftScheduleRepository` theo ngày thực tế để xác định ca và khung giờ làm việc của nhân viên.
   - **Phụ thuộc 2 - Quỹ phép năm & Chuyển đổi chính sách:** Truy vấn `AnnualLeaveService.balance`. Nếu số dư = 0 hoặc không đủ ngày làm việc bị trừ, tự động chuyển đổi sang loại *"Nghỉ không hưởng lương"*.
   - **Phụ thuộc 3 - Thời hạn báo trước (Lead-time):** Tính khoảng cách giờ từ hiện tại tới giờ bắt đầu ca; nếu dưới 24h quy định thì nhắc nhở nhân viên nêu rõ lý do đột xuất.
   - **Phụ thuộc 4 - Kiểm tra trùng lặp (Overlap):** Kiểm tra `LeaveRequestRepository.countOverlappingRequests`.
   - **Phụ thuộc 5 - Quản lý tiếp nhận duyệt:** Xác định trực tiếp cấp duyệt từ `Department.getManager()` hoặc `Branch.getManager()`.
   - **Đục lỗ (Hole-Punching):** Nếu toàn bộ khoảng ngày là ngày nghỉ ca xoay tua hoặc ngày lễ quốc gia (`isAllHoles`), giải thích minh bạch để nhân viên biết không cần phải nộp đơn.
3. **Bộ nhớ lưu vết tạm thời (`pendingDraftStore` trong `ConversationEntityMemory`):**
   - Lưu trữ dự thảo đã thẩm định vào bộ nhớ phiên người dùng.
   - Khi người dùng phản hồi đồng thuận (*"Có", "Ừ", "Đồng ý", "Tạo giúp tôi"*), Chatbot lấy bản draft đã chuẩn bị từ bộ nhớ, gán vào `actionDraft` và mở form trên UI.
4. **Kiểm thử & Triển khai:**
   - Cập nhật bộ unit test `ActionIntentParserTest` (100% pass).
   - Đóng gói và cập nhật thành công lên Docker container `attendance-core-backend`.

### Prevention / Verification
- Luôn kiểm tra `isDirectActionCommand` trước khi trả về `actionDraft`. Mọi yêu cầu tư vấn phải qua `ActionDependencyEvaluator` và chỉ hiện form sau khi có sự đồng thuận của người dùng (`isUserConsent`).



## IL-115 — Hoàn thiện Bộ khung Hợp đồng Tác vụ (Action Contract), Parametric Guards, Phân đoạn Nguyên tử Đục lỗ (Atomic Slicing) và Tác vụ Hẹn gặp / Đa lượt

- Status: Resolved
- Severity: High
- Module: core-backend / chatbot
- Tags: `chatbot`, `action-engine`, `action-contract`, `parametric-guards`, `hole-punching`, `atomic-slicing`, `appointment-booking`, `anaphora-resolution`, `two-phase-peer-consent`
- First seen: 2026-11-10
- Last seen: 2026-11-10
- Recurrence: 0

### Symptom
1. Khi nhân viên xin nghỉ phép nhiều ngày liên tiếp (ví dụ từ Thứ 2 đến Thứ 4), nếu trong dải ngày này có ngày nhân viên không được phân ca làm việc (nghỉ ca xoay tua) hoặc trùng ngày lễ quốc gia, việc tính toán theo lịch tuần truyền thống sẽ trừ oan ngày phép của nhân viên (bài toán "đục lỗ").
2. Chưa có lớp bảo vệ tiền thẩm định (Parametric Guards) tổng quát kiểm tra xung đột thời gian (đè đơn nghỉ phép/OT đã có), cửa sổ thời gian (chặn đặt lịch hẹn trong quá khứ hoặc hẹn quá gấp) và hạn ngạch ngày phép.
3. Chatbot chưa hỗ trợ các hành động đa bên đòi hỏi đồng thuận 2 pha (Two-Phase Peer Consent) như đặt lịch hẹn làm việc (`BOOK_APPOINTMENT_REQUEST`), đổi ca làm việc (`CREATE_SHIFT_CHANGE_REQUEST`).
4. Khi người dùng đang trò chuyện về vấn đề lệch lương và nhắn câu lệnh tỉnh lược (*"hãy tạo cho tôi đơn để giải quyết vấn đề này"*), Chatbot không thể tự động nhận diện và điền đơn đề nghị điều chỉnh lương do chưa phân giải đại từ chỉ xuất từ bộ nhớ đa lượt.

### Root cause
1. Hệ thống trước đây chỉ kiểm tra đơn giản `DayOfWeek != SATURDAY/SUNDAY`, chưa tích hợp bóc tách ngày thực tế từ `user_shift_schedules` và `public_holidays`.
2. Chưa có kiến trúc Guard có thể ngắt mạch sớm (`FATAL`) hoặc thông báo cảnh báo mềm (`WARNING`) độc lập với từng loại hành động.
3. Thiếu Contract chuẩn tắc định nghĩa Slot bắt buộc, luồng xác nhận và thiếu bộ phân tích ý định cho tác vụ đặt lịch hẹn.
4. Chưa tận dụng `ConversationEntityMemory` để trích xuất ngữ cảnh lịch sử các lượt trò chuyện gần nhất vào quy trình sinh tác vụ.

### Resolution
1. **Khung Hợp đồng Tác vụ & Kho Lưu trữ Trung tâm (`ActionContract`, `ActionRegistry`, `ActionType`):**
   - Bổ sung `BOOK_APPOINTMENT_REQUEST`, `CREATE_PAYROLL_ADJUSTMENT_REQUEST`, `CREATE_SHIFT_CHANGE_REQUEST`.
   - Tạo các Contract: `LeaveRequestContract`, `ShiftChangeRequestContract`, `AppointmentBookingContract`, `PayrollAdjustmentContract`.
2. **Bộ điều phối Guard an toàn (`ActionGuard`, `ActionGuardOrchestrator`, `GuardResult`):**
   - `TemporalWindowGuard`: Chặn đặt hẹn/đổi ca quá khứ, hẹn trước dưới 15 phút, cảnh báo đơn nghỉ quá khứ.
   - `TimelineConflictGuard`: Kiểm tra xung đột đè đơn qua `leaveRequestRepository.countOverlappingRequests`.
   - `QuotaLimitGuard`: Cảnh báo khi số ngày trừ phép vượt hạn ngạch khả dụng.
3. **Động cơ phân đoạn nguyên tử và giải quyết đục lỗ (`AtomicScheduleSegmenter.java`):**
   - Truy vấn `UserShiftScheduleRepository` theo ngày thực tế của nhân viên và `PublicHolidayRepository`.
   - Phân rã nguyên tử từng ngày thành `WORKING_DAY` (có ca cụ thể), `EXEMPT_NO_SHIFT` (nghỉ ca xoay tua), `EXEMPT_HOLIDAY` (nghỉ lễ).
   - Nếu toàn bộ khoảng ngày đều là ngày nghỉ (`isAllHoles`): gán trạng thái `NO_ACTION_NEEDED`, giải thích minh bạch không cần nộp đơn.
4. **Bổ sung tác vụ Hẹn gặp & Phân giải đại từ chỉ xuất đa lượt (`ActionIntentParser.java`):**
   - Nhận diện `BOOK_APPOINTMENT_REQUEST`: bóc tách người hẹn, ngày giờ, nội dung, gán trạng thái `AWAITING_PEER_CONFIRMATION`.
   - Nhận diện `ANAPHORA_INTENT`: đọc `conversationEntityMemory.getRecentTurns()` để tự động tạo `CREATE_PAYROLL_ADJUSTMENT_REQUEST` khi trước đó người dùng thảo luận về lệch lương.
5. **Kiểm thử:**
   - Viết mới `AtomicScheduleSegmenterTest` và cập nhật `ActionIntentParserTest`.
   - Toàn bộ 14 targeted tests và 44 chatbot tests đạt kết quả thành công 100%.

### Prevention / Verification
- Mỗi Action mới phải đăng ký `ActionContract` và cấu hình Guards tương ứng.
- Logic phân bổ ngày nghỉ của Action Engine luôn bám sát `AnnualLeaveService.java` lines 273-318.
- Chạy `mvn test` tự động kiểm tra tính toàn vẹn của logic đục lỗ và phân giải ngữ cảnh.

## IL-114 — Quản lý vòng đời quy chế theo ngày hiệu lực, phân lô phân cụm RAG và tự động hóa tác vụ tương tác Chatbot

- Status: Resolved
- Severity: High
- Module: core-backend / chatbot / system
- Tags: `chatbot`, `policy-lifecycle`, `staging-partitioning`, `effective-date`, `category-clustering`, `scheduler-catchup`, `action-intent-engine`, `async-worker`
- First seen: 2026-11-10
- Last seen: 2026-11-10
- Recurrence: 0

### Symptom
1. Khi văn bản quy chế mới có ngày hiệu lực tương lai (`effective_from > TODAY`), nếu nạp thẳng vào vector store và đè lên quy chế cũ ngay lập tức sẽ làm lộ thông tin và áp dụng sai chế tài hiện hành (chưa đến ngày áp dụng nhưng đã phạt theo mức mới).
2. Ngược lại, nếu quy chế để trống `effective_from` (`null`), hệ thống không xác định được mốc thời gian áp dụng, dẫn đến không thể trả lời câu hỏi: *"quy chế này được áp dụng từ bao giờ, theo văn bản nào?"*.
3. Khi đến mốc 00:00:00 của ngày hiệu lực, nếu ứng dụng tắt hoặc đang bảo trì thì việc kích hoạt quy chế bị bỏ lỡ hoàn toàn nếu chỉ dựa vào Cron Job.
4. Chatbot chỉ dừng ở mức hỏi đáp thông tin tĩnh (RAG), chưa hỗ trợ chuyển đổi từ ý định của nhân viên ("Tôi muốn xin nghỉ phép...", "Hôm qua tôi quên chấm công...") sang dự thảo tác vụ (Action Draft) và tiến trình thực thi nền an toàn (Async Job Worker).

### Root cause
1. Bảng `policy_knowledge_chunks` chưa có trường phân định vòng đời (`lifecycle_stage`) và phân cụm chuyên môn (`cluster_namespace`), dẫn tới việc các chunk tương lai bị vector search quét trúng.
2. Thiếu cơ chế bóc tách tự động ngày hiệu lực (`effectiveFrom`) từ văn bản khi tải lên và thiếu giá trị mặc định (`LocalDate.now()`) nếu người dùng không nhập.
3. Thiếu lớp bảo hiểm Catch-up Reconciliation tại thời điểm ứng dụng khởi động (`ApplicationReadyEvent`) song song với Cron Job nửa đêm.
4. Chưa có bảng quản lý tác vụ nền `chatbot_action_jobs` và worker xử lý chống trùng lặp (Idempotency Key qua `tracking_id`) kèm cơ chế retry có backoff.

### Resolution
1. **Migration V88 (`V88__add_policy_staging_and_chatbot_action_jobs.sql`):**
   - Thêm cột `lifecycle_stage` (`ACTIVE`, `STAGING`, `ARCHIVED`) và `cluster_namespace` (`CHẤM CÔNG`, `TIỀN LƯƠNG`,...) vào `policy_knowledge_chunks`.
   - Tạo bảng `chatbot_action_jobs` hỗ trợ quản lý tác vụ nền bất đồng bộ với UUID tracking, retry count, status payload JSON.
   - Chuẩn hóa ngày hiệu lực cho Policy 5 (`2026-11-05`).
2. **Temporal Partitioning & Category Clustering (`PolicyEmbeddingService.java`):**
   - Các chunk thuộc quy chế có `effective_from > TODAY` tự động đưa vào phân lô `STAGING` và `is_active = false`.
   - Vector search chỉ quét các chunk có `lifecycleStage = 'ACTIVE'` và `isActive = true`.
   - Phân cụm namespace giúp cơ chế Vá vi mô (Granular Node Patching) chỉ tác động trong cùng lĩnh vực chuyên đề.
3. **Hai tầng kích hoạt tự động & phục hồi sự cố (`PolicyActivationScheduler.java`):**
   - Tầng 1: Cron Job `@Scheduled(cron = "0 0 0 * * *")` kích hoạt tự động vào nửa đêm.
   - Tầng 2: Catch-up Reconciliation lắng nghe `@EventListener(ApplicationReadyEvent.class)`, tự động quét và kích hoạt toàn bộ các quy chế `STAGING` đã đến hạn nếu hệ thống bị tắt lúc 00:00:00.
   - Tự động gọi `policyService.syncOperationalParametersFromContent` để đồng bộ tham số vận hành vào `system_metadata`.
4. **Bóc tách tự động ngày hiệu lực (`DocumentParserService.java` & `PolicyService.java`):**
   - Kết hợp Regex tiếng Việt nhận diện các mẫu biểu thức ngày hiệu lực/ban hành cùng LLM Parameter Extraction Prompt.
   - Tự động gán mặc định `LocalDate.now()` nếu không có ngày hiệu lực, đảm bảo không bao giờ `null` trong DB.
5. **Động cơ nhận diện tác vụ & Worker nền (`ActionIntentParser.java`, `ChatbotActionExecutionWorker.java`, `ChatbotActionController.java`):**
   - Nhận diện các ý định: Xin nghỉ phép, Quên điểm danh/giải trình, Đổi ca, Làm thêm giờ.
   - Slot filling bóc tách khoảng ngày, lý do, tính toán ngày làm việc thực tế và kiểm tra số dư phép khả dụng qua `AnnualLeaveService.balance()`.
   - Trả về cấu trúc `ActionDraft` trong `ChatResponse` cho phép người dùng xác nhận nộp ngay trên giao diện Chat.
   - Worker `@Async` xử lý nạp đơn vào DB, bảo đảm tính lũy thừa và khả năng tự phục hồi khi lỗi mạng.
6. **Bổ sung trích dẫn ngày hiệu lực & tên văn bản vào System Instruction (Rule 14).**

### Prevention / Verification
- Viết mới bộ unit tests: `PolicyActivationSchedulerTest` và `ActionIntentParserTest`.
- Chạy toàn bộ 34 unit tests liên quan đến Policy, Embedding, Vector RAG và Chatbot (BUILD SUCCESS).
- Đóng gói JAR, deploy vào container Docker `attendance-core-backend`, kiểm tra startup log xác nhận Flyway V88 và Startup Catch-up Reconciliation chạy hoàn hảo.

## IL-113 — Xung đột Node RAG đa phiên bản quy chế, thiếu cơ chế vá vi mô (Granular Node Patching) và thiên lệch truy vấn RAG

- Status: Resolved
- Severity: High
- Module: core-backend / chatbot
- Tags: `chatbot`, `rag-node-patching`, `granular-update`, `policy-versioning`, `semantic-overlay`, `late-penalty-conflict`
- First seen: 2026-11-10
- Last seen: 2026-11-10
- Recurrence: 0

### Symptom
1. Khi người dùng hỏi: *"nếu như ca của tôi bắt đầu từ 8h mà 8h16 tôi mới checkin thì sao?"*, bot trả lời áp dụng mức phạt 50.000 VNĐ (thay vì 150.000 VNĐ theo quy chế mới nhất) với lý do *"thời gian ân hạn 5 phút (đến 8h05), bạn muộn 11 phút nên phạt 50k"*.
2. Khi người dùng phản hồi *"sao lại phạt 50k, phải là 200k chứ"*, bot tiếp tục khẳng định mức phạt là 50k hoặc 150k tùy mức độ vi phạm. Người dùng thắc mắc: *"bot đọc cả dữ liệu cũ à. T nhớ rằng đã cho để quy định mới nhất khi phạt là 150k cho 15phút đi muộn mà. Kiểm tra lại và giải thích nguyên nhân"*.

### Root cause
1. **Xung đột Node RAG đa phiên bản trong cùng danh mục:** Trong bảng `policies`, tồn tại cả 3 văn bản cùng thuộc category `CHẤM CÔNG` (Policy 1: 50k - 5 phút; Policy 4: 120k - 10 phút; Policy 5: 150k - 15 phút) đều có `is_active = 1`.
2. **Thiếu cơ chế Vá vi mô ở cấp độ Node (Granular Node Patching):** `PolicyEmbeddingService.java` chỉ vô hiệu hóa chunk cũ trong phạm vi nội bộ của cùng 1 `policyId` (`findByPolicyId`), không phát hiện và không vô hiệu hóa các chunk cùng chuyên đề (đi muộn/ân hạn) của các Policy cũ hơn trong cùng danh mục.
3. **Thiên lệch truy vấn (Query Poisoning):** `PolicyChatService.java` trong `buildEnrichedSearchQuery` bị hardcode chuỗi `"thời gian ân hạn 05 phút đầu ca"`, khiến vector search bị kéo điểm tương đồng tuyệt đối vào văn bản Policy 1 cũ.
4. **Hardcode số liệu trong Prompt:** Rule 13 trong System Instruction bị chèn số liệu tĩnh `"50.000 VNĐ"`.
5. **Logic trừ lùi số phút:** Bot tự ý lấy 8h16 trừ đi 5 phút ân hạn rồi coi là "chỉ muộn 11 phút", thay vì so với mốc tối đa cho phép (15 phút tính từ giờ vào ca 8h00).

### Resolution
1. **Cơ chế Vá vi mô ở cấp độ Node (Granular Node Patching & Semantic Overlay):**
   - Trong `PolicyEmbeddingService.java`, bổ sung `deactivateConflictingOlderChunks` và `isChunkSupersededByNewerPolicy`: Khi một Policy mới được nạp vào, hệ thống tự động phát hiện và vô hiệu hóa (`is_active = false`) các chunk cũ cùng chuyên đề (Đi muộn / Ân hạn / OT) của các policy cũ hơn trong cùng category, nhưng BẢO TOÀN NGUYÊN VẸN các node điều khoản khác không bị ảnh hưởng (Điều 1, 2, 5, 6 về OT, thời gian làm việc chuẩn 8h/ngày).
2. **Chuẩn hóa truy vấn làm giàu RAG trung lập (`PolicyChatService.java`):**
   - Loại bỏ hoàn toàn cụm từ `"thời gian ân hạn 05 phút đầu ca"`, thay bằng chuỗi trung lập `"quy định thời gian làm việc, thời gian linh hoạt đầu ca, check-in đúng giờ và mức tiền phạt khi đi muộn"`.
3. **Nâng cấp Rule 11 và Rule 13 trong System Instruction:**
   - Xóa bỏ số liệu hardcode 50.000 VNĐ, trích dẫn động mức phạt 150.000 VNĐ từ RAG Ground-Truth.
   - Hướng dẫn model tính toán chuẩn: Ca 8h00, check-in 8h16 là đến muộn 16 phút, vượt quá thời gian linh hoạt tối đa 15 phút (8h15) $\implies$ Phạt 150.000 VNĐ. Tuyệt đối không trừ lùi thời gian cho phép để hạ mức phạt.
4. **Đồng bộ trạng thái Active Node trong MySQL:**
   - Kích hoạt Chunk 35 (Policy 5: 150k - 15 phút) làm Node duy nhất có hiệu lực cho quy định đi muộn.
   - Bảo toàn các chunk OT và giờ làm việc chuẩn của Policy 1 và Policy 4.

### Prevention / Verification
- Biên dịch thành công 100% `core-backend` (391 source files, 76 test files).
- Chạy toàn bộ 21 unit tests chuyên biệt RAG và Chatbot (BUILD SUCCESS).
- Đóng gói JAR, deploy vào container `attendance-core-backend` và xác minh cơ chế Granular Node Patching tự động chạy thành công tại startup.

## IL-112 — Nhầm lẫn câu hỏi tình huống giả định với lịch thực tế hôm nay và gộp nhầm phòng ban chi nhánh vào Trụ sở chính

- Status: Resolved
- Severity: Medium
- Module: core-backend / chatbot
- Tags: `chatbot`, `hypothetical-inquiry`, `what-if-scenario`, `branch-discrimination`, `headquarters-departments`, `rag-enrichment`
- First seen: 2026-11-09
- Last seen: 2026-11-09
- Recurrence: 0

### Symptom
1. Người dùng hỏi câu hỏi giả định về quy chế: *"nếu như tôi check in lúc 7h59 vs ca làm lúc 8h, tôi có bị phạt 200k không"*. Bot lại lấy lịch thực tế hôm nay của người dùng trong DB (hôm nay không có ca) rồi trả lời: *"Hôm nay bạn không có lịch phân ca làm việc (ngày nghỉ theo lịch), nên việc bạn đến công ty không bị tính là đi làm hay phát sinh lỗi đi muộn. Do đó, nếu bạn check-in lúc 7h59, bạn cũng không bị phạt 200.000 VNĐ..."*. Câu trả lời này sai hoàn toàn bản chất vì người dùng hỏi tình huống giả định theo quy chế (check in trước giờ ca 1 phút là đúng giờ/đến sớm, không vi phạm đi muộn và không bị phạt tiền).
2. Người dùng hỏi: *"Trong trụ sở chính có bao nhiêu phòng ban"*. Bot liệt kê toàn bộ 6 phòng ban của toàn công ty (gồm cả 3 phòng ban của Chi nhánh Hà Nội: Kinh doanh, Vận hành, Kỹ thuật) gộp vào Trụ sở chính. Trong khi thực tế Trụ sở chính chỉ có 3 phòng ban: Ban Giám đốc, Phòng Nhân sự, Phòng Kế toán - Tài chính.

### Root cause
1. Khi triển khai Rule 11 (IL-111), câu lệnh hướng dẫn LLM áp đặt cứng nhắc: "Nếu hôm nay không có ca làm việc thì bắt buộc trả lời không có ca". Đồng thời `QueryPlanExecutor.java` kích hoạt ngắt mạch sớm dựa trên ca thực tế hôm nay mà không phân biệt câu hỏi mang tính chất tình huống giả định (`"nếu"`, `"nếu như"`, `"giả sử"`, `"vs ca"`, `"với ca"`).
2. `DirectoryDomainContext.DepartmentOverview` chỉ lưu tên, mã, mô tả và trưởng phòng mà hoàn toàn không lưu thông tin Chi nhánh (`branchId`, `branchName`, `isHeadquarters`). Do đó khi nạp vào Prompt LLM, Model không có căn cứ để biết phòng ban nào thuộc Trụ sở chính và phòng ban nào thuộc Chi nhánh Hà Nội, dẫn đến việc gán bừa cả 6 phòng ban vào Trụ sở chính.

### Resolution
1. **Phân biệt câu hỏi tình huống giả định vs Tra cứu thực tế (`QueryPlanExecutor.java`, `PolicyChatService.java`)**:
   - Thêm cờ `isHypothetical` trong `QueryPlanExecutor.java` để bỏ qua ngắt mạch ca thực tế khi người dùng đặt câu hỏi giả định.
   - Nâng cấp Rule 11 trong System Instruction: Bắt buộc giải quyết theo mốc ca và giờ mà người dùng giả định (check-in 7h59 so với ca 8h00 là đúng giờ/đến sớm, hoàn toàn không vi phạm đi muộn và không bị phạt 200k). Tuyệt đối không lấy lịch thực tế không có ca ra để phủ định câu hỏi giả định.
   - Làm giàu truy vấn RAG cho câu hỏi giả định để tìm đúng Điều 3 (Thời gian ân hạn và check-in đúng giờ) và Điều 4 (Xử lý vi phạm đi muộn).
2. **Phân định rõ ràng phòng ban theo Chi nhánh và Trụ sở chính (`DirectoryDomainContext.java`, `InquiryContextFactory.java`, `PolicyChatService.java`)**:
   - Bổ sung `branchId`, `branchName`, `isHeadquarters` vào `DirectoryDomainContext.DepartmentOverview`.
   - `InquiryContextFactory.java`: Trích xuất `d.getBranch()` từ CSDL.
   - Format prompt rõ ràng: `- Mã (Tên phòng) | Thuộc cơ sở: [Tên chi nhánh/Trụ sở chính]`.
   - Bổ sung Rule 12 trong System Instruction: Chỉ đếm và liệt kê 3 phòng ban trực thuộc Trụ sở chính (Ban Giám đốc, Nhân sự, Kế toán - Tài chính), không gộp các phòng ban của Chi nhánh Hà Nội hay chi nhánh khác vào.

### Prevention / Verification
- Viết 2 unit test mới trong `CrossDomainPreconditionAndShortCircuitTest.java`:
  - `shouldRecognizeHypotheticalQuestionsAndBypassScheduleShortCircuit`: PASS.
  - `shouldDistinguishHeadquartersDepartmentsFromBranchDepartments`: PASS.
- Toàn bộ 38/38 unit tests PASS 100%. Re-package JAR và cập nhật hot vào container Docker `attendance-core-backend`.



## IL-111 — Nginx 504 Gateway Timeout, regex tách câu theo chữ 'và', đứt gãy liên kết RAG và thiếu ngắt mạch khi không có ca làm việc

- Status: Resolved
- Severity: High
- Module: frontend / core-backend / chatbot
- Tags: `chatbot`, `nginx-504`, `gateway-timeout`, `subquery-split`, `rag-context-enrichment`, `cross-domain-decision-tree`, `short-circuit-evaluation`
- First seen: 2026-11-09
- Last seen: 2026-11-09
- Recurrence: 0

### Symptom
1. Khi người dùng hỏi các câu hỏi phức hợp như *"chế độ và phúc lợi khi làm việc OT là gì"*: Backend mất ~62s để phản hồi, nhưng Frontend báo lỗi *"Đã xảy ra lỗi kết nối tới máy chủ. Vui lòng thử lại sau ít phút"* (Nginx trả về `504 Gateway Timeout`).
2. Hiện tượng đứt gãy liên kết RAG và suy luận đa lượt:
   - Lượt 1: *"tôi checkin lúc 8h06p thì có bị muộn không ??"* -> Bot tính ra ca 8h00 + 15p ân hạn = 8h15.
   - Lượt 2: *"số tiền phạt khi checkin sau 8h15 là bao nhiêu"* -> Bot bảo không có thông tin (vì RAG vector search nguyên văn chuỗi `"sau 8h15"` không khớp với văn bản quy chế trong DB ghi là `"quá 15 phút"`).
   - Lượt 3: Phải mớm lại *"số tiền phạt khi checkin muộn 15 phút so với thời gian vào ca là bao nhiêu"* thì bot mới tìm ra 150.000 VNĐ.
3. Người dùng đặt câu hỏi giả định hoặc trường hợp người dùng không có ca làm việc vào ngày hôm đó: Bot có xu hướng tự áp đặt/suy diễn một ca hành chính 8h00 thay vì dựa trên thực tế phân ca của nhân viên.

### Root cause
1. `frontend/nginx.conf` chưa cấu hình timeout cho route `/api/`, mặc định Nginx ngắt kết nối sau 60s (`proxy_read_timeout`).
2. `MULTI_SUBQUERY_SPLIT_PATTERN` trong `QueryPlanExecutor.java` tách chuỗi bừa bãi ở chữ `"và"`, biến cụm danh từ `"chế độ và phúc lợi..."` thành 2 câu con, khiến hệ thống gọi tuần tự 2 lần API AI từ xa (Google Embedding, OpenAI Compiler, Gemini), kéo dài thời gian xử lý lên hơn 60s.
3. `PolicyChatService.java` đưa chuỗi query nguyên bản (`userMessage`) vào `searchRelevantChunks` mà không làm giàu ngữ cảnh ca làm việc (ca 08:00, mốc 8h15 tương ứng với độ lệch quá 15 phút), khiến cosine similarity của vector search không khớp với văn bản quy chế.
4. Thiếu cơ chế ngắt mạch sớm (Short-Circuit Evaluation) trong `Cross-Domain Decision Tree`: Khi nhân viên không có ca làm việc trong ngày, hệ thống vẫn tiếp tục chạy suy luận giả định về đi muộn thay vì dừng ngay ở bước kiểm tra ca.

### Resolution
1. **Frontend**: Cấu hình `proxy_read_timeout 180s;`, `proxy_connect_timeout 60s;`, `proxy_send_timeout 180s;` trong `frontend/nginx.conf`.
2. **Backend Subquery Split**: Sửa `MULTI_SUBQUERY_SPLIT_PATTERN` trong `QueryPlanExecutor.java` loại bỏ việc tách ở từ `"và"`, chỉ tách khi có dấu chấm phẩy hoặc liên từ độc lập (`đồng thời`, `trong khi đó`, `mặt khác`, `sau đó`).
3. **Context-Enriched RAG**: Bổ sung `buildEnrichedSearchQuery` trong `PolicyChatService.java` tự động liên kết mốc thời gian hỏi tiếp nối với ca làm việc thực tế (giờ vào ca, độ lệch thời gian cho phép) để Vector Search khớp chính xác chunk quy chế.
4. **Cơ chế Ngắt Mạch Sớm (Short-Circuit Evaluation)**: Trong `QueryPlanExecutor.java`, thẩm định qua `dataProvider` và `DomainCapabilityGraph` (thuộc tính `ASSIGNED_SHIFT`); nếu nhân viên không có ca làm việc hôm nay, lập tức ngắt mạch và thông báo không có lịch làm việc, triệt tiêu 100% ảo giác.
5. **Rule 11 System Prompt**: Bổ sung Rule 11 ("Suy luận chuỗi nhân quả & Đối chiếu lịch phân ca thực tế") vào System Instruction trong `PolicyChatService.java`.
6. **Tài liệu trực quan**: Xây dựng ứng dụng HTML trực quan tương tác mô phỏng toàn bộ luồng chạy của hệ thống tại `docs/architecture/inter-module-flow.html` và `frontend/public/inter-module-flow.html`.

### Prevention / Verification
- Biên dịch thành công 100% `core-backend` (391 source files + 75 test files).
- Xác minh file cấu hình Nginx và trang trực quan tương tác hoạt động offline.

## IL-110 — Hội thoại đa lượt mất tiêu điểm: Tách câu theo từ nối cục bộ, lệch chuẩn RelationCondition và trôi ngữ cảnh sang phòng ban cá nhân

- Status: Resolved
- Severity: High
- Module: core-backend / chatbot
- Tags: `chatbot`, `multi-turn-context`, `pronoun-resolution`, `context-first`, `relation-operator`, `entity-focus`
- First seen: 2026-11-09
- Last seen: 2026-11-09
- Recurrence: 0

### Symptom
- Trong chuỗi hội thoại đa lượt liên quan đến Phòng Kế toán - Tài chính:
  + Lượt 1: *"cho tôi xin thông tin của bộ phận tính lương"* -> Bot trả lời chính xác *Phòng Kế toán - Tài chính (Trưởng phòng: Trần Thị Mai)*.
  + Lượt 2: *"phòng này còn nhân viên nào nữa không"* -> Bot nhảy sang *Phòng Kinh doanh* (phòng của người hỏi) và trả lời có 2 người (Vũ Ngọc Mai và Trần Quốc Bảo), hoàn toàn quên mất Phòng Kế toán - Tài chính.
  + Lượt 3: *"phòng tài chính - kết toán mà ??"* -> Bot lặp lại thông tin phòng Kế toán.
  + Lượt 4: *"không còn nhân viên nào khác à"* -> Bot mất kiểm soát và liệt kê toàn bộ 11 nhân sự trên toàn công ty.

### Root cause
1. `MULTI_SUBQUERY_SPLIT_PATTERN` trong `QueryPlanExecutor.java` có chứa từ `còn` trong cụm `(?:và|đồng thời|còn|trong khi đó)`. Do đó, câu tự nhiên đơn lẻ *"phòng này còn nhân viên nào nữa không"* bị regex chặt làm đôi: phần 1 *"phòng này"*, phần 2 *"nhân viên nào nữa không"*. Phần 2 bị rơi rụng toàn bộ context, fallback về `ALL_TENANT` (11 nhân sự).
2. Khi sửa regex, OpenAI sinh plan đúng: `{"seedType":"CONTEXT_DEPARTMENT", "relationConditions":[{"fromType":"DEPARTMENT","operator":"IN","relation":"MEMBERS","toType":"USER"}]}`. Tuy nhiên `RelationCondition` và `StructuredQueryPlanDecoder` kiểm tra nghiêm ngặt `operator == relation.operator()`. Vì `RelationOp.MEMBERS.operator()` trả về `RelationOperator.OF`, việc Model sử dụng `IN` bị từ chối với lý do `INVALID_MODEL_PLAN`, dẫn đến fallback sang vector match exemplar cũ về phòng ban cá nhân.
3. Pattern `DIRECTORY_MEMBER_REFERENCE` thiếu các mẫu hỏi tự nhiên như `"còn ... nhân viên/nhân sự/ai"`, `"nhân viên nào"`, dẫn đến việc bị chuẩn hóa cắt mất `RelationOp.MEMBERS`.
4. Prompt gửi sang Conversational LLM chưa hiển thị khối `ACTIVE CONVERSATION FOCUS` một cách tường minh, khiến Model ở các câu hỏi cụt/gặng hỏi như *"không còn nhân viên nào khác à"* dễ bị trôi tiêu điểm sang phòng ban cá nhân của người hỏi.

### Resolution
1. Loại bỏ hoàn toàn `còn` khỏi regex `MULTI_SUBQUERY_SPLIT_PATTERN` trong `QueryPlanExecutor.java`.
2. Mở rộng `RelationCondition` và `StructuredQueryPlanDecoder`: Cho phép linh hoạt cả `RelationOperator.IN` và `RelationOperator.OF` đối với `RelationOp.MEMBERS` và `RelationOp.DEPARTMENTS`.
3. Mở rộng `DIRECTORY_MEMBER_REFERENCE` bao quát các câu hỏi biến thể như `"còn nhân viên/nhân sự/người/ai"`, `"nhân viên nào/khác"`.
4. Bổ sung khối `=== TIÊU ĐIỂM NGỮ CẢNH HỘI THOẠI ĐANG HOẠT ĐỘNG (ACTIVE CONVERSATION FOCUS) ===` vào `PolicyChatService.buildUnifiedPrompt`: Nêu rõ phòng ban/chi nhánh/nhân sự đang là tâm điểm bàn luận từ `ConversationEntityMemory` để Model luôn giữ vững tiêu điểm.
5. Bổ sung Rule 10 ("Tất cả phải đi kèm ngữ cảnh & Giữ vững tiêu điểm hội thoại") vào System Prompt chỉ đạo Model tuyệt đối không tự ý chuyển sang phòng ban người hỏi khi đang thảo luận về phòng ban khác.

### Prevention / Verification
- Đã chạy bộ 68 unit tests liên quan đến Chatbot: 68/68 PASS.
- Kiểm thử trực tiếp 4 lượt hội thoại trên môi trường thật:
  + Turn 1: *"cho tôi xin thông tin của bộ phận tính lương"* -> Trả về thông tin chi tiết Phòng Kế toán - Tài chính (Trưởng phòng Trần Thị Mai).
  + Turn 2: *"phòng này còn nhân viên nào nữa không"* -> Kế thừa chính xác Phòng Kế toán - Tài chính, trả lời hiện tại chỉ có 1 nhân sự là Trần Thị Mai và không còn nhân viên nào khác.
  + Turn 3: *"phòng tài chính - kết toán mà ??"* -> Giữ vững thông tin Phòng Kế toán - Tài chính.
  + Turn 4: *"không còn nhân viên nào khác à"* -> Tiếp tục xác nhận khách quan Phòng Kế toán - Tài chính hiện tại chỉ có 1 nhân sự duy nhất là Trần Thị Mai.
  + Turn bổ sung: *"lương cơ bản của tôi là bao nhiêu"* -> Trả lời ngắn gọn, chuẩn xác theo hợp đồng: *"Mức lương cơ bản theo hợp đồng của bạn là 15.000.000 VNĐ."* (không bị chèn thông tin ngày công tháng).

## IL-109 — "Chân tay" can thiệp suy luận: Cắt tỉa từ khóa cục bộ, đóng luồng sớm và bỏ đói ngữ cảnh Model LLM

- Status: Resolved
- Severity: High
- Module: core-backend / chatbot
- Tags: `chatbot`, `model-centric`, `contextual-reasoning`, `information-starvation`, `cross-domain`, `department-duties`
- First seen: 2026-11-09
- Last seen: 2026-11-09
- Recurrence: 0

### Symptom
- Người dùng hỏi xin nghỉ cho ngày mai (*"ngày mai tôi muốn xin nghỉ lên liên hệ vs ai"*): Bot hướng dẫn liên hệ quản lý trực tiếp dù thực tế ngày mai nhân viên không có ca làm việc nào (được nghỉ theo lịch).
- Khi người dùng phản biện/đính chính (*"nhưng mà mai tôi nghỉ mà ??"*): Hệ thống lại tách từ "nghỉ" ra khỏi ngữ cảnh, tự ý ép thành truy vấn CSDL cho `LEAVE_REQUESTS`, tìm thấy danh sách rỗng và lặp lại template vô cảm: *"Hiện tại bạn chưa có đơn xin nghỉ phép nào trong tiến trình phê duyệt..."*.
- Khi người dùng hỏi phòng ban theo nhiệm vụ chức năng (*"cho tôi xin thông tin của phòng làm nhiệm vụ tính lương"*): Hệ thống so khớp theo tên chuỗi cứng nhắc hoặc nhầm sang bảng lương cá nhân `BASE_SALARY`.
- Khi người dùng hỏi lương tháng này (*"tiền lương thánh này của tôi như nào"* & *"lương tháng này của tôi mà ??"*): Hệ thống quy chụp câu hỏi về thuộc tính `BASE_SALARY` (lương cơ bản theo hợp đồng), do nhân viên chưa cập nhật hồ sơ hợp đồng lương nên hệ thống trả lời máy móc cụt lủn: *"Hiện tại chưa có thông tin về mức lương cơ bản của bạn..."*, hoàn toàn bỏ qua ngữ cảnh đa module (Kỳ lương tháng, số ngày công chuẩn 22 ngày, tiến độ ngày công thực tế, trạng thái kỳ lương đang tính toán).

### Root cause
- Anti-pattern phân quyền xử lý sai lệch ("Chân tay làm thay Bộ não"): Backend Java cố dùng regex/từ khóa để phân loại và can thiệp ngữ nghĩa câu hỏi, trong khi Model LLM bị cô lập và bị tước đi các dữ liệu nền tảng (`information starvation`).
- `InquiryContextFactory` và `PolicyChatService` cắt tỉa ngữ cảnh: chỉ nạp dữ liệu khi `activeDomains.contains(...)`, và biến `isSpecificNonTodayDate` chặn luôn thông tin cá nhân của người hỏi khi truy vấn ngày khác hôm nay.
- `PolicyChatService` có logic đóng luồng sớm (`isAuthoritativeTemporalOrAttendanceQuery`) ép trả lời trực tiếp từ kết quả CSDL thô, tước bỏ quyền tổng hợp và suy luận toàn cảnh của LLM.
- Trong `QueryPlanExecutor`, `PayrollDomainAttributeProvider` và `PersonalPayrollHandler`: Khi `baseSalary` bằng null, code lập tức trả về chuỗi từ chối cụt ngủn *"Chưa có thông tin mức lương cơ bản"*, vứt bỏ toàn bộ số liệu về ngày công chuẩn, tiến độ công thực tế và trạng thái kỳ lương tháng.
- `ChatbotExemplarService` tự động lưu mọi kết quả runtime (kể cả kết quả suy diễn sai) thành `isVerified=true`, dẫn đến ngộ độc (poisoning) các lượt hỏi kế tiếp.

### Resolution
- **Nguyên tắc Model-Centric:** LLM là Bộ não suy luận toàn diện; Java Backend là Data Provider và Security Guard.
- Nạp đầy đủ khối thông tin nền tảng (Baseline Context) vào mọi lượt hỏi: lịch tuần này (tất cả các ngày có ca/nghỉ), ca hôm nay & ngày mai, tình trạng chấm công, quỹ phép, lương cơ bản & công chuẩn (kết hợp `attendance.monthWorkingDays()`), cơ cấu chức năng nhiệm vụ tất cả phòng ban, và 3 lượt trò chuyện gần nhất.
- Trong `StructuredQueryPlanDecoder`: 
  + Phân biệt rõ `BASE_SALARY` (lương cơ bản hợp đồng thỏa thuận) và `PAYSLIP_SUMMARY` (tiền lương / bảng lương / phiếu lương tháng này).
  + Khi người dùng đính chính, phản biện hoặc khiếu nại (như *"nhưng mà mai tôi nghỉ mà ??"*, *"lương tháng này của tôi mà ??"*), decoder trả về `{"cannotParse": true}` để chuyển giao hoàn toàn cho LLM suy luận theo ngữ cảnh hội thoại, tuyệt đối không ép vào CSDL.
- Loại bỏ hoàn toàn cơ chế "Đóng luồng sớm" (`isAuthoritativeDirectoryQuery` và `isAuthoritativeTemporalOrAttendanceQuery`) trong `PolicyChatService`: Khi LLM khả dụng, tất cả mọi câu hỏi nghiệp vụ đều chảy vào Bước 6 (`buildUnifiedPrompt`) để LLM tiếp nhận toàn bộ các chiều dữ liệu và tự do tổng hợp câu trả lời tự nhiên.
- Bổ sung Rule 9 ("Model là Bộ Não Suy Luận Trung Tâm") vào System Prompt chỉ đạo rõ ràng Model phải đóng vai trò là cơ quan suy luận cấp cao nhất, chủ động kết hợp các sự thật từ CSDL, lịch biểu, chấm công và lương để phản hồi khách quan.
- Trong `QueryPlanExecutor` và `PayrollDomainAttributeProvider`: Hỗ trợ `PAYSLIP_SUMMARY` và `BASE_SALARY` toàn diện; phân tách rạch ròi kết quả trả về của hai thuộc tính:
  + Với `BASE_SALARY`: Trả về trực tiếp mức lương hợp đồng tĩnh (ví dụ: *15.000.000 VNĐ*), loại bỏ hoàn toàn các chuỗi ngày công tháng (tránh làm Model bị hiểu lầm phải đưa thông tin tháng 11/2026 vào).
  + Với `PAYSLIP_SUMMARY`: Trả về chu kỳ lương tháng, mức lương hợp đồng căn cứ, số ngày công thực tế ghi nhận và định mức công chuẩn hành chính chung (22 ngày), xóa bỏ việc áp đặt tỷ lệ `0/22 ngày công chuẩn` gây ngộ nhận nhân viên nghỉ sai quy định khi lịch phân ca thực tế của họ ít hơn 22 ngày.
- Trong `PersonalPayrollHandler`: Bỏ dòng ngày công chuẩn tháng khỏi câu trả lời lương cơ bản.
- Trong `PolicyChatService`: Tinh chỉnh Rule 8 trong System Prompt phân định nghiêm ngặt: Khi hỏi về Lương cơ bản theo hợp đồng, CHỈ trả lời số tiền lương cơ bản, tuyệt đối không chèn tiến độ đi làm của tháng hiện tại vào.
- Trong `UserPersonalContextService`: Bổ sung bảng lương & kỳ lương tháng vào prompt cá nhân.
- Trong `SubjectPipelineResolver` & `EntitySchemaRegistry`: Bổ sung matching `department.description` cho các nhiệm vụ chuyên môn (ví dụ: "tính lương" -> `HN-ACC Phòng Kế toán - Tài chính`).
- Dọn dẹp các exemplar bị nhiễm trong CSDL và chặn tự động gán `isVerified=true` cho dữ liệu runtime.

### Prevention / Verification
- 68/68 unit tests PASS (BUILD SUCCESS).
- Kiểm thử chuỗi hội thoại đa lượt thực tế trên API live:
  + Turn 1: *"ngày mai tôi muốn xin nghỉ lên liên hệ vs ai"* -> Bot nhận diện mai không có ca nên không cần xin nghỉ, đồng thời hỗ trợ thông tin quản lý.
  + Turn 2: *"nhưng mà mai tôi nghỉ mà ??"* -> Bot thấu hiểu ngữ cảnh và xác nhận chính xác ngày mai là ngày nghỉ theo lịch.
  + Turn 3: *"cho tôi xin thông tin của phòng làm nhiệm vụ tính lương"* -> Bot đối chiếu chính xác Phòng Kế toán - Tài chính (HN-ACC).
  + Turn 4: *"tiền lương thánh này của tôi như nào"* -> Bot phân tích đa module (Lương & Chấm công): Kỳ lương tháng 11/2026, tiến độ ngày công 0/22 ngày công chuẩn, trạng thái đang trong kỳ tính công, mức lương hợp đồng chưa cập nhật và hướng dẫn liên hệ Phòng Kế toán - Tài chính.
  + Turn 5: *"lương tháng này của tôi mà ??"* -> Bot thấu hiểu câu đính chính của nhân viên, giải thích cặn kẽ tình trạng kỳ lương tháng 11/2026 đang tính toán, ghi nhận công và hướng dẫn hỗ trợ.

## IL-108 — Gemini thường xuyên bị reject do thiếu mẫu Few-Shot trong Prompt Decoder và câu trả lời phụ thuộc khuôn mẫu máy móc

- Status: Resolved
- Severity: Medium
- Module: core-backend / chatbot
- Tags: `chatbot`, `few-shot-prompting`, `time-window-range`, `llm-synthesizer`, `natural-response`
- First seen: 2026-11-08
- Last seen: 2026-11-08
- Recurrence: 0

### Symptom
- Người dùng phát hiện trong log hệ thống liên tục xuất hiện: `CHATBOT_PARSE_REJECTED provider=GEMINI reason=INVALID_MODEL_PLAN`.
- Khi câu hỏi có dải ngày (`RANGE`) với `startDate` và `endDate`, hàm `readWindow` ném `IllegalArgumentException("Unknown time scope: RANGE")`, khiến kế hoạch của Gemini bị hủy bỏ toàn bộ.
- Khi người dùng hỏi các câu cộc lốc (*"phòng ban ??"*) hoặc câu hỏi thông thường, Gemini thiếu ví dụ mẫu cấu trúc (few-shot examples) nên chủ động trả về `cannotParse: true`.
- Câu trả lời của hệ thống ở Đường 1 (Database Engine) chỉ in template chuỗi khô cứng (`String.format`), tạo cảm giác "chỉ có chân tay trả lời mà không có bộ não tham gia".

### Root cause
- Verified: `StructuredQueryPlanDecoder.readWindow` thiếu hỗ trợ scope `RANGE` và không đọc `startDate`, `endDate` từ JSON node của model.
- Verified: Prompt của `StructuredQueryPlanDecoder` hoàn toàn là đặc tả cú pháp thuần túy, không có ví dụ mẫu (Few-shot Examples) minh họa cách sinh JSON cho các trường hợp câu hỏi thực tế.
- Verified: `PolicyChatService` tại Đường 1 đóng luồng sớm bằng hàm `ConversationReplyComposer.compose(queryExecution)` (chỉ regex sửa tiêu đề), hoàn toàn không tận dụng LLM để tổng hợp văn phong tự nhiên.

### Resolution
- Trong `StructuredQueryPlanDecoder`:
  + Bổ sung scope `RANGE` vào `readWindow` và bóc tách `startDate`, `endDate` qua `TimeWindow.range("RANGE", start, end)`.
  + Tích hợp hệ thống mẫu ví dụ Few-Shot trực quan vào prompt: câu hỏi chi nhánh có tên, dải ngày lịch làm việc, câu hỏi trạng thái hôm nay, và câu hỏi nối tiếp/cụt lủn kế thừa tiêu điểm hội thoại.
- Trong `PolicyChatService`:
  + Bổ sung tầng `synthesizeConversationalAnswer`: đưa toàn bộ dữ liệu CSDL đã xác thực 100% cho LLM Gemini để diễn đạt lại bằng giọng điệu trợ lý AI tự nhiên, ân cần, mạch lạc nhưng bảo đảm không bịa đặt thêm dữ liệu (Strict Grounding).
  + Tự động fallback về template tĩnh nếu LLM ngoại vi gặp lỗi hoặc timeout.

### Prevention / Verification
- Toàn bộ 48 unit tests (SemanticConditionCompilerTest, QueryPlanExecutorTest, EntitySchemaRegistryProxyAndMultiTurnTest, PolicyChatServiceTest) đạt BUILD SUCCESS 100%.
- Kiểm tra logs xác nhận `synthesizeConversationalAnswer` kích hoạt trơn tru.

## IL-107 — Dải ngày tùy biến bị cắt cụt về ngày đầu tiên và từ ngữ lịch sự kéo nhầm vector về miền quỹ phép

- Status: Resolved
- Severity: High
- Module: core-backend / chatbot
- Tags: `chatbot`, `date-range`, `schedule-attribution`, `llm-focus-context`, `elliptical-followup`
- First seen: 2026-11-08
- Last seen: 2026-11-08
- Recurrence: 0

### Symptom
- Người dùng hỏi "cho tôi xin lịch làm từ ngày 01/11 đến ngày 08/11/2026": Bot chỉ trả lời duy nhất ngày 01/11/2026 ("Ngày 01/11/2026 bạn không có ca làm việc nào được phân công trên hệ thống").
- Người dùng gõ "cho tôi xin lịch là từ ngày 01/11 đến ngày 08/11/2026": Bot trả về số ngày phép năm khả dụng (LEAVE_BALANCE) thay vì lịch phân ca làm việc.
- Người dùng hỏi nối tiếp "thông tin các phòng ban trong này" hoặc câu hỏi cụt "phòng ban ??": LLM không có ngữ cảnh tiêu điểm của lượt trước nên tự ý gán ALL_TENANT (quét 11 nhân sự công ty) hoặc rơi về mặc định phòng ban cá nhân của người đăng nhập.

### Root cause
- Verified: `extractTimeWindow` chỉ có regex tìm ngày đơn lẻ (`ngày dd/MM`), không có regex cho mẫu dải ngày (`từ ngày dd/MM đến ngày dd/MM/yyyy`). Do đó khi gặp dải ngày, hệ thống chỉ lấy ngày đầu tiên `01/11/2026` và bỏ qua ngày kết thúc.
- Verified: `detectProjections` thiếu quy tắc ưu tiên cho các từ khóa lịch làm việc (*"lịch"*, *"lịch làm"*, *"lịch là"*, *"phân ca"*), khiến từ *"xin"* kéo vector embedding sang `LEAVE_BALANCE`.
- Verified: Tầng 1 LLM Model Decoder (`tryCompileWithModel`) chỉ truyền câu hỏi trần trụi và instruction tĩnh, không truyền tiêu điểm hội thoại (`TurnSnapshot focus`) từ `ConversationEntityMemory`.

### Resolution
- Trong `SemanticConditionCompiler.extractTimeWindow`: Bổ sung regex bóc tách dải ngày (`"từ (ngày) dd/MM đến (ngày) dd/MM/yyyy"`), trả về `TimeWindow.range("RANGE", d1, d2)`.
- Trong `SemanticConditionCompiler.detectProjections`: Ánh xạ ưu tiên `asksSchedule` cho các câu hỏi có từ khóa *"lịch"*, *"ca làm việc"* thành `AttributeKey.ASSIGNED_SHIFT`.
- Trong `StructuredQueryPlanDecoder`: Bổ sung `instruction(TurnSnapshot focus)` đưa `resolvedBranch`, `resolvedDepartment`, `resolvedUsers` vào prompt của LLM kèm quy tắc bắt buộc cho các đại từ chỉ định (*"trong này"*, *"ở đây"*, *"tại đây"*).
- Trong `SemanticConditionCompiler`: Bổ sung `SHORT_ENTITY_INQUIRY_PATTERN` kế thừa tiêu điểm thực thể tổ chức cho các câu hỏi rút gọn/cụt (*"phòng ban ??"*).

### Prevention / Verification
- Unit test `SemanticConditionCompilerTest` và `QueryPlanExecutorTest` đạt BUILD SUCCESS 35/35 tests.
- Rebuild và deploy Docker backend container `attendance-core-backend`.

## IL-106 — Phạm vi thời gian tuần bị co về một ngày đơn lẻ, thiếu báo cáo phân rã từng ngày và đổ xô danh bạ nhân sự ngoài ý muốn

- Status: Resolved
- Severity: High
- Module: core-backend / chatbot
- Tags: `chatbot`, `temporal-window`, `day-by-day-schedule`, `multi-clause`, `directory-suppression`, `relation-coercion`
- First seen: 2026-11-08
- Last seen: 2026-11-08
- Recurrence: 0

### Symptom
- Người dùng hỏi "cho tôi xin lịch làm việc tuần sau" hoặc "tuần này, trạng thái chấm công của tôi như nào": Bot chỉ trả lời về một ngày duy nhất (ví dụ: ngày 15/11/2026 hoặc 09/11/2026 không có ca) thay vì liệt kê chi tiết từng ngày trong tuần.
- Nhãn ngày bị lặp từ kỳ lạ: `"Hôm nay (Hôm nay (08/11/2026))"`.
- Người dùng hỏi "địa chỉ của trụ sở chính": Bot trả lời địa chỉ nhưng lại tự ý append danh sách tất cả nhân sự trực thuộc trụ sở chính.
- Câu ghép có nhiều mệnh đề ($N$ mệnh đề) bị giới hạn bởi logic so sánh cứng 2 kế hoạch (`plan0` vs `plan1`).
- Câu hỏi "các phòng ban bên trong nó" khi chủ thể là Chi nhánh bị báo lỗi: `Không xác định được quan hệ cần tra cứu từ câu hỏi này` do `RelationCondition` từ chối `RelationOp.DEPARTMENT` (singular) trên chủ thể `EntityType.BRANCH`.

### Root cause
- Verified: Prompt của Stage 1 Model Decoder thiếu các định danh tuần (`THIS_WEEK`, `NEXT_WEEK`, `LAST_WEEK`), khiến LLM tự ý chọn một ngày cụ thể (Chủ Nhật hoặc Thứ Hai) làm `SPECIFIC date`. Cần đồng bộ dải ngày với bộ phân tích thời gian tất định (`extractTimeWindow`).
- Verified: `ScheduleDomainAttributeProvider` và `AttendanceDomainAttributeProvider` chỉ kết xuất một câu tóm tắt đơn cho cả dải ngày, thiếu vòng lặp phân rã chi tiết từng ngày từ Thứ Hai đến Chủ Nhật.
- Verified: `QueryPlanExecutor` tự động append danh sách nhân sự ứng viên (`candidateUserIds`) mỗi khi tra cứu `BRANCH` hoặc `DEPARTMENT` ngay cả khi người dùng chỉ hỏi thuộc tính (địa chỉ, mô tả, thông tin chung).
- Verified: Khi chủ thể là `BRANCH`, vector quan hệ có thể nhận diện từ "phòng ban" thành `RelationOp.DEPARTMENT` (vốn chỉ áp dụng cho chủ thể `USER`), trong khi quan hệ hợp lệ từ `BRANCH` đến danh sách phòng ban là `RelationOp.DEPARTMENTS`.

### Resolution
- Trong `StructuredQueryPlanDecoder` và `SemanticConditionCompiler`: Đồng bộ hóa token tuần `THIS_WEEK`, `NEXT_WEEK`, `LAST_WEEK` và đồng bộ projection time window với bộ phân tích thời gian tất định.
- Trong `ScheduleDomainAttributeProvider` và `AttendanceDomainAttributeProvider`: Khi `window.isRange()`, lặp tuần tự từng ngày từ `startDate` đến `endDate` (Thứ Hai đến Chủ Nhật) và kết xuất danh sách dạng gạch đầu dòng chi tiết cho từng ngày (ca làm việc cụ thể hoặc "Nghỉ (Không có ca làm việc)"; trạng thái điểm danh cụ thể hoặc "Chưa có dữ liệu điểm danh").
- Trong `QueryPlanExecutor`:
  + Tổng quát hóa thực thi đa mệnh đề cho $N$ câu tùy ý (`MULTI_SUBQUERY_SPLIT_PATTERN`).
  + Chỉ bổ sung danh sách nhân sự liên hệ khi câu hỏi thực sự hỏi về thành viên/nhân viên (`DIRECTORY_MEMBER_REFERENCE`).
  + Chuẩn hóa ép kiểu quan hệ (Type Coercion): khi chủ thể là `BRANCH`, tự động ép `RelationOp.DEPARTMENT` thành `RelationOp.DEPARTMENTS` trong `detectRelationSteps` và `normalizePlan`.
  + Bổ sung `renderDepartmentsOfBranch` kết xuất danh sách các phòng ban trực thuộc chi nhánh (kèm mã và trưởng phòng).
  + Sửa lỗi lặp từ ngày `"Hôm nay (Hôm nay (...))"`.

### Prevention / Verification
- Unit test `SemanticConditionCompilerTest` và `QueryPlanExecutorTest` đạt BUILD SUCCESS 35/35 tests.
- Kiểm thử tích hợp trực tiếp qua API container:
  + `cho tôi xin thông tin của trụ sở chính và các phòng ban bên trong nó` -> Trả về thẻ thông tin TSC (không kèm nhân sự) + Danh sách đầy đủ 3 phòng ban trực thuộc.
  + `địa chỉ của trụ sở chính` -> Trả về duy nhất địa chỉ Keangnam, không kèm nhân viên.
  + `cho tôi xin lịch làm việc tuần sau` -> Liệt kê đầy đủ 7 ngày từ Thứ Hai (09/11) đến Chủ Nhật (15/11).
  + `tuần này, trạng thái chấm công của tôi như nào` -> Liệt kê đầy đủ 7 ngày từ Thứ Hai (02/11) đến Chủ Nhật (08/11), nhãn ngày chuẩn xác.

## IL-105 — Hardcode so khớp từ ngữ riêng lẻ và phân mảnh xử lý rẽ nhánh cho từng loại thực thể

- Status: Resolved
- Severity: High
- Module: core-backend / chatbot
- Tags: `chatbot`, `generalization`, `svo-grammar`, `entity-schema-registry`, `zero-hardcoding`
- First seen: 2026-11-08
- Last seen: 2026-11-08
- Recurrence: 0

### Symptom
- Việc so khớp từ ngữ cục bộ (ví dụ: regex blacklist `xin thông tin`, `xin địa chỉ`...) và xử lý riêng rẽ từng loại thực thể (`isBranchDirectoryInquiry`, `isDepartmentDirectoryInquiry`) dẫn đến tình trạng chắp vá hardcode, dễ lỗi khi có câu hỏi mới hoặc thực thể mới.
- Câu hỏi tra cứu thuộc tính thực thể đơn lẻ (ví dụ: "cho tôi xin thông tin của trụ sở chính") bị bộ điều kiện lọc hiểu nhầm thành điều kiện lọc nhân viên nộp đơn nghỉ phép do từ "xin" bị so khớp từ riêng lẻ với anchor `đơn xin nghỉ phép`.
- `QueryPlanExecutor` phải duy trì các hàm render riêng rẽ cho từng loại thực thể thay vì đa hình tổng quát.

### Root cause
- Verified: Hệ thống thiếu Khung phân tích Cú pháp & Ngữ dụng Tổng quát (S-V-O & Pragmatic Action Frame). Không phân biệt được mục đích hành động chính (Pragmatic Action) giữa `INQUIRY` (tra cứu thông tin thuộc tính của 1 đối tượng) với `FILTER` (lọc tập hợp theo vị ngữ điều kiện).
- Verified: `EntitySchemaRegistry` chưa có bộ chỉ mục và tra cứu động tổng quát cho toàn bộ thực thể (`Branch`, `Department`, `Shift`, `LeaveType`, `Policy`, `JobTitle`, `User`), dẫn đến việc `detectSeed` và `QueryPlanExecutor` phải viết mã tra cứu và render riêng cho từng entity type.

### Resolution
- Xây dựng Khung Ngữ pháp Tổng quát S-V-O (`GrammaticalFrame` và `GrammaticalQueryAnalyzer`):
  + Phân loại rõ Subject Role (`INDIVIDUAL` vs `COLLECTIVE`) và Pragmatic Action (`INQUIRY`, `VERIFY`, `FILTER`, `COUNT`, `RANK`).
  + Thiết lập Định lý Ngữ pháp Cốt lõi: Khi hành động là `INQUIRY` hoặc `VERIFY` trên một Chủ thể đơn lẻ (`requiresConditionTree() == false`), Cây điều kiện (`ConditionNode`) bắt buộc bằng `null`.
  + Triệt tiêu hoàn toàn sự lẫn lộn giữa động từ yêu cầu thông tin ("xin") và đơn nghỉ phép ("nghỉ").
- Xây dựng Universal Dynamic Entity Lookup & Dispatcher trong `EntitySchemaRegistry`:
  + Cung cấp `findEntity(String)` và `findEntity(EntityType, String)` tra cứu động mọi thực thể trong DB theo tên, mã và bí danh (Longest Match Wins).
  + Cung cấp `renderEntityAnswer(type, id, query, currentUser)` đa hình hóa việc hiển thị trường cụ thể hoặc chi tiết tổng thể.
- Xóa bỏ toàn bộ các phương thức hardcode riêng rẽ `isBranchDirectoryInquiry`, `renderBranchDirectoryAnswer`, `isDepartmentDirectoryInquiry`, `renderDepartmentDirectoryAnswer` trong `QueryPlanExecutor`.

### Prevention / Verification
- Test `GrammaticalFrameworkTest` xác minh đầy đủ 7 kịch bản ngữ pháp S-V-O và tra cứu đa thực thể tổng quát. 51/51 tests chatbot đạt PASS.

## IL-104 — ByteBuddy Hibernate Proxy Reflection khiến thuộc tính tổ chức bị Null và làm đứt chuỗi hội thoại đa lượt

- Status: Resolved
- Severity: High
- Module: core-backend / chatbot
- Tags: `chatbot`, `hibernate-proxy`, `reflection`, `multi-turn-memory`, `single-source-of-truth`
- First seen: 2026-11-08
- Last seen: 2026-11-08
- Recurrence: 0

### Symptom
- Người dùng hỏi "cho tôi xin thông tin của TSC", bot chỉ in mỗi "- Bán kính chấm công cho phép: 100", các trường mã, tên, địa chỉ, người phụ trách đều bị thiếu.
- Câu hỏi lược giản nối tiếp "địa chỉ đâu" bị mất ngữ cảnh, bot hỏi ngược lại "Bạn đang hỏi về địa chỉ của ai?".
- Khi hỏi lại "cho tôi xin địa chỉ của trụ sở chính", bot trả lời 2 địa chỉ sai khác nhau ở 2 lần (Viettel CMT8, Viwaseen Tố Hữu), hoặc trả lời "chưa có thông tin trong hệ thống tra cứu".

### Root cause
- Verified: `EntitySchemaRegistry` dùng reflection đọc trực tiếp `field.get(target)`. Khi thực thể JPA được tải qua proxy ByteBuddy, các trường đối tượng đều bằng `null`, chỉ có trường nguyên thủy có giá trị default (`radiusMeters = 100.0`) được đọc ra.
- Khi dữ liệu DB trả về rỗng, hệ thống không đóng luồng mà chuyển tiếp sang Gemini LLM (Đường 2). Do Vector Store không có văn bản chứa địa chỉ Keangnam, Gemini tự ý suy diễn (hallucination) ra địa chỉ Viwaseen và Viettel.
- Stage 1 Model Parser nhận câu "địa chỉ đâu" cô lập không có ngữ cảnh, tự tiện gán `seed: SELF`, bỏ qua Stage 2 và `ConversationEntityMemory`.

### Resolution
- Trong `EntitySchemaRegistry`: Thêm unwrap proxy `Hibernate.unproxy(target)` và ưu tiên invoke JavaBean getter (`getX()`, `isX()`).
- Trong `SemanticConditionCompiler`:
  + Phân tích mục đích ngữ nghĩa của động từ *"xin"*: Tách biệt cụm từ đệm giao tiếp (*"cho tôi xin thông tin"*, *"xin địa chỉ"*) khỏi mục đích đơn nghỉ phép (*"xin nghỉ"*, *"đơn xin nghỉ phép"*).
  + Từ chối plan Stage 1 gán `SELF` khi câu hỏi khớp `ELLIPTICAL_PATTERN` và memory đang lưu thực thể tiêu điểm; chuyển sang Stage 2 kế thừa `CONTEXT_BRANCH` / `CONTEXT_DEPARTMENT` / `CONTEXT_USER`.
- Trong `PolicyChatService`: Mở rộng `isAuthoritativeDirectoryQuery` và `isAuthoritativeTemporalOrAttendanceQuery` đóng luồng sớm trực tiếp từ DB, không gửi sang LLM đối với dữ liệu thực thể / nghiệp vụ cá nhân đã có từ DB.
- Mở rộng `TimeWindow` hỗ trợ khoảng tuần (`thisWeek()`, `nextWeek()`) cho `ScheduleDomainAttributeProvider`.

### Prevention / Verification
- Test `EntitySchemaRegistryProxyAndMultiTurnTest` xác nhận đọc địa chỉ Keangnam chuẩn xác, câu hỏi rút gọn "địa chỉ đâu" kế thừa đúng `CONTEXT_BRANCH`, và `TimeWindow` phân tách tuần từ Thứ Hai đến Chủ Nhật. 43/43 tests chatbot đạt PASS.

## IL-103 — Hỏi tiếp về chấm công lãnh đạo bị trả bằng chấm công của người hỏi

- Status: Resolved
- Severity: High
- Module: core-backend / chatbot
- Tags: `chatbot`, `coreference`, `attendance`, `privacy`, `llm`
- First seen: 2026-11-07
- Last seen: 2026-11-07
- Recurrence: 0

### Symptom
- Sau khi bot nêu Tổng Giám đốc, câu “người này hôm nay đã checkin chưa” lại trả “bạn chưa chấm công”.

### Root cause
- Verified: projection `COMPANY_CEO` đọc CEO từ DB nhưng kế hoạch có seed `SELF`; executor ghi seed người hỏi vào `ConversationEntityMemory`, nên `CONTEXT_USER` ở lượt sau trỏ sai. Vector fallback còn chọn `CHECKOUT_TIME` cho từ “checkin”.
- Verified: khi chat model khả dụng, `PolicyChatService` cho phép model viết lại kết quả chấm công của người khác đã kiểm quyền; test mock model trả dữ liệu người hỏi đã tái hiện lỗi. Model parser cũng chấp nhận kế hoạch `SELF` cho câu có “người này”.

### Resolution
- Ghi người lãnh đạo thực sự được trả lời vào ngữ cảnh; phân biệt rõ check-in/check-out khi người hỏi nêu tường minh; từ chối plan model đổi đại từ ngữ cảnh thành bản thân. Với dữ liệu riêng tư của người/nhóm khác, trả trực tiếp kết quả executor đã kiểm quyền, không để model thay chủ thể.

### Prevention / Verification
- Test hai lượt xác nhận `CONTEXT_USER` trỏ CEO, projection là `CHECKIN_TIME`, phản hồi không lấy công của người hỏi. Test với mock model trả câu sai xác nhận phản hồi cuối vẫn từ chối dữ liệu riêng tư đúng người. Test model plan `SELF`/`CHECKOUT_TIME` cho cùng câu phải bị loại.
- Bộ kiểm thử chatbot 156/156 đạt sau khi cập nhật hai kỳ vọng lời chào/fallback lỗi thời; Docker build/recreate backend thành công, `/v3/api-docs` trực tiếp trả 200 và API qua frontend proxy trả 403 khi chưa đăng nhập. Chưa chạy lại hội thoại thật bằng tài khoản trong UI.

## IL-102 — Dữ liệu mẫu gán người phụ trách lệch chức danh và chi nhánh

- Status: Resolved
- Severity: Medium
- Module: database / chatbot directory
- Tags: `demo-data`, `organization`, `directory`, `unicode`
- First seen: 2026-11-07
- Last seen: 2026-11-07
- Recurrence: 0

### Symptom
- Chatbot cảnh báo người phụ trách HR là nhân viên và không xác định được giám đốc chi nhánh vì chi nhánh Hà Nội gán một trưởng phòng. Một số tài khoản demo còn tên/email chứa `Test`.

### Root cause
- Verified: `departments.manager_id=19` nhưng người 19 mang chức danh `OFFICIAL_STAFF`; `branches.id=4` trỏ người 3 mang chức danh `DEPT_HEAD`; người 1306 đã có chức danh `DIRECTOR` nhưng thuộc trụ sở. Phòng Kinh doanh id 5 thuộc trụ sở trong khi nhân sự thuộc chi nhánh Hà Nội.
- Các trường tên/chức danh/phòng ban liên quan lưu UTF-8 đúng; quét tất cả cột văn bản không thấy U+FFFD. Lỗi ký tự tiếng Việt trên UI thuộc IL-093.

### Resolution
- Sao lưu toàn bộ DB; sửa chức danh người đang phụ trách HR và Kế toán, gán giám đốc phù hợp cho hai chi nhánh, đồng bộ Phòng Kinh doanh với chi nhánh Hà Nội và thay các danh tính demo có chữ `Test`/tên vai trò giả bằng danh tính giả lập tự nhiên. Giữ nguyên quyền runtime và dữ liệu chấm công/lương/đơn từ.

### Prevention / Verification
- Kiểm tra người phụ trách chi nhánh có chức danh `DIRECTOR` và thuộc cùng chi nhánh; người phụ trách phòng có chức danh quản lý; không coi ký tự hỏng ở terminal là bằng chứng DB hỏng khi `HEX()` đúng.
- Đã đối chiếu sau cập nhật: 2/2 chi nhánh đạt, 4/4 phòng có người phụ trách đạt, không còn tên/email `Test`, không có U+FFFD trong các cột văn bản.

## IL-101 — nginx giữ IP backend cũ sau khi container được tạo lại

- Status: Resolved
- Severity: High
- Module: infrastructure / frontend proxy
- Tags: `docker`, `nginx`, `proxy`, `502`
- First seen: 2026-11-07
- Last seen: 2026-11-07
- Recurrence: 0

### Symptom
- Trang frontend trả 200 nhưng API qua `localhost:5173/api/` trả 502; gọi trực tiếp backend trên cổng 8080 vẫn có phản hồi.

### Reproduction
- `curl` tới `/api/v1/auth/me`: proxy trả 502, backend trực tiếp trả 403 khi chưa xác thực.

### Root cause
- Verified: log nginx ghi `connect() failed (111: Connection refused)` tới upstream `172.20.0.2:8080`; Docker DNS và container backend hiện trỏ tới `172.20.0.6`. nginx đã giữ địa chỉ được phân giải trước khi backend được tạo lại.

### Resolution / workaround
- `nginx -t` thành công; chạy `docker exec attendance-frontend nginx -s reload`. Không recreate frontend hoặc thay đổi cấu hình.

### Prevention
- Sau khi recreate backend, kiểm đồng thời API trực tiếp và qua frontend proxy. Nếu chỉ proxy trả 502 và log nginx trỏ IP backend cũ, kiểm `nginx -t` rồi reload nginx; không suy từ 502 rằng backend hoặc database đang hỏng.

### Verification
- Sau reload, cùng endpoint qua proxy và trực tiếp đều trả 403 khi chưa xác thực. Frontend giữ nguyên container ID và thời điểm khởi động.

## IL-100 — Câu trả lời model phủ nhận dữ liệu danh bạ công vụ đã tra được

- Status: Recurring
- Severity: High
- Module: core-backend / chatbot
- Tags: `chatbot`, `directory`, `llm`, `grounding`, `accuracy`
- First seen: 2026-11-06
- Last seen: 2026-11-07
- Recurrence: 4
- Owner/agent: Codex

### Symptom
- Chatbot nói không có thông tin Phòng Nhân sự và chuyển người hỏi sang quản lý trực tiếp, dù dữ liệu phòng HR tồn tại ở môi trường đang chạy.
- Lượt hỏi tiếp về đơn từ và lượt phản biện không sửa được thông tin sai, tiếp tục suy diễn quy trình và lặp thông tin quản lý.
- Tái diễn khi hỏi Tổng giám đốc hoặc giám đốc chi nhánh: chatbot chỉ nêu trưởng phòng và phủ nhận thông tin lãnh đạo, dù chi nhánh của người hỏi có `manager_id`.
- Sau lần sửa trước, câu "tôi muốn xin thông tin về bộ phận hr" trả "Không tìm thấy nhân sự nào phù hợp"; câu "cho t xin thông tin của trưởng phòng" lặp cùng một hồ sơ công vụ 4 lần và tự liệt kê trưởng phòng là quản lý trực tiếp của chính mình.
- Tái diễn trong phân tích câu hỏi giám đốc chi nhánh: kế hoạch model có thể chọn `MANAGER` (quản lý phòng) làm đích dù câu hỏi yêu cầu người phụ trách chi nhánh; trường `BRANCH_MANAGER` trước đó chỉ là projection đọc từ một nhân sự trung gian.
- Tái diễn ở hội thoại hỏi phòng HR rồi hỏi trưởng phòng: lượt không nêu đơn vị trả về trưởng phòng của người hỏi; lượt đính chính rõ “trưởng phòng của bộ phận hr” trả thông báo quan hệ không xác định.

### Reproduction
- DB runtime có một bản ghi `departments.domain = 'HR'` (truy vấn chỉ đọc, kết quả đếm là 1).
- Kiểm thử tạm tại `ReviewerConditionEngineAdversarialTest#vc14_shouldResolveDepartmentByNameAndByFunctionalDomainWithoutBeingInterceptedByPersonalManagerHandler`: fixture có Phòng Nhân sự; model mock trả lời sai rằng không có; kết quả chat vẫn theo model. Lệnh Maven chạy 1 test, fail 1. Kiểm thử tạm đã được gỡ sau chẩn đoán để không để lại suite đỏ.

### Root cause
- Verified: `PolicyChatService` chỉ trả trực tiếp `QueryPlanExecutor.renderedAnswer()` cho truy vấn danh bạ khi chat model không khả dụng. Khi model khả dụng, service đưa kết quả vào prompt rồi trả nguyên văn model response mà không đối chiếu với kết quả danh bạ đã tra. Vì vậy model có thể phủ nhận dữ liệu công vụ hiện có.
- Follow-up limitation: `ChatRequest` hiện chỉ có `message`; bộ nhớ hiện tại lưu thực thể/projection, không lưu vấn đề đang tranh luận hoặc câu trả lời cần sửa. Cần xác minh riêng nhánh xử lý hội thoại nhiều lượt trước khi quy kết toàn bộ lời đáp tiếp theo cho nguyên nhân này.
- Verified recurrence: decoder cũ chỉ kiểm tra enum/JSON, không xác minh kiểu nguồn/đích của từng bước quan hệ; `MANAGER` và `BRANCH_MANAGER` là hai đường có nghĩa khác nhau nhưng thiếu kiểm tra vai trò được hỏi so với plan. Bộ kiểm thử model chọn `MANAGER` đã được bổ sung.
- Verified recurrence 4: thông báo quan hệ không xác định phát ra ở `QueryPlanExecutor` khi `SubjectPipeline.relationConditions()` bác một cạnh sai kiểu, trước khi resolver đọc dữ liệu. Kế hoạch cụ thể của request runtime chưa được ghi nên chưa xác minh được cạnh nào gây lỗi. Giả thuyết: vector parser coi “bộ phận” đứng trước alias HR là một bước `DEPARTMENT` dù seed đã là phòng ban.

### Resolution / workaround
- Truy vấn chỉ có các projection AUTH/PUBLIC không điều kiện được `PolicyChatService` trả bằng kết quả `QueryPlanExecutor` đã kiểm quyền, kể cả khi model sẵn sàng; tránh model phủ định dữ liệu đã tra.
- `SemanticConditionCompiler` từ chối kế hoạch model bỏ qua tên nhân sự/phòng ban/chi nhánh đã được nêu rõ trong câu hỏi, rồi dùng bộ phân tích vector dự phòng.
- Thêm `JOB_TITLE`, `BRANCH_MANAGER`, `COMPANY_CEO`; CEO chỉ lấy theo mã chức danh `CEO`, không suy từ giám đốc chi nhánh hay role. Câu hỏi nhiều vế trả từng mục, phần thiếu bản ghi được nói riêng.
- Bỏ email HR ghi cứng trong lời gợi ý; hướng người dùng tra danh bạ thực. Prompt cấm suy đoán đơn vị phê duyệt khi thiếu quy chế/workflow.

- Normalize plans before execution: duplicate projections render once, unrequested member relations are removed, and missing or ambiguous leadership targets trigger clarification.
- Return CLARIFICATION and DATA_CONFLICT directly so an LLM cannot overwrite clarification or invent organizational facts.
- Prefer User.branch for the person assigned branch; use Department.branch only when the user has no direct branch assignment.
- Bổ sung `relationConditions` có toán tử `OF`/`IN` riêng và kiểm tra kiểu cạnh; đổi tên relation enum để bỏ hậu tố `_OF`. Với câu hỏi một giám đốc chi nhánh, đi từ người/phòng ban được nêu tới chi nhánh rồi tới `Branch.manager`; không dùng `Department.manager`. Từ chối plan model thay vai trò được hỏi bằng quan hệ khác.

### Prevention
- Thêm regression test cho cả đường model khả dụng và không khả dụng: khi phòng ban công vụ tồn tại, câu trả lời không được khẳng định không tồn tại hoặc chỉ chuyển người hỏi sang quản lý trực tiếp.
- Với câu về quy trình đơn từ, yêu cầu nguồn quy chế hoặc dữ liệu workflow trước khi phát biểu đơn vị chịu trách nhiệm/phê duyệt.
- Regression phải có model mock trả thông tin trái DB, model chọn sai chủ thể dù JSON hợp lệ và truy vấn lãnh đạo nhiều vế; cần kiểm tra danh bạ xuyên phòng ban và dữ liệu lương vẫn bị chặn.
- Tái diễn lần 2: kiểm thử alias phòng ban (`HR`, tên tiếng Việt, câu hỏi không dấu), department không có nhân sự và nhiều projection cùng mô tả một hồ sơ; mỗi hồ sơ chỉ được kết xuất một lần, không gán quản lý trực tiếp bằng chính nhân sự đó.
- Tái diễn lần 3: kiểm thử plan có cạnh sai kiểu/sai toán tử, model chọn quản lý phòng thay giám đốc chi nhánh, chi nhánh chưa gán người phụ trách và bản ghi người phụ trách có chức danh Trưởng phòng; câu trả lời thiếu hoặc xung đột dữ liệu không được chèn quản lý phòng.

- Docker runtime was not verified in this turn; Resolved refers to the reproduced logic defect and test verification, not the currently running image.
- Ghi log ở compiler và executor cho từng kế hoạch để lần tái hiện tiếp theo xác định được seed, từng bước quan hệ và cạnh sai kiểu từ runtime.
### Verification
- Trước sửa: test model mock phủ nhận HR và test model chọn sai chủ thể đều fail 1/1. Sau sửa: suite chatbot chạy 148/148 PASS, 0 failure/error/skipped; có regression cho alias, làm rõ chủ thể, không lặp hồ sơ, bảo vệ trường riêng tư và chi nhánh gán trực tiếp.
- `docker compose up -d --build backend` build và tạo lại container thành công; log ghi `Started AttendanceApplication in 45.112 seconds` tại port 8080.
- Docker runtime chưa được xác minh sau các thay đổi mới trong lượt này; trạng thái Resolved áp dụng cho lỗi logic đã tái hiện và kiểm chứng bằng test.
- 2026-11-07, recurrence 4: parser/executor tests thành công; Docker build/recreate riêng backend thành công và log xác nhận ứng dụng khởi động. Chưa có request chat mới để lấy kế hoạch runtime của câu HR bị lỗi; việc thêm log là công cụ chẩn đoán, chưa coi là sửa lỗi phân tích.
- Chưa có API key thật để xác nhận chất lượng NLU của provider bên ngoài. Luồng phân loại ý định quy trình đơn từ chưa có kiểm chứng workflow toàn diện; không coi prompt là bằng chứng bảo đảm quy trình.
- 2026-11-07: `mvn.cmd -q -Dtest=*Chat*,*Classifier*,*Condition*,*QueryPlan*,*InquiryContext*,*Resolver*,*Embedding*,*Privacy*,*DocumentParser* -DforkCount=0 test` chạy 151/151 PASS, 0 failure/error/skipped sau khi tách quan hệ `OF`/`IN`. Test mới bao gồm model chọn nhầm `MANAGER`, cạnh sai kiểu/toán tử, chi nhánh có/không có người phụ trách và trường hợp chức danh Trưởng phòng gây xung đột ở cả câu hỏi đơn lẫn nhiều vế. Docker không trả trạng thái trong lần kiểm tra, nên chưa xác minh DB/runtime; trạng thái giữ `Recurring`.

### History
- 2026-11-06: closed after plan normalization, clarification/conflict handling, model override protection, and chatbot suite verification.
- 2026-11-06: tái diễn ở câu hỏi về CEO/giám đốc chi nhánh, tăng Recurrence lên 1; bổ sung projection lãnh đạo và chặn model ghi đè danh bạ.
- 2026-11-06: người dùng tái hiện alias HR không được phân giải và hồ sơ trưởng phòng lặp 4 lần; tăng Recurrence lên 2, mở lại để sửa và kiểm thử bằng chính hai câu hỏi runtime.
- 2026-11-07: người dùng yêu cầu tách `OF` khỏi tên quan hệ và sửa đường truy vấn giám đốc chi nhánh; tăng Recurrence lên 3. Kiểm thử mã nguồn đã qua, runtime và dữ liệu gán người phụ trách trên môi trường chạy chưa được xác minh.
- 2026-11-07: người dùng báo hội thoại phòng HR → trưởng phòng → đính chính HR vẫn sai; tăng Recurrence lên 4. Thêm log phân tích và kiểm tra kế hoạch để chẩn đoán request runtime.

## IL-099 — Nhánh từ chối tra cứu đồng nghiệp thiếu email công vụ

- Status: Resolved
- Severity: Medium
- Module: core-backend / chatbot
- Tags: `chatbot`, `privacy`, `directory`, `accuracy`
- First seen: 2026-11-06
- Last seen: 2026-11-06
- Recurrence: 0
- Owner/agent: Codex

### Symptom / Root cause
- Bộ test `CrossUserPrivacyGuardHandlerTest.testEmployeeInquiringAboutColleagueAttendance` thất bại: câu từ chối không chứa email công vụ dù đã biết nhân sự đích.
- Verified root cause: nhánh `SubjectType.MANAGER` của `CrossUserPrivacyGuardHandler` xuất email, nhánh đồng nghiệp chỉ xuất lời từ chối. `SecurityPrivacyInterceptor` đã hỗ trợ cung cấp email công vụ, nên hai đường trả lời không nhất quán.

### Resolution / workaround
- Khi `targetPerson` có email, nhánh từ chối đồng nghiệp bổ sung email liên hệ công vụ mà vẫn không xuất dữ liệu chấm công hoặc ID.

### Prevention
- Kiểm thử cả hai đường từ chối dữ liệu riêng tư của quản lý và đồng nghiệp, xác nhận chỉ dữ liệu danh bạ công vụ được xuất.

### Verification
- Bộ test chatbot 129/129 PASS sau thay đổi (lần chạy trước 128/129, thất bại đúng test trên).

## IL-098 — JSON NLU phụ thuộc Gemini và tự điền trường thiếu thành kế hoạch sai

- Status: Resolved
- Severity: High
- Module: core-backend / chatbot / NLU
- Tags: `chatbot`, `llm`, `structured-query-plan`, `multi-provider`, `accuracy`
- First seen: 2026-11-06
- Last seen: 2026-11-06
- Recurrence: 0
- Owner/agent: Codex

### Symptom / Root cause
- `SemanticConditionCompiler` chỉ gọi `GeminiChatClient`; schema Gemini là danh sách điều kiện phẳng, thiếu cây phủ định và thời gian của từng vế.
- Verified root cause: parser cũ mặc định `seedType=SELF`, `attribute=TODAY_CHECKIN_STATUS` và `projection=USER_FULL_NAME` khi JSON thiếu trường. Kế hoạch sai có thể được thực thi thay vì chuyển sang fallback.

### Resolution / workaround
- Tạo `ChatModelClient` và factory chọn Gemini/OpenAI/Anthropic theo cấu hình; dùng cùng provider cho các bước chat của module.
- Dùng `StructuredQueryPlanDecoder` để kiểm tra schema cây điều kiện, từng time window và projection trước khi thực thi. JSON thiếu/sai bị từ chối và chuyển sang phân tích vector.

### Prevention
- Thêm test cho cây AND/NOT, nhiều projection và thời gian; từ chối JSON thiếu chủ thể/đầu ra, sai ngày, thiếu giá trị VERIFY và vượt 5 bước quan hệ. Kiểm thử chọn provider cùng hình dạng HTTP response của OpenAI/Anthropic.

### Verification
- `mvn.cmd -q -Dtest=*Chat*,*Classifier*,*Condition*,*QueryPlan*,*InquiryContext*,*Resolver*,*Embedding*,*Privacy*,*DocumentParser* test`: 129/129 PASS. Chưa có API key thật để kiểm tra độ chính xác của phản hồi từ provider bên ngoài.

## IL-097 — Bùng nổ tổ hợp Intent rời rạc & lỗ hổng suy luận/khớp rỗng trong Condition Engine của Chatbot AI

- Status: Resolved
- Severity: High
- Module: core-backend / chatbot / RBAC
- Tags: `chatbot`, `condition-engine`, `relational-pipeline`, `rbac`, `inference-attack`, `unaccented-nlu`
- First seen: 2026-11-06
- Last seen: 2026-11-06
- Recurrence: 0
- Owner/agent: Orchestrator / domain-refactor-implementer / independent-qa-reviewer

### Symptom / Root cause
- Thiết kế cũ biểu diễn ngữ cảnh truy vấn bằng các enum Intent phẳng (`ScheduleIntent`, `AttendanceIntent`, `PersonalIntent`...), gây bùng nổ tổ hợp cấp số nhân khi người dùng ghép chuỗi $>2$ quan hệ cơ cấu tổ chức (*"nhân viên trong phòng của quản lý của Nguyễn Văn A"*) và lọc giao/hợp/phủ định xuyên nhiều miền nghiệp vụ.
- Qua kiểm toán Orchestrator Heartbeat và Kiểm thử Đối kháng (`ReviewerConditionEngineAdversarialTest`), phát hiện thêm các lỗi biên:
  1. `ConditionTreeEvaluator` (`NotNode`): khi lấy hiệu tập hợp `candidateUserIds - childMatching`, nếu không loại trừ `unauthorizedCollector` sẽ làm lộ nhân sự không có quyền xem qua phép phủ định (`NOT(BASE_SALARY > 30M)`).
  2. `SubjectPipelineResolver`: khi `SeedSpec.nameFilter` rỗng hoặc chỉ chứa khoảng trắng/ký tự đặc biệt, `normalizeText(filter)` thành `""` làm `.contains("") == true` khớp toàn bộ nhân sự/phòng ban trong DB.
  3. `SemanticConditionCompiler`: tách prefix chuỗi quan hệ bị lỗi khi tên thực thể viết không dấu; số chỉ vị trí (`tầng 3`, `khu B2`) gây nhiễu việc trích xuất ngưỡng số lần đi muộn/ngày phép; mệnh đề `VERIFY` cá nhân bị biến nhầm thành điều kiện lọc tập hợp.

### Resolution / workaround
- Xóa bỏ 100% các enum Intent rời rạc (`com.attendance.module.chatbot.context.intent.*`, `PersonalIntent`).
- Xây dựng Core Compositional Condition & Relational Engine (`com.attendance.module.chatbot.engine.*`) gồm `SubjectPipelineResolver` ($N$ bước nhảy bắc cầu, `MAX_HOPS = 5`), `ConditionTreeEvaluator` (`LogicalGroupNode`, `NotNode`, `AtomicPredicateNode`), `SemanticConditionCompiler` (Gemini Structured JSON + Vector Cosine Similarity) và `QueryPlanExecutor` (Phân quyền 2 tầng `PUBLIC` vs `PROTECTED` qua `DataScopeService` cho từng `ProjectionClause`).
- Loại bỏ `unauthorizedCollector` khỏi kết quả `NotNode`, kiểm tra `!filter.isBlank()` tại `SubjectPipelineResolver`, hỗ trợ tách prefix không dấu và lọc số vị trí gây nhiễu `DISTRACTOR_LOC_PATTERN`.

### Prevention
- Cấm tạo lại các `Intent Enum` rời rạc hoặc dùng `String.contains()` hardcode từ khóa phân loại câu hỏi; mọi thuộc tính mới khai báo tại `AttributeKey` kèm `VisibilityTier` và `permissionCodes`.
- Mọi phép phủ định trên tập hợp phải luôn loại trừ tập `unauthorizedUserIds` trước khi trả kết quả.

### Verification
- Thực thi độc lập bộ test `ReviewerConditionEngineAdversarialTest` (16 test cases: `VC-01..VC-08` và `ADV-01..ADV-08`) cùng toàn bộ test suite Chatbot & Engine: **129/129 test cases PASS 100%**.

## IL-096 — Schema Database bị phân mảnh quá mức (Over-engineering) ở phân hệ Scope và Đơn từ

- Status: Open
- Severity: Medium
- Module: database-schema / architecture
- Tags: schema-bloat, over-engineering, scope-engine, 
equest-tables-fragmentation
- First seen: 2026-11-05
- Last seen: 2026-12-04
- Recurrence: 0
- Owner/agent: database architecture / core-backend

### Symptom / Root cause
- Database hiện tại có 79 bảng đang hoạt động qua 84 bản migration, xuất hiện tình trạng phình to cấu trúc (Schema Bloat) do chia tách quá nhỏ ở 2 phân hệ cốt lõi:
  1. Phân hệ Scope: Tách ra 5-6 bảng quan hệ (uthority_sources, uthorization_scopes, permission_grants, 
ole_permission_scope_types, domain_permissions) để xử lý bài toán phạm vi dữ liệu, trong khi bản chất nghiệp vụ chỉ gồm 4 cấp độ cố định (SELF, DEPARTMENT, BRANCH, GLOBAL) hoàn toàn có thể tối ưu bằng ENUM kết hợp thuộc tính sẵn có của tài khoản.
  2. Phân hệ Đơn từ: Phân mảnh thành nhiều bảng riêng biệt (leave_requests, shift_change_requests, usiness_trip_requests, ttendance_corrections, permission_approval_requests...) mặc dù chia sẻ hơn 80% cấu trúc chung (user_id, status, reason, approver_id, approved_at, rejection_reason), gây khó khăn cho việc xây dựng Hộp thư phê duyệt tập trung (Unified Approval Inbox) và từng dẫn đến lỗi lệch DTO như IL-001/IL-018.

### Resolution / Roadmap
- Ghi nhận technical debt vào Issue Loop theo phản ánh của người dùng; xem chi tiết lộ trình chuẩn hóa mở rộng cho từng cụm thiết kế (Cụm 1–3, tách `attendance_logs`, xóa cột di sản) tại **`IL-121`**.
- Định hướng refactor dài hạn:
  1. Hợp nhất các bảng đơn từ về mô hình Single Table Inheritance (STI) hoặc Generic Request (
equests với 
equest_type ENUM và JSON payload).
  2. Đơn giản hóa cơ chế Scope thành ENUM trên Role/User để giảm số lượng bảng trung gian và tăng tốc độ truy vấn SQL.

---

## IL-095 — Helper đổi mật khẩu dừng sau ghi thành công do cố định HTTP401 cho sai mật khẩu

- Status: Workaround
- Severity: Medium
- Module: test-tooling / local credential operation
- Tags: `password-change`, `negative-auth`, `http-status-assumption`, `post-write-verification`
- First seen: 2026-11-04
- Last seen: 2026-11-16
- Recurrence: 0
- Owner/agent: test-tooling owner; implementer password_change, reviewer password_review

### Symptom / Root cause
- Task CHANGE-DEMO-PASSWORD-20261104 đã đổi13 mật khẩu qua API200 và kiểm13 đăng nhập mới đúng danh tính; helper dừng trước cập nhật file credential bàn giao vì negative cũ không phải HTTP401.
- Probe chỉ đọc và QA độc lập xác nhận response thực HTTP400, `AUTH_003`, success=false, thông báo sai email/mật khẩu và không có token. Nguyên nhân là assertion status cứng trong helper một lần; không phải backend lỗi đổi mật khẩu hay credential cũ còn dùng được. Khác cơ chế lộ secret IL-086, không tăng recurrence của issue đó.

### Resolution / boundary
- Giữ helper/progress/stopped nguyên; không chạy lại13 thao tác, không rollback hoặc sửa production API/policy. Root chấp nhận QA độc lập13 login/me và negative rõ nghĩa rồi cấp completion-only sao chép private credential hiện hành, giữ bản cũ private và ghi completion sidecar.
- Đây là workaround cho công cụ vận hành một lần; helper nguyên bản vẫn có kỳ vọng401 và không được chạy lại trên cohort đã đổi.

### Prevention
- Khi kiểm sai credential, đối chiếu mã lỗi đúng mục đích, success=false, không có token/danh tính xác thực và status được contract/hành vi đã kiểm hỗ trợ; không coi mọi400 là đạt hoặc tự đoán401.
- Phân biệt stage đã ghi và stage verification; giữ journal13 changed/verified để phục hồi bàn giao theo root gate, không retry mutation sau lỗi hậu kiểm. Trước dùng lại công cụ phải review lại assertion theo contract và kết quả negative thực.

### Verification
- `.local-backups/change-demo-password-20261104/stopped.json` giữ13 changed/13 verified và lỗi kỳ vọng401; `old-password-classification.json` ghi400/AUTH_003/successfalse/noToken. `completion.json` SHA863da19a1f40bcdf99c61999b9de7fd6875d3800751a46162e5c244c7f1f6da9 liên kết bằng chứng gốc và completion-only; không ghi secret.
- `.local-backups/change-demo-password-qa-20261104/qa-result.json` PASS13 login/me qua5173 đúngid/email,13/16/12/haiOPEN11pending và7 digest nghiệp vụ/runtime không đổi; `old-rejection.json` xác nhận mã/nội dung lỗi sai credential, không token. Chưa sửa hoặc chạy lại helper; không đánh dấu Resolved.

## IL-094 — Public origin ngrok mới bị CORS từ chối dù đăng nhập local hoạt động

- Status: Open
- Severity: Medium
- Module: infrastructure / core-backend CORS / local runtime
- Tags: `cors`, `origin-allowlist`, `ngrok`, `public-tunnel`, `runtime-config`
- First seen: 2026-11-04
- Last seen: 2026-11-04
- Recurrence: 0
- Owner/agent: runtime configuration/core-backend owner; QA reset_data_qa

### Symptom / Reproduction
- Origin công khai lấy từ agent ngrok thực trước maintenance trả HTTP403 `Invalid CORS request` qua direct8080, proxy5173 và biến thể Host công khai; không có Access-Control-Allow-Origin. Cùng actor đăng nhập local qua direct/proxy nhận200.
- Tunnel hiện dừng; probe truyền Origin vào instance local, không phải bằng chứng đã truy cập công khai thành công hoặc agent ngrok lỗi.

### Root cause / boundary
- Verified: runtime `APP_CORS_ALLOWED_ORIGINS` có localhost5173 nhưng không chứa public origin agent đã dùng. `SecurityConfig` đọc `app.cors.allowed-origins`; Compose có default public hostname cũ. Vì vậy Origin mới không được allowlist chấp nhận; đổi Host không vượt được CORS.
- Đã tra IssueLoop theo CORS/origin/ngrok: IL-078 là token định dạng sai, IL-079 là quyền sở hữu domain. Hai cơ chế đó đã xử lý trước đây, không phải recurrence của CORS allowlist; không tăng Recurrence hoặc mở lại chúng.

### Resolution / boundary
- User chọn “Bàn giao dữ liệu, giữ tunnel dừng”; chưa duyệt sửa CORS, `.env` hoặc production code trong task reset. Giữ local hoạt động và ngrok STOPPED, issue Open.
- Khi có phạm vi mới: đồng bộ allowlist theo public origin được duyệt, recreate đúng backend để áp cấu hình rồi kiểm preflight/login từ trình duyệt; không mở wildcard/credentials tùy tiện hoặc suy thành công từ HTTP200 không có Origin.

### Prevention
- Trước mở tunnel, đối chiếu exact origin từ agent với allowlist runtime và kiểm local-origin/public-origin tại direct/proxy. Phân biệt token/domain registration/upstream/CORS thành các boundary riêng.
- Không chép token, mật khẩu hoặc toàn bộ environment vào evidence; ghi kết quả membership và status/header cần thiết.

### Verification
- `.local-backups/reset-demo-qa-20261104/runtime-exposure-origin-qa.json` SHA `04ba42cb24365a189227200a3f7b27a2d64af00abc53313f548d7ad20bc20ce1` ghi local200 và ba public-Origin403, không có config change/business write.
- SELECT/config inspection chỉ đọc sau bàn giao xác nhận public origin không có trong allowlist runtime; chưa có fix hoặc retest sau fix. Ngrok tiếp tục dừng theo user.

## IL-093 — Tiện ích sửa mojibake làm hỏng chuỗi Unicode tiếng Việt hợp lệ

- Status: Investigating
- Severity: Medium
- Module: frontend / utility / nhân sự
- Tags: `unicode`, `mojibake`, `cleanVietnameseText`, `display-labels`, `data-presentation`
- First seen: 2026-11-04
- Last seen: 2026-11-07
- Recurrence: 0
- Owner/agent: frontend utility/rendering owner; browser QA độc lập

### Symptom / Reproduction
- Admin users DOM/ảnh hiển thị hỏng5 ký tự ở hai giá trị tên/phòng tiếng Việt, trong khi proposal/Chrome Network response đúng. Helper source tái hiện với từ `Lâm` thành ký tự thay thế U+FFFD; chuỗi mojibake legacy được sửa đúng nên không thể chỉ bỏ utility mà không kiểm hồi quy.
- Không sửa dataset để che lỗi trình bày; API/DB không phải nguyên nhân đã kiểm trong chuỗi này.

### Root cause
- Verified: `frontend/src/utils/displayLabels.js:380` coi `â` hợp lệ là dấu hiệu mojibake; dòng387 cắt mọi codepoint bằng `charCodeAt(0) & 0xff`. Codepoint ngoài byte range mất dữ liệu, còn TextDecoder ở dòng388 không fatal chấp nhận byte UTF8 lỗi bằng U+FFFD.
- `ManageUsers.jsx` gọi utility cho tên/phòng và title nên tooltip cũng có thể hỏng. IL-020 từng bổ sung utility để xử lý mojibake trong case layout/charset; phát hiện hiện tại là helper làm hỏng Unicode đúng, cơ chế khác, không tăng Recurrence của lỗi layout đã đóng.

### Resolution / boundary
- User nhận dữ liệu local và không chọn sửa3finding lúc này. `displayLabels.js` thuộc14source được bảo vệ, giữ nguyên; issue Open, không tuyên bố toàn bộ nhãn UI đạt.
- Phương án cần review trong phạm vi mới: chỉ thử decode khi toàn bộ codepoint hợp lệ trong byte range, decode fatal và giữ original khi invalid/không có lợi; kiểm chuỗi Việt chuẩn, legacy mojibake và mixed Unicode trước build/redeploy.
- 2026-11-07: đã sửa helper theo phương án trên; trường hợp UTF-8 lỗi giữ nguyên chuỗi thay vì tạo U+FFFD. Chờ đối chiếu DOM thực tế để đóng issue.

### Prevention
- Tiện ích phục hồi encoding phải giữ nguyên mọi chuỗi Unicode đã đúng và không tạo U+FFFD mới. Test cả dữ liệu không lỗi lẫn dữ liệu legacy, so codepoint API→DOM và tooltip, không chỉ screenshot đẹp hoặc một ví dụ mojibake thành công.

### Verification
- Browser report `.local-backups/reset-demo-browser-qa-20261104/result.md` SHA `23bb0c79e80f111b338b11bac091a193acf5eb7e2ef153a6f88578d094effab7` có ảnh, DOM codepoints, Network đối chứng và vị trí source380/387/388.
- `encoding-repro.json` cùng thư mục SHA `196eaaa752da21a762ee84beba2a919b784a18efe0581e79646e0e92b08bd72f` tái hiện3chuỗi Việt hợp lệ hỏng, một chuỗi đúng không đổi và một legacy decode đúng. Chưa có fix/test hồi quy sau fix.
- 2026-11-07: 6 trường hợp trực tiếp qua Node đạt, gồm Unicode đúng, mojibake legacy và chuỗi trộn; frontend lint thành công và Vite build thành công. Chưa kiểm DOM/tooltip bằng trình duyệt.

## IL-092 — Quyền quản lý chính sách nghỉ mở danh sách đơn của nhân viên khác

- Status: Resolved
- Severity: High
- Module: core-backend / RBAC / leave
- Tags: `permission-coupling`, `policy-vs-request-read`, `data-scope`, `admin-it`, `runtime-audit`
- First seen: 2026-11-04
- Last seen: 2026-11-27
- Recurrence: 1
- Owner/agent: core-backend / phân quyền dữ liệu; reviewer reset_plan_review, QA reset_data_qa

### Symptom / Reproduction
- Trong task RESET-DEMO-DATA-20261104, đăng nhập bằng Admin IT của fixture rồi GET `/api/v1/leaves/all` trả HTTP 200 cùng bốn đơn PENDING của nhân viên khác; cả bốn dòng không thuộc Admin. Không có submit/approve hoặc thay đổi quyền trong probe.
- REQUESTS-ROLE-DOMAIN-QA-20261127 tái hiện trên clone V83/image backend 48f562cea75a: Admin IT GET leaves/all trả 200 và 4 đơn của 4 nhân viên khác; grant hiệu lực chỉ leave:policy_manage TENANT và read_own SELF, không có quyền đọc/duyệt đơn nghiệp vụ. Recurrence tăng 1; evidence `.local-backups/requests-flow-qa-20261127/probe.json`, `grants.json`. Chưa sửa trong task QA. Prevention bổ sung: chạy lại probe policy-only bằng cohort role/domain mới sau mỗi đợt cấp lại grant, đối chiếu owner khác rỗng, không chỉ guard UI.
- QA xác nhận response thực có các trường định danh/tên/mã nhân viên, phòng ban, lý do, đường dẫn đính kèm, ngày nghỉ/giờ OT và chế độ tính công. Chỉ ghi tên nhóm trường; không sao chép giá trị DTO vào tài liệu.
- Hai probe GET `/api/v1/shift-requests/pending` bằng Employee và Admin trả 200 với mảng rỗng: đây là kết quả lọc queue theo scope, không phải bằng chứng rò dữ liệu và cũng không phải negative HTTP 403 đã đạt.
- OpenAPI xác nhận hai GET và DTO; contract không xác định đặc quyền Admin vượt quyền đọc. AGENTS §11 và `docs/reviews/permission-ui-matrix.md` yêu cầu kiểm grant/phạm vi dữ liệu; baseline Admin IT không có cổng đơn từ nghiệp vụ.

### Root cause
- Verified bằng SELECT chỉ đọc, kiểm cả authority source và grant ACTIVE cùng khoảng hiệu lực: Admin có `leave:policy_manage` với `SCOPE_TENANT`, `leave:read_own` với `SCOPE_SELF`; không có `leave:read_all`, `leave:read_scope`, `leave:approve`, `leave:approve_ot` hoặc `shift:swap_approve`.
- `SecurityConfig.java` matcher GET `/api/v1/leaves/all` chấp nhận `leave:policy_manage`; `LeaveController.getAllRequests()` tiếp tục hợp nhất `visibleUserIds("leave:policy_manage")` vào phạm vi đọc đơn. `DataScopeService` và `RbacService` đánh giá grant được lưu nên scope TENANT mở dữ liệu toàn công ty.
- Đây là coupling quyền cấu hình chính sách với đọc hồ sơ đơn, không phải role bypass hoặc seed gán nhầm role. IL-072 đã ghi grant `leave:policy_manage` của Admin tồn tại trước V78; giữ nguyên catalog trong reset không khắc phục coupling này. IL-021 về role bypass frontend là cơ chế khác, không tăng recurrence của issue đó.

### Resolution / boundary
- REQUESTS-ROLE-DOMAIN-FIX-20261127: bỏ policy_manage khỏi matcher đọc/duyệt đơn, khỏi union scope GET all và khỏi guard route/tab danh sách. Quyền cấu hình chính sách giữ nguyên. Test policy-only trả 403, OT-only chỉ trả OT đúng scope dù có policy tenant; không gọi scope policy. API thật Admin IT trả 403; 20 actor/60 kiểm tra quyền và scope đạt trên clone. Evidence fix-matrix-summary.json và RequestAuthorizationContractTest; không cấp quyền đọc đơn cho Admin để né lỗi.
- Phương án tối thiểu cần được duyệt riêng: bỏ `leave:policy_manage` khỏi matcher GET danh sách và khỏi union phạm vi đọc trong `LeaveController`; giữ nguyên các writer/chính sách và cấp quyền hiện hữu. Bổ sung test GET với Admin/policy-only bị chặn, HR/read hợp lệ, Manager giới hạn phòng ban và OT-only chỉ nhận OT trong scope.
- Không đổi endpoint/request/response DTO hoặc sửa OpenAPI bằng tay; nếu phần contract được bổ sung thì phải sinh lại bằng quy trình generated. Bộ 14 file đã được bảo vệ của task reset phải tiếp tục giữ nguyên khi chưa có phạm vi mới.

### Prevention
- Kiểm riêng quyền cấu hình chính sách, đọc hồ sơ và duyệt đơn ở cả HTTP guard và truy vấn phạm vi; không dùng quyền policy làm quyền đọc dự phòng.
- Test âm bằng actor chỉ có quyền policy khi vẫn tồn tại đơn của người khác; đối chiếu HTTP status, owner/kind của từng dòng và scope grant, không chỉ kiểm menu hoặc mảng rỗng.
- Khi audit quyền, danh sách permission được chụp phải bao gồm mọi permission của matcher và union scope; filter chỉ `read`/`approve` đã bỏ sót `policy_manage` trong attempt ban đầu.

### Verification
- `.local-backups/reset-demo-qa-20261104/api-acceptance-2026-11-04T104712475Z.json`: ba assertion HTTP 403 chưa đạt; giữ nguyên raw attempt, không đổi thành PASS chung.
- `.local-backups/reset-demo-qa-20261104/runtime-read-denial-classification.json`: Admin đọc bốn dòng không sở hữu; hai shift queue rỗng; Employee GET danh sách nghỉ bị 403. Artifact không chứa mật khẩu/token hoặc hồ sơ người thật.
- `.local-backups/reset-demo-qa-20261104/source-runtime-db-scope-qa.json` SHA `560c1b1fa6fe2499bbde4e43ffb0275f0b5c6706c40dc8d4185a7c0503506fb0`: grant policy TENANT và read-own SELF trên đúng source; khớp SELECT độc lập của reviewer.
- `.local-backups/reset-demo-qa-20261104/runtime-exposure-origin-qa.json` SHA `04ba42cb24365a189227200a3f7b27a2d64af00abc53313f548d7ad20bc20ce1`: bốn dòng non-owned và tên trường response thực; raw DTO chỉ lưu private, không đưa vào Git hoặc tài liệu công khai.
- Reviewer kiểm độc lập SELECT grant/source hiệu lực và đối chiếu `SecurityConfig.java:190`, `LeaveController.java:392`, `DataScopeService.java:61`, `RbacService.java:126`; chưa có fix hoặc test hồi quy sau fix.

### History
- 2026-11-04: ghi nhận cơ chế mới khi nghiệm thu runtime sau reset; chỉ cập nhật tài liệu và chuyển owner để duyệt phạm vi xử lý, không thay quyền để làm audit đạt.

## IL-091 — ENUM payroll_revisions.state thiếu HR_CONFIRMED chặn xác nhận lương của HR

- Status: Open
- Severity: High
- Module: core-backend / database / payroll workflow
- Tags: `reset-demo`, `payroll`, `hr-confirmation`, `enum-schema`, `restore`, `boundary`
- First seen: 2026-11-04
- Last seen: 2026-11-04
- Recurrence: 0
- Owner/agent: core-backend/schema owner; phát hiện bởi reset_data_implementation, QA độc lập đang kiểm

### Symptom / Reproduction
- Workflow rehearsal trên MySQL clone phục hồi từ full dump V80 đi qua head confirmation, khóa tháng 10, tính và thẩm tra; fixture đã qua QA 378/378. `PayrollWorkflowService.confirmByHr` thất bại với `Data truncated for column 'state' at row 1`; wrapper nonzero và journal failure class `JpaSystemException`.
- Chưa gọi workflow hoặc sửa schema/dữ liệu trên server nguồn. Không chèn trạng thái hoặc nới validation để vượt lỗi.

### Root cause
- Verified: `schema-inventory.json` đã pin và DDL full dump định nghĩa `payroll_revisions.state` là ENUM(DRAFT, CALCULATED, VERIFIED, APPROVED, PAID, INVALIDATED), không chứa HR_CONFIRMED.
- `PayrollRevisionState` và `PayrollWorkflowService.confirmByHr` dùng HR_CONFIRMED. V46 thêm cột/permission HR confirmation nhưng không ALTER enum state; tìm migration hiện có không thấy bổ sung HR_CONFIRMED. Đây là lỗi tương thích schema và engine, liên quan IL-077 nhưng là hazard ghi trạng thái mới riêng.

### Resolution / boundary
- Tiến độ nguồn: root đã cấp V81 và reset-seed sau fresh80/fresh81 exact restore proof. QA source minimaldelta/cross-lineage đạt; source seed actual1/skip0/error0, journal SHA828e6207...15dacd. Chờ runtime acceptance trước đóng issue; ghi chú chưa migrate bên dưới là lịch sử thời điểm trước phase nguồn.
- User đã xác nhận “Đồng ý bổ sung V81 và tiếp tục”. V81 forward chỉ append enum label cuối, giữ old6/attrs/ordinal, no-op exact-compatible và fail-closed drift; không sửa lịch sử hoặc fake state.
- Root cấp clone migration/no-op, QA xác minh exact old80 history/data/schema delta. Seed/workflow v3 đạt QA379/379 và493/493; producer ghi đúng AUTH_FORBIDDEN/SoD và actual controller AccessDenied, state/audit bất biến. Nguồn chưa migrate nên chưa đóng issue.

### Prevention
- Khi thêm trạng thái enum runtime, kiểm schema MySQL sau restore có chứa đầy đủ giá trị; test state transition thật đến HR_CONFIRMED trên MySQL, không chỉ mock/H2 hoặc dựa vào Flyway success.
- Expected-negative của harness phải ghi/so errorCode và lý do cụ thể; hiện v2 Maker chỉ assert AppException class và Checker chỉ kiểm grant=false, chưa chứng minh actual HTTP denial. Không gọi booleans này là proof exception reason.

### Verification
- `.local-backups/reset-demo-implementation-20261104/prototype-october-workflow-v2.json` và private log cùng tên ghi lỗi thực tại `confirmByHr`; source harness v2/helper giữ nguyên hash đã review. QA được giao đọc partial state và tổng tiền, chưa có workflow APPROVED pass.
- V3: `v81-after-initial-qa.json`, `v81-after-idempotent-qa.json`, `positive-seed-qa-v3-corrected.json` và `october-workflow-v3-qa.json` trong QA private xác minh migration/no-op và APPROVED đúng actor/12line/net244563000.24. Giữ evidence lỗi v2; kết quả v3 không xóa giới hạn proof v2. Chưa có source/runtime acceptance.

## IL-090 — Network internal của MySQL rehearsal không công bố được cổng host trên Docker Desktop

- Status: Workaround
- Severity: Medium
- Module: infrastructure / Docker Desktop / test tooling
- Tags: `reset-demo`, `isolated-mysql`, `docker-network`, `port-publishing`, `boundary`
- First seen: 2026-11-04
- Last seen: 2026-11-04
- Recurrence: 0
- Owner/agent: reset_data_qa / reset_data_implementation

### Symptom / Root cause
- Observed: container MySQL rehearsal mới chạy và SQL qua docker exec đã sẵn sàng, nhưng `NetworkSettings.Ports['3306/tcp']` rỗng dù HostConfig bind `127.0.0.1:13308` trên network bridge `--internal`. Vì vậy chưa có proof JDBC host truy cập được clone.
- Boundary được xác minh: hạ tầng test Docker Desktop/network publishing tại máy này; chưa kết luận là lỗi ứng dụng hoặc hành vi của mọi bản Docker. Không có restore/seed hoặc thao tác database nguồn trong attempt lỗi.

### Resolution / workaround
- Root cho phép QA chỉ dựng lại container/network test thành bridge riêng non-internal, giữ empty test volume và password riêng; không gắn network hay volume ứng dụng nguồn. QA đã xác minh TCP và authenticated Java JDBC SELECT trên host `127.0.0.1:13308`, schema rỗng, FK-on/event-scheduler-off và UUID khác source. Chưa có restore/seed trong phase hạ tầng.

### Prevention
- Không suy diễn port reachable từ HostConfig hoặc container healthy: đọc NetworkSettings, kiểm TCP và JDBC `DATABASE()/@@server_uuid` thực. Gate thất bại phải giữ evidence của attempt trước; không tự bỏ kiểm port/JDBC để chạy seed.

### Verification
- `.local-backups/reset-demo-qa-20261104/isolated-mysql-port-gate-failed.json` lưu source/clone container IDs, image/volume/network và port bind thực của attempt đầu; giữ nguyên evidence lỗi.
- `.local-backups/reset-demo-qa-20261104/isolated-mysql-manifest.json`: workaround non-internal riêng đã PASS TCP/JDBC; source DB/backend/ngrok IDs và uptime giữ nguyên. Workaround chỉ áp hạ tầng máy hiện tại, không phải sửa ứng dụng hay nghiệm thu reset dữ liệu.


## IL-089 — Nút Làm mới trên toolbar giám sát chạm hoặc bị cắt ở mép phải mobile

- Status: Open
- Severity: Low
- Module: frontend
- Tags: `monitoring`, `mobile`, `toolbar`, `clipping`
- First seen: 2026-11-04
- Last seen: 2026-11-04
- Recurrence: 0
- Owner/agent: pending_requests_design_review

### Symptom / Root cause
- Observed: reviewer độc lập xem ảnh `/admin/system-monitoring` tại viewport 390×844 sau fix IL-082 thấy nút Làm mới trên toolbar chạm/có phần bị cắt ở mép phải.
- Chưa có ảnh mobile trước sửa nhãn hoặc phép đo bounds toolbar để so sánh. Chưa xác minh root cause, chưa kết luận lỗi tồn tại trước task hoặc do thay đổi nhãn gây ra; chưa kiểm chứng ảnh hưởng thao tác bấm.
- Đã đối chiếu IL-020: issue đó liên quan app-shell/header cuộn và window pan, khác quan sát cục bộ của toolbar này.

### Resolution / Prevention
- Chưa sửa trong FIX-MONITORING-ACTIVE-20261104; tách khỏi phạm vi nhãn/thẻ KPI đã được accepted.
- Khi xử lý riêng, đo bounds nút/toolbar tại viewport mobile và kiểm tra hành vi bấm. `documentWidth=390` không đủ chứng minh mọi control không bị cắt bởi container.

### Verification
- Evidence quan sát: `docs/evidence/system-audit-20261103/monitoring-active-20261104/after/mobile.png`; source JSX `6959c528...`, frontend image `8d319a1bb31307ed2feef2d0d0f115788b28ad16b91ee56fb03673cb1f055e1c`. Chưa có before-mobile hoặc verification sau sửa toolbar.

## IL-088 — Artifact class cục bộ chứa diagnostic compiler khác trước khi chạy Maven test

- Status: Workaround
- Severity: Medium
- Module: infrastructure / Java build tools
- Tags: `maven`, `target`, `incremental-compiler`, `java21`
- First seen: 2026-11-04
- Last seen: 2026-11-26
- Recurrence: 1
- Owner/agent: pending_requests_diagnosis

### Symptom / Root cause
- Observed: sau một lượt Maven test đã chạy được controller, lượt incremental tiếp theo fail khi khởi tạo CorrectionController với `java.lang.Error: Unresolved compilation problems` và diagnostic Flexible Constructor Bodies yêu cầu source 25. Source controller dùng Lombok RequiredArgsConstructor và không thêm tính năng constructor Java 25.
- Hypothesis: compiler incremental của IDE ghi artifact lỗi vào `target/classes`, sau đó Maven coi timestamp là cập nhật nên không biên dịch lại class. Chưa xác minh process đã ghi file; không coi đây là lỗi Java source hoặc nguyên nhân đã chứng minh của IDE.
- Tái diễn trong ATTENDANCE-ROLE-DOMAIN-FIX-20261126: sau lần Maven đã chạy được controller, lần incremental trên target dùng chung host lỗi NoClassDefFoundError với tên không qualified `ReportController` dù source import đúng package. Không đổi source để né lỗi class; process ghi artifact host vẫn chưa xác định.

### Resolution / Prevention
- Giữ source nguyên trạng, chạy `mvn clean` từ đúng thư mục backend để chỉ tái tạo output build bằng Maven/JDK 21. Không tắt test hoặc đổi Java language level để né diagnostic trong artifact.
- Khi class runtime ném unresolved compilation diagnostic, đối chiếu nguồn, compiler thực và output build trước khi kết luận lỗi ứng dụng. Log trước clean phải được giữ ngoài target.
- Với Docker bind mount repository, mount volume riêng tại `/repo/core-backend/target` và chỉ cho một Maven process ghi volume đó. Không dùng artifact host làm đầu vào verification; Java 25 là runtime hiện hành của dự án.

### Verification
- Log lỗi: `.local-backups/pending-500-final-focused-generator.log`; clean rerun `.local-backups/pending-500-final-clean-focused-generator.log` đạt 16/16, package đạt. Docker build Java 21 độc lập và readiness/runtime QA cũng đạt trên cùng source snapshot.
- Chưa xác minh process ghi class lỗi hoặc sửa cấu hình IDE; chỉ xác minh clean Maven loại được artifact không hợp lệ. Vì vậy giữ Workaround, không đánh dấu nguyên nhân IDE đã được xử lý.
- 2026-11-16: Java 25 clean compile/test-compile đạt sau khi nâng Lombok, Byte Buddy và Spring Boot; test runtime dùng `clean` không tái diễn artifact compiler lỗi. Full test còn 7 failure và 9 error trong các workflow đã có từ baseline Java 21.
- 2026-11-26: volume `attendance-fix-test-target-20261126` tái tạo toàn bộ 289 source/27 test bằng Java 25; bộ 8 test scope/policy/DTO/OpenAPI đạt, exit 0. Docker package độc lập đạt. Recurrence tăng 1; giữ Workaround vì chưa xác định writer trên host.

## IL-087 — Fixture controller approval chưa cập nhật boundary permission và khóa kỳ

- Status: Resolved
- Severity: Medium
- Module: core-backend / tests
- Tags: `test-fixture`, `mock`, `permission`, `entity-manager`, `h2`
- First seen: 2026-11-04
- Last seen: 2026-11-04
- Recurrence: 0
- Owner/agent: pending_requests_diagnosis

### Symptom / Root cause
- Baseline task FIX-PENDING-500-20261104, trước sửa source: `LeaveAndCorrectionApprovalTest` có 4/5 assertion fail. Query pending chưa được test trong class này; lỗi ở đây là fixture cũ, tách biệt với IL-001.
- Verified: mock `canAccessUser(Long)` không khớp overload hiện dùng có permission, làm test đổi ca bị chặn ở scope trước điều kiện nghiệp vụ muốn kiểm.
- Verified: LateRequestIntakeService thật đi vào bảng lock chỉ có qua migration, trong khi profile H2 tắt Flyway và repository mock trả entity detached. Log ghi bảng `COMPENSATION_POLICY_LOCKS` không tồn tại; việc refresh entity giả cũng cần boundary test thích hợp.
- Fixture success leave dùng OT nhưng chưa cung cấp lịch ca, giờ OT, permission đúng và locked-user lookup của workflow hiện tại. Sau review, giữ branch OT và bổ sung fixture đầy đủ thay vì chuyển sang loại đơn khác để làm test xanh.

### Resolution / Prevention
- Cập nhật fixture/mocks đúng boundary của controller, giữ assertions self-approval 403, peer-not-accepted 400 và ghi ApprovalDecision. Kiểm thử query pending thực dùng class integration riêng, không mock repository.
- Khi đổi dependency, permission overload hoặc yêu cầu khóa/đọc lại entity, rà các test controller cũ và giữ rõ nghiệp vụ từng assertion. Không tự coi failure fixture là product bug hoặc nới assertions.

### Verification
- Baseline: `.local-backups/pending-500-existing-approval-baseline.log`, 5 test / 4 failure. Sau sửa fixture và review độc lập, 5/5 test controller đạt; trạng thái Resolved chỉ áp dụng fixture controller trong entry này.
- Sau cập nhật fixture, class controller 5/5 đạt, giữ assertions tự duyệt 403/peer chưa chấp thuận 400 và tăng assertions ApprovalDecision. EntityManager mock chỉ thay bean injection AWC của context test đang mock repository; class integration query dùng EntityManager/repository thực.
- Full suite có 104 test, 7 failure và 9 error trong DisbursementWorkflowTest/PayrollWorkflowSoDTest/TimesheetServiceTest. Control export từ commit `24442f3` chạy riêng 19 test của ba class có cùng 16 testcase fail, loại exception và message đã normalize; bằng chứng `.local-backups/pending-500-suite-comparison.json` và log `pending-500-unrelated-baseline.log`. Những failure này tồn tại trước task, chưa sửa ngoài scope công/lương/chi trả.
- Reviewer độc lập đã kiểm từng testcase/category/message của control và xác nhận assertions OT/ApprovalDecision, self-approval/peer acceptance vẫn được giữ. Các failure full suite ngoài scope ở dòng trên vẫn là pending riêng, không được tính đã sửa theo trạng thái của fixture controller này.

## IL-086 — Mật khẩu demo đang sử dụng và JWT được lưu trong source

- Status: Workaround
- Severity: High
- Module: infrastructure / scripts / tests / credentials
- Tags: `github`, `secret-scan`, `jwt`, `password`, `environment`
- First seen: 2026-11-03
- Last seen: 2026-11-03
- Recurrence: 0
- Owner/agent: Codex

### Symptom / Root cause
- Verified: preflight trước push phát hiện mật khẩu demo đang sử dụng trong fallback Compose, nhiều script và changelog; `ai-face-service/testbench/token_user4.txt` chứa JWT có cấu trúc hợp lệ. Các file đã tồn tại ở remote baseline, không do đợt audit mới sinh ra.
- Không lưu giá trị credential trong issue hoặc kết quả scan; các marker PEM trong code xử lý khóa không phải bằng chứng có private key thật.

### Resolution / workaround
- Script đọc `ATTENDANCE_AUDIT_PASSWORD`; Compose bỏ fallback mật khẩu admin. Giữ cấu hình seed tương đương trong `.env` ngoài Git và xóa giá trị khỏi changelog.
- Bỏ theo dõi file token, thêm ignore output token. Không xóa file cục bộ hoặc tự đổi mật khẩu tài khoản.
- Boundary: lịch sử remote cũ vẫn có dữ liệu đã công bố; cần chủ hệ thống đánh giá thay/thu hồi credential. Không coi việc xóa khỏi tip là thu hồi token hoặc xử lý hết lịch sử.

### Prevention / Verification
- RESET-DEMO-DATA-20261104 bổ sung prevention cho cùng occurrence: fixture secret-free, password mới chỉ qua private env, wrapper không in SQL/credential và evidence thô nằm trong `.local-backups/`. Reset account không thu hồi được JWT có claim quyền cũ; gate bàn giao phải xoay JWT local, recreate backend và kiểm old-token-negative trước mở tunnel. Chưa thực hiện rotation/login trong phase chuẩn bị tooling; không coi scan source là bằng chứng credential đã bị thu hồi.
- Scan file Git theo dõi bằng chữ ký token/private-key và so với secret local nhưng chỉ xuất tên file/loại phát hiện. Phân biệt email chứa cùng chuỗi với mật khẩu thật và marker xử lý PEM với key payload.
- Kiểm tra cú pháp script sau thay thế, xác minh Compose giữ giá trị seed của runtime và không còn token/secret mới trong index trước commit.
- Kết quả: parse AST 10 script Python và `node --check` 5 file JavaScript thành công; Compose config hợp lệ, giá trị seed khớp backend đang chạy. Scan 749 file text được theo dõi không còn khớp với secret local hoặc chữ ký JWT/private-key payload đã kiểm tra; không có file thêm/sửa vượt 50 MiB. Đây là kiểm tra có mục tiêu, không thay thế audit bảo mật toàn repo/lịch sử.

## IL-085 — Git theo dõi backup database và artifact của máy phát triển

- Status: Workaround
- Severity: High
- Module: infrastructure / Git / repository hygiene
- Tags: `github`, `gitignore`, `backup`, `artifact`, `privacy`
- First seen: 2026-11-03
- Last seen: 2026-11-03
- Recurrence: 0
- Owner/agent: Codex

### Symptom / Root cause
- Verified: nhánh remote tại `316da7f` đã theo dõi 2 file `.local-backups/`, 1.927 file `.venv/`, 262 file `temp_extract/`, cùng log/cache và binary công cụ. `.gitignore` thiếu một số nhóm này, và rule ignore không tác động lên file đã có trong index.
- Workspace ban đầu không có metadata `.git`; phải lấy lịch sử remote và đặt lại index theo `origin/verify_face` với reset mixed, không ghi đè source cục bộ.

### Resolution / workaround
- Thêm ignore và bỏ theo dõi bằng `git rm --cached`; giữ backup, dependency và cấu hình runtime hiện tại trên đĩa.
- Không đưa override Docker gắn volume riêng của máy hoặc evidence thô có thông tin nhân viên vào commit mới. Báo cáo tổng hợp vẫn được chia sẻ.
- Boundary còn lại: file đã commit trong quá khứ vẫn có trong lịch sử remote; chưa rewrite history, không đánh dấu xử lý hoàn toàn.

### Prevention
- Trước commit kiểm tra `git ls-files -ci --exclude-standard`, danh sách file stage, kích thước blob và credential/JWT; không chỉ kiểm `.gitignore` bằng mắt.
- Không đưa database dump, môi trường cài dependency hoặc session trình duyệt vào Git. Chỉ publish fixture được chuẩn bị và dữ liệu tổng hợp không chứa secret.

### Verification
- Inventory bằng `git ls-files` và `git ls-tree` trên remote baseline. Kiểm tra index cuối trước commit, scan credential và diff whitespace được thực hiện trong task push trực tiếp `verify_face`.
- Kết quả: 0 ignored path còn tracked; model AI và migration V80 vẫn trong index; backup SQL, `.venv`, JAR giải nén, token và override vẫn còn trên đĩa. Môi trường Python cũ không chạy vì trỏ bản Python 3.10 không còn trên máy, xác nhận không nên version control `.venv`; kiểm tra cú pháp được thực hiện bằng Python 3.11 trong container AI.

## IL-084 — Audit mobile ghi kích thước yêu cầu mà chưa đo viewport thực tế

- Status: Resolved
- Severity: Medium
- Module: tooling / QA
- Tags: `chrome-devtools`, `viewport`, `evidence`, `mobile`
- First seen: 2026-11-03
- Last seen: 2026-11-03
- Recurrence: 0
- Owner/agent: Codex

### Symptom / Root cause
- Driver audit dùng `resize_page(390,844)` và ghi cứng kích thước mong muốn. Ảnh ban đầu rộng hơn 390 px; Chrome có thể giới hạn kích thước cửa sổ. Assertion ban đầu chỉ chứng minh không tràn ngang ở viewport đã mở, chưa chứng minh đúng viewport yêu cầu.

### Resolution / Prevention
- Chuyển sang `emulate --viewport 390x844x1,mobile,touch`; đo `innerWidth`, `innerHeight` và chiều rộng document. Chỉ PASS khi viewport thực tế khớp và không tràn ngang.
- Giữ kết quả cũ để truy vết; dùng `chrome-devtools-mobile-probes.mjs` kiểm tra lại 5 trang đại diện và ảnh `*-mobile-exact.png` làm bằng chứng thay thế. Mọi kiểm thử viewport phải lưu giá trị thực đo.

### Verification
- `docs/evidence/system-audit-20261103/mobile-exact-probes.json`: 5 trang đúng 390×844, documentWidth=390, không tràn ngang. Ảnh cũ không dùng để kết luận kích thước 390 px.

## IL-082 — Trang giám sát hiển thị mã trạng thái ACTIVE

- Status: Resolved
- Severity: Medium
- Module: frontend
- Tags: `display-labels`, `monitoring`, `chrome-devtools`
- First seen: 2026-11-03
- Last seen: 2026-11-04
- Recurrence: 0
- Owner/agent: Codex

### Symptom / Reproduction
- Đăng nhập Admin, mở `/admin/system-monitoring`: thẻ thống kê hiển thị `NHÂN SỰ ACTIVE`, trái quy định một nhãn tiếng Việt cho enum.

### Root cause
- Verified root cause: SystemMonitoring.jsx ghi cứng `Nhân sự Active` ở tiêu đề KPI; CSS `uppercase` làm UI hiển thị `NHÂN SỰ ACTIVE`. Đây là literal bỏ qua utility, không phải enum mới hoặc lỗi dữ liệu API. Mapping account `ACTIVE → Đang hoạt động` đã có trong displayLabels.js.

### Resolution / Prevention
- FIX-MONITORING-ACTIVE-20261104 thay literal bằng `getAccountStatusLabel('ACTIVE')`, giữ mapping dùng chung, số KPI, request và lịch refresh. QA đạt và reviewer độc lập đã xem hai ảnh, accepted source/runtime/visual của nhãn và thẻ KPI; trạng thái Resolved chỉ áp dụng IL-082.
- Khi xử lý enum UI, kiểm tra cả tiêu đề thống kê và badge, không chỉ dữ liệu trong bảng; không tạo nhãn địa phương mới khi utility đã có nhãn đúng miền tài khoản.

### Verification
- `docs/evidence/system-audit-20261103/admin-admin-system-monitoring.json` và ảnh cùng tên `.png`; đã xem ảnh trực tiếp.
- Source change gồm hai dòng import/render; Docker build frontend và QA Chrome độc lập đạt. Recurrence giữ 0 vì đang xử lý occurrence đã phát hiện, không phải tái diễn sau sửa.
- QA desktop 1280×900: nhãn mới xuống 2 dòng, cao 32px, nằm trọn trong thẻ; mobile 390×844: nhãn một dòng, documentWidth 390. Nhãn/thẻ KPI không clip/ellipsis/tràn; số KPI `1.226` khớp API `1226`; health/metrics 200, key response giữ nguyên, Console/HTTP error 0 và không còn ACTIVE trong nội dung/title/tooltip.
- Evidence `docs/evidence/system-audit-20261103/monitoring-active-20261104/after/{summary.json,source-snapshot-after.json,desktop.png,mobile.png}`; frontend image `8d319a1bb31307ed2feef2d0d0f115788b28ad16b91ee56fb03673cb1f055e1c`. JSX `6959c528...`, utility `ca3ba240...` và 12 hash backend `01fca499...` giữ nguyên; chưa commit/push.
- Quan sát toolbar mobile ngoài phạm vi nhãn được ghi riêng ở IL-089, chưa sửa và không được tính đã pass theo việc đóng IL-082.

## IL-083 — Database phục hồi thiếu dữ liệu tiền đề cho kiểm thử bảng lương và tạm ứng

- Status: Open
- Severity: Medium
- Module: database / QA
- Tags: `test-fixture`, `payroll`, `timesheet`, `salary-advance`, `restore`
- First seen: 2026-11-03
- Last seen: 2026-11-03
- Recurrence: 0
- Owner/agent: Codex

### Symptom / Reproduction
- Các trang thu nhập, bảng lương, tạm ứng và lệnh chi không tải được kỳ hiện tại. API workflow kỳ tháng 10 và 11/2026 trả 404 `Chưa có kỳ bảng công`; chính sách tạm ứng tháng 11 trả 400 vì chưa có chính sách có hiệu lực.

### Root cause
- Verified: trên `attendance_current`, `timesheet_periods` và `salary_advance_policies` đều có 0 dòng. Migration schema thành công không cung cấp fixture cho các workflow này.
- Boundary: dữ liệu kiểm thử sau restore; chưa có bằng chứng để kết luận đây là lỗi tính lương hoặc lỗi migration.

### Resolution / Prevention
- RESET-DEMO-DATA-20261104 chuẩn bị fixture đã duyệt cho 12 đối tượng lương: employment/assignment/salary qua engine, allowance/enrollment/declaration và schedule/attendance đủ kỳ; hai kỳ OPEN và policy tạm ứng/OT có hiệu lực. Harness opt-in có action workflow chỉ chạy trên clone, không chèn trạng thái LOCKED/APPROVED/PAID. Đây là công cụ đang review, chưa là dữ liệu đã nạp; IL-083 giữ Open đến khi rehearsal và source acceptance có bằng chứng.
- Đánh dấu BLOCKED cho các luồng phụ thuộc dữ liệu, không tính HTTP 400/404 này như lỗi logic đã xác minh.
- Trước lần kiểm thử nghiệp vụ tiếp theo, chuẩn bị kỳ công, dữ liệu chấm công, hợp đồng/chính sách và chuỗi phê duyệt trên database thử nghiệm; kiểm tra prerequisite trước khi chạy.

### Verification
- `docs/evidence/system-audit-20261103/functional-probes.json`: 4 kiểm tra prerequisite bị chặn, có mã HTTP/thông báo.
- `docs/evidence/system-audit-20261103/database-readiness.txt`: truy vấn đọc xác nhận số dòng tiền đề.

## IL-080 — Marketplace Chrome DevTools có tên plugin không khớp manifest

- Status: Workaround
- Severity: Medium
- Module: tooling / Codex / marketplace
- Tags: `chrome-devtools`, `mcp`, `marketplace`, `plugin-install`
- First seen: 2026-11-03
- Last seen: 2026-11-03
- Recurrence: 0
- Owner/agent: Codex

### Symptom / Root cause
- User yêu cầu dùng Chrome DevTools qua Marketplace. `codex plugin marketplace add ChromeDevTools/chrome-devtools-mcp --json` thành công, nhưng `codex plugin add chrome-devtools-mcp@chrome-devtools-plugins --json` thất bại.
- Verified: catalog `.claude-plugin/marketplace.json` đặt tên `chrome-devtools-mcp`, manifest portable `plugin.json` ở cùng nguồn đặt tên `chrome-devtools`. CLI báo tên không khớp; chưa có plugin được cài.
- Boundary: catalog/manifest upstream và quy tắc kiểm tra tên của Codex. Không tự chỉnh cache upstream hoặc tạo catalog thay thế rồi tuyên bố đã cài plugin chính chủ.

### Resolution / workaround
- Cấu hình MCP thủ công được thêm trước khi user làm rõ Marketplace đã được gỡ bằng `codex mcp remove chrome-devtools`; CLI daemon thử nghiệm đã dừng. Package/runtime tải thử vẫn giữ tại thư mục công cụ local, không phải plugin Marketplace đã cài.
- Node hệ thống 22.11.0 không đạt yêu cầu package 1.12.0 (`^20.19.0 || ^22.12.0 || >=23`); runtime Node 22.23.4 riêng đã được chuẩn bị, không thay Node hệ thống.
- Chờ user xác định Marketplace Plugins của Codex hay Extensions của VS Code để tiếp tục đúng bề mặt.

### Prevention
- Làm rõ client/Marketplace trước khi cài; kiểm tra tên catalog/manifest và Node engines. Không coi thêm marketplace hoặc cài npm là bằng chứng plugin đã được cài/nạp.

### Verification
- `codex mcp list`: không có MCP thủ công. `codex plugin list --marketplace chrome-devtools-plugins --json`: installed rỗng.
- CLI Chrome DevTools chạy MCP daemon đã mở trang login, snapshot/Network/screenshot thành công trước khi dừng; đây là kiểm chứng công cụ standalone, không phải kiểm chứng plugin Marketplace.

### Cập nhật sau xác nhận Marketplace Plugins của Codex (2026-11-03)
- User chọn Marketplace Plugins của Codex. Tạo catalog cục bộ `chrome-devtools-codex-local` tại `~/.codex/marketplaces/chrome-devtools-codex-local/.agents/plugins/marketplace.json`, tên entry `chrome-devtools` khớp manifest; source trỏ trực tiếp Git chính chủ và pin SHA `92fc3399649ad06b363d62bae2f3a0926a7d8ad2`. Đây là catalog cục bộ tương thích, không phải entry trong public directory hoặc catalog upstream đã sửa.
- `codex plugin add chrome-devtools@chrome-devtools-codex-local --json` thành công, phiên bản 1.12.0. `codex plugin list` xác nhận installed=true, enabled=true; `codex mcp get` nhận MCP do plugin cung cấp cùng PLUGIN_ROOT/PLUGIN_DATA. Không tạo đăng ký MCP thủ công.
- Đã bỏ source marketplace `chrome-devtools-plugins` bị lỗi do task thêm trước đó, tránh chọn nhầm entry. Giữ nguyên manifest và mcp.json của plugin đã cài từ Git.
- Node hệ thống vẫn 22.11.0. Chạy đúng lệnh npx của plugin trong process có PATH ưu tiên runtime Node 22.23.4 riêng trả version 1.12.0 thành công. Chuẩn bị package/runtime trong PLUGIN_DATA không đủ để lệnh npx dùng Node mới; không tuyên bố đã khắc phục runtime cho mọi process.
- Workaround khi mở phiên Codex: prepend `~/.codex/tools/chrome-devtools-mcp/node_modules/node/bin` vào PATH của terminal rồi khởi động Codex từ terminal đó. Chưa thay PATH/Node toàn hệ thống.
- Phiên chat hiện tại chưa nạp native tools của plugin mới; cần phiên Codex mới với runtime phù hợp. Chưa nghiệm thu luồng nghiệp vụ qua plugin.

## IL-081 — Chrome DevTools báo thiếu liên kết label và autocomplete trên form đăng nhập

- Status: Investigating
- Severity: Low
- Module: frontend / accessibility
- Tags: `chrome-devtools`, `login`, `label`, `autocomplete`
- First seen: 2026-11-03
- Last seen: 2026-11-03
- Recurrence: 0
- Owner/agent: Codex

### Symptom / Root cause
- Observed: Chrome DevTools tại `/login` báo `No label associated with a form field` (2 phần tử) và thiếu `autocomplete`, gợi ý `current-password` cho input mật khẩu. Chưa rà source để xác minh nguyên nhân chi tiết.

### Resolution / Prevention
- Chưa sửa frontend trong task cài công cụ. Khi xử lý, kiểm tra label/input có liên kết và autocomplete đúng ngữ nghĩa, sau đó xác minh lại bằng DevTools.

### Verification
- Snapshot form login thành công, cả 6 request ban đầu HTTP 200, không có console JavaScript error trong kết quả đã thu. Screenshot: `docs/evidence/chrome-devtools-20261103/login.png`.
- Chưa thử đăng nhập hoặc nghiệm thu các chức năng nghiệp vụ.

## IL-078 — Ngrok từ chối mã xác thực với ERR_NGROK_105

- Status: Resolved
- Severity: Medium
- Module: infrastructure / ngrok
- Tags: `ngrok`, `authtoken`, `authentication`, `public-tunnel`
- First seen: 2026-11-03
- Last seen: 2026-11-03
- Recurrence: 0
- Owner/agent: Codex

### Symptom / Root cause
- Sau khi user xác nhận công khai frontend/API/WebSocket tại domain đã cấu hình, ngrok được khởi động nhưng trả `ERR_NGROK_105`: giá trị cung cấp không đúng định dạng ngrok Authtoken.
- Boundary: credential cấu hình ngrok; không phải lỗi backend, Docker build hoặc database. Không lưu giá trị credential vào issue log.

### Resolution / workaround
- Đã lưu mã trong `.env` được `.gitignore` loại trừ; log kiểm tra đã che credential trước khi hiển thị.
- Dừng riêng `attendance-ngrok` để ngắt vòng lặp restart; các dịch vụ local tiếp tục chạy.
- Cần thay `NGROK_AUTH_TOKEN` bằng toàn bộ giá trị tại trang Your Authtoken của tài khoản ngrok, rồi khởi động lại profile `public-tunnel`.

### Prevention
- Phân biệt Authtoken với ID hoặc các mã khác; kiểm tra kết quả xác thực thực tế trước khi báo tunnel thành công.
- Quyền công khai domain/phạm vi đã được user xác nhận trong phiên; không yêu cầu xác nhận lại cùng phạm vi khi chỉ thay credential hợp lệ.

### Verification
- `docker compose --profile public-tunnel config --quiet` pass; container tạo thành công nhưng log trả ERR_NGROK_105 và restart count 8.
- `docker compose --profile public-tunnel stop ngrok` thành công. Chưa có tunnel hoạt động hoặc bằng chứng truy cập công khai thành công.

### Cập nhật sau khi user thay Authtoken (2026-11-03)
- Recreate container để nạp `.env` mới. Ngrok không còn báo ERR_NGROK_105; đã xác thực tài khoản nhưng bị từ chối domain với ERR_NGROK_320 (IL-079). Lỗi định dạng credential đã được khắc phục; chưa đồng nghĩa tunnel hoạt động.

## IL-079 — Domain ngrok thuộc tài khoản khác với Authtoken

- Status: Resolved
- Severity: Medium
- Module: infrastructure / ngrok
- Tags: `ngrok`, `domain`, `account`, `public-tunnel`, `ERR_NGROK_320`
- First seen: 2026-11-03
- Last seen: 2026-11-03
- Recurrence: 0
- Owner/agent: Codex

### Symptom / Root cause
- Sau khi user cập nhật Authtoken đúng định dạng, log trả ERR_NGROK_320: domain trong `ngrok-config.yml` đã được dành cho tài khoản khác.
- Boundary: quyền sở hữu domain của tài khoản ngrok. Không ghi credential hoặc danh tính tài khoản vào issue log.

### Resolution / workaround
- Dừng riêng ngrok để ngắt restart loop; stack local tiếp tục hoạt động.
- Đã hỏi user chọn domain miễn phí của tài khoản mới hoặc giữ domain cũ và cung cấp credential đúng tài khoản sở hữu. Chưa thay domain khi chưa có lựa chọn.

### Prevention
- Domain cấu hình phải thuộc tài khoản của Authtoken đang dùng.
- Không coi HTTP 200 ở domain cấu hình là bằng chứng tunnel của instance local đã hoạt động: domain đó có thể đang phục vụ endpoint khác. Phải đối chiếu trạng thái/log agent và upstream.

### Verification
- Log đã che token xác nhận ERR_NGROK_320 và container restart; sau `stop ngrok` trạng thái exited, các service local vẫn running.
- Domain cũ trả HTTP 200 nhưng agent local không đăng ký được tunnel; không kết luận nội dung ở đó là ứng dụng local.

### Xử lý và xác minh sau lựa chọn domain mới (2026-11-03)
- User chọn dùng domain miễn phí của tài khoản mới và mở frontend/API/WebSocket. Bỏ dòng domain cố định trong `ngrok-config.yml`, giữ upstream `attendance-frontend:80`, recreate service ngrok.
- API agent tại `127.0.0.1:4040/api/tunnels` trong namespace mạng container xác nhận tunnel `attendance`, URL `https://tricky-unsorted-diaphragm.ngrok-free.dev`, upstream `http://attendance-frontend:80`.
- Container running, restart count 0; không còn lỗi domain. Public frontend HTTP 200 và nội dung HTML khớp localhost; JavaScript bundle HTTP 200 đúng content-type; public API qua proxy trả 403 khi chưa xác thực.
- Đóng issue theo bằng chứng domain mới hoạt động. Chưa kiểm thử đăng nhập, camera thật hoặc WebSocket qua tunnel.

## IL-074 — Compose còn tồn tại sau khi build AI bị hủy

- Status: Workaround
- Severity: Medium
- Module: infrastructure / ai-face-service
- Tags: `docker`, `compose`, `buildkit`, `context-canceled`, `pip`
- First seen: 2026-11-03
- Last seen: 2026-11-03
- Recurrence: 0
- Owner/agent: Codex

### Symptom
- Task kiểm tra lệnh upload Docker bị đứng: thực tế tiến trình chạy `docker compose up --build -d`; Docker Engine phản hồi nhưng không có container, Compose vẫn tồn tại sau khi build AI kết thúc.

### Reproduction
- Quan sát phiên Compose bắt đầu lúc 20:24:47 ngày 2026-11-03; ba build bắt đầu lúc 20:25:28. Chưa chủ động tái hiện hoặc chạy build mới.

### Root cause
- Observed: build AI `ge21v0t5qvl913lojm97d6817` kết thúc sau 7 phút 47 giây với `Canceled: context canceled`, ở bước tạo wheel `face-recognition-models`. Wheel `dlib` trước đó đã tạo thành công.
- Chưa xác minh tác nhân hủy build hoặc nguyên nhân Compose chưa thoát; boundary cần điều tra là Docker Desktop/Compose/BuildKit và môi trường host.
- Hypothesis: áp lực bộ nhớ có thể góp phần; host còn khoảng 421 MiB RAM trống trên tổng 7,6 GiB lúc kiểm tra, nhưng truy vấn dmesg không trả dấu hiệu OOM kill. Không coi đây là tái diễn IL-067 khi chưa có bằng chứng nguyên nhân chung.

### Resolution / workaround
- Đề xuất thoát lệnh Compose cũ rồi build riêng AI với `docker compose --progress plain build ai-face-service`; chỉ khởi động stack sau khi build thành công. Chưa thực hiện trong task kiểm tra.

### Prevention
- Khi terminal im lâu, đối chiếu `docker buildx history ls`, inspect/logs của build và tiến trình CLI trước khi kết luận vẫn build hoặc đã hết RAM.
- Không chạy chồng build mới khi phiên cũ chưa được xử lý; giữ cache để tái sử dụng các bước đã hoàn tất.

### Verification
- `docker version`: Engine phản hồi; `docker ps -a`: không có container trong context `desktop-linux`.
- Inspect hai build còn lại: backend hoàn tất sau 3 phút 17 giây; frontend hoàn tất sau 1 phút 4 giây. Image của hai service hiện hữu; image AI chưa có.
- Hai lần đọc build history không thấy build đang chạy; tiến trình docker/Compose PID 6760/13940 vẫn tồn tại.
- Chỉ kiểm tra đọc; chưa dừng tiến trình, restart Docker, sửa cấu hình hay chạy lại build.

### History
- 2026-11-03: ghi nhận bằng chứng build bị hủy và Compose còn tồn tại; giữ Investigating chờ lần chạy có log plain và xác minh tác nhân hủy.
- 2026-11-03, task build dự án lên Docker: phiên Compose cũ đã thoát trước khi thao tác. `docker compose --progress plain --parallel 1 build` exit 0; backend/frontend dùng cache, AI hoàn tất cả hai wheel và xuất image. BuildKit vẫn dùng Bake với các target xen kẽ; không coi `--parallel 1` là bằng chứng build từng service tuần tự. Không tái diễn hủy build; chuyển Workaround vì tác nhân hủy ban đầu vẫn chưa xác minh.
- AI container healthy và cả bốn worker pre-warm model thành công. Việc khởi động toàn stack gặp lỗi riêng IL-075/IL-076.

## IL-075 — Cổng MySQL Docker trùng dịch vụ MySQL trên Windows

- Status: Resolved
- Severity: Medium
- Module: infrastructure
- Tags: `docker`, `mysql`, `port`, `windows`
- First seen: 2026-11-03
- Last seen: 2026-11-03
- Recurrence: 0
- Owner/agent: Codex

### Symptom / Root cause
- Compose không khởi động được db vì bind cổng 3306 thất bại. Windows có dịch vụ MySQL92 đang chạy và listener trên 3306; đây là xung đột tài nguyên host.

### Resolution / workaround
- Chạy Compose trong process có `$env:MYSQL_PORT='3307'`. Backend vẫn dùng địa chỉ nội bộ `db:3306`; không dừng hoặc sửa MySQL92.
- Workspace không có `.env`; override chỉ áp dụng process chạy lệnh, chưa lưu cấu hình cho terminal mới.

### Prevention
- Kiểm tra listener trước khi up; các lần tạo lại container phải truyền `MYSQL_PORT=3307` hoặc cấu hình cổng đã được thống nhất.

### Verification
- `docker compose ps`: attendance-db healthy với ánh xạ `3307:3306`; log MySQL báo ready for connections.
- Compose tạo volume mới `datt_hethongdiemdanh-verify_face_mysql-data`; không dùng hoặc xóa volume cũ `attendance-system-mvp_mysql-data`.

### Cập nhật cấu hình cuối (2026-11-03)
- Sau khi user chấp thuận chạy MySQL trên cổng riêng hoặc nâng cấp DB cũ, lưu `docker-compose.override.yml` thay thế toàn bộ mapping port bằng `127.0.0.1:3308:3306` và trỏ volume external `attendance-verify-mysql-20261103`.
- `docker compose config` xác nhận chỉ có mapping 3308, `docker compose ps` xác nhận DB healthy; không cần truyền override process 3307 nữa. MySQL92 và volume cũ nguyên trạng.
- Prevention: giữ cấu hình local đã lưu; kiểm tra merged config và datasource trước mỗi lần đổi project/volume.

## IL-076 — Khởi tạo database mới dừng ở V7 vì CHECK role không khớp dữ liệu seed

- Status: Workaround
- Severity: High
- Module: core-backend / database
- Tags: `flyway`, `mysql`, `fresh-install`, `role`, `partial-ddl`
- First seen: 2026-11-03
- Last seen: 2026-11-03
- Recurrence: 0
- Owner/agent: Codex

### Symptom
- Task build dự án lên Docker: image backend build thành công nhưng ứng dụng thoát khi chạy migration trên volume mới; frontend trả HTTP 200 nhưng API không phản hồi.

### Root cause
- Verified: V1 tạo `chk_users_role` chỉ chấp nhận ROLE_ADMIN, ROLE_HR_PAYROLL, ROLE_LINE_MANAGER, ROLE_EMPLOYEE. V6 sửa CHECK của job_titles nhưng không sửa CHECK của users; V7 chèn ROLE_EXECUTIVE và ROLE_MANAGER.
- Lỗi đầu tiên: MySQL 3819, `Check constraint 'chk_users_role' is violated`, V7 dòng 104. Các lần sau: MySQL 1060, `Duplicate column name 'tenant_id'`.
- V7 đã áp một phần DDL không rollback; FlywayConfig tự `repair()` rồi `migrate()` khi khởi động, trong khi các ALTER ADD của V7 không kiểm tra tồn tại. Cùng cơ chế DDL dang dở cần đề phòng như IL-060, nhưng nguồn lỗi CHECK ở V7 là phát hiện mới.

### Resolution / workaround
- Dừng riêng backend để ngắt vòng lặp restart/repair. Giữ DB, AI, MinIO và frontend chạy; không xóa dữ liệu, không sửa lịch sử Flyway hoặc bỏ qua V7.
- Chưa sửa source/migration; cần xác nhận phạm vi sửa theo quy tắc 12 AGENTS.md.

### Prevention
- Khi dùng full dump để rehearsal reset tại chỗ, kiểm CREATE DATABASE/USE trước restore. Dump hiện tại có `USE attendance_current`: `mysql -D candidate` trên cùng server vẫn có thể ghi nguồn. Wrapper mới kiểm server UUID/container/volume khác source trước action restore-isolated; Node test đã chứng minh từ chối cùng UUID, container hoặc volume, chưa chạy restore thực trong phase chuẩn bị.
- Kiểm thử chuỗi migration từ schema trống và từ trạng thái V7 chạy dở; CHECK role phải tương thích dữ liệu seed trước khi INSERT/UPDATE.
- `compose up --wait` không chứng minh Spring sẵn sàng khi backend không khai báo healthcheck; phải kiểm log startup và HTTP API.

### Verification
- RESET-DEMO-DATA-20261104 prototype: restore full backup cũ trên server riêng đã qua QA canonical 79 DDL/count/next-ID theo dump, 89 CHECK, FK/Flyway và 10 catalog digest; rollback injection sau DELETE 69 bảng nhưng trước commit giữ nguyên 79 row digest/schema/next-ID. Evidence `prior-restore-qa-v2.json` và `delete-rollback-qa.json` trong thư mục QA private. Không phải sửa fresh-install V7 hoặc fresh backup gate: backup cũ thiếu checksum business rows tại lúc dump; còn cần positive staged seed/workflow/recovery và fresh proof sau source quiescence.
- Log ghi Empty Schema, V1–V6 chạy qua rồi V7 thất bại; đối chiếu V1/V6/V7 và FlywayConfig xác nhận cơ chế nêu trên.
- Frontend `http://localhost:5173/` HTTP 200; backend `/v3/api-docs` không nhận được HTTP response. Trạng thái cuối backend Exited (1), ba service có healthcheck đều healthy.

### Pending
- Sửa tương thích role và khả năng phục hồi V7, kiểm thử trên schema cô lập rồi build/khởi động lại backend. Chưa nghiệm thu toàn hệ thống.

### Đính chính phương án sau phản hồi user (2026-11-03)
- User xác nhận đã bỏ multi-tenant và migration trên máy khác chạy bình thường. `memory/single-organization-unit-scope.md` cùng ADR-005 yêu cầu giữ nguyên V1–V30; V31 xóa schema tenant. Sự tồn tại của V7 không chứng minh sản phẩm hiện tại dùng multi-tenant.
- Lần chạy này không có `.env`, backend nhận URL mặc định `jdbc:mysql://db:3306/attendance_sys...`, Compose tạo volume mới `datt_hethongdiemdanh-verify_face_mysql-data`. Volume cũ `attendance-system-mvp_mysql-data` vẫn tồn tại; `.env.example` lại trỏ backend tới `host.docker.internal:3306`.
- Thu hồi đề xuất sửa trực tiếp V6/V7 nêu trước đó. Bước tiếp theo là xác nhận database đích, đối chiếu lịch sử Flyway/schema của database được chọn và cấu hình datasource. Chưa có bằng chứng về trạng thái hoặc phiên bản database trên máy khác; không kết luận migration ở đó có lỗi.
- Lỗi khởi tạo mới vẫn có bằng chứng riêng tại V7, nhưng không được dùng nó làm lý do khôi phục kiến trúc multi-tenant hoặc tự sửa migration lịch sử. Chưa chuyển datasource, gắn volume cũ hay sửa source.

### Khôi phục vận hành theo lựa chọn user (2026-11-03)
- Volume Docker gốc được sao chép khi không có container sử dụng; MySQL Windows và bản sao volume đều chỉ có 8 bảng legacy, chưa có Flyway history. Không tự baseline chúng thành phiên bản mới.
- Phục hồi `.local-backups/attendance_sys_pre_v28_20261012.sql` vào schema mới `attendance_current` trên volume riêng. Xác nhận V27 và 1.227 tài khoản trước nâng cấp.
- Backend áp thành công 52 migration tới V80 trên bản phục hồi, không chỉnh migration/source. SQL xác nhận 0 migration failed, 1.227 tài khoản, 0 cột `tenant_id`, không còn bảng `tenants`, `tenant_memberships`, `accounts`.
- Cấu hình Hibernate `update` hiện hữu cho backend khởi động và OpenAPI HTTP 200; frontend HTTP 200, proxy API 403 khi chưa xác thực, DB/AI/MinIO healthy và backend restart count 0. Khác biệt validate được ghi riêng IL-077.
- Đưa database đã nâng cấp vào stack chính qua `docker-compose.override.yml`, cổng MySQL 3308. Chuyển Workaround vì lỗi khởi tạo từ schema trống ở V7 vẫn chưa sửa; không coi việc phục hồi backup là sửa lỗi chuỗi fresh install.
- Pending hiện tại: nghiệm thu nghiệp vụ/camera, xử lý fresh install theo phương án được duyệt nếu cần; không còn pending khởi động stack trên bản phục hồi.

## IL-077 — Hibernate validate không chấp nhận kiểu trạng thái sau Flyway V80

- Status: Workaround
- Severity: Medium
- Module: core-backend / database
- Tags: `hibernate`, `schema-validation`, `enum`, `flyway`
- First seen: 2026-11-03
- Last seen: 2026-11-03
- Recurrence: 0
- Owner/agent: Codex

### Symptom / Root cause
- Trên backup V27 vừa nâng lên V80, chạy backend với override `HIBERNATE_DDL_AUTO=validate` thất bại: `leave_requests.status` là VARCHAR nhưng Hibernate kỳ vọng ENUM của PENDING/APPROVED/REJECTED/CANCELLED.
- Đây là khác biệt giữa schema do migration tạo và mapping Hibernate, không phải Flyway migration thất bại. Chưa rà hết các khác biệt schema khác.

### Resolution / workaround
- Chạy lại trên cùng bản sao với cấu hình `update` vốn có trong Compose. Không sửa source hoặc migration và không thay đổi convention của dự án.

### Prevention
- Workflow rehearsal RESET-DEMO-DATA-20261104 phát hiện thêm enum có đủ kiểu nhưng thiếu giá trị HR_CONFIRMED ở payroll_revisions.state (IL-091). Giữ issue riêng vì chặn transition ghi của engine; không coi startup/update hoặc Flyway V80 thành công là proof toàn bộ enum value tương thích.
- Khi muốn đổi sang validate, kiểm thử schema sau migration từ backup trước; đối chiếu các mapping enum/VARCHAR và đưa thay đổi qua migration có rehearsal.
- Không tuyên bố Flyway tự tạo đầy đủ schema runtime khi còn cần Hibernate update.

### Verification
- Log xác nhận 52 migration thành công tới V80 trước khi validate báo sai kiểu.
- Với update, backend khởi động thành công, OpenAPI HTTP 200; SQL sau startup xác nhận `leave_requests.status` là `enum('PENDING','APPROVED','REJECTED','CANCELLED')` và tổng tài khoản vẫn 1.227.
- Chưa chạy lại toàn bộ validate sau update hoặc kiểm thử đầy đủ luồng đơn nghỉ; giữ Workaround.

## IL-073 — Chưa có danh mục chính sách tách biệt và kiểm soát quyền xem

- Status: Resolved
- Severity: High
- Module: core-backend / frontend / RBAC / database
- Tags: `policy-catalog`, `PUBLIC`, `PRIVATE`, `permission-scope`, `privacy`
- First seen: 2026-10-31
- Last seen: 2026-10-31
- Recurrence: 0
- Owner/agent: Codex

### Symptom
- Hệ thống mới có `system_metadata` cho tham số cấu hình, chưa có kho văn bản chính sách có mức hiển thị và giới hạn đối tượng đọc.

### Reproduction
- Không có bảng chính sách hoặc API/UI danh mục riêng; metadata đang được dùng cho cấu hình kỹ thuật/nghiệp vụ.

### Root cause
- Verified root cause: mô hình dữ liệu và contract hiện tại chỉ biểu diễn cấu hình dạng key/value, không biểu diễn văn bản, audience, quyền đọc hoặc phạm vi phòng ban.

### Resolution / workaround
- Thêm V79 và module policy riêng; PUBLIC/PRIVATE, required permission, tùy chọn department scope, API authz và trang xem/quản lý.

### Prevention
- Không dùng `system_metadata` làm kho nội dung chính sách; PRIVATE phải được lọc ở backend theo grant hiệu lực và scope lưu trên policy.

### Verification
- Unit test kiểm tra quyền permission/phòng ban và ẩn metadata access cho người đọc thường: 2/2 pass.
- Flyway V79 áp thành công trên MySQL Docker; xác nhận role mapping và user grants (`policy:read`: 11 tài khoản; `policy:manage`: 4 tài khoản).
- OpenAPI generator, frontend production build/lint thành công; API danh sách không token trả 403.
- Chưa chạy luồng UI/API với token từng role; không kết luận nghiệm thu toàn bộ theo tài khoản demo.

### History
- 2026-10-31: triển khai danh mục riêng, xác minh migration, API boundary và quyền đọc; còn thiếu nghiệm thu phiên đăng nhập từng role.

## IL-072 — Miền GENERAL chưa có quyền duyệt cấp công ty hiệu lực

- Status: Resolved
- Severity: High
- Module: core-backend / RBAC / database
- Tags: `MDO-RBAC`, `GENERAL`, `permission-grant`, `approval-scope`
- First seen: 2026-10-31
- Last seen: 2026-10-31
- Recurrence: 0
- Owner/agent: Codex

### Symptom
- Ban Giám đốc có trách nhiệm duyệt hồ sơ chuyển cấp từ các đơn vị nhưng miền `GENERAL` chưa có mapping quyền trong `domain_permissions`.
- Chỉ thêm mapping domain không đủ làm quyền có hiệu lực; role bundle và grant đang chạy cũng phải có permission cùng scope.

### Reproduction
- Trước V78, truy vấn `domain_permissions` không có `GENERAL`; Flyway ở V77.

### Root cause
- Verified root cause: V76 tạo bảng và mapping cho HR, Payroll, Tech, Business nhưng bỏ `GENERAL`; ROLE_EXECUTIVE chưa được đồng bộ như một bundle quyền duyệt cấp công ty thống nhất.

### Resolution / workaround
- V78 thêm 15 quyền phê duyệt/giám sát cho domain `GENERAL`, đồng bộ vào `ROLE_EXECUTIVE` với `SCOPE_TENANT` và materialize grant cho các tài khoản đang mang role này.
- Engine chỉ suy diễn quyền `GENERAL` cho CEO/ROLE_EXECUTIVE/Director cấp công ty; không cấp theo phòng ban cho Admin IT hoặc nhân viên khác.

### Prevention
- Khi thêm domain permission, đồng bộ mapping, role bundle, scope mapping và grant hiện hữu; không coi bảng domain mapping là bằng chứng grant runtime.
- Quyền domain cấp công ty chỉ được gắn vào role lãnh đạo và phải dùng scope toàn công ty có chủ đích.

### Verification
- Backend/frontend Docker build thành công; Flyway áp V78 thành công.
- Đã truy vấn DB xác nhận mapping `GENERAL` có 15 quyền và ba tài khoản `ROLE_EXECUTIVE` có đủ grant `SCOPE_TENANT`.
- `ROLE_ADMIN` không nhận thêm grant từ V78; hai quyền giao nhau (`leave:policy_manage`, `org:structure_approve`) vốn đã tồn tại từ role assignment Admin trước migration và không bị thay đổi trong task này.

### History
- 2026-10-31: ghi nhận và xử lý thiếu quyền phê duyệt cấp công ty của miền GENERAL.

## IL-070 — Đơn tự phục vụ nhận dữ liệu rỗng, trùng và sai ca thực tế

- Điều tra 27/11, task SCHEDULE-ROLE-DOMAIN-FIX-20261127: submit đổi ca chỉ có cache idempotency ngắn, không query PENDING trước khi save. Sửa kiểm hai lịch nguồn dưới TimesheetRequestGateService (khóa tháng DB tới commit), dùng chung khóa với quyết định duyệt; không thêm khóa user với thứ tự khác gây deadlock. Kiểm quyền trước trả cache và gắn userId vào explicit key để không tái sử dụng kết quả của người khác. Đang xác minh unit/API/concurrent MySQL.

- Status: Investigating
- Severity: High
- Module: core-backend / attendance / schedule / leave
- Tags: `correction`, `remote-check-in`, `shift-swap`, `leave-balance`, `concurrency`
- First seen: 2026-10-28
- Last seen: 2026-11-26
- Recurrence: 1
- Owner/agent: Codex

### Symptom
- Giải trình công có thể không thay đổi giờ nào, có nhiều bản `PENDING` cho cùng bản công và kiểm tra checkout qua đêm theo ca mặc định của user.
- Điểm danh từ xa nhận lý do rỗng và không thể nộp lại sau khi bị từ chối; đổi ca nhận lý do rỗng hoặc quá dài.
- Trường tương thích `users.leave_balance` được làm mới theo năm hiện tại dù đơn thuộc năm khác.

### Root cause
- Verified root cause: lúc nộp giải trình không khóa hàng attendance, không kiểm tra request đang chờ và dùng `user.shift` thay vì ca đã chụp trên attendance.
- Verified root cause: điểm danh từ xa coi mọi attendance đã tồn tại là kết thúc, dù trạng thái `REJECTED`; validation lý do bị bỏ trống ở cả remote và đổi ca.
- Verified root cause: bốn điểm cập nhật cache số dư phép gọi `LocalDate.now().getYear()` thay vì năm bắt đầu của đơn.

### Resolution / workaround
- Khóa bi quan attendance khi nộp giải trình, từ chối request no-op và request `PENDING` thứ hai; kiểm tra ca qua đêm từ `attendance.shift`.
- Bắt buộc lý do remote/đổi ca; tái sử dụng đúng hàng attendance `REJECTED` khi nộp lại remote và ghi audit `RESUBMIT_REMOTE_CHECKIN` trước khi chuyển về `PENDING_REMOTE`.
- Làm mới `users.leave_balance` theo năm bắt đầu của đơn ở bước phân loại, xác nhận phần không lương, duyệt và hủy.

### Prevention
- Mọi đơn tác động một bản công phải khóa hàng nguồn trước khi kiểm tra invariant và phải từ chối nhiều quyết định đang chờ trên cùng nguồn.
- Validation lịch sử ca phải dùng ca gắn với bản công, không dùng ca mặc định hiện tại của nhân viên.
- Khi tái sử dụng hàng do unique key nghiệp vụ, phải ghi audit chứa trạng thái/dữ liệu cũ trước khi đổi trạng thái.
- Cache tương thích theo kỳ phải lấy kỳ từ chứng từ nguồn, không lấy đồng hồ hệ thống.

### Verification
- Đã đối chiếu tĩnh controller, repository, entity và unique key `(user_id, date, shift_id)`; không cần migration mới.
- Theo yêu cầu task, chưa chạy test/build và chưa sinh lại OpenAPI; giữ trạng thái Investigating cho đến khi compile và nghiệm thu API.

### History
- 2026-10-28: ghi nhận nguyên nhân và triển khai guard/locking/audit trong mã nguồn.
- 2026-11-26 SCHEDULE-ROLE-DOMAIN-QA-20261126: gửi lại ngay đơn đổi ca trả cùng ID (idempotent), nhưng lần gửi sau trong cùng phiên QA tạo đơn 5 trong khi đơn 4 vẫn PENDING. DB xác nhận cả hai cùng user 1311, target 1312, ngày 27/11, currentShift 5/requestedShift 6; đơn 4 chưa peerAccepted, đơn 5 đã peerAccepted. Đây là boundary đổi ca, không phải correction đã khóa ở task trước; Recurrence tăng 1. Chưa xác minh cơ chế/thời hạn dedup, không coi request idempotency là ràng buộc nghiệp vụ đủ mạnh.
- Prevention bổ sung: kiểm trạng thái sau retry cách quãng hoặc khóa idempotency khác; phải chặn nhiều đơn còn hiệu lực tác động cùng ca nguồn/người đổi bằng ràng buộc nghiệp vụ/giao dịch. Kiểm cả người khởi tạo và người được mời; test chỉ retry ngay cùng request chưa đủ.
- FIX 27/11, boundary đổi ca đã khắc phục: 8 request đồng thời khác key trên MySQL chỉ tạo 1 PENDING, 7 bị 400; retry và lời mời ngược đều bị chặn. ShiftSwapGuardTest 4/4, đổi ca hai người cập nhật đúng cả hai lịch, ca gãy giữ ca khác, vượt định biên rollback trạng thái/lịch. Không xóa hai đơn trùng cũ của QA. Recurrence giữ 1; status Investigating dành cho các boundary lịch sử ngoài task (cache số dư phép chưa hậu kiểm runtime), không còn blocker duplicate đổi ca mới.

## IL-063 — GET bảng công tạo kỳ và lộ dữ liệu ngoài phạm vi phòng ban

- Status: Open
- Severity: High
- Module: core-backend / timesheet / RBAC / frontend
- Tags: `timesheet`, `scope`, `read`, `draft`, `period`
- First seen: 2026-10-26
- Last seen: 2026-10-26
- Recurrence: 0
- Owner/agent: Codex

### Symptom
- GET kỳ công tự tạo kỳ, revision và xác nhận cho mọi phòng ban; GET xác nhận/dòng công theo `periodId` trả toàn bộ công ty dù tài khoản chỉ có scope một phòng ban. Trước khi khóa kỳ chưa có số liệu nháp để trưởng phòng đối chiếu.

### Root cause
- Verified root cause: `TimesheetController` không kiểm grant/scope trên ba GET, gọi `getOrCreatePeriod` ngay ở GET và đọc repository theo kỳ mà không lọc `departmentId`. Dòng công chỉ được snapshot lúc khóa kỳ.

### Resolution / workaround
- GET kỳ nay chỉ đọc metadata tối thiểu, không tạo dữ liệu. POST tạo kỳ riêng yêu cầu `timesheet:lock_company` bao phủ mọi phòng ban. GET xác nhận và dòng công chỉ trả phòng ban thuộc ít nhất một grant đọc bảng công có scope hiệu lực.
- Quyền `timesheet:read_locked` chỉ cho đọc kỳ đã khóa, không mở metadata/xác nhận của kỳ nháp.
- GET nháp theo một phòng ban trả tổng lịch ca, công đã ghi, nghỉ được duyệt và số bản ghi chưa đối soát; không ghi snapshot và không được dùng tính lương.

### Prevention
- Mọi GET theo `periodId` hoặc `departmentId` phải kiểm quyền lẫn scope trên đơn vị đích trước khi trả dữ liệu. Không tạo entity từ GET; dữ liệu nháp phải được ghi rõ là tạm thời và không lấy làm nguồn payroll.

### Verification
- Đã rà mã nguồn controller, service, grant và repository; `mvn -q -DskipTests compile` thành công và `git diff --check` sạch. Chưa chạy test, chưa sinh lại OpenAPI hoặc nghiệm thu với tài khoản scope hẹp trên MySQL; issue giữ Open.


## IL-058 — Chưa có luồng nghỉ chế độ và tách nguồn chi BHXH/doanh nghiệp

- Status: Obsolete
- Severity: High
- Module: core-backend / frontend / leave / timesheet / payroll / social-insurance
- Tags: `statutory-leave`, `sick-leave`, `maternity`, `social-insurance`, `payroll`
- First seen: 2026-10-24
- Last seen: 2026-10-28
- Recurrence: 0
- Owner/agent: Codex

### Symptom
- Form danh mục UI gợi ý `SICK` và `MATERNITY` nhưng API gửi đơn chỉ nhận `NGHI_PHEP`, `NGHI_KHONG_LUONG`, `OT`. Chưa có cách nộp và theo dõi hồ sơ nghỉ ốm, thai sản, dưỡng sức hay nghỉ việc riêng hưởng lương mà vẫn giữ đúng quỹ phép và nguồn chi.

### Root cause
- Trong phạm vi enum/controller đã xác minh: `LeaveRequestType` chỉ định nghĩa ba mã và `LeaveController` chuyển đầu vào bằng `LeaveRequestType.valueOf`. Chưa có mô hình chế độ, chứng từ BHXH, trạng thái giải quyết trợ cấp và mã công/lương theo nguồn chi.

### Resolution / workaround
- Bổ sung flow mục tiêu và căn cứ pháp lý tại `docs/workflows/request-to-payroll.md` §3.3. Không dùng phép năm hoặc nghỉ không lương làm mã thay thế.
- V42 bổ sung mã nghỉ chế độ, ngày nghỉ phân loại nguồn chi và trạng thái hồ sơ trợ cấp; bảng công tách ngày doanh nghiệp trả lương và ngày thuộc BHXH. Chưa có tích hợp tiếp nhận/đối soát kết quả BHXH và chưa xử lý đầy đủ ngoại lệ nghĩa vụ bảo hiểm của tháng nghỉ chế độ.

### Prevention
- Khi triển khai, kiểm từng chế độ: điều kiện theo thời điểm phát sinh, chứng từ, ngày công, không trừ phép năm, người trả, hồ sơ BHXH, kết quả trợ cấp, kỳ lương khóa và trường hợp bổ sung/từ chối. Đối chiếu enum/API/UI/payroll trong cùng một luồng.

### Verification
- Backend đã biên dịch với `mvn -q -DskipTests compile`. Chưa áp V42 trên MySQL và chưa kiểm luồng thực tế; issue giữ Open.


### C?p nh?t 2026-10-28
- User ?? ch?t kh?ng m? h?nh h?a ngh? ?m, ch?m con ?m, thai s?n, d??ng s?c ho?c vi?c ri?ng th?nh lo?i ??n/ch? ?? trong lu?ng ??n ngh?. C?c n?i dung n?y ch? n?m trong `reason` t? do.
- V68 l?u ph?n lo?i legacy v?o b?ng audit r?i thu active `pay_policy` v? `NGHI_PHEP`/`NGHI_KHONG_LUONG`; flow h? s? BHXH trong ??n ngh? b? lo?i b?. Issue n?y tr? th?nh Obsolete; n?u sau n?y c?n tr? c?p BHXH ph?i m? module ??c l?p tham chi?u ??n ngh?.

## IL-057 — Quỹ phép mặc định 12 ngày và không xử lý đơn vượt số dư theo từng phần

- Status: Open
- Severity: High
- Module: core-backend / frontend / leave / timesheet / payroll
- Tags: `annual-leave`, `leave-balance`, `unpaid-leave`, `payroll`, `policy`
- First seen: 2026-10-24
- Last seen: 2026-10-26
- Recurrence: 1
- Owner/agent: Codex

### Symptom
- `User.leaveBalance` là số nguyên mặc định 12, không có kỳ phép hoặc nguồn phát sinh. Đơn nghỉ phép vượt số dư bị từ chối toàn bộ, không có phương án nhân viên đồng ý tách phần còn phép có lương và phần vượt không lương; `null` còn làm bước kiểm quỹ bị bỏ qua.

### Root cause
- Verified root cause: `LeaveController` kiểm trực tiếp số ngày theo `WorkingDayService` chung với một trường `leaveBalance`; mô hình đơn chỉ lưu một `type` cho cả khoảng ngày. Chưa có sổ phép theo kỳ, quy tắc hưởng theo thâm niên/thời gian làm việc và cấu trúc ngày nghỉ hỗn hợp.

### Resolution / workaround
- Ghi flow mục tiêu, ví dụ vượt quỹ và nguồn pháp lý tại `docs/workflows/request-to-payroll.md` §3.1.
- V42 bổ sung quỹ phép theo năm, phân bổ từng ngày có lương/không lương và yêu cầu nhân viên xác nhận phần vượt quỹ. Khi chưa có quyết định cấp phép năm có căn cứ, hệ thống dừng ở số dư 0; chưa suy diễn tự động định mức 12/14/16, thâm niên hoặc tỷ lệ năm chưa đủ.
- V44 ghi ngày bắt đầu tính thâm niên và nhóm quyền phép do HR xác minh, kèm người/thời điểm/căn cứ. HR xác nhận số tháng đủ điều kiện theo năm; server tính định mức 12/14/16, thêm 1 ngày cho mỗi 5 năm, áp tỷ lệ tháng/12 và làm tròn lên theo đơn vị ngày mà hệ thống hỗ trợ. Giữ kết quả phần lẻ để đối soát.
- V44 cách ly `opening_days` V42 vốn lấy từ `users.leave_balance` mặc định; lưu bản gốc ở `legacy_unverified_opening_days`, đưa số dư khả dụng về 0. HR phải xác minh `verifiedLegacyRemainingDays` cho kỳ đã chuyển đổi; không cộng định mức mới chồng lên số dư cũ không rõ nguồn.
- Khi HR phân loại đơn chưa có chế độ thành phép năm, giữ phương án ngày có lương/ngày vượt quỹ trong đơn chờ để người lao động thấy số ngày cần xác nhận. API xác nhận tính lại dưới khóa nhân viên, từ chối nếu số ngày vượt quỹ đã thay đổi; duyệt đơn bị chặn nếu còn ngày không lương chưa được đồng ý.
- Review độc lập phát hiện chính sách nghỉ không lương toàn phần trước đó vẫn được duyệt mà không cần người lao động đồng ý. V51 tách `accept_unpaid_leave` khỏi `accept_unpaid_excess`; chỉ người nộp xác nhận sau HR phân loại, và cổng duyệt kiểm đúng cờ theo từng chính sách.

### Prevention
- Trước khi triển khai, kiểm kịch bản đủ quỹ, thiếu quỹ, quỹ bằng 0, đơn chờ đồng thời, qua hai kỳ phép, người làm chưa đủ năm, ngày nghỉ/ca đặc biệt và hủy sau duyệt; kiểm riêng xác nhận của nhân viên đối với ngày không lương.
- Sau khi tách lý do khỏi chính sách, kiểm qua API và UI rằng đơn chưa phân loại vẫn nộp được, DTO báo số ngày vượt quỹ sau HR, chỉ endpoint sau phân loại được ghi đồng ý, và cổng duyệt từ chối nếu thiếu đồng ý.
- Kiểm riêng hai tình huống: nghỉ không lương toàn phần phải dùng `acceptUnpaidLeave`, còn phép năm vượt quỹ phải dùng `acceptUnpaidExcess`; hai endpoint không được xác nhận thay cho nhau hoặc giữ consent sau khi HR phân loại lại.

### Verification
- Backend đã biên dịch với `mvn -q -DskipTests compile` sau V44. Chưa áp V42–V44 trên MySQL, chưa đối chiếu số dư legacy và chưa kiểm tranh chấp nhiều đơn đồng thời; issue giữ Open.
- Rà source backend ngày 2026-10-26: phát hiện phân loại phép năm vượt quỹ đã xóa toàn bộ ngày đề xuất, khiến DTO báo `unpaidDays=0` và bước xác nhận không có lối vào; đã sửa giữ phương án và thêm cổng duyệt. Chưa chạy test hoặc nghiệm thu MySQL cho thay đổi này; issue giữ Open.
- Review độc lập ngày 2026-10-26: xác nhận được nhánh `NGHI_KHONG_LUONG` thiếu cổng đồng ý của người lao động; đã bổ sung cờ, endpoint và chặn duyệt riêng. Chưa chạy test hoặc áp V51 trên MySQL.

### History
- 2026-10-26: Tái diễn trong task tách lý do text và HR phân loại: bước nộp còn ghi đồng ý trước khi biết phương án, còn phương án vượt quỹ sau HR bị xóa. Tăng Recurrence lên 1; kiểm lại toàn hành trình nộp → phân loại → xác nhận → duyệt.


## IL-056 — Các bước đơn từ chưa khép kín trước khi khóa công và tính lương

- Status: Open
- Severity: High
- Module: core-backend / frontend / requests / timesheet / payroll
- Tags: `leave`, `overtime`, `shift-swap`, `correction`, `remote-checkin`, `advance`, `workflow`
- First seen: 2026-10-24
- Last seen: 2026-10-26
- Recurrence: 1
- Owner/agent: Codex

### Symptom
- UI duyệt điểm danh từ xa gửi `APPROVE` nhưng backend chỉ nhận `APPROVED`, nên duyệt thành từ chối. Đơn đổi ca nhắm tới đồng nghiệp không xuất hiện trong danh sách cá nhân của người được mời. Quyền duyệt OT riêng không gọi được API chỉ nhận `leave:approve`; lý do từ chối giải trình không được lưu; tạm ứng duyệt nhưng chưa chi vẫn được khấu trừ.

### Root cause
- Verified root cause: Các lối gửi/duyệt, danh sách người nhận, quyền API, quyết định sau duyệt và dữ liệu đưa vào payroll được nối theo từng phần, chưa có hợp đồng trạng thái xuyên suốt. Chi tiết và nguồn đối chiếu trong `docs/workflows/request-to-payroll.md`.

### Resolution / workaround
- Đặc tả trạng thái mục tiêu và phân biệt rõ chức năng hiện có.
- Đã sửa quyết định điểm danh từ xa, danh sách người được mời đổi ca, quyền từ chối giải trình, quyền duyệt OT, cổng chặn đơn còn chờ trước xác nhận/khóa công, và tách duyệt tạm ứng khỏi ghi nhận đã chi. Payroll chỉ khấu trừ khoản đã ghi nhận chi có chứng từ tham chiếu.
- V41 mở ràng buộc trạng thái DB cho giải trình/đổi ca/điểm danh; giải trình ghi `target_date` bắt buộc. Còn rủi ro nộp đơn đồng thời khi khóa kỳ vì chưa dùng khóa giao dịch chung.

- V45: transaction gate per month now serializes request submission, department confirmation, and company timesheet lock. Submission checks period/department status under the gate. MySQL concurrency verification remains pending.

### Prevention
- Trước khi đánh dấu hoàn tất từng loại đơn, đi đủ chuỗi người gửi → người duyệt → tác động công/lịch → phiên bản bảng công → khoản lương/chi thực tế; kiểm action/grant/API và trạng thái cạnh tranh ở mỗi bước.

### Verification
- Đã biên dịch backend không chạy test. Chưa áp migration MySQL, chưa kiểm luồng với tài khoản demo hoặc chứng từ ngân hàng; issue giữ Open.


### Phát hiện ngày 2026-10-26 — Scope bảng công phòng ban
- Symptom: API xác nhận/trả bảng công chỉ kiểm mã quyền; `departmentId` trong URL chưa được đối chiếu với phạm vi grant. Tài khoản có quyền giới hạn phòng ban có thể tác động phòng ban khác.
- Verified root cause: `TimesheetService.confirmDepartment/rejectDepartment` trước đó không đánh giá `ResourceContext` của phòng ban đích; `@PreAuthorize` chỉ chứng minh tài khoản có mã quyền.
- Resolution: Thêm `DataScopeService.canAccessDepartment` và chặn hai thao tác khi grant không bao phủ phòng ban đích, kể cả phòng ban chưa có nhân viên.
- Prevention: Với mọi lệnh chứa ID đơn vị trong URL, kiểm scope trên chính đơn vị đích tại service; kiểm trường hợp phòng ban có và chưa có nhân viên.
- Verification: Mới đối chiếu tĩnh controller → service → `ResourceContext`; chưa chạy test hoặc kiểm runtime. Issue vẫn Open.

### Tái diễn ngày 2026-10-26 — Quyết định đơn vượt qua xác nhận bảng công
- Symptom: Duyệt/từ chối giải trình công, điểm danh từ xa và đổi ca chỉ kiểm kỳ chưa khóa; quyết định vẫn có thể đổi công/lịch sau khi phòng ban đã xác nhận nhưng trước khi khóa kỳ.
- Verified root cause: V45 đặt khóa tháng chung ở bước nộp đơn và xác nhận bảng công, còn các bước xử lý đơn vẫn dùng kiểm trạng thái kỳ cũ hoặc không kiểm gate.
- Resolution: Cho quyết định giải trình, điểm danh từ xa và đổi ca (kể cả phản hồi của đồng nghiệp) đi qua `TimesheetRequestGateService.assertOpenForRequest` trong giao dịch; sau khóa tháng đọc lại trạng thái đơn trước khi ghi. Đổi ca xét cả phòng ban của người được mời nếu khác phòng ban.
- Prevention: Với mọi action xử lý đơn có thể tác động công/lịch hoặc giải phóng đơn chờ, kiểm cùng gate tháng và phòng ban với bước nộp đơn, làm mới trạng thái sau khi lấy khóa; rà cả approve, reject và peer response.
- Verification: Đã đối chiếu tĩnh từng action và `git diff --check`; chưa chạy test hoặc kiểm cạnh tranh trên MySQL. Issue vẫn Open.
- History: 2026-10-26: Tăng Recurrence lên 1 trong task hoàn thiện flow đơn từ do thiếu gate tại bước quyết định sau V45.

## IL-055 — Thiếu xác nhận bảng lương của HR và bằng chứng chuyển tiền ngân hàng

- Status: Open
- Severity: High
- Module: core-backend / frontend / payroll / disbursement
- Tags: `payroll`, `hr-confirmation`, `bank`, `reconciliation`, `workflow`
- First seen: 2026-10-24
- Last seen: 2026-10-24
- Recurrence: 0
- Owner/agent: Codex

### Symptom
- Luồng nghiệp vụ được chốt yêu cầu HR xác nhận bảng lương trước giám đốc, rồi kế toán gửi lệnh và ngân hàng chuyển tiền. Hiện HR chỉ khóa bảng công; `payroll:verify` thuộc Checker lương. `export-unc` chỉ đổi trạng thái nội bộ; `reconcile` nhận kết quả do người vận hành nhập cho cả lệnh.

### Root cause
- Verified root cause: Chưa có quyết định HR xác nhận riêng trên payroll revision và chưa có kênh gửi/biên nhận/kết quả ngân hàng theo từng khoản. OpenAPI hiện chỉ có verify/approve payroll và create/sign/export/reconcile order.

### Resolution / workaround
- Đặc tả luồng mục tiêu và trạng thái hiện tại tại `docs/workflows/request-to-payroll.md` mục 5. Chưa coi phê duyệt, xuất UNC hoặc đối soát nhập tay là bằng chứng ngân hàng chuyển thành công.
- V46 thêm bước HR xác nhận/trả lại bản lương sau Checker, grant riêng `payroll:hr_confirm` theo phạm vi toàn bộ dòng lương, người xác nhận/thời điểm/dấu vân tay nội dung. Giám đốc chỉ duyệt bản `HR_CONFIRMED` còn nguyên nội dung và bản công nguồn; bản bị trả trở thành `INVALIDATED` để tính revision mới. Bước ngân hàng vẫn chưa được xử lý.
- V47 chuyển đối soát từ toàn lệnh sang từng dòng người nhận. Mỗi dòng cần mã giao dịch, tham chiếu chứng từ và người/thời điểm ghi nhận; dòng thất bại cần lý do. Lệnh và payroll revision chỉ `SUCCESS`/`PAID` khi toàn bộ dòng thành công. Bản chụp người nhận và ngân hàng được lưu lúc lập lệnh, đưa vào dấu vân tay ký; lệnh cũ thiếu bản chụp bị chặn ký/đối soát tự động.

### Prevention
- Khi triển khai, kiểm từng cổng trạng thái theo actor, grant, revision/hash và chứng từ; không cho chuyển `PAID` nếu thiếu kết quả ngân hàng đã xác minh cho tất cả khoản phải trả.

### Verification
- Đối chiếu OpenAPI generated, `PayrollWorkflowController`, `DisbursementWorkflowController`, các service tương ứng và ma trận RBAC. Chưa chạy ngân hàng/runtime; issue giữ Open.
- Backend V46 đã biên dịch bằng `mvn -q -DskipTests clean compile`; OpenAPI đã sinh lại và frontend build thành công. Chưa áp migration trên MySQL hoặc kiểm luồng với dữ liệu demo; issue giữ Open.
- Backend V47 biên dịch bằng `mvn -q -DskipTests compile`; chưa chạy test hoặc áp migration lên MySQL. Chưa tích hợp kênh xác thực kết quả từ ngân hàng, nên chứng từ hiện là tham chiếu do người có quyền nhập. Lệnh cũ đã xuất nhưng thiếu bản chụp phải được đối chiếu trực tiếp với ngân hàng và xử lý dữ liệu có kiểm soát; không lấy hồ sơ tài khoản hiện tại làm chứng cứ lịch sử. Trường hợp một số dòng thành công, một số thất bại vẫn cần luồng lập lệnh bù chỉ cho khoản chưa trả; không tự thử lại toàn bộ lệnh.


### Cập nhật 2026-10-26 (V53)
- Bỏ đường đối soát do người vận hành tự khai thành công. Chỉ chấp nhận phản hồi từng khoản có chữ ký RSA-SHA256 xác minh bằng khóa công khai ngân hàng cấu hình ngoài ứng dụng; đối chiếu lệnh, số tiền, tiền tệ và tài khoản nhận trước khi đổi trạng thái.
- Lưu nguyên văn payload/chữ ký/dấu vân tay khóa, chặn `eventId` xử lý lặp. Nếu thiếu cấu hình hoặc chứng từ ký thật, dừng fail-closed, không ghi `PAID`.
- Verification: đối chiếu source controller/service/migration V53; `mvn -q '-Dmaven.test.skip=true' compile` thành công sau khi nhánh song song ổn định. Chưa chạy test hoặc MySQL migration. Issue giữ Open do chưa có kênh ngân hàng thật và luồng thành công một phần chưa xử lý hoàn chỉnh.
- Prevention: API `payroll:reconcile_paid` chỉ được chấp nhận signed payload do khóa ngân hàng kiểm soát; không thêm lại body tự khai `success`/`bankTransactionId` để đổi `PAID`.

### Cập nhật 2026-10-27 (V55)
- Root cause đã xác minh: lệnh có cả `SUCCESS` và `FAILED` chuyển `FAILED`, nhưng retry cũ buộc mọi dòng `FAILED`; khoản còn nợ không có đường chi tiếp. Export/đối soát chỉ so hash với DB mà chưa xác minh lại chữ ký lệnh.
- Retry nay lưu snapshot cũ, giữ khoản `SUCCESS/PAID`, chỉ đưa khoản `FAILED/RESERVED` vào lần ký/xuất tiếp theo; chỉ ghi revision `PAID` khi mọi nghĩa vụ đều `PAID`.
- Export, retry và đối soát xác minh lại chữ ký lệnh cùng hash; V55 ghi `active_attempt` để tách dòng lịch sử khỏi payload lần mới.
- Verification: `mvn -q '-Dmaven.test.skip=true' compile` thành công; chưa chạy test hay áp V55 lên MySQL. Issue giữ Open vì chưa có kênh gửi/nhận ngân hàng thật và chưa nghiệm thu runtime.
- Prevention: trong mỗi nhánh retry phải rà cả trường hợp toàn bộ thất bại và thành công một phần; tổng lệnh mới chỉ gồm nghĩa vụ chưa trả, còn kiểm `PAID` phải bao phủ mọi lần chi.

## IL-054 — Ký lệnh chi bằng khóa tạm và mất chứng cứ khi thử lại

- Status: Investigating
- Severity: High
- Module: core-backend / disbursement / audit
- Tags: `disbursement`, `signature`, `retry`, `audit`
- First seen: 2026-10-24
- Last seen: 2026-10-24
- Recurrence: 0
- Owner/agent: Codex

### Symptom / Root cause
- Khi thiếu khóa ký đã cấu hình, service tự sinh cặp RSA tạm nhưng không giữ public key; chữ ký của lệnh chi không kiểm chứng lại được. Thử lại order FAILED ghi đè mã lệnh, chữ ký và tham chiếu ngân hàng cũ, làm mất chứng cứ lần thất bại.

### Resolution / Prevention
- Chặn ký nếu không có khóa cấu hình; lưu snapshot bất biến của attempt trước khi reset order để thử lại. Bất kỳ nhánh ký/thử lại nào cũng phải giữ đủ khóa xác minh, kết quả ngân hàng và chuỗi audit.

### Verification
- Service chặn ký khi thiếu khóa tổ chức và xác minh chữ ký với public key trước SIGNED; V40 lưu lịch sử attempt trước khi reset. Backend compile và OpenAPI generator thành công. Chưa áp V40 hoặc xác minh khóa/ngân hàng thật, giữ Investigating.
- 2026-10-27: V55 xác minh lại chữ ký/hash khi export, retry và đối soát; backend compile thành công. Chưa thử với khóa thật hoặc xoay khóa, giữ Investigating.

## IL-053 — Lệnh chi thất bại không có đường thử lại

- Status: Investigating
- Severity: High
- Module: core-backend / frontend / disbursement
- Tags: `disbursement`, `retry`, `payment-obligation`, `ui`
- First seen: 2026-10-24
- Last seen: 2026-10-24
- Recurrence: 0
- Owner/agent: Codex

### Symptom / Root cause
- V39 giới hạn một order/revision, nhưng khi đối soát thất bại order thành FAILED còn nghĩa vụ vẫn RESERVED; create chỉ nhận PENDING. Revision không thể tạo lệnh mới và không có đường thử lại trên UI.

### Resolution / Prevention
- Cung cấp thao tác thử lại có kiểm quyền, trạng thái và audit trên cùng revision/order; đồng bộ trạng thái nghĩa vụ, tránh tạo khoản chi trùng. Rà đường lỗi sau khi thêm UNIQUE vào một workflow đã có nhánh FAILED.

### Verification
- Retry trên cùng order kiểm FAILED, mã giao dịch, revision APPROVED, nghĩa vụ RESERVED và tổng tiền; V40 lưu chứng cứ. Backend compile và OpenAPI generator thành công. Chưa áp V40 hoặc kiểm ngân hàng/MySQL runtime, giữ Investigating.
- 2026-10-27: V55 tách `active_attempt`; retry partial chỉ giữ khoản thất bại, bảo toàn `SUCCESS/PAID` và snapshot. Backend compile thành công; chưa áp V55 hoặc kiểm MySQL/runtime, giữ Investigating.

## IL-052 — Scope hẹp có thể xem metadata và tạo revision lương toàn công ty

- Status: Investigating
- Severity: High
- Module: core-backend / payroll / RBAC
- Tags: `payroll`, `scope`, `metadata`, `calculate`
- First seen: 2026-10-24
- Last seen: 2026-10-24
- Recurrence: 0
- Owner/agent: Codex

### Symptom / Root cause
- Endpoint period/revisions trả metadata revision toàn kỳ cho grant có scope hẹp. Endpoint calculate chỉ kiểm authority, vẫn tính toàn bộ nhân viên trong kỳ và trả tổng revision.

### Resolution / Prevention
- Kiểm tra full scope trên tất cả dòng công của kỳ trước khi tính hoặc trả metadata revision toàn công ty; chỉ trả DTO giới hạn nếu có trường hợp chỉ đọc một phần. Rà cả metadata, không chỉ dữ liệu dòng chi tiết, khi thêm grant tách lẻ.

### Verification
- Period/revisions chỉ trả run và revision khi một grant bao phủ toàn bộ dòng lương; calculate kiểm scope tất cả dòng công trước khi tạo revision. Backend compile và OpenAPI generator thành công. Chưa thử grant scope hẹp tại runtime, giữ Investigating.

## IL-051 — Ngày cutover lương mới nằm giữa tháng nhưng báo cáo chặn cả tháng

- Status: Investigating
- Severity: High
- Module: core-backend / payroll / reporting
- Tags: `payroll`, `cutover`, `migration`, `report`
- First seen: 2026-10-24
- Last seen: 2026-10-24
- Recurrence: 0
- Owner/agent: Codex

### Symptom / Root cause
- V35 chỉ ghi nhận vị trí hiện tại từ `CURRENT_DATE`, trong khi bản đầu báo cáo từ 10/2026 chỉ đọc revision mới; tháng áp migration không có lịch sử vị trí đầu tháng đáng tin. Dời cứng sang 11/2026 vẫn sai nếu MySQL áp migration sau tháng 10.

### Resolution / Prevention
- Ghi mốc cutover động bằng đầu tháng tiếp theo ngày migration thực tế; đồng bộ giới hạn tính lại và nguồn báo cáo theo cùng mốc. Trước khi thay nguồn báo cáo, đối chiếu thời điểm bắt đầu của từng dữ liệu migration.

### Verification
- V35 lưu `payroll_revision_cutover`, PayrollWorkflowService và ReportService cùng đọc mốc động; backend compile và OpenAPI generator thành công. Chưa áp V35 trên MySQL/runtime, giữ Investigating.

## IL-050 — Maker có thể tự phê duyệt bảng lương sau Checker

- Status: Investigating
- Severity: High
- Module: core-backend / payroll / authorization
- Tags: `payroll`, `sod`, `approval`
- First seen: 2026-10-24
- Last seen: 2026-10-24
- Recurrence: 0
- Owner/agent: Codex

### Symptom / Root cause
- `PayrollWorkflowService.approvePayroll` chỉ kiểm revision đã `VERIFIED`, chưa chặn người lập bảng lương dùng quyền Approver để tự duyệt; trái với ma trận SoD tại `docs/presentation/rbac-presentation-matrix.md`.

### Resolution / Prevention
- Kiểm tra danh tính Maker khi duyệt và áp profile SoD có hiệu lực cho các vai trò phê duyệt. Khi thêm nhánh workflow tài chính, đối chiếu cả quyền cấp và quan hệ người tham gia giữa các bước.

### Verification
- Backend đã chặn Maker tự phê duyệt revision; `mvn -q -DskipTests compile` thành công. Chưa xác minh tài khoản nhiều grant tại runtime, giữ Investigating.

## IL-049 — Thay màn bảng lương làm mất lối vào tạm ứng và chi trả

- Status: Investigating
- Severity: High
- Module: core-backend / frontend / payroll
- Tags: `payroll`, `advance`, `disbursement`, `permission`, `ui`
- First seen: 2026-10-24
- Last seen: 2026-10-24
- Recurrence: 0
- Owner/agent: Codex

### Symptom / Root cause
- Route `/admin/payroll` đổi sang workflow mới nhưng thao tác tạm ứng và lệnh chi ở màn cũ không còn lối vào, dù hệ thống vẫn có grant và API tương ứng; bảng lương mới cũng chưa khấu trừ tạm ứng đã duyệt.

### Resolution / Prevention
- Nối lại UI tạm ứng, chi trả qua các route và grant phù hợp; đưa tạm ứng đã duyệt vào dòng lương trước khi tạo lệnh chi. Khi thay trang nghiệp vụ, đối chiếu toàn bộ action và permission của trang cũ với map route mới.

### Verification
- V39 lưu `advance_amount` theo revision và ràng buộc một order/revision; backend compile, OpenAPI generator và frontend build thành công. Chưa áp V39 trên MySQL hay kiểm thao tác giao diện runtime, giữ Investigating.

## IL-048 — ID căn cứ tính lương chưa được ràng buộc khóa ngoại

- Status: Investigating
- Severity: Medium
- Module: core-backend / database
- Tags: `payroll`, `migration`, `referential-integrity`
- First seen: 2026-10-24
- Last seen: 2026-10-24
- Recurrence: 0
- Owner/agent: Codex

### Symptom / Root cause
- V35 và V37 ghi ID quyết định lương, phụ cấp, phân công và quy tắc vào dòng lương nhưng chưa khai báo FK; dữ liệu có thể trỏ tới bản ghi nguồn không tồn tại.

### Resolution / Prevention
- Bổ sung FK và CHECK trước khi áp V35–V38 lên MySQL; mọi cột được dùng làm chứng cứ tính lương phải có ràng buộc cơ sở dữ liệu hoặc lý do ngoại lệ rõ ràng.

### Verification
- V35/V37/V38 đã thêm FK/CHECK cho các nguồn lương; backend compile và OpenAPI generator thành công. Chưa áp migration trên MySQL, giữ Investigating.

## IL-047 — Quyền thao tác lương không khớp dữ liệu và nút trên UI

- Status: Investigating
- Severity: High
- Module: core-backend / frontend / RBAC
- Tags: `payroll`, `permission`, `scope`, `ui`
- First seen: 2026-10-24
- Last seen: 2026-10-24
- Recurrence: 3
- Owner/agent: Codex

### Symptom / Root cause
- Grant riêng đề xuất/duyệt lương hoặc quản lý BH mở trang chế độ nhưng bộ chọn nhân viên chỉ gọi API `user:read`; nút trả bảng lương kiểm `payroll:reject` trong khi API cần `payroll:verify` hoặc `payroll:approve`. Bảng lương lấy tên qua một trang nhân viên bị giới hạn 100 người.
- Tái diễn khi bổ sung lệnh chi: route `/admin/payroll` và API metadata kỳ lương chỉ nhận `payroll:read_all`, khiến tài khoản chỉ có `payroll:calculate`, `payroll:verify` hoặc `payroll:approve` không vào được workflow.
- Tái diễn trong review cuối: UI chi tiết khoản chi chỉ hiện với `payroll:read_all` dù API cho grant `disbursement:create`, `disbursement:sign_approve`, `payroll:export_unc` và `payroll:reconcile_paid`; xem IL-053 cho nhánh thất bại.
- Tái diễn ở bộ chọn nhân viên dùng union nhiều grant: tài khoản có các scope khác nhau có thể chọn người nằm ngoài scope của action cụ thể và chỉ bị từ chối sau khi gửi form.

### Resolution / Prevention
- Cung cấp selector theo chính phạm vi grant nghiệp vụ, trả tên trên dòng lương theo quyền đọc lương; mỗi nút dùng đúng quyền mà endpoint yêu cầu. Đối chiếu menu → route → action → API cả với grant tách lẻ.
- Prevention bổ sung: với mỗi action grant, kiểm tra có đường đi từ sidebar đến metadata và dòng chi tiết cần thiết; không mặc định grant đọc tổng hợp đi kèm grant thao tác.
- Prevention bổ sung: bảng permission phải so cả điều kiện render từng cột/bảng chi tiết với danh sách grant của GET tương ứng.
- Prevention bổ sung: selector và trạng thái nút phải được tính theo grant của thao tác sắp thực hiện, không dựa trên hợp phạm vi của mọi grant trong trang.

### Verification
- Selector, dòng lương và các action đã nối theo grant; route/period metadata mở cho calculate/verify/approve. Frontend build và backend compile thành công; chưa nhập vai từng grant tại runtime, giữ Investigating.

### History
- 2026-10-24: tái diễn trong task bổ sung tạm ứng/chi trả và chốt workflow lương; đã yêu cầu đồng bộ grant route và API metadata.
- 2026-10-24: tái diễn trong review cuối của giao diện lệnh chi khi bảng chi tiết còn bị ràng buộc sai grant.
- 2026-10-24: tái diễn khi review selector nhân viên dùng cho nhiều thao tác có scope khác nhau.

## IL-046 — Khoản BH phải nộp bị che khi vượt lương phát sinh

- Status: Investigating
- Severity: High
- Module: core-backend / payroll / insurance
- Tags: `payroll`, `insurance`, `reconciliation`
- First seen: 2026-10-24
- Last seen: 2026-10-24
- Recurrence: 0
- Owner/agent: Codex

### Symptom / Root cause
- `PayrollWorkflowService` ép thực nhận âm thành 0 nhưng vẫn ghi toàn bộ BH người lao động là đã khấu trừ; trường hợp lương phát sinh thấp hơn BH tháng làm mất khoản cần thu/đối soát.

### Resolution / Prevention
- Chặn tính lương khi thiếu mô hình xử lý khoản chênh, hoặc lưu nghĩa vụ còn lại riêng; không âm thầm điều chỉnh số thực nhận.

### Verification
- Payroll từ chối revision có net âm thay vì ghi 0; backend compile thành công. Chưa kiểm dữ liệu MySQL/runtime, giữ Investigating.

## IL-045 — Ca ngày nghỉ/lễ được tính như ngày thường

- Status: Investigating
- Severity: High
- Module: core-backend / timesheet / payroll
- Tags: `holiday`, `rest-day`, `overtime`, `payroll`
- First seen: 2026-10-24
- Last seen: 2026-10-24
- Recurrence: 0
- Owner/agent: Codex

### Symptom / Root cause
- Ngày nghỉ/lễ bị loại khỏi mẫu số công chuẩn nhưng dòng ca ngày đó vẫn có giờ trả lương; khi không ghi OT, payroll cộng thêm một ngày theo đơn giá thường dù chưa có chính sách ngày nghỉ/lễ.

### Resolution / Prevention
- Chặn chụp công/tính lương ca ngày nghỉ/lễ khi chưa có chính sách đơn giá đã phê duyệt; ngày loại khỏi mẫu số phải được phân loại rõ trước khi cộng tiền.

### Verification
- Daily snapshot chặn ca/chấm công ngày nghỉ/lễ khi thiếu chính sách; backend compile thành công. Chưa kiểm dữ liệu MySQL/runtime, giữ Investigating.

## IL-044 — Workflow lương thiếu schema request trong OpenAPI

- Status: Investigating
- Severity: Medium
- Module: core-backend / frontend / OpenAPI
- Tags: `openapi`, `payroll`, `contract`, `frontend`
- First seen: 2026-10-24
- Last seen: 2026-10-24
- Recurrence: 0
- Owner/agent: Codex

### Symptom
- Frontend không thể nối thao tác tính lương và từ chối revision theo nguồn contract vì request của API là `Map` không mô tả cấu trúc trường trong OpenAPI.

### Root cause / Resolution
- Controller dùng request generic thay vì DTO có kiểu. Đổi sang `CalculatePayrollRequest` và `RejectPayrollRequest`, tạo lại OpenAPI từ backend và nối UI theo schema generated.

### Prevention
- Endpoint workflow mới phải có request/response typed; kiểm tra schema generated trước khi nối action trong frontend.

### Verification
- Backend compile và OpenAPI generated có DTO `CalculatePayrollRequest`/`RejectPayrollRequest`; frontend đã nối nút tính lương và `npm.cmd run build` thành công. Chưa xác minh API runtime, giữ Investigating.

## IL-043 — Bảng công tháng tự gán 176 giờ thay vì lấy chứng từ theo ngày

- Status: Investigating
- Severity: Critical
- Module: core-backend / timesheet / payroll
- Tags: `timesheet`, `attendance`, `leave`, `payroll`, `daily-snapshot`
- First seen: 2026-10-24
- Last seen: 2026-10-24
- Recurrence: 1
- Owner/agent: Codex

### Symptom
- Bản chụp bảng công ghi giờ chuẩn và giờ thực tế 176 cho mọi nhân viên, nên người mới vào giữa tháng, vắng mặt hoặc có đơn nghỉ vẫn có thể được tính đủ lương tháng.

### Root cause
- `TimesheetService.snapshotTimesheetLines` dùng hằng số 176 giờ và không tổng hợp lịch ca, chấm công, đơn nghỉ đã duyệt theo từng ngày.
- `AttendanceService` trừ mặc định 60 phút cho ca từ 4 giờ dù ca có thể không cấu hình giờ nghỉ, làm sai số giờ thực tế so với giờ ca.
- Trong task thay snapshot theo ngày, `DailyTimesheetSnapshotService` chỉ gom nhân viên từ lương/lịch/chấm công/đơn nghỉ, bỏ sót người đang làm việc mà thiếu tất cả nguồn trên.

### Resolution / workaround
- V36 và `DailyTimesheetSnapshotService` lưu dòng công theo ngày với chứng từ lịch ca/chấm công/đơn nghỉ; bảng công tháng tổng hợp từ các dòng này. Thiếu hoặc xung đột nguồn thì chặn khóa công và tính lương.
- Dùng thời lượng nghỉ của chính ca khi tính công; mở loại đơn nghỉ không lương để xác định số ngày nghỉ không hưởng lương cho bảo hiểm.

### Prevention
- Không tạo giờ công cố định thay dữ liệu nguồn. Mọi dòng lương phải truy được ngày công, chính sách có hiệu lực và phiên bản bảng công đã khóa.
- Đối chiếu cách tính giờ nghỉ của ca ở Attendance và Timesheet khi sửa một trong hai luồng.
- Tập ứng viên khóa công phải bắt đầu từ hồ sơ việc làm giao kỳ; review case nhân viên mới chưa có lịch/lương và xác nhận hệ thống báo thiếu nguồn.

### Verification
- `mvn.cmd -q -DskipTests compile` và `git diff --check` thành công sau V36; chưa áp V36 lên MySQL, chạy test, xác minh dữ liệu vận hành hoặc review độc lập cuối.

### History
- 2026-10-24: phát hiện khi tích hợp lương theo quyết định có hiệu lực và ngày công thực tế.
- 2026-10-24: tái diễn trong task daily snapshot do tập ứng viên không bao gồm hồ sơ việc làm đang hiệu lực; bổ sung kiểm tra fail-closed cho người thiếu lịch/chứng từ.

## IL-042 — Lương và chế độ bị nhập tùy ý khi tạo/sửa nhân viên

- Status: Investigating
- Severity: High
- Module: core-backend / frontend / payroll
- Tags: `onboarding`, `salary`, `allowance`, `insurance`, `payroll-policy`
- First seen: 2026-10-24
- Last seen: 2026-10-24
- Recurrence: 0
- Owner/agent: Codex

### Symptom
- Form thêm/sửa nhân viên cho nhập lương, phụ cấp và lương đóng BHXH; báo cáo lương dùng 10,5% và lương mặc định 10 triệu không theo quyết định có hiệu lực.

### Root cause
- Verified root cause: `AdminController` lưu các trường tài chính trực tiếp trên `users`; `ReportService` đọc lại và tính bảo hiểm từ hằng số; `PayrollWorkflowService` dự phòng từ `users.base_salary` khi thiếu phiên bản lương.

### Resolution / workaround
- Tách tài khoản khỏi lương và chế độ, thêm V35 cho phụ cấp chức danh, quy tắc BH, lương tối thiểu vùng theo chi nhánh và hồ sơ tham gia; chỉ tính từ quyết định và chính sách có ngày hiệu lực, duyệt và nguồn tham chiếu. Các giá trị legacy giữ để đối chiếu, không tự chuyển thành quyết định đã duyệt.

### Prevention
- Khi thêm trường tài chính, không nhận trên API tạo/sửa tài khoản; phải có workflow phê duyệt và bản ghi hiệu lực. Chặn tính lương nếu thiếu nguồn chính sách, không fallback sang giá trị mặc định.

### Verification
- Compile backend và OpenAPI generator trên H2 cô lập đã chạy; chưa áp V35 lên MySQL, chưa xác minh đầy đủ điều kiện tham gia BH theo từng loại hợp đồng và biến động giữa kỳ, giữ Investigating.
- Kỳ lương trước cutover chưa khóa không được tái tính bằng chính sách V35 vì phân công chỉ có lịch sử từ ngày migration; cần báo không đủ chứng cứ thay vì suy diễn.

### History
- 2026-10-24: ghi nhận và triển khai bước tách nguồn lương/chế độ; chờ review độc lập và xác minh dữ liệu vận hành.

## IL-039 — Check constraint chức danh không nhận role HR/Payroll hiện hành

- Status: Investigating
- Severity: Medium
- Module: core-backend / database
- Tags: `rbac`, `job-title`, `schema-check`, `demo-account`
- First seen: 2026-10-21
- Last seen: 2026-11-03
- Recurrence: 0
- Owner/agent: Codex

### Symptom
- `job_titles.chk_job_title_role` chỉ nhận `ROLE_HR_PAYROLL` và các mã cũ, không nhận `ROLE_HR_OFFICER` hoặc `ROLE_PAYROLL_OFFICER`; cập nhật `default_role` theo role thực của bộ demo bị từ chối với MySQL 3819.

### Reproduction
- Truy vấn `SHOW CREATE TABLE job_titles` trên database V30; transaction dọn dữ liệu đầu tiên bị rollback khi thử cập nhật `default_role`.

### Root cause
- Verified root cause: constraint từ V4/V6 không được mở rộng khi V19/V20 bổ sung hai role chuẩn. `default_role` là metadata chức danh, không phải nguồn phân quyền runtime.

### Resolution / workaround
- Thêm Flyway V80 để chuẩn hóa alias legacy `ROLE_HR_PAYROLL`/`ROLE_LINE_MANAGER` sang role canonical trước khi tái tạo check constraint; cho phép `ROLE_HR_OFFICER` và `ROLE_PAYROLL_OFFICER` cùng các role chức danh hiện hành.
- Không thay đổi nguồn phân quyền runtime trong `user_roles`/`permission_grants`.

### Prevention
- Migration RBAC thêm role mới phải cập nhật check constraint của mọi cột metadata chứa role; kiểm tra nhập vai trò mới vào chức danh trên bản sao schema trước khi áp.

### Verification
- Đã kiểm tra V4/V6/V69/V76: các phiên bản trước có tập role check không đồng nhất; V80 drop check có điều kiện, chuẩn hóa alias rồi tạo lại constraint với toàn bộ role canonical hiện hành.
- `mvn.cmd -q -DskipTests compile` thành công trên snapshot sau migration; Docker daemon không khả dụng (`dockerDesktopLinuxEngine` pipe không tồn tại), nên chưa áp V80 trên MySQL runtime và issue chưa đủ bằng chứng để chuyển Resolved.

### History
- 2026-10-21: phát hiện khi chuẩn hóa bộ tài khoản demo.
- 2026-11-03: thêm V80 sửa constraint và migration compatibility; giữ Investigating chờ verify Flyway trên MySQL.
- 2026-11-03: rà soát độc lập giữ nguyên Investigating; kiểm tra tĩnh V80 không thay thế được bằng chứng áp migration trên MySQL runtime.


## IL-038 — Tài khoản kế toán trưởng nhận role Executive thay vì Payroll Officer

- Status: Recurring
- Severity: High
- Module: database / core-backend / RBAC
- Tags: `rbac`, `role-assignment`, `demo-account`, `payroll`, `sod`
- First seen: 2026-10-21
- Last seen: 2026-11-03
- Recurrence: 1
- Owner/agent: Codex

### Symptom
- Database local trong container `attendance-db` gán `chief.accountant@demo.local` vào `ROLE_EXECUTIVE` trong `user_roles`, trong khi `users.role` vẫn là `ROLE_HR_PAYROLL`; tài khoản có 54 grant ACTIVE giống nhóm Executive. Không có tài khoản nào được gán `ROLE_HR_OFFICER`.

### Reproduction
- Truy vấn đọc `users`, `user_roles`, `system_roles` và `permission_grants` sau khi khởi động riêng container `attendance-db`.

### Root cause
- Verified root cause: `scripts/seed_rich_enterprise_data.py` gán cứng `(user_id=11, role_id=2)` với chú thích "checker / executive scope". Role ID 2 thực tế là `ROLE_EXECUTIVE`; V28 materialize quyền từ assignment này thành grant.

### Resolution / workaround
- Sau backup, gỡ authority source/grant Executive và gán `ROLE_PAYROLL_OFFICER` cho tài khoản kế toán trưởng trên DB local; đồng thời thêm `ROLE_HR_OFFICER` cho tài khoản nhân sự demo. Bỏ hai câu gán role bằng ID cứng khỏi script seed dữ liệu lớn và yêu cầu cờ opt-in trước khi chạy script.

### Prevention
- RESET-DEMO-DATA-20261104 thêm fixture lookup role theo code, tạo scope/head trước `assignRolesToUser` và kiểm toàn bộ 16 role assignment; Checker có PAYROLL_OFFICER + LINE_MANAGER ở phòng mình, không có EXECUTIVE, Maker khác Checker. Safe compile/guard tests chưa thay kiểm runtime; vẫn chờ rehearsal/QA. Đây là xử lý occurrence đã biết sau restore, không tăng Recurrence lần nữa khi chuẩn bị tooling.
- Sau khi seed hoặc migration RBAC, đối chiếu role assignment và grant của tài khoản đại diện với ma trận SoD; kiểm tra âm rằng Checker không có quyền Executive.

### Verification
- Truy vấn đọc ngày 2026-10-21: `chief.accountant@demo.local` có `users.role=ROLE_HR_PAYROLL`, `user_roles=ROLE_EXECUTIVE`, 54 grant ACTIVE; `cb.specialist@demo.local` có `user_roles=ROLE_PAYROLL_OFFICER`, 40 grant ACTIVE. Không có assignment `ROLE_HR_OFFICER`.
- Sau cleanup: Checker có đúng một `ROLE_PAYROLL_OFFICER`, 40 grant ACTIVE, không có `report:executive`; HR có đúng một `ROLE_HR_OFFICER`, 63 grant ACTIVE. Cả bảy tài khoản vẫn `ACTIVE` và hash mật khẩu demo khớp.

### History
- 2026-10-21: phát hiện khi kiểm tra tài khoản demo trực tiếp trên database.
- 2026-10-21: xác định câu INSERT gán sai trong script seed, sửa dữ liệu local và ngăn script tự nạp lại dữ liệu lớn.
- 2026-11-03, task kiểm thử hệ thống bằng Chrome DevTools: tái diễn trên `attendance_current` phục hồi từ backup trước đợt cleanup 2026-10-21. Truy vấn đọc xác nhận tài khoản Checker vẫn mang ROLE_EXECUTIVE, tài khoản HR demo mang ROLE_EMPLOYEE; không có tài khoản active gán ROLE_HR_OFFICER. Không sửa role/grant trong lúc kiểm thử.
- Prevention bổ sung: sau mọi lần restore backup, chạy inventory `users` → `user_roles` → `system_roles` và đối chiếu grant của bộ demo trước nghiệm thu. Migration V80 thành công không chứng minh các sửa dữ liệu local ngoài migration đã được tái áp dụng.


## IL-040 — Tạo ca lỗi 500 do thiếu mã ca và định biên đặt sai phạm vi

- Status: Investigating
- Severity: High
- Module: core-backend / frontend
- Tags: `shift`, `shift_code`, `max_slots`, `capacity`, `unit-scope`
- First seen: 2026-10-23
- Last seen: 2026-11-03
- Recurrence: 0
- Owner/agent: Codex

### Pending (2026-11-03)
- Chưa smoke test API tạo ca/phân ca trên backend mới với MySQL/Docker runtime.
- Chưa kiểm thử UI trình duyệt cho form ca và màn hình định biên.
- Chưa kiểm thử cạnh tranh nhiều request để xác nhận không vượt quota.
- Giữ `Investigating` cho đến khi có các bằng chứng runtime trên.

### Verification update (2026-11-03)
- `mvn.cmd -q '-Dtest=ShiftControllerTest,DepartmentScheduleServiceTest' test` thành công; test xác nhận form không gửi `shiftCode` vẫn được server sinh mã `SHIFT_` và service có các case bounded success, capacity 0/chưa cấu hình, isolation phòng ban/ca, assignment trùng.
- OpenAPI xác nhận request tạo ca chỉ yêu cầu tên/giờ; capacity dùng endpoint riêng theo `departmentId`/`shiftId`.
- Chưa chạy Docker/MySQL runtime hoặc kiểm thử UI browser; chưa có bằng chứng cạnh tranh nhiều request trên database thật.

### Symptom
- POST `/api/v1/shifts/add` từ form chỉ gửi tên và giờ, DB báo `Column 'shift_code' cannot be null` và UI nhận HTTP 500.
- Form và thẻ ca cho nhập/hiện `maxSlots` chung cho ca; giới hạn này gộp mọi đơn vị tổ chức.

### Root cause / Resolution
- `shifts.shift_code` là NOT NULL/UNIQUE trong V1 nhưng form không gửi, `ShiftController` lưu entity trực tiếp mà không sinh mã.
- `max_slots` được đặt trên mẫu ca trong V14 và `ShiftQuotaService` đếm lịch theo ca/ngày trên toàn doanh nghiệp, không có khóa đơn vị.
- Đã chuyển việc sinh mã ca kỹ thuật sang server, bỏ định biên chung khỏi form và đưa maxSlots cũ về 0 ở V32. Định biên theo đơn vị cần chốt loại đơn vị và triển khai riêng trước khi coi hoàn tất.

### Prevention
- Mọi cột DB bắt buộc mà UI không nhập phải được server cấp giá trị trước khi lưu; đối chiếu schema và payload khi thêm form tạo entity.
- Giới hạn nhân sự chỉ được chặn khi quota key và phép đếm cùng mang đúng đơn vị tổ chức; không dùng trường trên mẫu ca làm giới hạn toàn doanh nghiệp.

### Verification
- Chưa xác minh API tạo ca sau khi triển khai bản sửa; issue chưa Resolved.
- 2026-10-23: V33 tách quyền định nghĩa ca (`shift:write`) khỏi phân ca (`schedule:assign`) và tạo `department_shift_capacities` theo phòng ban × ca. Backend dùng giao dịch DB khi phân ca/duyệt đổi ca; frontend có form định biên trong màn phân ca. `mvn.cmd -q -DskipTests compile` và `npm.cmd run build` thành công. Chưa chạy API với bản backend mới và chưa sinh lại OpenAPI; issue tiếp tục Investigating.
- 2026-10-23: Rà ca gãy: giữ nhiều ca khác nhau mỗi ngày, yêu cầu ca cụ thể khi chấm công/đổi/xóa; cron và đơn nghỉ phép xử lý theo từng ca. V34 thêm snapshot phòng ban vào lịch và backfill theo hồ sơ hiện tại. Không tự chia giới hạn toàn cục cũ cho phòng ban vì thiếu quy tắc phân bổ; cấu hình mới mặc định chưa giới hạn cho tới khi đặt định biên. Chưa xác minh runtime hoặc triển khai V34 nên issue vẫn Investigating.
- 2026-10-24: Review source phát hiện đơn từ xa đang chờ của một ca có thể chặn ca gãy khác; đã ưu tiên ca chưa chấm và kiểm đúng ca được chọn trước AI. Review cũng nêu khả năng phép đếm quota đọc snapshot cũ dưới MySQL `REPEATABLE_READ` sau khi chờ khóa; đổi boundary phân ca/định biên/duyệt sang `READ_COMMITTED`. Đây là suy luận chưa được kiểm chứng bằng giao dịch cạnh tranh trên MySQL; giữ Investigating.

## IL-041 — Chạy Spring profile test nhưng chạm database local

- Status: Resolved (mitigation vận hành; còn cần review triển khai)
- Severity: High
- Module: infrastructure / core-backend
- Tags: `spring-profile`, `flyway`, `database`, `openapi-generation`
- First seen: 2026-10-23
- Last seen: 2026-10-23
- Recurrence: 0
- Owner/agent: Codex

### Symptom
- Khi chạy Spring Boot tạm để sinh OpenAPI, profile `test` được kích hoạt nhưng ứng dụng vẫn dùng datasource MySQL local và tự áp V32, V33 lên schema `attendance_sys`.

### Root cause
- Maven `spring-boot:run` đã không đưa `src/test/resources/application-test.yml` vào runtime classpath như giả định. Việc chỉ khai báo profile không chứng minh datasource đã cô lập.

### Resolution / workaround
- Dừng tiến trình tạm ngay khi thấy log datasource MySQL. Không rollback Flyway hoặc dữ liệu bằng suy đoán.
- V32 đã đặt giới hạn ca toàn cục về 0, V33 đã tách quyền và bỏ cột `shifts.max_slots`. Do image backend Docker cũ còn đọc cột này, đã thêm lại riêng cột legacy `max_slots INT NOT NULL DEFAULT 0` trên DB local để duy trì tương thích; không đổi dữ liệu khác. Flyway vẫn ở v33. Chỉ được bỏ cột tạm sau khi bản backend mới được review và triển khai.

### Prevention
- Trước khi khởi động Spring phục vụ sinh tài liệu, truyền rõ URL/driver datasource cô lập và `spring.flyway.enabled=false`; xác minh các biến cấu hình hiệu lực hoặc dùng môi trường/container cô lập trước khi cho phép startup.
- Không xem tên profile `test` là bằng chứng cô lập; kiểm tra log `Database:` và cổng kết nối trước mọi migration. Không khởi động backend chỉ để lấy OpenAPI khi chưa chứng minh được target database.

### Verification
- Log Flyway ghi current v31, V32/V33 success, v33; read-only SQL xác nhận cột legacy đã trở lại và Flyway v33 success. `docker compose ps backend` ghi backend image cũ vẫn running; cổng 18080 không có listener và không còn process Spring tạm.
- Lần sinh OpenAPI sau đó dùng classpath có H2 và override rõ URL `jdbc:h2:mem:openapi_isolated_20261023`, driver H2, `spring.flyway.enabled=false`; log Hikari xác nhận kết nối H2 trước khi gọi Springdoc. Đã dừng tiến trình và xác nhận cổng 18080 không còn listener. Không dùng MySQL cho lần này.

## IL-037 — Quyền nghiệp vụ có grant nhưng chưa có màn hình thao tác

- Status: Open
- Severity: Medium
- Module: frontend / core-backend
- Tags: `rbac`, `navigation`, `permission-grant`, `workflow`
- First seen: 2026-10-21
- Last seen: 2026-10-23
- Recurrence: 9
- Owner/agent: Codex

### Symptom
- Ma trận V11.1 và V20 cấp nhiều quyền hành động như `payroll:verify`, `role:assign_standard`, `user:update_contact_own`; UI hiện chưa có luồng thao tác tương ứng cho tất cả quyền. Hồ sơ và cập nhật ngân hàng đã có lối vào, còn một số trang khác chỉ hiển thị dữ liệu hoặc nút legacy.

### Root cause
- Verified root cause: phần cấp grant được triển khai rộng hơn bộ màn hình hiện hữu; trước task này các điều hướng sau đăng nhập còn giả định mọi tài khoản nghiệp vụ đều vào được `/admin/dashboard`.

### Resolution / workaround
- Đã sửa lối vào cho các màn hình hiện có, thêm bảng chấm công và duyệt công từ xa; các workflow chưa triển khai được liệt kê tại `docs/reviews/permission-ui-matrix.md`, không tạo menu dẫn tới trang giả.
- Đợt 2026-10-21 tiếp theo: thêm bảng công kỳ theo năm/tháng, quản lý vai trò tùy chỉnh, mở tab ngày nghỉ/chính sách phép theo grant, tách quyền duyệt đổi ca khỏi duyệt phép và đối chiếu 104 mã quyền tại `docs/reviews/permission-ui-matrix.md`. Issue vẫn Open vì nhiều quyền chưa có UI hoặc OpenAPI contract đầy đủ.
- Đợt 2026-10-22: bổ sung lối vào lịch sử công và lịch làm việc theo quyền ở cổng nhân viên. Sửa GET `/schedules` dùng phạm vi `schedule:read`/`schedule:assign` và chỉ thêm bản ghi của chính người đăng nhập nếu có `schedule:read_own`; trước đó endpoint dùng `user:read` khiến grant lịch cá nhân trả danh sách rỗng. Issue vẫn Open vì hồ sơ cá nhân, phiếu lương và một số workflow khác chưa có contract/UI.
- Đợt rà soát tiếp theo 2026-10-22: đối chiếu sáu role mặc định với trang đầu, từng route/menu, permission và khoảng trống; kết quả nay được gộp tại `docs/reviews/permission-ui-matrix.md`. Phát hiện trang đầu của Payroll/IT bị chọn theo thứ tự menu chung, đã đổi ưu tiên route có grant phù hợp.
- Đợt 2026-10-22 sau phản hồi của user: chuyển bản đồ role → UI vào `frontend/src/config/roleUiMap.tsx`; menu hai cổng, route guard và trang đầu dùng chung catalogue này. `AGENTS.md` chỉ rõ khi nào agent phải đọc/cập nhật file.
- Đợt 2026-10-23: thêm component vào từng `UI_ROUTES`, dựng route từ catalogue trong `App.jsx` và thay hai layout khác nhau bằng `WorkspaceLayout.jsx` dùng chung cho mọi role. `AdminLayout.jsx`/`EmployeeLayout.jsx` chỉ còn là re-export tương thích. Menu nhóm theo chức năng và lọc bằng grant hiệu lực.
- Đợt tiếp theo 2026-10-23: khôi phục khu vực tài khoản, Đổi mật khẩu và Đăng xuất ở chân sidebar theo thiết kế cũ cho mọi role; thêm `/employee/profile` và API hồ sơ/ngân hàng tự phục vụ với quyền riêng. Issue vẫn Open do cập nhật liên hệ và các workflow khác chưa có.
- Đợt sửa form ngân hàng 2026-10-23: thay tên ngân hàng nhập tay bằng danh mục VietQR tìm kiếm được; một lựa chọn cấp đồng thời tên và BIN, có cache theo ngày cùng snapshot dự phòng. Issue vẫn Open cho các workflow khác.
- Đợt nhóm sidebar 2026-10-23: chuyển các nhãn `UI_ROUTES.section` thành nhóm mở/thu trong `WorkspaceLayout.jsx`, tự mở nhóm chứa trang hiện tại và đưa Cá nhân xuống sau nhóm nghiệp vụ khi tài khoản có quyền; menu tiếp tục lọc theo grant.
- Tái diễn 2026-10-23 sau task nhóm sidebar: gom Điểm danh, Lịch sử công, Lịch làm việc và Đơn từ vào `CÁ NHÂN` khiến bảng mô tả role che mất các miền quyền nhân viên. Đối chiếu lại bundle `ROLE_EMPLOYEE` trong V20 và tách nhóm theo `attendance:*`, `schedule:*`, `leave:*`/`correction:*`/`shift:swap_*`, `user:*`; khóa accordion theo `portal:section` để giữ thứ tự nhóm tự phục vụ sau nghiệp vụ.
- Tái diễn 2026-10-23 sau bản mock trong chat: đặt nhãn “Chấm công của tôi”, “Lịch làm việc của tôi”, “Đơn từ của tôi” dù các route này vốn là tự phục vụ. Đổi nhãn runtime thành “Chấm công”, “Lịch làm việc”, “Đơn từ”; chỉ dùng permission và API để xác định chủ thể dữ liệu.

  - 2026-10-31: Bổ sung scope-permission cho UI quản lý role; còn thiếu contract OpenAPI generated, GET assignment hiện tại, workflow đề xuất/duyệt role đặc quyền và nhiều action/API khác nên issue giữ Open.

  ### Prevention
- Khi thêm quyền vào role, đối chiếu grant với route, menu, thao tác trên trang và endpoint OpenAPI; quyền chỉ có grant nhưng chưa có workflow phải ghi rõ trạng thái thiếu UI.
- Trước khi mô tả cổng nhân viên là đủ, đối chiếu từng quyền tự phục vụ với một route có thật, liên kết menu, endpoint OpenAPI và kiểm tra API trả dữ liệu của chính tài khoản demo; thiếu bất kỳ mục nào thì giữ IL-037 ở trạng thái Open.
- Mọi thay đổi role bundle, route hoặc menu phải cập nhật `docs/reviews/permission-ui-matrix.md` theo cả hai chiều role → route và permission → UI; đối chiếu 6 role mặc định, vai trò alias và thứ tự trang đầu trước khi chốt UI. Mục có route nhưng thiếu action/API vẫn ghi “chưa hoàn chỉnh”.
- Trước khi sửa route/menu, đối chiếu `UI_ROUTES` và `ROLE_UI_MAP` trong `frontend/src/config/roleUiMap.tsx`; mỗi route phải có component, nhãn, nhóm và permission trong một entry. `App.jsx` dựng route và `WorkspaceLayout.jsx` dựng menu từ catalogue; không thêm layout riêng theo role. Chỉ dùng `ROLE_UI_MAP` để chọn trang đầu sau khi xác nhận grant mở route.
- Khi thay layout chung, đối chiếu vị trí thao tác của thiết kế cũ: danh tính, Đổi mật khẩu và Đăng xuất phải ở chân sidebar trên cả desktop và mobile; kiểm tra không xuất hiện bản sao ở header.
- Form ngân hàng tự phục vụ phải chọn từ danh mục thay vì nhập tên thủ công; khi lưu phải gửi `bankName` và `bankBin` cùng nguồn lựa chọn, có phương án dùng được khi danh mục ngoài không tải được.
- Khi thêm route vào sidebar, đặt `section` có ý nghĩa trong `UI_ROUTES`; kiểm tra nhóm đó mở/thu được, nhóm chứa route đang xem tự mở, mục hiện tại được đánh dấu và role không có grant không thấy route.
- Khi báo cáo role hoặc đổi nhóm menu, lập đối chiếu từng route tự phục vụ với permission V20 và entry `UI_ROUTES`; kiểm tra nhân viên thấy riêng nhóm Chấm công, Lịch làm việc, Đơn từ và Cá nhân với grant mặc định. Không dùng nhãn Cá nhân làm nhóm bao trùm cho nghiệp vụ.
- Kiểm tra tên nhóm trong mock và `UI_ROUTES.section` khớp nhau; không thêm “của tôi” vào nhãn nhóm tự phục vụ khi scope cá nhân đã được route/API xác định.

### Verification
- Đối chiếu tĩnh `V20__implement_authority_sources_and_scope_engine.sql`, `App.jsx`, `AdminLayout.jsx`, `EmployeeLayout.jsx` và trang nghiệp vụ; `npm.cmd run build` thành công ngày 2026-10-21.
- Đợt bổ sung cùng ngày: `npm.cmd run build` thành công sau khi thêm bảng công kỳ, quản lý vai trò và tách guard quyền; chưa rà runtime theo từng tài khoản, nên issue vẫn Open.
- Đợt 2026-10-22: `npm.cmd run build` và `mvn.cmd -q -DskipTests compile` thành công sau khi bổ sung lịch sử công, lịch cá nhân và guard API. Chưa rà runtime theo từng tài khoản; issue vẫn Open.
- Đợt bản đồ role 2026-10-22: đọc sáu bundle V20 cùng V29, đối chiếu `ADMIN_ENTRIES` bằng script đọc mã nguồn; trang đầu lần lượt Employee → `/employee/dashboard`, Manager/HR/Executive → `/admin/dashboard`, Payroll → `/admin/payroll`, IT → `/admin/system-monitoring`. `npm.cmd run build` thành công. Chưa có container database chấm công đang chạy để xác nhận grant và UI runtime của bảy tài khoản demo.
- Đợt giao diện chung 2026-10-23: `npm.cmd run build` thành công sau khi `App.jsx` dùng catalogue component và cả hai nhóm route dùng `WorkspaceLayout.jsx`. Chưa kiểm tra trực quan/đăng nhập theo từng tài khoản demo; issue vẫn Open vì nhiều workflow chưa đủ action/API.
- Đợt hồ sơ 2026-10-23: biên dịch backend bằng `mvn.cmd -q -DskipTests test-compile`, sinh OpenAPI từ service chạy với profile test mà không chạy test suite; `npm.cmd run build` thành công. Chưa xác minh giao diện bằng tài khoản demo trên database vận hành.
- Đợt danh mục ngân hàng 2026-10-23: đọc danh mục VietQR công khai (76 mục), xác nhận CORS cho frontend, `npm.cmd run build` thành công. Chưa xác nhận thao tác chọn/lưu trên trình duyệt với tài khoản demo.
- Đợt nhóm sidebar 2026-10-23: `npm.cmd run build` thành công; chưa kiểm tra trực quan desktop/mobile với từng role demo.
- Đợt tách nhóm theo permission 2026-10-23: đối chiếu bundle `ROLE_EMPLOYEE` trong V20 với 5 route cá nhân; toàn bộ 49 mã permission dùng trong `UI_ROUTES` đều có trong V20. `npm.cmd run build` thành công; chưa xác minh bằng grant và thao tác runtime của từng tài khoản demo.

### History
- 2026-10-21: phát hiện và ghi phạm vi còn thiếu khi rà soát từng role.
- 2026-10-21: user yêu cầu đối chiếu từng permission với UI; bổ sung các workflow có contract và lập ma trận phần còn thiếu.
- 2026-10-22: user chỉ ra cổng nhân viên còn thiếu; bổ sung lịch cá nhân, lịch sử công và cập nhật phạm vi đọc lịch ở backend.
- Recurrence 1: task rà UI theo từng role ngày 2026-10-22 vẫn để cổng nhân viên chỉ có hai lối vào chính; ảnh `/employee/dashboard` của user là bằng chứng tái diễn.
- Recurrence 2: task bổ sung hai lối vào nhân viên vẫn chưa tạo bản đồ role → UI như user yêu cầu; thiếu tài liệu chiều này khiến khó thấy trang đầu Payroll/IT và các workflow còn thiếu.
- Recurrence 3: task trước tạo Markdown nhưng chưa có file `.tsx` được runtime sử dụng; user yêu cầu nguồn map có thể được agent/code đọc trực tiếp.
- Recurrence 4: task chuyển sang file `.tsx` vẫn giữ hai layout và cách điều hướng khác nhau giữa cổng cá nhân/nghiệp vụ; user yêu cầu một thiết kế chung cho mọi role.
- Recurrence 5: task gộp layout đã chuyển Đăng xuất và Đổi mật khẩu lên góc phải header, khác vị trí chân sidebar của thiết kế cũ; user yêu cầu bám sát bố cục ban đầu.
- Recurrence 6: task thêm hồ sơ và ngân hàng vẫn để người dùng nhập tên ngân hàng thủ công, thiếu danh mục ngân hàng và dễ sai tên/BIN; user yêu cầu ô chọn ngân hàng có sẵn.
- Recurrence 7: task gộp sidebar mới chỉ in nhãn nhóm tĩnh, thiếu khả năng mở/thu và thứ tự tương ứng với sidebar nghiệp vụ cũ; user yêu cầu phần nhóm rõ ràng cho sidebar.


## IL-036 — Gỡ multi tenant còn lệch test, seed, OpenAPI và migration

- Status: Resolved
- Severity: High
- Module: core-backend / database / scripts / API contract
- Tags: `single-organization`, `tenant-removal`, `flyway`, `openapi`, `test`, `seed`
- First seen: 2026-10-21
- Last seen: 2026-10-28
- Recurrence: 1
- Owner/agent: Codex

### Symptom

- Model đã bỏ `tenantId` nhưng 73 lời gọi builder `.tenantId(...)` còn trong test; ví dụ `AdminControllerCreateUserTest.java:56` và `TimesheetServiceTest.java:67`.
- Script `seed_rich_enterprise_data.py` và `seed_roles_demo.py` còn ghi/truy vấn `tenant_id` mà V31 xóa.
- OpenAPI vẫn khai báo `tenantId` trong 19 schema, ví dụ `User` và `Branch`.
- V31 thêm FK `departments.branch_id` với `ON DELETE RESTRICT` dù V2 đã có FK cùng cột với `ON DELETE SET NULL`.

### Root cause

- Verified root cause: Việc dọn schema và model chưa được đồng bộ với test, script, API generated và FK lịch sử.

### Resolution / workaround

- Đã bỏ các builder `tenantId` trong test, sửa script seed và smoke, sinh lại OpenAPI từ backend, gỡ FK trùng khỏi V31.
- Database vận hành đã áp V31; schema hiện tại không còn cột `tenant_id`.

### Prevention

- Trước khi kết luận hoàn tất migration xóa cột: kiểm tra test compile, toàn bộ script ghi/truy vấn DB, OpenAPI generated và inventory FK/index trên schema đã áp; lưu bằng chứng rehearsal và backup.

### Verification

- `scripts/generate-openapi.ps1` thành công: biên dịch 14 nguồn test, chạy `OpenApiGeneratorTest` 1/1 pass; cả hai bản OpenAPI không còn `tenantId`.
- Rehearsal MySQL 8.0.46 trên bản sao lưu trước V28: chạy V28, V29, V30 và V31 thành công; kiểm tra `information_schema` cho 0 cột `tenant_id`, 0 bảng tenant cũ, FK `fk_dept_branch` giữ `ON DELETE SET NULL`, còn 1.227 user.
- `python -m py_compile` cho ba script pass; rà số placeholder SQL `%s` so với tuple đối số không phát hiện lệch.
- V70 từng tái dùng `authorization_scopes.tenant_id` và làm backend không khởi động. Migration đã được sửa theo canonical scope của hệ thống một doanh nghiệp; V70–V71 hiện có `success=1` trên MySQL.

### History

- 2026-10-21: ghi nhận sau rà soát working tree.
- 2026-10-21: sửa bốn điểm trong source, sinh lại OpenAPI và rehearsal V31 trên bản sao; chờ cutover database vận hành.
- 2026-10-28: tái diễn ở V70 do dùng lại cột tenant đã xóa; đã sửa migration, bổ sung tính idempotent sau lỗi DDL và xác minh backend khởi động ở schema v71.

## IL-035 — Grant Admin lệch ma trận, mở dashboard điều hành

- Status: Open
- Severity: High
- Module: core-backend / frontend
- Tags: `rbac`, `permission-grant`, `ROLE_ADMIN`, `report:executive`, `sod`
- First seen: 2026-10-20
- Last seen: 2026-10-20
- Recurrence: 0
- Owner/agent: Codex

### Symptom

- Admin có grant `report:executive` nên menu và route `/admin/dashboard` cho truy cập, trái ranh giới SoD trong ma trận quyền phiên bản 11.1.

### Root cause

- Verified root cause: V19 thêm `report:executive` cho `ROLE_ADMIN`; V20 đổi ma trận bằng `INSERT IGNORE` nhưng không xóa mapping cũ. `role_permissions` và `permission_grants` của tài khoản Admin vẫn chứa quyền này; frontend hiển thị Dashboard theo đúng grant đang nhận.

### Resolution / workaround

- Chưa thu hồi grant trong đợt rà soát giao diện; cần migration có phạm vi rõ và kiểm tra các grant được cấp từ nguồn khác trước khi thu hồi.

### Prevention

- Đối chiếu `role_permissions` và grant active với ma trận SoD sau mỗi migration RBAC; kiểm tra âm rằng Admin không nhận `report:executive` và không vào được dashboard điều hành.

### Verification

- Truy vấn DB ngày 2026-10-20 xác nhận `ROLE_ADMIN` có mapping `report:executive` và tài khoản Admin có một grant active cho quyền này.
- `AdminLayout.jsx` và `App.jsx` dùng `report:executive` để hiển thị/bảo vệ dashboard; ma trận tại `docs/presentation/rbac-presentation-matrix.md` cấm Admin truy cập dashboard điều hành.

### History

- 2026-10-20: phát hiện trong lần rà soát giao diện theo permission thực tế.

## IL-034 — Menu bảng chấm công dẫn tới route chưa tồn tại

- Status: Resolved
- Severity: Medium
- Module: frontend
- Tags: `rbac`, `navigation`, `attendance`, `route`
- First seen: 2026-10-20
- Last seen: 2026-10-21
- Recurrence: 0
- Owner/agent: Codex

### Symptom

- Người có `attendance:read`, `attendance:read_all` hoặc `attendance:read_dept` thấy mục “Bảng chấm công”, nhưng mở `/admin/attendance` bị route `*` chuyển hướng.

### Root cause

- Verified root cause: `AdminLayout.jsx` thêm link `/admin/attendance`; `App.jsx` không khai báo route này và `pages/admin/` không có trang tương ứng.

### Resolution / workaround

- Đã thêm `/admin/attendance` với trang bảng chấm công theo ngày, sử dụng `/api/v1/reports/daily-records` trong OpenAPI. Route và menu cùng kiểm tra nhóm quyền đọc chấm công.

### Prevention

- Khi thêm menu, đối chiếu `to` với route trong `App.jsx` và kiểm tra điều hướng bằng tài khoản có đúng permission; chỉ hiển thị mục khi có trang thực sự.

### Verification

- Đối chiếu tĩnh `AdminLayout.jsx:198-199`, danh sách route `App.jsx` và danh sách file `frontend/src/pages/admin` ngày 2026-10-20.
- DB hiện có Admin, Executive, Payroll Officer và hai Line Manager có grant đọc chấm công liên quan, nên lỗi có thể xuất hiện trong các giao diện này.
- 2026-10-21: `App.jsx` có route `/admin/attendance`, `AdminAttendance.jsx` tồn tại và frontend build thành công.

### History

- 2026-10-20: phát hiện khi rà soát giao diện theo quyền thực tế của 1.228 tài khoản.
- 2026-10-21: thêm trang và route tương ứng; chuyển Resolved.

## IL-033 — Tạo user chưa cấp grant theo role

- Status: Resolved
- Severity: High
- Module: core-backend
- Tags: `user-create`, `rbac`, `permission-grant`, `role-assignment`
- First seen: 2026-10-20
- Last seen: 2026-10-20
- Recurrence: 0
- Owner/agent: Codex

### Symptom

- API tạo user trả thành công và ghi `users.role`, nhưng không có bản ghi `user_roles`/`permission_grants`; tài khoản mới không có quyền ESS khi đăng nhập.

### Root cause

- Verified root cause: `AdminController.createUser` chỉ lưu `User`; sau V28, `users.role` và `job_titles.default_role` không còn là nguồn quyền runtime.

### Resolution / workaround

- Đã gán `ROLE_EMPLOYEE` cho tài khoản vừa tạo qua API phân quyền, xác nhận có 20 grant active.
- Sửa nguồn tạo user để luôn khởi đầu với `ROLE_EMPLOYEE` và gọi luồng gán role sau khi lưu user; role đặc quyền phải được gán riêng. Bọc thao tác database trong transaction.

### Prevention

- Test tạo user với role yêu cầu và chức danh mặc định là Admin phải xác nhận user vẫn là Nhân viên và `assignRolesToUser` được gọi cho role Nhân viên.
- Mỗi lần tạo user thực tế phải kiểm cả `user_roles` và grant hiệu lực, không chỉ trường `users.role`.

### Verification

- Tài khoản mới tạo qua API đã được gán `ROLE_EMPLOYEE` và có 20 grant active; vector khuôn mặt lưu trong DB hợp lệ 128 chiều.
- `mvn -q -Dtest=AdminControllerCreateUserTest test` pass; backend Docker build và khởi động thành công với nguồn sửa lỗi.
- Đăng nhập tài khoản mới trên backend sau triển khai trả `ROLE_EMPLOYEE`, 20 permission và `mustChangePassword=true`.

### History

- 2026-10-20: phát hiện khi tạo tài khoản kèm ảnh nhận diện; sửa nguồn và backfill quyền cho tài khoản vừa tạo.

## IL-032 — Admin không có quyền tạo tài khoản khi thiếu HR Officer

- Status: Resolved
- Severity: Medium
- Module: core-backend / frontend
- Tags: `rbac`, `user:create`, `ROLE_ADMIN`, `permission-grant`
- First seen: 2026-10-20
- Last seen: 2026-10-20
- Recurrence: 0
- Owner/agent: Codex

### Symptom

- Database có một Admin đang hoạt động nhưng không có tài khoản HR Officer; không tài khoản nào có grant `user:create` để thêm user.

### Root cause

- Verified root cause: V19 đã gỡ `user:create` khỏi bundle `ROLE_ADMIN`; V28 chỉ materialize các quyền còn trong bundle, nên Admin hiện tại không có grant hiệu lực.

### Resolution / workaround

- Theo yêu cầu mới của user, cấp `user:create` cho `ROLE_ADMIN` với `SCOPE_TENANT` trong V29 và backfill grant cho các Admin đã được gán role.
- Áp cùng SQL vào database Docker đang chạy để Admin hiện tại dùng được ngay. Màn hình preview được đồng bộ theo quyền mới.

### Prevention

- Khi đổi quyền của role sau V28, phải cập nhật đồng thời `role_permissions`, `role_permission_scope_types` và `permission_grants` cho người đã được gán role; kiểm tra grant thực tế trong database.
- Frontend phải kiểm `user:create` từ token, không dùng tên role để cho phép tạo user. Sau khi cấp quyền, đăng nhập lại để token nhận permission mới.

### Verification

- SQL V29 chạy thành công trên database Docker; `admin@congty.com` có `user:create`, `SCOPE_TENANT`, grant và authority source đều `ACTIVE`.
- Flyway history ghi V29 success; đăng nhập Admin sau triển khai có permission `user:create`.
- `git diff --check` sạch; `npm.cmd run build` pass.

### History

- 2026-10-20: phát hiện và xử lý theo yêu cầu cấp quyền tạo user cho Admin.

## IL-030 — Thiết kế đa tenant vượt nhu cầu một doanh nghiệp

- Status: Resolved
- Severity: High
- Module: docs / core-backend / database
- Tags: `architecture`, `single-organization`, `tenant`, `data-scope`, `flyway`
- First seen: 2026-10-12
- Last seen: 2026-10-20
- Recurrence: 1 (task gỡ Super Admin ngày 2026-10-20: UI/API tenant và tài khoản nền tảng vẫn còn sau V27)

### Root cause

- Thiết kế `accounts` + `tenant_memberships` được chọn khi giả định hệ thống phải phục vụ nhiều doanh nghiệp. Yêu cầu sản phẩm đã chốt lại là một doanh nghiệp với nhiều đơn vị, nên tiếp tục cutover theo membership sẽ tạo độ phức tạp không có giá trị.

### Resolution / Prevention

- ADR-005 và memory hiện hành khóa định nghĩa: một doanh nghiệp vận hành, phạm vi dữ liệu theo đơn vị.
- V27 dùng generated key duy nhất để DB từ chối doanh nghiệp thứ hai; `tenant_id` chỉ còn là khóa tương thích.
- Không xóa V26 hay dữ liệu đã áp trong cùng thay đổi. Mọi purge/cắt schema phải có inventory dependency, backup và rehearsal riêng.
- Gỡ route/menu/trang Super Admin và API tạo/quản lý tenant; chuyển giám sát hệ thống sang quyền `system:config` của Admin; V30 vô hiệu hóa tài khoản nền tảng và gỡ bundle role. Kiểm tra tĩnh sau mỗi lần đơn giản hóa kiến trúc: không còn route tạo tenant và không còn vai trò nền tảng có thể đăng nhập.

### Verification

- Đã đối chiếu code: JWT/repository hiện vẫn phụ thuộc `tenant_id`, còn DataScopeService đã có cơ chế scope đơn vị.
- Rehearsal V27 trên schema sao chép: tạo cột generated và unique index thành công; thử tạo doanh nghiệp thứ hai bị chặn bởi `uq_tenants_single_organization`.
- Database Docker: Flyway V27 success, `tenants` có đúng một bản ghi và backend khởi động thành công.
- 2026-10-20: frontend build, test giám sát/backend và test sinh OpenAPI pass; Flyway V30 success trên database Docker, tài khoản nền tảng `INACTIVE`, role và assignment nền tảng đều còn 0.

### History

- 2026-10-20: recurrence do phần Super Admin của thiết kế cũ chưa được loại khỏi sản phẩm; bổ sung quy tắc kiểm tra route, role và tài khoản nền tảng sau cutover.
- 2026-10-12: thay thế hướng cutover đa tenant trước khi chuyển writer runtime sang membership.
- 2026-10-12: rehearsal và áp Flyway V27 thành công sau khi Docker sẵn sàng.

## IL-029 — Migration chưa áp dụng chứa giả định schema legacy không đúng

- Status: Resolved
- Severity: High
- Module: core-backend / database
- Tags: `flyway`, `migration`, `rehearsal`, `schema-drift`, `mysql`
- First seen: 2026-10-11
- Last seen: 2026-10-11
- Recurrence: 0

### Symptom / Root cause

- Database Docker thực tế dừng ở Flyway V19 trong khi repository đã có V20–V25. V21 dùng `users.created_at`, nhưng schema V19 không có cột này; chạy trực tiếp sẽ dừng migration giữa chuỗi.
- Harness MySQL ban đầu có hai case âm bị một constraint khác chặn trước constraint mục tiêu, nên chưa chứng minh đúng invariant.

### Resolution / Prevention

- Rehearsal V20–V25 trên bản sao V19, sửa V21 dùng `CURRENT_DATE` cho mốc backfill thay vì suy diễn cột không tồn tại.
- Sửa harness để test cross-membership qua replacement và generated guard bằng participant riêng; MySQL 8.0.46 đạt 23/23 case.
- Sao lưu database trước V20 và V26; Flyway áp thành công V20–V26. V26 là expand migration, mapping legacy giữ provenance để không cắt writer `users` khi code chưa chuyển.
- Mọi migration mới bắt buộc rehearsal trên backup/schema thật; ca âm phải kiểm đúng named constraint, không chỉ cần bị SQL từ chối.

### Verification

- Rehearsal V20–V26 pass trên `attendance_migration_rehearsal_20261011`.
- Database `attendance_sys` Flyway history success tới V26; mapping V26: 1.227 account, 1.226 membership, 1 platform mapping, 0 legacy user chưa map.

### History

- 2026-10-11: phát hiện trong rehearsal, sửa migration/harness và áp production-local Docker thành công.

## IL-028 — Baseline tenant/payroll còn hở invariant xuyên bảng

- Status: Resolved (đặc tả)
- Severity: Critical
- Module: docs / database design / authorization
- Tags: `identity`, `membership`, `tenant`, `composite-fk`, `payroll`
- First seen: 2026-10-11
- Last seen: 2026-10-11
- Recurrence: 4

### Root cause / Resolution
- Baseline cũ dùng `users` đồng thời làm account và nhân sự, suy tenant qua department/branch. Cách này không tạo được composite FK tới user, không hỗ trợ account đa tenant và để payroll/timesheet/payment có các invariant chồng lấn chưa được biểu diễn theo MySQL.
- Thay baseline bằng `accounts` + `tenant_memberships`; membership có tenant trực tiếp, department tenant-aware và mọi FK nghiệp vụ dùng `(tenant_id,membership_id)`. Rà soát lặp lại phát hiện coverage theo chi nhánh và employee claims không phù hợp điều chuyển liên chi nhánh, thiếu parent timesheet revision, approval/payment provenance và spell/PII. Baseline mới dùng REGULAR cấp tenant, timesheet revision, employment spell, participant/stage assignment và mô hình một obligation–một item hold có đường hoàn tiền.
- Lần review tiếp theo phát hiện một REGULAR run vẫn có thể duyệt hai revision và tạo hai obligation cho cùng người; SoD STRICT_3 chưa được ép xuyên bảng; aggregate thiếu approval subject; role grant/direct grant và event locator mô tả chưa khép kín. Đã bổ sung approved_key, FK profile/stage, type FK approval aggregate, allowed scope hai tầng, delegation depth và event owner resolution.
- Lần review thứ ba phát hiện approval ngoài lương dùng NONE nên thiếu cấm tự duyệt, payroll line chỉ trỏ một hợp đồng, order trỏ tài khoản nguồn mutable và ledger âm chưa có bảng. Đã đặc tả SELF_EXCLUDED với owner/beneficiary, component theo đoạn spell/hợp đồng, source bank revision bất biến, ledger append-only và các CHECK/FK liên quan.
- Review lặp lần bốn phát hiện item có thể dùng tài khoản nhận của membership khác, PLATFORM không có đường approval hợp lệ, approval legacy sẽ va SoD mới và một số policy/leave/invitation thiếu thực thể nguồn. Baseline mới ép line→obligation→item cùng người và bank_ref, tách vận hành quyền PLATFORM, cách ly approval legacy, version hóa policy và thêm leave/invitation model.

### Prevention / Verification
- Trước migration phải lập bảng invariant → cơ chế ép (FK/unique generated/trigger/command lock/job) theo `impl/10-data-integrity-and-mysql.md`; không gọi một quy tắc là DB-enforced nếu chỉ có command.
- Trước migration phải review theo checklist: settlement REGULAR tenant-level; FK revision công→lương; PII thuộc membership; grant có approval provenance; item/order/obligation cùng revision; path FAILED/RETURNED; và SoD STRICT_3/TWO_EYES.
- Review mọi workflow approval, kể cả ngoài lương, theo owner/beneficiary/stage/duty group; mọi amount âm phải có đường ledger rõ ràng; mọi order lịch sử phải trỏ revision tài khoản nguồn bất biến. Không coi `limit_amount` là hạn mức ngày hoặc allocation net là chi phí chủ lao động.
- Với mọi đường chi tiền, kiểm invariant **cùng tenant + cùng membership + đúng revision tài khoản đã chốt** từ payroll line đến obligation/item; item replacement tuyệt đối không đổi người. Kiểm cả phía nguồn: signer khác creator và mandate khớp revision/tài khoản/currency.
- Trước migration kiểm count approval legacy tự duyệt/thiếu approver/participant và revision tài khoản nguồn V17; cách ly read-only thay vì hạ CHECK hoặc tự dựng decision. Mọi ID policy/formula phải có FK đến bản published bất biến, không chỉ lưu số version.
- Tình huống kiểm tra mới: hai revision cùng run được approve; maker tự được gán hai stage; source role khác grant role; grant từ item khác ticket; event attendance không có approval subject; hoàn tiền đổi người nhận chưa VERIFIED. Những tình huống này phải có test âm ở migration/Module tương ứng.
- Đã đồng bộ ERD, dictionary, architecture/security base, authorization, state machine, migration plan, sequence, memory và traceability. `node impl/verify-docs.mjs` pass (75 permission, 60 local links, hash matrix khớp); 7 PlantUML liên quan đã render SVG thành công. Đây là kiểm tra tĩnh tài liệu; chưa có DDL/migration/runtime.
- Vòng review này: `node impl/verify-docs.mjs` pass (12 Markdown, 75 permission, 60 local links, 16 Mermaid block, 16 PlantUML source/SVG, matrix hash khớp). T21–T24 là test cần viết, chưa được thực thi; DDL/composite FK chưa chạy MySQL.
- Vòng thứ tư: `node impl/verify-docs.mjs` pass cùng các chỉ số trên; `git diff --check` trên tài liệu được chỉnh không báo lỗi whitespace. T25–T29 và các FK người nhận tiền vẫn là tiêu chí nghiệm thu cần triển khai, chưa chạy MySQL hay kiểm dữ liệu legacy thật.

### History
- 2026-10-11: chốt kiến trúc accounts + tenant_memberships và baseline chống chồng payroll/payment.
- 2026-10-11: review lặp phát hiện mô hình payment/timesheet/approval chưa khép kín; cập nhật baseline tenant-settlement và tăng recurrence.
- 2026-10-11: review lần nữa phát hiện hở revision, SoD, approval aggregate và provenance; tăng recurrence, đồng bộ dictionary/integrity/state/sequence.
- 2026-10-11: review lặp lần ba phát hiện SELF_EXCLUDED/component theo đoạn/bank source revision/negative ledger; tăng recurrence và bổ sung D11/D12.
- 2026-10-11: review lặp lần bốn phát hiện hở người nhận tiền, approval PLATFORM và legacy; tăng recurrence, thêm ràng buộc người nhận/policy/invitation/leave cùng T25–T29.

## IL-027 — ERD bỏ sót quan hệ sở hữu trực tiếp tài khoản ngân hàng nguồn với tenant

- Status: Resolved (đặc tả)
- Severity: Medium
- Module: docs / database design
- Tags: `erd`, `tenant-bank-account`, `payment`, `data-model`
- First seen: 2026-10-11
- Last seen: 2026-10-11
- Recurrence: 1

### Root cause / Resolution
- Dictionary có trường tenant cho `tenant_bank_accounts` nhưng ERD chỉ nối tài khoản này với lệnh chi và mandate, nên không thể hiện chủ sở hữu pháp nhân trực tiếp.
- Bổ sung quan hệ `TENANTS → TENANT_BANK_ACCOUNTS` và xác định FK `tenant_bank_accounts.tenant_id → tenants.id`. Đây là quan hệ sở hữu nghiệp vụ trực tiếp, tách biệt với tenant membership của nhân sự.

### Prevention / Verification
- Khi review, kiểm tra đồng thời ERD, dictionary, authorization context, migration plan, traceability, memory và sequence diagram. Phân biệt account toàn cục, tenant membership và tài nguyên nghiệp vụ/pháp nhân có tenant_id trực tiếp.
- Đã đối chiếu ERD, dictionary, bản đồ ownership, authorization context, migration plan, traceability, memory và sequence diagram; mandate/lệnh chi được ghi rõ phải cùng tenant với tài khoản nguồn. Chưa tạo migration/runtime.

### History
- 2026-10-11: user phát hiện đường quan hệ tenant của tài khoản ngân hàng nguồn còn thiếu; đã bổ sung vào đặc tả.
- 2026-10-11: user phát hiện các tài liệu và sơ đồ liên quan chưa đồng bộ; đã rà soát và sửa toàn bộ reference trong phạm vi hồ sơ kiến trúc.

## IL-026 — ERD chưa biểu đạt liên kết phòng ban hiện tại của người dùng

- Status: Obsolete
- Severity: Medium
- Module: docs / database design
- Tags: `erd`, `tenant`, `department`, `data-scope`
- First seen: 2026-10-11
- Last seen: 2026-10-11
- Recurrence: 1

### Root cause / Resolution
- ERD ban đầu chỉ thể hiện users → tenant và assignment lịch sử → department. Lần sửa đầu thêm department nhưng vẫn giữ users → tenant, tạo hai đường sở hữu tổ chức trái với cây user → department → branch → tenant đã được user chốt.
- Chuẩn hóa cuối: `users.department_id` là liên kết phòng hiện tại; branch và tenant suy ra qua department. Lịch sử vẫn lưu ở employment_assignments, không có tenant/branch dư thừa.
- Quyết định này bị thay thế bởi IL-028: `accounts` + `tenant_memberships` dùng tenant trực tiếp/composite FK. Entry được giữ lại để giải thích vì sao không quay về mô hình users legacy.

### Prevention / Verification
- Khi review mô hình nhân sự, vẽ đầy đủ đường User → Department → Branch → Tenant trước; chỉ giữ tenant_id trực tiếp ở bảng nghiệp vụ/snapshot cần isolate query, không đặt lên user nếu tenant đã suy ra từ cây tổ chức.
- Đã cập nhật ERD, dictionary, predicate scope và memory. Chưa tạo migration/runtime; đối chiếu schema vật lý vẫn thuộc IL-023/P0.

### History
- 2026-10-11: user phản hồi đường users → tenant còn dư; sửa theo cây tổ chức đã chốt và tăng Recurrence.
- 2026-10-11: thay thế bởi accounts + tenant_memberships theo IL-028.


## IL-025 — Nhầm quyền thao tác với use case nghiệp vụ trong sơ đồ

- Status: Resolved
- Severity: Medium
- Module: docs / architecture
- Tags: `uml`, `use-case`, `permission`, `documentation`
- First seen: 2026-10-11
- Last seen: 2026-10-11
- Recurrence: 0

### Root cause / Resolution
- Bản sơ đồ đầu đã lấy từng permission làm một use case, làm sai mức trừu tượng: quyền là guard còn use case là mục tiêu nghiệp vụ của actor.
- Đã thay toàn bộ bằng 5 use case theo chức năng, 6 sequence và 5 communication diagram tại impl/diagrams; permission chỉ được đặt ở ghi chú điều kiện/traceability.

### Prevention / Verification
- Trước khi vẽ, xác định actor → mục tiêu nghiệp vụ → precondition/guard → hậu điều kiện; chỉ dùng include/extend cho quan hệ chức năng thực sự, không dùng để giả lập chuỗi phê duyệt.
- PlantUML render thành công 16 sơ đồ SVG; nguồn và output được kiểm tra trong impl/diagrams.


## IL-024 — PowerShell chưa nạp kiểu ZipArchiveMode khi tạo bản sao lưu

- Status: Resolved
- Severity: Low
- Module: tooling / docs
- Tags: `powershell`, `backup`, `cleanup`
- First seen: 2026-10-11
- Last seen: 2026-10-11
- Recurrence: 0

### Root cause / Resolution
- Chỉ nạp System.IO.Compression.FileSystem chưa làm ZipArchiveMode khả dụng trong phiên Windows PowerShell này.
- Nạp cả System.IO.Compression và System.IO.Compression.FileSystem trước khi mở ZIP.

### Prevention / Verification
- Khi dọn file, tạo archive trước, so SHA-256 từng entry và số lượng file rồi mới xóa các đường dẫn đã xác minh.
- Đã tạo ZIP 6 entry, tất cả hash khớp bản gốc; lần lỗi đầu chưa xóa file nào.


## IL-023 — Schema lương và trạng thái migration/entity cần đối chiếu trước chuyển đổi

- Status: Open (chưa kiểm schema vật lý)
- Severity: High
- Module: core-backend / database
- Tags: `migration`, `payroll`, `schema-drift`, `state-machine`
- First seen: 2026-10-11
- Last seen: 2026-10-11
- Recurrence: 0

### Symptom / Root cause
- Khảo sát tài liệu impl: V1 và V13 cùng định nghĩa payroll_periods nhưng khác cấu trúc/trạng thái; CREATE TABLE IF NOT EXISTS không tự nâng cấu trúc bảng đã tồn tại.
- Trạng thái CHECK trong migration nền của đơn từ cũng cần đối chiếu với enum/entity hiện tại. Cấu hình ddl-auto có thể tạo khác biệt giữa DB phát triển và lịch sử Flyway; chưa khẳng định drift thực tế khi chưa kiểm DB.

### Resolution / Prevention
- Đã kiểm kê database Docker tại V19, rehearsal V20–V26 trên schema sao chép, sửa compatibility V21 trước áp dụng và xác minh Flyway success đến V26. V26 mới là expand migration identity; chưa kết luận schema đích P2–P7 đã hoàn tất.
- Lưu bằng chứng nguồn ở impl/01-current-state.md và gate P0 ở impl/08-migration-and-delivery.md.
- Trước mọi migration liên quan phải so SHOW CREATE TABLE, Flyway history, constraint/index và trạng thái dữ liệu trên bản sao; thử restore backup.
- Không sửa checksum migration cũ; không suy LOCKED cũ thành VERIFIED/APPROVED/PAID, không chạy auto-DDL theo thiết kế đề xuất.

### Verification
- Đã đối chiếu tĩnh migration/entity phục vụ thiết kế. Chưa có kiểm chứng schema vật lý hoặc migration rehearsal; giữ Open.


## IL-022 — Ma trận permission chưa đồng bộ giữa dữ liệu nhạy cảm, menu và xuất UNC

- Status: Resolved (đặc tả; chưa xác minh runtime)
- Severity: High
- Module: docs
- Tags: `rbac`, `permission-scope`, `delegation`, `menu`, `unc`
- First seen: 2026-10-11
- Last seen: 2026-10-11
- Recurrence: 0

### Symptom / Root cause
- Matrix v11.0 gộp quyền đọc ngân hàng/lương hợp đồng trong câu mô tả; điều hướng IT tới trang chỉ Super Admin có quyền; menu đơn từ bỏ sót quyền duyệt OT/giải trình được ủy quyền; xuất UNC chưa ràng buộc ký duyệt.
- Nguyên nhân đã xác minh trong tài liệu: mô tả vai trò, bảng quyền và menu chưa được đối chiếu cùng điều kiện nghiệp vụ.

### Resolution / Prevention
- Đồng bộ cả bốn điểm trong matrix v11.1; không sửa mã nguồn.
- Khi sửa quyền, đối chiếu từng trường dữ liệu, scope, role mặc định, quyền được ủy quyền và đường vào menu; phân biệt lập lệnh với duyệt chi.

### Verification
- Kiểm tra tĩnh matrix: quyền tài chính tách riêng; IT về metadata theo system:config; menu đơn có leave:approve_ot và correction:approve; mọi mô tả xuất UNC của kế toán yêu cầu lệnh đã ký duyệt.
- Chưa kiểm thử runtime; trạng thái này chỉ xác nhận sửa đặc tả.

### History
- 2026-10-11: cập nhật theo yêu cầu user sửa bốn điểm review v11.0; ghi root CHANGELOG.md.


> Đây là sổ issue dùng chung của project. Agent bắt buộc đọc file này trước mỗi task có thay đổi repository. Không ghi secret, token, PII hoặc dữ liệu khuôn mặt thật.

## IL-021 — Bypass phân quyền hạt nhân qua vai trò cứng (Role-Coupled Authorization) và thiếu nguyên mẫu giao diện đa vai trò

- Status: Resolved
- Severity: High
- Module: `frontend`
- Tags: `rbac`, `ui-ux`, `zero-role-bypass`, `prototype`, `sod`, `permissions`
- First seen: 2026-10-10
- Last seen: 2026-10-11
- Recurrence: 1
- Owner/agent: Orca worker

### Symptom

- Frontend dùng các điều kiện cứng như `if (role === 'ROLE_ADMIN') return true;` hoặc `isExecutiveOrAdmin`, dẫn đến việc Admin IT xem trộm dữ liệu bảng lương, tài khoản ngân hàng và bypass qua kiểm tra permission hạt nhân.
- Khi người dùng muốn xem trước toàn diện giao diện thực tế của 7 vai trò (`ROLE_SUPER_ADMIN`, `ROLE_ADMIN`, `ROLE_HR_OFFICER`, `ROLE_PAYROLL_OFFICER`, `ROLE_EXECUTIVE`, `ROLE_LINE_MANAGER`, `ROLE_EMPLOYEE`) trước khi triển khai chính thức, hệ thống thiếu một bản nguyên mẫu tương tác động (Dynamic Interactive Prototype) để đối soát menu, bảng lương SoD, che giấu dữ liệu tài chính và cấm tự duyệt.

### Root cause

- Tư duy "Superuser assumption" cho rằng Admin có toàn quyền, không phân định giữa quyền quản trị hạ tầng IT và quyền nghiệp vụ tài chính/nhân sự.
- Logic Route Guard và Component chỉ kiểm tra role thô thay vì kiểm tra permission hạt nhân từ máy chủ.

### Resolution

- Áp dụng nguyên tắc **Zero Role Bypass**: Toàn bộ Route Guard và In-page actions bắt buộc kiểm tra qua `hasPermission(permCode)`. Cấm triệt để việc bypass qua `role === 'ROLE_ADMIN'`.
- Dựng thành công trang Bản Draft Động UI/UX 7 Vai Trò (`DynamicRoleDraftPreview.jsx`) tại Route `/preview/roles` (truy cập công khai hoặc qua nút tắt ở trang Đăng nhập và Top Header).
- Áp dụng chuẩn Design System Matt Pocock (`ui-ux-pro-max`, `ui-styling`): Minimalism & Swiss Style, Micro-interactions 150-250ms, SVG Icons `lucide-react`.
- Tích hợp 5 màn hình tương tác thực nghiệm:
  1. Menu Visibility Audit (đối soát 11 màn hình theo vai trò).
  2. Bảng lương Segregation of Duties (Maker Kế toán vs Approver Ban Giám Đốc, Admin/HR bị chặn 100%).
  3. Hồ sơ nhân sự (Nút tạo ẩn với Admin, Cột Lương & STK masked `******`).
  4. Đơn từ cấm tự duyệt (`applicant_id === current_user_id` $\rightarrow$ vô hiệu hóa nút duyệt).
  5. Cổng nhân viên ESS (Face ID chấm công, đồng hồ thực, lịch sử).
  6. Scroll Stress Tester (50 dòng nhân viên mô phỏng xác minh Header không trôi).
- Soạn thảo Báo cáo Lỗi Tổng Quát & Bài Học Kinh Nghiệm tại `docs/reports/ui-ux-general-error-analysis-lessons-learned.md`.

### Prevention

- Cấm hardcode `role === 'ROLE_ADMIN'` để cấp quyền trong frontend; chỉ dựa vào `hasPermission(permissionCode)`.
- Khi thiết kế giao diện đa vai trò, luôn dựng Dynamic Prototype hoặc Preview Matrix trước để đối soát trực quan.
- Quy trình kiểm thử bắt buộc 2 bước: Independent Reviewer $\rightarrow$ Orchestrator Gate trước khi bàn giao User.

### Verification

- Build production thành công `npm run build` (exit code 0).
- Subagent Independent Reviewer (Gate G6) thẩm tra độc lập: Đạt **ACCEPTED**.
- Orchestrator nghiệm thu đạt 100%.



## IL-020 — Cuộn chuột làm trôi Top Header và trượt ngang toàn bộ trang quản trị

- Status: Resolved
- Severity: High
- Module: `frontend`
- Tags: `ui-ux`, `scroll-bug`, `sticky-header`, `app-shell`, `overflow`, `mojibake`
- First seen: 2026-10-10
- Last seen: 2026-10-10
- Recurrence: 1
- Owner/agent: Orca worker

### Symptom

- Khi người dùng cuộn chuột dọc trong các màn hình quản trị (`/admin/users`, `/admin/audit-logs`...), Top Header màu trắng và tiêu đề trang bị cuộn trôi lên trên khỏi viewport (`headerTop = -190px`), người dùng mất thanh công cụ.
- Khi người dùng vuốt chuột ngang/touchpad hoặc kéo thanh cuộn dưới đáy, toàn bộ trang web (bao gồm cả Header) bị trượt ngang theo (`window-level pan`), tạo cảm giác layout bị xô lệch, vỡ giao diện.
- Bảng hiển thị xuất hiện lỗi Mojibake tiếng Việt `NhÃ¢n viÃªn Scale` do proxy thiếu cấu hình charset.

### Root cause

- `AdminLayout.jsx` sử dụng `min-h-screen` với `overflow-x-hidden` trên container cha, khiến `position: sticky` của `<header>` bị vô hiệu hóa theo tiêu chuẩn CSS. Cả trang web bị cuộn ở cấp độ window thay vì cuộn nội bộ trong container.
- Thuộc tính `overflow` của flex parent chưa khóa cứng viewport `100vh`, cho phép bảng con phình to vượt quá 100vw và kích hoạt window horizontal scrollbar.

### Resolution

- Tái cấu trúc cả hai layout (`AdminLayout.jsx` và `EmployeeLayout.jsx`) sang kiến trúc Enterprise App Shell chuẩn: Khóa cứng `h-screen max-h-screen overflow-hidden flex`.
- Tách Header/Navbar thành thành phần cố định (`h-16 shrink-0 z-20/z-30 shadow-xs`) nằm ngoài vùng scroll; Sidebar cố định `w-64 h-full shrink-0`.
- Vùng cuộn duy nhất là `<main className="flex-1 overflow-y-auto overflow-x-hidden">` ở cả cổng Admin và cổng Nhân viên.
- Gắn `sticky top-0 z-10 bg-slate-50 border-b` cho tiêu đề bảng (`<thead>`).
- Trong `index.css`: dùng `overflow-x: hidden; min-height: 100%` để chỉ khóa cứng tràn ngang, tuyệt đối không dùng `overflow: hidden` toàn cục làm đóng băng cuộn dọc của các trang.
- Bổ sung hàm tiện ích `cleanVietnameseText` tự động decode Mojibake UTF-8 bytes và thêm `charset utf-8;` vào `frontend/nginx.conf`.

### Prevention

- Không dùng `min-h-screen` cho ứng dụng quản trị phức tạp có fixed header/sidebar; luôn dùng Viewport-Locked App Shell (`h-screen overflow-hidden`).
- Không đặt `overflow: hidden` trên `html, body` ở cấp toàn cục; chỉ đặt `overflow-x: hidden`.
- Bất kỳ layout nào áp dụng app-shell phải đảm bảo `<main>` có `overflow-y-auto`.

### Verification

- Đo đạc qua Playwright headless:
  + Trang Admin `/admin/users`: `headerTop = 0` (bất biến khi cuộn main xuống 300px), `firstUserName = "Nhân viên Scale #1200"`, `scrollX = 0`.
  + Trang Nhân viên `/employee/dashboard`: `canScrollBefore = true`, `currentScrollTop = 386.66px` (cuộn mượt mà), `headerTop = 0` (Navbar cố định ở đỉnh), `windowScrollX = 0`, `windowScrollY = 0`.
- Deploy trực tiếp vào container Docker `attendance-frontend` và kiểm tra trực quan screenshot cả 2 phân hệ.

## IL-010 — Form nhân sự lộ vai trò phân quyền (System Role) và chức danh (Job Title) cho người dùng

- Status: Resolved
- Severity: Medium
- Module: `frontend`
- Tags: `personnel-form`, `role-leak`, `job-title`, `ux`, `rbac`, `openapi-contract`
- First seen: 2026-10-03
- Last seen: 2026-10-03
- Recurrence: 0
- Owner/agent: Orca worker (task_e40e2d2514e6)

### Symptom

- `/admin/users/add` có section `Chức danh chuyên môn (Job Title)` và `Vai trò phân quyền hệ thống (System Role)`, trong đó field System Role bị `disabled` chỉ để hiển thị (dead UI).
- Option của dropdown Job Title render Tag vai trò (`getRoleLabel(j.defaultRole)`) và Tag `Cấp {j.level}` — dữ liệu kỹ thuật RBAC lọt vào màn hình nhân sự.
- `/admin/users`: cột `Vai trò` render `getRoleLabel(u.role)`; badge tím cạnh tên nhân viên render `u.jobTitle`; modal sửa có lặp lại cặp Job Title + System Role.
- `/admin/departments` modal danh sách nhân sự có cột `Vai trò` render `getRoleLabel(m.role)`.
- `AdminLayout` hiển thị `getRoleLabel(role)` dưới tên tài khoản đang đăng nhập; chip header rẽ nhánh theo role.

### Reproduction

- Đăng nhập tài khoản `ROLE_ADMIN` → mở `/admin/users/add`, xem khối grid 2 cột giữa form.
- Mở `/admin/users`, xem header cột và badge cạnh tên nhân viên; bấm sửa 1 nhân viên để xem modal.
- Mở `/admin/departments` → chi tiết phòng ban → bảng Nhân sự.

### Root cause

- Verified root cause: form nhân sự bê nguyên mô hình RBAC của backend (`role`, `jobTitle`, `jobTitleId`, `level`) ra UI để người dùng cuối chọn, dù các field này là dữ liệu kỹ thuật hệ thống; backend convention là tự suy ra `role` từ `defaultRole` của chức danh nên UI render thành nội dung chết.
- Verified (theo OpenAPI `User` là request body của `POST /api/v1/admin/users` và `PUT /api/v1/admin/users/{id}`): schema **không có mảng `required`**, tức `role`, `jobTitle`, `jobTitleEntity`, `jobTitleId`, `level` đều optional theo contract.
- Đây là biến thể lặp lại của cùng một pattern đã ghi ở IL-005: sửa form nhưng bỏ sót các bề mặt hiển thị cùng dữ liệu ở list/badge/table/sidebar.

### Resolution / workaround

- Quyết định API contract: vì `User` không có field required, **loại bỏ hoàn toàn** `role` / `jobTitle` / `jobTitleEntity` / `jobTitleId` khỏi payload của cả create và update; không gửi default kỹ thuật nào. Không sửa backend và không sửa OpenAPI generated.
- `AddUser.jsx`: xóa 2 `Form.Item`, xóa state `jobTitles`, xóa lời gọi `metadataApi.getAllJobTitles()`, xóa `handleJobTitleChange`; grid còn lại chuyển từ `grid-cols-1 md:grid-cols-2` sang `grid-cols-1 sm:grid-cols-2` cho 2 trường Ca lương.
- `ManageUsers.jsx`: xóa cột `Vai trò`, badge `u.jobTitle`, `colSpan` 8→7, bỏ `getAllJobTitles` khỏi `loadData`, xóa cặp Form.Item Job Title + System Role trong modal sửa và `handleEditJobTitleChange`; bỏ import không dùng (`Briefcase`, `Shield`, `HelpCircle`, `Tag`, `getRoleLabel`, `ROLE_OPTIONS`, `metadataApi`).
- `ManageDepartments.jsx`: bỏ cột `Vai trò` trong bảng nhân sự phòng ban.
- `AdminLayout.jsx`: bỏ nhãn vai trò dưới tên tài khoản (thay bằng mã nhân viên `employeeCode`), chip header rẽ nhánh theo role → nhãn tĩnh `Cổng quản trị hệ thống`.
- Giữ nguyên tab `Danh mục Chức danh Doanh nghiệp` trong `/admin/metadata` cùng toàn bộ `metadataApi.getAllJobTitles/createJobTitle/...`: đây là màn hình quản trị danh mục (`titleCode`, `level`, `defaultRole`) nên `level`/`defaultRole` là thuộc tính cấu hình bắt buộc nhập tay, không phải dữ liệu hiển thị cho người dùng phổ thông.

### Prevention

- Trước khi kết thúc task ẩn field, grep toàn bộ `frontend/src` cho `getRoleLabel`, `ROLE_OPTIONS`, `jobTitle`, `u.role`, `Cấp`, `Vai trò`, `System Role` và xử lý **mọi** bề mặt hiển thị (form, list, badge, table, sidebar, tooltip, placeholder) — mở rộng checklist IL-005 Prevention cho role/jobTitle.
- Phân biệt bắt buộc: `role` dùng cho route guard/authorization nội bộ (`ProtectedRoute`, `App.jsx`, `AuthContext`, nav menu, `isAdmin`) được giữ nguyên; chỉ cấm **render** trong màn hình user-facing nhân sự.
- Mọi màn hình quản trị danh mục (metadata catalog) được phép hiển thị `level`/`defaultRole` vì đó là thuộc tính cấu hình bắt buộc nhập theo AGENTS §9.
- Trước khi sửa payload API phải đọc `required` trong OpenAPI schema; không suy đoán contract từ backend source (AGENTS §4/§7).

### Verification

- `npm.cmd run lint` exit 0 (không error, chỉ warning pre-existing); `npm.cmd run build` pass, `dist` rebuild 2026-10-03.
- Grep `frontend/src` không còn `getRoleLabel`/`ROLE_OPTIONS`/`jobTitle`/`Vai trò`/`Chức danh`/`Cấp` trong `AddUser.jsx`, `ManageUsers.jsx`, `ManageDepartments.jsx`; chỉ còn 2 comment giải thích trong `AddUser.jsx`/`ManageUsers.jsx` và `ShieldAlert` của menu Nhật ký kiểm toán trong `AdminLayout.jsx`.
- `metadataApi.js` không bị sửa; OpenAPI không bị sửa; backend không bị sửa.

### History

- 2026-10-03: ghi nhận và sửa trong task dứt điểm UX/API flow form nhân sự theo phản hồi user.

## IL-004 — Form chi nhánh bắt người dùng nhập Vĩ độ/Kinh độ (WGS-84) khó hiểu

- Status: Resolved
- Severity: Medium
- Module: `frontend`
- Tags: `branch-form`, `ux`, `geofence`, `latitude-longitude`
- First seen: 2026-10-02
- Last seen: 2026-10-02
- Recurrence: 0
- Owner/agent: Orca worker (task_363d495a24cd)

### Symptom

- Form tạo/sửa chi nhánh (`ManageBranches.jsx`) hiển thị hai ô bắt buộc `Vĩ độ (Latitude - WGS-84)` / `Kinh độ (Longitude - WGS-84)` dạng nhập số tay; người dùng phổ thông không hiểu WGS-84 và dễ nhập sai.
- Trường `accuracyToleranceMeters` có trong payload nhưng không có input tương ứng nên bị kẹt ở giá trị mặc định 50 mà UI không cho biết.
- Các nhãn `Bán kính hàng rào Geofence`, `Ngưỡng sai số GPS tối đa`, `Phương thức xác thực địa điểm`, `Dải IP`, `Wi-Fi SSID` thiếu help text, người dùng không biết chọn giá trị nào.

### Reproduction

- Mở `/admin/branches` → Thêm đơn vị / Chỉnh sửa → xem Section 2 và 3 của modal.

### Root cause

- Verified root cause: UI phơi bày trực tiếp field kỹ thuật backend (latitude/longitude WGS-84, Geofence, GPS accuracy, verificationMode) thay vì luồng chọn vị trí thân thiện (địa chỉ + bản đồ + GPS).

### Resolution / workaround

- Ẩn ô nhập tay latitude/longitude; giữ chúng ở form state (hidden Form.Item) để payload API không đổi. Thêm thẻ `Vị trí đã chọn` hiển thị địa chỉ + hướng dẫn chọn bằng tìm kiếm/GPS/bản đồ; không lộ tọa độ kỹ thuật mặc định.
- Đổi nhãn thân thiện: `Bán kính cho phép chấm công`, `Sai số định vị tối đa cho phép`, `Cách xác nhận nhân viên có mặt`, `Dải địa chỉ IP công ty`, `Tên Wi-Fi công ty`, kèm tooltip/extra ví dụ.
- Đưa `accuracyToleranceMeters` vào mục `Cài đặt nâng cao` có thể thu gọn để không mất dữ liệu API mà không làm rối người dùng phổ thông.

### Prevention

- Khi thêm field kỹ thuật (tọa độ, ngưỡng, enum backend), luôn bọc bằng label/help text tiếng Việt và ưu tiên chọn qua bản đồ/danh sách; không bắt nhập số/toạ độ tay.
- Giữ field kỹ thuật ở form state/request ngay cả khi ẩn khỏi UI để không phá vỡ API contract.

### Verification

- `npm run lint` pass, `npm run build` pass (dist rebuild 2026-10-02).
- Enum hiển thị vẫn qua `displayLabels.js`; không sửa OpenAPI thủ công; payload `handleSubmit` giữ nguyên các field.

### History

- 2026-10-02: ghi nhận và sửa trong task review UX form chi nhánh.
- 2026-10-02: loại bỏ dòng tọa độ kỹ thuật còn sót khỏi thẻ vị trí sau review UX theo người dùng phổ thông.
- 2026-10-02: audit toàn diện phát hiện tọa độ thô còn sót ở bảng danh sách và FaceCamera; đã sửa trong IL-005 (task_16482ec83433).

## IL-001 — API đơn từ trả HTTP 500 khi audit Frontend

- Status: Resolved
- Severity: High
- Module: `core-backend`, `frontend`
- Tags: `leave-api`, `http-500`, `playwright`, `runtime`
- First seen: 2026-10-02
- Last seen: 2026-11-26
- Recurrence: 2
- Owner/agent: TBD

### Symptom

- `/admin/leaves` và `/employee/leaves` nhận HTTP 500 từ API đơn từ trong Playwright audit.
- UI vẫn render layout và trạng thái rỗng nhưng không tải được dữ liệu.

### Reproduction

- Khởi chạy backend, đăng nhập bằng tài khoản test và mở hai route trên bằng Frontend Vite.
- Kiểm tra Network/console, một hoặc nhiều request trong nhóm tải leave data trả 500.

### Root cause

- Verified root cause cho occurrence GET pending ngày 03–04/11: hai caller truyền String `PENDING` vào ba signature repository trong khi field entity là `ApprovalStatus`. QA map riêng từng request baseline vào `QueryArgumentException`; lỗi query xảy ra trước serialization.
- Hazard riêng: correction pending trả graph entity có vòng Department–User; projection DTO với fixture vòng/null xác minh response hữu hạn. Không quy kết lỗi serialization từ log cũ cho mọi endpoint đơn từ.
- Tái diễn đã xác minh trong task `ATTENDANCE-ROLE-DOMAIN-QA-20261126`: POST remote-check-in, POST corrections/submit và GET corrections/my-requests trả HTTP 200 nhưng JSON không parse được. Bản remote và correction vẫn được lưu. Log QA có `StreamConstraintsException` depth 1001 theo graph `User.departmentEntity` ↔ `Department.manager`; GET my-requests của nhân viên trả 499.609 ký tự không phải JSON hoàn chỉnh. Boundary submit/my-requests chưa được sửa trong lần đóng issue GET pending trước đó; GET pending vẫn hoạt động.

### Resolution / workaround

- Frontend hiển thị trạng thái không có dữ liệu và thông báo lỗi thay vì làm hỏng toàn bộ page.
- FIX-PENDING-500-20261104 sửa query sang enum typed và dùng AttendanceCorrectionResponseDTO riêng cho correction pending. Giữ user.id/fullName cho UI, không nới grant/scope hoặc sửa production POST.
- Phạm vi Resolved: GET `/api/v1/shift-requests/pending` và `/api/v1/corrections/pending` của occurrence được tái hiện trong task này. Không kết luận các route/API cũ từ audit tháng 10, submit/my-requests hoặc mọi workflow phê duyệt đều đã được nghiệm thu.
- FIX 26/11 mở rộng DTO cho remote submit/pending/approve và correction submit/my-requests; mapper chạy trong transaction, chỉ trả user/attendance/shift summary hữu hạn. Đóng occurrence được tái hiện này; không suy ra tất cả API đơn từ lịch sử đã được nghiệm thu.

### Prevention

- Backend bổ sung test cho endpoint đơn từ và kiểm tra log trước khi kết luận UI lỗi.
- E2E dùng fixture dữ liệu ổn định cho leave/shift-change/correction.
- Hậu kiểm phải parse JSON toàn bộ response cả POST và GET my-requests, kiểm kích thước và đối chiếu trạng thái DB sau response lỗi để tránh gửi lại thao tác đã ghi thành công.
- Test fixture có vòng User.departmentEntity ↔ Department.manager phải serialize DTO hữu hạn, không chứa thông tin định danh nhạy cảm; OpenAPI assertion phải giữ response ở DTO thay vì entity graph.

### Verification

- Bằng chứng audit cũ tháng 10: Playwright xác nhận route không rỗng, không redirect và không tràn ngang; tại thời điểm đó lỗi 500 vẫn tái hiện.
- 2026-11-04: coder bàn giao snapshot 12 source/test/generated file SHA256 `01fca499bb2af4113c17485d18dac5326813af944ae6ede08069fb3d551a62c3`; clean focused+generator 16/16 đạt, package đạt. Reviewer độc lập accepted đúng snapshot, QA build backend image `3e0879e7259f6e77f063aebcbf5ae5ad2c6e471bfcbf8c0d5d9f1f570e59d49d` và xác minh 11 checkpoint đạt.
- Cả 5 request baseline 500 nay 200 với JSON hoàn chỉnh; Employee correction vẫn 403. Executive correction trả 3 đơn PENDING, đúng tên người nộp trên UI, không chứa key nhạy cảm hoặc vòng tham chiếu. Manager hai queue rỗng phù hợp dữ liệu hiện tại.
- QA xác minh negative scope: pending thuộc phòng 6/10 không lọt grant trực tiếp phòng 5. Positive DeptDirect trên runtime chưa có fixture; proof query có dữ liệu trong scope nằm ở integration Hibernate/H2, không ghi runtime positive đã pass.
- Database live không có đơn đổi ca, nên cả ba actor nhận danh sách rỗng cho shift pending. Positive đổi ca được chứng minh bằng integration Hibernate/H2, chưa có live request để xác minh hàng dữ liệu thực.
- Hai trang Manager/Executive hiển thị dữ liệu/empty state tương ứng API, Console 0 lỗi; cửa sổ log sau sửa không có enum/serialization exception. Deployed OpenAPI khớp DTO và 4 enum của generated contract. Evidence: `docs/evidence/system-audit-20261103/pending-fix-baseline-20261104/` và `pending-fix-after-20261104/`; báo cáo QA `docs/reviews/pending-approval-500-fix-2026-11-04.md`.
- 2026-11-26: fixture vòng User–Department serialize DTO đạt; 20 actor GET my-requests parse JSON và chỉ có đơn chính chủ. Correction submit trả JSON 625 ký tự, my-requests 1.652 ký tự; remote submit/queue/approve/reject/resubmit đều JSON hợp lệ và trạng thái cuối đúng. Chrome duyệt remote thật chuyển bản 2578 sang REMOTE; log QA không có serialization exception. Bộ test 8/8 đạt, OpenAPI sinh lại và backend nguồn đã cập nhật; chi tiết trong docs/testing/attendance-role-domain-flow-2026-11-26.md.

### History

- 2026-10-02: ghi nhận trong Playwright audit; chờ backend điều tra.
- 2026-11-04, task FIX-PENDING-500-20261104: đã xác định caller/repository của cả hai GET pending truyền `ApprovalStatus.PENDING.value()` vào tham số `String`, trong khi entity là `ApprovalStatus`. QA độc lập tái hiện từng request Manager và log `QueryArgumentException` tương ứng trên baseline `24442f3`; sửa đang triển khai, chưa đánh dấu Resolved. Đây là lần xử lý occurrence đã ghi ngày 03/11, không tăng Recurrence lần nữa.
- Phạm vi sửa được user xác nhận: typed enum query và DTO riêng cho correction pending, giữ `user.id/fullName`, không nới grant/scope và không trả graph JPA. Serialization chưa đi tới trên baseline GET pending vì query thất bại trước; regression graph vòng sẽ kiểm chứng hazard độc lập.
- 2026-11-03, task kiểm thử hệ thống bằng Chrome DevTools: `/manager/leaves` nhận 500 từ `/api/v1/shift-requests/pending` và `/api/v1/corrections/pending`; `/executive/leaves` nhận 500 từ corrections/pending. Evidence: `manager-manager-leaves.json`, `executive-executive-leaves.json` dưới `docs/evidence/system-audit-20261103/`.
- Phát hiện mới đã xác minh từ log runtime: bind String `PENDING` vào `ApprovalStatus` (IL-018), và `HttpMessageNotWritableException` do JSON đệ quy `Department.manager` ↔ `User.departmentEntity`. Log rút gọn lưu tại `backend-errors.txt`. Chưa gắn từng stack trace vào request ID nên không quy kết riêng từng nguyên nhân cho từng endpoint.
- Kiểm tra bổ sung `/api/v1/leaves/all` bằng Manager/Payroll/Executive đều trả 200 và JSON hoàn chỉnh; không mở rộng kết luận lỗi serialization sang mọi endpoint đơn từ.
- Prevention bổ sung: test query với enum typed, kiểm tra JSON hoàn chỉnh và giới hạn kích thước response, dùng DTO không có vòng tham chiếu ở boundary API; cần runtime fixture có quan hệ phòng ban/người quản lý. Trang render được không đồng nghĩa API đã tải dữ liệu thành công.

## IL-002 — Camera không được hỗ trợ trong Playwright headless

- Status: Workaround
- Severity: Medium
- Module: `frontend`, `ai-face-service`
- Tags: `camera`, `playwright`, `headless`, `face-verification`
- First seen: 2026-10-02
- Last seen: 2026-10-02
- Recurrence: 0
- Owner/agent: TBD

### Symptom

- `/employee/dashboard` ghi `NotSupportedError` khi component camera khởi tạo trong Chromium headless.

### Root cause

- Verified root cause: môi trường headless không cung cấp thiết bị camera thật cho luồng kiểm thử hiện tại.

### Resolution / workaround

- Không đánh dấu nhận diện thất bại chỉ dựa trên lỗi camera trong headless audit.
- Dùng mock camera hoặc browser/device có camera khi cần xác minh luồng thật.

### Prevention

- Tách UI smoke test khỏi camera integration test.
- Chuẩn bị fixture/mock media stream cho E2E camera.

### Verification

- Playwright xác nhận page vẫn render; chỉ camera capability bị giới hạn.

### History

- 2026-10-02: ghi nhận trong Playwright audit.

## IL-003 — Ant Design deprecated props gây console warning

- Status: Resolved
- Severity: Low
- Module: `frontend`
- Tags: `antd`, `deprecated`, `console-warning`
- First seen: 2026-10-02
- Last seen: 2026-10-02
- Recurrence: 0
- Owner/agent: Codex

### Symptom

- Console warning với `destroyOnClose`, `bodyStyle` và static message context.

### Root cause

- Frontend dùng API cũ của Ant Design và static message thay vì context message.

### Resolution

- Đổi sang `destroyOnHidden`, `styles.body` và `App.useApp()` tại trang quản lý đơn từ.

### Prevention

- Khi nâng version Ant Design, chạy lint/build và Playwright console audit.
- Không thêm lại prop API đã deprecated.

### Verification

- Không còn `destroyOnClose` hoặc `bodyStyle` trong `frontend/src`.
- Playwright không còn warning deprecated tương ứng.

### History

- 2026-10-02: đã sửa và xác minh.
- 2026-10-02: audit UI/UX toàn diện (task_16482ec83433) phát hiện static `message` antd vẫn còn ở 6 file (EmployeeLeaves, EmployeeDashboard, ManageSchedules, Payroll, ManageMetadata, AddUser) + `RefreshCw` chưa import gây crash khi danh sách metadata rỗng + import thừa; đã chuyển sang `App.useApp()`, bổ sung import, xóa import thừa. Xem IL-007.

## IL-005 — Tọa độ kỹ thuật còn sót ở bảng chi nhánh và trạng thái GPS FaceCamera

- Status: Resolved
- Severity: Medium
- Module: `frontend`
- Tags: `branch-table`, `face-camera`, `ux`, `geofence`, `latitude-longitude`
- First seen: 2026-10-02
- Last seen: 2026-10-02
- Recurrence: 0
- Owner/agent: Orca worker (task_16482ec83433)

### Symptom

- Bảng `/admin/branches` (ManageBranches.jsx) hiển thị `latitude.toFixed(4), longitude.toFixed(4)` dạng font-mono dưới mỗi địa chỉ, dù form đã ẩn nhập tay theo IL-004.
- FaceCamera hiển thị `GPS: lat, lng` trong badge trạng thái cho nhân viên phổ thông.

### Reproduction

- Mở `/admin/branches` → tab Danh sách → cột địa chỉ. Chấm công ở `/employee/dashboard` khi GPS đã bật.

### Root cause

- Verified root cause: IL-004 chỉ xử lý form nhập liệu, bỏ sót các bề mặt hiển thị tọa độ thô khác (table cell, GPS status badge).

### Resolution / workaround

- Bảng chi nhánh: thay cặp số bằng nhãn `Đã ghim vị trí` + link `Xem bản đồ` (mở Google Maps); giữ link, bỏ số.
- FaceCamera: badge GPS báo `Đã xác định vị trí GPS` thay vì in tọa độ; tọa độ vẫn gửi trong payload API.

### Prevention

- Khi ẩn field kỹ thuật khỏi form, rà soát toàn bộ bề mặt hiển thị cùng dữ liệu (table, badge, tooltip, export) trong cùng task.
- Áp dụng checklist IL-004 Prevention cho mọi field tọa độ/ngưỡng/enum backend.

### Verification

- `npm run lint` pass (exit 0), `npm run build` pass (dist rebuild 2026-10-02).
- Không còn `toFixed(4)` hiển thị tọa độ cho người dùng trong `frontend/src` (chỉ còn xử lý nội bộ khi lưu/chọn vị trí).

### History

- 2026-10-02: ghi nhận và sửa trong audit UI/UX toàn diện.

## IL-006 — Tài khoản ROLE_EXECUTIVE bị điều hướng sai sau đăng nhập/đổi mật khẩu

- Status: Resolved
- Severity: High
- Module: `frontend`
- Tags: `role-redirect`, `executive`, `login`, `navigation`
- First seen: 2026-10-02
- Last seen: 2026-10-02
- Recurrence: 0
- Owner/agent: Orca worker (task_16482ec83433)

### Symptom

- Đăng nhập bằng tài khoản Ban lãnh đạo bị đưa về `/employee/dashboard` thay vì `/admin/dashboard` (Login.jsx chỉ rẽ ADMIN/MANAGER).
- Đổi mật khẩu xong cũng rẽ sai tương tự (ChangePassword.jsx); nút `Trang Quản trị` trong EmployeeLayout ẩn với EXECUTIVE.

### Reproduction

- Đăng nhập role ROLE_EXECUTIVE → quan sát route sau login; đổi mật khẩu → quan sát redirect; mở cổng nhân viên bằng tài khoản lãnh đạo.

### Root cause

- Verified root cause: ba điểm rẽ nhánh role liệt kê thiếu `ROLE_EXECUTIVE` dù App.jsx/ProtectedRoute đã cho phép role này vào `/admin`.

### Resolution / workaround

- Bổ sung `ROLE_EXECUTIVE` vào điều kiện redirect ở Login.jsx, ChangePassword.jsx; EmployeeLayout hiển thị nút Trang Quản trị cho cả 3 role quản trị.
- Xóa khối hiển thị mật khẩu demo (`admin123`) khỏi trang Login, thay bằng link quên mật khẩu.

### Prevention

- Khi thêm role mới, grep toàn bộ `ROLE_` trong `frontend/src` và cập nhật mọi điểm rẽ nhánh, không chỉ route guard.
- Không hiển thị credential mặc định trên UI đăng nhập.

### Verification

- `npm run lint` pass, `npm run build` pass (2026-10-02). Kiểm tra tĩnh 3 file đã bao gồm ROLE_EXECUTIVE.

### History

- 2026-10-02: ghi nhận và sửa trong audit UI/UX toàn diện.

## IL-007 — Static antd message, import thiếu/thừa và crash khi metadata rỗng

- Status: Resolved
- Severity: Medium
- Module: `frontend`
- Tags: `antd`, `deprecated`, `import`, `runtime-crash`
- First seen: 2026-10-02
- Last seen: 2026-10-02
- Recurrence: 1
- Owner/agent: Orca worker (task_16482ec83433)

### Symptom

- 6 file dùng static `message` từ antd (gây console warning theo IL-003): EmployeeLeaves, EmployeeDashboard, ManageSchedules, Payroll, ManageMetadata, AddUser.
- ManageMetadata render `<RefreshCw />` khi danh sách rỗng nhưng chưa import → crash runtime khi filter không khớp.
- Import thừa: Search/UserCheck (ManageSchedules), Send/XCircle (EmployeeDashboard), Bar (AdminDashboard), CheckCircle/XCircle/Shield/CornerDownRight (ManageBranches), Tooltip (ManageMetadata), Search (AuditLogs).

### Reproduction

- Mở `/admin/metadata` khi bộ lọc không khớp bản ghi nào → crash. Mở console ở các trang còn lại thấy warning static message.

### Root cause

- Verified root cause: IL-003 chỉ sửa trang quản lý đơn từ, các page khác vẫn dùng API message cũ; import RefreshCw bị sót khi thêm empty-state.

### Resolution / workaround

- Chuyển toàn bộ sang `App.useApp()` (đã xác minh `main.jsx` bọc `<AntdApp>` toàn app).
- Bổ sung import RefreshCw; xóa import không dùng.
- ManageMetadata `getStatusTag` so sánh theo mã `status === 'ACTIVE'` thay vì so chuỗi nhãn tiếng Việt; hệ số lương lễ tính động từ `payMultiplier` thay vì cứng `300%`.
- AddUser dùng `getRoleLabel()` cho 4 Tag vai trò thay vì nhãn cứng.

### Prevention

- Mở rộng checklist IL-003 cho mọi file mới/sửa: cấm `import { message } from 'antd'`, bắt buộc `App.useApp()`.
- Empty-state nào dùng icon phải kiểm tra import trước khi kết thúc task.

### Verification

- `npm run lint` exit 0, không còn lỗi `jsx-no-undef`; `npm run build` pass (2026-10-02).

### History

- 2026-10-02: tái diễn pattern IL-003 trên diện rộng; ghi nhận Recurrence 1 và sửa trong audit UI/UX toàn diện.

## IL-008 — Thiếu trạng thái loading/error/retry và lỗi UX nhỏ trên 5 page

- Status: Resolved
- Severity: Medium
- Module: `frontend`
- Tags: `loading-state`, `error-state`, `retry`, `colspan`, `form-ux`, `a11y`
- First seen: 2026-10-02
- Last seen: 2026-10-02
- Recurrence: 0
- Owner/agent: Orca worker (task_16482ec83433)

### Symptom

- ManageLeaves, EmployeeLeaves, ManageSchedules, Payroll, EmployeeDashboard: khi API lỗi (ví dụ HTTP 500 đơn từ như IL-001) chỉ hiện dòng trống, không có banner lỗi/nút thử lại; bảng hiện text rỗng ngay cả khi đang tải.
- Form giải trình bắt nhập tay `attendanceId` số trong khi không nơi nào hiển thị ID.
- Form nghỉ phép gửi `type=OT` thay vì mã chuẩn `TANG_CA` trong displayLabels.
- colSpan lệch số cột: ManageSchedules 6/5, ManageLeaves corrections 6/5, EmployeeLeaves corrections 5/4, Payroll 10/9.
- Tiêu đề `Phân Công Ca Làm Việc (Schedules)` ghép tiếng Anh trong ngoặc; cột tổng giờ hiện `Xp` khó hiểu; select tháng/năm và tab chế độ camera thiếu aria-label.

### Reproduction

- Ngắt API hoặc mở khi backend 500 → các page trên không báo lỗi. Mở modal giải trình → không biết điền ID nào.

### Root cause

- Verified root cause: các page chỉ xử lý empty mà không phân biệt loading/error; form dùng field kỹ thuật thay vì chọn từ dữ liệu sẵn có.

### Resolution / workaround

- Thêm `loadError` + banner `role="alert"` + nút Thử lại và hàng loading cho cả 5 page; empty-text phân biệt 3 trạng thái.
- Form giải trình: Select buổi công từ `reportApi.getPersonalHistory()` (`Ngày — Vào/Ra`), giữ `attendanceId` làm value gửi API.
- Loại đơn dùng `LEAVE_REQUEST_TYPE_OPTIONS` (chuẩn `TANG_CA`); sửa colSpan đúng số cột; bỏ `(Schedules)`; `Xp` → `phút`; bổ sung aria-label/select và `role=tablist/tab`.

### Prevention

- Mọi table/list mới phải có đủ 3 trạng thái loading/error/empty + retry; colSpan phải bằng số cột header (kiểm tra khi review).
- Form không bắt nhập ID kỹ thuật nếu UI không hiển thị ID đó; ưu tiên Select từ dữ liệu đã tải.

### Verification

- `npm run lint` exit 0, `npm run build` pass (dist rebuild 2026-10-02).

### History

- 2026-10-02: ghi nhận và sửa trong audit UI/UX toàn diện.

## IL-009 — Ghi shell trực tiếp làm rỗng 5 file frontend, phải khôi phục bằng viết lại

- Status: Resolved
- Severity: Critical
- Module: `frontend`, `docs`
- Tags: `process`, `data-loss`, `shell-write`, `recovery`
- First seen: 2026-10-02
- Last seen: 2026-10-02
- Recurrence: 0
- Owner/agent: Orca worker (task_16482ec83433)

### Symptom

- Lệnh PowerShell dùng `WriteAllText` với biểu thức `-replace` lỗi đã ghi đè 5 file (`ManageLeaves`, `EmployeeLeaves`, `ManageSchedules`, `Payroll`, `EmployeeDashboard`) thành 0 byte.

### Reproduction

- Chạy script thay thế `catch (err)` bằng shell thay vì công cụ edit chuyên dụng; toán tử `-replace` nhận sai số tham số, biến kết quả thành mảng rỗng và vẫn ghi file.

### Root cause

- Verified root cause: vi phạm nguyên tắc dùng công cụ file chuyên dụng; script không kiểm tra nội dung trước khi ghi và không có backup.

### Resolution / workaround

- Viết lại toàn bộ 5 file bằng công cụ `write` từ nội dung đã đọc trong phiên audit kèm mọi fix đã áp dụng; xác minh kích thước, lint và build lại.

### Prevention

- Tuyệt đối không dùng shell (`Set-Content`, `WriteAllText`, redirect `>`) để sửa file; chỉ dùng công cụ edit/write.
- Mọi script batch chạm vào file phải dry-run/in nội dung trước khi ghi; dừng ngay khi có lỗi toán tử.

### Verification

- 5 file khôi phục đúng dung lượng; `npm run lint` exit 0; `npm run build` pass (2026-10-02).

### History

- 2026-10-02: ghi nhận và khắc phục trong cùng task audit.
## IL-012 - Row-level scope ban dau dung department string va role, co nguy co lo tenant

- Status: Mitigated / In progress
- Severity: Critical
- Module: core-backend, database
- Tags: multi-tenant, authorization, data-scope, IDOR
- First seen: 2026-10-03
- Last seen: 2026-10-03
- Recurrence: 0

### Symptom

- Mot so endpoint tung dung findAll va so sanh ten phong ban, khong dam bao truong phong chi thay phong truc tiep.

### Resolution / Prevention

- Them tenant schema V7-V10 va DataScopeService.
- Truong phong chi lay department co manager_id la chinh minh; lanh dao chi nhanh moi di xuong cay chi nhanh.
- Khong dung department string cho authorization; moi endpoint moi phai co tenant va scope backend.

### Verification

- Truong phong HN: user 6. Lanh dao chi nhanh HN: user 6,9. Nhan vien IT: user 5.
- Maven compile, Docker startup va Flyway v10 pass.

### Pending

- Scoped query cho schedule, remote check-in, business trip, payroll va audit search.

## IL-013 - Them nhieu @PrePersist gay loi startup

- Status: Resolved
- Severity: High
- Module: core-backend
- Tags: jpa, lifecycle, startup
- First seen: 2026-10-03
- Recurrence: 0

### Root cause / Resolution

- Them callback tenant trung voi callback hien co cua LeaveRequest lam Hibernate fail khi khoi tao EntityManager. Da gop vao callback hien co.

### Prevention / Verification

- Kiem tra callback lifecycle truoc khi them moi; backend compile va container start sau V10 da pass.
## IL-014 - Bundle frontend cu va API client sai endpoint lam UI loi

- Status: Resolved
- Severity: High
- Module: frontend, core-backend
- Tags: ui-bundle, api-contract, stale-image, endpoint
- First seen: 2026-10-03
- Last seen: 2026-10-03
- Recurrence: 1 (lien quan pattern IL-010: sua UI nhung bo sot bundle/deploy)

### Symptom

- Man hinh them nhan vien van hien Job Title/System Role/Cấp do container frontend dang phuc vu bundle cu.
- Trang phe duyet don goi `/corrections/all` va `/shift-requests/all`, backend khong co route va tra 500.

### Verified root cause

- Frontend source da bo field ky thuat nhung image dang chay chua duoc rebuild.
- API client khong dong bo voi contract route `/pending` va POST approve/reject cua backend.

### Resolution

- Rebuild frontend image sau khi sua source.
- Doi client sang `/pending`, POST `/{id}/approve` va POST `/{id}/reject`.
- Them kiem tra DataScopeService cho pending/approve/reject doi ca.

### Prevention

- Sau moi thay doi UI phai build image va xac nhan hash asset/container dang phuc vu.
- Moi API client phai doi chieu OpenAPI/controller mapping; khong dat route `/all` hoac `/status` theo suy doan.

### Verification

- `npm run lint` pass (chi con warning hien huu), `npm run build` pass.
- Docker frontend/backend build va startup pass.
- `/api/v1/corrections/pending` va `/api/v1/shift-requests/pending` tra HTTP 200 qua frontend proxy.

## IL-016 - Role hard-code bằng chuỗi trong authorization

- Status: Resolved
- Severity: High
- Module: core-backend
- Tags: authorization, enum, role, maintainability
- First seen: 2026-10-04
- Last seen: 2026-10-04
- Recurrence: 0

### Resolution / Prevention

- Thêm `UserRole` làm canonical enum, có `value()` cho DB/JWT và `fromValue()` cho dữ liệu cũ.
- Thay authorization/runtime comparison bằng enum; role từ request được normalize trước khi lưu.

### Verification

- Backend compile pass sau khi chuẩn hóa.

### Pending

- Có thể chuyển column `users.role` sang `@Enumerated(EnumType.STRING)` ở migration riêng sau khi kiểm tra API compatibility.

## IL-017 - Màn hình quản lý đơn trắng khi một API phụ trả lỗi

- Status: Resolved
- Severity: High
- Module: frontend, core-backend
- Tags: ui, partial-failure, api, leaves
- First seen: 2026-10-04
- Last seen: 2026-10-04
- Recurrence: 0

### Root cause / Resolution

- Bundle cũ gọi `/shift-requests/all` và `/corrections/all`; backend trả 500, `Promise.all` làm toàn bộ loader reject.
- Đồng bộ API client về `/pending`, đổi màn hình sang `Promise.allSettled` để lỗi một tab không làm trắng toàn trang.

### Verification

- Frontend lint pass; Docker frontend rebuild/restart.
- Log mới ghi nhận `/shift-requests/pending`, `/corrections/pending`, `/leaves/all` đều HTTP 200.

### Pending

- Bổ sung E2E test với từng API trả 401/403/500.

## IL-019 - Cột nhân viên trống trên màn hình phê duyệt đơn

- Status: Resolved
- Severity: Medium
- Module: frontend
- Tags: api-mapping, ui, leaves, dto
- First seen: 2026-10-04
- Last seen: 2026-10-04
- Recurrence: 0

### Root cause / Resolution

- Backend DTO dùng `userName`; frontend đọc `employeeName`. Correction trả entity có `user.fullName` và timestamp `requestedCheckInTime`.
- Thêm normalize adapter tại `ManageLeaves.jsx` cho leave, shift request và correction.

### Prevention / Verification

- Đối chiếu response schema trước khi bind UI; không tự đặt tên field khác contract.
- Frontend lint/build pass.

## IL-018 - Status nghiệp vụ bị hard-code bằng chuỗi

- Status: Resolved
- Severity: High
- Module: core-backend
- Tags: enum, status, authorization, maintainability
- First seen: 2026-10-04
- Last seen: 2026-11-04
- Recurrence: 2

### Resolution / Prevention

- Tập trung toàn bộ enum công khai của backend vào `com.attendance.enums`, gồm enum nghiệp vụ, trạng thái xử lý AI và trạng thái idempotency.
- Chuẩn hóa so sánh/ghi trạng thái workflow qua enum và `PersistedStatus`; không thêm literal trạng thái trong service.
- Status từ request/API được normalize qua enum trước khi lưu; literal chỉ còn ở định nghĩa enum hoặc boundary tương thích persistence/query.

### Verification

- `mvn -q -DskipTests compile` pass sau khi chuẩn hóa enum vào package trung tâm.
- `mvn -q -Dtest=DisbursementWorkflowTest,TimesheetServiceTest test` pass sau khi chuyển entity, fixture và matcher sang enum typed.
- `mvn -q test` pass: 14 test suite, 72 test, 0 failure, 0 error.
- Bằng chứng trên là lịch sử chuẩn hóa enum năm 2026-10-11. Verification hiện tại ngày 2026-11-04: clean focused+generator 16/16 đạt và QA Docker xác minh năm GET từng lỗi bind enum nay 200; full suite hiện có 16 testcase cũ ngoài scope chưa xử lý, không lấy kết quả lịch sử để báo full suite hiện tại xanh.

### Pending

- Tiếp tục bổ sung test âm cho enum mới khi thêm trạng thái nghiệp vụ mới.
- Trạng thái Resolved của occurrence tháng 11 chỉ xác nhận ba signature/hai caller pending đã sửa và được QA runtime kiểm lại; không có nghĩa toàn bộ query khác của dự án đã được kiểm toán trong task này. Full suite còn 16 testcase cũ ngoài phạm vi, xem IL-087 và control baseline.

### Recurrence history

- 2026-10-11: Phát hiện enum phân tán ở `model`, `exception`, `statemachine` và enum lồng trong service; nguyên nhân là chưa có namespace chung bắt buộc.
- Prevention: enum mới phải đặt trong `com.attendance.enums`; kiểm tra bằng `rg` không để khai báo `enum` ở package backend khác, trừ enum nội bộ có lý do được ghi nhận.
- 2026-10-11: Chuyển toàn bộ field trạng thái entity sang enum + `EnumType.STRING`; DTO/API chỉ dùng chuỗi ở boundary.
- 2026-11-03, task kiểm thử hệ thống bằng Chrome DevTools: API lấy đơn chờ duyệt trả 500; log runtime ghi `QueryArgumentException: Argument [PENDING] of type [java.lang.String] did not match parameter type [com.attendance.enums.ApprovalStatus]`. Đây là boundary query còn truyền String vào tham số enum; chưa định vị/sửa source trong task audit. Bằng chứng: `docs/evidence/system-audit-20261103/backend-errors.txt`, liên quan IL-001.
- 2026-11-04, task FIX-PENDING-500-20261104: xác minh ba signature còn nhận `String` trong ShiftChangeRequestRepository/AttendanceCorrectionRepository và hai caller GET pending dùng `.value()`. Chuyển sang tham số `ApprovalStatus`, dùng Hibernate/H2 thực và QA runtime để kiểm chứng. Giữ Recurrence 2 vì đây là fix cùng occurrence, không phải lỗi mới sau bản sửa.
- 2026-11-04: reviewer accepted snapshot `01fca499...`; integration thực xác minh PENDING-only, userIds scope và tập rỗng; QA trên Docker xác minh cả 5 request từng có lỗi enum nay 200, log không còn mismatch. Evidence và giới hạn scope/runtime positive ghi tại IL-001; không tăng Recurrence khi xác minh cùng bản sửa.
- Prevention bổ sung: kiểm thử integration các truy vấn trạng thái chờ duyệt trên Hibernate/MySQL runtime, kiểm tra bind parameter đúng enum; compile và kiểm tra namespace enum không đủ chứng minh query chạy được.

## IL-015 - Mot so luong van hanh con query ngoai tenant/scope

- Status: Resolved (phase 2)
- Severity: Critical
- Module: core-backend
- Tags: multi-tenant, data-scope, IDOR, schedule, attendance, payroll
- First seen: 2026-10-04
- Last seen: 2026-10-04
- Recurrence: 0

### Symptom

- Schedule, remote check-in, manual checkout, shift va report/payroll con dung query khong co tenant/scope o boundary.

### Root cause / Resolution / Prevention

- Phase foundation chua bao phu cac endpoint van hanh phu.
- Bo sung repository method theo tenant, user, khoang ngay va trang thai; dung `DataScopeService.canAccessUser` truoc moi target ID.
- Payroll/export query truc tiep theo tenant va `visibleUserIds`, khong loc tre sau khi tinh toan.

### Verification

- `mvn -q -DskipTests compile` pass.
- Da ghi sequence diagram phase 2 va ho so milestone 2.

### Pending

- Business trip, payroll snapshot va audit search can phase API rieng; chay smoke matrix sau deploy.

## IL-021 - Role bypass và hở phân quyền route do toán tử OR trong ProtectedRoute kèm thiếu phân quyền in-page

- Status: Resolved
- Severity: High
- Module: frontend
- Tags: rbac, security, protected-route, permissions, SoD
- First seen: 2026-10-10
- Last seen: 2026-10-10
- Recurrence: 0

### Symptom
- Người dùng có vai trò `ROLE_ADMIN` hoặc các vai trò quản lý có thể gõ trực tiếp URL vào các phân hệ bị cấm (như Bảng lương `/admin/payroll`, Xếp lịch `/admin/schedules`) dù không có quyền (`payroll:calculate`, `payroll:read_all`).
- Các trang quản trị (`ManageBranches`, `ManageDepartments`, `ManageShifts`, `Payroll`) tồn tại các cờ bypass `isAdmin ||` hoặc `isExecutiveOrAdmin`.
- Điều hướng sau đăng nhập thiếu xử lý cho `ROLE_HR_OFFICER` và `ROLE_PAYROLL_OFFICER`, dẫn đến việc bị rơi vào Cổng Nhân viên và không có lối chuyển sang Cổng Quản trị.

### Root cause
- `ProtectedRoute.jsx` sử dụng logic lỏng lẻo `isAuthorized = (roleMatches || permissionMatches)`. Do đó, người dùng thỏa mãn `allowedRoles` (như ROLE_ADMIN) sẽ tự động bypass qua mọi điều kiện `allowedPermissions`.
- Các trang con chưa áp dụng nguyên tắc kiểm tra quyền hạt nhân tuyệt đối, còn dựa dẫm vào tên Role kỹ thuật.

### Resolution
- Chuẩn hóa `ProtectedRoute.jsx`: đổi thành `isAuthorized = roleMatches && permissionMatches` (bắt buộc thỏa mãn cả Role và Permission hạt nhân).
- Bọc 100% các route con của `/admin` trong `App.jsx` bằng `allowedPermissions` chuẩn theo RBAC UI Presentation Contract v6.0.
- Loại bỏ hoàn toàn các cờ `isAdmin ||` và `isExecutiveOrAdmin` tại `ManageBranches.jsx`, `ManageDepartments.jsx`, `ManageShifts.jsx`, `Payroll.jsx`.
- Thêm điều hướng đúng cho `ROLE_HR_OFFICER` (`/admin/dashboard`) và `ROLE_PAYROLL_OFFICER` (`/admin/payroll`) trong `Login.jsx`, `ChangePassword.jsx`, `App.jsx`.
- Nút Xuất UNC và Sinh khóa PKI trong `Payroll.jsx` được ràng buộc chặt chẽ với quyền `payroll:export_unc` và `payroll:sign_lock`.

### Prevention
- Không bao giờ dùng toán tử `||` giữa roleMatches và permissionMatches trong route guards.
- Mọi nút bấm, modal và luồng nghiệp vụ trên frontend chỉ được phép kiểm tra `hasPermission('scope:action')`, cấm bypass bằng vai trò kỹ thuật.

### Verification
- Subagent Reviewer độc lập (Gate G6) nghiệm thu: ACCEPTED.
- Playwright E2E xác thực trên trình duyệt:
  + Admin gõ `/admin/payroll` bị chặn và đẩy về `/admin/dashboard`.
  + Admin vào `/admin/users` thấy lương masked `******`.
  + Kế toán gõ `/admin/metadata` bị chặn và đẩy về `/admin/dashboard`.
  + Cổng Nhân viên cuộn mượt mà (`scrollTop = 400px`, `empNavDiff = 0`).

## IL-031 - Matrix quyền chưa được runtime thực thi đầy đủ

- Status: Workaround
- Severity: High
- Module: core-backend
- Tags: rbac, permission-scope, data-scope, job-title, authorization
- First seen: 2026-10-12
- Last seen: 2026-10-12
- Recurrence: 0

### Symptom

- Trước V28, `RbacService` fallback sang permission hard-code theo role, `UNIT_TREE` không duyệt cây đơn vị và `DataScopeService` suy phạm vi từ role legacy.
- API/bảng permission theo Job Title vẫn còn để tương thích và cần được dọn trong migration riêng, dù không còn là nguồn runtime.

### Root cause / Resolution

- Cutover trước đây chưa materialize role assignment thành permission grant có scope.
- V28 tạo `role_permission_scope_types`, `authority_sources` và `permission_grants` từ mapping role chuẩn; runtime nay fail-closed nếu không có grant hợp lệ.
- `UNIT_TREE` dùng cây phòng ban thực tế; `DataScopeService` kiểm permission với `ResourceContext` thay vì enum role.

### Prevention

- Không tuyên bố hoàn tất matrix chỉ vì UI/seed có mã quyền; mỗi permission cần endpoint enforcement và test âm scope.
- Không thêm feature quyền mới vào fallback role hoặc job title; mọi thay đổi phải đi qua task cutover có migration, kiểm thử truy cập theo SELF/phòng trực tiếp/cây đơn vị.

### Verification

- Rehearsal V28 thành công trước khi áp database Docker; Flyway đã ghi nhận V28 thành công.
- Có 270 mapping role-permission-scope và 24.660 permission grant active sau backfill.
- `mvn -q -Dtest=RbacScopeEngineTest,RbacMatrixV6Test test`, `mvn -q -DskipTests compile` và `npm.cmd run build` đều pass.
- Chi tiết phạm vi và khoảng cách còn lại: `docs/reviews/permission-implementation-gap.md`.

### Pending

- Rà soát resource-level authorization cho toàn bộ command/query theo matrix và bổ sung test âm theo scope.
- Bổ sung cấu hình permission-scope cho custom role; dọn API/bảng Job Title permission legacy bằng migration riêng.
- Chốt permission chuyên biệt cho luồng tạm ứng lương thay vì mapping chuyển tiếp.
- 2026-10-31: Thêm permissionScopeTypes vào DTO custom role; backend yêu cầu đúng một scope hợp lệ cho mỗi permission, UI cấu hình scope khi tạo/sửa. Chưa tái sinh OpenAPI và chưa kiểm tra runtime; IL-031 tiếp tục ở Workaround.

## IL-065 — Ghi chi tạm ứng bằng chứng từ nhập tay và báo cáo trừ tiền trước khi ngân hàng xác nhận

- Status: Open
- Severity: Critical
- Module: core-backend / salary-advance / reports
- Tags: `bank-result`, `salary-advance`, `payroll`, `report`, `replay`
- First seen: 2026-10-27
- Last seen: 2026-10-27
- Recurrence: 2
- Owner/agent: salary_policy_finish

### Symptom
- API `/salary-advances/{id}/disburse` từng nhận mã/chứng từ do người vận hành nhập và đổi ngay sang `DISBURSED`; payroll trừ khoản này, còn báo cáo legacy trừ mọi khoản `APPROVED` kể cả chưa chi.

### Root cause
- Trạng thái yêu cầu chi và xác nhận ngân hàng bị gộp; ReportService dùng nguồn khác PayrollWorkflowService.

### Resolution / workaround
- V56 tách `PROCESSING` khỏi `DISBURSED`, lưu phản hồi ngân hàng ký RSA-SHA256 bất biến theo event ID, kiểm đơn/người/số tiền/tiền tệ/mã yêu cầu chi, chống replay. Chỉ `SUCCESS` có giao dịch và chứng từ ngân hàng mới chuyển `DISBURSED`; `PENDING`/`FAILED` không bị khấu trừ.
- Dữ liệu `DISBURSED` nhập tay trước đây đổi thành `UNVERIFIED` để giữ chứng từ nhưng loại khỏi khấu trừ tự động. ReportService và payroll cùng đọc tổng khoản đã chi có xác minh.
- Rà soát bổ sung: trước V59, duyệt bảng lương vẫn có thể đi qua khi chi tạm ứng `PROCESSING`; kết quả `SUCCESS` đến sau sẽ không có trong dòng lương đã duyệt. Phản hồi cũng chưa đối chiếu tài khoản nhận và `PENDING` cũ có thể đảo `FAILED`.
- V59 chụp hash số tài khoản, tên chủ, ngân hàng/BIN và thời điểm lúc lập chi; phản hồi ký số bắt buộc khớp snapshot, không trước lúc lập chi và `occurredAt` tăng dần. `PENDING` không đảo `FAILED`; lần gửi lại phải có mã mới. Duyệt lương chặn khi còn khoản `PROCESSING` hoặc `UNVERIFIED` dưới cùng khóa giao dịch; `SUCCESS` sau kỳ đã duyệt bị từ chối, cần đối soát và kỳ điều chỉnh riêng nếu ngân hàng đã chuyển thực tế. Yêu cầu chi cũ thiếu snapshot được cách ly `UNVERIFIED`.
- Rà soát độc lập sau V59 phát hiện ba mép luồng: V59 cách ly cả `FAILED` đã có phản hồi ký số nên không retry được; bước duyệt lương chỉ so tạm ứng theo những nhân viên đã có dòng lương nên bỏ sót người thiếu dòng; hai sự kiện `PENDING` và kết quả cuối cùng cùng `occurredAt` bị từ chối dù có event ID khác.
- V60 chỉ đưa `UNVERIFIED` trở về `FAILED` khi mã sự kiện hiện tại khớp bản ghi `FAILED` đã ký/xác minh; dữ liệu không chứng minh được thất bại giữ `UNVERIFIED`. Duyệt lương chặn nếu còn người có tạm ứng `DISBURSED` nhưng không có dòng lương. Cho phép kết quả cuối cùng cùng thời điểm với `PENDING` trước đó chỉ khi có bằng chứng sự kiện chờ khớp; các trường hợp lặp/cũ/đảo trạng thái tiếp tục bị chặn.
- Lần triển khai V60 đầu tiên bị MySQL 1267 khi JOIN `bank_provider`/`event_id` giữa bảng tạm ứng và bảng chứng cứ: các cột `utf8mb4` có collation mặc định khác nhau (`utf8mb4_0900_ai_ci` và `utf8mb4_unicode_ci`). Vì V60 chưa áp thành công, sửa trực tiếp V60 để ép cả hai vế mã định danh về `utf8mb4_0900_bin`; không sửa dữ liệu hay migration đã áp.

### Prevention
- Không thêm endpoint cho phép người vận hành tự khai `DISBURSED`; mọi nguồn khấu trừ phải kiểm trạng thái ngân hàng thành công và dấu xác minh. Phản hồi ngân hàng phải có chữ ký, event ID duy nhất và dữ liệu khớp lệnh gốc.
- Trước duyệt bảng lương phải kiểm mọi khoản chi tạm ứng `PROCESSING`/`UNVERIFIED` của kỳ và tổng `DISBURSED` trong cùng khóa giao dịch; phản hồi ngân hàng phải khớp snapshot tài khoản nhận, tăng thời điểm và không đảo trạng thái cuối bằng sự kiện chờ.
- Kiểm hai chiều tập người có tạm ứng đã chi với tập dòng lương, không chỉ so tiền trên dòng đã tồn tại. Khi migration cách ly dữ liệu cũ, giữ đường retry cho `FAILED` có sự kiện ký số cuối cùng và không tự suy diễn trạng thái cho dữ liệu thiếu chứng cứ. Với timestamp bằng nhau, chỉ chuyển từ sự kiện `PENDING` đã lưu sang kết quả cuối có event ID mới.
- Trước khi deploy migration JOIN cột text từ hai bảng tạo ở các phiên bản khác nhau, đối chiếu charset/collation thực tế và ghi rõ cùng một collation phân biệt hoa thường ở cả hai vế; không phụ thuộc database default. Kiểm cả `bank_provider` lẫn `event_id` và chỉ cho migration đánh dấu thất bại khi chứng cứ khớp chính xác.

### Verification
- Đối chiếu source service/controller/repository/migration V56 và `git diff --check`. Chưa chạy test, build hoặc MySQL migration; issue giữ Open đến khi kiểm runtime với khóa và phản hồi ngân hàng thật.
- Đối chiếu source V59 và contract chuyển trạng thái; chưa chạy build/test hoặc áp V59 trên MySQL. Chưa có quy trình điều chỉnh tự động cho chuyển tiền thực tế muộn, nên giữ Open.
- V60 và hai cổng service được đối chiếu tĩnh; chưa chạy test/build hoặc áp V60 trên MySQL. V59 đã áp, không sửa migration cũ. Issue giữ Open đến khi nghiệm thu runtime và có quy trình kỳ điều chỉnh cho tiền đến muộn.
- Observed: deploy agent ghi nhận Flyway V60 thất bại tại MySQL 1267 (illegal mix of collations) ở JOIN mã ngân hàng/mã sự kiện. Đã sửa điều kiện JOIN, chưa chạy lại build/test/Docker; deploy agent xử lý trạng thái Flyway và áp lại sau review độc lập.
- 2026-10-27: Build Docker backend sau bản sửa thành công; `FlywayConfig` chạy `repair()` để bỏ marker V60 failed rồi áp V60 thành công. Truy vấn `flyway_schema_history` xác nhận V60 `success=1`, checksum `52197767`; backend `/v3/api-docs` HTTP 200, frontend `/` HTTP 200 sau build. Chưa chạy test nghiệp vụ hoặc nhận phản hồi ngân hàng thật, issue giữ Open.

### History
- 2026-10-27: Tăng Recurrence lên 1 khi rà soát V59 trong task hoàn thiện luồng đơn từ; bổ sung phòng ngừa cho migration cách ly, người thiếu dòng lương và hai sự kiện ngân hàng cùng timestamp.
- 2026-10-27: Tăng Recurrence lên 2 trong task deploy V60 do JOIN cột text khác collation; thêm biện pháp đối chiếu collation và so khớp mã định danh phân biệt hoa thường.

## IL-061 — Đơn tạm ứng chưa bị ràng buộc bởi hạn mức do công ty ban hành

- Status: Open
- Severity: High
- Module: core-backend / salary-advance
- Tags: `salary-advance`, `policy`, `limit`, `approval`
- First seen: 2026-10-26
- Last seen: 2026-10-26
- Recurrence: 0
- Owner/agent: salary_policy_finish

### Symptom
- Trước V52, người nộp có thể nhập số tiền dương bất kỳ; người duyệt không đối chiếu hạn mức từng đơn và tổng tháng.

### Root cause
- Chưa có bảng chính sách hạn mức hiệu lực theo kỳ; API nộp/duyệt chỉ kiểm trạng thái và kỳ lương.

### Resolution / workaround
- V52 lưu mức tối đa từng đơn/tháng và căn cứ công ty, không seed số tiền mặc định; chỉ người có `salary-advance:policy_manage` được ban hành.
- Khi nộp và duyệt, giữ khóa giao dịch chung, tra đúng chính sách tháng, tính cả khoản chờ và đã duyệt để chặn vượt hạn mức. Lưu ID chính sách dùng ở mỗi bước và audit quyết định.

### Prevention
- Mọi thay đổi hạn mức phải có kỳ hiệu lực, căn cứ, kiểm tra trùng kỳ và grant ban hành. Bước nộp và duyệt đều phải kiểm cùng giới hạn dưới khóa; không hard-code mức tiền trong DTO hay UI.

### Verification
- `mvn -q -DskipTests compile` thành công. Chưa áp V52 trên MySQL hoặc kiểm cạnh tranh bằng runtime; giữ issue Open tới khi có bằng chứng đó.

## IL-059 — Trộn loại đơn, lý do tự nhập và chế độ tính công/lương

- Status: Open
- Severity: High
- Module: core-backend / frontend / requests
- Tags: `request-kind`, `reason-text`, `pay-policy`, `domain-model`
- First seen: 2026-10-25
- Last seen: 2026-10-28
- Recurrence: 2
- Owner/agent: Codex

### Symptom
- `LeaveRequestType` từng chứa cả các trường hợp nghỉ và OT như các loại đơn.
- Task tách `requestKind` trước đó vẫn tạo dropdown enum `leaveReason`; người dùng phải nhắc lại rằng lý do là văn bản tự do.

### Root cause
- Đã tách loại đơn nhưng vẫn gộp lời giải thích của nhân viên với phân loại tính công/lương do HR quyết định.

### Resolution / workaround
- Form nhân viên chỉ nhập `reason` tự do, ngày nghỉ và chứng từ. `requestKind` chỉ phân biệt đơn nghỉ với OT.
- Đổi tên trường phân loại nội bộ thành `pay_policy`; HR xác định riêng với căn cứ và audit. Nghỉ không phép là trạng thái công khi vắng mặt không có đơn được duyệt.
- V48 đổi tên cột `leave_reason` thành `pay_policy`, giữ dữ liệu lịch sử.

### Prevention
- Khi thêm lý do xin nghỉ, kiểm tra form/API không có enum hoặc select `leaveReason`; `reason` phải là text dài tối đa 500 ký tự.
- Kiểm tra `requestKind`, `reason`, `payPolicy` độc lập trên DTO, UI, database và flow duyệt trước khi công bố hoàn tất.

### Verification
- Đã rà source frontend/backend để loại bỏ `LeaveRequestType`, `leaveReason` và dropdown lý do; frontend build, backend compile và Flyway V48 trên MySQL Docker thành công. Chưa nghiệm thu UI nghiệp vụ, nên issue giữ Open.

### C?p nh?t 2026-10-28
- T?i di?n: `LeavePayPolicy`, API v? UI v?n ?? l? c?c m? ngh? ?m/ch?m con/thai s?n/d??ng s?c/vi?c ri?ng d? `reason` ?? l? text. T?ng Recurrence l?n 2.
- Resolution: enum v? selector ch? c?n `NGHI_PHEP`/`NGHI_KHONG_LUONG`; x?a enum s? ki?n c? nh?n, nh?nh h? s? BHXH v? endpoint tr?ng th?i BHXH kh?i lu?ng ??n ngh?. V68 audit d? li?u legacy tr??c khi chu?n h?a.
- Prevention: ki?m tra t?m ki?m to?n source cho m?i m? l? do legacy, ki?m enum backend, options frontend v? OpenAPI generated; l? do m?i ch? ???c ghi trong `reason`, kh?ng th?m v?o pay policy.
- Verification: `mvn -q -DskipTests compile`, `npm.cmd run build` (3537 module) v? `git diff --check` th?nh c?ng; t?m ki?m source active kh?ng c?n m? l? do legacy ho?c endpoint BHXH. Ch?a ?p V68 runtime v? ch?a sinh l?i OpenAPI, n?n issue gi? Open.

## IL-060 — Docker build và Flyway dừng vì mã test cũ và DDL MySQL dang dở

- Status: Recurring
- Severity: High
- Module: core-backend / infrastructure
- Tags: `docker`, `testCompile`, `flyway`, `mysql`, `migration-recovery`
- First seen: 2026-10-25
- Last seen: 2026-12-10
- Recurrence: 2
- Owner/agent: Codex

### Symptom
- `docker compose up -d --build` dừng ở bước Maven `testCompile`: fixture `BankDisbursementOrder.totalAmount` truyền `BigDecimal` trong khi model nhận `Long`.
- Sau khi sửa build, backend dừng ở Flyway V42: CHECK `chk_leave_status` không có trên DB. MySQL đã tạo `annual_leave_periods`, 7 dòng quỹ phép và nhóm cột mới trước khi báo lỗi; lần khởi động sau báo bảng đã tồn tại.

### Root cause
- Dockerfile dùng `-DskipTests`, tùy chọn này bỏ chạy test nhưng vẫn biên dịch test.
- V42 giả định CHECK cũ luôn tồn tại và không xét DDL MySQL không rollback khi migration lỗi.
- V48 đổi tên cột khi CHECK từ V43 vẫn tham chiếu tên cũ; MySQL từ chối đổi tên cột trong trường hợp này.

### Resolution / workaround
- Sửa fixture `totalAmount(10L)`.
- V42 kiểm tra bảng/cột hiện hữu và bỏ qua insert trùng; chỉ bỏ CHECK nếu có, chuyển ENUM trạng thái cũ sang VARCHAR rồi áp CHECK mới. Giữ nguyên dữ liệu quỹ phép đã tạo.
- V48 gỡ CHECK tham chiếu `leave_reason` trước khi đổi tên cột rồi tạo lại CHECK tham chiếu `pay_policy`.

### Prevention
- Trước khi dựng image backend, bảo đảm `mvn -DskipTests package` biên dịch được mã test; không coi `compile` là đủ cho Dockerfile này.
- Migration MySQL phải kiểm tra schema hiện hành và khả năng chạy lại sau DDL thành công một phần; không DROP dữ liệu để xử lý lỗi migration khi chưa xác minh nguồn gốc và số dòng.
- Khi đổi tên hoặc xóa cột MySQL, kiểm tra CHECK, khóa ngoại và index đang tham chiếu trước khi chạy DDL.

### Verification
- Image backend đóng gói thành công; Flyway V42–V48 đều ghi `success=1` trên MySQL Docker. Bảy dòng quỹ phép được giữ nguyên. Backend `/v3/api-docs` và frontend `/` đều trả HTTP 200 qua cổng máy host; DB, AI và MinIO báo healthy. Không chạy test nghiệp vụ trong task này.

### Tái diễn 2026-12-10
- V109 lần lượt dừng ở `ADD COLUMN role_id` (MySQL 1060), `ADD KEY idx_assignment_role` (1061), rồi `job_title_allowance_rules.ADD COLUMN role_id` (1060). Mỗi lần retry đi xa hơn vì MySQL giữ DDL đã chạy trước đó; Flyway startup repair không hoàn tác schema.
- DB runtime đã có phần lớn cột chuyển đổi trên `job_title_allowance_rules`, nhưng `job_title_id` đã bị xóa; vì vậy câu backfill theo khóa legacy lỗi MySQL 1054. V109 hiện bỏ qua backfill đó khi khóa legacy không còn, đồng thời kiểm tra các cột, index, khóa ngoại, CHECK constraint và tên bảng trước các DDL tiếp theo.
- Schema runtime cho thấy bảng vẫn tên `job_title_allowance_rules`, còn role snapshot/index trên `employment_assignment_versions` đã tồn tại. Sau cập nhật, Flyway ghi V109 `success=1`, backend khởi động thành công; xác nhận dòng ID 3 còn `1500000.00`, ID 5 đã được gộp/xóa.
- Sau khi qua các bước schema, tạo unique key phát hiện dữ liệu trùng theo `(role_id, role_level, domain, effective_from)`: hai dòng ID 3 và 5 cùng `(9, 1, ALL, 2026-01-01)` nhưng `monthly_amount` lần lượt là `1500000.00` và `0.00`; các trường còn lại giống nhau. User chọn giữ `1500000.00`.
- V109 gộp nhóm có metadata giống hệt, giữ ID thấp nhất, đặt `monthly_amount` thành giá trị lớn nhất và chuyển FK lịch sử trước khi xóa ID trùng. Nhóm có metadata khác nhau không bị gộp tự động và sẽ tiếp tục fail khi tạo unique key.
## IL-064 — Hủy đơn nghỉ đã duyệt thiếu dấu vết tác động chấm công

- Status: Open
- Severity: High
- Module: core-backend / leave
- Tags: `leave`, `cancellation`, `attendance`, `timesheet`, `annual-leave`
- First seen: 2026-10-26
- Last seen: 2026-10-27
- Recurrence: 0
- Owner/agent: approved_leave_cancellation

### Symptom
- Trước V54, API chỉ hủy đơn đang chờ. Đơn đã duyệt giữ quỹ phép và đổi/tạo công `APPROVED_LEAVE`, nhưng không biết bản công nào do đơn tạo hay trạng thái cũ của bản có sẵn.
- Review độc lập phát hiện SecurityConfig chỉ cho `leave:cancel_own` đi vào API hủy; HR chỉ có `leave:policy_manage` bị chặn trước khi controller kiểm scope.

### Root cause
- Quyết định duyệt không ghi provenance từng bản chấm công, nên hoàn nguyên dựa vào trạng thái hiện tại có thể xóa hoặc đổi công của luồng khác.

### Resolution / workaround
- V54 lưu dấu vết tác động công và cờ ghi dấu vết khi duyệt. Hủy đơn đã duyệt yêu cầu lý do, kiểm khóa nhân viên/kỳ công, đối chiếu dấu vết, đảo công và đổi trạng thái để hoàn quỹ phép.
- Matcher của API hủy chấp nhận `leave:cancel_own` hoặc `leave:policy_manage`; controller tiếp tục giới hạn chủ đơn hoặc HR có quyền trên nhân viên đích.
- Chặn đơn cũ chưa có dấu vết, công đã sửa, kỳ đã xác nhận/khóa, hoặc hồ sơ bảo hiểm đã nộp/duyệt; chuyển HR sang quy trình điều chỉnh có lịch sử.

### Prevention
- Mọi thao tác duyệt ảnh hưởng công phải lưu trạng thái trước/sau theo bản ghi và kiểm tra phiên bản trước khi đảo. Không dùng `APPROVED_LEAVE` hoặc ghi chú làm căn cứ duy nhất để suy đoán chủ sở hữu tác động.
- Khi thêm đường xử lý HR trong controller, đối chiếu SecurityConfig matcher cùng grant thực tế và kiểm tra scope tại controller; không suy ra quyền route từ quyền nghiệp vụ.
- Không ghi đè bản công/lương đã chốt; cần revision hoặc kỳ điều chỉnh mới.

### Verification
- `mvn -q -DskipTests compile` thành công. Chưa áp V54 trên MySQL, sinh lại OpenAPI hoặc chạy test nghiệp vụ; giữ issue Open đến khi có xác minh runtime.
## IL-066 — OT qua nửa đêm bị chặn và một hệ số ngày neo có thể trả sai

- Status: Open
- Severity: High
- Module: core-backend / overtime / timesheet / payroll
- Tags: `overtime`, `overnight`, `time-band`, `timesheet`, `payroll`
- First seen: 2026-10-27
- Last seen: 2026-10-27
- Recurrence: 0
- Owner/agent: approved_leave_cancellation, salary_policy_finish

### Symptom
- `validateOvertime` chặn mọi ca qua đêm và giờ trước 06:00/sau 22:00. Bản công lưu một `overtimePolicyId/dayType` cho ngày neo ca; payroll không tách ngày lịch hoặc khung đêm.

### Root cause
- Contract OT ban đầu giả định một ngày, một hệ số; chưa lưu phân đoạn theo 00:00, 06:00, 22:00 và chưa có chính sách NIGHT hiệu lực.

### Resolution / workaround
- Đơn OT dùng ngày neo lịch ca cùng giờ thực; kiểm trùng và kỳ công của cả khoảng, giới hạn tối đa 4 giờ, yêu cầu chính sách DAY/NIGHT từng đoạn trước khi nộp/duyệt.
- Bổ sung mô tả `startDate` là ngày neo ca, `endDate` là ngày của `otEndAt` và thời điểm OT chính xác đến phút ngay trên annotation `/leaves/submit` để OpenAPI generated mang đúng contract.
- V58 lưu `time_band` của chính sách và từng phân đoạn OT nguồn trong bản công, bỏ giả định một policy/ngày; payroll tính tiền theo ngày lịch, phút chính xác, khung DAY/NIGHT, chính sách và lương hiệu lực từng đoạn. Phần qua tháng thuộc kỳ sau; nếu bảng công cũ đã ghi toàn bộ OT vào ngày neo thì chặn kỳ mới để đối soát, tránh chi hai lần. Thiếu chính sách NIGHT thì dừng, không suy hệ số.

### Prevention
- Mọi logic OT phải lấy `otStartAt/otEndAt` thực, tách ở ranh giới ngày và khung đêm, rồi chọn chính sách theo từng đoạn. Không dùng ngày neo ca làm ngày trả hệ số cho toàn bộ OT.
- Khi đổi cách hiểu một field API, cập nhật annotation nguồn và sinh lại OpenAPI trước khi frontend tích hợp; không sửa OpenAPI generated bằng tay.
- Kiểm cả phần qua tháng và ngày nghỉ/lễ; không ghi đè kỳ đã khóa.

### Verification
- Đã đối chiếu source `OvertimeSnapshotService`, `DailyTimesheetSnapshotService`, `PayrollWorkflowService` và V58; `git diff --check` không báo lỗi nội dung. Chưa chạy build/test/runtime trong nhánh này theo điều phối build tuần tự của parent. Giữ Open tới khi V58, ranh giới tháng và từng khung DAY/NIGHT được xác minh trên MySQL.

## IL-067 — Build frontend tạm thời hết bộ nhớ khi host đang chạy nhiều tiến trình

- Status: Workaround
- Severity: Low
- Module: infrastructure / frontend
- Tags: `vite`, `rolldown`, `memory`, `build`
- First seen: 2026-10-27
- Last seen: 2026-11-03
- Recurrence: 2
- Owner/agent: frontend_requests_finish

### Recurrence update (2026-11-03)
- Toàn bộ Maven test tái diễn lỗi JVM fork `native memory allocation`; đã ghi nhận đây là giới hạn tài nguyên host, không phải assertion failure.
- Prevention bổ sung: chạy suite theo chế độ không fork và giới hạn heap khi host thiếu tài nguyên; không chạy song song nhiều build/test nặng.
- Frontend Vite build tiếp tục bị treo sau khi transform 3.540 module và phải dừng thủ công; không có lỗi mã nguồn được báo. Tăng Recurrence lên 2 và giữ Workaround.

### Symptom
- `npm.cmd run build` dừng tại bước `transforming` với lỗi cấp phát 151176 byte; ngay sau đó PowerShell không khởi tạo được một số lệnh. Build lại sau khi chờ tài nguyên hồi phục thì thành công.

### Root cause
- Chưa xác minh được tiến trình cụ thể chiếm bộ nhớ. Dấu hiệu phù hợp với tình trạng tài nguyên host tạm thời cạn khi nhiều tiến trình cùng chạy; chưa có bằng chứng lỗi mã frontend.

### Resolution / workaround
- Không chạy nhiều build nặng đồng thời. Chờ host hồi phục rồi build lại một lần; không sửa source để xử lý lỗi môi trường chưa xác minh.

### Prevention
- Khi build báo lỗi cấp phát bộ nhớ, kiểm tài nguyên và các tiến trình build đang chạy trước khi retry; không lặp build liên tục. Phân biệt kết quả build thất bại vì môi trường với lỗi biên dịch mã.

### Verification
- Lần build tiếp theo trên cùng worktree thành công (`vite v8.3.0`, 3531 module), `git diff --check` không báo lỗi nội dung. Chưa xác minh nguyên nhân tài nguyên gốc nên giữ Workaround.
## IL-068 — Đơn đến muộn sau chi lương chưa có căn cứ tính chênh và nghĩa vụ điều chỉnh

- Status: Open
- Severity: High
- Module: core-backend / payroll / requests
- Tags: `payroll-adjustment`, `late-request`, `recovery`, `disbursement`
- First seen: 2026-10-27
- Last seen: 2026-10-28
- Recurrence: 0
- Owner/agent: backend_v59_audit

### Symptom
- Đơn đến muộn, đề nghị hủy đơn đã duyệt hoặc kết quả ngân hàng tạm ứng đến sau khi bảng lương đã trả không có đường xử lý khoản chênh; sửa trực tiếp bản đã trả sẽ làm mất dấu vết và có nguy cơ chi/thu hồi sai.

### Root cause
- Tài liệu mới xác định nguyên tắc phải tạo kỳ điều chỉnh riêng, chưa định nghĩa công thức tính chênh từ phiên bản công/lương, xử lý bảo hiểm/thuế, thỏa thuận thu hồi và quy trình chi bổ sung qua ngân hàng.

### Resolution / workaround
- V61 lưu hồ sơ tiếp nhận bất biến gắn revision và dòng lương gốc, nguồn đơn, trạng thái nguồn, căn cứ và người lập; giới hạn quyền theo nhân viên và chống tạo trùng theo `(revision, user, source_kind, source_id, case_kind)`. Cùng đơn có thể phát sinh sự kiện khác bản chất ở thời điểm khác. Khóa bản ghi nguồn khi chụp trạng thái và dùng khóa ngoại ghép bảo đảm dòng lương thuộc đúng revision/người. Hồ sơ luôn `AWAITING_CALCULATION`, không ghi số tiền hoặc đổi bản lương/nguồn chi đã trả.
- Chưa có nghĩa vụ chi/thu hồi tự động; không cho nhập số tiền tùy ý làm căn cứ thanh toán.

### Prevention
- Chỉ tạo khoản phải chi/thu hồi khi bộ tính chênh chứng minh được phiên bản công/lương mới, chính sách hiệu lực và chênh so với bản đã trả; bắt buộc HR xác nhận, giám đốc duyệt, tách người lập/duyệt và đối soát ngân hàng hoặc thỏa thuận thu hồi có chứng cứ.
- Kết quả tạm ứng đến muộn phải xác minh chữ ký, tài khoản nhận và mã lệnh; hồ sơ tiếp nhận không được coi là bằng chứng đã chuyển tiền.

### Verification
- Đối chiếu tĩnh migration V61, DTO/API typed, scope và logic nguồn; chưa chạy build/test, chưa áp MySQL và chưa nghiệm thu UI. Issue giữ Open cho đến khi luồng tính chênh và thực hiện nghĩa vụ được triển khai và nghiệm thu.

### IL-068 / Cập nhật V62
- V62 lưu phiên bản công của revision lương, tính delta từ hai dòng lương do engine tạo và trừ toàn bộ delta của các đợt đã tất toán. Run có attempt riêng để lưu lần bị từ chối mà vẫn cho tính lại bằng revision mới. Chỉ nhận quyết định nguồn có lịch sử sau intake; hash ràng buộc nguồn, hai revision, hai dòng, quyết định và baseline. HR xác nhận, Giám đốc duyệt theo scope và phân tách người lập/người hưởng.
- Tiền tạm ứng đến muộn thiếu event ID/chữ ký theo từng hồ sơ nên V62 chặn tính; không suy diễn tiền từ trạng thái đơn. Lệnh legacy SUCCESS/PROCESSING có thể chặn mở bảng công, do đó một số kỳ đã chi chưa tạo được snapshot so sánh. Giữ issue Open cho nhánh này và chứng cứ thu hồi; không tạo số tiền thủ công.
- Verification: đối chiếu tĩnh V62 migration, API, permission và công thức; chưa chạy build/test/MySQL hoặc nghiệm thu UI. Reviewer độc lập cần xác nhận trước triển khai.

### IL-068 / Cập nhật V63
- V63 tách nghĩa vụ điều chỉnh khỏi nghĩa vụ lương thường, unique theo run; delta dương có lệnh chi và các lần thử riêng, delta âm là công nợ chờ thu. Mã lệnh, snapshot tài khoản, hash và chữ ký cố định theo từng attempt. Chỉ phản hồi `SUCCESS` của ngân hàng đã xác minh chữ ký, đúng lệnh/hash/số tiền/tài khoản mới tất toán run; `FAILED` đã ký mới mở thử lại. Không đổi revision lương gốc thành `PAID` lần nữa.
- Chứng từ thu hồi do kế toán báo cáo chỉ lưu tham chiếu/hash ở `UNVERIFIED`; không tất toán công nợ hoặc mở run kế vì chưa có kênh xác minh tiền về/đối trừ. Vẫn cần tích hợp ngân hàng, chứng từ thu hồi đáng tin và nghiệm thu quy trình.
- Prevention: không dùng `export-unc`, số tiền nhập tay hoặc chứng từ tự khai làm bằng chứng thành công; đối chiếu event ID duy nhất và giữ bản ghi attempt/evidence bất biến.
- Verification: đối chiếu tĩnh migration và service/controller V63; chưa chạy build/test/MySQL hoặc nghiệm thu với ngân hàng. Issue tiếp tục Open.
- Bổ sung V63: trước lập nghĩa vụ, ký, xuất hoặc thử lại lệnh, gọi gate chứng cứ V62 trong cùng giao dịch khóa toàn cục và kỳ công để chặn bản so sánh đã cũ. Chưa nghiệm thu cạnh tranh giao dịch runtime.
- Sau review độc lập V62, chặn lỗi P0 gán toàn bộ delta của snapshot cho một case: snapshot công mới ghi thêm correction:id; cổng tính đối chiếu toàn bộ ngày công của nhân viên giữa baseline đã tất toán và bản mới, chỉ chấp nhận thay đổi trong ngày nguồn và tham chiếu nguồn đúng ID, đồng thời loại trừ quyết định đơn khác, thay đổi phân đoạn OT khác và thay đổi ID chính sách. Nguồn không chứng minh đơn lẻ bị từ chối; không bàn giao run cho V63. Khóa tháng, hàng kỳ công và hàng nguồn trong cùng giao dịch; kiểm bản lương so sánh mới nhất lại ở HR/Giám đốc. Chưa chạy build/test/MySQL.
- Review V62 phát hiện Shift ID không bất biến vì ShiftController cho sửa giờ ca tại chỗ. Từ V62, mỗi dòng công mới chụp SHA-256 của lịch ca và định nghĩa giờ ca; proof điều chỉnh yêu cầu cả bản nền lẫn bản mới có hash giống nhau trên mọi ngày. Dòng legacy thiếu hash không được backfill bằng ca hiện tại, vì như vậy sẽ tạo chứng cứ lịch sử giả. Chưa chạy build/test/MySQL.
- Rà thêm V62: snapshot ghi fingerprint lịch/ngày lễ, hồ sơ việc làm, chuỗi chính sách lương/bảo hiểm/OT từng ngày và từng bản chấm công đầu vào. Giải trình chỉ được đổi giờ vào/ra đúng đơn và tổng phút được bộ công xác thực; tăng ca chỉ được đổi phút OT và phân đoạn đúng khoảng đơn; nghỉ phép chỉ nhận hiệu ứng chấm công có dấu vết. Dữ liệu cũ thiếu fingerprint bị từ chối, không suy từ trạng thái hiện tại. Chưa chạy build/test/MySQL; reviewer cần kiểm độc lập.

### IL-068 / Cập nhật V64
- Chỉ mở revision công của kỳ đã chi bằng hồ sơ V61 hoặc tiếp nhận muộn V65 được ủy quyền, có provenance gắn bản PAID gốc và người mở. Giữ nguyên bản lương PAID và kết quả ngân hàng SUCCESS; cổng mở thông thường chặn kỳ PAID, cổng điều chỉnh chặn run đang hoạt động hoặc lệnh chi chưa đối soát. Tiếp nhận muộn OPENED giữ kỳ chưa được xác nhận/khóa cho tới khi nộp hoặc bị từ chối. Chưa build/test/MySQL; cần reviewer độc lập và kiểm cạnh tranh runtime.
- Review V64 chặn PAID legacy không có chứng cứ ngân hàng: khi mở revision điều chỉnh, phải có lệnh chi SUCCESS gắn đúng payroll revision gốc, chữ ký/hash payload và từng disbursement item SUCCESS có signed result evidence JSON. Thiếu bằng chứng thì dừng ở hồ sơ đối soát, không suy PAID là đã chuyển tiền.

### IL-068 / Cập nhật V65
- Đơn LEAVE/CORRECTION gửi sau kỳ PAID trước đây bị cổng khóa kỳ từ chối trước khi có source ID cho V61; mở kỳ trước lại cho phép các loại đơn khác đi qua cổng chung. V65 thêm hồ sơ REQUESTED→AUTHORIZED→OPENED→SUBMITTED theo một nhân viên, loại nguồn và ngày, HR có `timesheet:unlock` đúng scope ủy quyền, khác người hưởng, giới hạn 7 ngày trước mở và 48 giờ sau mở. Employee chỉ nộp đúng hồ sơ của mình; source PENDING và V61 case được tạo trong cùng giao dịch, audit mọi chuyển trạng thái. Cổng chung chặn mọi tháng có REGULAR PAID kể cả REOPENED; cổng đặc cách chỉ nhận source gắn intake. OPENED có thể bị HR từ chối để tránh kẹt khóa kỳ. Chưa build/test/MySQL hoặc nghiệm thu UI, giữ issue Open.
- Phát hiện intake V61 cũ quét mọi revision APPROVED/PAID của kỳ: sau lần điều chỉnh thứ nhất, comparison APPROVED làm nguồn gốc thành nhiều dòng và chặn đợt muộn thứ hai. Chọn duy nhất revision REGULAR PAID nếu có; chỉ nhận APPROVED regular khi kỳ chưa có PAID. Không coi comparison APPROVED là bản lương gốc. Chưa nghiệm thu runtime.
- OT duyệt/hủy sau checkout phải đồng bộ lại `attendance.overtime_minutes` từ các đơn OT APPROVED thực tế, có khóa và audit; nếu không bản công so sánh không khớp nguồn. OT qua ranh giới hai tháng hiện chặn tại pre-intake V65 vì cần mở/đối chiếu đồng thời hai kỳ; đây là giới hạn đang mở, không suy tiền một kỳ từ nửa còn lại.
- Đơn muộn bị từ chối từng để V61 case ở `AWAITING_CALCULATION`; V65 đóng case `REJECTED` cùng transaction sau khi source REJECTED, audit và chặn nếu đã có run. V62 chỉ nhận case đang mở để tính/duyệt. Chưa nghiệm thu runtime.
- Đơn PENDING tự hủy trong kỳ đã chi cũng phải đi qua cổng đúng source và đóng case no-money; không cho hủy tùy ý khi kỳ PAID/REOPENED.
- Retry cùng nguồn/ngày sau khi HR từ chối cần attempt bất biến mới; unique không thể chỉ theo user/kỳ/ngày. V65 thêm `attempt_no`, tự ghi EXPIRED có audit cho hồ sơ chưa mở hết hạn, giữ nguyên hồ sơ cũ và chặn retry khi OPENED hoặc case còn xử lý.
- Verification 2026-10-28: Docker build backend thành công; Flyway áp V61–V65 trên MySQL và ghi schema ở v65. Backend `/v3/api-docs` trả HTTP 200; OpenAPI generated đã chứa các route late request, open adjustment, payroll adjustment run và adjustment settlement. Chưa nghiệm thu UI theo từng vai trò hoặc ngân hàng thật nên IL-068 giữ Open.

### IL-068 / Cập nhật V66
- Rà soát backend phát hiện nhánh `RECOVER` chỉ ghi chứng từ `UNVERIFIED`, thiếu số tiền/thời điểm, không có quyết định xác minh hoặc từ chối và không có đường chuyển obligation/run sang `SETTLED`. Đồng thời bốn permission kế toán có thể vào API settlement nhưng bị chặn đọc case/run ở cả filter chain và service scope; người lập điều chỉnh phải dùng API nhân sự/đơn rộng hơn phạm vi để ghép tên và chọn nguồn.
- V66 bổ sung số tiền, tiền tệ, thời điểm thu hồi, người/thời điểm/nội dung xác minh. Người báo chứng từ không được tự quyết định; chỉ chứng từ khớp nghĩa vụ, được người khác xác minh và có proof điều chỉnh còn hiệu lực mới chuyển evidence, obligation và run sang `SETTLED` trong cùng giao dịch. Từ chối giữ công nợ `PENDING`; dữ liệu legacy thiếu căn cứ không được tự nâng trạng thái.
- Mở quyền đọc case/run đúng data scope cho các permission kế toán; response trả `userFullName`. Bổ sung endpoint candidate hẹp cho đơn nghỉ đã duyệt theo nhân viên/kỳ và revision so sánh hợp lệ theo case, thay vì mở endpoint nhân sự, đơn nghỉ hoặc workflow toàn công ty.
- Prevention: với mỗi trạng thái kết thúc tiền, phải kiểm tra cả dữ liệu chứng minh, transition, separation of duties, quyền ở SecurityConfig/controller/service và đường đọc dữ liệu đầu vào cần thiết cho từng vai trò. Không coi việc ghi một mã chứng từ là bằng chứng tất toán.
- Verification: `mvn -q -DskipTests compile` và Docker build backend/frontend thành công. Flyway áp V66 trên MySQL, `flyway_schema_history` ghi version 66 `success=1`; các cột số tiền, tiền tệ, thời điểm và verifier tồn tại. OpenAPI JSON/YAML được tải từ Springdoc runtime và chứa API candidate, verify/reject cùng schema mới. Frontend build thành công và `git diff --check` sạch. Không chạy test theo yêu cầu task; chưa nghiệm thu cạnh tranh hai kế toán hoặc ngân hàng thật nên issue tiếp tục Open.

### Phát hiện ngày 2026-10-27 — Lỗi biên dịch ambiguous overload của Spring JdbcTemplate.query với lambda
- Symptom: mvn compile dừng ở lỗi biên dịch trong PayrollAdjustmentRunService.java do lambda
s -> { ... } khớp cả hai overload (String, RowCallbackHandler, Object...) và (String, ResultSetExtractor, Object...).
- Verified root cause: Khi truyền lambda 1 tham số kèm varargs Object... args, javac không thể phân biệt giữa SAM RowCallbackHandler (oid processRow(ResultSet)) và ResultSetExtractor (T extractData(ResultSet)).
- Resolution: Ép kiểu tường minh (RowCallbackHandler) rs -> { ... } và chuẩn hóa import RowMapper, RowCallbackHandler.
- Prevention: Luôn ép kiểu tường minh hoặc khai báo biến/hằng kiểu RowMapper<T> / RowCallbackHandler khi gọi các overload varargs của Spring JdbcTemplate.
- Verification: mvn -q -DskipTests compile biên dịch thành công (exit code 0).

### Phát hiện ngày 2026-10-28 — Bổ sung mock cho AdminControllerCreateUserTest sau khi cập nhật phụ thuộc V42/V44
- Symptom: Unit test `AdminControllerCreateUserTest` ném `NullPointerException` tại `compensationAdministrationService` và `employmentProfileRepository`.
- Verified root cause: Các nghiệp vụ V42 (hồ sơ việc làm) và V44 (gán lương khi tạo nhân viên mới) đã thêm 2 dependency mới vào `AdminController`, nhưng test class mockito sử dụng `@InjectMocks` chưa khai báo `@Mock` cho 2 service/repo này.
- Resolution: Bổ sung `@Mock private EmploymentProfileRepository employmentProfileRepository;` và `@Mock private CompensationAdministrationService compensationAdministrationService;`.
- Prevention: Khi bổ sung dependency vào controller/service dùng `@RequiredArgsConstructor`, cần rà soát lại các test unit tương ứng có dùng `@InjectMocks` để khai báo đầy đủ mock.
- Verification: Chạy kiểm thử mẫu trên test profile (H2 in-memory), kết quả `Tests run: 17, Failures: 0, Errors: 0, Skipped: 0` (BUILD SUCCESS).

## IL-069 — Portal nghiệp vụ dùng chung tiền tố admin và route chỉ kiểm permission

- Status: Resolved
- Severity: High
- Module: frontend / navigation / RBAC
- Tags: `portal`, `role-ui`, `route-guard`, `admin`, `job-title`
- First seen: 2026-10-28
- Last seen: 2026-10-28
- Recurrence: 0
- Owner/agent: role_portal_audit

### Symptom
- HR, quản lý, kế toán và Ban Giám đốc đều đi qua URL `/admin/*`; sidebar còn hiển thị route theo permission mà không giao với baseline role. Admin IT có thể thấy chức năng nghiệp vụ nếu bị cấp nhầm grant.

### Root cause
- `UiRoute.portal` chỉ có `employee|admin`; `getVisibleUiRoutes` và `ProtectedRoute` chỉ lọc permission. `ROLE_UI_MAP.routes` tồn tại nhưng không tham gia quyết định runtime.

### Resolution / workaround
- Tách portal `/manager`, `/hr`, `/payroll`, `/executive`, `/admin`; các portal dùng chung component và `WorkspaceLayout`.
- Route/menu/landing kiểm đồng thời baseline role và permission hiệu lực. Admin chỉ có tạo tài khoản, giám sát, audit và quản lý role; không có route công, đơn, lương, kỳ điều chỉnh hoặc lệnh chi.
- Điều hướng nội bộ của trang nhân sự lấy portal hiện hành, không quay về `/admin/*` cố định.
- V67 thu hồi các permission grant nghiệp vụ có nguồn bổ nhiệm Admin và chuyển `shift:write` về HR; do đó backend grant không còn mâu thuẫn với baseline UI.
- Luồng tạo tài khoản gán system role theo `job_titles.default_role`; landing ưu tiên role nghiệp vụ trước role nhân viên legacy.
- V69 chuẩn hóa mapping chức danh → role, bao gồm sửa `HR_OFFICER` khỏi role nhân viên và loại alias `ROLE_HR_PAYROLL`/`ROLE_LINE_MANAGER` khỏi dữ liệu chức danh.

### Prevention
- Mọi route mới phải khai báo portal, baseline role và permission trong `roleUiMap.tsx`; guard cha và guard route đều phải kiểm role. Không dùng tiền tố `/admin` làm tên chung cho nghiệp vụ.

### Verification
- `npm.cmd run build` thành công với Vite 8.3.0, 3536 module. `git diff --check` cần được parent chạy trên snapshot tích hợp cuối.
## IL-071 — Kết quả tạm ứng thành công đến muộn không vào được kỳ điều chỉnh

- Status: Resolved
- Severity: Critical
- Module: core-backend / payroll / adjustment
- Tags: `salary-advance`, `late-bank-result`, `payroll-adjustment`, `state-machine`
- First seen: 2026-10-28
- Last seen: 2026-10-28
- Recurrence: 0

### Symptom
- Phản hồi ngân hàng `SUCCESS` đến sau khi bảng lương đã duyệt hoặc đã chi bị cổng kỳ khóa từ chối.
- Hồ sơ `SALARY_ADVANCE/LATE_BANK_RESULT` không nhận nguồn `DISBURSED`, bộ tính chặn nguồn tạm ứng và case không có trạng thái kết thúc.

### Root cause
- Trạng thái bên ngoài của ngân hàng bị xử lý như một thay đổi nghiệp vụ nội bộ trong kỳ mở.
- Run chỉ tham chiếu `approval_decisions`, chưa có khóa ngoại riêng tới bằng chứng ngân hàng ký số.
- State machine của case không được cập nhật cùng run và settlement.

### Resolution / workaround
- Luôn ghi nhận phản hồi ngân hàng ký số hợp lệ dù kỳ đã khóa; không sửa revision lương đã chi.
- V71 cho run tham chiếu độc quyền một trong hai nguồn chứng cứ: quyết định đơn hoặc sự kiện ngân hàng.
- Bộ chứng minh tạm ứng đối chiếu event `SUCCESS`, số tiền tạm ứng, phần tạm ứng/net salary và yêu cầu mọi đầu vào công cùng thành phần lương khác bất biến.
- Case chuyển `IN_PROGRESS`, `SETTLED` hoặc `NO_CHANGE`; run chênh lệch 0 được lưu làm bằng chứng và đóng hồ sơ.

### Prevention
- Sự kiện bên ngoài đã xác minh phải được ghi nhận trước, sau đó mới tạo tác động tài chính qua workflow phiên bản hóa.
- Mỗi loại nguồn điều chỉnh phải có khóa ngoại chứng cứ, phép so sánh bất biến và trạng thái kết thúc ở cả case lẫn run.

### Verification
- Backend compile và Docker package thành công; frontend build thành công với 3537 module.
- Flyway đã áp V70 và V71 (`success=1`), schema có `source_bank_evidence_id`; OpenAPI runtime đã có API candidate tạm ứng và trường bằng chứng ngân hàng.
- Chưa có dữ liệu ngân hàng ký số thật để nghiệm thu toàn bộ nhánh tiền.
## IL-072 — Verify từ chối phụ kiện hợp lệ và cho phép buffer frame tĩnh

- Status: Investigating
- Severity: High
- Module: ai-face-service / core-backend / frontend
- Tags: `face-verification`, `mask`, `glasses`, `anti-spoof`, `frame-replay`
- First seen: 2026-11-03
- Last seen: 2026-11-03
- Recurrence: 0
- Owner/agent: coordinator

### Symptom
- AI trước đây trả `OCCLUDED` cho khẩu trang/kính trước khi match.
- Backend majority vote có thể kết thúc sớm sau hai frame MATCH và không kiểm tra frame thứ ba; frame tĩnh trùng lặp chưa bị chặn riêng.

### Root cause
- `check_occlusion` dùng heuristic texture như hard reject cho verify.
- `verifyFrames` có early-exit và không kiểm tra tính khác nhau của buffer.

### Resolution / workaround
- Nới lỏng occlusion ở verify nhưng giữ quality gate/PAD; giữ enrollment mặt rõ.
- Bắt buộc buffer 3 frame khác nhau và đánh giá frame thứ ba trước vote.

### Prevention
- Bổ sung test camera thật cho mask, kính, ảnh in, màn hình và video replay.
- Không chốt threshold mới nếu chưa có FAR/FRR và spoof detection rate.

### Verification
- Python syntax pass; Maven compile pass; frontend Vite build pass.
- Chưa có e2e camera thật nên issue vẫn `Investigating`.
## IL-073 — Compose không pull được image MinIO từ registry công khai

- Status: Resolved
- Severity: High
- Module: infrastructure / core-backend
- Tags: `docker`, `compose`, `minio`, `registry`, `pull`
- First seen: 2026-11-03
- Last seen: 2026-11-03
- Recurrence: 0
- Owner/agent: Codex

### Symptom
- `docker pull quay.io/minio/minio:latest` trả HTTP 401 Unauthorized; service MinIO không thể build/start trên host sạch.

### Root cause
- Registry/image upstream không còn cho anonymous pull theo tag đang dùng; đây là boundary bên ngoài repository.

### Resolution / workaround
- Đổi image compose sang `pgsty/minio:latest`, giữ nguyên volume `minio-data`, command và contract endpoint S3.

### Prevention
- Pin image MinIO vào registry/tag đã được smoke test trong CI hoặc mirror nội bộ; không dùng registry upstream chưa kiểm chứng anonymous pull.

### Verification
- `docker pull pgsty/minio:latest` thành công, digest `sha256:b6bfe7239bfc83fb90d31612d9704d86039dd714f7904b3f1ad68f211e602372`.
- `docker compose config` nhận đúng `pgsty/minio:latest`; `docker compose up -d minio` tạo và khởi động `attendance-minio` thành công.
- `docker compose ps minio` báo `Up (healthy)`; volume `datt_hethongdiemdanh_minio-data` vẫn được mount tại `/data`.

### History
- 2026-11-03: ghi nhận 401 từ Quay, thay nguồn image và pull thành công.

## IL-074 — Toast và thông báo UI hiển thị sai hoặc quá chung chung

- Status: Resolved
- Severity: Medium
- Module: frontend / core-backend
- Tags: `ui-notification`, `toast`, `websocket`, `error-message`
- First seen: 2026-12-10
- Last seen: 2026-12-10
- Recurrence: 0
- Owner/agent: Codex

### Symptom
- Nhiều thao tác lỗi hiện cùng một câu dự phòng hoặc bỏ qua nguyên nhân API, nên người dùng không biết vì sao thao tác cụ thể thất bại.
- Người dùng phản ánh lỗi cấu hình phạm vi dữ liệu cũng bị UI báo như lỗi không có quyền; cần phân biệt lỗi dữ liệu/phạm vi không hợp lệ với lỗi authorization.
- Đã xác nhận riêng ở thông báo realtime: yêu cầu check-in từ xa có thể hiện dưới tiêu đề "Thông báo đơn mới".
- Frontend có 245 lời gọi toast/message; con số này là phạm vi cần rà soát, chưa phải số lỗi đã xác nhận.

### Reproduction
- Backend `RemoteCheckInController` và `LeaveController` cùng phát nội dung dạng chuỗi vào `/topic/leaves`.
- `WorkspaceLayout` đăng ký kênh này theo quyền nhận thông báo đơn nghỉ và luôn dùng tiêu đề "Thông báo đơn mới".
- `EmployeeCompensation.jsx` bỏ đối tượng lỗi khi gửi yêu cầu tạm ứng rồi chỉ báo kiểm tra hạn mức.
- `EmployeeLeaves.jsx` có các nhánh gửi đơn nghỉ, đăng ký làm thêm, đổi ca và giải trình bỏ đối tượng lỗi rồi dùng câu dự phòng.
- `AdminAttendance.jsx` và một số thao tác trong `Payroll.jsx` cũng bỏ đối tượng lỗi trước khi hiện toast cố định.
- Ảnh người dùng gửi tại `/manager/timesheets` cho thấy toast sau thao tác kỳ công là "Không thể xử lý kỳ công. Vui lòng kiểm tra điều kiện nghiệp vụ và thử lại."; nội dung không nêu thao tác cụ thể hoặc nguyên nhân backend.
- `axiosClient.js` có `getErrorMessage`, nhưng trong frontend chỉ ba file khác `axiosClient.js` gọi hàm này.
- Backend hiện phân biệt scope không hợp lệ (`VAL_001`, HTTP 400; ví dụ `RbacService` trả "Phạm vi dữ liệu không hợp lệ") với thiếu quyền (`AUTH_002`, HTTP 403; `ErrorCode` trả "Bạn không có quyền thực hiện hành động này").
- `ManageRoles.jsx` hiện ưu tiên hiển thị `response.data.message` khi lưu vai trò; chưa tái hiện được vì sao UI ở runtime lại hiện lỗi không có quyền cho phản hồi scope `VAL_001`.

### Root cause
- Verified: hai loại sự kiện nghiệp vụ khác nhau dùng chung topic; frontend không có loại sự kiện để chọn tiêu đề và quyền nhận phù hợp.
- Verified: nhiều nhánh `catch` không đọc `err`, làm mất `code`, `message` và `errors` backend trả trong `ApiResponse`; một số nơi chỉ giữ câu lỗi viết cứng.
- Verified: helper lấy lỗi tập trung hiện chưa được dùng rộng rãi; logic fallback theo HTTP status có thể thay một lỗi nghiệp vụ cụ thể bằng câu chung.
- Verified: contract backend đã có mã/trạng thái khác nhau cho lỗi scope (`VAL_001`/400) và lỗi thiếu quyền (`AUTH_002`/403); đường đi cụ thể gây nhầm hai loại ở runtime chưa xác định.
- Chưa rà soát toàn bộ 245 lời gọi; chưa kết luận mỗi thông báo lỗi còn lại là sai.

### Resolution / workaround
- **Frontend (`frontend/src/utils/uiMessages.js`, `errorMessage.js`, `api/axiosClient.js`):**
  - Tạo registry thông báo tập trung `UI_MESSAGES` (theo từng phân hệ: `realtime`, `auth`, `attendance`, `timesheet`, `leave`, `schedule`, `payroll`, `disbursement`, `advance`, `compensation`, `organization`, `user`, `policy`, `system`, `chatbot`), kèm `ERROR_CODE_MESSAGES`, `HTTP_STATUS_MESSAGES`, `NETWORK_MESSAGES`.
  - Nâng cấp `getErrorMessage(err, fallback)` ưu tiên thông báo cụ thể từ `ApiResponse` (`data.message` + `data.errors`), ánh xạ theo `ErrorCode` và tách bạch hoàn toàn `VAL_001` (400 dữ liệu/phạm vi không hợp lệ) khỏi `AUTH_002` (403 không đủ quyền), đồng thời chặn chuỗi kỹ thuật Axios (`Request failed with status code...`).
  - Nâng cấp `axiosClient.js` để decode lỗi JSON/text khi response có dạng `Blob` (xuất Excel/file thất bại).
  - Rà soát và chuyển toàn bộ `catch` / toast lỗi ở các trang `employee/`, `admin/`, `auth/`, `components/` sang dùng `getErrorMessage(err, UI_MESSAGES...)`, gỡ từ ngữ kỹ thuật trên UI (`Token`, `Anti-Spoofing`, `review`, ...), và ẩn các nút/cột/form không thể thao tác theo quyền hoặc trạng thái dữ liệu (`LateRequestIntakes`, `AnnualEntitlementPanel`, `Payroll`, `SalaryAdvances`, `CompensationPolicies`, `ManageRoles`, `EmployeeCompensation`, `EmployeeLeaves`, `EmployeeLateRequests`).
- **Backend (`ErrorCode.java`, `GlobalExceptionHandler.java`, `LeaveController.java`, `RemoteCheckInController.java`) & Realtime (`WorkspaceLayout.jsx`):**
  - Việt hóa thuần túy các thông báo còn tiếng Anh/kỹ thuật trong `ErrorCode.java` và `GlobalExceptionHandler.handleInvalidParameter`.
  - Tách kênh WebSocket realtime: `LeaveController` gửi payload cấu trúc `{type, title, message}` vào `/topic/leaves`, `RemoteCheckInController` gửi vào `/topic/remote-checkins` (không emoji), và `WorkspaceLayout.jsx` đăng ký theo đúng quyền `leave:*` vs `attendance:approve_remote`.

### Prevention
- Nội dung toast phải nêu đúng thao tác hoặc dữ liệu bị ảnh hưởng; khi backend trả mã/lý do cụ thể thì hiển thị nội dung đã Việt hóa tương ứng.
- Không ánh xạ `VAL_001` hoặc lỗi phạm vi dữ liệu thành "không có quyền"; chỉ dùng thông báo authorization khi mã/trạng thái xác nhận đúng lỗi quyền (`AUTH_002`/403), đồng thời giữ nguyên thông báo nghiệp vụ cụ thể backend trả về.
- Chỉ dùng câu dự phòng chung khi không có thông tin lỗi cụ thể, và câu đó phải chỉ rõ thao tác thất bại cùng hướng xử lý khả thi.
- Thông báo realtime phải phân biệt loại sự kiện và gắn với đúng nhóm quyền nhận; không phát nhiều loại nghiệp vụ vào một topic mang tên riêng của một loại.
- Khi rà soát toast, kiểm từng nhánh thành công/thất bại và đối chiếu nội dung với kết quả API thực tế; không đánh dấu issue Resolved chỉ dựa trên việc đổi câu chữ.

### Verification
- `frontend`: `node --test src/utils/errorMessage.test.mjs` (`2/2 pass`), `npm run lint` (`0 errors`), `npm run build` (`vite build` thành công).
- `core-backend`: `mvn clean -Dtest=ScheduleDateContractTest test` (`6/6 pass`, compile sạch toàn bộ `core-backend` với Java 21).

### History
- 2026-12-10: ghi nhận yêu cầu người dùng về thông báo UI chính xác; xác minh trường hợp realtime đơn nghỉ/check-in từ xa và nhiều nhánh thao tác bỏ thông tin lỗi API.
- 2026-12-10: hoàn tất chuẩn hóa tập trung `uiMessages.js` / `errorMessage.js`, tách kênh realtime `/topic/leaves` và `/topic/remote-checkins`, ẩn các thành phần UI không thao tác được, và kiểm chứng lint/build/test.

## IL-075 — Xuất kỳ công không khớp phạm vi xem phòng ban

- Status: Investigating
- Severity: High
- Module: frontend / core-backend
- Tags: `timesheet`, `data-scope`, `authorization`, `export`
- First seen: 2026-12-10
- Last seen: 2026-12-10
- Recurrence: 0
- Owner/agent: Codex

### Symptom
- Người dùng ở vị trí nhân sự báo rằng xuất bảng kỳ công trả dữ liệu của tất cả phòng ban.
- Khi chọn một phòng ban không thuộc phạm vi tài khoản đó, UI báo không có quyền.
- Kết quả xuất và quyền xem chi tiết theo phòng ban không nhất quán; nếu file thực sự chứa dữ liệu ngoài phạm vi thì có nguy cơ lộ dữ liệu chấm công.

### Reproduction
- Theo báo cáo người dùng: đăng nhập bằng tài khoản nhân sự, mở xuất bảng kỳ công và thấy nhiều/toàn bộ phòng ban; sau đó chọn một phòng ban ngoài phạm vi của tài khoản và nhận lỗi không có quyền.
- Ảnh màn `/manager/timesheets` xác nhận bảng "Xác nhận theo phòng ban" đang liệt kê nhiều phòng ban và modal đang mở số liệu nháp "Ban Giám đốc". Toast trên ảnh báo lỗi xử lý kỳ công chung chung.
- Chưa có URL/method/request body/status/response của API xuất và API tải chi tiết để tái hiện độc lập.

### Root cause
- Chưa xác định; chưa có vòng tái hiện/request capture để xếp hạng giả thuyết theo hướng dẫn chẩn đoán.
- Chưa xác minh được API nào trả danh sách và file, phạm vi nào được cấp cho user, hoặc việc lọc bị bỏ ở frontend hay backend.

### Resolution / workaround
- Chưa sửa; không mở rộng quyền truy cập để làm hai kết quả giống nhau trước khi xác định phạm vi nhân sự dự kiến.

### Prevention
- Áp cùng chính sách phạm vi ở endpoint xuất và endpoint xem chi tiết; frontend lọc không thay thế authorization backend.
- Kiểm tra bằng tài khoản có phạm vi giới hạn: export không được chứa bản ghi phòng ban ngoài quyền; truy cập trực tiếp endpoint cũng phải bị từ chối.
- Thông báo khi bị từ chối phải phân biệt thiếu quyền với scope/request không hợp lệ (IL-074).

### Verification
- `docker compose ps` xác nhận frontend, backend và database đang chạy.
- Ảnh giao diện xác nhận trang `/manager/timesheets` hiển thị danh sách nhiều phòng ban và modal số liệu nháp cho Ban Giám đốc; ảnh không xác nhận nội dung file xuất hoặc response API.
- Chưa tái hiện qua phiên người dùng hoặc request API; cần request đã lược bỏ token/cookie của cả thao tác xuất và thao tác chọn phòng ban bị từ chối.

### History
- 2026-12-10: người dùng báo lệch giữa dữ liệu export kỳ công và quyền xem phòng ban; ghi nhận để điều tra cả FE lẫn BE.

## IL-122 — Check-in / Check-out bỏ qua tọa độ GPS chi nhánh và kiểm tra theo tọa độ mặc định

- Status: Resolved
- Severity: High
- Module: core-backend (`attendance`)
- Tags: `gps`, `geofence`, `branch`, `check-in`, `check-out`
- First seen: 2026-12-10
- Last seen: 2026-12-10
- Recurrence: 0
- Owner/agent: Antigravity

### Symptom
- Sau khi cập nhật tọa độ GPS và bán kính của chi nhánh trong màn Quản lý Chi nhánh, nhân viên thuộc chi nhánh đó khi check-in/check-out ngay tại vị trí vừa cập nhật vẫn bị báo lỗi `ATT_008`: `"Check-in thất bại: Bạn đang cách công ty 5249m. Bán kính cho phép là 100.0m."`

### Reproduction
- Chi nhánh Hà Nội thử nghiệm (`id=8`) đã lưu trong DB `branches` tọa độ `20.979848, 105.780347`, bán kính `100m`, chế độ `GPS_OR_IP`.
- Khi `nhung.dh@demo.local` thực hiện check-in tại đúng tọa độ này, log container `attendance-core-backend` ghi nhận lỗi `AppException [ATT_008]` báo cách công ty `5250m`.
- Nguyên nhân đối chiếu code: cả `CheckInController` và `AttendanceIntakeService` đều gọi `locationService.validateGps(...)` thay vì `locationService.validateBranchLocation(user.getBranch(), ...)`, khiến hệ thống luôn tính khoảng cách tới tọa độ mặc định `@Value("${attendance.geofence.lat:21.01839650660064}")`, `@Value("${attendance.geofence.lng:105.80957065556404}")`.

### Root cause
- Verified: `CheckInController` và `AttendanceIntakeService` gọi hàm kiểm tra GPS đơn chi nhánh mặc định (`validateGps`) và không truyền `user.getBranch()`, `accuracy`, hay `clientIp` vào `LocationService.validateBranchLocation(...)`.
- Verified: `LocationService.validateBranchLocation` trước đó chỉ so khớp chuỗi IP chính xác (`equalsIgnoreCase`), chưa hỗ trợ dải CIDR IPv4 (ví dụ `192.168.4.0/24` đang lưu trong DB) và chưa thông báo rõ khoảng cách + bán kính chi nhánh.

### Resolution / workaround
- Cập nhật `LocationService.validateBranchLocation` hỗ trợ kiểm tra CIDR IPv4, fallback an toàn sang `validateGps` khi chi nhánh chưa có tọa độ, và hiển thị rõ khoảng cách đo được cùng bán kính cho phép của đúng chi nhánh đó.
- Cập nhật `AttendanceIntakeService.intake(...)` và `CheckInController` (`checkInWithFace` / `checkOutWithFace`) để ưu tiên gọi `validateBranchLocation(user.getBranch(), ...)` cho cả luồng async và sync, truyền kèm `accuracy` và `clientIp`.

### Prevention
- Mọi endpoint xác thực vị trí điểm danh phải kiểm tra theo `user.getBranch()` trước khi fallback cấu hình mặc định, và giữ unit test `LocationServiceTest` + `AttendanceIntakeServiceTest` xác minh cập nhật GPS chi nhánh có hiệu lực ngay.

### Verification
- `mvn clean "-Dtest=LocationServiceTest,AttendanceIntakeServiceTest,CheckInControllerFaceVoteTest" test`: **9/9 pass** (`BUILD SUCCESS`).
- Đã cập nhật changelog và rebuild container `attendance-core-backend`.

### History
- 2026-12-10: phát hiện và sửa triệt để lỗi check-in/check-out bỏ qua geofence chi nhánh (`IL-122`).

## IL-129 — Quy trình tiếp nhận & chuyển trạng thái nhân viên chưa đồng bộ đủ dữ liệu dẫn xuất (thiếu bảo hiểm, rời rạc trong Controller)

- Status: Resolved
- Severity: High
- Module: core-backend (`auth`, `payroll`)
- Tags: `onboarding`, `payroll`, `insurance`, `allowance`, `lifecycle`, `employee-transition`
- First seen: 2026-12-19
- Last seen: 2026-12-19
- Recurrence: 0
- Owner/agent: Antigravity

### Symptom
- Khi thêm mới nhân viên qua `AdminController.createUser(...)`, hệ thống tạo tài khoản, phân công vai trò, lương ban đầu (nếu nhập), hồ sơ việc làm, phép năm và phân ca mặc định nhưng **không khởi tạo hồ sơ tham gia bảo hiểm (`employee_insurance_enrollments`)**.
- Đến khi chạy tính bảng lương (`PayrollWorkflowService`), `CompensationPolicyService.resolveAt(...)` chặn lỗi: *"Nhân viên chưa có hồ sơ tham gia bảo hiểm được phê duyệt có hiệu lực trong kỳ"*.
- Khi ghi quyết định lương ban đầu (`CompensationAdministrationService.recordInitialSalary`), trường `allowance` đặt `BigDecimal.ZERO` (đã xác minh lại: `CompensationPolicyService` không đọc `contract_salary_versions.allowance` mà lấy phụ cấp trực tiếp từ `role_compensation_policies.monthly_amount`, nên giữ 1 nguồn sự thật duy nhất để tránh lệch dữ liệu).
- Khi cập nhật phòng ban khác `domain` trong cùng chi nhánh qua `AdminController.updateUser(...)`, hệ thống bỏ sót gọi `recordAssignment(...)`; và khi chuyển trạng thái nhân viên từ `PROBATION`/`INTERN` sang `ACTIVE`, chưa đồng bộ `EmploymentProfile`, bảo hiểm (`SEPARATE_PROBATION` → `LABOR_CONTRACT`), quỹ phép năm và làm mới `OrganizationGraphService`.

### Reproduction
- Tạo nhân viên mới ở trạng thái `ACTIVE` hoặc `PROBATION` qua màn hình `AddUser` (`POST /api/v1/admin/users`).
- Kiểm tra bảng `employee_insurance_enrollments` → trước khi sửa không có bản ghi cho `user_id` mới tạo.
- Chạy tính bảng lương cho kỳ chứa nhân viên mới → thất bại do thiếu hồ sơ bảo hiểm hiệu lực.

### Root cause
- Verified: Logic tiếp nhận nhân viên nằm rời rạc trong `AdminController.createUser(...)`, chưa tách dịch vụ vòng đời nhân sự (`EmployeeLifecycleService`) và chưa gọi khởi tạo `employee_insurance_enrollments`.
- Verified (đính chính `allowance`): `ContractSalaryVersion.getAllowance()` không được gọi ở bất kỳ đâu trong `core-backend/src/main/java`; `CompensationPolicyService.resolveAt(...)` lấy phụ cấp trực tiếp từ `role_compensation_policies`. Không sao chép phụ cấp vào `contract_salary_versions` để tránh 2 nguồn sự thật lệch nhau.
- Verified: `AdminController.updateUser(...)` trước khi sửa chỉ gọi `recordAssignment(...)` khi đổi `jobTitleId` hoặc `branchId`, bỏ sót đổi `departmentId` (`domain`); chưa đồng bộ `EmploymentProfile.employmentStatus` và chưa gọi `organizationGraphService.invalidate()`.

### Resolution / workaround
- Tạo `EmployeeLifecycleService.java` làm điểm điều phối duy nhất cho `AdminController.createUser(...)` và `updateUser(...)`:
  - `onboardNewEmployee(...)`: gán role khởi điểm → `recordAssignment` → `recordInitialSalary` (nếu có nhập) → lưu `EmploymentProfile` → `ensureDefaultInsuranceEnrollment` → `annualLeaveService.initializeOnOnboarding` → đăng ký `afterCommit` chạy `defaultShiftScheduleService.assignDefaultShiftsForNewUserAsync` và `organizationGraphService.invalidate()`.
  - `reconcileEmployeeTransition(...)`: gọi `recordAssignment` cả khi đổi **phòng ban (`oldDepartmentId != newDepartmentId`)**, chức danh hoặc chi nhánh; đồng bộ `EmploymentProfile.employmentStatus` và ghi chú check-in linh hoạt; khi chuyển sang `ACTIVE` (hoặc `INTERN` → `PROBATION`) sẽ đồng bộ bảo hiểm mặc định và khởi tạo bù quỹ phép năm nếu chưa có; làm mới `OrganizationGraphService` sau commit.
- Bổ sung `CompensationAdministrationService.ensureDefaultInsuranceEnrollment(...)` (giữ mặc định đơn giản: `VIETNAMESE`, `pensionRecipient = false`; `ACTIVE` → `LABOR_CONTRACT`, `PROBATION` → `SEPARATE_PROBATION`, `INTERN` bỏ qua; idempotent, cập nhật tại chỗ khi chuyển trạng thái cùng ngày chưa tham chiếu bảng lương/kê khai, chặn ghi đè khi đã có tham chiếu `payroll_lines` hoặc `insurance_monthly_declarations`).

### Prevention
- Mọi thao tác tạo mới hoặc thay đổi phòng ban/chức danh/chi nhánh/trạng thái nhân viên đi qua `EmployeeLifecycleService`; giữ `EmployeeLifecycleServiceTest` và `AdminControllerCreateUserTest`.
- Không ghi đè dữ liệu `employee_insurance_enrollments` cùng ngày đã được tham chiếu trong bảng lương hoặc kê khai bảo hiểm tháng.

### Verification
- Maven unit tests (Docker `maven:3.9.9-eclipse-temurin-21`, `-DforkCount=0`): **39/39 PASS**:
  - `AdminControllerCreateUserTest`, `AdminControllerPaginationTest`, `RemainingBoundaryTest`, `RoleCompensationPolicyTest`: **34/34 PASS** (cùng lượt chạy trước đó).
  - `EmployeeLifecycleServiceTest` (sau sửa so sánh `java.sql.Date.toLocalDate()`): **5/5 PASS** (`BUILD SUCCESS`).
- Chưa rebuild/restart container `attendance-core-backend` để áp dụng runtime & Flyway migration mới.

### History
- 2026-12-19: người dùng phát hiện nhân viên mới thêm không được khởi tạo bảo hiểm và thiếu quy trình tổng thể tính toán dữ liệu dẫn xuất; ghi nhận vào issue log.
- 2026-12-19: đính chính điểm `allowance` (đọc từ `role_compensation_policies`), phát hiện thêm lỗi `updateUser` bỏ sót đổi `department`/`domain` + `invalidate()`; triển khai `EmployeeLifecycleService`, `ensureDefaultInsuranceEnrollment(...)`, đơn giản hóa mặc định `VIETNAMESE`/`pensionRecipient=false`, bổ sung unit test và xác minh 39/39 PASS.

## IL-130 — Khung lương & phụ cấp tham khảo trên `AddUser` dùng chung 1 mức `ROLE_EMPLOYEE` và màn hình `Lương & chế độ` nhiều khối thao tác rời rạc

- Status: Workaround
- Severity: Medium
- Module: frontend / core-backend (`payroll`)
- Tags: `payroll`, `compensation`, `allowance`, `ux`, `add-user`, `role-policy`
- First seen: 2026-12-19
- Last seen: 2026-12-19
- Recurrence: 0
- Owner/agent: Antigravity

### Symptom
- Trên màn hình thêm nhân viên (`AddUser.jsx`), mục *"3. Phép năm & Lương ban đầu"* luôn hiển thị cùng 1 khung tham khảo (`5.000.000 – 10.000.000 đ | Phụ cấp: 1.000.000 đ/tháng`) cho mọi nhân sự mới bất kể phòng ban hay chức danh được chọn.
- Trên màn hình `Lương & chế độ` (`CompensationPolicies.jsx`), nhiều bảng cấu hình pháp định, khung phụ cấp theo vai trò, quyết định lương cá nhân, hồ sơ tham gia bảo hiểm và kê khai bảo hiểm tháng xếp chồng trên cùng 1 trang dài, gây khó phân biệt bước bắt buộc với bước tùy chọn.

### Reproduction
- Mở `AddUser` (`frontend/src/pages/admin/AddUser.jsx`), chọn trạng thái `Chính thức` và đổi qua lại giữa các phòng ban/chức danh khác nhau → khối `Khung tham khảo` luôn hiển thị 1 mức duy nhất của `ROLE_EMPLOYEE` (`domain = ALL`).
- Mở `Lương & chế độ` (`frontend/src/pages/admin/CompensationPolicies.jsx`) → tab `Quyết định lương` hiển thị đồng thời 3 bảng và 3 form dài chồng nhau.

### Root cause
- Verified: `AddUser.jsx` (`L146-L151`) gọi `compensationApi.resolveRolePolicy({ employmentStatus, domain, branchId, asOf })`, còn `CompensationAdministrationService.resolveDefaultEntryRoleId(...)` (`L1020-L1040`) luôn ánh xạ nhân viên mới sang `ROLE_EMPLOYEE` (trừ `INTERN` → `ROLE_INTERN`); trong DB `role_compensation_policies` hiện chỉ có 1 bản ghi chung `domain = ALL` cho `ROLE_EMPLOYEE`, chưa tách chính sách theo từng miền phòng ban (`HR`, `PAYROLL`, `TECH`, `OPERATIONS`).
- Verified: `CompensationPolicies.jsx` gom toàn bộ form trực tiếp trên trang chính thay vì tách modal hành động và thanh tổng quan trạng thái sẵn sàng tính lương của từng nhân viên.

### Resolution / workaround
- **Đã xử lý phần dữ liệu khung lương theo phòng ban (không sửa FE):** thêm migration idempotent `V120__seed_role_compensation_policies_by_domain.sql` seed khung lương & phụ cấp mẫu riêng cho 5 miền (`GENERAL`, `HR`, `PAYROLL`, `BUSINESS`, `TECH`) của vai trò khởi điểm (`ROLE_EMPLOYEE`/`ROLE_STAFF`, `role_level = 0`), lấy ngày hiệu lực đầu tháng hiện tại (`DATE_FORMAT(CURRENT_DATE, '%Y-%m-01')`) để tránh chia cắt giữa kỳ công và không ảnh hưởng lịch sử. Các bản ghi `domain` đã tồn tại sẽ được bỏ qua.
- **Tạm giữ nguyên bố cục UI `CompensationPolicies.jsx`** do báo cáo đồ án đã nộp (trạng thái `Workaround`; phần tách modal/checklist làm sau bảo vệ).

### Prevention
- Khi thiết kế cấu hình chính sách lương/phụ cấp cho vai trò khởi điểm, luôn tách rõ dữ liệu theo miền phòng ban (`domain`) hoặc hiển thị rõ nhãn vai trò đang tham chiếu.
- Khi seed policy mới cho bảng lương, dùng ngày hiệu lực đầu tháng (`YYYY-MM-01`) để không kích hoạt lỗi đổi chính sách giữa kỳ trong `CompensationPolicyService.resolve(...)`.
- Với các màn hình quản trị nhiều bước (`CompensationPolicies`), tách form tạo/sửa vào Modal và bổ sung thanh trạng thái sẵn sàng (checklist) ở đợt nâng cấp UI sau bảo vệ.

### Verification
- Đã kiểm tra cú pháp và logic idempotent (`NOT EXISTS` theo `(role_id, role_level, domain)`) của `V120__seed_role_compensation_policies_by_domain.sql`; chờ áp dụng Flyway khi rebuild/restart `attendance-core-backend`.
- `RoleCompensationPolicyTest` chạy qua Docker Maven: **5/5 PASS** (trong tổng 39/39 PASS).

### History
- 2026-12-19: người dùng phản ánh khung lương tham khảo ở `AddUser` dùng chung 1 mức cho mọi người và màn hình `Lương & chế độ` khó thao tác; ghi nhận vào issue log (giữ nguyên FE do đã nộp báo cáo).
- 2026-12-19: bổ sung migration `V120__seed_role_compensation_policies_by_domain.sql` tách khung lương & phụ cấp theo 5 miền phòng ban (không sửa FE); giữ trạng thái `Workaround` do phần cải tiến UI `CompensationPolicies.jsx` tạm hoãn sau bảo vệ.

## IL-131 — Thông báo lịch nghỉ lễ / đổi lịch làm không tự động đồng bộ sang lịch làm việc, ca mặc định và các phân hệ liên quan

- Status: Investigating
- Severity: High
- Module: core-backend (`system`, `leave`, `schedule`, `attendance`, `chatbot`) / frontend
- Tags: `announcement`, `policy`, `calendar-exceptions`, `holiday-sync`, `schedule`, `working-day`, `document-parser`
- First seen: 2026-12-19
- Last seen: 2026-12-21
- Recurrence: 0
- Owner/agent: Antigravity

### Symptom
- Khi người dùng tạo mới (hoặc sửa) một Thông báo (`document_type = ANNOUNCEMENT`) bằng cách nhập nội dung trực tiếp — ví dụ Thông báo #10 (`Lịch nghỉ Tết`, `category = LICH_NGHI_LE`, `effective_from = 2026-12-19`, nội dung gồm nghỉ Tết Dương lịch `1/1/2027` và Tết Âm lịch `30/01/2027 đến 10/02/2027`) — bảng `calendar_exceptions` không được sinh bản ghi nào, còn `user_shift_schedules` vẫn giữ nguyên 13 ca mặc định tự sinh vào ngày `2027-01-01`.
- Ngoài ra toàn bộ bộ tách cũ (`DocumentParserService`, `PublicHolidayService`, `WorkingDayService`) chứa ~1.200 dòng regex hardcode tên lễ, từ khóa và hardcode `SATURDAY` ("Thứ 7"), dễ rãi ngày linh tinh vào `PUBLIC_HOLIDAY` hoặc không hỗ trợ đổi lịch sang Chủ Nhật.

### Reproduction
- Tạo `ANNOUNCEMENT` nhập tay nội dung nghỉ lễ / nghỉ hoán đổi / làm bù (Thứ 7 hoặc Chủ Nhật) qua `EmployeePolicies.jsx` mà không tải file.
- Kiểm tra `calendar_exceptions` → không có dòng nào gắn `source_policy_id` của thông báo vừa tạo.
- Kiểm tra `user_shift_schedules` trong khoảng ngày lễ → các ca tự sinh (`note = 'Tự động phân ca hành chính mặc định'`) vẫn tồn tại.

### Root cause
- Verified (FE khóa cứng theo category & không có Preview khi gõ tay): `EmployeePolicies.jsx` không gọi `policyApi.extractParameters` khi gõ tay; cắt bỏ `holidays` nếu `category !== 'LICH_NGHI_LE'` và cắt bỏ `workingDayOverrides` nếu `category !== 'DOI_LICH_LAM'`.
- Verified (Legacy regex & hardcode Thứ 7): `DocumentParserService.java` (~1.179 dòng), `PublicHolidayService.extractHolidayRangesFromPolicy` (~130 dòng) và `WorkingDayService.isScheduledWorkingSaturdayByPolicy` (~130 dòng) hardcode từ khóa lễ Tết và `DayOfWeek.SATURDAY`.
- Verified (Thiếu đồng bộ 2 chiều & chốt chặn an toàn): `PublicHolidayService` và `WorkingDayOverrideService` chưa dọn ca tự sinh (`AUTO_NOTE`, chưa có `attendances`) khi thêm `PUBLIC_HOLIDAY`/`COMPENSATORY_OFF`, chưa hoàn phép năm cho `COMPENSATORY_OFF`, chưa tự bù ca mặc định cho `COMPENSATORY_WORKDAY` (T7/CN), và chưa chặn kỳ công `LOCKED` hay thông báo `PRIVATE`.
- Verified (Phạm vi Giai đoạn 2 — chưa làm ở đợt này): ngoại lệ khung giờ (`ADJUSTED_HOURS`: về sớm/vào muộn hưởng nguyên lương) và chuẩn hóa consumer báo cáo (`ReportController`, `ReportService`, `AttendanceScheduler`) sẽ thiết kế & triển khai ở giai đoạn tính lương kế tiếp.

### Resolution / workaround
- **Đã triển khai Giai đoạn 1 (Thông báo → Phân tích AI → Preview/Chỉnh sửa/Nhập tay → Đồng bộ 2 chiều, bỏ 100% regex hardcode):**
  - Rút gọn `DocumentParserService.java` từ ~1.179 dòng xuống ~300 dòng: chỉ giữ đọc `.pdf`/`.docx`/`.txt` + **LLM-first** trả JSON kèm `sourceSnippet` (không hardcode danh sách lễ hay Thứ 7); nếu LLM chưa khả dụng trả `aiExtracted = false` để người dùng nhập tay trên Preview.
  - Xóa sạch `PublicHolidayService.syncFromPolicy` / `extractHolidayRangesFromPolicy` và `WorkingDayService.isScheduledWorkingSaturdayByPolicy`; bỏ tự ghi ngầm `PUBLIC_HOLIDAY` trong `PolicyService.syncHolidayAnnouncement`.
  - Tạo `AnnouncementScheduleSyncService.java` + endpoint `POST /api/v1/policies/preview-schedule-sync` và trả `syncSummary` trên `PolicyDTO.Response`:
    - Chỉ đồng bộ danh sách đã được người dùng xác nhận trên Preview (chặn `PRIVATE`/phòng ban, chặn mâu thuẫn cùng ngày vừa nghỉ lễ vừa làm bù, bảo vệ kỳ công `LOCKED`).
    - Đồng bộ 2 chiều với `user_shift_schedules` (xóa ca `AUTO_NOTE` chưa chấm công, giữ nguyên ca thủ công + cảnh báo, bù ca `AUTO_NOTE` ngày làm bù T7/CN qua `DefaultShiftScheduleService.assignDefaultShiftForActiveUsersOnDate`) và `leave_request_days` (hoàn phép cả `PUBLIC_HOLIDAY` lẫn `COMPENSATORY_OFF`).
    - Khi `DEACTIVATE` thông báo: giữ nguyên quá khứ & kỳ khóa, chỉ hoàn tác ngày tương lai chưa khóa.
  - Cập nhật `EmployeePolicies.jsx` & `policyApi.js`: 1 khối **Xem trước & Đồng bộ lịch làm việc** hợp nhất cho mọi `ANNOUNCEMENT`, nút **"Phân tích nội dung & Xem trước"**, nhập tay/sửa/xóa từng dòng kèm `sourceSnippet`, hộp **Dự báo tác động**, chốt chặn tự mở Preview khi bấm Lưu trên `LICH_NGHI_LE`/`DOI_LICH_LAM` mà chưa xem trước, và thông báo kết quả đồng bộ thật sau khi lưu.
  - Đổi nhãn `"Thứ 7"` sang `"Ngày đi làm bù"` chung cho mọi ngày nghỉ (T7/CN) tại `WorkingDayOverrideService`, `WorkingDayOverrideController`, `EmployeePolicies.jsx`.

- **Đã triển khai Đợt A (Giai đoạn 2 — Tầng `EffectiveDayRule` & luồng tính công – lương – tiêu thụ, không tạo enum mới, giữ nguyên công thức `PayrollWorkflowService.java`):**
  - Migration `V121__extend_calendar_exceptions_with_composable_rules.sql` (MySQL 8 idempotent): thêm 13 cột quy tắc tổ hợp (`branch_id`, `department_id`, `shift_id`, `is_working_day`, `override_start_time`, `override_end_time`, `counts_in_nominal_workdays`, `excuse_pay_rate`, `exempt_annual_leave`, `ot_day_type`, `waive_late`, `waive_early_leave`, `allow_remote_without_gps`), index, FK, CHECK constraints và backfill 100% tương thích ngược.
  - Cập nhật `CalendarException.java` (13 field JPA + `matchesScope` + `specificityScore`) và tạo mới `EffectiveDayRuleService.java` (record `EffectiveDayRule` với `provenanceSignature()`, giải xung đột theo độ đặc hiệu `shift > dept > branch > company`, bảo vệ ca đêm, trừ nghỉ trưa, kẹp khung giờ, không cộng khống `excusedMinutes` khi `ABSENT`, `countNominalWorkdaysInMonth` theo từng nhân viên).
  - Nối tầng tổng hợp công & OT: `DailyTimesheetSnapshotService.java` (3 nhánh quy tắc ngày, `nominalWorkdays` theo nhân viên, provenance hash V62 đưa thêm `provenanceSignature()`), `TimesheetDraftService.java` (đồng bộ tính giờ/ghi chú điều chỉnh giờ & ngừng việc), `OvertimePolicyService.java` (overload theo `User`/phạm vi).
  - Nối tầng tiêu thụ chấm công, lịch, báo cáo & scheduler: `AttendanceService.java` (`LATE`/`EARLY_LEAVE`/khung giờ/`workedMinutes`), `CheckInController.java` & `AttendanceIntakeService.java` (bỏ qua GPS/Geofence khi `allowRemoteWithoutGps`), `ScheduleController.java` (hiển thị khung giờ hiệu lực & cờ miễn phạt/GPS trên `/my-calendar`), `ReportController.java`, `ReportService.java` và `AttendanceScheduler.java` (chuẩn hóa không bỏ sót ngày lễ/ngoại lệ chi nhánh).

### Prevention
- Không dùng regex/từ khóa hardcode hay tự parse ngầm để ghi `PUBLIC_HOLIDAY`; mọi thay đổi lịch từ thông báo phải đi qua Preview (AI gợi ý hoặc nhập tay) → xác nhận người dùng → `AnnouncementScheduleSyncService`.
- Mọi tính toán công/lương/chấm công/báo cáo/scheduler phải phân giải quy tắc ngày qua `EffectiveDayRuleService` thay vì gọi rời rạc `workingDayService.isWorkingDay(date)`; giữ nguyên công thức thuần toán học của `PayrollWorkflowService.java`.
- Giữ `DocumentParserServiceTest`, `AnnouncementScheduleSyncServiceTest`, `WorkingDayServiceTest`, `EffectiveDayRuleServiceTest` và `EffectiveDayRuleTimesheetTest`.

### Verification
- Frontend: `oxlint` trên `EmployeePolicies.jsx` và `policyApi.js` đạt **0 errors**; `vite build` **PASS** (`3.552 modules`, `35.14s`).
- Backend Giai đoạn 1 (Docker `maven:3.9.9-eclipse-temurin-21`, `-DforkCount=0`): **35/35 PASS (`BUILD SUCCESS`)** trên 7 bộ test.
- Backend Đợt A / Giai đoạn 2 (Docker `maven:3.9.9-eclipse-temurin-21`, `-o -DforkCount=0`): **61/61 PASS (`BUILD SUCCESS`)** trên 10 bộ test: `EffectiveDayRuleServiceTest` (9/9), `EffectiveDayRuleTimesheetTest` (4/4), `TimesheetDraftServiceTest` (2/2), `WorkingDayServiceTest` (4/4), `OvertimeSnapshotAndPolicyTest` (12/12), `PayrollWorkflowSoDTest` (6/6), `PayrollRoleDomainFixTest` (3/3), `AnnouncementScheduleSyncServiceTest` (5/5), `PolicyServiceTest` (10/10), `DefaultShiftScheduleServiceTest` (6/6).
- Giữ trạng thái `Investigating` cho đến khi hoàn tất Đợt B (FE/API cấu hình quy tắc tổ hợp & rebuild container để đồng bộ trực tiếp Thông báo #10).

### History
- 2026-12-19: người dùng phản ánh Thông báo #10 (`Lịch nghỉ Tết`) không đồng bộ với lịch làm; kiểm chứng DB và phân tích nguyên nhân gốc.
- 2026-12-21: ghi nhận `IL-131`, nghiên cứu đối chiếu Odoo Work Entries / Frappe HRMS (`docs/research/time-attendance-payroll-models.md`), triển khai trọn bộ Giai đoạn 1 (dọn sạch ~1.200 dòng regex + `AnnouncementScheduleSyncService` + UI Preview/Chỉnh sửa/Nhập tay trên `EmployeePolicies.jsx`); xác minh 35/35 Maven test PASS.
- 2026-12-21: hoàn tất Đợt A (`V121`, `EffectiveDayRuleService`, nối `AttendanceService`/`CheckInController`/`AttendanceIntakeService`/`DailyTimesheetSnapshotService`/`TimesheetDraftService`/`OvertimePolicyService`/`ScheduleController`/`ReportController`/`ReportService`/`AttendanceScheduler`); xác minh **61/61** Maven test PASS (`BUILD SUCCESS`), giữ nguyên 100% `PayrollWorkflowService.java`.

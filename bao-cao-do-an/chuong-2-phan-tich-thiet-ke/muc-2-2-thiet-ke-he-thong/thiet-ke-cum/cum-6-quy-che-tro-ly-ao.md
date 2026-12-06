# Hồ sơ thiết kế Cụm 6: Quy chế nội bộ và Trợ lý ảo

> **Mục đích tài liệu:** Hồ sơ này rà soát, chuẩn hóa và chốt toàn bộ các lớp thực thể, thuộc tính, phương thức, quan hệ lớp (`Phụ lục Cụm 6 (Biểu đồ lớp)`) và lược đồ bảng cơ sở dữ liệu MySQL 8 (`Phụ lục Cụm 6 (Lược đồ ERD)`) của **Cụm 6**, phục vụ trực tiếp cho việc tổng hợp **Mục 2.2.1 (Biểu đồ lớp)** và **Mục 2.2.2 (Cơ sở dữ liệu)** của Chương II báo cáo đồ án.

---

## 1. Trích rút lớp thực thể và tinh gọn cấu trúc (7 bảng → 5 bảng)

### 1.1 Đoạn văn mô tả nghiệp vụ Cụm 6 *(theo Bước 3.1 PTIT)*

Nhân viên thuộc miền Nhân sự soạn thảo, cập nhật và ban hành **văn bản quy chế** nội bộ kèm tệp đính kèm, ngày hiệu lực và cấu hình phạm vi hiển thị công khai hoặc nội bộ theo quyền và phòng ban cụ thể. Khi ban hành hoặc khi tài liệu thay đổi, hệ thống phân mảnh văn bản thành các **lát cắt tri thức** kèm véc-tơ nhúng ngữ nghĩa, quản lý trạng thái vòng đời (`ACTIVE`, `STAGING`, `ARCHIVED`) và đánh dấu thay thế lát cắt điều khoản cũ. Khi nhân viên tương tác qua khung trò chuyện, hệ thống lưu trữ bền vững **phiên hội thoại** kèm ngữ cảnh tập trung và từng **lượt hỏi đáp** gắn chặt với tài khoản người sở hữu; trường hợp người dùng xác nhận nhờ Trợ lý ảo tạo đơn từ, hệ thống xếp vào hàng đợi **tác vụ nền Trợ lý ảo** kèm mã chống gửi trùng và liên kết tới đơn từ kết quả được sinh ra.

### 1.2 Bảng sàng lọc danh từ chuẩn PTIT

| Danh từ trích xuất | Nhóm theo quy tắc PTIT | Xử lý thiết kế | Kết quả lớp / bảng |
| :--- | :--- | :--- | :--- |
| *Ngày hiệu lực, Véc-tơ nhúng, Nội dung văn bản, Mã chống trùng, Số lần thử lại* | Danh từ giá trị / thông số gắn liền thực thể | **Chuyển thành thuộc tính** | Thuộc tính của `Policy`, `PolicyKnowledgeChunk`, `ChatbotActionJob` |
| *Nhân viên, Phòng ban, Quyền, Đơn từ* | Thực thể đã xác định ở Cụm 1 và Cụm 4 | **Tham chiếu liên cụm** | `User`, `Department`, `Permission`, `EmployeeRequest` |
| *Văn bản quy chế nội bộ* | Đối tượng nghiệp vụ quản lý quy chế và phân quyền đọc | **Giữ làm Thực thể** | `Policy` (`policies`) |
| *Lát cắt tri thức quy chế* | Thực thể con hợp thành (`1–n`) phục vụ tìm kiếm ngữ nghĩa và vá vi mô | **Giữ làm Thực thể hợp thành** | `PolicyKnowledgeChunk` (`policy_knowledge_chunks`) |
| *Phiên hội thoại* | Thực thể lưu vết phiên làm việc của từng người dùng với Trợ lý ảo | **Giữ làm Thực thể hợp thành** | `ChatConversation` (`chat_conversations`) |
| *Lượt hỏi đáp* | Thực thể con hợp thành (`1–n`) chứa cặp câu hỏi – trả lời trong phiên | **Giữ làm Thực thể hợp thành** | `ChatTurn` (`chat_turns`) |
| *Tác vụ nền Trợ lý ảo* | Đối tượng điều phối thực thi tác vụ bất đồng bộ tạo đơn từ | **Giữ làm Thực thể** | `ChatbotActionJob` (`chatbot_action_jobs`) |

### 1.3 Giải trình tinh gọn từ 7 bảng cài đặt thực tế xuống 5 bảng thiết kế

| Thành phần ở CSDL cài đặt | Hiện trạng mở rộng / liên kết lỏng | Phương án chuẩn hóa trong thiết kế |
| :--- | :--- | :--- |
| `chatbot_exemplars` (`V87`) & `chatbot_response_patterns` (`V89`) | Hai bảng mẫu câu thử nghiệm phục vụ cơ chế tự học phản hồi LLM (mỗi bảng chỉ dùng ở 2 tệp phụ). | **Lược khỏi mô hình thực thể lõi** *(ghi chú tầng tối ưu AI ở Chương IV)*. |
| `chatbot_action_jobs.result_id` (`V88`) | Khóa tham chiếu dạng số nguyên rời rạc không có ràng buộc khóa ngoại vì trước đây đơn từ tách 5 bảng. | **Chuẩn hóa thành `result_request_id` FK** trỏ cứng tới bảng đơn hợp nhất `employee_requests(id)` của Cụm 4 *(lộ trình refactor `IL-121`)*. |

---

## 2. Thiết kế Biểu đồ lớp Cụm 6 (`Phụ lục Cụm 6 (Biểu đồ lớp)`)

*(Chèn `Phụ lục Cụm 6 (Biểu đồ lớp): Biểu đồ lớp Quy chế nội bộ và Trợ lý ảo` từ tệp [cum-6-lop-quy-che-tro-ly-ao.puml](../../../diagrams/class/theo-cum/cum-6-lop-quy-che-tro-ly-ao.puml))*

### Bảng tổng hợp 5 lớp thực thể cốt lõi

| STT | Tên lớp | Vai trò chính | Thuộc tính trọng tâm | Phương thức nghiệp vụ tiêu biểu |
| :---: | :--- | :--- | :--- | :--- |
| 1 | `Policy` | Văn bản quy chế nội bộ, tài liệu đính kèm và phân quyền đọc | `id`, `title`, `category`, `summary`, `content`, `attachmentUrl`, `visibility`, `effectiveFrom`, `effectiveTo`, `isActive` | `+ isEffectiveOn(date: LocalDate): Boolean`<br>`+ isPublic(): Boolean` |
| 2 | `PolicyKnowledgeChunk` | Lát cắt tri thức quy chế, vòng đời và khóa thay thế điều khoản cũ | `id`, `sectionCode`, `title`, `chunkContent`, `contentHash`, `embeddingProvider`, `embeddingDimension`, `lifecycleStage`, `clusterNamespace`, `isActive` | `+ isSearchable(): Boolean`<br>`+ supersedeBy(newerChunkId: Long): void` |
| 3 | `ChatConversation` | Phiên hội thoại bền vững và ngữ cảnh xuyên lượt của nhân viên | `id`, `focusJson`, `createdAt`, `updatedAt` | `+ updateFocus(focusPayload: String): void` |
| 4 | `ChatTurn` | Lượt hỏi – đáp chi tiết trong một phiên trò chuyện | `id`, `userMessage`, `botReply`, `createdAt` | `+ matchesKeyword(keyword: String): Boolean` |
| 5 | `ChatbotActionJob` | Tác vụ nền thực thi tạo đơn qua Trợ lý ảo chống gửi trùng | `id`, `trackingId`, `actionType`, `payload`, `status`, `errorMessage`, `retryCount`, `maxRetries`, `nextRetryAt` | `+ canRetry(): Boolean`<br>`+ markCompleted(requestId: Long): void` |

---

## 3. Thiết kế Lược đồ và Đặc tả 5 bảng CSDL MySQL 8 (`Phụ lục Cụm 6 (Lược đồ ERD)`)

*(Chèn `Phụ lục Cụm 6 (Lược đồ ERD): Lược đồ ERD Quy chế nội bộ và Trợ lý ảo` từ tệp [cum-6-erd-quy-che-tro-ly-ao.puml](../../../diagrams/erd/theo-cum/cum-6-erd-quy-che-tro-ly-ao.puml))*

### Quy tắc toàn vẹn nghiệp vụ trọng tâm

1. **Cách ly tri thức quy chế tương lai và quyền đọc:** Chỉ các lát cắt có `lifecycle_stage = 'ACTIVE'` và `is_active = TRUE` mới tham gia truy xuất ngữ nghĩa; lát cắt có `effective_from` ở tương lai được nạp vào trạng thái `STAGING` và tự động kích hoạt khi đến ngày hiệu lực. Văn bản `PRIVATE` chỉ hiển thị cho nhân viên có quyền trùng `required_permission_id` và thuộc đúng `department_id` (nếu có).
2. **Bảo mật hội thoại & chống trùng tác vụ nền:** Truy vấn hội thoại và lịch sử trò chuyện bắt buộc lọc theo `owner_user_id = người dùng hiện tại`; mọi tác vụ tạo đơn nền bắt buộc có `tracking_id` duy nhất để bảo đảm không sinh trùng đơn khi thử lại.

### Đặc tả chi tiết 5 bảng dữ liệu

**Bảng 2.47: Đặc tả bảng `policies` (Danh mục quy chế nội bộ)**

| Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
| :--- | :--- | :--- | :--- |
| `id` | `BIGINT` | `PK, AUTO_INCREMENT` | Khóa chính văn bản quy chế |
| `title` | `VARCHAR(255)` | `NOT NULL` | Tiêu đề văn bản quy chế |
| `category` | `VARCHAR(100)` | `NOT NULL` | Nhóm chuyên đề *(Chấm công, Tiền lương, Nghỉ phép...)* |
| `summary` | `VARCHAR(500)` | `NULL` | Tóm tắt ngắn |
| `content` | `TEXT` | `NOT NULL` | Nội dung văn bản quy chế |
| `attachment_url` | `VARCHAR(500)` | `NULL` | Đường dẫn tệp văn bản gốc đính kèm |
| `attachment_name` | `VARCHAR(255)` | `NULL` | Tên tệp gốc |
| `file_type` | `VARCHAR(50)` | `NULL` | Định dạng tệp |
| `visibility` | `ENUM('PUBLIC','PRIVATE')` | `NOT NULL, DEFAULT 'PUBLIC'` | Chế độ hiển thị công khai nội bộ hay giới hạn quyền |
| `required_permission_id` | `BIGINT` | `FK -> permissions(id), NULL` | Quyền yêu cầu khi `visibility = 'PRIVATE'` |
| `department_id` | `BIGINT` | `FK -> departments(id), NULL` | Phòng ban áp dụng riêng *(nếu có)* |
| `effective_from` | `DATE` | `NOT NULL` | Ngày bắt đầu có hiệu lực |
| `effective_to` | `DATE` | `NULL` | Ngày hết hiệu lực |
| `is_active` | `BOOLEAN` | `NOT NULL, DEFAULT TRUE` | Trạng thái còn hiệu lực |
| `created_by` | `BIGINT` | `NOT NULL, FK -> users(id)` | Người soạn thảo *(miền Nhân sự)* |
| `updated_by` | `BIGINT` | `FK -> users(id), NULL` | Người cập nhật gần nhất |
| `created_at` | `TIMESTAMP` | `NOT NULL, DEFAULT CURRENT_TIMESTAMP` | Thời điểm ban hành |

**Bảng 2.48: Đặc tả bảng `policy_knowledge_chunks` (Lát cắt tri thức quy chế)**

| Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
| :--- | :--- | :--- | :--- |
| `id` | `BIGINT` | `PK, AUTO_INCREMENT` | Khóa chính lát cắt tri thức |
| `policy_id` | `BIGINT` | `NOT NULL, FK -> policies(id)` | Văn bản quy chế gốc |
| `section_code` | `VARCHAR(100)` | `NULL` | Ký hiệu điều/khoản |
| `title` | `VARCHAR(255)` | `NULL` | Tiêu đề mục điều khoản |
| `chunk_content` | `TEXT` | `NOT NULL` | Nội dung văn bản của lát cắt |
| `content_hash` | `VARCHAR(64)` | `NOT NULL` | Mã băm nội dung chống nạp trùng |
| `embedding_provider` | `VARCHAR(50)` | `NOT NULL` | Tên mô hình nhúng véc-tơ |
| `embedding_dimension` | `INT` | `NOT NULL` | Số chiều véc-tơ nhúng |
| `embedding_vector` | `MEDIUMBLOB` | `NULL` | Dữ liệu nhị phân véc-tơ ngữ nghĩa |
| `token_estimate` | `INT` | `NOT NULL, DEFAULT 0` | Số lượng token ước lượng |
| `lifecycle_stage` | `ENUM('ACTIVE','STAGING','ARCHIVED')` | `NOT NULL, DEFAULT 'ACTIVE'` | Giai đoạn vòng đời lát cắt |
| `cluster_namespace` | `VARCHAR(100)` | `NULL` | Cụm chuyên đề phục vụ thay thế vi mô |
| `is_active` | `BOOLEAN` | `NOT NULL, DEFAULT TRUE` | Cờ cho phép truy vấn tìm kiếm |
| `superseded_by_chunk_id` | `BIGINT` | `FK -> policy_knowledge_chunks(id), NULL` | Lát cắt mới thay thế lát cắt cũ cùng chuyên đề |

**Bảng 2.49: Đặc tả bảng `chat_conversations` (Phiên hội thoại Trợ lý ảo)**

| Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
| :--- | :--- | :--- | :--- |
| `id` | `VARCHAR(64)` | `PK` | Mã định danh phiên hội thoại |
| `owner_user_id` | `BIGINT` | `NOT NULL, FK -> users(id)` | Chủ sở hữu phiên trò chuyện |
| `focus_json` | `JSON` | `NULL` | Trạng thái đồ thị ngữ cảnh và đối tượng trọng tâm |
| `created_at` | `TIMESTAMP` | `NOT NULL, DEFAULT CURRENT_TIMESTAMP` | Thời điểm mở phiên |
| `updated_at` | `TIMESTAMP` | `NOT NULL, DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP` | Thời điểm tương tác cuối |

**Bảng 2.50: Đặc tả bảng `chat_turns` (Lượt hỏi đáp hội thoại)**

| Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
| :--- | :--- | :--- | :--- |
| `id` | `BIGINT` | `PK, AUTO_INCREMENT` | Khóa chính lượt hội thoại |
| `conversation_id` | `VARCHAR(64)` | `NOT NULL, FK -> chat_conversations(id)` | Phiên hội thoại cha |
| `user_message` | `TEXT` | `NOT NULL` | Nội dung câu hỏi của nhân viên |
| `bot_reply` | `TEXT` | `NOT NULL` | Câu trả lời tổng hợp của Trợ lý ảo |
| `created_at` | `TIMESTAMP` | `NOT NULL, DEFAULT CURRENT_TIMESTAMP` | Thời điểm phát sinh lượt hỏi |

**Bảng 2.51: Đặc tả bảng `chatbot_action_jobs` (Hàng đợi tác vụ nền Trợ lý ảo)**

| Tên cột | Kiểu dữ liệu | Ràng buộc | Mô tả |
| :--- | :--- | :--- | :--- |
| `id` | `BIGINT` | `PK, AUTO_INCREMENT` | Khóa chính tác vụ nền |
| `tracking_id` | `VARCHAR(64)` | `NOT NULL, UK` | Khóa duy nhất chống thực thi trùng lặp |
| `user_id` | `BIGINT` | `NOT NULL, FK -> users(id)` | Nhân viên khởi tạo tác vụ |
| `action_type` | `VARCHAR(64)` | `NOT NULL` | Loại tác vụ tạo đơn |
| `payload` | `JSON` | `NOT NULL` | Tham số bản nháp đơn đã xác nhận |
| `status` | `ENUM('PENDING','AWAITING_PEER','PROCESSING','COMPLETED','FAILED')` | `NOT NULL, DEFAULT 'PENDING'` | Trạng thái xử lý tác vụ |
| `result_request_id` | `BIGINT` | `FK -> employee_requests(id), NULL` | Đơn từ kết quả được tạo thành công |
| `error_message` | `VARCHAR(500)` | `NULL` | Thông báo lỗi nếu thực thi thất bại |
| `retry_count` | `INT` | `NOT NULL, DEFAULT 0` | Số lần đã thử lại |
| `max_retries` | `INT` | `NOT NULL, DEFAULT 3` | Số lần thử lại tối đa |
| `next_retry_at` | `DATETIME` | `NULL` | Thời điểm thử lại kế tiếp |
| `created_at` | `TIMESTAMP` | `NOT NULL, DEFAULT CURRENT_TIMESTAMP` | Thời điểm tạo tác vụ |

---

## 4. Ma trận truy vết chéo Cụm 6 (`UC ↔ Lớp thực thể ↔ Bảng CSDL`)

| Use Case liên quan (`Mục 2.1`) | Lớp thực thể sử dụng (`Phụ lục Cụm 6 (Biểu đồ lớp)`) | Bảng CSDL lưu trữ (`Phụ lục Cụm 6 (Lược đồ ERD)`) | Dữ liệu kiểm chứng (`XA-3`) |
| :--- | :--- | :--- | :--- |
| **UC-03:** Tạo đơn từ cá nhân thông qua gợi ý tác vụ của Trợ lý ảo | `ChatbotActionJob`, `EmployeeRequest` | `chatbot_action_jobs`, `employee_requests` | Mã `tracking_id`, bản nháp xác nhận, `result_request_id` trỏ tới đơn đã lưu |
| **UC-04:** Đọc quy chế nội bộ & hỏi đáp Trợ lý ảo | `Policy`, `PolicyKnowledgeChunk`, `ChatConversation`, `ChatTurn`, `ChatbotActionJob` | `policies`, `policy_knowledge_chunks`, `chat_conversations`, `chat_turns`, `chatbot_action_jobs` | Văn bản quy chế đúng phạm vi đọc, đoạn trích điều khoản hiệu lực, lịch sử hội thoại theo `owner_user_id` |
| **UC-07:** Soạn thảo quy chế & nạp tài liệu vào kho tri thức *(miền Nhân sự)* | `Policy`, `PolicyKnowledgeChunk` | `policies`, `policy_knowledge_chunks` | Nội dung văn bản, tệp đính kèm, ngày hiệu lực, lát cắt `ACTIVE`/`STAGING` và thay thế lát cắt cũ |

# Milestone 5 — Universal Action Engine & Policy Staging Lifecycle

## 1. Mục tiêu
Nâng cấp Chatbot AI từ một cỗ máy chỉ đọc (Read-only Inquiry) thành một **Hệ điều hành Tác vụ Tự động (Autonomous & Interactive Action Engine)** có khả năng:
- Bóc tách và thực thi an toàn mọi loại tác vụ của nhân viên và quản lý: Nghỉ phép, Đổi ca, Giải trình, Khiếu nại lương, Đặt lịch hẹn.
- Tự động phát hiện và xử lý triệt để bài toán "đục lỗ" (ngày không có lịch ca, ngày lễ, ca vắt đêm, nghỉ vắt qua 2 năm tài chính).
- Phòng thủ đa tầng: Khử nhập nhằng thực thể (không đoán mò tên người), kiểm tra ranh giới kỹ năng/chi nhánh, ma trận bằng chứng và giao thức đồng thuận 2 pha (Two-Phase Peer Consent).
- Kế thừa ngữ cảnh hội thoại đa lượt và phân giải đại từ chỉ xuất (*"hãy tạo đơn giải quyết vấn đề này"*).
- Quản lý vòng đời quy chế: Phân lô Staging cách ly khỏi RAG, tự động kích hoạt nửa đêm kết hợp bù trừ khởi động (Catch-up Reconciliation).

---

## 2. Các Thành phần Kiến trúc & Trách nhiệm

```
com.attendance.module.chatbot.engine
├── action
│   ├── ActionType.java                     // Danh mục các loại hành động
│   ├── ActionContract.java                 // Bản giao kèo hành động (Slots, Guards, Handler)
│   ├── ActionRegistry.java                 // Kho đăng ký các ActionContract
│   ├── AtomicScheduleSegmenter.java        // Phân đoạn nguyên tử & Xử lý đục lỗ
│   └── ActionProposalComposer.java         // Soạn thảo Preview & cấp khóa UUID
├── guard
│   ├── ActionGuard.java                    // Interface Guard chuẩn tắc
│   ├── GuardResult.java                    // Kết quả thẩm định (PASSED / WARNING / FATAL)
│   ├── ActionGuardOrchestrator.java        // Điều phối chuỗi Guard & Ngắt mạch sớm
│   ├── TemporalWindowGuard.java            // Kiểm tra cửa sổ thời gian & lead-time
│   ├── TimelineConflictGuard.java          // Chống trùng ca, đè đơn, luật nghỉ 12h
│   ├── QuotaLimitGuard.java                // Kiểm tra số dư phép, trần giờ OT
│   └── EntityEligibilityGuard.java         // Thẩm định ranh giới chuyên môn & quyền
├── service
│   ├── ActionIntentParser.java             // Bóc tách slot và phân loại Intent
│   ├── ChatbotActionExecutionWorker.java   // Worker thực thi nền bất đồng bộ (@Async)
│   └── PolicyActivationScheduler.java      // Hai tầng kích hoạt quy chế (Cron + Startup)
└── context
    └── ConversationEntityMemory.java       // Bộ nhớ đa lượt phân giải đại từ chỉ xuất
```

---

## 3. Sơ đồ Luồng Tổng Quát (Universal Action Lifecycle)

```mermaid
sequenceDiagram
    autonumber
    actor User as Người dùng
    participant Dispatcher as Ingress / PolicyChatService
    participant Memory as ConversationEntityMemory
    participant Compiler as Compiler & ActionRegistry
    participant Slicer as AtomicScheduleSegmenter
    participant Guards as ActionGuardOrchestrator
    participant Worker as ChatbotActionExecutionWorker
    participant DB as MySQL 8.0 & Repositories

    User->>Dispatcher: Gửi câu lệnh (Trực tiếp HOẶC Tỉnh lược "vấn đề này")
    Dispatcher->>Compiler: Phân tích Intent & Slot
    alt Câu lệnh tỉnh lược / chứa đại từ
        Compiler->>Memory: Đọc Snapshot lượt trước (Lệch lương, mốc ngày)
        Memory-->>Compiler: Trả về Entity & Tham số tự động điền
    end
    Compiler->>Slicer: Khoảng thời gian yêu cầu [startDate, endDate]
    Slicer->>DB: Truy vấn Lịch ca (user_shift_schedules) & Lễ (public_holidays)
    DB-->>Slicer: Danh sách ca thực tế
    Slicer-->>Compiler: Phân rã nguyên tử: WORKING_DAYS vs EXEMPT_NO_SHIFT (Đục lỗ)
    
    Compiler->>Guards: Chạy Pipeline Guard (Quota, Conflict, Rest 12h, Lead-time)
    Guards-->>Compiler: EvaluationVerdict (Chấp thuận / Cảnh báo)
    Compiler-->>Dispatcher: Đóng gói ActionDraft Preview + tracking_id UUID
    Dispatcher-->>User: Hiển thị Thẻ xác nhận minh bạch (ngày trừ phép, ngày miễn trừ)
    
    User->>Dispatcher: Bấm [Xác nhận gửi duyệt]
    Dispatcher->>Worker: POST /actions/execute (tracking_id, payload)
    Note over Worker: Kiểm tra khóa lũy thừa (chống click đúp)
    Worker->>DB: @Async Transaction: Lưu Entity (PENDING) + LeaveRequestDays
    Worker-->>User: Hoàn tất & Bắn WebSocket thông báo đến Người duyệt
```

---

## 4. Kế hoạch Triển khai theo Sub-Milestones

- **Milestone 5.1 (Core Action Framework & Contracts):** Tạo `ActionType`, `ActionContract`, `ActionRegistry` và bộ khung 4 Parametric Guards.
- **Milestone 5.2 (Atomic Slicing & Hole-Punching):** Hoàn thiện `AtomicScheduleSegmenter` tích hợp với `UserShiftScheduleRepository` & `AnnualLeaveService`, loại bỏ triệt để việc trừ phép oan cho ngày nghỉ ca.
- **Milestone 5.3 (Multi-Turn Anaphora & Disambiguation):** Phân giải đại từ chỉ xuất từ `ConversationEntityMemory` và Picker chọn người khi trùng tên.
- **Milestone 5.4 (Two-Phase Peer Consent & Settlement):** Luồng đồng thuận 2 pha cho Đổi ca/Lịch hẹn và Worker bất đồng bộ chống lặp.
- **Milestone 5.5 (Verification & Delivery):** Viết unit tests toàn diện, đóng gói Docker, cập nhật issue log và changelog.

# Kiến trúc Overlay Stack (LIFO) & Nguồn sự thật duy nhất `EffectiveDayRuleService`

## Context

Hệ thống hỗ trợ các quy tắc lịch tổ hợp theo phạm vi (chi nhánh, phòng ban, ca làm việc), khung giờ hiệu lực, miễn trừ đi muộn/về sớm/GPS và tỷ lệ hưởng ngừng việc (`V121`, `V122`) được ban hành từ Thông báo (`/policies`) hoặc quản trị trực tiếp (`/schedules`).

## Decision/Rule

1. **Một nguồn sự thật duy nhất (`EffectiveDayRuleService`):**
   - Mọi module cần biết *"Ngày `D` của nhân sự `U` (ca `S`) là ngày gì, làm mấy giờ, có tính công chuẩn hay không, miễn trừ gì, nhãn hiển thị là gì?"* bắt buộc đọc qua `EffectiveDayRuleService` (`resolve(...)`, `describeUserDay(...)`, `evaluateShift(...)`, `countNominalWorkdaysInMonth(...)`).
   - `WorkingDayService` chỉ làm cấu hình lịch nền mặc định (Thứ 2–Thứ 6), không tự phân loại ngày của nhân viên và không gán nhãn cứng *"Đi làm bù"* / *"Nghỉ hoán đổi"*.
   - Ba chế độ đánh giá ca chạy qua GoF Strategy Pattern (`DayOffShiftStrategy`, `StopWorkShiftStrategy`, `WorkingDayShiftStrategy`).

2. **Mô hình chồng tầng Overlay Stack (LIFO) trên `calendar_exceptions`:**
   - **Đáy Stack:** lịch nền mặc định + ca phân công (`user_shift_schedules`).
   - **Quy tắc chọn ngoại lệ khớp phạm vi:**
     1. Giữa các quyết định/thời điểm khác nhau: **LIFO** — quyết định ban hành sau (`stackHeight` lớn hơn) nằm trên và thắng quyết định cũ (kể cả khi quyết định cũ ở cấp chi nhánh và quyết định mới ở cấp Toàn công ty).
     2. Trong **cùng một Thông báo** (`source_policy_id` giống nhau): phạm vi hẹp hơn (`Ca > Phòng ban > Chi nhánh > Toàn công ty`) thắng phạm vi rộng hơn.
   - **Non-Destructive & Reversible (`V122`):**
     - Không xóa ca nền `user_shift_schedules` và không ghi đè phá hủy `leave_request_days.pay_type`.
     - Khi Deactivate Thông báo hoặc xóa ngoại lệ (chưa rơi vào kỳ công `LOCKED`), tầng đó được rút (Pop) khỏi Stack, tự lộ lại tầng bên dưới và khôi phục `countsAgainstPeriod = true` cho ngày phép bị miễn trừ bởi đúng `exempted_by_exception_id`.

3. **Tách tầng NLU mỏng vs Java Normalizer (`DocumentParserService`):**
   - Prompt LLM chỉ trích xuất ngữ nghĩa thuần (không hardcode khung giờ hay câu cảnh báo nghiệp vụ).
   - Java Resolver map `sessionScope` (`MORNING` / `AFTERNOON`) từ bảng `shifts` thật trong DB, gom `branchIds` phủ hết chi nhánh active về Toàn công ty (`branchId = null`), và sinh cảnh báo deterministic cho HR duyệt HITL.

4. **RAG đồng nhất 1 không gian vector:**
   - `PolicyEmbeddingService.reindexAllPolicies()` khóa cố định 1 `EmbeddingClient` duy nhất cho toàn bộ lượt reindex; `PolicyVectorMemoryCache` trả `0.0` nếu lệch chiều; `PolicySearchTool` lọc `documentType` và hạn hiệu lực `effectiveTo` trước khi lấy `TOP_K`.

## Reason

- Tránh tình trạng hai luồng đọc song song (`WorkingDayService` vs `EffectiveDayRuleService`) khiến Web, Chatbot và Bảng công hiển thị mâu thuẫn.
- Mô hình Stack LIFO giải quyết tự nhiên cả 3 tình huống thực tế (*Toàn công ty → Chi nhánh*, *Chi nhánh → Toàn công ty hủy*, và *Cùng 1 thông báo nhiều phạm vi*) mà không làm luật cũ đè ngược luật mới.

## Impact

- `core-backend`: `EffectiveDayRuleService`, `ScheduleController`, `ScheduleQueryTool`, `PayrollQueryTool`, `AnnualLeaveService`, `AttendanceService`, `CheckInController`, `DailyTimesheetSnapshotService`, `TimesheetDraftService`, `OvertimePolicyService`, `DocumentParserService`, `PolicyEmbeddingService`, `PolicySearchTool`.
- `frontend`: `EmployeeSchedule.jsx`, `EmployeePolicies.jsx`, `CalendarExceptionRulesPanel.jsx`.

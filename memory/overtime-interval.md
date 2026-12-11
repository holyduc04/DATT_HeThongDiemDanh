# Khoảng tăng ca qua ngày

## Context
Ca đêm được neo vào ngày lịch phân ca, nhưng giờ OT thực có thể sang ngày hoặc tháng sau. Ngày nghỉ/lễ và khung đêm có thể đổi hệ số ngay giữa một khoảng OT.

## Decision
- Đơn OT vẫn dùng `requestKind=OVERTIME`, `reason` là văn bản tự nhập. `startDate` là ngày thực hiện làm thêm, `endDate` là ngày lịch của `otEndAt`; `otShiftId` được chọn từ các ca đang hoạt động khác trong danh mục sao cho không trùng với ca chính đã phân và khung giờ của ca làm thêm không chồng giờ (overlap) với bất kỳ ca chính nào của nhân viên (kiểm tra `[startDate - 1, startDate + 1]`).
- UI đăng ký OT chỉ chọn `Ngày làm thêm`, `Ca làm thêm` và `Nội dung công việc làm thêm`; hệ thống lấy trọn khung giờ của ca làm thêm đã chọn cho `otStartAt/otEndAt` (backend hỗ trợ tự suy từ `otShiftId` nếu client không gửi `otStartAt/otEndAt/endDate`).
- Endpoint `GET /api/v1/leaves/overtime-shifts?date=YYYY-MM-DD` trả về danh sách ca làm thêm khả dụng đã lọc bỏ ca chính và các ca trùng khung giờ với ca chính của người dùng.
- Mô tả request ở OpenAPI phải được sinh từ annotation của backend cho `/api/v1/leaves/submit`; không sửa file OpenAPI generated bằng tay.
- Kiểm khoảng OT với lịch ca và chấm công bằng thời điểm thực, không suy từ riêng `startDate`. Khoảng tối đa 12 giờ/ca và kết thúc chậm nhất ngày kế tiếp.
- Với ca OT không thuộc lịch ca chính (`user_shift_schedules`), `AttendanceService` cho phép check-in/check-out khi có đơn OT đã duyệt, không tính `regularMinutes` vào giờ công thường và không đánh `EARLY_LEAVE` theo toàn bộ độ dài ca; `DailyTimesheetSnapshotService` và `TimesheetDraftService` đối soát số phút OT đã duyệt mà không cộng vào `standardHours`.
- Chính sách OT có hai chiều `dayType` (`WORKDAY >= 1.50`, `REST_DAY >= 2.00`, `HOLIDAY >= 3.00`) và `timeBand` (`DAY` 06:00–22:00, `NIGHT` 22:00–06:00), liên kết với `policies` qua `source_policy_id` và đồng bộ hai chiều với `system_metadata` khi ban hành/sửa Quy chế hoặc sửa Tham số hệ thống (giữ nguyên bản ghi lịch sử kỳ trước). Mỗi đoạn thực tế phải có đúng một chính sách hiệu lực; không tự sinh hoặc hardcode hệ số ngầm.
- Màn hình điểm danh (`GET /api/v1/schedules/my-calendar` & `GET /api/v1/attendance/check-status`) giữ nguyên tách 2 bảng lưu trữ (`user_shift_schedules` vs `employee_requests`), nhưng gộp ca OT đã `APPROVED` vào lịch trong ngày kèm cờ `isOvertime` và `recommendedShiftId` để check-in chọn đúng ca OT đang mở.
- Khi tính công/lương, tách phút tại 00:00, 06:00 và 22:00, trả theo ngày lịch thực. Qua tháng thì đoạn thuộc kỳ tháng sau.

## Impact
Luồng duyệt phải kiểm cả tháng/ngày thực tế liên quan; bản công và payroll cần lưu phân đoạn và policy ID riêng thay vì một hệ số cho cả ngày neo.

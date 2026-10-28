# Khoảng tăng ca qua ngày

## Context
Ca đêm được neo vào ngày lịch phân ca, nhưng giờ OT thực có thể sang ngày hoặc tháng sau. Ngày nghỉ/lễ và khung đêm có thể đổi hệ số ngay giữa một khoảng OT.

## Decision
- Đơn OT vẫn dùng `requestKind=OVERTIME`, `reason` là văn bản tự nhập. `startDate` là ngày neo lịch ca, `endDate` là ngày lịch của `otEndAt`; `otStartAt/otEndAt` là mốc thời gian thực, chính xác đến phút.
- Mô tả request ở OpenAPI phải được sinh từ annotation của backend cho `/api/v1/leaves/submit`; không sửa file OpenAPI generated bằng tay.
- Kiểm khoảng OT với lịch ca và chấm công bằng thời điểm thực, không suy từ riêng `startDate`. Khoảng tối đa 4 giờ và kết thúc chậm nhất ngày kế tiếp theo quy tắc hiện hành.
- Chính sách OT có hai chiều `dayType` và `timeBand` (`DAY` 06:00–22:00, `NIGHT` 22:00–06:00). Mỗi đoạn thực tế phải có đúng một chính sách hiệu lực; không tự sinh hệ số NIGHT.
- Khi tính công/lương, tách phút tại 00:00, 06:00 và 22:00, trả theo ngày lịch thực. Qua tháng thì đoạn thuộc kỳ tháng sau.

## Impact
Luồng duyệt phải kiểm cả tháng/ngày thực tế liên quan; bản công và payroll cần lưu phân đoạn và policy ID riêng thay vì một hệ số cho cả ngày neo.

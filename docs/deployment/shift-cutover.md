# Chuyển phiên bản ca và định biên phòng ban

V33 đã được áp dụng trên MySQL local. Không sửa nội dung hoặc checksum của V33. Cột `shifts.max_slots` đã được thêm lại thủ công trên local với `NOT NULL DEFAULT 0` để image backend cũ tiếp tục đọc được. Backend mới không ánh xạ cột này và chạy được khi cột có hoặc không có.

## Trình tự triển khai

1. Sao lưu schema và dữ liệu, ghi nhận phiên bản Flyway và trạng thái cột `shifts.max_slots`; **dừng hẳn process/container backend cũ, bao gồm scheduler**, trước khi cho bản mới chạy V33/V34. Chỉ rút backend cũ khỏi luồng request là chưa đủ vì scheduler vẫn truy cập DB. V33 xóa cột nên không chạy song song image cũ với bước migration này.
2. Triển khai backend mới cùng V33/V34. Với DB local đã ở V33, Flyway chỉ áp V34; cột legacy đã khôi phục vẫn tồn tại và backend mới bỏ qua. Với DB chưa ở V33, Flyway áp V33 rồi V34 khi process/container backend cũ đã dừng hẳn.
3. Chỉ chuyển request sang backend mới sau khi startup và health check thành công, kiểm quyền `shift:write`/`schedule:assign`, ca gãy, định biên từng phòng ban và lịch cũ có `department_id`. V34 backfill lịch cũ theo phòng ban hiện tại, không phục hồi phòng ban lịch sử.
4. Nếu phải quay lại image cũ sau khi V33 đã áp, bảo đảm `shifts.max_slots` tồn tại (`INT NOT NULL DEFAULT 0`) trước khi cho image cũ nhận request. Không rollback Flyway hay xóa bảng định biên bằng suy đoán. Nếu schema đã có cột thì không thêm lần nữa.
5. Giữ cột legacy trong giai đoạn còn cần rollback image cũ. Chỉ lập migration phiên bản mới để bỏ cột sau khi chốt hết cửa sổ rollback; không chỉnh V33 đã áp dụng.

Giới hạn cũ theo toàn doanh nghiệp đã được V32 đặt về 0. Không có quy tắc đáng tin cậy để chia giá trị đó cho phòng ban, vì vậy định biên phòng ban ban đầu chưa giới hạn; nhân sự hoặc quản lý có `schedule:assign` đặt mức cần dùng trước khi vận hành chính sách giới hạn.

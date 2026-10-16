# Hồ sơ thiết kế triển khai hệ thống chấm công (baseline đa doanh nghiệp đã thay thế)

> **Quyết định hiện hành:** hệ thống chỉ có một doanh nghiệp vận hành và nhiều đơn vị/phòng ban. Không dùng hồ sơ đa tenant này làm kiến trúc đích mới; xem [ADR-005](../docs/adr/ADR-005-single-organization-unit-scope.md) và [memory hiện hành](../memory/single-organization-unit-scope.md).

Ngày lập: 2026-10-11. Trạng thái: **Đề xuất kỹ thuật để review**, chưa phải chức năng đã triển khai.

## Nguồn và phạm vi

- Quyền nghiệp vụ: [matrix V11.1](../docs/presentation/rbac-presentation-matrix.md). Không dùng các bản V6–V10 để tự mở rộng quyền.
- Snapshot khảo sát: HEAD `a3e859d4cf88cf8a55a02fe93a959391b2f67aa5` **cộng working tree chưa commit**. Chi tiết và giới hạn ở [hiện trạng](01-current-state.md).
- SHA-256 matrix lúc khảo sát: `af562e9de294b5529a985a3447b870304932d0ecc2c59a930c49dbf30e43fb12`.
- Task này chỉ tạo tài liệu: không sửa source ứng dụng, OpenAPI generated, không chạy migration, seed hay deploy.
- Database bên dưới là **thiết kế đích** dựa trên migrations và entity, không phải bản dump schema của DB đang chạy.
- Các trạng thái, tên bảng và Interface mới là đề xuất kỹ thuật để hiện thực quyền đã chốt. Điểm cần thêm quyết định nghiệp vụ được giữ mở ở [09](09-verification-and-decisions.md), không tự cấp quyền mới.

## Đọc theo thứ tự

| File | Nội dung |
| --- | --- |
| [01-current-state.md](01-current-state.md) | Bằng chứng mã nguồn, nền tảng đang dùng, các khoảng cách với matrix |
| [02-system-architecture.md](02-system-architecture.md) | Kiến trúc tổng thể, Module, Interface, trách nhiệm và lý do thiết kế |
| [03-authorization-design.md](03-authorization-design.md) | Permission–scope, grant đa nguồn, phân quyền dữ liệu/trường, chuyển quyền cũ |
| [04-database-design.md](04-database-design.md) | ERD, bảng/cột/khóa/chỉ mục, dữ liệu lịch sử và ràng buộc tenant |
| [05-state-machines.md](05-state-machines.md) | Trạng thái, sự kiện, quyền, guard, tác động và đường xử lý lỗi |
| [06-sequence-diagrams.md](06-sequence-diagrams.md) | Luồng tương tác từ giao diện đến nghiệp vụ, DB, AI và thanh toán |
| [07-api-and-frontend.md](07-api-and-frontend.md) | Contract hiện tại từ OpenAPI; đề xuất DTO, capability và giao diện |
| [08-migration-and-delivery.md](08-migration-and-delivery.md) | Chuyển tiếp không phá dữ liệu, thứ tự công việc, gate và rollback |
| [09-verification-and-decisions.md](09-verification-and-decisions.md) | Tình huống nghiệm thu, câu hỏi cần chốt, giới hạn xác minh |
| [10-data-integrity-and-mysql.md](10-data-integrity-and-mysql.md) | Cơ chế FK/unique/generated column/transaction cho các invariant dữ liệu |
| [permission-traceability.md](permission-traceability.md) | Đối chiếu từng permission trong matrix với Module và kiểm thử |
| [diagrams/README.md](diagrams/README.md) | Use case theo chức năng, sequence và communication diagram có nguồn PlantUML/SVG |

## Kiến trúc được đề xuất

Giữ **modular monolith Spring Boot + React + AI Flask riêng**, MySQL làm nguồn dữ liệu chính, object storage lưu file. Tách logic authorization, tổ chức/nhân sự, chấm công, đơn từ, bảng công, lương, thanh toán và nền tảng thành Module trong backend hiện có; chưa tách microservice hoặc bắt buộc thêm Redis/message broker.

Mỗi Module phải có Interface nhỏ, kiểm soát trạng thái và dữ liệu thuộc trách nhiệm của mình. Không coi menu bị ẩn là cơ chế bảo vệ backend. Khung này áp dụng skill `codebase-design`: gom quyết định quyền/scope vào một nơi thay vì để mọi controller tự ghép điều kiện.

## Hoàn thành hồ sơ không đồng nghĩa hoàn thành hệ thống

Kiểm tra tĩnh: `node impl/verify-docs.mjs`. PlantUML đã render thành công 16 sơ đồ use case/sequence/communication ngày 2026-10-11; việc render xác nhận cú pháp nguồn PlantUML, không kiểm chứng logic/runtime.

- Đã đọc source/spec phục vụ thiết kế; chưa xác minh schema vật lý, ngân hàng thật hay E2E các quyền.
- Khi bắt đầu triển khai, đọc Issue Loop, kiểm lại matrix hash và schema thực tế; cập nhật milestone tương ứng và sequence diagram trước khi báo xong module lớn.
- Các gói công việc trong tài liệu 08 là kế hoạch; không tự tạo trạng thái milestone đã hoàn thành.

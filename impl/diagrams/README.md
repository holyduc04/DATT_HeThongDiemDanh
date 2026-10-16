# Bộ sơ đồ nghiệp vụ

Tài liệu này thay thế bộ use case ban đầu đã nhầm **permission là use case**. Use case diễn tả mục tiêu nghiệp vụ mà actor muốn đạt; permission và scope chỉ là guard ở backend trước khi thực hiện mục tiêu đó.

| Nhóm | Nguồn PlantUML | Nội dung |
| --- | --- | --- |
| Use case | `usecase-*.puml` | Chức năng theo actor và mục tiêu nghiệp vụ |
| Sequence | `sq-*.puml` | Thứ tự gọi Module, dữ liệu và nhánh lỗi |
| Communication | `comm-*.puml` | Các đối tượng hợp tác; số trên mũi tên là thứ tự message |

Tất cả là **thiết kế đích** theo matrix V11.1 và [impl](../README.md), không xác nhận endpoint/runtime đã hoàn tất. Mã quyền chỉ nằm trong ghi chú guard để truy vết đến [permission traceability](../permission-traceability.md). Các quyết định còn mở, đặc biệt D01, D09 (signer) và D10, nằm tại [verification](../09-verification-and-decisions.md).

## Cách render cục bộ

```powershell
$diagramJar = Join-Path $env:TEMP 'attendance-diagram-tools/plantuml-1.2026.8.jar'
$diagramInput = Get-ChildItem -LiteralPath 'impl/diagrams' -Filter '*.puml' -File |
  Where-Object { $_.Name -ne 'style.puml' } | ForEach-Object FullName
& java '-Djava.awt.headless=true' -jar $diagramJar -charset UTF-8 -tsvg -o svg $diagramInput
```

File `style.puml` là include dùng chung, không phải sơ đồ độc lập. SVG là artifact render có thể tái tạo; nguồn `.puml` mới là nguồn sự thật.

## Danh mục

- Use case: [ESS](usecase-01-employee-self-service.puml), [nhân sự và cơ cấu](usecase-02-workforce-and-organization.puml), [ca và đơn từ](usecase-03-scheduling-and-approvals.puml), [công–lương–chi trả](usecase-04-timesheet-payroll-payment.puml), [quản trị](usecase-05-governance-and-platform.puml).
- Sequence: [chấm công](sq-01-attendance.puml), [đơn từ](sq-02-leave-and-delegation.puml), [đổi ca](sq-03-shift-swap.puml), [bảng công–lương](sq-04-timesheet-payroll.puml), [lệnh chi](sq-05-disbursement.puml), [cấp quyền và tenant](sq-06-authority-and-platform.puml).
- Communication: [chấm công](comm-01-attendance.puml), [đổi ca](comm-02-shift-swap.puml), [công–lương](comm-03-timesheet-payroll.puml), [lệnh chi](comm-04-disbursement.puml), [cấp đặc quyền](comm-05-authority.puml).

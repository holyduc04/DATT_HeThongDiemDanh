# Agent Documentation Structure

## Context

Dự án có nhiều boundary (React frontend, Spring Boot backend, Flask AI, MySQL) và cần một bộ quy tắc dùng chung cho agent/developer.

## Decision

Dùng `.agent/` làm playbook cấp repository. README gốc điều hướng đến tài liệu chuyên biệt cho BE, FE, API, design, security, sequence diagram, architecture và rules.

## Rationale

Tách tài liệu theo concern giúp task chỉ đọc đúng phạm vi, giảm suy diễn contract và giữ các quyết định kiến trúc/security có thể tái sử dụng.

## Impact

Mọi thay đổi module, contract, flow hoặc security phải cập nhật tài liệu `.agent` tương ứng cùng changelog; quyết định lâu dài cập nhật memory.

## Sequence diagram rule

Module lớn chỉ được đánh dấu hoàn thành khi sequence diagram tương ứng đã được cập nhật, bao gồm main flow và các nhánh lỗi/quyền truy cập liên quan.

## Use case và permission rule

Use case mô tả mục tiêu nghiệp vụ mà actor muốn đạt, ví dụ chấm công, đổi ca, chốt công hoặc lập lệnh chi. Permission và scope là điều kiện/guard để thực hiện use case, không phải use case và không được biến thành một ô chức năng riêng trong sơ đồ. Khi cần diễn tả hợp tác giữa đối tượng, dùng communication diagram với message đánh số; khi cần thứ tự thời gian và nhánh lỗi, dùng sequence diagram.

## Frontend entity display rule

Trong UI, entity có cả mã/id và tên chỉ hiển thị tên. Mã/id không được ghép cạnh tên hoặc đưa vào label/select/detail; chỉ giữ ở API value, filter kỹ thuật và form cấu hình cần nhập mã.

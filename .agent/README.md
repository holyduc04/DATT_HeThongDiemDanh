# Project Agent Playbook

Bộ tài liệu này là nguồn hướng dẫn làm việc thống nhất cho dự án **Hệ Thống Điểm Danh AI**.

## Phạm vi hệ thống

- `core-backend/`: Spring Boot 3.5.16, Java 25 LTS, port `8080`, cung cấp REST API và frontend tĩnh legacy.
- `frontend/`: React + Vite, port mặc định `5173`, giao diện quản trị và nhân viên.
- `ai-face-service/`: Flask + `face_recognition`, port `5000`, xác minh khuôn mặt/liveness.
- MySQL 8: dữ liệu nghiệp vụ, người dùng, chấm công, nghỉ phép, metadata.

## Cách sử dụng

1. Đọc `.agent/RULE/README.md` trước mọi task.
2. Đọc `.agent/ISSUE_LOOP/README.md` và `.agent/ISSUE_LOOP/issue-log.md` trước khi coding; ghi nhận issue mới hoặc recurrence sau khi verify.
3. Chọn tài liệu theo phạm vi thay đổi:
   - Backend: `.agent/BE/README.md`
   - Frontend: `.agent/FE/README.md`
   - API: `.agent/API/README.md`
   - UI/UX/design: `.agent/DESGIN/README.md`
   - Security: `.agent/SECURITY/README.md`
   - Luồng tuần tự: `.agent/SEQUENCE_DIAGRAM/README.md`
   - Kiến trúc và database: `.agent/ARCHITECTURE/README.md`
4. Khi thêm module hoặc quyết định quan trọng, cập nhật tài liệu liên quan và `CHANGELOG.md`.
5. Không ghi secret, token thật, dữ liệu khuôn mặt thật hoặc thông tin cá nhân thật vào tài liệu.

## Sơ đồ thư mục

```text
.agent/
├── README.md
├── ISSUE_LOOP/
│   ├── README.md
│   └── issue-log.md
├── BE/README.md
├── FE/README.md
├── API/README.md
├── DESGIN/README.md
├── SECURITY/README.md
├── SEQUENCE_DIAGRAM/README.md
├── ARCHITECTURE/
│   ├── README.md
│   ├── database.md
│   └── modules.md
└── RULE/README.md
```

## Nguồn tham khảo chuẩn

- [OpenAPI Specification](https://spec.openapis.org/oas/)
- [OWASP ASVS](https://owasp.org/www-project-application-security-verification-standard/)
- [C4 Model](https://c4model.com/diagrams)
- [arc42 Architecture Documentation](https://docs.arc42.org/)
- [Mermaid C4 diagrams](https://mermaid.js.org/syntax/c4.html)

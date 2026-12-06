# CLAUDE.md

Dùng `AGENTS.md` làm hướng dẫn chuẩn của repository. Chọn tài liệu theo phạm vi tại `.agent/README.md`; không nạp toàn bộ docs/memory cho mọi task.

Với câu hỏi về cấu trúc code, dùng CodeGraph hoặc codebase-memory nếu công cụ/index hiện có và coverage phù hợp. Dùng `rg` cho chuỗi literal, cấu hình, tài liệu, và vùng graph chưa được index. Không giả định MCP project hoặc coverage còn tồn tại nếu chưa kiểm tra.

Các lệnh chạy, phiên bản framework, kiến trúc và hợp đồng API phải lấy từ file cấu hình/tài liệu đang có trong repository; không giữ bản sao dễ lỗi thời trong file hướng dẫn này.

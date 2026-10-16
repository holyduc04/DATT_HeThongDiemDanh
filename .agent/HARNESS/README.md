# Codex Multi-Agent Software Engineering Harness
Phiên bản đặc tả 1.0 — tổng hợp trao đổi ngày 09/10/2026.

## Đây là gì?
Bộ tài liệu thiết kế một harness phát triển phần mềm đa agent: agent riêng thực hiện từng chuyên môn, review độc lập, quality gates có bằng chứng, vòng sửa lỗi và bộ nhớ bài học tổng quát. Tài liệu viết để áp dụng vào repository thực, không phụ thuộc Node.js hoặc Python.

Đây là **đặc tả và playbook**, chưa phải runtime đã chạy. Không có lời khẳng định rằng chép các Markdown vào repo sẽ tự spawn agent, cấp quyền, enforce gate hoặc tạo skill được Codex tự phát hiện. Các đoạn YAML và pseudocode chỉ là hợp đồng đề xuất, không phải schema cấu hình Codex chính thức.

## Đọc theo thứ tự
1. [Kiến trúc và sơ đồ](docs/01-architecture.md).
2. [SDLC và điều kiện chuyển bước](docs/02-sdlc.md).
3. [Hợp đồng worker](docs/03-worker-contract.md) và [registry](agents/README.md).
4. [Chuẩn kỹ thuật](docs/04-engineering-standards.md).
5. [API → UI và ngôn ngữ production](docs/05-product-presentation.md).
6. [Kiểm thử và bằng chứng](docs/06-testing.md).
7. [Vòng review và sửa lỗi](docs/07-review-loop.md).
8. [Khái quát bài học và chuyển giao](docs/08-learning-memory.md).
9. [Skill và playbook](playbooks/README.md).
10. [Runtime, isolation và persistence](docs/09-runtime-contract.md).
11. [Release và phục hồi](docs/10-release.md).
12. [Cách áp dụng và đánh giá harness](docs/11-adoption-evaluation.md).
13. [Ví dụ xuyên suốt](examples/invoice-export.md), [templates](templates/README.md), [nguồn và quyết định](docs/12-provenance-decisions.md).

## Nguyên tắc xuyên suốt
- Repository là nguồn sự thật. Code cho biết hành vi hiện tại; product policy cần nguồn đã được chấp nhận.
- Orchestrator điều phối; specialist thực hiện; reviewer độc lập xác nhận.
- Coder được viết unit test; QA kiểm chứng độc lập. Không để một agent tự đóng mọi vai trò.
- Quy tắc kỹ thuật chia thành bắt buộc, có điều kiện và heuristic; không dùng SOLID/DRY như khẩu hiệu.
- API response không phải mô hình hiển thị. Không lộ enum, metadata và thông báo kỹ thuật ngoài chủ đích.
- Bài học phải có cơ chế nhân quả, điều kiện áp dụng, ngoại lệ và kiểm chứng chuyển giao.
- Checklist, file CI, prompt permission và Markdown không chứng minh enforcement runtime.

## Những gì có / chưa có
| Có trong gói | Chưa triển khai |
| --- | --- |
| Kiến trúc, worker profiles, playbook và templates | Adapter spawn/wait/cancel của runtime |
| Gate, finding lifecycle, lesson lifecycle | State store, lock, revision guard thực thi |
| Chuẩn phát triển và production UX | Sandbox thực thi theo worker |
| Kịch bản kiểm thử harness | Kết quả chạy end-to-end đa agent |
| Ví dụ minh họa được đánh dấu | Test ứng dụng của một repo đích cụ thể |

Bắt đầu bằng README này. Không copy cấu hình runtime từ workspace cuộc hội thoại vào dự án. Không có secret, config môi trường hoặc binary trong gói.

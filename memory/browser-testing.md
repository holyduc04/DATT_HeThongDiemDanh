# Công cụ kiểm thử trên trình duyệt

## Yêu cầu

User chọn Chrome DevTools và yêu cầu cài qua Marketplace. Phải xác định client/Marketplace phù hợp; không tự chuyển sang đăng ký MCP thủ công hoặc coi package npm là plugin Marketplace đã cài.

## Trạng thái local

- Chrome stable có sẵn. Node hệ thống 22.11.0 không đáp ứng engines của `chrome-devtools-mcp` 1.12.0; runtime Node 22.23.4 riêng nằm trong `~/.codex/tools/chrome-devtools-mcp`.
- Thử standalone CLI đã mở login và chụp ảnh tại `docs/evidence/chrome-devtools-20261103/login.png`; daemon đã dừng và đăng ký MCP thủ công đã gỡ khi user làm rõ cách cài.
- User xác nhận dùng Marketplace Plugins của Codex. Plugin `chrome-devtools@chrome-devtools-codex-local` 1.12.0 đã installed=true, enabled=true trong Codex.
- Catalog cục bộ tại `~/.codex/marketplaces/chrome-devtools-codex-local/.agents/plugins/marketplace.json` trỏ Git chính chủ `ChromeDevTools/chrome-devtools-mcp`, pin SHA `92fc3399649ad06b363d62bae2f3a0926a7d8ad2`, dùng đúng tên portable manifest `chrome-devtools`. Đây là nguồn marketplace local tương thích, không phải entry public/curated. Không sửa manifest hoặc mcp.json trong plugin cache.
- Catalog upstream cũ có lỗi tên entry/manifest (IL-080) đã được bỏ khỏi cấu hình để tránh nhầm. MCP hiện được cung cấp bởi plugin; không có đăng ký MCP thủ công do task thêm.
- Không đồng nhất việc cài, bật và nạp công cụ vào phiên. Chỉ báo sẵn sàng sau khi kiểm chứng từng bước.

## Khởi động Codex với runtime phù hợp

Node mặc định 22.11.0 vẫn không chạy được server 1.12.0. Lệnh npx nguyên bản của plugin đã được kiểm chứng với PATH ưu tiên runtime Node 22.23.4 riêng. Mở terminal tại workspace, rồi chạy:

```powershell
$devtoolsNodeBin = Join-Path $env:USERPROFILE '.codex/tools/chrome-devtools-mcp/node_modules/node/bin'
$env:PATH = $devtoolsNodeBin + [System.IO.Path]::PathSeparator + $env:PATH
codex
```

Trong phiên mới, dùng `/plugins` và chọn nguồn `chrome-devtools-codex-local` để kiểm tra plugin. Phiên đang chạy trước lúc cài chưa có native tools mới. Không suy diễn rằng runtime phù hợp sẽ tự áp dụng cho Codex được mở bằng shortcut cũ; đó là process khác vẫn có thể dùng Node hệ thống.

## Phạm vi kiểm thử

Đã kiểm thử đăng nhập 7 tài khoản và 45 route theo 5 vai trò hiện có bằng CLI chính thức gọi Chrome DevTools MCP daemon; xem `docs/reviews/system-test-2026-11-03.md`. Đây là audit luồng đọc, form chưa submit và phân quyền chọn lọc; không chứng minh toàn bộ workflow nghiệp vụ. Cảnh báo label/autocomplete của login được theo dõi tại IL-081. Camera và chống giả mạo vẫn cần thiết bị thật; tham chiếu IL-002 trước khi đánh giá kết quả headless.

## Điều kiện đánh giá kết quả sau restore

- Inventory role/grant trước khi chọn tài khoản kiểm thử. Snapshot cũ có thể phục hồi assignment sai dù migration schema hoàn tất; không tự coi tài khoản mang tên HR/Checker là có quyền tương ứng (IL-038).
- Kiểm tra dữ liệu tiền đề cho kỳ công/chính sách trước khi tính kết quả luồng lương. HTTP 400/404 do chưa có kỳ hoặc chính sách cần phân loại BLOCKED, đồng thời ghi rõ UI có thể hiện lý do đủ rõ hay không (IL-083).
- Route render, Network còn pending hoặc HTTP 200 chưa chứng minh đã tải dữ liệu thành công. Với response lớn/quan hệ entity, cần xác minh body đọc hết và JSON hợp lệ; lưu bằng chứng riêng cho response từng lỗi hoặc còn pending (IL-001/IL-018).
- `functional-probes` và `integrity-probes` dùng page ID của phiên audit hiện tại; phải chạy audit và giữ daemon/session đăng nhập trước khi dùng. Phạm vi phòng ban 5/11 là fixture cụ thể, không phải quy tắc cứng của hệ thống.
- Không lưu mật khẩu/JWT trong evidence. Kiểm tra âm API quyền cao và kiểm tra phạm vi dữ liệu đều cần thiết; route guard UI riêng lẻ không chứng minh API đã bảo vệ đầy đủ.
- Raw evidence của đợt audit 2026-11-03 có snapshot/ảnh dữ liệu nhân viên nên giữ cục bộ, không đưa lên GitHub. Báo cáo tổng hợp và driver được version control; các đường dẫn raw evidence trong báo cáo là tham chiếu tại máy chạy kiểm thử.
- Kiểm thử mobile dùng viewport emulation và lưu `innerWidth/innerHeight` thực đo. `resize_page` có thể bị giới hạn kích thước cửa sổ; không ghi kích thước yêu cầu như kích thước đã xác minh (IL-084).

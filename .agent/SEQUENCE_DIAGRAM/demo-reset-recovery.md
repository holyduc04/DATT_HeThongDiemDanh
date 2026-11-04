# Reset demo tại chỗ và phục hồi đã kiểm chứng

Luồng RESET-DEMO-DATA-20261104 dùng wrapper có guard và JVM harness test-only. Wrapper kiểm định danh vật lý, SHA kế hoạch/tooling, maintenance và Flyway; harness kiểm độc lập JDBC rồi gọi dịch vụ nghiệp vụ thật. QA chạy độc lập bằng truy vấn chỉ đọc. Seed gồm nhiều stage commit nên phục hồi toàn bộ dựa trên fresh full backup đã restore thử; không hứa rollback xuyên DDL/stage.

```mermaid
sequenceDiagram
    actor Root as Điều phối đã được user duyệt
    participant W as Wrapper có guard
    participant S as MySQL nguồn
    participant C as MySQL cô lập
    participant H as Harness test-only
    participant Q as QA độc lập
    Root->>W: Gate maintenance, dừng backend/ngrok
    W->>S: Kiểm UUID/volume/DB/FK1/0writer, event OFF
    Q->>S: Chụp full79 canonical V80
    W->>S: Fresh backup V80
    W->>C: Restore đúng dump, khác server/volume
    Q->>C: So full79 exact
    H->>C: Flyway V81, seed13, workflow thật/negative
    Q->>C: Kiểm delta/schema/seed/workflow
    Root->>H: Gate chỉ migration nguồn
    H->>S: Flyway V81
    Q->>S: Minimaldelta và cross-lineage với clone PRESEED
    W->>S: Fresh backup V81
    W->>C: Restore đúng fresh81
    Q->>C: So full79 và row81 metadata exact
    Root->>H: Gate chỉ reset-seed nguồn
    H->>S: DELETE69 child-first FK1 trong một transaction
    H->>S: Seed13 qua các stage commit/dịch vụ thật
    Q->>S: 13/16/12, hai OPEN,11pending, catalog/integrity
    Root->>W: Gate runtime riêng sau offline QA
    W->>W: Đổi riêng JWT_SECRET, giữ private backup
    W->>W: Recreate backend exact image V81
    Q->>S: Login13, old token, API/UI, schema startup
    Q-->>Root: Login13/old-token đạt,3 finding còn Open
    Root-->>W: User nhận dữ liệu local, giữ ngrok STOPPED
    opt Cleanup originalON được root cấp riêng
        W->>S: Kiểm all-schemaevents0, record originalON/OFF
        W->>S: Khôi phục event originalON, không mở tunnel
    end
```

Nếu bất kỳ stage lỗi: giữ maintenance, báo đúng stage và dừng. Chỉ theo recovery gate riêng mới restore full dump phiên bản phù hợp và image bất biến tương ứng; QA lại full79 trước startup. Không tự retry seed hoặc SQL fake trạng thái APPROVED/PAID. Nguồn không chạy workflow duyệt demo; proof workflow chỉ ở clone.

Trạng thái bàn giao: nguồn13 tài khoản/16 gán vai trò/12 đối tượng lương, hai kỳ OPEN/11pending; QA dữ liệu380/380 đạt, backend immutablebf93 hoạt động với JWT mới.13 login direct/proxy và token cũ còn hạn bị từ chối đã kiểm; browser7 actor đại diện. Proxy từng502 đã xử lý bằng nginx test/reload, không đổi frontend container ID. IL-092/IL-093/IL-094 còn Open; user chọn nhận dữ liệu và giữ tunnel dừng. Event originalON đã khôi phục bằng cleanup gate, toàn server0event/cohort không đổi; việc này không đồng nghĩa all-security/UI/public acceptance và không mở ngrok. Clone test đã dừng riêng, container/volume/backup/evidence được giữ.

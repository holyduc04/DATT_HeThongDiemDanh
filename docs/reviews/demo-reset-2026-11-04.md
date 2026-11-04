# QA độc lập dữ liệu demo — 2026-11-04

Task: `RESET-DEMO-DATA-20261104`. Actor: QA độc lập `/root/reset_data_qa`.

Cleanup vận hành cuối do implementer thực thi theo root gate: event scheduler đã trở lại originalON, toàn server0event/FK1 và nguồn13/16/12/haiOPEN11pending giữ nguyên; ngrok vẫn STOPPED. Evidence `.local-backups/reset-demo-implementation-20261104/source-events-on-postcheck-v3.json` SHA `b1dd1a7b4d9be3d85986c0e3aa27b031030f89ffa29862512e9ac10e7c723a29`. Clone MySQL test đã dừng riêng sau kiểm UUID/volume; giữ container/volume/backup/evidence. Đây là cleanup trạng thái ban đầu, không phải nghiệm thu toàn bộ security/UI/public; IL-092/IL-093/IL-094 còn Open.

**Trạng thái bàn giao: dữ liệu nguồn hoàn thành, QA final 380/380 PASS; user chọn bàn giao local và giữ tunnel dừng.** Fresh V80/V81 đã restore thử, workflow cùng lineage đạt 493/493 trên clone; nguồn giữ tháng 10/11 OPEN và 11 pending. Đủ 13 tài khoản login/session/profile qua direct và proxy, token cũ bị từ chối; 7 actor đại diện đã kiểm Chrome. Ba vấn đề quyền đọc, hiển thị và CORS được bàn giao dưới dạng giới hạn còn mở; không nằm trong phạm vi sửa được duyệt.

User đã duyệt mở rộng V81 qua orchestrator để giải quyết blocker, authority private SHA `8131b36956a49169b9557b078d442dbdabd30b6282afa859946b4c6cb0195c61`. Các mục dưới phân biệt bằng chứng prototype, V81, rehearsal thành công và fresh-source gates; approval phạm vi không tự thay bằng chứng thực thi.

## Nguồn yêu cầu và snapshot

User đã xác nhận thực hiện tại chỗ qua orchestrator; giữ tên `attendance_current`. Các JSON kế hoạch vẫn mang trạng thái trước xác nhận, không được dùng trạng thái của chúng để suy ra kết quả thực thi.

| Input | SHA-256 đã xác minh |
| --- | --- |
| Kế hoạch in-place private | `e0118769d32bfe630b8b9b8b0048ba4ea9145a93f4e00b2425e46a08337da376` |
| Dataset private được duyệt | `c011e7701066bffa8d1e633fee8321d2d1223fa0a0fec4896dca7ae9c9b83a6b` |
| Phân loại 79 bảng cuối cùng | `4d8e6f3aed69cf1e75c0d44ce9aa6cf966c9a7f24cda0919c6e9af25a31f8605` |
| Schema và 10 catalog private | `ad0e631b0871742b97e63268200556a6d3f592cc05cee8c467d7f32d9efd6915` |

14 file được bảo vệ của các task đã chấp nhận trước đó khớp manifest khi chuẩn bị QA. Đây là kiểm tra snapshot chuẩn bị, phải kiểm lại trước bàn giao cuối.

## Bằng chứng đã chạy

Lệnh chuẩn bị: `node .local-backups/reset-demo-qa-20261104/prepare-readonly.mjs`.

Lệnh baseline: đặt `QA_ROOT_PHASE=SOURCE_BASELINE_SELECT`, rồi chạy `node .local-backups/reset-demo-qa-20261104/run-readonly.mjs`. Credential lấy từ Compose vào environment của tiến trình con; không đặt giá trị mật khẩu trên command line hoặc báo cáo. Bộ chạy chỉ thực thi `SELECT`, không gọi API hay dừng/khởi động dịch vụ.

Bằng chứng cục bộ, ngoài Git:

- `.local-backups/reset-demo-qa-20261104/preparation-report.json`.
- `.local-backups/reset-demo-qa-20261104/readonly-2026-11-04T075546171Z.json`: identity và digest nội dung của 10 catalog, digest định nghĩa cột.
- `.local-backups/reset-demo-qa-20261104/readonly-2026-11-04T075546171Z.tsv`: counts, Flyway và kết quả orphan checks.

| AC / kiểm tra | Kỳ vọng baseline | Thực tế | Trạng thái |
| --- | --- | --- | --- |
| QA-B01 — target | Container `attendance-db`, database `attendance_current`, MySQL 8.0.46, published `127.0.0.1:3308`, volume đã duyệt | Khớp identity/volume/port đã pin | PASS |
| QA-B02 — cấu trúc | 79 bảng, 149 FK constraints, 156 FK columns, 89 CHECK | Khớp | PASS |
| QA-B03 — Flyway | 80 migration thành công, không thất bại, bản cuối 80 | 80 / 0 / 80 | PASS |
| QA-B04 — FK | `foreign_key_checks=1`, không orphan | 149 constraint checks, tất cả 0 orphan | PASS |
| QA-B05 — soft user refs | Kiểm các cột actor/user số nguyên chưa có FK | 24 candidate checks, tất cả 0 orphan | PASS trong phạm vi candidate |
| QA-B06 — dữ liệu cũ | Ghi baseline, không áp assertion dataset mới | 1.227 users, 745 attendances, 876 schedules, 39 leaves, 4 corrections | OBSERVED |
| QA-B07 — catalog | Ghi digest 10 catalog làm mốc đối chiếu | Đã lưu private | CAPTURED |

Composite FK được kiểm theo `MATCH SIMPLE`: chỉ xét orphan khi **mọi** cột child trong constraint đều khác NULL. Soft-reference candidates là kiểm tra theo schema và tên cột; chưa chứng minh nội dung scope key, role-assignment ref, JSON hoặc audit text.

Baseline được lấy khi dịch vụ nguồn chưa dừng. Các SELECT riêng không tạo thành snapshot giao dịch chung; kết quả này không thay thế fresh backup và metadata sau khi đã chặn writer.

## Hạ tầng rehearsal đã kiểm chứng

Orchestrator cấp riêng quyền tạo MySQL test; sau đó cấp quyền recreate **đúng container/network test** để xử lý giới hạn host publishing. Volume test và password đã tạo được giữ nguyên. Không dừng/restart/remove tài nguyên nguồn.

| AC / kiểm tra | Thực tế | Trạng thái |
| --- | --- | --- |
| QA-I01 — image | MySQL 8.0.46, cùng image ID `sha256:7dcddc01f13bab2f15cde676d44d01f61fc9f99fe7785e86196dfc07d358ae2b` với nguồn | PASS |
| QA-I02 — identity | Container `attendance-reset-mysql-20261104`, UUID `7dec1d30-d827-11f1-bb13-12678ff4e72a`, khác nguồn và giữ qua recreate test container | PASS |
| QA-I03 — storage/network | Volume `attendance-reset-mysql-20261104-data`, bridge riêng `attendance-reset-isolated-20261104`; không mount volume hoặc dùng network nguồn | PASS |
| QA-I04 — truy cập host | Publish duy nhất `127.0.0.1:13308`; TCP connect và Java JDBC xác thực từ Windows host thành công | PASS |
| QA-I05 — trạng thái ban đầu | `attendance_current` có 0 bảng ứng dụng, FK ON, event scheduler OFF | PASS |
| QA-I06 — bảo vệ nguồn | 6 container nguồn giữ nguyên ID, StartedAt và trạng thái running trước/sau thao tác test infrastructure | PASS |

Lần tạo đầu với network `--internal` không publish host port trên Docker Desktop: cấu hình binding có nhưng `NetworkSettings.Ports` trống, TCP host trả `ECONNREFUSED`. Không bỏ qua lỗi; đã lưu evidence rồi chỉ recreate container/network test sau grant riêng. Bridge non-internal riêng khắc phục được bằng cả TCP và authenticated JDBC; đây không phải bằng chứng outbound của harness đã được chặn.

Bằng chứng private: `.local-backups/reset-demo-qa-20261104/isolated-mysql-port-gate-failed.json` và `isolated-mysql-manifest.json`; script tái tạo kiểm exact ID/owner label, schema test rỗng và không giao tài nguyên nguồn trước remove. Manifest hạ tầng có container/network ID, source ID/StartedAt trước/sau và kết quả JDBC. Credential chỉ nằm trong `isolated-mysql.env` ignored; không đưa giá trị vào báo cáo.

## Restore thử backup cũ và QA chỉ đọc

Implementer restore full backup đã pin SHA `d3db0a6ef23bb05322d79079a8405217f226a9f6639e4b5b41870528047b0b15` qua wrapper được review vào server test có UUID riêng. Journal: `.local-backups/reset-demo-implementation-20261104/prototype-prior-restore-v2.json`. QA chạy độc lập `verify-prior-restore.mjs` sau journal, không gọi reset/seed/harness.

| Kiểm tra sau restore cũ | Kết quả |
| --- | --- |
| Định nghĩa 79 bảng | Khớp dump sau chuẩn hóa khai báo charset dư thừa có cùng collation explicit |
| AUTO_INCREMENT 79 bảng | Khớp chính `CREATE TABLE` trong dump; không lấy metadata INFORMATION_SCHEMA cũ có cache làm authority |
| Counts 79 bảng | Khớp manifest backup cũ |
| Flyway history | SHA `ec4d49c385ff116b6682fdd95d9727988a89f44d185cade859395a33b59a4d54` khớp |
| CHECK và FK | 89 CHECK khớp sau giải mã một cấp escape của batch output cũ; 156 cột FK khớp định nghĩa |
| Orphan | 149 FK checks và 24 soft-user-reference candidates đều 0 |
| Nội dung 10 catalog | Digest có timestamp chuẩn hóa khớp baseline nguồn quan sát sau backup |

Evidence kết luận: `.local-backups/reset-demo-qa-20261104/prior-restore-qa-v2.json`, trạng thái `PASS_WITH_CHECKSUM_LIMITATION`. Đã capture digest từng bảng cho 79 bảng trên clone làm mốc mới. **Manifest backup cũ không có checksum từng bảng tại snapshot dump; chưa có bằng chứng mật mã độc lập về toàn bộ business row equality tại thời điểm đó.** So catalog với baseline quan sát muộn hơn là bằng chứng bổ sung, không thay checksum tại thời điểm backup. Không so mù dữ liệu mutable với nguồn đang chạy.

Lần so raw đầu tiên được giữ tại `prior-restore-qa.json`, không xóa để che failure. Phân loại đã xác minh trước khi chạy lại:

- `SHOW CREATE` sau restore thêm `CHARACTER SET utf8mb4` trước collation `utf8mb4_*` đã có; normalization chỉ bỏ đúng khai báo dư này, giữ nguyên collation, cột, key, CHECK và AUTO_INCREMENT.
- Schema inventory cũ dùng MySQL batch output có escape, lần đọc mới dùng raw; giải mã đúng một cấp escape cho CHECK rồi so toàn bộ định nghĩa.
- Source `SYSTEM/+07`, clone `SYSTEM/UTC`; digest timestamp hiển thị ban đầu khác nhau. Digest mới dùng thứ tự cột cố định, NULL riêng biệt và `UNIX_TIMESTAMP` decimal cho cột TIMESTAMP; cột DATETIME giữ nguyên wall clock. Sau chuẩn hóa, 10/10 catalog khớp. Session metadata ở `restore-session-metadata.json`; source baseline chuẩn hóa ở `readonly-2026-11-04T082123745Z.json`.
- AUTO_INCREMENT trong INFORMATION_SCHEMA inventory cũ khác ở 18 bảng; dump CREATE và clone metadata mới khớp 79/79. `information_schema_stats_expiry=86400` ở cả hai server; dùng dump CREATE làm authority ở gate thử này, không blanket-waive sai khác counter.

Không phát hiện semantic drift trong các kiểm tra trên. Review normalization độc lập vẫn là gate của orchestrator. Chưa seed hoặc thực thi workflow; source chưa vào maintenance và chưa có fresh snapshot để cấp quyền DELETE.

## Injection DELETE trước commit

Orchestrator cấp quyền riêng cho implementer chạy `delete-before-commit` trên clone. Đây là lần chạy opt-in thực, không phải lần Maven default-disabled/skip. QA xác minh độc lập exact marker `java.lang.IllegalStateException: Injected delete rollback` trong log private và journal SHA `d34f8262e068dec2a84233870767da07f673398ad6a9d2f4203f5e8f79d477f7`. Theo vị trí injection trong harness đã review, exception được ném sau khi 69 mutable tables rỗng và catalog chưa đổi, trước commit giao dịch DELETE. Context failure đơn thuần không được tính là proof này.

QA sau injection chỉ đọc lại server UUID `7dec1d30-d827-11f1-bb13-12678ff4e72a`, MySQL 8.0.46, FK ON, event OFF. So với baseline canonical clone `readonly-2026-11-04T082150381Z.json`, SHA `cfa63f0cebd21a15a4c6be537109af637cdb7e50ffbf30cfcedbbe6df14d716a`:

- 79/79 row counts và canonical row digests khớp, gồm cả 10 catalog và Flyway history.
- Định nghĩa cột, 79 CREATE TABLE và 79 AUTO_INCREMENT khớp trước/sau.
- 89 CHECK và 156 cột FK khớp; 149 FK orphan checks cùng 24 soft-user-reference candidates đều 0.

Kết quả `PASS`, evidence `.local-backups/reset-demo-qa-20261104/delete-rollback-qa.json`. Proof chỉ áp dụng rollback của giao dịch DELETE trước commit trên snapshot clone này; chưa chứng minh phục hồi sau một stage đã commit hoặc fresh gate cho nguồn.

QA đã siết helper theo review độc lập: status phải tính catalog mismatches; CHECK chỉ giải mã phía inventory batch cũ, giữ nguyên actual raw SQL. Hash phương pháp cũ/mới và các attempt được lưu riêng trong `qa-method-update-20261104.json`; không ghi đè raw failure hay báo cáo prior-restore v2. Chưa chạy positive reset/seed, workflow hoặc API.

## Đồng bộ timezone rehearsal

Orchestrator cấp riêng quyền `SET GLOBAL time_zone='+07:00'` trên đúng server test, sau khi guard UUID qua cả JDBC từ host và SQL. Đây là đồng bộ môi trường MySQL với timezone nghiệp vụ/JVM để diễn giải DATETIME, không thay ngày/clock hoặc làm giả điều kiện hiệu lực.

Evidence `.local-backups/reset-demo-qa-20261104/timezone-parity-manifest.json`, trạng thái `PASS`: connection SQL và JDBC mới đều có global/session timezone `+07:00`, `NOW()-UTC_TIMESTAMP()` tương đương 420 phút; MySQL 8.0.46, FK ON và event scheduler OFF. 79 bảng giữ nguyên canonical row digests/counts và định nghĩa cột trước/sau. Source vẫn `SYSTEM/+07`, 6 container nguồn giữ nguyên ID/StartedAt/running.

Global setting này chỉ áp dụng mặc định cho connection mới và không được persist qua restart MySQL. Nếu restart clone, phải kiểm lại timezone parity trước rehearsal. Chưa chạy reset/seed positive sau bước cấu hình này.

## Injection sau commit organization

Sau phase riêng của orchestrator, implementer thực thi lỗi sau khi stage `organization` đã commit. QA kiểm journal `prototype-organization-failure-v2.json`, SHA `d5e4f7fb243f0bc763b36ff24c0ffd4b89c83f758653dd86d7f7f057a075d6fd`, exact marker `java.lang.IllegalStateException: Injected stage failure: organization` và `lastCompletedStage=organization` trước đọc hậu kiểm.

Kết quả độc lập trên UUID clone cũ, timezone connection mới `+07:00`, FK ON, event OFF:

| Dữ liệu partial sau commit | Thực tế |
| --- | --- |
| Users / branches / departments / job titles / shifts | 13 / 2 / 7 / 7 / 2 |
| Employment profiles / authorization scopes | 12 / 18 |
| User roles / permission grants / authority sources | 0 / 0 / 0 |
| 69 bảng mutable | Đúng 7 bảng organization nêu trên có dữ liệu; 62 bảng còn lại rỗng |
| Head và phạm vi | 7 head thuộc đúng phòng, scope key hợp lệ; Admin không có employment profile |
| Catalog và cấu trúc | 10 catalog/Flyway/định nghĩa cột/79 table schema không đổi; 89 CHECK và 156 FK columns khớp |
| Counter và orphan | 79 AUTO_INCREMENT không lùi; 149 FK + 24 soft-reference checks đều 0 |

Evidence `.local-backups/reset-demo-qa-20261104/organization-partial-qa.json`, trạng thái `PASS_PARTIAL_COMMITTED_STATE`. Có 30 bảng khác baseline dữ liệu cũ; trạng thái partial còn tồn tại trong connection mới sau khi harness thất bại. Đây là proof **không có rollback toàn chuỗi stage**: DELETE và organization đã commit, RBAC và các stage sau chưa chạy. Schema comparison ở bước này bỏ riêng giá trị counter được insert mới làm tăng và kiểm monotonic riêng, không bỏ qua schema/CHECK/FK khác.

Tại gate partial này chưa có final seed hoặc recovery; QA dừng để orchestrator cấp phase restore riêng. Nguồn chưa bị reset và chưa gọi API/workflow. Kết quả recovery ở phase tiếp theo được ghi dưới đây.

## Phục hồi full dump sau stage đã commit

Sau grant riêng, implementer restore lại full backup SHA `d3db0a6ef23bb05322d79079a8405217f226a9f6639e4b5b41870528047b0b15` vào clone, journal `prototype-postcommit-recovery-v2.json`, SHA `eaf03e82b0e36b640d156af5e3d72925972b2d57710fea5901d12727cbfedf51`. QA đọc độc lập sau restore, không lấy exit code của MySQL làm proof toàn vẹn.

Evidence `.local-backups/reset-demo-qa-20261104/postcommit-recovery-qa.json`, trạng thái `PASS`:

- Actual connection vẫn đúng UUID clone, MySQL 8.0.46, FK ON, event OFF, timezone global/session `+07:00`, chênh UTC 420 phút.
- 79/79 bảng khớp canonical row counts/digests của baseline clone trước reset; định nghĩa cột, 79 DDL và 79 AUTO_INCREMENT khớp baseline chính xác, gồm 10 catalog và Flyway history.
- 89 CHECK và 156 cột FK khớp; 149 FK orphan checks và 24 soft-reference candidates đều 0.
- Toàn bộ 30 bảng từng khác ở partial state đã trở về giá trị baseline. Users trở từ 13 fixture rows tạm về 1.227 rows cũ; không còn user ở miền ID từ AUTO_INCREMENT trước organization trở lên, đồng thời toàn bộ users digest khớp baseline.

Đây là proof phục hồi full dump thực tế sau **stage đã commit**, khác với injection rollback trước commit. Restore có DDL implicit commit; không gọi đây là rollback giao dịch nguyên khối. Proof vẫn chỉ thuộc prototype backup cũ trên server cô lập; chưa đáp ứng fresh snapshot quiescent và rehearsal bắt buộc trước DELETE nguồn. QA dừng sau proof; chưa positive seed, API hoặc workflow.

## Positive seed trên clone

Sau grant riêng, implementer chạy đầy đủ `reset-seed` v2 không đặt failure flag; journal `prototype-positive-seed-v2.json`, SHA `ade3f8f52f8014f9556e841fb3a8f605225c71d584d6e852faf1c111408c74e0`, status `passed`, stage cuối `pending-submissions`. Bản sao Surefire xác nhận JVM thực thi 1 test, 0 skip, 0 failure, 0 error. Đây không phải kết quả test default-disabled.

QA đọc độc lập bằng `verify-positive-seed.mjs` trên actual UUID clone, timezone `+07:00`, FK ON, event OFF: **378/378 checks đạt**. Evidence `positive-seed-qa-v2.json`, SHA `dc7c2be698cff1fb363e0c1d58b8e8d3f57353fe95cde283b0e52d823bd57828` trong thư mục QA private.

| Miền kiểm tra | Kết quả thực |
| --- | --- |
| Tổ chức và danh tính | Đúng 13 users, 2 nhánh, 7 phòng/head, 7 chức danh, 2 ca; khớp từng email/tên synthetic/phòng/chức danh; không còn ID user cũ |
| RBAC | 16 assignments, 16 authority sources và 661 grants đang hiệu lực; khớp chính xác tuple subject/source/permission/concrete scope theo catalog và 7 head đã duyệt |
| Phạm vi quản lý | Grant xác nhận công/duyệt giải trình của từng Manager chỉ trỏ phòng trực tiếp; không lan xuống nhóm con hoặc HCM. Chưa phải proof API enforcement |
| Lương và bảo hiểm | 12 hồ sơ, salary, assignment, enrollments và khai báo tháng 10; số tiền theo 4 nhóm, trần/công thức bảo hiểm, liên kết version/rule/branch và actor HR/CEO đúng |
| Provenance | Reference nhập hẹp có audit pin plan, marker synthetic, actor CEO mới; salary đề xuất HR/duyệt CEO; assignment engine ghi `USER_PROFILE_UPDATE` cùng HR/ngày/chức danh/nhánh đúng |
| Ngày và pending | Tự tính 27 ngày làm việc tháng 10 từ thứ làm việc + catalog ngày nghỉ; 408 lịch, 348 công, 11 pending khớp từng applicant/ngày/loại/ca/peer/số tiền |
| Trạng thái bàn giao dự kiến | Tháng 10 và 11 đều OPEN, không có công/lương được khóa hoặc duyệt sớm; marker synthetic 30/09 → 01/10 đúng |
| Admin và boundary | Admin không có 14 loại dữ liệu ứng viên/nghiệp vụ đã kiểm; không bank config/key, face/avatar/reset token hoặc chứng cứ GPS/IP/ảnh giả; attendance có marker synthetic |
| Integrity và bảo vệ nguồn | 10 catalog/Flyway/schema 79 bảng nguyên; AUTO_INCREMENT không lùi; FK/CHECK đúng, 173 orphan checks đều 0; 14 source hashes và 6 container nguồn ID/StartedAt giữ nguyên |

Lần kiểm đầu `positive-seed-qa.json` có 18 mismatch do helper, được giữ lại cùng `positive-seed-difference-diagnosis.json`; reviewer độc lập xác nhận phạm vi sửa trước rerun v2. Không thay dữ liệu để làm test đạt: JSON effectiveness phải là boolean `true`; thời gian chỉ bỏ fraction toàn 0; assignment giữ đúng reference service `USER_PROFILE_UPDATE`; request đổi ca trực tiếp không có target tự đánh dấu peer accepted, request có peer thật vẫn chưa accepted. Method manifests trước/sau lưu riêng.

QA positive seed mới chứng minh dữ liệu và selected offline service execution trên clone. Chưa kiểm đăng nhập/token, menu/route/action/API, negative resource enforcement hoặc workflow tháng 10; không dùng kết quả này thay fresh gate hay nghiệm thu nguồn.

## Blocker workflow tháng 10

Workflow được orchestrator cấp phép chỉ trên clone; JVM thực chạy 1 test, 0 skip, 1 error. Journal `prototype-october-workflow-v2.json` ghi `JpaSystemException`; log xác nhận MySQL 1265 / SQLState 01000, `Data truncated for column 'state' at row 1`, tại `confirmByHr`.

SQL metadata thực cho `payroll_revisions.state` là `enum('DRAFT','CALCULATED','VERIFIED','APPROVED','PAID','INVALIDATED')`, thiếu `HR_CONFIRMED`. OpenAPI chính thức SHA `6319ab122e68a693428ba3ee01467d17144495fab1b961f95be752b63e1d2fbc` và runtime workflow có trạng thái này. Enum thiếu đã nằm trong dump V80 được pin trước reset; so 79 DDL sau workflow vẫn khớp schema cũ. **Owner: backend schema/migration compatibility**, không phải dữ liệu seed hoặc lý do để ghi SQL trạng thái APPROVED/VERIFIED giả.

QA chỉ đọc sau failure, actual UUID clone, `+07:00`, FK ON, event OFF. Evidence chính `october-workflow-failure-qa.json`, SHA `43a459b4d1f4091d311d62ce7f280f87c388e9cd8dd8b3bcad82938dbf58d8b7`; trạng thái `BLOCKED_SCHEMA_RUNTIME_MISMATCH`. **488 kiểm tra trạng thái partial/chi tiết/integrity đạt không có nghĩa workflow đạt.**

| Output mong muốn | Thực tế đã chứng minh |
| --- | --- |
| 7 head xác nhận công | Đủ 7 xác nhận đúng head/phòng, đã commit |
| HR khóa kỳ và snapshot | Tháng 10 LOCKED đúng HR; 372 daily rows (31 ngày × 12), 12 monthly rows, 324 input snapshots (27 ngày công × 12) |
| Maker tính, Checker thẩm tra | 12 payroll lines, 324 daily earning segments; maker/checker đúng hai người khác nhau, state còn VERIFIED |
| HR confirm, CEO approve | HR transaction thất bại và rollback; HR confirmation/approver fields NULL, không có audit HR/CEO approval đã commit |
| Detail và tổng tiền | Tính lại từng ngày bằng số nguyên cent theo quy tắc làm tròn engine: base 255.000.000,69; allowance 17.999.999,55; BH người lao động 28.437.000; BH người sử dụng 58.203.000; net 244.563.000,24 VND |
| Phạm vi 12 đối tượng | Admin không có daily/monthly/input/payroll row; số giờ chuẩn/thực/hưởng lương 216 mỗi người, không OT/khấu trừ/tạm ứng tháng 10 |
| Giữ fixture tháng 11 | Tháng 11 OPEN; toàn bộ row counts và digests của 11 pending không đổi, chưa tiêu thụ |
| Ngoại vi và nguồn | Không PAID/bank/payment artifact; face/attendance evidence inputs không đổi; 14 source hashes và 6 container ID/StartedAt nguyên |

Supplement `october-workflow-metadata-qa-v2.json`, SHA `2ab8bcff01be20a7b2cbe831d7791566cf962ad414ed0d812fface5041fe8915`, xác minh 79 table schema, 89 CHECK và 156 FK column definitions không đổi; 173 orphan checks đều 0. Chỉ các bảng workflow/audit và mutex `timesheet_request_gates` cho tháng 10 thay đổi; mutex hiện có đúng tháng 10/11. Raw metadata attempt thiếu bảng mutex trong allowlist được giữ lại và phân loại bằng `TimesheetRequestGateService.lockMonth`, không thay dữ liệu để đạt.

Negative cases chưa đủ proof về đúng lý do: Maker self-verify chỉ có assertion `AppException` class, không lưu error code/reason; Checker Executive grant assertion và thử khóa tháng 11 chưa tới vì failure trước đó. Không báo các case này đã pass ở API hoặc đã reject đúng reason. Phải bổ sung proof trước khi nghiệm thu đầy đủ.

QA không ALTER enum, sửa production, đổi SQL state, retry hoặc restore sau failure. Clone đang giữ trạng thái partial VERIFIED / tháng 10 LOCKED để điều tra; nguồn chưa vào maintenance/reset. Cần quyết định phạm vi sửa schema của owner và review riêng trước khi tiếp tục workflow hoặc fresh-source gate.

## Baseline cho phần mở rộng V81 đã duyệt

QA chỉ đọc lại clone trước V81: state VERIFIED ordinal 3, không drift ở cả 79 canonical table digests so với snapshot failure. Đã lưu 79 DDL, toàn bộ định nghĩa cột/FK/CHECK, history/checksums và enum attributes (NOT NULL, default NULL, charset/collation, comment, vị trí cột).

Manifest `v81-before-manifest.json`, SHA `33f1a493eee506b41480ab8aa4abd5930b0623697e9af47c68712df0a93ab7fa`; snapshot canonical `readonly-2026-11-04T091253659Z.json`, SHA `3f88a7271e6bff287ba215fa892c4a147faa4279c444cba94755ee1536705a6e`. 14 protected files và 6 source container IDs/StartedAt vẫn nguyên ở phase prototype này.

History hiện có **80 bản ghi = baseline version 0 + 79 SQL migrations**, không có version 57. QA pin đúng 79 file SQL hiện hữu đến V80 và toàn bộ 80 history rows; không suy số version thành số file hoặc tạo migration 57 còn thiếu. V81 phải thêm đúng một history row thành công, giữ toàn bộ dữ liệu/checksum lịch sử.

Kiểm hậu migration và no-op đều đã chạy thực trên clone, mỗi selected JVM test có 1 executed / 0 skip / 0 error. `v81-after-initial-qa.json`, SHA `2553c1b7dde4bf3b15a96f17a60a60d1370a838e7626289ce199ebddd98558cb`, xác nhận chỉ append `HR_CONFIRMED` cuối 6 enum cũ, giữ ordinal/attributes, 78 contents khác và schema ngoài đúng enum, FK/CHECK cùng toàn bộ old history/file hashes. Thêm đúng history V81 thành công.

`v81-after-idempotent-qa.json`, SHA `e5e289df93e50c065eb6ebaac5c9892b650724d6a3c3677d3b85110c346c856e`, xác nhận lần migrate lặp chạy 0 migration; toàn bộ 79 contents, row V81, columns và schema không đổi. Nguồn vẫn chưa bị migrate ở phase này.

## Rehearsal đầy đủ với V81

Theo gate riêng, clone được restore lại full backup V80 để khôi phục location template gốc, migrate V81 rồi seed v3. Không tự retry seed trên dữ liệu demo đã mất template. Journal seed `prototype-positive-seed-v3.json` SHA `8c4186c57a1aef92a03a9e1ce8168f26a616362f0132366290cbba5ac0cb213b`; 1 selected test thực thi, 0 skip/error. QA `positive-seed-qa-v3-corrected.json`, SHA `af969c75a807276c01897b58c1de0426d13dd2a42d0e2c9f3a4735c60a7a76c9`, đạt 379/379 checks với cùng dataset và invariant V81.

Raw v3 attempt còn 1 mismatch vì helper giữ audit plan pin V80 cũ; đã giữ artifact và focused recheck SQL, không bỏ audit hoặc sửa dữ liệu. Reference import thực có đúng authority `8131...5c61`, fixture v3 `f02a3e346ceb3e07d063f23f76a81a018df0d03eb7a9daab4e43fe64bb322a64`, actor CEO email, marker synthetic và đúng 1 import/13 role assignment audit. 378 checks khác đã chạy độc lập; kiểm Flyway giữ old 80 rows + đúng V81 success, không so timestamp row V81 với lần prototype trước khi đã có clean restore/re-migrate được cấp phép.

Workflow v3 journal `prototype-october-workflow-v3.json`, SHA `f0c1d387d36ff64bbed8ab0ec8e1ca7f3cd7208e41d4b5612a479ce0fab46c74`, có 1 executed / 0 skip/error và state APPROVED. QA `october-workflow-v3-qa.json`, SHA `9b92b4f4f77ffe29ab1a83d6e4981a25d4a9e0377e59ff8df5a72762d0cf6c3a`, **493/493 checks đạt**:

- Đủ 7 head xác nhận; HR khóa tháng 10; 372 daily rows, 12 monthly rows, 324 attendance inputs; Admin không vào cohort.
- 12 payroll lines và 324 earning segments đúng từng người/ngày/source version/rule; tính độc lập bằng số nguyên cent khớp tổng net 244.563.000,24 VND và các thành phần đã nêu ở attempt trước.
- Actor chain persisted đúng Maker → Checker → HR → CEO, state APPROVED, không PAID; audit từng bước đúng actor/thứ tự và xuất hiện một lần.
- Maker tự verify tại CALCULATED bị `AUTH_FORBIDDEN` với đúng lý do SoD; production controller proxy + service được thực thi. Checker approve tại HR_CONFIRMED bị method-security `AccessDeniedException`, đúng permission thiếu; cả hai không đổi revision/audit.
- Khóa tháng 11 bị `VALIDATION_FAILED` với đúng guard đầu tiên: pending nghỉ/OT 4, đổi ca 3, giải trình 3, từ xa 0, tiếp nhận muộn 0. Tháng 11/pending/audit không đổi; không tuyên bố đã chạm date guard.
- Toàn bộ nội dung 11 pending nguyên; catalog/Flyway/schema/FK/CHECK nguyên, 173 orphan checks đều 0; 14 source hashes và 6 source IDs/StartedAt chưa đổi tại phase clone.

Supplement `october-workflow-metadata-v3-qa.json` xác minh đúng 79 DDL V81, 89 CHECK, 156 FK column definitions và không có bảng ngoài workflow thay đổi. Đây là proof controller proxy/service trên clone **không có HTTP listener**; API/UI và dữ liệu nguồn vẫn phải kiểm riêng. Raw failure V80 được giữ nguyên SHA `43a459...d8b7`.

## Fresh backup V80 của nguồn sau quiescence

Maintenance được orchestrator cấp riêng: chỉ core backend/ngrok dừng; DB/frontend/AI/MinIO giữ nguyên ID/StartedAt. Coder ghi inventory event mọi schema bằng 0 trước khi tắt global event scheduler từ ON sang OFF; QA xác minh 0 connection khác / 0 active transaction trước và sau các capture, FK ON và timezone chênh UTC 420 phút. Chưa source DDL hoặc DELETE ở phase backup này.

`fresh-source80-before.json`, SHA `7070c5fbabddb8973f3f01c9f99e522b71d30f0e7543ca021ea108a02a61ffb6`, pin full 79 contents/DDL/authoritative SHOW CREATE next IDs/Flyway/FK/CHECK trước dump. Fresh SQL `.local-backups/reset-demo-implementation-20261104/fresh-source-v80-before-v81.sql` SHA `51d204e8045061d10a92da6021c14de20a29fe8e6206d6a470c5935ed2962e19`, 4.645.057 bytes, có footer.

`fresh-source80-after-backup.json`, SHA `4aa19d9ec6bbbd5196e13bfde5c581d4046be2e4574fc6c53e4f6e889ec25b52`, bind chính file/SHA/footer này và xác minh toàn bộ 79 contents/counts/DDL/counters/columns/history/FK/CHECK khớp trước dump; 173 orphan checks bằng 0. Source vẫn 1.227 users, 80 history rows. Đây là snapshot fresh có kiểm chứng, **chưa đủ quyền DELETE trước khi restore fresh backup và các gate tiếp theo đạt**.

## Fresh lineage và final source đã kiểm chứng

Các artifact QA dưới nằm trong thư mục private ignored `.local-backups/reset-demo-qa-20261104/`. Target server UUID được kiểm tại từng phase; không restore dump vào server nguồn.

| Artifact | Kết quả / SHA-256 |
| --- | --- |
| `fresh-clone80-restored.json` | Full79 exact từ fresh SQL V80; `42f156819611c5fb925374926f2a9d273c981fa5af582eed08f8fff7607004d6` |
| `fresh-clone81-preseed.json` | Canonical V81 lưu riêng trước seed; `e048bbd52c1cfd86d07bf7c10f2351b337c67aebe68978a8f138d1e0f7df7c75` |
| `fresh-positive-v81-qa.json` | 379/379 PASS trên fresh-derived clone; `ecb3075ccbdacc44d9e5ec8092946e6cb24e9b9b6d8a66f33cc3112ac1d69df6` |
| `fresh-workflow-v81-qa.json` | 493/493 PASS; `ff9619d08f801f9a1b7772155d8e33b649cda2b1a2aee89c62a2420abe147e8f` |
| `fresh-source81-before-backup.json` | V81 source chỉ đổi enum + thêm history81; `479235ee5c68a0d73933663cafcabc0e1aee34e5e4735a70dd78f640118045c2` |
| `fresh-source81-crosslineage-qa.json` | Khớp clone PRESEED; `eb2f628e6a7dfd4c5a9b7d0e42958a9132933c768910c2bb8d6b08e87712e84d` |
| `fresh-source81-after-backup.json` | Full79 trước/sau dump exact; `290453afa3e86329eb33c4637957993bfc8e8d448f0e495b35a8d3b1b06878e7` |
| `fresh-clone81-exact-restored.json` | Restore exact cả row81 metadata, không whitelist; `287c3d17e9eceff0562149d97f58c8d518f22bf37c15135c0b36f32f8d54cce0` |
| `source-final-positive-qa.json` | Final source 380/380 PASS; `6bd1ae40428c8aa9a96c3664406c49fae68b6f4e99cde33555c59a8a0a351ecc` |

Fresh SQL V81 `.local-backups/reset-demo-implementation-20261104/fresh-source-v81-before-reset.sql`: 4.645.210 bytes, footer đầy đủ, SHA `f22a1675908852b1334198426902bc61bc616a595a017a5da1dbcfc665f2724a`. Writer bị chặn trong capture/backup/restore gate. Source DELETE chỉ được cấp sau exact restore proof. Selected JVM test source seed thực thi 1, không skip/failure/error.

Crosslineage so source81 với clone PRESEED81 cho phép khác đúng thời điểm/thời lượng thực thi row81 giữa hai lần migrate, giữ old80 history/checksums. Restore fresh81 đối chiếu cùng dump yêu cầu cả row81 exact, không áp dụng ngoại lệ này. Full workflow cùng lineage đạt 7 head → khóa → tính → kiểm → HR confirm → CEO approve, 12 dòng, net 244.563.000,24 VND; source không chạy workflow đó.

Final source có 13 users mới, 16 assignments/16 sources/661 grants, 12 đối tượng, 408 lịch/348 công synthetic. Tháng 10/11 OPEN; 11 pending gồm 4 leave/OT, 3 correction, 3 đổi ca, 1 tạm ứng. Admin không có dữ liệu ứng viên công/lương, không bank/face/GPS giả. 10 catalog, V81 schema/history, counters không lùi, 173 orphan checks bằng 0 và 14 protected hashes đạt. Timezone nguồn SYSTEM/SYSTEM offset420 được giữ nguyên; không SET timezone nguồn để khớp helper clone.

## Runtime API/UI và finding còn mở

JWT runtime khớp key mới private, khác key cũ; environment ngoài JWT được giữ nguyên. Token Admin cũ được prevalidate200 trước maintenance, còn hạn khi kiểm sau restart, nhận403 `AUTH_002` không identity/data. Tiêu chí chấp nhận401 hoặc403. Đủ13 tài khoản login/me/profile đúng identity/roles qua direct8080 và proxy5173. Manager HN chỉ thấy phòng trực tiếp, không nhóm con/HCM; các manager đối chứng có phạm vi riêng đúng.

Raw API mỗi origin đạt 87/90 checks, giữ 3 assertions FAIL do ban đầu kỳ vọng 403 cho mọi endpoint thiếu read grant. Direct report SHA `dec2205be10386c2640ffb2ba6cef35305c3c5c11f56c83208e10357545cac1b`; proxy report SHA `710b1322bb866e492d52be448dddec75cd9d7d83970cd1d8e9d93efa347e1800`. Phân loại response: Employee/Admin đọc pending đổi ca nhận 200 với mảng rỗng; đây là kết quả không tiết lộ resource, không bằng chứng endpoint luôn 403. Admin đọc `/api/v1/leaves/all` nhận 4 DTO không thuộc mình. Admin thực có `leave:policy_manage` TENANT và `leave:read_own` SELF, không read_all/read_scope/approve; policy permission được security/controller dùng để mở đọc đơn. **IL-092 còn mở**, owner backend phân quyền; không gọi là role bypass hay sửa grant cho test đạt. DTO gồm identity/reason/attachment/date/policy fields; raw values giữ private.

`source-runtime-db-scope-qa.json`, SHA `560c1b1fa6fe2499bbde4e43ffb0275f0b5c6706c40dc8d4185a7c0503506fb0`, xác minh sau startup 79 DDL/1.035 columns, enum V81 và10 catalog không drift; 13/16/12, 2 OPEN/11 pending, revisions/bank/face0. Hibernate/DataSeeder không thêm chi nhánh/tài khoản hay đổi schema.

Proxy từng502 sau backend đổi IP; root cấp đúng1 nginx test/reload, giữ container ID/StartedAt. Sau reload proxy login hoạt động. Public-Origin preflight với hostname agent trước maintenance vẫn403 `Invalid CORS request` ở direct/proxy/biến thể Host công khai, trong khi local200. Evidence `runtime-exposure-origin-qa.json`, SHA `04ba42cb24365a189227200a3f7b27a2d64af00abc53313f548d7ad20bc20ce1`. Chưa tự sửa CORS hoặc mở ngrok.

Browser QA dùng Chrome DevTools CLI chính thức,7 context đại diện Admin/CEO/HR/Maker/Checker/Manager HN/Employee HN: menu → route → đọc action/data đạt trong phạm vi đã kiểm, dual-role portals đúng, manager direct scope đúng,2 kỳ Đang mở; không click approve/lock/peer-accept. Evidence `.local-backups/reset-demo-browser-qa-20261104/result.md` SHA `23bb0c79e80f111b338b11bac091a193acf5eb7e2ef153a6f88578d094effab7`. Chưa kiểm mọi route/action/mobile.

**BQA-ENCODING-01 còn mở:** Admin users DOM làm hỏng5 ký tự trong hai tên/phòng Việt chuẩn, trong khi Chrome Network response/proposal đúng. Browser xác minh ảnh + DOM codepoints + source repro: `cleanVietnameseText` nhận nhầm chữ â hợp lệ, cắt Unicode thành byte và TextDecoder tạo U+FFFD. Owner frontend utility/rendering; chưa sửa protected `displayLabels.js` hoặc dataset. Không tuyên bố toàn bộ quy chuẩn nhãn UI đạt.

## Trạng thái các gate

| Gate | Output phải kiểm chứng | Trạng thái / owner tiếp theo |
| --- | --- | --- |
| QA-R01 | Review tooling độc lập, guard target và hash | PASS — tooling v3 frozen và các gate riêng đã được review |
| QA-R02 | Restore full dump trên server/container/volume cô lập, UUID khác nguồn; so schema/catalog/Flyway/count/digest | PASS prototype backup cũ, kèm giới hạn checksum; không thay QA-F01 |
| QA-R03 | Reset 69 mutable tables với FK ON, giữ nguyên 10 catalog/schema/history và AUTO_INCREMENT | PASS clone và final source380 |
| QA-R04 | Inject lỗi sau DELETE 69 bảng, trước commit; kiểm marker thật và toàn vẹn trước/sau | PASS trên clone — không thay recovery sau commit |
| QA-R05 | Inject lỗi sau organization commit; chứng minh partial state khác baseline trước recovery | PASS partial committed state |
| QA-R06 | Full dump recovery sau stage đã commit; so toàn bộ baseline clone | PASS trên prototype backup cũ — không thay QA-F01 |
| QA-D01 | Đúng 13 tài khoản, 2 nhánh, 7 phòng, 7 chức danh, 2 ca, 16 role assignments; 12 đối tượng lương | PASS final source380 |
| QA-D02 | Đủ 7 head, manager scope trực tiếp; CEO/HR/Checker có Line Manager explicit; Admin không có hồ sơ lương/nghiệp vụ | PASS SQL final/manager API; Admin read-policy finding riêng |
| QA-A01 | 13 login, grant hiệu lực, menu → route → action → API, phạm vi dữ liệu | PASS13 API direct/proxy và7 UI representative; IL-092/BQA-ENCODING-01 mở |
| QA-A02 | Manager HN thấy pending của phòng mình, không thấy nhóm con/HCM; self-approval/SoD bị từ chối | PASS manager read API; exact SoD denials PASS clone controller/service, không mutate nguồn |
| QA-W01 | Trên rehearsal clone: 7 xác nhận phòng → khóa tháng 10 → calculate → verify → HR confirm → CEO approve | PASS v3/V81 trên clone; không phải nguồn |
| QA-F01 | Fresh backup sau maintenance, restore/rehearsal đúng fresh snapshot trước DELETE nguồn | PASS fresh80 workflow/crosslineage và fresh81 exactrestore |
| QA-F02 | Offline final integrity, JWT mới, token cũ bị từ chối, login mới, ngrok mở cuối | PASS offline/JWT13/API/local; user quyết định giữ ngrok dừng, không yêu cầu nghiệm thu public |

## Giới hạn và các bài học áp dụng

- IL-038: kiểm `user_roles` và grant hiệu lực sau restore; tên tài khoản/chức danh không chứng minh quyền. Không tự sửa role để làm test đạt.
- IL-083: kiểm dữ liệu tiền đề trước luồng lương; thiếu kỳ/chính sách là blocker có owner, không coi response 400/404 thành nghiệp vụ đã đạt.
- IL-084: nếu kiểm mobile phải ghi viewport thực đo và chờ trang ổn định trước đo DOM.
- IL-085/086: chỉ đưa báo cáo tổng hợp vào Git; credential, JWT, dump và bằng chứng thô giữ private ignored.
- 16 testcase thất bại đã có trước task không thuộc phạm vi sửa; chưa chạy lại full suite và không tuyên bố toàn bộ suite xanh.
- Chưa kiểm camera, chống giả, GPS thực, email, ngân hàng hoặc dữ liệu blob. Không tạo bằng chứng thành công giả cho các boundary này.

Dataset nguồn đã hoàn thành và dùng được tại `http://localhost:5173` với mật khẩu private đã bàn giao. Cả hai kỳ và 11 pending được giữ để người dùng tự thao tác; QA không chạy workflow nghiệp vụ trên nguồn. User quyết định **“Bàn giao dữ liệu, giữ tunnel dừng”**; ngrok phải giữ STOPPED và không còn gate nghiệm thu public trong phạm vi bàn giao này. Ba vấn đề code/config/hiển thị trên giữ OPEN; không sửa production, role, grant hoặc CORS. Event scheduler OFF là trạng thái snapshot QA lịch sử; cleanup cuối đã khôi phục ON ban đầu với inventory event mọi schema bằng0. Record `source-events-on-v3.json` và hậu kiểm `source-events-on-postcheck-v3.json` trong thư mục implementation private xác nhận nguồn13/16/12/haiOPEN11pending nguyên; clone MySQL test đã dừng riêng và giữ volume/backup/evidence. Không có kết luận toàn bộ UI/bảo mật/public runtime PASS.

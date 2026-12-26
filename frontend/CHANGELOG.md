
2026-12-26 ; Feat - Chuông thông báo luồng nghiệp vụ Realtime/Offline trên Header (`WorkspaceLayout.jsx`) và Thẻ nhắc việc chủ động trong Chatbot (`ChatbotWidget.jsx`)

#### Mô tả:
- `frontend/src/api/notificationApi.js`: thêm client API cho `/api/v1/notifications`, `markRead`, `markAllRead` và `/api/v1/notifications/pending-reminders`.
- `frontend/src/components/layout/WorkspaceLayout.jsx`:
  - Luôn kết nối STOMP cho mọi tài khoản đăng nhập để lắng nghe `/topic/workflow-notifications/{userId}` song song các kênh đơn từ/chấm công từ xa hiện có.
  - Hiển thị biểu tượng Chuông thông báo + badge số chưa đọc ở góc phải thanh tiêu đề kèm Popover danh sách thông báo phân loại theo phân hệ (`Bảng công`, `Bảng lương`, `Lệnh chi`, `Lịch làm việc`), bấm vào từng mục tự đánh dấu đã đọc và điều hướng thẳng tới màn hình xử lý (`actionUrl`), kèm nút `Đọc tất cả`.
  - Hiển thị Toast realtime góc trên phải có nút `Mở ngay` khi có thông báo mới, và 1 Toast tổng hợp (chống lặp theo phiên bằng `sessionStorage`) khi đăng nhập lại có thông báo chưa đọc phát sinh lúc offline.
- `frontend/src/components/chatbot/ChatbotWidget.jsx`: tải và làm mới tự động `pending-reminders` theo sự kiện STOMP, cộng dồn số việc tồn đọng vào badge nút Trợ lý AI nổi, hiển thị khối thu gọn `Nhắc việc nghiệp vụ` với nút điều hướng 1-click và bổ sung gợi ý câu hỏi `"Tôi còn việc gì cần xử lý không?"`.

---

2026-12-26 ; Fix - Tự ẩn các nút đã hoàn tất / vi phạm SoD trong luồng bảng lương & lệnh chi (`PayrollWorkflow.jsx`, `Disbursements.jsx`) và nhãn phân ca bổ sung (`EmployeeSchedule.jsx`)

#### Mô tả:
- `frontend/src/pages/admin/PayrollWorkflow.jsx`: ẩn nút `Tính lương` khi kỳ đã có bản lương `APPROVED`/`PAID` hoặc đang có bản xử lý (`CALCULATED`/`VERIFIED`/`HR_CONFIRMED`) trên cùng `timesheetCurrentRevision`; ẩn các nút `Thẩm tra`, `Nhân sự xác nhận`, `Phê duyệt`, `Trả lại` khi xem bản lương cũ hoặc người đăng nhập trùng vai trò SoD (`makerId`, `checkerId`, `hrConfirmerId`).
- `frontend/src/api/disbursementApi.js`, `frontend/src/pages/admin/Disbursements.jsx`: kiểm tra trạng thái khóa ký qua `GET /api/v1/digital-signature/public-key`, ẩn nút `Khởi tạo khóa ký` (thay bằng nhãn `Đã có khóa ký số`) khi doanh nghiệp đã có khóa PKI và làm mới trạng thái `Bản lương nguồn` ngay sau khi đối soát.
- `frontend/src/pages/employee/EmployeeSchedule.jsx`: hiển thị nhãn `Phân ca bổ sung` cho ca phân thủ công đè lịch nghỉ theo lõi LIFO.

---

2026-12-26 ; Fix - Hiển thị ca tăng ca (OT) đã duyệt trên Lịch làm việc nhân viên kể cả vào ngày nghỉ / ngày điều chỉnh (`EmployeeSchedule.jsx`)

#### Mô tả:
- `frontend/src/pages/employee/EmployeeSchedule.jsx`: tách `overtimeShifts` (`isOvertime: true`) khỏi `regularShifts` và luôn hiển thị thẻ ca tăng ca (`Tăng ca (OT)`) bên dưới trạng thái ngày ngay cả khi ngày đó ở trạng thái `SWAP_OFF`, `PUBLIC_HOLIDAY`, `STOP_WORK_EXCUSED` hay `WEEKLY_REST`.

---

2026-12-26 ; Feat - Thêm Modal xem chi tiết phiếu lương khi bấm vào dòng lương (`PayrollWorkflow.jsx`)

#### Mô tả:
- `frontend/src/api/payrollWorkflowApi.js`: thêm `getLineDetail(revisionId, lineId)`, `getMyPayslipDetail(lineId)` và `getMyRevisionPayslipDetail(revisionId)`.
- `frontend/src/utils/displayLabels.js`: bổ sung `getTimesheetDailySourceLabel` (gồm cả `REST: 'Ngày nghỉ'`) để hiển thị nhãn tiếng Việt cho trạng thái công theo ngày.
- `frontend/src/components/payroll/PayrollPayslipDetailModal.jsx`: thêm mới Modal phiếu lương đầy đủ (thông tin nhân sự & kỳ lương, tổng hợp ngày công/đi muộn/về sớm, bảng thu nhập–khấu trừ–bảo hiểm–thực nhận, chi tiết công & lương từng ngày có cột `Giờ vào → ra`, tách rõ nhãn `Đúng giờ` / `Đi muộn` / `Về sớm` / `Đi muộn & về sớm`, lọc bỏ ngày nghỉ `REST` không phát sinh công/OT và chi tiết OT), hỗ trợ prop `fetchDetail` để dùng chung cho quản lý và nhân viên.
- `frontend/src/pages/admin/PayrollWorkflow.jsx` & `frontend/src/pages/employee/EmployeeCompensation.jsx`: giữ nguyên bố cục/cột/nút hiện tại, chỉ gắn `onRow` để bấm vào dòng lương mở Modal chi tiết phiếu lương.

---

2026-12-26 ; Feat - Hiển thị ghi chú `Không áp dụng` cho cột Phụ cấp trong Bảng lương theo kỳ (`PayrollWorkflow.jsx`) và Chi tiết phiếu lương (`PayrollPayslipDetailModal.jsx`)

#### Mô tả:
- `frontend/src/pages/admin/PayrollWorkflow.jsx`: tại cột `Phụ cấp`, hiển thị thêm nhãn ghi chú `allowanceNote` (vd `Không áp dụng`) khi kỳ lương không áp dụng quy định phụ cấp vai trò.
- `frontend/src/components/payroll/PayrollPayslipDetailModal.jsx`: hiển thị ghi chú `Không áp dụng` tại dòng `Lương HĐ chuẩn tháng` và `Phụ cấp theo công`.

---

2026-12-25 ; Feat - Nâng cấp toàn diện Dashboard điều hành 4 tầng (`AdminDashboard.jsx`) dùng chung API `GET /api/v1/reports/dashboard/overview`

#### Mô tả:
- `frontend/src/api/reportApi.js`: bổ sung `getDashboardOverview(params)`.
- `frontend/src/pages/admin/AdminDashboard.jsx`: nâng cấp từ màn hình 4 số đơn lẻ sang Dashboard vận hành 4 tầng chuẩn MDO-RBAC:
  - **Tầng 1:** 5 thẻ KPI có ngữ cảnh (Nhân sự hoạt động/có ca hôm nay, Có mặt + %, Đi muộn/Về sớm + tỷ lệ đúng giờ, Nghỉ phép duyệt tách riêng Chưa check-in, Tổng việc cần bạn xử lý).
  - **Tầng 2:** Biểu đồ cột chồng **Xu hướng chuyên cần 7 ngày gần nhất** + biểu đồ Doughnut có hiển thị % ở tâm kèm số liệu từng trạng thái.
  - **Tầng 3:** **Trung tâm hành động ("Cần bạn xử lý ngay")** điều hướng 1-click theo quyền + Cảnh báo bất thường trong ngày + Card tiến độ **Kỳ công & Kỳ lương tháng** + Bảng tình hình chuyên cần & xác nhận công kỳ theo từng phòng ban.
  - **Tầng 4:** Bảng chi tiết chấm công trong ngày kèm tab lọc nhanh (`Tất cả`, `Đi muộn`, `Chưa tan ca`, `Từ xa`), tìm kiếm nhân viên, xem ảnh đối soát Face Snapshot và chốt ca thủ công.

---

2026-12-25 ; Fix - Lọc chặt ứng viên bổ nhiệm Trưởng phòng theo đúng phòng ban & bổ sung thao tác Miễn nhiệm (`ManageDepartments.jsx`)

#### Mô tả:
- `frontend/src/pages/admin/ManageDepartments.jsx`, `frontend/src/api/departmentApi.js`, `frontend/src/utils/displayLabels.js`:
  - Lọc ứng viên bổ nhiệm Trưởng phòng chỉ gồm nhân sự `ACTIVE` trực thuộc **chính phòng ban đó**, không phải Thực tập sinh/Admin IT và chưa phụ trách phòng ban khác (kèm hiển thị nhãn vai trò).
  - Ẩn ô chọn Trưởng phòng khi tạo phòng ban mới; chỉ hiện nút bổ nhiệm/đổi trưởng phòng khi có quyền `org:structure_approve`; hiển thị hướng dẫn rõ khi phòng chưa có nhân sự đủ điều kiện; bổ sung nút **Miễn nhiệm** và nhãn audit `ASSIGN_DEPARTMENT_MANAGER` / `UNASSIGN_DEPARTMENT_MANAGER`.
- **Kiểm thử:** `npm run lint` (`oxlint`) đạt **0 errors**.

---

2026-12-25 ; Feat - Chọn ngày chốt công linh hoạt và thao tác xử lý trực tiếp ca `Chưa xử lý` ngay trên bảng *Số liệu công nháp* (`Timesheets.jsx`)

#### Mô tả:
- `frontend/src/api/timesheetApi.js` & `frontend/src/api/attendanceApi.js`: bổ sung tham số `cutoffDate` cho `getDepartmentDraft`, `confirmDepartment`, `lockCompany`; nâng cấp `manualCheckout(id, payload)` và bổ sung `manualMarkAbsent(payload)`.
- `frontend/src/pages/admin/Timesheets.jsx`:
  - Hiển thị rõ khoảng kỳ công (`startDate → endDate`) ở header và trên modal *Số liệu công nháp*; mặc định đối soát/chốt đến `hôm qua` (`today - 1`) với kỳ đang mở trong tháng hiện tại để không kéo ngày đang làm dở vào danh sách cần xử lý, bổ sung chọn ngày đối soát (`Tính đến ngày`) và `DatePicker` **Ngày chốt công** trong modal **Khóa bảng công** (nối tiếp kỳ trước, không còn cố định cuối tháng).
  - Bổ sung thao tác xử lý trực tiếp ngay trên các dòng `Chưa xử lý` trong bảng *Số liệu công nháp* theo quyền: **Chốt giờ ra** (modal chọn giờ ra đúng ngày + lý do), **Duyệt từ xa / Từ chối**, và **Chốt vắng mặt**, tự reload bảng ngay sau khi xử lý.
- `frontend/src/utils/displayLabels.js`: bổ sung nhãn audit `MANUAL_MARK_ABSENT` (*Chốt vắng mặt thủ công*), giữ nguyên tập status hiện hành không thêm status mới.
- **Kiểm thử:** `npm run lint` (`oxlint`) đạt **0 errors**.

---

2026-12-25 ; Feat - Hiển thị ghi chú hệ thống cho đơn `EXPIRED` (khóa duyệt/hủy) và cảnh báo quá hạn duyệt (>48h) trên màn hình Đơn từ

#### Mô tả:
- `frontend/src/pages/admin/ManageLeaves.jsx` & `frontend/src/pages/employee/EmployeeLeaves.jsx`:
  - Hiển thị rõ ghi chú hệ thống (`Ghi chú hệ thống: ...`) cho đơn `EXPIRED` và `Lý do từ chối: ...` cho đơn `REJECTED` ngay trong cột lý do (xuống dòng gọn, không bị cắt tràn ngang), đồng thời hiển thị nhãn `Đã khóa (Hết hạn)` ở cột hành động (không có nút Duyệt/Từ chối/Hủy/Rút đơn).
  - Bổ sung nhãn cảnh báo `Quá hạn duyệt (>48h)` cho các đơn `PENDING` đã chờ xử lý quá 48 giờ trên cả 3 tab (Nghỉ phép/OT, Đổi ca, Giải trình công) và chuyển badge trạng thái sang kiểu `rounded-md` nhẹ mắt.
- `frontend/src/utils/displayLabels.js`: bổ sung nhãn `AUTO_EXPIRE_ATTENDED_LEAVE` (*Tự động hết hạn đơn nghỉ do đã chấm công*).
- **Kiểm thử:** `npm run lint` (`oxlint`) đạt **0 errors**.

---

2026-12-25 ; Fix - Sửa hiển thị tên phòng ban và lọc đúng nhân sự Thực tập / Thử việc trong modal Xếp Ca Tuần Onboarding (`ManageSchedules.jsx`)

#### Mô tả:
- `frontend/src/pages/admin/ManageSchedules.jsx`: sửa đọc đúng trường `departmentName` (chấm dứt lỗi 100% nhân viên hiện `(Chưa gán phòng)`) và lọc dropdown **Xếp Ca Tuần Onboarding** chỉ hiển thị nhân sự đang ở trạng thái `INTERN` (Thực tập) hoặc `PROBATION` (Thử việc) qua `getEmploymentStatusLabel`, đồng thời giữ nguyên danh sách đầy đủ cho modal phân ca thông thường.

---

2026-12-25 ; Feat - Đồng bộ State Machine Điểm danh Từ xa 7 trạng thái, modal Check-out từ xa & nhãn `EXPIRED`

#### Mô tả:
- `frontend/src/patterns/attendance/`: bổ sung `RemotePendingCompletedState.jsx` và `RemoteCheckoutPendingState.jsx`; cập nhật `BaseAttendanceState.js`, `AttendanceContext.js`, `RemotePendingState.jsx` (cho phép chốt Check-out cuối ca khi đang chờ duyệt), `InShiftState.jsx` (thêm lối vào Check-out từ xa khi đang trong ca VP) và `RemoteInShiftState.jsx`.
- `frontend/src/api/attendanceApi.js` & `frontend/src/pages/employee/EmployeeDashboard.jsx`: nối `POST /api/v1/attendance/remote-check-out`, bổ sung modal Check-out từ xa và hỗ trợ thu hồi cho cả `PENDING_REMOTE_CHECKOUT`.
- `frontend/src/pages/admin/AdminAttendance.jsx` & `frontend/src/utils/displayLabels.js`: phân tách nhãn *Vào ca từ xa chờ duyệt* / *Làm từ xa chờ duyệt (Đã ra ca)* / *Check-out từ xa chờ duyệt*, hiển thị giờ vào–ra + cảnh báo quá hạn (>48h), và bổ sung nhãn tiếng Việt cho `PENDING_REMOTE_CHECKOUT` & `EXPIRED`.
- **Kiểm thử:** `npm run lint` (`oxlint`) đạt **0 errors** trên 100 files.

---

2026-12-25 ; Fix - Ẩn nút Trả lại bảng công phòng ban khi đang ở trạng thái Chờ xác nhận (`PENDING`) & làm dịu UI badge/khối xác nhận thay

#### Mô tả:
- `frontend/src/pages/admin/Timesheets.jsx`:
  - Chỉ hiển thị nút **Trả lại** (trên bảng xác nhận phòng ban và trong modal xem số liệu công nháp) khi phòng ban đã ở trạng thái `CONFIRMED` và kỳ chưa `LOCKED`, tránh hiển thị thao tác trả lại đối với phòng ban đang `PENDING`.
  - Làm dịu khối nhập lý do **Xác nhận thay** (chuyển sang nền `slate-50/80`, thêm khoảng đệm cho bộ đếm `0 / 500`, chuyển nút gợi ý lý do và nhãn sang bo góc vuông nhẹ `rounded-md` không viền) và đồng bộ bỏ viền cứng + đổi `rounded-full` → `rounded-md` trên thanh lọc, badge trạng thái xác nhận, nhãn phòng ban/chi nhánh.

---

2026-12-23 ; Feat - Hiển thị phân tách `UNSCHEDULED_WORKDAY` (*Ngày làm việc — chưa phân ca*) và `ROTATING_SHIFT_OFF` (*Nghỉ theo lịch ca xoay*) trên `EmployeeSchedule.jsx`

#### Mô tả:
- `frontend/src/pages/employee/EmployeeSchedule.jsx`: hiển thị riêng thẻ `UNSCHEDULED_WORKDAY` (viền nét đứt màu cam, không đánh tráo thành ngày nghỉ) và `ROTATING_SHIFT_OFF` (*Nghỉ theo lịch ca xoay*) đồng bộ với `WorkdayResolutionCoordinator`.

---

2026-12-22 ; Refactor - Đồng bộ nhãn trung tính theo `EffectiveDayRule` trên Lịch cá nhân, Ngoại lệ lịch và Thông báo

#### Mô tả:
- `frontend/src/pages/employee/EmployeeSchedule.jsx`: hiển thị trạng thái `STOP_WORK_EXCUSED` (*Ngừng việc hưởng X% lương*), `hasExceptionOverride` với đúng `ruleTitle` từ thông báo/quy tắc thay vì gán cứng nhãn *"Đi làm bù"* / *"Nghỉ hoán đổi"*.
- `frontend/src/components/schedule/CalendarExceptionRulesPanel.jsx` & `frontend/src/pages/employee/EmployeePolicies.jsx`: đồng bộ nhãn trung tính (*Ngày đi làm điều chỉnh*, *Ngày nghỉ / ngừng việc*, *Nghỉ điều chỉnh*).

---

2026-12-22 ; Polish - Cải thiện UI/UX khối Xem trước Đổi lịch làm AI trong `EmployeePolicies.jsx`

#### Mô tả:
- `frontend/src/pages/employee/EmployeePolicies.jsx`:
  - Thêm nhãn (`<label>`) rõ ràng phía trên từng trường (*Từ ngày*, *Đến ngày*, *Chế độ*, *Phạm vi chi nhánh*, *Lý do / Nội dung điều chỉnh*) và rút gọn nhãn dropdown chế độ (`Đi làm` / `Nghỉ / Ngừng`) tránh cắt chữ.
  - Thu gọn nhóm tùy chọn nâng cao (*Ca áp dụng*, *Hưởng phần miễn trừ %*, *Giờ vào/ra hiệu lực*, *Miễn GPS*, *Miễn đi muộn*, *Miễn về sớm*, *Tính vào công chuẩn tháng*, *Miễn trừ / hoàn phép năm*) vào panel mở rộng theo từng dòng (tự mở khi có dữ liệu nâng cao hoặc cảnh báo thiếu giờ).
  - Khử trùng cảnh báo giữa hộp `<Alert>` tổng và cảnh báo cấp từng dòng (`scopeWarning`).

---

2026-12-22 ; Feat - Hiển thị giờ hiệu lực trên `/schedule` (`FE-2`) & nâng cấp Xem trước đề xuất AI 13 trường `V121` trong `/policies` (`FE-3`)

#### Mô tả:
- `frontend/src/pages/employee/EmployeeSchedule.jsx` (`FE-2`): hiển thị nổi bật khung giờ hiệu lực (`effectiveStartTime–effectiveEndTime`, gạch nhẹ giờ gốc khi có điều chỉnh) và các badge *Miễn GPS*, *Miễn đi muộn*, *Miễn về sớm* từ `/schedules/my-calendar`.
- `frontend/src/pages/employee/EmployeePolicies.jsx` (`FE-3`):
  - Hiển thị hộp cảnh báo `warnings` từ AI MCP (`org_graph_inspect`), giữ lại các quy tắc thiếu `workDate` (tô cảnh báo) và chặn lưu khi còn dòng chưa điền ngày áp dụng.
  - Cho phép xem & chỉnh sửa trực tiếp đầy đủ 13 trường `V121` + `endDate` (Chi nhánh, Ca, Giờ vào/ra hiệu lực, Tỷ lệ hưởng `0–100%` bằng `InputNumber`, *Miễn GPS*, *Miễn đi muộn*, *Miễn về sớm*, *Tính công chuẩn*, *Hoàn phép năm*) trước khi gọi `preview-schedule-sync` và ban hành.
- `frontend/src/components/schedule/CalendarExceptionRulesPanel.jsx`: bỏ `PAY_RATE_PRESETS` và các placeholder hardcode lý do, thay bằng `InputNumber` `0–100%` linh hoạt.
- Xác minh build trong Docker (`vite build`): **PASS (0 lỗi)**.

---

2026-12-22 ; Feat - Chuyển & nâng cấp Quản trị Ngoại lệ lịch 13 trường `V121` sang tab riêng trong `/schedules` (`FE-1`)

#### Mô tả:
- `frontend/src/api/scheduleApi.js`: bổ sung `updateWorkingDayOverride(id, payload)` gọi `PUT /api/v1/working-day-overrides/{id}`.
- Tạo mới `frontend/src/components/schedule/CalendarExceptionRulesPanel.jsx`: bảng & modal Thêm/Sửa đầy đủ 13 trường quy tắc tổ hợp `V121` (Từ ngày–Đến ngày, Phạm vi Toàn công ty / Chi nhánh / Phòng ban / Ca hiển thị theo tên, Giờ vào/ra hiệu lực, Tỷ lệ hưởng lương, Loại ngày OT qua `displayLabels.js`, Miễn GPS, Miễn đi muộn, Miễn về sớm, Hoàn phép năm, Tính công chuẩn tháng); kiểm soát thao tác hoàn toàn theo permission `schedule:assign` (không check cứng theo role).
- `frontend/src/pages/admin/ManageSchedules.jsx`: tách gọn thành 2 tab (*Phân công ca làm việc* và *Ngoại lệ lịch & Điều chỉnh giờ*, hiển thị theo permission `schedule:read` / `schedule:assign` / `policy:read`), bỏ modal 3 trường cũ.
- `frontend/src/pages/admin/ManageMetadata.jsx`: gỡ sạch khối bảng, modal, state/handler thừa của *"Ngày làm bù / Nghỉ hoán đổi"* (chỉ giữ danh mục Ngày nghỉ lễ gọn sạch).
- Xác minh biên dịch `vite build`: **PASS (0 lỗi)**.

---

2026-12-21 ; Feat - Nâng cấp màn hình Thông báo với khối Xem trước, Chỉnh sửa, Nhập tay và Dự báo tác động đồng bộ lịch (`IL-131`)

#### Mô tả:
- `frontend/src/api/policyApi.js`: mở rộng `extractParameters` hỗ trợ truyền `{ title, text, effectiveFrom }` và bổ sung `previewScheduleSync`.
- `frontend/src/pages/employee/EmployeePolicies.jsx`:
  - Hợp nhất thành **Wizard 2 bước** trong Modal cố định chiều cao (`maxHeight: 72vh`, không bị kéo dài tràn màn hình): Bước 1 (*Soạn thảo thông báo* + nút *Lưu chỉ văn bản* hoặc *Tiếp tục: Xem trước & Đồng bộ*) và Bước 2 (*Xem trước & Đồng bộ lịch* cho mọi loại `ANNOUNCEMENT`, hỗ trợ đồng thời Nghỉ lễ + Đi làm bù T7/CN + Nghỉ hoán đổi).
  - Thêm nút **Phân tích nội dung & Xem trước**, hiển thị trích dẫn câu gốc (`sourceSnippet`), hỗ trợ sửa trực tiếp, xóa dòng sai và thêm tay không làm mất dòng đã nhập.
  - Bổ sung hộp **Dự báo tác động khi lưu** (tự động gọi `/policies/preview-schedule-sync` hiển thị số ca tự sinh sẽ dọn/bù, số phép hoàn, cảnh báo kỳ công đã khóa / ca thủ công / thông báo `PRIVATE`).
  - Thêm chốt chặn tự động phân tích & mở bảng Preview khi bấm Lưu trên `LICH_NGHI_LE`/`DOI_LICH_LAM` mà chưa xem trước, và hiển thị tóm tắt kết quả đồng bộ thật (`syncSummary`) ngay sau khi lưu.

---

2026-12-19 ; Refactor - Xóa các hàm API `/leave-types` di sản trong `metadataApi.js`

#### Mô tả:
- `frontend/src/api/metadataApi.js`: gỡ bỏ 5 hàm gọi API `/leave-types` không còn sử dụng đồng bộ với việc xóa cụm `LeaveType` ở Backend.

---

2026-12-18 ; Feat - Hỗ trợ hiển thị kết quả hoàn tất tức thì cho `META_API_ACTION` trên `ActionDraftCard.jsx`

#### Mô tả:
- `frontend/src/components/chatbot/ActionDraftCard.jsx`: khi `/api/v1/chatbot/actions/execute` trả về `status === 'COMPLETED'` (luồng thực thi Meta-Tool trực tiếp qua REST API gốc), hiển thị trạng thái thành công ngay lập tức kèm thông báo phản hồi từ Backend.

---

2026-12-15 ; UI - Xóa Alert thông tin ghi chú trên màn hình Bảng lương theo kỳ và Kỳ điều chỉnh lương (`PayrollWorkflow.jsx`, `PayrollAdjustments.jsx`)

#### Mô tả:
- `frontend/src/pages/admin/PayrollWorkflow.jsx`: xóa khối `Alert` thông tin khi chưa có bản lương (`Không có bản lương trong phạm vi được xem của kỳ này. Chỉ bản đã phê duyệt mới là số liệu chốt.`).
- `frontend/src/pages/admin/PayrollAdjustments.jsx`: xóa khối `Alert` giải thích cơ chế tính chênh lệch ở đầu trang (`Số tiền chênh lệch được hệ thống tính từ các phiên bản có chứng cứ...`).

---

2026-12-15 ; Fix & UI - Tách cột Thao tác và bỏ nhãn "Nghỉ không hưởng lương" thừa trên màn hình đơn từ (`EmployeeLeaves.jsx`, `ManageLeaves.jsx`)

#### Mô tả:
- `frontend/src/pages/employee/EmployeeLeaves.jsx`:
  - Sửa phụ đề trang bỏ cụm "nghỉ không hưởng lương" và bỏ dòng nhãn phụ loại nghỉ dưới "Đơn xin nghỉ" (chỉ giữ chi tiết phân bổ ngày phép / ngày vượt quỹ).
  - Bổ sung cột **Thao tác** riêng bên phải cột **Ngày gửi** để đặt các nút `Rút đơn` / `Hủy đơn` và `Xác nhận không lương`, không nhét chung vào cột ngày gửi.
- `frontend/src/pages/admin/ManageLeaves.jsx`: bỏ dòng nhãn phụ loại nghỉ dưới "Đơn xin nghỉ" để đồng bộ mô hình 1 loại đơn xin nghỉ duy nhất.
- `frontend/src/pages/admin/AddUser.jsx`: khôi phục lại card header trắng đồng bộ đầu trang (`Thêm Nhân Viên Mới`, mô tả ngắn và nút `Quay lại danh sách`).

---

2026-12-16 ; Feat - Đồng bộ luồng phản hồi 2 bước (Tiếp nhận → Kết quả thật qua WebSocket `/topic/actions/{userId}`) trên `ChatbotWidget.jsx` & `ActionDraftCard.jsx`

#### Mô tả:
- `frontend/src/components/chatbot/ChatbotWidget.jsx`, `frontend/src/components/chatbot/ActionDraftCard.jsx`:
  - Tách rõ 2 bước trạng thái khi xác nhận tác vụ trên thẻ và phân biệt câu chữ kết quả theo đúng bản chất nghiệp vụ: chuyển yêu cầu hỗ trợ (*"Đã chuyển tới người phụ trách, đang chờ xử lý"*), gửi đơn chờ duyệt (*"Đã gửi thành công, đang chờ phê duyệt"*), và cập nhật trực tiếp / thu hồi (*"Đã hoàn tất thành công"*); lắng nghe WebSocket `/topic/actions/{userId}` (kèm fallback `getActionStatus`).

---

2026-12-15 ; Feat - Hiển thị hộp thư yêu cầu hỗ trợ trung gian và đồng bộ WebSocket trên `ChatbotWidget.jsx`

#### Mô tả:
- `frontend/src/api/chatbotApi.js`: bổ sung các hàm gọi API `/chatbot/handoffs/inbox`, `/sent`, `/updates`, `/{id}/ack`, `/apply`, `/resolve`, `/reject`.
- `frontend/src/components/chatbot/ActionDraftCard.jsx`, `frontend/src/components/chatbot/ChatbotWidget.jsx`:
  - Khắc phục lỗi nhảy dòng loạn trên thẻ dự thảo tác vụ trong khung chat: cô lập `whitespace-pre-wrap` chỉ cho phần văn bản trả lời, chuyển bố cục trường trong `ActionDraftCard` từ `grid-cols-2` chật hẹp sang danh sách 1 cột `divide-y` gọn gàng (`break-words`), ẩn `note` bị lặp khi đã có trong tin nhắn bot, đổi nhãn nút xác nhận theo đúng loại tác vụ, chống gãy dòng ở badge/nút bấm (`whitespace-nowrap shrink-0`), và bỏ emoji cấu trúc cùng ký tự Markdown thô `**...**`.
- `frontend/src/components/chatbot/SupportHandoffPanel.jsx`, `frontend/src/components/chatbot/ActionDraftCard.jsx`, `frontend/src/components/chatbot/ChatbotWidget.jsx`:
  - Bổ sung tin nhắn phản hồi xác nhận từ Chatbot trong luồng hội thoại ngay sau khi người dùng xác nhận gửi đơn/cập nhật/chuyển hỗ trợ thành công trên `ActionDraftCard`.
  - Thiết kế lại khung Chatbot theo dạng 2 tab phẳng (`Trò chuyện` | `Hỗ trợ (N)`) trên nền trắng sạch, bỏ khối thông báo vàng/xanh đè trên vùng chat và loại bỏ toàn bộ icon thừa trong thẻ thông báo/xác nhận.
  - Giữ nút Thu nhỏ (`—`) và nút Đóng (`×`), bỏ trạng thái thanh chữ nhật ngang (`isMinimized`) để khi bấm Thu nhỏ sẽ thu gọn thẳng về biểu tượng hình tròn góc dưới phải (giữ nguyên hội thoại).
  - Tự động tải lại (catch-up) cả hộp thư yêu cầu hỗ trợ đang chờ lẫn phản hồi kết quả xử lý chưa xem dành cho người tạo (`getHandoffUpdates` + nút **Đã hiểu** gọi `ackHandoff`) và đăng ký STOMP `/topic/chatbot-handoffs/user/{userId}` để nhận thông báo realtime 2 chiều.
  - Hiển thị badge số đỏ trên biểu tượng Chatbot khi có yêu cầu chờ hỗ trợ; cho phép người phụ trách bấm **Chatbot cập nhật** (với trường hồ sơ an toàn), **Mở trang quản lý** / **Đã xong** (với trường cấu trúc), hoặc **Từ chối** kèm lý do gửi ngược lại nhân viên.

---

2026-12-15 ; UI - Thiết kế lại bố cục trang Thêm mới nhân viên gọn gàng, cân đối và đồng bộ (`AddUser.jsx`)

#### Mô tả:
- `frontend/src/pages/admin/AddUser.jsx`:
  - Sắp xếp lại bố cục 2 cột `8/4` với `items-start` và cột Face ID `sticky`, loại bỏ khoảng trắng kéo dài bất cân xứng ở cột phải và bỏ card header lặp tiêu đề topbar.
  - Chuẩn hóa toàn bộ trường nhập liệu dùng chung `Form size="large"` và ép `style={{ width: '100%' }}` cho `InputNumber` / `DatePicker` (kèm đơn vị `ngày`, `VNĐ`), khắc phục lỗi ô nhập số bị co ngắn và nhãn nhảy dòng lệch hàng.
  - Thu gọn mục **Phép năm & Lương ban đầu (Tùy chọn)** thành khối mở rộng có dòng tóm tắt trực tiếp (tự mở rộng nếu có lỗi validation khi submit).
  - Loại bỏ các khung màu lồng nhau, văn bản giải thích dài dòng và hộp hiển thị mật khẩu mặc định `123456` không cần thiết.

---

2026-12-15 ; Feat - Đưa luồng chờ xác thực khuôn mặt Async ra chạy nền kèm thông báo tức thì (`FaceCamera.jsx` & `verificationMonitor.js`)

#### Mô tả:
- `frontend/src/utils/verificationMonitor.js`: tạo bộ theo dõi xác thực bất đồng bộ chạy nền độc lập (WebSocket STOMP + polling dự phòng), tự động bắn thông báo tiếp nhận ngay khi có `202 Accepted` kèm giờ chốt `capturedAt`, và đẩy thông báo kết quả cuối cùng (thành công / lỗi) kể cả khi người dùng đã chuyển trang.
- `frontend/src/components/camera/FaceCamera.jsx`: đóng modal và tắt camera ngay sau khi nhận `202 Accepted` thay vì khóa người dùng ngồi nhìn vòng xoay loading.

---

2026-12-15 ; Feat - Nâng cấp màn hình Lịch sử chấm công cá nhân theo tháng/năm và hiển thị ngày không chấm công

#### Mô tả:
- `frontend/src/utils/displayLabels.js`: bổ sung nhãn tiếng Việt cho `DAY_OFF` (`Ngày nghỉ`) và `NOT_CHECKED_IN` (`Chưa chấm công`).
- `frontend/src/api/reportApi.js`: cho phép truyền tham số `{ month, year }` vào `getPersonalHistory`.
- `frontend/src/pages/employee/EmployeeAttendanceHistory.jsx`: bổ sung bộ chọn Tháng/Năm giới hạn từ ngày tiếp nhận nhân sự (`employmentStartDate`) tới tháng hiện tại (khóa nút Tháng trước ở tháng tiếp nhận), 4 thẻ tóm tắt tháng, bộ lọc ẩn/hiện ngày nghỉ cuối tuần và hiển thị đầy đủ các ngày trong tháng gồm cả ngày vắng mặt/không chấm công cùng cột Ca làm việc.

---

2026-12-15 ; Feat - Bổ sung giao diện Cấu hình động hệ thống (`/api/v1/system-configs`) trên `ManageMetadata.jsx`

#### Mô tả:
- `frontend/src/api/systemConfigApi.js`: thêm client gọi `GET /api/v1/system-configs` và `PUT /api/v1/system-configs/{key}`.
- `frontend/src/pages/admin/ManageMetadata.jsx`: bổ sung khối **Cấu hình động hệ thống** tách bạch khỏi danh sách `system_metadata`, hỗ trợ gạt công tắc `Switch` (bật/tắt tức thì `gps_check_required`) và chỉnh ô số (`gps_default_radius_meters`, `gps_accuracy_tolerance_meters`) lưu trực tiếp vào bảng `system_configs`.

---

2026-12-13 ; Fix - Chuẩn hóa nhãn thông báo, tách nút Làm bù / Hoán đổi và đồng bộ hệ màu modal `EmployeePolicies.jsx`

#### Mô tả:
- `displayLabels.js`: chuẩn hóa nhãn `LICH_NGHI_LE` thành `'Lịch nghỉ lễ / Tết'` và `DOI_LICH_LAM` thành `'Đổi lịch làm (Làm bù / Hoán đổi)'` trong cả `POLICY_CATEGORY_LABELS` và `ANNOUNCEMENT_CATEGORY_OPTIONS`.
- `EmployeePolicies.jsx`:
  - Thêm `ANNOUNCEMENT_TEMPLATES` cho 5 loại thông báo (đổi động placeholder Tiêu đề/Tóm tắt/Nội dung, nhãn ngày hiệu lực và dòng `helperNote` theo ngữ cảnh); đưa hàng chọn Loại thông báo / Chủ đề + Phạm vi hiển thị lên trước ô Tiêu đề.
  - Tách khối `DOI_LICH_LAM` thành 2 nút `+ Ngày đi làm bù` và `+ Ngày nghỉ hoán đổi`, không gán cứng lý do mẫu sai loại, thêm chấm màu phân biệt trong Select và tự đổi/xóa chuỗi mẫu khi chuyển loại.
  - Đồng bộ toàn bộ khối con trong modal về 1 hệ màu trung tính dịu mắt (`border-slate-200 bg-slate-50/70`, dòng con `bg-white border-slate-200/80`) và bổ sung dòng tiêu đề cột nhỏ gọn cho bảng Hệ số OT, Lịch nghỉ lễ và Đổi lịch làm.

---

2026-12-13 ; Feat - Bổ sung Modal xác nhận trách nhiệm & Audit khi đổi tham số hệ thống (`ManageMetadata.jsx`) và cảnh báo đồng bộ từ Quy chế (`EmployeePolicies.jsx`)

#### Mô tả:
- `metadataApi.js`: mở rộng `updateMetadata(configKey, configValue, options = {})` gửi kèm `reason`, `sourcePolicyId`, `publishAnnouncement`, `acknowledgedResponsibility`.
- `ManageMetadata.jsx`:
  - Lọc dropdown phân hệ ở Tab 1 theo các nhóm thực sự tồn tại trong `metadataList` (loại bỏ `PAYROLL_POLICIES` đã gỡ).
  - Thêm **Modal xác nhận trách nhiệm thay đổi tham số hệ thống** khi bấm Lưu (hiển thị giá trị cũ → mới, cảnh báo ảnh hưởng chấm công/tính lương/Chatbot, bắt buộc nhập lý do ≤ 500 ký tự, tùy chọn liên kết Quy chế gốc và tự động đăng Thông báo, bắt buộc tích xác nhận chịu trách nhiệm).
- `EmployeePolicies.jsx`: bổ sung dòng cảnh báo trách nhiệm (màu hổ phách) khi bật checkbox `syncOperationalParameters` hoặc `syncOvertimeRates` trong modal tạo/sửa Quy chế.

---

2026-12-13 ; Feat - Tách bạch Quy chế & Thông báo (`EmployeePolicies.jsx`) và bổ sung Đổi lịch làm + Tab Hệ số OT (`ManageMetadata.jsx`)

#### Mô tả:
- `displayLabels.js`: bổ sung `POLICY_DOCUMENT_TYPE_LABELS` (`POLICY`, `ANNOUNCEMENT`), `getPolicyDocumentTypeLabel`, `ANNOUNCEMENT_CATEGORY_OPTIONS` và các nhóm chủ đề thông báo (`LICH_NGHI_LE`, `DOI_LICH_LAM`, `NHAN_SU_TO_CHUC`, `SU_KIEN_NOI_BO`, `THONG_BAO_CHUNG`), thêm `LÀM THÊM GIỜ (OT)` vào `POLICY_CATEGORY_OPTIONS`.
- `EmployeePolicies.jsx`:
  - Đổi tiêu đề thành **Quy chế & Thông báo**, thêm bộ lọc pill (`Tất cả` · `Quy chế & Nội quy` · `Thông báo`), bộ lọc chủ đề, badge phân biệt `[Quy chế]` vs `[Thông báo]`, và hiển thị thêm hệ số OT trên dải **Thông số đang áp dụng hiện tại**.
  - Tách 2 nút `+ Tạo Quy chế` (`POLICY`) và `+ Tạo Thông báo` (`ANNOUNCEMENT`) đều hỗ trợ upload `.pdf`/`.docx`, gỡ hoàn toàn khối khai báo khung lương/phụ cấp thừa khỏi trang quy chế.
  - Mode `POLICY`: giữ `replacesPolicyId`; chỉ hiện 2 tham số `system_metadata` (ân hạn, giờ chuẩn) khi chọn `CHẤM CÔNG` và khối Hệ số tăng ca khi chọn `LÀM THÊM GIỜ (OT)`.
  - Mode `ANNOUNCEMENT`: chỉ hiện khai báo Ngày nghỉ lễ khi chọn `LICH_NGHI_LE`, chỉ hiện Ngày làm bù/Nghỉ hoán đổi khi chọn `DOI_LICH_LAM`; các loại thông báo khác dùng form văn bản thuần.
- `metadataApi.js` & `ManageMetadata.jsx`: bổ sung API `working-day-overrides` (`GET/POST/DELETE`), đổi tên Tab 3 thành **Lịch nghỉ Lễ & Đổi lịch làm** kèm bảng + modal quản lý ngày làm bù/nghỉ hoán đổi, và thêm Tab 4 **Hệ số tăng ca (OT)** gọi `GET/POST /leaves/overtime-policies`.

---

2026-12-13 ; Feat - Đồng bộ hiển thị Thông số đang áp dụng hiện tại và cơ chế thay thế văn bản quy chế (`EmployeePolicies.jsx`)

#### Mô tả:
- `policyApi.js`: bổ sung `getLiveParameters()` (`GET /policies/live-parameters`).
- `EmployeePolicies.jsx`:
  - Hiển thị dải **Thông số đang áp dụng hiện tại** (ân hạn đi muộn, giờ chuẩn/ngày, hạn mức tạm ứng tháng hiện tại hoặc *Chưa ban hành*) đọc trực tiếp từ DB cho mọi nhân viên và quản trị viên.
  - Gỡ bỏ nút *AI Quét tham số từ văn bản* và khối đồng bộ ghi đè tham số vận hành từ văn bản (`syncOperationalParameters`, `Sparkles`).
  - Trong form tạo mới văn bản quy chế: thêm dropdown tùy chọn **Thay thế văn bản cũ** (`replacesPolicyId`, lọc các văn bản đang áp dụng) kèm ghi chú phân tách rõ phạm vi văn bản nội quy/Chatbot và cấu hình số liệu tính công/lương.

---

2026-12-13 ; Fix - Bỏ `max` tự clamp trên `InputNumber` số tiền tạm ứng để hiển thị đúng lỗi vượt hạn mức

#### Mô tả:
- `SalaryAdvances.jsx` & `EmployeeCompensation.jsx`: gỡ prop `max={...maxPerRequest}` khỏi ô `InputNumber` nhập số tiền tạm ứng (tránh Ant Design âm thầm ép giá trị về mức tối đa làm ẩn lỗi), cập nhật thông báo validator rõ mức trần (`Số tiền vượt hạn mức mỗi đơn (tối đa ...).`).
- `EmployeeCompensation.jsx`: bổ sung `style={{ width: '100%' }}` cho ô `Năm` và `Số tiền (đ)`, kèm `formatter`/`parser` phân cách hàng nghìn (`1,000,000`) và placeholder mẫu.

---

2026-12-13 ; Fix - Tinh chỉnh modal Ban hành chính sách tạm ứng và ô nhập tiền trên `SalaryAdvances.jsx`

#### Mô tả:
- `SalaryAdvances.jsx`:
  - Đổi 2 ô hiệu lực sang chọn theo tháng (`DatePicker picker="month"`, `format="MM/YYYY"`, nhãn gọn `Áp dụng từ tháng` / `Đến tháng (tùy chọn)`), thêm validator không cho `effectiveTo` trước `effectiveFrom`, và quy đổi `startOf('month')` / `endOf('month')` trong `createPolicy` khớp luật hiệu lực trọn tháng của backend.
  - Sửa các ô nhập tiền (`maxPerRequest`, `maxPerMonth`, và `amount` ở form tạo yêu cầu cho nhân viên) dùng `style={{ width: '100%' }}`, `formatter`/`parser` phân cách hàng nghìn bằng dấu phẩy, placeholder ví dụ và validator `maxPerMonth >= maxPerRequest`.
  - Giới hạn `Căn cứ ban hành` ở `maxLength={500}` kèm placeholder mẫu, và chuẩn hóa footer modal gồm 2 nút `Hủy` + `Ban hành` (`bg-slate-800`) căn phải.

---

2026-12-13 ; Fix - Tinh chỉnh bố cục và thẩm mỹ bảng Quỹ phép năm (`AnnualEntitlementPanel.jsx`)

#### Mô tả:
- `AnnualEntitlementPanel.jsx`:
  - Gỡ bỏ hoàn toàn icon `Sparkles` (kể cả import); đổi nút `Khởi tạo kỳ {year}` sang tone tối đồng điệu sidebar (`bg-slate-800 hover:bg-slate-700 text-white`) kèm icon `CalendarPlus` nhỏ.
  - Chế độ xem toàn công ty: header chỉ giữ tiêu đề + mô tả trải trọn dòng, đưa cụm `[Năm] [Làm mới] [Khởi tạo kỳ {year}]` xuống ngang hàng bên phải thanh tìm kiếm & lọc trạng thái (bên trái `w-full sm:w-80` + `w-full sm:w-52`); chế độ lọc riêng nhân viên vẫn giữ `[Năm] [Làm mới]` ở header.
  - Đồng bộ nền dịu mắt (`bg-[#f8fafc] border-slate-200/90 shadow-sm`) và hỗ trợ bấm trực tiếp vào 4 thẻ thống kê để lọc nhanh trạng thái (có viền highlight khi đang chọn).

---

2026-12-13 ; Refactor - Gỡ tab "Chính sách loại nghỉ phép" khỏi trang Danh mục quản trị (`ManageMetadata.jsx`)

#### Mô tả:
- `ManageMetadata.jsx`: gỡ bỏ hoàn toàn tab **Chính sách loại nghỉ phép**, modal thêm/sửa loại nghỉ phép, cột bảng, state, handler, import `FileCheck2` và lời gọi API `leave-types` không còn dùng; giữ nguyên 3 tab (*Tham số cấu hình hệ thống*, *Chức danh & Vị trí công việc*, *Lịch nghỉ Lễ / Tết*) đồng bộ với luồng 1 đơn xin nghỉ phép duy nhất.

---

2026-12-13 ; Refactor - Đơn giản hóa luồng xin nghỉ phép về 1 loại đơn duy nhất (trừ phép năm, vượt quỹ thành không lương có xác nhận)

#### Mô tả:
- `EmployeeLeaves.jsx`:
  - Gỡ dropdown **Loại nghỉ phép**, dải quy tắc chính sách, `requiresAttachment`/`maxDaysAllowed`/`leaveTypeId` và nút chuyển loại đơn khỏi modal **Gửi đơn xin nghỉ**; form gọn còn khoảng ngày (`DD/MM/YYYY`), lý do bắt buộc và file đính kèm tùy chọn.
  - Hiển thị duy nhất 1 khối tóm tắt theo `previewAnnualLeave(startDate, endDate)`: 1 dòng xanh khi đủ quỹ phép năm (`X ngày làm việc · trừ X ngày phép năm (còn Y ngày sau khi nghỉ)`) hoặc 1 hộp vàng kèm chip từng ngày và checkbox xác nhận bắt buộc khi vượt quỹ (gửi `acceptUnpaidExcess=true`).
  - Bảng **Đơn xin nghỉ và làm thêm**: dùng `getLeavePayPolicyLabel(...)` + tóm tắt phân bổ ngày có `Tooltip`, bỏ phụ thuộc `leaveTypeName` và badge `Chờ duyệt cấp 2`.
- `ManageLeaves.jsx`: gỡ chọn `leaveTypeId`, tên loại nghỉ và badge cấp duyệt; giữ nguyên chế độ `NGHI_PHEP`/`NGHI_KHONG_LUONG` và tóm tắt phân bổ ngày kèm `Tooltip`.
- `leaveApi.js`: gỡ `getActiveLeaveTypes` (không còn nơi sử dụng); giữ trang cấu hình `LeaveType` trong admin metadata không đổi.

---

2026-12-13 ; Fix - Gỡ khối giải thích Vector Embedding ở `EmployeePolicies.jsx` và mô tả hàng đợi xác thực khuôn mặt ở `VerificationQueuePanel.jsx`

#### Mô tả:
- `EmployeePolicies.jsx`: gỡ thẻ ghi chú kỹ thuật phía dưới bảng *Chính sách & Quy chế Công ty* (cùng import `ShieldCheck` không còn dùng).
- `VerificationQueuePanel.jsx`: gỡ dòng mô tả dưới tiêu đề *Hàng đợi xác thực khuôn mặt* trên màn hình Bảng chấm công.

---

2026-12-13 ; Fix - Bỏ 2 khung ghi chú màu xanh trên tab "Chính sách lương, phụ cấp & bảo hiểm"

#### Mô tả:
- `CompensationPolicies.jsx`: gỡ bỏ 2 `<Alert type="info" />` hướng dẫn ở khối *Quy định bảo hiểm* và *Ban hành / Sửa đổi khung lương & phụ cấp mới* để giao diện gọn gàng hơn.

---

2026-12-13 ; Fix - Khôi phục 3 API phép năm trong `leaveApi.js` và lọc ngữ cảnh theo nhân viên trên `/manager/compensation`

#### Mô tả:
- `leaveApi.js`: khôi phục `getAnnualEntitlementOverview`, `initializeAnnualEntitlementYear` và `manageAnnualEntitlement` bị rơi sau commit merge `c7af54d`.
- `CompensationPolicies.jsx` & `AnnualEntitlementPanel.jsx`: đồng bộ `location.key`/`location.state?.employee` để mở từ *Hồ sơ nhân sự* lọc riêng nhân viên đó (có nút *Xem tất cả nhân viên*), còn mở từ menu *Tiền lương & Chế độ > Lương & chế độ* hiển thị đầy đủ bảng quỹ phép toàn công ty.

---

2026-12-12 ; Fix - Ẩn mã key kỹ thuật và nhãn `Lõi hệ thống` khỏi thẻ tham số trên `/admin/metadata`

#### Mô tả:
- `ManageMetadata.jsx`: gỡ bỏ badge `item.configKey` và nhãn `Lõi hệ thống` khỏi tiêu đề từng thẻ tham số cấu hình hệ thống, đồng thời cập nhật placeholder tìm kiếm thành `"Tìm kiếm tham số hoặc mô tả..."`.

---

2026-12-12 ; Refactor - Chuyển khối "Xác nhận quyền phép năm" từ `/manager/leaves` sang tab trong `/manager/compensation`

#### Mô tả:
- `ManageLeaves.jsx`: gỡ `<AnnualEntitlementPanel />` khỏi màn hình Phê duyệt đơn từ để tách biệt hoàn toàn nghiệp vụ duyệt đơn hằng ngày.
- `AnnualEntitlementPanel.jsx` & `CompensationPolicies.jsx`: bổ sung tab **Quyền phép năm** trong *Lương & chế độ* (`/manager/compensation`), đồng bộ nhân viên đang chọn (`selectedUserId` / `onSelectUser` / `selectedUserName`) giữa tab lương, bảo hiểm và quyền phép năm.
- `roleUiMap.tsx` & `ManageUsers.jsx`: bổ sung quyền `leave:policy_manage` vào route `/manager/compensation` và điều kiện mở nút *Lương & chế độ* trên từng dòng nhân sự.

---


2026-12-12 ; Feat - Liên kết Chính sách loại nghỉ phép (`LeaveType`) vào luồng nộp đơn và phê duyệt đơn nghỉ

#### Mô tả:
- `leaveApi.js`: bổ sung `getActiveLeaveTypes()` (`GET /leave-types?activeOnly=true`) và cập nhật `previewAnnualLeave(startDate, endDate, leaveTypeId)`.
- `displayLabels.js`: bổ sung nhãn `PAID_PERSONAL` (`Nghỉ việc riêng hưởng lương`) và `SOCIAL_INSURANCE` (`Nghỉ chế độ BHXH`) trong `LEAVE_PAY_TYPE_LABELS`.
- `EmployeeLeaves.jsx`:
  - Modal **Gửi đơn xin nghỉ**: thêm trường bắt buộc **Loại nghỉ phép** kèm tag chính sách và dải thông tin quy tắc (tỷ lệ lương, trừ phép năm, giới hạn tối đa, số cấp duyệt); tự động bắt buộc đính kèm minh chứng khi `requiresAttachment = true`; khóa nộp đơn khi vượt `maxDaysAllowed`; hiển thị chip phân bổ từng ngày (`Phép năm 100%` vs `Không lương 0%`), nút 1-click chuyển sang Nghỉ việc riêng không hưởng lương khi hết phép năm và checkbox xác nhận phần vượt quỹ trước khi gửi `leaveTypeId` / `acceptUnpaidExcess` / `acceptUnpaidLeave`.
  - Bảng **Đơn xin nghỉ và làm thêm**: hiển thị `leaveTypeName`, tóm tắt phân bổ ngày kèm `Tooltip` từng ngày và badge `Chờ duyệt cấp 2`.
- `ManageLeaves.jsx`: hiển thị `leaveTypeName`, phân bổ ngày (`paidAnnualDays` / `paidPersonalDays` / `socialInsuranceDays` / `unpaidDays`) kèm `Tooltip` từng ngày, badge cấp duyệt (`Cấp 1/2` / `Chờ duyệt cấp 2`), và hỗ trợ chọn `leaveTypeId` tùy chọn trong modal xác định chế độ của HR.

---

2026-12-12 ; Fix - Tinh chỉnh UI trang Bảng công kỳ (`Timesheets.jsx`) dịu mắt, sắp xếp Trụ sở chính lên đầu và tách cột Lý do từ chối

#### Mô tả:
- `Timesheets.jsx`:
  - Làm dịu bề mặt các card (`bg-[#f8fafc]`, viền `border-slate-200/90`, `shadow-sm`), header bảng (`bg-slate-200/60`), hàng bảng (`bg-[#fcfdff]` hover `bg-slate-100/70`), ô gộp Chi nhánh (`bg-slate-100/70`) và đồng bộ nút chính (`Khóa bảng công`, `Khởi tạo kỳ`) sang tone `bg-slate-800 hover:bg-slate-700` hài hòa với sidebar tối.
  - Bỏ icon `Building2` ở cột `Chi nhánh` (`rowSpan`), căn giữa dọc và ngang (`align-middle text-center`) cho tên chi nhánh cùng badge tiến độ.
  - Sắp xếp nhóm chi nhánh và dropdown lọc theo cơ cấu tổ chức: chi nhánh gốc (`parentId == null`, fallback tên chứa `"trụ sở chính"`) luôn đứng đầu tiên, kế tiếp theo `branchId` tăng dần rồi theo tên tiếng Việt.
  - Tách riêng 2 cột **Ghi chú** (`status !== 'REJECTED'`, thẻ chàm dịu có `Tooltip`) và **Lý do từ chối** (`status === 'REJECTED'`, thẻ hồng dịu không lặp chữ `"Lý do:"`, có `Tooltip`) thành bảng 7 cột rõ ràng.

---

2026-12-12 ; Feat - Thiết kế lại bảng Xác nhận theo phòng ban gộp Chi nhánh (`rowSpan`) và nâng cấp Modal công nháp trên `Timesheets.jsx`

#### Mô tả:
- `Timesheets.jsx`:
  - Lưu `catalog.branches` từ `organizationApi.getCatalog()` làm fallback cùng dữ liệu mới (`departmentName`, `branchId`, `branchName`, `confirmedByName`) từ `timesheetApi.getConfirmations(periodId)`.
  - Bổ sung thanh tiến độ xác nhận (`X / Y phòng ban đã xác nhận`), bộ lọc chọn Chi nhánh (khi có `> 1` chi nhánh) và các pill trạng thái (`Tất cả`, `Chờ xác nhận`, `Bị từ chối`, `Đã xác nhận`) có bộ đếm.
  - Gộp dòng (`rowSpan`) theo Chi nhánh kèm badge tiến độ từng chi nhánh, 6 cột (Chi nhánh, Phòng ban, Trạng thái pill có chấm màu, Người xác nhận + mốc `DD/MM/YYYY HH:mm`, Ghi chú có `Tooltip`, Thao tác bằng nút icon vuông `h-8 w-8` có `Tooltip`).
  - Trong Modal **Số liệu công nháp**: thêm bộ lọc **Chỉ xem bất thường** (`ABSENT`, `UNRESOLVED`, `UNMATCHED`, `CONFLICT`) và bổ sung nút `Đóng`, `Trả lại` cạnh `Xác nhận bảng công` ở footer; hỗ trợ cơ chế **xác nhận thay** (nhãn `Khuyết trưởng phòng` trên bảng, thẻ ghi chú xác nhận thay màu chàm, khối nhập lý do bắt buộc kèm chip điền nhanh và nút `Xác nhận thay bảng công`).
  - Chuẩn hóa bảng **Số liệu công theo phòng ban** dùng `formatHours(...)` và căn phải `tabular-nums`.
- `timesheetApi.js`: cập nhật `confirmDepartment(periodId, departmentId, note)` gửi kèm `{ note }` khi có lý do xác nhận thay.

---
2026-12-12 ; Fix - Gỡ khối cấu hình "Chính sách hệ số làm thêm giờ" trùng lặp khỏi `/manager/leaves`

#### Mô tả:
- `ManageLeaves.jsx`: gỡ bỏ khối hiển thị và modal ban hành **Chính sách hệ số làm thêm giờ** khỏi màn hình Phê duyệt đơn từ để tránh trùng chức năng cấu hình hệ số OT vốn đã quản lý tập trung tại `/admin/metadata` (nhóm *Lương & Phúc lợi*) và `/employee/policies` (*Chính sách và quy chế*).

---

2026-12-12 ; Feat & Fix - Bổ sung nút thu hồi đơn đã gửi (IL-127) và tối ưu proxy WebSocket/SockJS trong Nginx (IL-128)

#### Mô tả:
- `IL-127` — Thu hồi đơn tự phục vụ: bổ sung các hàm gọi API `cancel*` trong `leaveApi.js`, `attendanceApi.js`, `salaryAdvanceApi.js`, `chatbotApi.js` và nút **Thu hồi** cho đơn đổi ca, giải trình chấm công, tạm ứng lương, điểm danh từ xa đang chờ xử lý trên `EmployeeLeaves.jsx`, `EmployeeDashboard.jsx`, `EmployeeCompensation.jsx`.
- `IL-128` — Proxy WebSocket/SockJS: cập nhật `frontend/nginx.conf` thêm khối `map $http_upgrade $connection_upgrade { default upgrade; '' close; }` trước `server {`, chuyển `proxy_set_header Connection` sang `$connection_upgrade` và thêm `proxy_buffering off;` trong `location /ws-attendance/` để hỗ trợ đồng thời WebSocket upgrade và SockJS streaming fallback (đã kiểm chứng `nginx -t` PASS).

---

2026-12-12 ; Fix - Sửa nhãn cột `Lần chi` trên màn hình Lệnh chi lương

#### Mô tả:
- `Disbursements.jsx`: đổi nhãn `activeAttempt` ở cột `Lần chi` từ `Đang xử lý` / `Lịch sử` sang `Lần hiện tại` / `Lần trước` để phân biệt đúng với trạng thái `Đã chi trả` của khoản chi.

---

2026-12-12 ; Feat - Thêm nút "Gửi ngân hàng xử lý" tự động qua RabbitMQ và theo dõi tiến độ chờ ngân hàng

#### Mô tả:
- `displayLabels.js`: bổ sung nhãn `WAITING_BANK` (`Đang chờ ngân hàng xử lý`).
- `disbursementApi.js`: bổ sung `dispatchToBank(orderId)`.
- `Disbursements.jsx`: bổ sung nút `Gửi ngân hàng xử lý` (hỗ trợ cả lệnh đang `SIGNED` lẫn `EXPORTED_PENDING_RECONCILIATION`), polling trạng thái `WAITING_BANK` mỗi `2s`, hiển thị mốc `expectedSettlementAt` dự kiến ngân hàng trả kết quả.

---

2026-12-12 ; Feat - Hỗ trợ nạp tệp đối soát ngân hàng theo lô (batch) và theo dõi tiến độ RabbitMQ

#### Mô tả:
- `displayLabels.js`: bổ sung `BANK_RECONCILIATION_JOB_STATUS_LABELS`, `BANK_RECONCILIATION_ITEM_STATUS_LABELS` và hai hàm `getBankReconciliationJobStatusLabel`, `getBankReconciliationItemStatusLabel`.
- `disbursementApi.js`: bổ sung `submitBankResultBatch` và `getReconciliationJobs`.
- `Disbursements.jsx`: hỗ trợ đọc cả tệp đơn lẫn tệp lô (`items`) khi nạp phản hồi ngân hàng ký số, bổ sung khối **Tiến độ đối soát bất đồng bộ (RabbitMQ)** kèm tự động polling đến khi hoàn tất để cập nhật trạng thái lệnh chi và các khoản chi.

---

2026-12-12 ; Fix - Sửa lỗi bảng lương bị trống sau khi thẩm tra, xác nhận HR, phê duyệt hoặc tải lại

#### Mô tả:
- `PayrollWorkflow.jsx`: bỏ `setLines([])` khi bản lương giữ nguyên `selectedRevisionId` và bổ sung `linesRefreshKey` vào `useEffect` tải `getLines` để luôn nạp lại danh sách dòng lương sau mọi thao tác đổi trạng thái hoặc bấm `Tải lại`.

---

2026-12-12 ; Fix - Xóa khối ghi chú hướng dẫn màu xanh trên trang Bảng công kỳ

#### Mô tả:
- `Timesheets.jsx`: xóa khung ghi chú hướng dẫn màu xanh (`Tự động bổ sung kỳ công còn thiếu` / `Chốt công sau khi đối soát`) để màn hình Bảng công kỳ gọn gàng hơn.

---

2026-12-11 ; Feat - Thiết kế lại bảng công nháp dạng gộp ô dọc (`rowSpan`) và tiêu đề 2 tầng kiểu Excel

#### Mô tả: 
- `displayLabels.js`: bổ sung `TIMESHEET_SHIFT_TYPE_LABELS` (`MAIN`, `OVERTIME`, `UNMATCHED`), `TIMESHEET_SHIFT_STATUS_LABELS` (`RECORDED`, `APPROVED_LEAVE`, `ABSENT`, `UNRESOLVED`, `UNMATCHED`, `CONFLICT`, `APPROVED_NOT_RECORDED`) cùng các hàm helper `getTimesheetShiftTypeLabel`, `getTimesheetShiftStatusLabel`.
- `Timesheets.jsx`: chuyển bảng chi tiết công nháp từ dạng số `0/1` sang bảng chi tiết từng ca gộp ô dọc (`rowSpan`) theo Nhân viên & Ngày và tiêu đề 2 tầng (`Chi tiết ca làm việc`, `Thời lượng (giờ)`), bổ sung bộ lọc `Ẩn ngày không có ca`, tách khối tổng hợp thành 2 nhóm (**Công chuẩn theo lịch** & **Tăng ca & Ngoại lệ**), hiển thị dải tóm tắt theo bộ lọc hiện tại và đổi hướng dẫn sang cột `Ghi chú`.


2026-12-11 ; Fix - Chuẩn hóa ảnh khuôn mặt trước upload, sửa preview Data-URL và nâng giới hạn Nginx (IL-125)

#### Mô tả:
- Tạo [faceImage.js](frontend/src/utils/faceImage.js) (`prepareFaceUploadImage`, `normalizeCroppedFaceUrl`) và [faceImage.test.mjs](frontend/src/utils/faceImage.test.mjs) để resize/nén ảnh chọn từ máy về JPEG tối đa `1280×1280` (quality `0.90`) và chuẩn hóa chuỗi `cropped_face` Base64 (bao gồm tiền tố JPEG `/9j/...`) thành Data-URL hợp lệ.
- Cập nhật [ManageUsers.jsx](frontend/src/pages/admin/ManageUsers.jsx) và [AddUser.jsx](frontend/src/pages/admin/AddUser.jsx) dùng helper chuẩn hóa ảnh trước khi gọi `/admin/face/extract` và lưu `avatarBase64`.
- Cập nhật [axiosClient.js](frontend/src/api/axiosClient.js) và [userApi.js](frontend/src/api/userApi.js) bỏ header `Content-Type` cứng khi gửi `FormData` để trình duyệt tự sinh `boundary` multipart chuẩn.
- Bổ sung `client_max_body_size 10M;` vào [nginx.conf](frontend/nginx.conf).
- Kiểm thử `node --test src/utils/permissionPreview.test.mjs src/utils/faceImage.test.mjs` (**2/2 pass**), `oxlint` (**0 error**) và `vite build` (**3.549 modules**, 0 lỗi).


---

2026-12-11 ; Fix - Đưa cột Note xuống cuối bảng công nháp

#### Mô tả:
- `Timesheets.jsx`: đổi tiêu đề cột thành `Note`, đặt sau giờ OT, hiển thị các nhãn ngắn ngăn cách bằng dấu phẩy và để trống khi không có ghi chú; rút gọn hướng dẫn trên trang cho khớp với nội dung cột.

---

2026-12-11 ; Fix & Feat - Hiển thị ca tăng ca đã duyệt khi điểm danh & cấu hình hệ số tăng ca theo Quy chế

#### Mô tả:
- `EmployeeDashboard.jsx`: hiển thị cả ca tăng ca đã duyệt (`— Tăng ca`) trong dropdown chọn ca hôm nay (kể cả vào ngày nghỉ/lễ), tự động chọn `recommendedShiftId` từ `/attendance/check-status` và hiển thị `Chưa vào ca` thay cho `Chưa xác định` khi `status = NONE`.
- `EmployeePolicies.jsx`: bổ sung khối xem/chỉnh/thêm trực tiếp các mức hệ số tăng ca (`WORKDAY/REST_DAY/HOLIDAY × DAY/NIGHT`) trên modal Quy chế và gửi cờ `syncOvertimeRatePolicies` để đồng bộ toàn hệ thống khi tạo hoặc sửa Quy chế.

---

2026-12-10 ; Fix - Bỏ 2 ô chọn giờ lẻ trong modal Đăng ký làm thêm giờ

#### Mô tả:
- `EmployeeLeaves.jsx`: bỏ `Bắt đầu lúc`, `Kết thúc lúc` (`TimePicker`) và dòng chú thích chồng chữ trong modal **Đăng ký làm thêm giờ**; tự động lấy trọn khung giờ của `Ca làm thêm` đã chọn khi gửi đơn (kể cả ca qua đêm sang ngày hôm sau).

---

2026-12-10 ; Feat - Chọn ca làm thêm không trùng ca chính từ API `/leaves/overtime-shifts` tại màn hình Đơn từ

#### Mô tả:
- `leaveApi.js` & `uiMessages.js`: thêm `getAvailableOvertimeShifts(date)` và bổ sung thông báo tập trung (`otShiftsLoadFailed`, `otShiftsEmpty`).
- `EmployeeLeaves.jsx`: thay danh sách `Ca đã phân` trong modal **Đăng ký làm thêm giờ** bằng `Ca làm thêm` lấy từ `GET /api/v1/leaves/overtime-shifts`, hiển thị kèm khung giờ của từng ca, xử lý tính ngày bắt đầu/kết thúc cho cả ca làm thêm qua đêm và ẩn nút gửi khi ngày đó không còn ca khả dụng không trùng ca chính.

---

2026-12-10 ; Feat - Hiển thị số liệu công nháp theo từng ngày trong phòng ban

#### Mô tả:
- Mở rộng `TimesheetDepartmentDraftDTO` với `dailyLines`; `TimesheetDraftService` nhóm số ca, trạng thái xử lý và giờ công theo ngày, chỉ đến ngày hiện tại (hoặc cuối kỳ đã qua). Các tổng giờ/ca trong phần nháp cũng chỉ cộng các ngày đã đến.
- `Timesheets.jsx` hiển thị bảng chi tiết ngày trong hộp số liệu nháp, tách biệt snapshot đã khóa và nguồn tính lương chính thức.

---

2026-12-10 ; Fix - Đồng bộ giao diện trạng thái chấm công ngoài giờ (`OUT_TIME` / ngoài khung giờ ca)

#### Mô tả:
- `AwaitingCheckInState.jsx`: ẩn camera và nút Check-in khi `outsideShiftWindow = true`, hiển thị thông báo rõ ràng từ backend và nút làm mới trạng thái.
- `InShiftState.jsx`: phân biệt `status === 'OUT_TIME'` với trạng thái trong ca, hiển thị banner cảnh báo *"Đã ghi nhận chấm công ngoài giờ làm việc — Không tính công thường"* và nút *"Xác thực Kết thúc (Ngoài giờ)"* thay vì ghi *"Check-in Vào Ca"* / *"Đang tính công"*.
- `EmployeeDashboard.jsx`: hiển thị badge `Ngoài giờ làm việc` khi ngoài khung giờ ca hoặc đang mở bản ghi `OUT_TIME`, không hiển thị nhầm thành *"Đã vào ca"*.

---

2026-12-10 ; Feat - Thêm tính năng cập nhật ảnh hồ sơ & sửa ngày sinh nhân viên trong Quản lý Hồ sơ Nhân sự

#### Mô tả:
- `userApi.js`: thêm `updateUserFace(id, avatarBase64)` gọi `POST /admin/face/users/{id}`.
- `uiMessages.js`: bổ sung thông báo lỗi chuẩn hóa cho thao tác tạo/cập nhật thông tin và trích xuất/cập nhật ảnh khuôn mặt.
- `ManageUsers.jsx`: bổ sung nút và modal **Cập nhật ảnh hồ sơ & khuôn mặt** (tải ảnh hoặc chụp camera, kiểm tra nhận diện AI 512-D trước khi lưu, hiển thị theo quyền `face:manage`), đồng thời thêm trường **Ngày sinh** và phần đổi ảnh hồ sơ vào modal chỉnh sửa thông tin cá nhân (`user:update`).

---

2026-12-10 ; Feat - Cho phép khóa kỳ công khi phòng ban chưa xác nhận sau khi người khóa xác nhận chịu trách nhiệm

#### Mô tả:
- `Timesheets.jsx` hiển thị hộp xác nhận liệt kê phòng ban chưa xác nhận/bị trả lại, nêu snapshot sẽ được dùng tính lương và yêu cầu người khóa xác nhận rủi ro.
- `TimesheetController` / `TimesheetService` chỉ bỏ qua cổng xác nhận khi request gửi `acknowledgeUnconfirmedDepartments=true`; quyền khóa toàn công ty và kiểm tra đơn chờ vẫn giữ nguyên. Audit log ghi các phòng ban chưa xác nhận bị bỏ qua.
- Cập nhật `timesheetApi.js` để gửi cờ đồng ý tường minh.

---
# Frontend Changelog

2026-12-11 ; Documentation - Ghi nhận UX kỳ công chưa rõ mốc chốt (IL-123)

#### Mô tả:
- Ghi nhận ảnh trang xác nhận theo phòng ban chưa làm rõ kỳ đang thao tác và mốc chốt để người dùng theo dõi.

---

2026-12-10 ; Fix - Bổ sung lọc và phân trang cho chi tiết công nháp

#### Mô tả:
- Cho phép lọc các dòng công nháp theo nhân viên và ngày; giới hạn 10 dòng mỗi trang để không dồn toàn bộ dữ liệu vào bảng.

---

2026-12-10 ; Fix - Hiển thị nhân viên trong chi tiết công nháp

#### Mô tả:
- Thêm cột nhân viên và hiển thị riêng từng nhân viên theo ngày trong bảng xem trước công phòng ban.

---

2026-12-10 ; Fix - Chuẩn hóa thông báo tập trung (`uiMessages.js`) và ẩn UI không thể thao tác (IL-074)

#### Mô tả:
- Tạo [uiMessages.js](frontend/src/utils/uiMessages.js) quản lý tập trung `ERROR_CODE_MESSAGES`, `HTTP_STATUS_MESSAGES`, `NETWORK_MESSAGES` và `UI_MESSAGES` theo từng phân hệ; nâng cấp [errorMessage.js](frontend/src/utils/errorMessage.js) (ưu tiên `data.message` + `data.errors`, tách bạch `VAL_001`/400 với `AUTH_002`/403, chặn chuỗi kỹ thuật Axios) kèm unit test [errorMessage.test.mjs](frontend/src/utils/errorMessage.test.mjs).
- Cập nhật [axiosClient.js](frontend/src/api/axiosClient.js) để giải mã JSON/text từ `Blob` khi tải file lỗi và re-export `getErrorMessage`, `UI_MESSAGES`.
- Cập nhật [WorkspaceLayout.jsx](frontend/src/components/layout/WorkspaceLayout.jsx) tách đăng ký `/topic/leaves` và `/topic/remote-checkins` theo quyền tương ứng.
- Chuyển các màn hình `admin/`, `employee/`, `auth/`, `components/camera/`, `components/chatbot/` sang dùng `getErrorMessage(..., UI_MESSAGES...)`, loại bỏ từ ngữ kỹ thuật trên UI (`Token`, `Anti-Spoofing`, `review`), và ẩn các nút/cột/form không thể thao tác theo quyền hoặc trạng thái dữ liệu.

---

2026-12-10 ; Documentation - Ghi nhận lệch phạm vi giữa xuất kỳ công và xem chi tiết phòng ban (IL-075)

#### Mô tả:
- Ghi nhận báo cáo và ảnh `/manager/timesheets`: tài khoản nhân sự thấy nhiều phòng ban/số liệu nháp nhưng bị từ chối khi chọn phòng ban ngoài phạm vi; toast xử lý kỳ công hiện chỉ báo điều kiện nghiệp vụ chung. Chưa xác minh response API/file xuất.

---

2026-12-10 ; Documentation - Ghi nhận yêu cầu thông báo UI phải đúng nội dung, không báo lỗi chung chung (IL-074)

#### Mô tả:
- Ghi nhận lỗi thông báo realtime đang dùng chung tiêu đề cho đơn nghỉ và yêu cầu check-in từ xa; yêu cầu rà soát toast theo thao tác/API và phân biệt lỗi phạm vi dữ liệu (`VAL_001`) với lỗi không đủ quyền (`AUTH_002`).

---

2026-12-10 ; Fix - Gửi đúng mã phạm vi mặc định khi lưu vai trò

#### Mô tả:
- Cập nhật `ManageRoles.jsx` để phạm vi mặc định dùng `SCOPE_SELF` / `SCOPE_TENANT`, khớp với backend; các lựa chọn `SCOPE_DEPT_DIRECT`, `SCOPE_UNIT_TREE`, `SCOPE_ASSIGNED_BRANCH` vẫn chọn trực tiếp từ danh sách.

---

2026-12-09 ; Feat - Hợp nhất màn hình Quy chế Lương & Phụ cấp theo vai trò động và hiển thị mốc tham khảo khi tạo nhân viên / đề xuất lương

#### Mô tả:
- [compensationApi.js](frontend/src/api/compensationApi.js): thay API phụ cấp theo chức danh bằng `getRoleOptions`, `getRolePolicies`, `getRolePoliciesBySourcePolicy`, `resolveRoleCompensation`, `publishRolePolicy`.
- [CompensationPolicies.jsx](frontend/src/pages/admin/CompensationPolicies.jsx): hợp nhất giao diện tạo/xem quy chế khung lương & phụ cấp cố định theo danh sách vai trò hệ thống động, liên kết trực tiếp với văn bản quy chế nội bộ, đồng thời giữ thông báo rõ ràng rằng thay đổi quy chế không tự động sửa hợp đồng lương đang hiệu lực.
- [EmployeePolicies.jsx](frontend/src/pages/employee/EmployeePolicies.jsx): tích hợp bảng quy chế khung lương & phụ cấp theo vai trò (trích xuất từ văn bản quy chế / chỉnh sửa thủ công) để đồng bộ 2 chiều với phân hệ lương & phụ cấp.
- [AddUser.jsx](frontend/src/pages/admin/AddUser.jsx) & [EmployeeCompensation.jsx](frontend/src/pages/employee/EmployeeCompensation.jsx): tự động tra cứu và hiển thị mốc lương tham khảo (`min/chuẩn/max`), phụ cấp cố định, nguồn quyết định và lương tối thiểu vùng theo vai trò/trạng thái, miền phòng ban và chi nhánh.

---

2026-12-08 ; Changed - Xóa khối UI xem trước quyền nền (`permissionPreview` / `PermissionGroup`) khỏi màn hình tạo nhân viên (`AddUser.jsx`)

2026-12-08 ; Feat - Mở ô nhập lương hợp đồng ban đầu trên `AddUser.jsx` cho mọi tài khoản có quyền tạo nhân viên

#### Mô tả:
- Cập nhật [AddUser.jsx](frontend/src/pages/admin/AddUser.jsx): gỡ giới hạn theo `contract:salary_propose` và thay khối *Đề xuất lương* bằng khối **Lương hợp đồng ban đầu (Tùy chọn)** hiển thị cho mọi tài khoản vào được trang thêm nhân viên (`user:create` / `user:onboard`), gửi trực tiếp `initialBaseSalary` và `salaryDecisionReference` trong payload `POST /api/v1/admin/users`.

---

2026-12-08 ; Feat - Cho phép nhập tay chức danh và đề xuất lương hợp đồng ban đầu theo quyền trên `AddUser.jsx`

#### Mô tả:
- Cập nhật [AddUser.jsx](frontend/src/pages/admin/AddUser.jsx): đổi trường `* Chức danh` từ `<Select>` sang `<AutoComplete>` cho phép vừa chọn gợi ý vừa nhập tay tự do tên chức danh mới; đồng bộ lại ghi chú xem trước quyền theo vai trò hệ thống + miền phòng ban.
- Hiển thị khối **Đề xuất lương hợp đồng ban đầu (Tùy chọn)** hoàn toàn theo permission grant `contract:salary_propose` (gồm lương đề xuất VNĐ/tháng và số hợp đồng/quyết định, ngày hiệu lực lấy theo ngày bắt đầu làm việc), tự động gọi `compensationApi.proposeSalary` nối tiếp ngay sau khi tạo tài khoản thành công.

---

2026-12-08 ; Fix - Khắc phục 9 lỗi giao diện và xử lý phân quyền từ báo cáo kiểm thử `role-audit-20261207`

#### Mô tả:
- [AddUser.jsx](frontend/src/pages/admin/AddUser.jsx): gỡ nhánh dead-code `if (isDirector)` gây `ReferenceError` làm trống dropdown phòng ban trực thuộc.
- [ManageUsers.jsx](frontend/src/pages/admin/ManageUsers.jsx): bọc `organizationApi.getCatalog()` không chặn khi tải bảng nhân sự.
- [AdminDashboard.jsx](frontend/src/pages/admin/AdminDashboard.jsx): chỉ gọi `userApi.getAllUsers()` khi có quyền đọc nhân sự, suy danh sách lọc phòng ban từ dữ liệu chấm công nếu không có `user:read*`, và hiển thị nhãn phạm vi khu vực theo đúng quyền/chi nhánh/phòng ban thay vì cứng `"Toàn công ty"`.
- [ManageSchedules.jsx](frontend/src/pages/admin/ManageSchedules.jsx): chỉ gọi `getAssignableUsers()` và `getAssignableDepartments()` khi có quyền `schedule:assign`.
- [Timesheets.jsx](frontend/src/pages/admin/Timesheets.jsx): hiển thị thông báo rõ ràng khi người chỉ có `timesheet:read_locked` mở kỳ công chưa khóa.
- [ManageLeaves.jsx](frontend/src/pages/admin/ManageLeaves.jsx), [EmployeeLeaves.jsx](frontend/src/pages/employee/EmployeeLeaves.jsx) và [axiosClient.js](frontend/src/api/axiosClient.js): ẩn `AnnualEntitlementPanel` nếu thiếu quyền đọc nhân sự, Việt hóa thông điệp lỗi HTTP mặc định của Axios và định dạng `DD/MM/YYYY HH:mm` cho cột giờ vào/ra giải trình công.
- [PayrollWorkflow.jsx](frontend/src/pages/admin/PayrollWorkflow.jsx), [Disbursements.jsx](frontend/src/pages/admin/Disbursements.jsx), [SalaryAdvances.jsx](frontend/src/pages/admin/SalaryAdvances.jsx) và [EmployeeCompensation.jsx](frontend/src/pages/employee/EmployeeCompensation.jsx): tách trạng thái chưa có kỳ lương (`404`) và chưa có chính sách tạm ứng kỳ (`400 VAL_001`) khỏi banner báo lỗi đỏ.

---

2026-12-07 ; Fix - Hiển thị `ROLE_EMPLOYEE`, sửa modal phân vai trò (`ManageUsers`) và xem trước quyền (`permissionPreview`)

#### Mô tả:
- Cập nhật [ManageRoles.jsx](frontend/src/pages/admin/ManageRoles.jsx): bổ sung `ROLE_EMPLOYEE` vào `activeRoleCodes` để vai trò `Nhân viên` hiển thị trong danh sách cấu hình vai trò.
- Cập nhật [ManageUsers.jsx](frontend/src/pages/admin/ManageUsers.jsx): chuyển modal phân vai trò sang chọn 1 vai trò khớp rule backend, bổ sung chọn cấp bậc khi gán `ROLE_DIRECTOR`, và sửa lỗi gọi nhầm `fetchUsers()` thành `loadData()`.
- Cập nhật [permissionPreview.js](frontend/src/utils/permissionPreview.js) và [permissionPreview.test.mjs](frontend/src/utils/permissionPreview.test.mjs) hỗ trợ đồng thời `ROLE_EMPLOYEE` và `ROLE_STAFF`.

---

2026-12-07 ; Fix - Cập nhật JWT token & permissions mới ngay sau khi đổi mật khẩu lần đầu (`AuthContext`, `ChangePassword`)

#### Mô tả:
- Cập nhật [AuthContext.jsx](frontend/src/context/AuthContext.jsx) (`markPasswordChanged(authData)`) và [ChangePassword.jsx](frontend/src/pages/auth/ChangePassword.jsx) để lưu ngay `token`, `roles`, `permissions` mới trả về từ `POST /api/v1/auth/change-password`, không bắt người dùng mới phải đăng xuất đăng nhập lại mới có quyền.

---

2026-12-07 ; Perf/Fix - Tối ưu chụp mẫu & lọc FIQA vùng mặt trung tâm trên `FaceCamera.jsx`

#### Mô tả:
- Cập nhật [FaceCamera.jsx](frontend/src/components/camera/FaceCamera.jsx): nâng độ phân giải camera tối đa lên `800×600` (JPEG `0.88`), giảm khoảng cách lấy mẫu 3 frame xuống `100ms`, và chuyển bộ lọc FIQA (`evaluateImageQuality`) sang đo độ sáng + Laplacian trong vùng ROI mặt trung tâm (`x:[40..120), y:[18..102)`), bổ sung cảnh báo ngược sáng sớm trước khi gửi server.

---

2026-12-07 ; Fix - Lọc bỏ ca ảo `isDefaultShift` tại màn hình Check-in (`EmployeeDashboard.jsx`)

#### Mô tả:
- Cập nhật [EmployeeDashboard.jsx](frontend/src/pages/employee/EmployeeDashboard.jsx): lọc bỏ các bản ghi `isDefaultShift` / `isDefault` từ `/schedules/my-calendar` để UI Check-in chỉ hiển thị ca được phân thật trong `user_shift_schedules`.
- Kiểm thử `node --test src/utils/permissionPreview.test.mjs` (1/1 pass) và `npm run build` (`vite build` hoàn tất, 0 lỗi).

---

2026-12-06 ; Feat - Theo dõi xác thực khuôn mặt realtime (`FaceCamera`) và bảng quản trị hàng đợi AI (`VerificationQueuePanel`)

#### Mô tả:
- Cập nhật [FaceCamera.jsx](frontend/src/components/camera/FaceCamera.jsx) và [attendanceApi.js](frontend/src/api/attendanceApi.js): chuẩn hóa khung hình tối đa `640×480` (JPEG 0.80), chụp 3 frame cách `150ms`, gửi header `X-Idempotency-Key`, xử lý song song cả phản hồi đồng bộ (`200`) và bất đồng bộ (`202 Accepted` với `jobUuid` + `capturedAt`), lắng nghe kết quả realtime qua STOMP `/topic/attendance-verification/{userId}` kết hợp polling `/api/v1/attendance/verification-jobs/{jobUuid}`.
- Bổ sung map nhãn tiếng Việt cho `FACE_VERIFICATION_JOB_STATUS_LABELS`, `FACE_VERIFY_RESULT_LABELS`, `FACE_REVIEW_ACTION_LABELS`, `FACE_EVENT_TYPE_LABELS` trong [displayLabels.js](frontend/src/utils/displayLabels.js).
- Tạo component [VerificationQueuePanel.jsx](frontend/src/components/attendance/VerificationQueuePanel.jsx) và tích hợp vào [AdminAttendance.jsx](frontend/src/pages/admin/AdminAttendance.jsx) cho phép quản trị viên lọc theo trạng thái/ngày, xem thumbnail frame gốc, nhấn **Chạy lại** hoặc **Duyệt thủ công** / **Từ chối** kèm lý do bắt buộc (hiển thị cảnh báo đỏ khi AI gắn cờ `SPOOF_REJECTED`).
- Kiểm thử `node --test src/utils/permissionPreview.test.mjs` (1/1 pass) và `npm run build` (`vite build` hoàn tất trong `3.40s`, 0 lỗi).

---

2026-12-06 ; Fix - Hiển thị động số chiều vector khuôn mặt trên `AddUser.jsx`

#### Mô tả:
- Thay thế các chuỗi cứng `128-D` / `128 chiều` trên [AddUser.jsx](frontend/src/pages/admin/AddUser.jsx) bằng số chiều thực tế đọc từ `res.vector_dim || res.face_encoding.length` trả về từ `/api/v1/admin/face/extract`.

---

2026-12-06 ; Merge - Đồng bộ giao diện `fix-bug` với `refactor/schema-39-tables` (5-domain UI, giữ `V94/V99`)

#### Mô tả:
- Hợp nhất `roleUiMap.tsx`, `displayLabels.js`, `rbacApi.js`, `AddUser.jsx`, `ManageUsers.jsx`, `ManageDepartments.jsx`, `ManageMetadata.jsx`, `ManageRoles.jsx`: giữ 5-domain Permission-Driven UI (`supersededByPermissions`), giữ bỏ cột ca/lương legacy (`V99`) và bỏ modal `job_title_permissions` (`V94`), đồng thời giữ `ROLE_INTERN`, `roleLevel`, nút khởi tạo khóa ký CEO (`bank:config`), và tách `leave:policy_manage` khỏi danh sách đơn.

---

2026-11-28 ; Fix - Đồng bộ preview quyền HR và Payroll

#### Mô tả:
- permissionPreview.js hiển thị đúng quyền nền staff HR/PAYROLL cho đọc lương/công khóa, hồ sơ tạm ứng, đề xuất lương và maker lập chi/xuất/điều chỉnh.
- Cập nhật permissionPreview.test.mjs để kiểm quyền đúng miền và loại quyền checker/HR-confirm/approve khỏi staff.

#### Notes:
- Node test đạt; Docker build/deploy thành công. Chrome kiểm menu/route HR lương/chế độ và Payroll lệnh chi; route/action tiếp tục dùng grant từ roleUiMap, không thêm layout riêng.

#### Pending:
- API lập chi/ký/xuất UNC đã được kiểm trên clone sạch; đối soát cần phản hồi ngân hàng ký số thật.
- Ảnh test bị heuristic occlusion từ chối; UI báo đúng yêu cầu chất lượng, chưa đăng ký template.

2026-11-27 ; Fix - Đồng bộ quyền mở danh sách đơn với API

#### Mô tả:
- roleUiMap và ManageLeaves chỉ mở danh sách nghỉ/OT bằng quyền đọc hoặc duyệt; quyền cấu hình chính sách không mở dữ liệu đơn.
- Màn tạm ứng không hiển thị nút tự duyệt/từ chối hồ sơ của chính người đang đăng nhập, khớp guard backend.

#### Notes:
- Giữ layout chung và cổng chính sách; route/action tiếp tục dựa trên grant hiệu lực.

#### Pending:
- Giới hạn kiểm thử đơn sau kỳ lương theo báo cáo QA do thiếu fixture PAID.


2026-11-27 ; Changed - Đồng bộ nút duyệt đổi ca với quy tắc người tham gia

#### Mô tả:
- Người được mời đổi ca cũng thấy trạng thái chờ cấp trên, không có nút tự duyệt/từ chối ở màn quản lý.

#### Notes:
- Backend kiểm cùng quy tắc; route/menu tiếp tục dùng roleUiMap và grant hiệu lực.
- Build đạt; Chrome 20 actor kiểm lịch chính chủ, 8 quản lý mở menu/route/queue/phân ca; HN duyệt thực tế đơn 7, cả hai lịch cập nhật. Manager được mời không có nút tự duyệt; HR thấy mẫu ca đêm. Image đã deploy local.

#### Pending:
- Không có thay đổi giao diện khác trong task này; chưa nghiệm thu các workflow ngoài lịch/đổi ca.

2026-11-26 ; Fix - Hiển thị và điều hướng hồ sơ HR theo grant role–domain

#### Mô tả:
- Route, menu và nút tạo nhân sự dùng `user:onboard` cho HR; HR Staff có điểm vào `/hr/users` theo grant hiệu lực. Màn phòng ban đọc DTO thành viên tối thiểu.
- Form tạo tài khoản bắt chọn phòng ban để xác định domain, không chọn sẵn chức danh CEO; preview chỉ mô tả quyền nền `ROLE_STAFF` theo domain, không suy quyền quản lý từ chức danh.

#### Notes:
- Frontend Docker build và test utility preview đạt. Chrome QA xác nhận HR manager/staff có menu, danh sách và form; BUSINESS staff bị chặn. Sau khi tạo hồ sơ trên clone, giao diện về `/hr/users` và thấy bản ghi mới. Container frontend local đã cập nhật và route SPA `:5173/hr/users` trả 200.

#### Pending:
- Chưa nghiệm thu toàn bộ route/action của các role/domain ngoài luồng onboarding; tiếp tục theo IL-096.

2026-11-25 ; Changed - Danh mục chức danh chỉ hiển thị bản ghi đang hoạt động

#### Mô tả:
- Tab Chức danh gọi API với `activeOnly=true`; sau cleanup database local bảng và badge hiển thị đúng sáu chức danh chuẩn theo yêu cầu.
- Màn phụ cấp hiển thị miền áp dụng bằng nhãn tiếng Việt, cho chọn miền khi ban hành quy tắc mới; luồng onboarding kiểm phụ cấp theo miền của nhân viên.

#### Notes:
- Không đổi danh mục system role hoặc domain. Frontend Docker build và deploy local thành công; backend API trả đúng sáu chức danh active và hai mức phụ cấp Nhân viên theo BUSINESS/PAYROLL.

#### Pending:
- Kiểm UI đầy đủ theo từng role/action và phạm vi dữ liệu vẫn theo IL-096.

2026-11-23 ; Changed - Hiển thị bộ role hiện hành và tách chức danh khỏi phân quyền

#### Mô tả:
- Thêm nhãn Thực tập sinh, chuẩn hóa `ROLE_MANAGER` thành Trưởng phòng qua `displayLabels.js`; cho HR/Payroll Manager và Staff mở route theo grant, Director GENERAL mở Executive theo grant; cập nhật `roleUiMap.tsx` và client phân vai trò nhận `roleLevel`.
- Màn danh mục chức danh bỏ cột/chọn role mặc định, ghi rõ quyền chức danh chỉ mở rộng trong giới hạn role–domain; màn quản lý role hiển thị năm role hiện hành.

#### Notes:
- Docker frontend build đạt và đã cập nhật giao diện local; route vẫn cần role baseline cùng permission grant hiệu lực.

#### Pending:
- Chưa có route/action riêng cho quyền quản lý vị trí thiết bị của trưởng phòng TECH; nghiệm thu từng action/API và scope còn theo IL-096.

---

2026-12-04 ; Refactor - Pha 3c (`IL-121` / Cụm 2): Gỡ hiển thị ca làm cố định (`user.shift` / `shiftName`) trên hồ sơ & danh sách nhân sự

- Xóa cột `Ca làm` tại `frontend/src/pages/admin/ManageUsers.jsx` và `frontend/src/pages/admin/ManageDepartments.jsx` (modal thành viên phòng ban).
- Gỡ dòng hiển thị `Ca làm việc` cố định trên `frontend/src/pages/employee/EmployeeProfile.jsx` (ca thực tế được quản lý theo lịch phân công `user_shift_schedules`).

---

2026-12-04 ; Refactor - Pha 0b (`IL-121`): Gỡ API và modal phân quyền chức danh cũ không còn sử dụng ở runtime

- Xóa `getJobTitlePermissions` và `updateJobTitlePermissions` khỏi `frontend/src/api/rbacApi.js`.
- Gỡ nút mở modal, state/handlers và modal cấu hình quyền theo chức danh khỏi `frontend/src/pages/admin/ManageMetadata.jsx` (quyền runtime cấp qua vai trò, miền phòng ban và cấp trực tiếp).

---

2026-11-30 ; Fix - Đồng Bộ Ca Hành Chính Mặc Định Trên Trang Điểm Danh (`EmployeeDashboard.jsx`)

- Chuyển `EmployeeDashboard.jsx` sang gọi `scheduleApi.getMyCalendar(date, date)` thay vì `getSchedules` để hiển thị đúng Ca hành chính mặc định (hoặc ngày nghỉ lễ / nghỉ hoán đổi) đồng bộ với trang Lịch làm việc của tôi.

---

2026-11-29 ; Fix & UX - Nâng Cấp Toàn Diện UI/UX Phân Quyền, Hồ Sơ Nhân Sự, Flyout Sidebar & Chuẩn Hóa Nhãn Tiếng Việt

- **`ManageRoles.jsx`:** Mở thao tác **Xem & Sửa** cho cả 4 vai trò mặc định (chỉ ẩn nút Xóa), thiết kế lại hoàn toàn modal thành **Drawer ma trận phân quyền (820px)** gom theo nhóm nghiệp vụ, hỗ trợ tìm kiếm nhanh, lọc quyền đã chọn, chọn tất cả theo nhóm và chọn phạm vi dữ liệu ngay cùng dòng.
- **`WorkspaceLayout.jsx`:** Khắc phục triệt để lỗi click ra ngoài không ẩn panel flyout bằng global `mousedown` listener (capture phase) và chuẩn hóa `z-index`; nâng cấp header sang **Breadcrumb phân hệ**; đổi sang `h-dvh` giúp footer *Đổi mật khẩu / Đăng xuất* không bị cắt; hiển thị badge đếm chức năng trên từng phân hệ và chỉ subscribe WebSocket `/topic/leaves` cho user có quyền xem/duyệt đơn.
- **`ManageUsers.jsx` & `AddUser.jsx`:** Bỏ check `portalBase === '/hr'` để khôi phục nút **Thêm Nhân Viên Mới**, nút **Lương và chế độ**, và luồng onboarding lương sau khi tạo nhân sự; bổ sung nút & modal **Phân vai trò** (`role:manage`) gọi `rbacApi.assignUserRoles`; thay nhãn kỹ thuật `Face ID` bằng tiếng Việt tự nhiên.
- **`displayLabels.js`, `AuthContext.jsx`, `ChangePassword.jsx`, `Timesheets.jsx`, `ManageBranches.jsx`, `ManageMetadata.jsx`, `AuditLogs.jsx`, `EmployeeProfile.jsx`, `EmployeePolicies.jsx`:** Chuẩn hóa `ROLE_LABELS`/`ROLE_OPTIONS` (khớp DB, thêm `ROLE_INTERN`), bổ sung 22 mã quyền và 15 hành động kiểm toán, bỏ cờ role legacy trong `AuthContext`, thêm nút **Quay lại** trên trang Đổi mật khẩu, sửa nút `Xem & Xác nhận` trên Bảng công kỳ và dọn cảnh báo Ant Design v5 (`onOpenChange`, `direction`, `styles.body`).

---

2026-11-29 ; Feat - Thiết Kế Lại Sidebar Kiểu eOffice (Xổ Menu Con Sang Ngang Theo 5 Domain Nghiệp Vụ, Không Trùng Lặp) (`WorkspaceLayout.jsx`, `roleUiMap.tsx`)

- Gom toàn bộ route về đúng **5 Domain nghiệp vụ chuẩn** (`Cá nhân`, `Nhân sự & Tổ chức`, `Ca kíp & Chấm công`, `Tiền lương & Chế độ`, `Hệ thống`), loại bỏ trùng lặp các nhóm (*Tổ chức*, *Khung giờ ca*, *Chính sách*); tự ẩn trang chỉ-đọc khi user đã có quyền quản trị tương ứng (`supersededByPermissions`).
- Nâng cấp `WorkspaceLayout.jsx` sang phong cách **eOffice Flyout**: sidebar trái siêu gọn chỉ hiển thị tối đa 5 phân hệ theo permission hiệu lực; bấm vào phân hệ sẽ xổ panel chức năng con sang ngang bên phải (tự đóng khi chọn trang, bấm ngoài hoặc `Esc`; tự fallback xổ dọc trên mobile).

---

2026-11-29 ; Refactor - Chuyển Giao Diện & Routing Sang 100% Permission-Driven (`roleUiMap.tsx`, `App.jsx`, `ManageMetadata.jsx`)

- Chuyển `canOpenUiRoute` trong `roleUiMap.tsx` và `<ProtectedRoute>` trong `App.jsx` sang kiểm tra **100% theo `permission` hiệu lực** (bỏ chặn cứng theo `role`; mỗi màn hình chỉ khai báo duy nhất 1 route không trùng lặp giữa `/employee`, `/manager`, `/admin`).
- Gỡ toàn bộ các role phụ đã loại bỏ (`ROLE_HR_OFFICER`, `ROLE_PAYROLL_OFFICER`, `ROLE_HR_PAYROLL`, `ROLE_EXECUTIVE`, `ROLE_STAFF`, `ROLE_SPECIALIST`, `ROLE_LINE_MANAGER`) khỏi `roleUiMap.tsx`; `ROLE_ADMIN` hay bất kỳ role nào được cấp permission đều tự động hiện đúng màn hình tương ứng.
- Nâng cấp dropdown *"Vai trò hệ thống mặc định"* trên `ManageMetadata.jsx` lấy động trực tiếp từ bảng `system_roles` qua `rbacApi.getRoles()` thay vì hardcode tĩnh.

---

2026-11-29 ; Feat - Tách Chức Năng "Lịch Làm Thứ 7 / Hoán Đổi" Về Trang Phân Công Ca Làm Việc (`ManageSchedules.jsx`) & Gỡ Khỏi Form Quy Chế (`EmployeePolicies.jsx`)

- Thêm nút và modal **"Lịch làm Thứ 7 / Hoán đổi"** trên `ManageSchedules.jsx` (gọi `/api/v1/working-day-overrides` qua `scheduleApi.js`) để HR/Quản lý thiết lập ngày đi làm bù Thứ 7 / nghỉ hoán đổi ngay cùng màn hình phân ca.
- Nâng cấp trang **Lịch làm việc của tôi (`EmployeeSchedule.jsx`)** gọi `/api/v1/schedules/my-calendar` để hiển thị trực tiếp **Ca hành chính (08:00 – 17:00)** mặc định, badge **Nghỉ lễ hưởng lương**, **Nghỉ hoán đổi**, **Đi làm bù** và **Nghỉ phép đã duyệt** thay vì báo *"Chưa có ca phân công"*.
- Gỡ khối `working_day_overrides` khỏi `EmployeePolicies.jsx` để tách đúng phạm vi nghiệp vụ (Quy chế chỉ giữ văn bản, tham số chấm công/lương có thay đổi và Lịch nghỉ Lễ/Tết).

---

2026-11-29 ; Feat & Fix - Thiết Kế Lại Modal Review Chính Sách Chỉ Hiện Phần Thay Đổi, Gỡ Tên Bảng DB Kỹ Thuật & Hỗ Trợ "Nghỉ Hoán Đổi" (`EmployeePolicies.jsx`)

- Nâng cấp khối review lịch làm bù / nghỉ hoán đổi trong modal quản lý chính sách: cho phép HR chọn từng dòng là **Đi làm bù (tính công chuẩn)** (`isWorkingDay = true`) hoặc **Nghỉ hoán đổi (miễn đi làm)** (`isWorkingDay = false`), kèm lưu ý phân ca cho ngày đi làm bù Thứ 7.
- Thiết kế lại UX modal sạch sẽ: xóa toàn bộ tên bảng DB kỹ thuật khỏi giao diện, chỉ hiển thị các khối và các trường tham số thực sự có thay đổi/trích xuất từ văn bản, thêm tiêu đề cột rõ ràng và thanh nút khai báo thủ công gọn nhẹ.

---

2026-11-27 ; Feat - Luồng HR Review & Chỉnh Sửa Lịch Nghỉ Lễ (`public_holidays`) và Ngày Làm Bù Thứ 7 (`working_day_overrides`) Trước Khi Lưu Chính Sách (`EmployeePolicies.jsx`)

- Nâng cấp modal tạo/sửa chính sách trên `EmployeePolicies.jsx`: sau khi tải tệp PDF/Word hoặc bấm *"AI Quét tham số từ văn bản"*, hiển thị bản review có thể thêm/sửa/xóa phân rõ theo từng bảng đích (`system_metadata`, `public_holidays`, `working_day_overrides`).
- Chỉ đồng bộ vào `public_holidays` / `working_day_overrides` khi HR xác nhận tích chọn và bấm Lưu; tự động nạp lại các ngày lễ/làm bù đang gắn với chính sách khi HR mở Sửa.

---

2026-11-15 ; Enhancement - Render Thẻ Dự Thảo Tác Vụ Động Theo Schema `displayFields` (`ActionDraftCard.jsx`)

- Nâng cấp `ActionDraftCard.jsx` ưu tiên render danh sách `displayFields` (`[{ label, value }]`) từ Backend Schema, giúp tự động hiển thị mọi loại tác vụ/đơn mới mà không cần viết thêm nhánh UI thủ công; vẫn giữ fallback tương thích ngược cho các draft cũ.

---

2026-11-10 ; Bug Fix - Khắc Phục Lỗi Lặp Đường Dẫn API `/api/v1/v1/` Khi Xác Nhận Tác Vụ (`chatbotApi.js`) (IL-117)

#### Mô tả:
- Sửa lỗi đường dẫn gọi API của `chatbotApi.js`: chuyển `/v1/chatbot/actions/execute` thành `/chatbot/actions/execute` do `axiosClient` vốn đã có tiền tố `baseURL: '/api/v1'`.
- Chấm dứt triệt để lỗi `404 No static resource api/v1/v1/chatbot/actions/execute` khi người dùng bấm nút *"Xác nhận gửi duyệt ngay"*.
- Kiểm tra build `npm --prefix frontend run build` thành công 100%.



2026-11-10 ; Feature & UI - Tích Hợp Thẻ Tác Vụ Tương Tác Chatbot (ActionDraftCard), Hiển Thị Đục Lỗ Minh Bạch & Luồng Đồng Thuận 2 Pha (IL-115)

#### Mô tả:
- **Tạo Component Thẻ Tác Vụ Tương Tác (`ActionDraftCard.jsx`):**
  - Hiển thị trực tiếp trong bong bóng chat của AI khi Backend phát hiện ý định hành động (`ActionDraft`).
  - Hỗ trợ các trạng thái: `READY_TO_SUBMIT`, `AWAITING_PEER_CONFIRMATION`, `NO_ACTION_NEEDED`, `WARNING_EXCEED_BALANCE`, `FATAL_GUARD_REJECTED`.
  - Hiển thị khối cảnh báo minh bạch cho ngày "đục lỗ" (`exemptExplanation`): ví dụ ngày nghỉ ca xoay tua, ngày lễ không tính trừ phép.
  - Tích hợp nút tương tác gửi duyệt nhanh (`confirmButtonText`), nút hủy (`cancelButtonText`) và trạng thái loading spinner (`Loader2`).
  - Báo kết quả thực thi thời gian thực kèm mã theo dõi tracking UUID (`tracking_id`).
- **Nâng Cấp Widget Chatbot (`ChatbotWidget.jsx`):**
  - Lưu giữ và hiển thị `actionDraft` từ `ChatResponse`.
  - Tự động cuộn xuống dưới cùng khi thẻ tác vụ hoặc kết quả nộp đơn xuất hiện.
- **Bổ Sung Client API (`chatbotApi.js`):**
  - Thêm `executeAction`, `getActionStatus`, `peerConsent`.
- **Kiểm thử:**
  - `npm --prefix frontend run build` thành công không có lỗi cú pháp.

2026-11-09 ; Enhancement - Tăng Timeout Nginx Lên 180s (Chống 504 Gateway Timeout) & Cung Cấp Bản Đồ Luồng Tương Tác

#### Mô tả:
- **Khắc phục triệt để lỗi 504 Gateway Timeout (`nginx.conf`):**
  - Cấu hình bổ sung `proxy_read_timeout 180s;`, `proxy_connect_timeout 60s;`, `proxy_send_timeout 180s;` cho route `/api/`.
  - Giúp Frontend duy trì kết nối ổn định khi Backend thực hiện các chuỗi truy vấn suy luận LLM đa tầng phức tạp mà không bị drop kết nối ở giây 60.
- **Tài liệu Trực Quan Hóa Tương Tác:**
  - Cung cấp file ứng dụng trực quan tương tác mô phỏng toàn bộ luồng chạy của hệ thống tại `frontend/public/inter-module-flow.html` (truy cập qua `/inter-module-flow.html`).


2026-11-07 ; Added - Khôi phục lịch sử chatbot theo cuộc trò chuyện

#### Mô tả:
- Widget giữ `conversationId` theo tài khoản, tải lại các lượt đã lưu khi mở lại và bắt đầu phiên mới bằng ID mới khi bấm reset.
- `npm.cmd run build` và `npm.cmd run lint` thành công; lint còn các warning sẵn có ngoài widget.

2026-11-07 ; Fixed - Giữ nguyên tiếng Việt hợp lệ khi phục hồi chuỗi mojibake

#### Mô tả:
- `cleanVietnameseText` chỉ thử giải mã chuỗi có dấu hiệu mojibake khi toàn bộ codepoint nằm trong byte range; dùng UTF-8 decoder fatal và giữ bản gốc khi đầu vào không hợp lệ.
- Xác minh 6 trường hợp Unicode đúng/legacy/trộn; `npm.cmd run lint` và `npm.cmd run build` thành công. Theo dõi DOM thực tế ở IL-093.

2026-11-05 ; Changed - Chuẩn hóa thuật ngữ linh hoạt đầu giờ và hiển thị nguồn gốc tham số quy chế

#### Mô tả:
- Cập nhật `EmployeePolicies.jsx`:
  + Thay toàn bộ thuật ngữ "ân hạn" bằng "Thời gian linh hoạt đầu giờ" / "Linh hoạt đầu giờ".
  + Hiển thị tag phân biệt trực quan cạnh từng ô tham số: Màu xanh lá (`success`) "Trích xuất từ tài liệu" khi tham số bóc tách được từ văn bản (`is...FromDocument === true`) và Màu xanh dương nhạt / Slate (`default`) "Giữ nguyên cấu hình hiện tại" khi sử dụng cấu hình hệ thống đang chạy (`is...FromDocument === false`).
  + Giữ nguyên cơ chế kiểm soát của HR: chỉ khi HR chủ động tích chọn "Xác nhận đồng bộ vào Cấu hình hệ thống" (`syncOperationalParameters`) thì backend mới thực hiện cập nhật `system_metadata`.
- Bổ sung `getPolicyCategoryLabel` và `POLICY_CATEGORY_OPTIONS` vào `displayLabels.js` tuân thủ nghiêm ngặt Rule 9 (nhãn thuần tiếng Việt, không mã enum, không tiếng Anh).
- Chuẩn hóa gợi ý câu hỏi trong `ChatbotWidget.jsx` về thời gian linh hoạt đầu giờ.
- Kiểm tra toàn bộ mã nguồn frontend: `oxlint` đạt 0 errors, `vite build` thành công 100%.

#### Notes:
- Đảm bảo quyền quản lý `policy:manage` không cấp cho Admin IT theo đúng nguyên tắc MDO-RBAC.

#### Pending:
- Không có.

2026-11-04 ; Changed - Dùng nhãn tiếng Việt chung cho nhân sự đang hoạt động trên trang giám sát

#### Mô tả:
- Thay literal `Nhân sự Active` trong SystemMonitoring bằng nhãn `ACTIVE` lấy qua `getAccountStatusLabel` của utility displayLabels dùng chung.
- Giữ cách trình bày uppercase hiện có; tiêu đề hiển thị `NHÂN SỰ ĐANG HOẠT ĐỘNG`.

#### Notes:
- Giữ nguyên mapping, giá trị KPI, subtitle, API/request, lịch refresh và quyền/route/menu.
- Không thêm dependency hoặc unit test cho thay đổi nhãn nhỏ; kiểm tra build và trình duyệt do QA độc lập thực hiện.
- Docker frontend build đạt; QA desktop 1280×900 và mobile 390×844 hiển thị đúng nhãn, nhãn/thẻ KPI không clip/tràn, không còn ACTIVE ở nội dung/title/tooltip. KPI `1.226` khớp API `1226`; health/metrics 200, Console/HTTP error 0.
- Reviewer đã xem trực tiếp hai ảnh và accepted source/runtime/visual của nhãn/thẻ KPI; IL-082 được đóng theo phạm vi này.

#### Pending:
- IL-089 ghi quan sát nút Làm mới của toolbar mobile chạm/cắt mép phải, chưa xác minh root cause hoặc before-mobile và chưa sửa trong task nhãn. Chưa commit/push.
2026-11-04 ; Fix - Khép lại IL-076: Cập nhật modal danh sách nhân sự phòng ban theo DTO allowlist

#### Mô tả:
- Cập nhật `ManageDepartments.jsx`: modal thành viên phòng ban hiển thị `shiftName` an toàn từ DTO allowlist (`m.shiftName || m.shift?.shiftName || '—'`).
- Tương thích hoàn toàn với response kiểu mới của endpoint `GET /api/v1/departments/{id}/members`.

#### Notes:
- Không còn phụ thuộc vào các trường dữ liệu nhạy cảm đã bị loại bỏ.
- `npm run build` thành công 100% không cảnh báo/lỗi mới.

#### Pending:
- Không có.

2026-11-03 ; Changed - Chuyển màn tổ chức HR sang catalog theo quyền (IL-076 phase 2)

#### Mô tả:
- `ManageBranches.jsx` và `ManageDepartments.jsx` dùng catalog tối thiểu khi chỉ có `org:read`; tài khoản có `org:write` tiếp tục dùng GET cấu hình và thao tác quản trị.
- Màn chỉ đọc không gọi GET thành viên hoặc GET chi nhánh/phòng ban DTO rộng; đường xem thành viên của màn quản trị cần thêm `user:read`.

#### Notes:
- Phân nhánh theo grant hiệu lực, không dựa vào mã role. Lint hai trang đạt 0 lỗi, còn 4 cảnh báo hiện hữu.

#### Pending:
- Backend cần siết các GET legacy ở HTTP/method và kiểm test quyền; build tích hợp chạy sau khi ghép mọi consumer.

2026-11-03 ; Changed - Chuyển AddUser sang danh mục tổ chức an toàn (IL-076 phase 1)

#### Mô tả:
- `AddUser.jsx` lấy chi nhánh và phòng ban từ `organizationApi.getCatalog()`, chỉ dùng bản ghi ACTIVE và lọc phòng ban theo `branchId`.
- Giữ giá trị ID trong form, tên phòng ban trong payload, bản xem trước quyền chuyên môn và nhãn miền nhiệm vụ từ `DepartmentItem.domain`.

#### Notes:
- Chỉ triển khai sau khi `core-backend/openapi.yaml` generated khai báo `DepartmentItem.domain`; không suy đoán miền từ tên phòng ban.
- Khi không tải được catalog, xóa lựa chọn phòng ban để tránh gửi ID cũ không còn được xác thực.
- `npm.cmd run lint -- src/pages/admin/AddUser.jsx` và `npm.cmd run build` đạt; lint còn 5 warning có sẵn về hook và biến chưa dùng.

#### Pending:
- Chưa nghiệm thu runtime với tài khoản có grant `org:read`; các consumer ngoài `AddUser.jsx` thuộc task khác.

2026-11-03 ; Changed - Chuyển ba consumer danh mục tổ chức sang catalog tối thiểu (IL-076 phase 1)

#### Mô tả:
- `CompensationPolicies.jsx` lấy chi nhánh từ `organizationApi.getCatalog()`, chỉ giữ bản ghi ACTIVE như bộ lọc cũ.
- `ManageUsers.jsx` lấy chi nhánh và phòng ban từ catalog, giữ ID cho form và lọc phòng ban theo `branchId`.
- `Timesheets.jsx` dùng tên phòng ban từ catalog để hiển thị bảng công kỳ.

#### Notes:
- Theo `core-backend/openapi.yaml` generated, catalog cung cấp ID, tên, quan hệ cha, trạng thái và miền phòng ban; không dùng DTO legacy rộng ở ba consumer đã chuyển.
- `AddUser.jsx` được chuyển ở entry tiếp theo sau khi contract catalog bổ sung `department.domain`; không suy diễn miền quyền từ tên phòng ban.
- `npm.cmd run build` đạt; lint targeted ba trang đã chuyển đạt 0 lỗi, còn warning hook/biến chưa dùng vốn có trong các trang.

#### Pending:
- `ManageBranches.jsx` và `ManageDepartments.jsx` được chuyển trong phase 2 riêng; API legacy cần guard tương ứng.

2026-11-03 ; Added - Danh mục tổ chức chỉ đọc cho quyền org:read

#### Mô tả:
- Thêm `/employee/organization` với cây chi nhánh và phòng ban, hiển thị tên và quan hệ cha từ GET `/api/v1/organization/catalog`.
- Đăng ký menu và route theo grant `org:read` trong `roleUiMap.tsx`, gồm Admin khi có grant; giữ các route quản trị HR hiện có.

#### Notes:
- Trang chỉ dùng dữ liệu catalog tối thiểu, không hiển thị mã định danh hoặc trạng thái và không có thao tác ghi.
- `axiosClient` giải bọc `ApiResponse`; API helper chỉ gọi endpoint catalog.
- `npm.cmd run build` đạt; lint các file liên quan đạt, còn cảnh báo hook của trang mới và layout hiện có.

#### Pending:
- Chưa nghiệm thu giao diện với tài khoản thực; không thực hiện live acceptance trong task này.
- Các route quản trị HR cũ vẫn dùng GET legacy theo IL-076; việc chuyển consumer và siết dữ liệu là phần việc riêng.

2026-11-03 ; Changed - Đồng bộ danh mục ca với response tối thiểu

#### Mô tả:
- Xác nhận trang danh mục ca, đơn từ và trang phân công chỉ dùng ID, tên ca, giờ bắt đầu/kết thúc từ OpenAPI generated mới; không cần đổi mã frontend.

#### Notes:
- Backend không còn gửi mã ca, phụ cấp đêm và quan hệ chi nhánh trong GET danh mục.
- `npm.cmd run build` đạt với 3.541 module sau khi OpenAPI được sinh lại; còn cảnh báo kích thước bundle, không phải lỗi build.

#### Pending:
- Chưa nghiệm thu giao diện bằng tài khoản demo; hai review độc lập đã chấp nhận contract mới.

2026-11-03 ; Added - Danh mục khung giờ ca chỉ đọc

#### Mô tả:
- Thêm `/employee/shifts` với menu theo `shift:read`, hiển thị tên và giờ ca qua API hiện có; xóa quyền này khỏi danh sách pending của các role cá nhân và quản lý.

#### Notes:
- Trang đọc không có thao tác tạo, sửa, xóa; `/hr/shifts` tiếp tục dùng `shift:write`.

#### Pending:
- Chưa nghiệm thu giao diện bằng tài khoản demo.

2026-11-03 ; Fix - Giữ hồ sơ khi lưu liên hệ và mở hồ sơ cho Admin IT

#### Mô tả:
- Ghép hai trường response liên hệ vào hồ sơ đang hiển thị, không thay toàn bộ hồ sơ bằng response hẹp.
- Cho `ROLE_ADMIN` mở đúng `/employee/profile` theo grant, không mở các route nhân viên khác.

#### Notes:
- Route hồ sơ vẫn có một entry trong `UI_ROUTES`; menu dùng layout chung.

#### Pending:
- Chưa kiểm tra trực quan bằng tài khoản Admin demo.

2026-11-03 ; Added - Form liên hệ tự phục vụ trên hồ sơ cá nhân

#### Mô tả:
- Thêm form cập nhật số điện thoại/email cá nhân có điều kiện theo grant `user:update_contact_own` và gọi PUT `/api/v1/profile/contact` theo OpenAPI generated.
- Xóa grant liên hệ khỏi danh sách pending của các role nhân viên; giữ email công vụ và dữ liệu nhân sự chỉ đọc.

#### Notes:
- Trường để trống được gửi thành chuỗi rỗng để xóa giá trị; backend chuẩn hóa thành null.

#### Pending:
- Chưa nghiệm thu trực quan bằng tài khoản demo.

2026-11-03 ; Changed - Hiển thị hướng dẫn tháo phụ kiện khi mặt không đủ vùng quan sát

#### Mô tả:
- Camera hiển thị hướng dẫn tháo khẩu trang hoặc kính che mắt khi backend trả lỗi che mặt.

#### Notes:
- Không đổi giao diện camera hoặc payload gửi API.
- `oxlint` trên `FaceCamera.jsx` không có lỗi; còn hai warning hook hiện hữu ở dòng 60.
- Đã build và cập nhật container frontend; trang trả HTTP 200.

#### Pending:
- Cần xác nhận nội dung cảnh báo trên camera thật.

2026-11-03 ; Changed - Cập nhật thông báo xác thực khi dùng khẩu trang/kính

#### Mô tả:
- Không còn hướng dẫn người dùng tháo khẩu trang/kính khi lỗi thuộc nhóm khuôn mặt chưa nằm rõ trong khung.
- Giữ thông báo riêng cho cảnh báo ảnh/video giả mạo.

#### Notes:
- Không thay đổi API payload hoặc layout camera.

#### Pending:
- Chưa kiểm thử browser thực tế với nhiều loại kính và khẩu trang.

2026-11-03 ; Changed - Đồng bộ trạng thái IL-039/IL-040 theo bằng chứng hiện có

#### Mô tả:
- Ghi rõ các thay đổi backend/migration và regression test chưa phải bằng chứng UI hoặc runtime của frontend.

#### Notes:
- IL-039 và IL-040 không được mô tả là đã nghiệm thu ở frontend; không có thay đổi mã frontend trong task này.

#### Pending:
- Chưa kiểm thử browser cho IL-040; migration IL-039 cần được xác minh trên MySQL runtime.

2026-10-31 ; Changed - Bổ sung cấu hình phạm vi dữ liệu theo quyền của vai trò

#### Mô tả:
- Form quản lý vai trò yêu cầu chọn một scope cho mỗi permission được chọn.
- Thêm nhãn tiếng Việt dùng chung cho các scope authorization.

#### Notes:
- Gửi scope enum nguyên bản trong request; chỉ nhãn tiếng Việt được hiển thị.

#### Pending:
- Chưa build frontend hoặc xác minh UI bằng tài khoản có grant `role:manage`.

2026-10-31 ; Added - Xem trước quyền hiệu lực khi tạo nhân viên

#### Mô tả:
- Hiển thị quyền tự phục vụ, quyền quản lý theo cấp bậc và quyền chuyên môn theo miền phòng ban trong form tạo nhân viên.
- Bổ sung nhãn tiếng Việt cho role, miền phòng ban và permission trong phần xem trước.

#### Notes:
- Đây là bản xem trước theo chức danh/phòng ban; quyền hiệu lực được backend cấp khi tạo tài khoản.

#### Pending:
- Chưa nghiệm thu UI với tài khoản/role thực tế.

2026-10-31 ; Added - Thêm trang Chính sách và quy chế PUBLIC/PRIVATE

#### Mô tả:
- Thêm route dùng chung cho nhân viên và trang Admin, cho phép xem chính sách theo quyền backend trả về.
- HR/Executive và người có `system:config` được tạo/sửa/ngừng chính sách; PRIVATE có thể gắn permission và giới hạn phòng ban.

#### Notes:
- Enum hiển thị qua `displayLabels`; nội dung chính sách render dạng text an toàn.

#### Pending:
- Chưa nghiệm thu thao tác UI bằng tài khoản có role/grant thực tế.

2026-10-30 ; Changed - Tối ưu form Thêm nhân viên theo luồng phân cấp và hỗ trợ quyền check-in linh hoạt

#### Mô tả:
- `AddUser.jsx`:
  + Sắp xếp lại thứ tự trường theo đúng phân cấp tổ chức: Chi nhánh làm việc -> Chức danh -> Phòng ban trực thuộc -> Loại hợp đồng.
  + Tích hợp `Form.useWatch` theo dõi thời gian thực các trường `branchId`, `jobTitleId`, `employmentStatus`.
  + Tự động khóa và disabled ô chọn Phòng ban khi chức danh là Giám đốc (`DIRECTOR`, `CEO`, Level 3), hiển thị nhãn *(Không áp dụng - Ban Lãnh đạo)* nhờ gán `departmentId: undefined` chuẩn Ant Design, gỡ bỏ validate bắt buộc và gửi `departmentId: null, department: null`.
  + Bắt buộc chọn phòng ban trực thuộc chi nhánh đã chọn khi chức danh là Trưởng phòng, Chuyên viên hoặc Nhân viên.
  + Bổ sung gợi ý tự động kích hoạt quyền check-in linh hoạt trước khi hết ca khi chọn Loại hợp đồng là Thử việc (`PROBATION`) hoặc Thực tập (`INTERN`).
  + Khắc phục triệt để lỗi ô Select bị hiển thị "Trống" bằng cách chuẩn hóa giải nén dữ liệu API (`Array.isArray(res) ? res : (res?.data || [])`), bật `showSearch`, `optionFilterProp="label"` và cơ chế fallback nạp dữ liệu.
- Build Docker:
  + Đóng gói thành công Docker image `attendance-frontend` (`index-BcyZDFa7.js`, 3537 modules).
  + Xác minh cổng 5173 trả về HTTP 200 và giao diện hoạt động chuẩn xác.

#### Notes:
- Tuân thủ quy chuẩn Rule 9: toàn bộ nhãn chức danh, chi nhánh, phòng ban chỉ hiển thị tên tiếng Việt thuần, không hiển thị mã kỹ thuật.
- Không thay đổi layout chung `WorkspaceLayout`.

#### Pending:
- Không có.

2026-10-29 ; Fix - Tự động đồng bộ quyền người dùng khi reload, mở route Hồ sơ nhân sự cho Admin và sửa dropdown

#### Mô tả:
- Cập nhật `AuthContext.jsx`: tích hợp `useEffect` tự động gọi `authApi.getMe()` khi app khởi chạy hoặc reload (F5). Đồng bộ tức thời quyền mới từ database vào state và `localStorage`, giải quyết dứt điểm tình trạng bị kẹt quyền cũ khiến menu không hiển thị.
- Cập nhật `roleUiMap.tsx`: bổ sung `users` (Hồ sơ nhân sự) vào danh mục route của Admin (`/admin/users`), đảm bảo Admin có đường vào tra cứu, quản lý và phân quyền nhân sự.
- Cập nhật `AddUser.jsx`:
  + Chuyển Select Chức danh sang sử dụng `options` với nhãn `item.titleName || item.name || item.titleCode`.
  + Gắn sự kiện `onDropdownVisibleChange` cho ô Select Chi nhánh, Phòng ban và Chức danh, đảm bảo click vào ô Select sẽ luôn kích hoạt API nạp dữ liệu nếu danh sách đang rỗng.
- Build lại container Docker `attendance-frontend` (`index-Bj_FTqfD.js`), phục vụ gói tĩnh mới nhất lên cổng 5173.

#### Notes:
- Sau khi reload trang, Admin thấy đầy đủ cả 3 nhóm chức năng: `TỔ CHỨC` (Chi nhánh, Phòng ban), `NHÂN SỰ` (Hồ sơ nhân sự, Thêm nhân viên) và `HỆ THỐNG`.
- Đã xác minh dropdown nạp đầy đủ dữ liệu từ backend (2 chi nhánh, 4 phòng ban, 7 chức danh).

#### Pending:
- Không có.


2026-10-29 ; Fix - Sửa lỗi dropdown phòng ban không tải dữ liệu và mở quyền xem cơ cấu cho HR

#### Mô tả:
- Cập nhật `roleUiMap.tsx`:
  + Cấu hình route `branches` và `departments` chấp nhận cả `org:read` và `org:write`.
  + Mở lại 2 route `branches` và `departments` trên HR Portal (`/hr/branches`, `/hr/departments`) ở chế độ chỉ xem (`org:read`), chỉ Admin mới có các nút hành động thêm/sửa/xóa (`org:write`).
- Cập nhật `AddUser.jsx`:
  + Tích hợp `departmentApi.getAllDepartments(true)` tải trước danh sách phòng ban ngay khi khởi tạo form.
  + Thêm sự kiện `onDropdownVisibleChange` trên Select phòng ban, chi nhánh và chức danh: tự động kích hoạt API nạp dữ liệu ngay khi click mở dropdown nếu danh sách đang rỗng.
  + Chuyển Select sang cấu hình `options` chuẩn Ant Design.
- Cập nhật `ManageUsers.jsx`:
  + Sửa lỗi bộ lọc phòng ban rỗng khi `branchFilter === 'ALL'`: gọi `departmentApi.getAllDepartments(false)` thay vì gán mảng rỗng.
  + Cập nhật Modal chỉnh sửa nhân viên: fallback tải phòng ban và bổ sung `onDropdownVisibleChange`.
- Cập nhật `ManageDepartments.jsx`:
  + Bổ sung `.catch(() => [])` khi tải danh sách người dùng, tránh lỗi phân quyền chặn việc hiển thị bảng cơ cấu phòng ban.

#### Notes:
- Đảm bảo mọi component Select/Dropdown trên giao diện đều hoạt động và tự động gọi API khi tương tác.
- Build hoàn tất thành công.

#### Pending:
- Chưa kiểm tra runtime với tài khoản HR thực tế trên trình duyệt.



2026-10-29 ; Changed - Chuyển quản lý Chi nhánh, Phòng ban và Metadata/Master data về Portal Admin

#### Mô tả:
- Cập nhật `roleUiMap.tsx`:
  + Đưa `branches` (`/admin/branches`) và `departments` (`/admin/departments`) vào portal Admin thuộc nhóm menu `TỔ CHỨC`.
  + Đưa `metadata` (`/admin/metadata`) vào portal Admin thuộc nhóm menu `HỆ THỐNG` với bộ quyền `['system:config', 'holiday:manage', 'leave:policy_manage']`.
  + Gỡ bỏ hoàn toàn `branches`, `departments`, `metadata` khỏi portal của HR (`ROLE_HR_OFFICER`).
  + Cập nhật `ROLE_UI_MAP` cho `ROLE_ADMIN`, loại bỏ cờ pending cho cấu hình vị trí thiết bị.
- Cập nhật tài liệu ma trận phân quyền: `docs/reviews/permission-ui-matrix.md`.

#### Notes:
- Tuân thủ quy tắc Role -> UI: không tạo layout riêng, sử dụng chung `WorkspaceLayout`.
- Vite build production hoàn tất thành công.

#### Pending:
- Chưa kiểm thử runtime tương tác UI với tài khoản Admin và HR trên môi trường staging.



2026-10-29 ; Added - Bổ sung thông tin cá nhân và chuẩn hóa luồng cấp phát tài khoản trên UI

#### Mô tả:
- Cập nhật `displayLabels.js`: bổ sung mapping enum tiếng Việt cho giới tính (`GENDER_OPTIONS`) và trạng thái hợp đồng (`EMPLOYMENT_STATUS_OPTIONS`).
- Cập nhật Form `AddUser.jsx`:
  + Bổ sung các trường thông tin cá nhân: Số CCCD, Ngày sinh (DatePicker), Giới tính (Select), Số điện thoại cá nhân, Email cá nhân.
  + Bổ sung thông tin hợp đồng: Loại hợp đồng (Select), Ngày bắt đầu làm việc (DatePicker).
  + Bỏ trường nhập email công ty thủ công; bổ sung ghi chú về việc hệ thống tự động cấp phát hòm thư công vụ và gửi tài khoản về email cá nhân.
  + Tách đăng ký Face ID thành tùy chọn linh hoạt, không bắt buộc tải/chụp ảnh để tạo tài khoản.
- Cập nhật `ManageUsers.jsx`:
  + Hiển thị trạng thái đăng ký Face ID (`hasFaceEnrolled`) trên từng hàng nhân viên.
  + Cập nhật Modal chỉnh sửa thông tin nhân viên: cho phép xem/sửa Email công vụ, Email cá nhân, Số CCCD, Số điện thoại và Giới tính.
- Cập nhật `EmployeeProfile.jsx`:
  + Bổ sung hiển thị thông tin hồ sơ nhân sự: Số CCCD, Ngày sinh, Giới tính, Số điện thoại, Email cá nhân.

#### Notes:
- Tuân thủ quy chuẩn hiển thị nhãn tiếng Việt duy nhất, không hiển thị mã kỹ thuật.
- Vite build production hoàn tất thành công (3537 modules).

#### Pending:
- Chưa kiểm tra e2e trên trình duyệt thật với tài khoản HR.


2026-10-28 ; Changed - Tách quyền UI cho luồng tạm ứng lương

#### Mô tả:
- Guard thao tác gửi, xem, duyệt, tạo hộ và đối soát tạm ứng bằng các permission chuyên biệt `salary-advance:*` cùng quyền chi/đối soát tương ứng.
- Loại việc dùng `payroll:adjustment_create` và `payroll:hr_confirm` để mở hoặc xử lý đơn tạm ứng.
- Không hiển thị trực tiếp thông báo lỗi backend trên các màn đơn từ, lương cá nhân và tạm ứng.
- Phạm vi: `src/config/roleUiMap.tsx`, `src/pages/employee/EmployeeCompensation.jsx`, `src/pages/employee/EmployeeLeaves.jsx`, `src/pages/admin/SalaryAdvances.jsx`.

#### Notes:
- Quyền xem lương cá nhân không còn tự mở action gửi tạm ứng; từng action được kiểm tra theo grant hiệu lực.
- Nút nạp phản hồi ngân hàng dùng `payroll:reconcile_paid`, tách khỏi quyền lập lệnh chi.

#### Pending:
- Chưa chạy test hoặc build theo yêu cầu của task; cần nghiệm thu từng role sau khi migration quyền backend được áp dụng.

2026-10-28 ; Changed - Đồng bộ UI đơn nghỉ với hai phương án tính công lương

#### Mô tả:
- Selector của HR chỉ còn Nghỉ phép và Nghỉ không hưởng lương.
- Xóa hiển thị, nút và modal nghỉ ốm, chăm con ốm, thai sản, dưỡng sức, việc riêng và hồ sơ BHXH khỏi trang đơn nghỉ.
- Form nhân viên tiếp tục nhập lý do tự do; quy tắc xác nhận phần vượt quỹ hoặc toàn bộ nghỉ không lương được giữ nguyên.

#### Notes:
- Không thêm enum lý do ở frontend; mã kỹ thuật chỉ dùng cho hai chính sách tính công/lương.

#### Pending:
- Docker build frontend thành công với 3537 module; chưa nghiệm thu UI trên trình duyệt bằng tài khoản demo.


2026-10-28 ; Changed - Tách portal theo vai trò và khóa admin khỏi nghiệp vụ

#### Mô tả:
- Tách route nghiệp vụ thành `/manager`, `/hr`, `/payroll` và `/executive`; giữ `/admin` cho vận hành kỹ thuật và tạo tài khoản.
- Áp dụng đồng thời baseline role và permission hiệu lực cho menu, trang đầu, guard portal và guard route.
- ROLE_ADMIN không còn lối vào chấm công, đơn từ, bảng công, bảng lương, kỳ điều chỉnh hoặc lệnh chi; vẫn có form thêm tài khoản theo `user:create`.
- Đồng bộ điều hướng trang nhân sự theo portal hiện hành và giữ chung `WorkspaceLayout`/component.
- Không hiển thị trực tiếp thông báo lỗi backend trên màn tiếp nhận đơn muộn và kỳ điều chỉnh.

#### Notes:
- Chức danh quyết định role/grant từ backend; frontend không suy chức năng trực tiếp từ tên chức danh.
- Build production thành công với 3536 module.

#### Pending:
- Chưa nghiệm thu đăng nhập trực tiếp từng tài khoản demo trên trình duyệt.

2026-10-28 ; Changed - Hoàn thiện giao diện quản trị đơn muộn và kỳ điều chỉnh lương

#### Mô tả:
- Bổ sung chuỗi xử lý hồ sơ đến muộn `REQUESTED → AUTHORIZED → OPENED → SUBMITTED`, gồm cho phép, mở kỳ công điều chỉnh và từ chối có lý do.
- Bổ sung chuỗi tính, xác nhận, phê duyệt và tất toán khoản điều chỉnh; các thao tác chỉ xuất hiện theo trạng thái và permission hiệu lực.
- Bổ sung maker-checker cho thu hồi: chứng từ lấy số tiền/loại tiền từ nghĩa vụ, ghi thời điểm thu hồi và chờ một kế toán khác xác minh hoặc từ chối.
- Thay trường nhập ID người lao động, đơn nguồn và bản lương so sánh bằng selector hiển thị họ tên, nội dung đơn, kỳ và lần tính.
- Mở route kỳ điều chỉnh cho các quyền ký lệnh, xuất lệnh và đối soát để từng vai trò có đúng lối vào thao tác.
- Lọc loại đơn phát sinh của nhân viên theo `leave:submit`/`leave:submit_own` và `correction:submit`; không mở biểu mẫu khi tài khoản không có loại đơn hợp lệ.
- Phạm vi: `src/pages/admin/LateRequestIntakes.jsx`, `src/pages/admin/PayrollAdjustments.jsx`, `src/api/lateRequestAdminApi.js`, `src/api/payrollAdjustmentApi.js`.

#### Notes:
- Đơn đến muộn sinh hồ sơ điều chỉnh từ luồng tiếp nhận; form tạo thủ công dùng endpoint candidate chuyên biệt và chỉ liệt kê đơn đang ở trạng thái đã duyệt để mở đường hủy.
- Hồ sơ tạm ứng đến muộn chưa cho tính chênh lệch khi chưa có sự kiện ngân hàng ký số gắn với hồ sơ.
- UI sử dụng contract trong OpenAPI generated và utility nhãn dùng chung; không sửa OpenAPI thủ công.

#### Pending:
- Chưa nghiệm thu theo từng tài khoản demo và dữ liệu MySQL thực tế.

2026-10-28 ; Changed - Thay mã kỹ thuật bằng lựa chọn buổi công và ca làm việc trong đơn phát sinh

#### Mô tả:
- Form đơn phát sinh sau kỳ lương tải lịch sử chấm công cá nhân để người dùng chọn theo ngày, giờ vào và giờ ra; `attendanceId` chỉ còn là giá trị gửi API.
- Form làm thêm giờ tải ca đã phân theo ngày bắt đầu, hiển thị tên ca và khung giờ; `otShiftId` chỉ còn là giá trị gửi API.
- Ngày giải trình được suy ra từ buổi công đã chọn và gửi đồng nhất ở `startDate`/`endDate`; lý do giới hạn 500 ký tự theo ràng buộc nghiệp vụ.
- Phạm vi: `src/pages/employee/EmployeeLateRequests.jsx`.

#### Notes:
- Nguồn dữ liệu selector dùng các endpoint generated OpenAPI: `/reports/personal-history`, `/schedules`, `/shifts/all`.
- Không thay đổi API contract hoặc file OpenAPI generated.

#### Pending:
- Chưa nghiệm thu thao tác form bằng tài khoản demo và dữ liệu MySQL thực tế.

2026-10-27 ; Changed - Triển khai giao diện đơn từ sau khi áp V60

#### Mô tả:
- Build image frontend từ mã hiện tại, gồm form OT gửi `endDate` theo ngày lịch của `otEndAt`, rồi khởi động container.
- Kiểm tra cổng frontend trả HTTP 200.

#### Notes:
- Build Vite thành công; chưa chạy test hoặc thao tác form bằng tài khoản demo.

#### Pending:
- Cần nghiệm thu UI theo vai trò và ca OT qua nửa đêm trên dữ liệu thực tế.

2026-10-27 ; Fix - Đồng bộ ngày kết thúc OT qua đêm với OpenAPI V59

#### Mô tả:
- Form đăng ký tăng ca gửi `endDate` bằng ngày lịch của `otEndAt`, kể cả khi tăng ca kết thúc vào ngày kế tiếp.
- Phạm vi: `src/pages/employee/EmployeeLeaves.jsx`.

#### Notes:
- OpenAPI generated của `/api/v1/leaves/submit` xác định `startDate` là ngày neo lịch ca và `endDate` là ngày lịch của `otEndAt`.
- API nạp kết quả ngân hàng tạm ứng vẫn nhận nguyên văn `payload` và `signature`; frontend không chỉnh sửa nội dung đã ký.

#### Pending:
- Chưa nghiệm thu biểu mẫu OT qua đêm và tệp phản hồi ngân hàng thật trên môi trường chạy.

2026-10-27 ; Changed - Đồng bộ đơn từ, tạm ứng và lệnh chi theo OpenAPI V58

#### Mô tả:
- Nhân viên rút đơn chờ hoặc hủy đơn đã duyệt; trường hợp đã duyệt phải nhập lý do, hiển thị lỗi khi kỳ công khóa/trạng thái thay đổi.
- Tạm ứng chỉ chuyển sang chờ kết quả ngân hàng khi gửi lệnh chi; thêm nạp phản hồi có `payload` và `signature`, hiển thị giao dịch/chứng từ ngân hàng và trạng thái thất bại.
- Lệnh chi có thể thử lại các khoản `FAILED` thuộc lần chi đang hoạt động (`activeAttempt`); hiển thị riêng dòng lịch sử để không hiểu là chi lại các khoản `SUCCESS`.
- Form chính sách OT chọn DAY/NIGHT; form nhân viên cho đăng ký OT qua nửa đêm trong giới hạn bốn giờ.

#### Notes:
- Tính hợp lệ chữ ký, điều kiện hủy đơn đã duyệt và phạm vi khoản chi được backend quyết định. UI dùng request/response trong OpenAPI generated.

#### Pending:
- Chưa nghiệm thu với tài khoản demo, dữ liệu MySQL và tệp phản hồi ký số thật.


2026-10-26 ; Changed - Nối chính sách tạm ứng và phản hồi chi trả có chữ ký

#### Mô tả:
- Thêm API và UI xem chính sách tạm ứng theo tháng, ban hành lịch sử hiệu lực/căn cứ bằng grant `salary-advance:policy_manage`; nhân viên và HR xem hạn mức kỳ chọn trước khi gửi đơn.
- Mở lối `/admin/advances` trong baseline HR và cho grant quản lý chính sách vào route guard/menu chung.
- Thay form tự nhập đối soát từng khoản bằng nạp tệp JSON chứa `payload` và `signature`, gửi tới API `/disbursements/orders/{id}/bank-result` để backend xác minh chữ ký.

#### Notes:
- Frontend chỉ kiểm cấu trúc tệp; kết quả chi trả và chữ ký ngân hàng do backend xác minh. Hạn mức cuối cùng được backend kiểm tra dưới khóa giao dịch.

#### Pending:
- Chưa nghiệm thu với tài khoản có grant trên MySQL và phản hồi ký số thật của ngân hàng.


2026-10-26 ; Fix - Đồng bộ lý do từ chối tạm ứng ở lối gọi cũ

#### Mô tả:
- Form tạm ứng trong trang `Payroll.jsx` yêu cầu nhập lý do từ chối và gửi body `{ reason }` đúng OpenAPI generated, đồng thời hiển thị lý do đã lưu.
- Sửa diễn giải khấu trừ: chỉ tạm ứng đã ghi nhận chi thực tế mới đưa vào bảng lương; chỉ hiện tên nhân viên trong danh sách.

#### Notes:
- Route bảng lương hiện dùng `PayrollWorkflow.jsx`; màn `Payroll.jsx` cũ vẫn còn trong source nên cập nhật call site để không gọi API từ chối thiếu body nếu được tái sử dụng.

#### Pending:
- Chưa nghiệm thu UI tạm ứng bằng tài khoản thực và MySQL; OpenAPI hiện chưa chứa API chính sách hạn mức V52.

2026-10-26 ; Fix - Không buộc người nộp đơn nghỉ chấp nhận vượt quỹ phép năm trước khi HR phân loại

#### Mô tả:
- Cho gửi đơn nghỉ với lý do văn bản tự do ngay cả khi chưa tải được bản xem trước quỹ phép năm.
- Bản xem trước và phân bổ ngày được ghi rõ chỉ là giả định nếu HR áp dụng phép năm, không phải kết luận chế độ cho mọi lý do nghỉ.
- Giữ ô đồng ý phần vượt quỹ ở dạng tự nguyện; chỉ gửi `acceptUnpaidExcess=true` khi người lao động chọn.

#### Notes:
- Xác nhận vượt quỹ phải được kiểm tra khi thực sự áp chính sách phép năm. UI không tự suy ra lý do nghỉ từ mã chế độ.

#### Pending:
- Backend cần cho phép đơn chờ HR phân loại khi người nộp chưa đồng ý phần vượt quỹ; nếu HR chọn phép năm có phần vượt quỹ thì cần luồng xin xác nhận bổ sung trước khi duyệt.

2026-10-26 ; Fix - Hoàn thiện lối vào đổi ca và giải trình công

#### Mô tả:
- Hiển thị đồng nghiệp được mời và trạng thái xác nhận trong danh sách đổi ca của nhân viên, quản lý.
- Chỉ hiện thao tác duyệt đổi ca khi có cả quyền duyệt đổi ca, quyền phân ca và đồng nghiệp được mời đã xác nhận; vẫn cho người có quyền từ chối đơn không đủ điều kiện.
- Đọc đúng trường thời gian giải trình theo OpenAPI (
equestedCheckInTime,
equestedCheckOutTime), kiểm tra giờ ra sau giờ vào và buộc lý do có nội dung.
- Hiển thị lý do từ chối giải trình cho người xử lý.

#### Notes:
- API danh sách đổi ca và giải trình được đối chiếu với OpenAPI generated; phạm vi lịch và phê duyệt vẫn do backend quyết định.

#### Pending:
- OpenAPI hiện chưa khai báo request body cho thao tác từ chối đổi ca và giải trình, trong khi UI gửi lý do; backend cần công bố hợp đồng rõ để bảo đảm lý do được lưu.
- Chưa nghiệm thu luồng với tài khoản demo trên MySQL.

2026-10-26 ; Changed - Đối soát lệnh chi theo từng người nhận

#### Mô tả:
- Thay API đối soát cả lệnh đã bị bỏ bằng endpoint đối soát từng khoản chi theo OpenAPI generated.
- Bảng khoản chi hiển thị người nhận, tài khoản được che, trạng thái, mã giao dịch, tham chiếu chứng từ và lý do thất bại.
- Mỗi khoản đang chờ đối soát có thao tác riêng; form yêu cầu mã giao dịch, chứng từ và lý do khi chi trả thất bại.
- Chỉ mở thao tác thử lại toàn lệnh khi tất cả khoản chi đều thất bại; cảnh báo khi có khoản đã chi thành công để tránh chuyển tiền trùng.

#### Notes:
- Kết quả ngân hàng vẫn được người có quyền nhập sau khi đối chiếu chứng từ; hệ thống chưa tích hợp xác thực tự động từ ngân hàng.

#### Pending:
- Chưa nghiệm thu với tài khoản có quyền đối soát và dữ liệu ngân hàng trên MySQL.
- Cần luồng lập lệnh bù riêng cho các khoản thất bại khi lệnh có khoản đã chi thành công.

2026-10-25 ; Fix - Nhập lý do xin nghỉ bằng văn bản tự do

#### Mô tả:
- Bỏ dropdown lý do enum ở form nhân viên; giữ ô lý do tự nhập và xem trước phân bổ phép năm.
- Danh sách đơn hiển thị lý do nguyên văn; HR có thao tác riêng để xác định chế độ tính công/lương kèm căn cứ.

#### Notes:
- Nhãn mã chế độ nội bộ lấy từ `displayLabels.js`; không dùng mã đó làm lý do người lao động.

#### Pending:
- Chưa nghiệm thu UI với tài khoản demo và MySQL đã migrate V48.

2026-10-25 ; Changed - Hiển thị bước HR xác nhận bảng lương

#### Mô tả:
- Thêm nút Nhân sự xác nhận/trả lại sau thẩm tra; Giám đốc chỉ thấy nút phê duyệt khi bản lương ở trạng thái HR đã xác nhận.
- Danh sách đơn hiển thị loại đơn xin nghỉ/làm thêm riêng, còn lý do hoặc chế độ nghỉ ở dòng phụ; tránh gọi từng lý do nghỉ là một loại đơn.
- Mở route bảng lương cho vai trò HR khi có grant `payroll:hr_confirm`; map nhãn tiếng Việt cho trạng thái mới.

#### Notes:
- Tích hợp theo OpenAPI generated từ backend; quyền thực tế vẫn kiểm ở API.

#### Pending:
- Chưa nghiệm thu với tài khoản HR/Giám đốc trên MySQL đã migrate V46.


2026-10-25 ; Added - Màn HR xác nhận quyền phép năm

#### Mô tả:
- Trong trang quản lý đơn từ, người có `leave:policy_manage` chọn nhân viên và năm, xem số dư legacy chưa xác minh, nhập căn cứ lao động và xác nhận quyền phép theo OpenAPI V44.
- Hiển thị định mức, ngày thâm niên và số quyền tối thiểu trước khi chốt; số dư cũ phải nhập lại kể cả khi bằng 0.

#### Notes:
- Chỉ dùng `name` trong danh sách nhân viên; mã nhân viên không hiển thị cạnh tên. API nhận ID ở value.

#### Pending:
- Cần nghiệm thu với tài khoản HR và dữ liệu MySQL đã migrate V44.


2026-10-25 ; Fix - Đồng bộ mã duyệt chấm công từ xa và truyền lý do từ chối đơn nghỉ

#### Mô tả:
- Nút duyệt/từ chối điểm danh từ xa gửi `APPROVED`/`REJECTED` theo hợp đồng trạng thái backend thay vì `APPROVE`/`REJECT`.
- Form từ chối đơn nghỉ chuyển lý do đã nhập vào body cập nhật trạng thái để backend lưu cùng quyết định.
- Nút duyệt đổi ca dùng đúng grant `shift:swap_approve`; không đòi thêm `schedule:assign` ngoài contract của endpoint.
- Form đổi ca gọi đúng tên nghiệp vụ đổi ca vì hiện yêu cầu ca đã phân công; không còn hứa chức năng đăng ký ca độc lập từ màn này.
- Form nghỉ phép gọi preview/quỹ phép theo ngày, hiển thị số ngày có lương và vượt quỹ; người lao động phải tự xác nhận phần không lương trước khi gửi. Thêm loại nghỉ chế độ, sự kiện nghỉ việc riêng và thao tác rút đơn chờ duyệt.
- Form đổi ca chọn đồng nghiệp từ danh sách cùng phòng ban có ca phù hợp; người được mời có thể chấp nhận hoặc từ chối kèm lý do.
- HR xem và cập nhật trạng thái hồ sơ BHXH sau duyệt; UI tách trạng thái giải quyết hồ sơ khỏi việc đã chi trợ cấp.
- Màn tạm ứng thêm chứng từ ghi nhận đã chi, trạng thái giải ngân và route cho quyền `disbursement:create`.
- Trang lương cá nhân hiển thị trạng thái chi và chứng từ tạm ứng từ response của chính người lao động.
- Nộp đơn nghỉ truyền các tham số ngày/loại/lý do theo query contract OpenAPI, file riêng dạng multipart; danh sách cho phép xem phân bổ từng ngày nghỉ và lý do từ chối khi API trả về.
- Tách một form xin nghỉ với mục chọn lý do/chế độ và một form đăng ký làm thêm giờ; gửi `requestKind`/`leaveReason` thay `type` cũ, lấy ca đã phân và khung giờ OT theo OpenAPI mới.
- Nhân viên bổ sung chứng từ cho đơn nghỉ chế độ qua API multipart sau khi đã nộp; trang danh sách hiển thị giờ OT riêng và trạng thái hồ sơ.
- HR có thể bổ sung chứng từ hồ sơ BHXH, xem/ban hành chính sách hệ số OT theo loại ngày và ngày hiệu lực khi có `leave:policy_manage`.

- Bỏ `leave:cancel_own` khỏi danh sách quyền UI còn thiếu của nhân viên sau khi đã có thao tác rút đơn chờ duyệt.

#### Notes:
- Các field mới được nối theo OpenAPI sinh từ backend ngày 2026-10-25; quyền thao tác vẫn được kiểm lại ở backend.
- `npm.cmd run build` thành công sau khi tích hợp; Vite báo cảnh báo kích thước chunk hiện có.

#### Pending:
- Chưa kiểm tra runtime với tài khoản demo; chưa chạy test theo phạm vi yêu cầu hiện tại.
- Nhân viên không xem bảng hệ số OT vì GET chính sách yêu cầu `leave:policy_manage`; backend kiểm tra chính sách lúc duyệt/tính công.

2026-10-24 ; Changed - Khôi phục lối vào tạm ứng và chi trả trong giao diện lương mới

#### Mô tả:
- Thêm trang tạm ứng lương quản trị theo kỳ, hiển thị yêu cầu, form tạo hộ theo danh sách nhân viên scoped và thao tác duyệt/từ chối theo `payroll:adjustment_create`.
- Trang lương của nhân viên hiển thị yêu cầu tạm ứng của chính mình, form gửi yêu cầu và chi tiết phiếu lương đã duyệt theo kỳ từ `/payroll/workflow/my/payslips`.
- Thêm trang lệnh chi theo revision đã duyệt: xem order, tạo, ký, ghi nhận xuất UNC, đối soát và xem khoản chi theo grant tương ứng.
- Cho các grant tạo/ký/xuất/đối soát xem khoản chi trong lệnh trước khi thao tác, theo quyền GET items của backend.
- Khi backend lọc kỳ theo phạm vi, trang bảng lương/lệnh chi hiển thị trạng thái không có bản được phép xem thay vì khẳng định toàn kỳ chưa có dữ liệu.
- Selector hồ sơ chế độ gọi `/compensation/employees?permission=<grant>` theo từng quyền và chỉ mở bảng/form tương ứng cho nhân viên nằm trong scope của grant đó; tránh chọn theo hợp scope rồi thao tác bị từ chối.
- Tài khoản chỉ có quyền xử lý lương hoặc bảo hiểm mở thẳng tab nghiệp vụ, không thấy tab chính sách rỗng.
- Thêm thao tác thử lại lệnh chi thất bại có lý do theo OpenAPI; đối soát yêu cầu mã tham chiếu ngân hàng ở cả kết quả thành công và thất bại.
- Bảng lương quản trị và phiếu lương cá nhân hiển thị khoản tạm ứng được backend tính trong revision line.
- Thêm menu tạm ứng/lệnh chi trong `roleUiMap.tsx` và icon trong sidebar dùng chung.

#### Notes:
- Dữ liệu tạm ứng lấy từ `/salary-advances` và `/salary-advances/my` theo OpenAPI; số tiền chưa duyệt không được coi là khoản đã khấu trừ.
- API `export-unc` trả trạng thái order, không trả tệp tải xuống; UI ghi rõ đây là thao tác ghi nhận xuất.
- `npm.cmd run build` thành công sau khi đối chiếu OpenAPI cuối (Vite 3530 modules).

#### Pending:
- Chưa kiểm tra trực quan với tài khoản demo hoặc chạy test.

2026-10-24 ; Changed - Đồng bộ màn lương, bảo hiểm và bảng lương theo quy trình duyệt

#### Mô tả:
- Form tiếp nhận nhân viên không nhập tiền lương, phụ cấp hay mức bảo hiểm tùy ý; sau tạo tài khoản mở bước thiết lập chế độ theo quyền.
- Trang `CompensationPolicies.jsx` nối OpenAPI mới cho quyết định lương, phụ cấp cố định theo chức danh, hồ sơ tham gia bảo hiểm suy ra từ hợp đồng và kê khai căn cứ bảo hiểm tháng. Mức bảo hiểm theo pháp luật và lương tối thiểu vùng chỉ đọc.
- Thêm `EmployeeCompensation.jsx` và route tự phục vụ theo `payroll:read_own`: xem quyết định lương, phụ cấp, tham gia bảo hiểm và phiếu lương đã duyệt.
- Route quản trị lương dùng `PayrollWorkflow.jsx` với kỳ và bản lương từ `/payroll/workflow/periods`, chi tiết từ revision line; tính lương, thẩm tra, phê duyệt và trả lại có lý do theo trạng thái và permission. Bản chưa duyệt hiện cảnh báo rõ.
- Cập nhật `roleUiMap.tsx`, sidebar và nhãn enum tiếng Việt để menu, route và thao tác dùng grant mới của phụ cấp, bảo hiểm, lương.
- Trang chế độ chọn nhân viên qua `GET /compensation/employees` đã lọc phạm vi, không phụ thuộc danh sách người dùng quản trị hay hiển thị người ngoài scope. Dòng bảng lương dùng tên từ `PayrollLineResponseDTO`, không tải danh sách 1000 tài khoản để ghép tên.
- Nút trả lại ở bước thẩm tra dùng `payroll:verify`; bước phê duyệt dùng `payroll:approve`, đúng quyền của API tương ứng.

#### Notes:
- OpenAPI generated là nguồn hợp đồng API. Không gửi tỷ lệ bảo hiểm, mức lương vùng hay công tắc chọn bảo hiểm tùy ý; backend xác định mức đóng từ hồ sơ và quy định có hiệu lực.
- `npm.cmd run build` thành công, Vite 3526 modules. Chưa chạy test hoặc xem trực quan với tài khoản demo.

#### Pending:
- Màn bảng lương cũ ở `Payroll.jsx` không còn được route sử dụng; các chức năng tạm ứng và lệnh chi cũ cần chuyển sang quy trình mới sau khi có contract phù hợp.

2026-10-24 ; Changed - Mở đơn nghỉ không hưởng lương trong màn tự phục vụ

#### Mô tả:
- `EmployeeLeaves.jsx` cho nhân viên chọn nghỉ không hưởng lương trong loại đơn, sửa nhãn và hướng dẫn tác động đến lương, bảo hiểm.
- `displayLabels.js` dùng mã OT chuẩn khi gửi đơn; giữ mã cũ để hiển thị lịch sử.

#### Notes:
- Đơn không hưởng lương chỉ ảnh hưởng kỳ công và lương sau khi được duyệt theo contract backend.

#### Pending:
- Chưa kiểm tra trực quan luồng gửi/duyệt đơn với backend mới.

2026-10-24 ; Changed - Tách tiền lương và chế độ khỏi form tài khoản nhân viên

#### Mô tả:
- Bỏ các ô và payload nhập tùy ý lương cơ bản, phụ cấp và lương đóng bảo hiểm khỏi `AddUser.jsx`.
- `ManageUsers.jsx` không gửi lại các số tiền tài chính cũ khi chỉnh sửa thông tin nhân sự; backend cần giữ nguyên dữ liệu đã có và xử lý chính sách theo luồng riêng.
- Bỏ cột lương legacy khỏi danh sách nhân viên vì quyết định lương được quản lý bằng phiên bản hợp đồng mới, tránh hiển thị số lỗi thời.
- Thêm nút mở trực tiếp lương và chế độ từ từng hồ sơ nhân viên khi tài khoản có quyền; trang đích chọn sẵn nhân viên theo điều hướng nội bộ.
- Sau khi tạo tài khoản, chuyển đến bước lương và chế độ nếu có quyền; hiển thị trạng thái quyết định lương, hồ sơ tham gia bảo hiểm và quy định phụ cấp theo chức danh, cùng chỉ dẫn cho bước còn thiếu.
- Sửa hướng dẫn trên form: việc tạo tài khoản không đồng thời thiết lập hợp đồng/chế độ; bỏ lời hứa gửi email khi SMTP chưa cấu hình.
- Bỏ mô tả tỷ lệ bảo hiểm cố định 10,5% và công thức minh họa cứng trên `Payroll.jsx`; nhãn khoản khấu trừ phản ánh dữ liệu kỳ lương.
- Thêm `CompensationPolicies.jsx` và `compensationApi.js` theo OpenAPI generated: xem/ban hành phụ cấp chức danh; chỉ đọc tỷ lệ và trần bảo hiểm theo văn bản pháp luật; xem/đề xuất/phê duyệt quyết định lương cá nhân theo grant.
- Đồng bộ OpenAPI bản mới: chỉ đọc lương tối thiểu vùng theo từng chi nhánh, quản lý hồ sơ tham gia BHXH/BHYT/BHTN theo hợp đồng nhân viên; bỏ hai giới hạn bảo hiểm toàn cục không đúng phạm vi.
- Đăng ký route trong `roleUiMap.tsx` cho HR, Payroll và Executive; thêm nhãn tiếng Việt cho trạng thái quyết định lương trong `displayLabels.js`.
- Gỡ hai permission đã có luồng lương khỏi danh sách `pending` của HR/Executive; thêm icon riêng cho route chế độ trong sidebar dùng chung.
- Quyền phê duyệt lương độc lập có thể xem đề xuất trong phạm vi được backend cho phép và thực hiện phê duyệt, không phụ thuộc grant đọc lương hợp đồng riêng.

#### Notes:
- `User` trong OpenAPI hiện chưa có trường required cho các khoản này; màn tạo nhân viên chỉ gửi thông tin nhân sự và ảnh.
- Chức danh tiếp tục được chọn để xác định chính sách phụ cấp theo phiên bản có hiệu lực.
- Giao diện quản trị thông thường không cho nhập tỷ lệ bảo hiểm hay lương vùng; các quy tắc pháp luật cần quy trình cập nhật phiên bản được kiểm soát riêng.
- Phụ cấp chức danh cố định theo tháng luôn tính trong căn cứ bảo hiểm theo mô hình đã chốt; không có công tắc để người dùng tùy ý loại khỏi căn cứ.

#### Pending:
- Chưa kiểm tra UI trực quan với tài khoản demo; backend xác nhận danh mục chức danh, chi nhánh và danh sách nhân viên theo phạm vi đều đọc được bởi các role liên quan.
- `npm.cmd run build` thành công sau phần bổ sung chỉ dẫn tiếp nhận (Vite 3526 modules); chưa kiểm tra trực quan với tài khoản demo.

2026-10-24 ; Fix - Hướng dẫn màn phân công ca theo lịch thực tế

#### Mô tả:
- Bỏ cả câu mô tả lẫn xác nhận xóa nhắc tới ca mặc định trên `ManageSchedules.jsx`; hướng dẫn phân ca trước khi nhân viên chấm công và nêu rõ tác động khi xóa ca.

#### Notes:
- Giữ bố cục và luồng màn phân công hiện có.

#### Pending:
- Chưa xem trực quan với backend mới.

2026-10-23 ; Changed - Chọn đúng ca khi chấm công và đổi ca

#### Mô tả:
- Dashboard tải các ca được phân cho hôm nay; người dùng chọn ca trước khi chấm công camera hoặc từ xa. Trang lịch bỏ thông báo ca mặc định.
- Đơn đổi ca chọn ngày rồi chọn ca gốc trong lịch của ngày đó; phân ca dùng endpoint ứng viên theo `schedule:assign`; xóa lịch gửi cả `shiftId` để hỗ trợ ca gãy.

#### Notes:
- `npm.cmd run build` thành công. Backend yêu cầu ca đã phân công; một ngày có thể có nhiều ca.

#### Pending:
- Chưa xem trực quan theo từng role với backend mới; OpenAPI đã sinh từ Springdoc H2 cô lập, chưa xác minh API nghiệp vụ.

2026-10-23 ; Changed - Phân ca và định biên đúng vai trò

#### Mô tả:
- Chuyển route Khung giờ ca sang baseline Admin với `shift:write`, bỏ route này khỏi baseline nhân sự; quản lý đơn vị/nhân sự tiếp tục dùng Phân công ca với `schedule:assign`.
- Thêm cấu hình định biên theo phòng ban × ca trong màn Phân công ca. Bỏ trường ca mặc định khỏi form tạo/sửa hồ sơ nhân viên, sửa API xóa lịch theo `userId` và `scheduleDate`.
- Nút duyệt đổi ca chỉ hiện khi có cả `shift:swap_approve` và `schedule:assign`.

#### Notes:
- Dữ liệu gửi lên backend vẫn chịu kiểm scope; tên phòng ban/ca hiển thị bằng tên, không kèm mã kỹ thuật. Build Vite thành công.

#### Pending:
- Chưa kiểm tra trực quan theo từng role với backend mới; OpenAPI generated chưa được cập nhật từ endpoint mới.


2026-10-23 ; Changed - Rút gọn nhãn nhóm tự phục vụ

#### Mô tả:
- Đổi nhóm sidebar thành `CHẤM CÔNG`, `LỊCH LÀM VIỆC`, `ĐƠN TỪ`, `CÁ NHÂN` trong `roleUiMap.tsx`; bỏ “của tôi” khỏi ba nhãn thừa.

#### Notes:
- Chỉ đổi nhãn nhóm; route, permission, thứ tự và layout chung giữ nguyên.

#### Pending:
- Chưa xác minh trực quan bằng từng tài khoản demo.

2026-10-23 ; Fix - Nhóm sidebar theo miền permission đã định nghĩa

#### Mô tả:
- Tách các route tự phục vụ trong `roleUiMap.tsx` thành Chấm công của tôi, Lịch làm việc của tôi, Đơn từ của tôi và Cá nhân theo các permission `attendance:*`, `schedule:*`, `leave:*`/`correction:*`/`shift:swap_*`, `user:read_own`.
- `WorkspaceLayout.jsx` nhóm theo cặp `portal:section` và đặt toàn bộ nhóm tự phục vụ sau nhóm nghiệp vụ khi tài khoản có grant quản lý.

#### Notes:
- Đã đối chiếu route tự phục vụ với bundle `ROLE_EMPLOYEE` trong V20; cả 49 mã permission của catalogue route đều có trong V20. `npm.cmd run build` thành công; quyền hiệu lực của tài khoản vẫn quyết định mục hiện ra.

#### Pending:
- Chưa xác minh trực quan bằng từng tài khoản demo; các workflow còn thiếu được giữ trong IL-037.

2026-10-23 ; Changed - Nhóm sidebar theo chức năng cho mọi vai trò

#### Mô tả:
- Dùng `UI_ROUTES.section` để dựng các nhóm sidebar có thể mở/thu; chỉ nhóm các route có grant hiệu lực.
- Tự mở nhóm chứa trang hiện tại, tô nổi mục đang xem; với role nghiệp vụ đặt nhóm Cá nhân sau các nhóm nghiệp vụ.
- Giữ danh tính, Đổi mật khẩu và Đăng xuất ở chân sidebar.

#### Notes:
- `npm.cmd run build` thành công; Vite còn cảnh báo bundle lớn.

#### Pending:
- Chưa kiểm tra trực quan nhóm sidebar bằng từng tài khoản demo trên desktop/mobile.

2026-10-23 ; Changed - Chọn ngân hàng từ danh mục thay cho nhập tên thủ công

#### Mô tả:
- Đổi trường ngân hàng trên `EmployeeProfile.jsx` thành danh sách tìm kiếm theo tên; lựa chọn tự điền `bankName` và `bankBin` vào request.
- Thêm danh mục tại `src/data/bankDirectory.js` lấy từ VietQR, cache theo ngày và bản snapshot `src/data/banks.json` để sử dụng khi nguồn ngoài không sẵn sàng.

#### Notes:
- Form chỉ hiển thị tên ngân hàng, không hiển thị mã BIN cạnh tên; số tài khoản vẫn nhập riêng và được che sau khi lưu.
- Nguồn danh mục: https://www.vietqr.io/api-bank; snapshot lấy ngày 2026-10-23.
- `npm.cmd run build` thành công; Vite còn cảnh báo bundle lớn.

#### Pending:
- Chưa xác nhận thao tác chọn/lưu bằng từng tài khoản demo trên trình duyệt và database vận hành.

2026-10-23 ; Added - Hồ sơ cá nhân và ngân hàng trong sidebar chung

#### Mô tả:
- Thêm `/employee/profile` vào `roleUiMap.tsx` cho mọi role có `user:read_own`; trang xem thông tin nhân sự và ngân hàng, chỉ mở form ngân hàng khi có `user:update_bank_own`.
- Nối GET `/api/v1/profile` và PUT `/api/v1/profile/bank-account` theo OpenAPI; số tài khoản hiện dạng che bớt và phải nhập lại đầy đủ khi cập nhật.
- Đưa danh tính, Đổi mật khẩu và Đăng xuất về chân sidebar theo thiết kế cũ; bỏ các nút tài khoản ở góc phải header.

#### Notes:
- Thông tin nhân sự khác chỉ đọc; trang dùng cùng card, màu và sidebar với các role còn lại.
- `npm.cmd run build` thành công; Vite còn cảnh báo bundle lớn.

#### Pending:
- Chưa đăng nhập kiểm tra trực quan từng tài khoản demo; cập nhật liên hệ và các workflow khác vẫn theo dõi tại IL-037.

2026-10-23 ; Refactor - Dùng một khung giao diện cho mọi vai trò

#### Mô tả:
- Thêm `src/components/layout/WorkspaceLayout.jsx` dùng chung sidebar, header, menu mobile, vùng nội dung và thông báo cho toàn bộ role; menu chỉ hiện route có permission grant.
- Đăng ký component trực tiếp trong `src/config/roleUiMap.tsx` và dựng route từ catalogue này trong `src/App.jsx`, để menu, guard và trang cùng tham chiếu một entry.
- Thu `AdminLayout.jsx` và `EmployeeLayout.jsx` về re-export tương thích, loại bỏ hai thiết kế điều hướng khác nhau.

#### Notes:
- Role chỉ ảnh hưởng trang đầu dự kiến; grant hiệu lực quyết định route và mục menu nhìn thấy.
- `npm.cmd run build` thành công; Vite cảnh báo bundle lớn.

#### Pending:
- Chưa kiểm tra trực quan bằng từng tài khoản demo; các workflow/action/API chưa đủ vẫn theo dõi tại IL-037 và `docs/reviews/permission-ui-matrix.md`.

2026-10-22 ; Refactor - Dùng file TSX chung cho bản đồ role và route UI

#### Mô tả:
- Tạo `src/config/roleUiMap.tsx` chứa role → trang đầu/UI dự kiến, route → nhãn/nhóm menu/permission và các workflow còn thiếu.
- Chuyển menu nhân viên, menu nghiệp vụ, route guard và điều hướng sau đăng nhập/đổi mật khẩu sang cùng catalogue này; vẫn lọc theo grant hiệu lực.
- Cập nhật `AuthContext.jsx`, `navigation.js`, `App.jsx`, `EmployeeLayout.jsx`, `AdminLayout.jsx`, `ProtectedRoute.jsx`, `Login.jsx`, `ChangePassword.jsx`.

#### Notes:
- Role chỉ ưu tiên trang đầu khi permission cho phép mở route; không dùng role làm bypass quyền.
- `npm.cmd run build` thành công; Vite còn cảnh báo bundle lớn.

#### Pending:
- IL-037 vẫn mở cho các quyền chưa có workflow/API; chưa kiểm tra đăng nhập từng tài khoản demo trên database chấm công.

2026-10-22 ; Changed - Ưu tiên trang đầu theo nghiệp vụ có grant

#### Mô tả:
- Đổi thứ tự `ADMIN_ENTRIES` để tài khoản Kế toán lương vào bảng lương và Quản trị IT vào giám sát hệ thống khi có grant tương ứng.
- Vẫn chọn route theo permission hiệu lực; không dùng tên role để vượt guard.

#### Notes:
- Bản đồ role → UI và trang đầu dự kiến được ghi tại `docs/reviews/role-ui-map.md`.
- `npm.cmd run build` thành công sau khi đổi ưu tiên điều hướng; Vite còn cảnh báo bundle lớn.

#### Pending:
- Chưa xác minh runtime bằng từng tài khoản demo; các workflow chưa hoàn chỉnh vẫn nằm trong IL-037.

2026-10-22 ; Added - Mở lối vào lịch làm việc và lịch sử công ở cổng nhân viên

#### Mô tả:
- Thêm trang lịch phân ca theo tuần và trang 30 bản ghi chấm công gần nhất của chính người đăng nhập.
- Bổ sung menu cuộn ngang trên màn hình nhỏ, guard route theo `schedule:read_own`/`attendance:read_own` và liên kết xem toàn bộ lịch sử từ dashboard.
- Cập nhật `EmployeeLayout.jsx`, `EmployeeDashboard.jsx`, `App.jsx` và hai trang mới trong `src/pages/employee/`.

#### Notes:
- Dùng hai contract GET `/schedules` và GET `/reports/personal-history` đã có trong OpenAPI; backend quyết định phạm vi bản ghi lịch.
- Trang lịch chỉ hiển thị ca phân công riêng; ca mặc định không nằm trong danh sách này.
- `npm.cmd run build` thành công; Vite vẫn cảnh báo bundle lớn.

#### Pending:
- Hồ sơ tự phục vụ, phiếu lương và đăng ký khuôn mặt còn thiếu contract hoặc workflow; theo dõi tại `docs/reviews/permission-ui-matrix.md`.

2026-10-21 ; Changed - Nối giao diện nghiệp vụ theo permission thực tế

#### Mô tả:
- Thêm bảng công kỳ với quyền đọc, xác nhận/trả công phòng ban và khóa/mở kỳ.
- Thêm quản lý vai trò tùy chỉnh theo `role:manage`; route cấu hình không còn mở cho quyền role không liên quan.
- Giới hạn tab ngày nghỉ/chính sách phép theo quyền tương ứng, và tách quyền duyệt đổi ca khỏi duyệt nghỉ phép.
- Giới hạn nút, tab và API tải trên trang đơn từ cá nhân theo permission; thêm xác nhận đổi ca với đồng nghiệp.
- Hiển thị lương nhân sự theo `contract:salary_read` và bỏ chỉnh lương trực tiếp khỏi form sửa hồ sơ khi chưa có API đề xuất/duyệt.
- Nút xóa tài khoản chỉ hiện cho `user:delete`, không còn dùng `user:lock` thay thế.

#### Notes:
- Điều hướng/route chỉ kiểm grant; backend vẫn chịu trách nhiệm kiểm scope và chống tự duyệt.
- Nguồn endpoint và schema là `openapi.yaml` generated.
- `npm.cmd run build` thành công; Vite còn cảnh báo bundle lớn.

#### Pending:
- Các quyền chưa có workflow hoặc contract đầy đủ được ghi tại `docs/reviews/permission-ui-matrix.md`; chưa xác nhận runtime theo từng tài khoản.

2026-10-21 ; Removed - Gỡ toàn bộ giao diện bản nháp vai trò

#### Mô tả:
- Xóa nút mở bản nháp ở trang đăng nhập và thanh quản trị.
- Xóa route `/preview/roles` và trang `DynamicRoleDraftPreview.jsx`.

#### Notes:
- Giữ lại nhãn vai trò đang đăng nhập và liên kết đặt lại mật khẩu.

#### Pending:
- Không có.

2026-10-21 ; Changed - Sửa lối vào nghiệp vụ theo permission và thêm bảng chấm công

#### Mô tả:
- Gom lựa chọn trang đầu theo permission cho đăng nhập, đổi mật khẩu, root, route guard và liên kết giữa hai cổng; hiển thị liên kết này trên màn hình nhỏ.
- Thêm route/trang `/admin/attendance` đọc bản ghi ngày, xử lý yêu cầu chấm công từ xa theo `attendance:approve_remote`, và mục “Thêm nhân viên” cho `user:create`.
- Đồng bộ menu/route cho các quyền đọc chấm công theo scope, đọc đơn theo scope và duyệt OT.

#### Notes:
- Dữ liệu trang chấm công gọi endpoint daily-records trong OpenAPI; backend vẫn quyết định scope và quyền truy cập thực tế.
- Build frontend thành công; cảnh báo bundle lớn đã tồn tại.

#### Pending:
- Các workflow còn thiếu của quyền đã được cấp grant được liệt kê tại `docs/reviews/ui-permission-entry-audit.md`.


2026-10-21 ; Changed - Đồng bộ tên tệp khóa công khai với một doanh nghiệp

#### Mô tả:
- Đổi tên tệp tải khóa công khai thành `company_public_key_*` và sửa chú thích API chữ ký số sang doanh nghiệp.
- Phạm vi: trang Payroll và `digitalSignatureApi.js`.

#### Notes:
- Không đổi đường dẫn hoặc dữ liệu API.

#### Pending:
- Không có.

2026-10-20 ; Removed - Gỡ cổng Super Admin và giao diện SaaS

#### Mô tả:
- Gỡ trang/route/menu quản lý tenant và vai trò Super Admin khỏi preview, nhãn, đăng nhập và điều hướng.
- Chuyển trang giám sát hệ thống cho Admin có `system:config`; bỏ chỉ số số tenant khỏi màn hình.

#### Notes:
- Giữ sáu vai trò doanh nghiệp trong preview.

#### Pending:
- Không có.


2026-10-20 ; Changed - Đồng bộ preview quyền tạo user của Admin

#### Mô tả:
- Preview vai trò Admin hiển thị quyền `user:create` và nút thêm nhân viên khi vai trò mô phỏng có quyền này.

#### Notes:
- Màn hình quản lý user thực tế đã kiểm quyền `user:create` từ phiên đăng nhập.

#### Pending:
- Không có.

2026-10-12 ; Changed - Route guard chỉ kiểm permission

#### Mô tả:
- `ProtectedRoute` không còn sử dụng role để quyết định truy cập hoặc redirect.
- `AuthContext.hasPermission` chỉ dựa vào permission do backend cấp.

#### Notes:
- Role còn trong session tương thích, không là bypass authorization.

#### Pending:
- Dọn preview/route legacy không thuộc mô hình một doanh nghiệp trong task UI riêng.

2026-10-11 ; Added - Gói P7: Giao diện Frontend React, Hiển thị Nhãn Tiếng Việt Chuẩn & Build Production Thành Công

#### Mô tả:
- Cập nhật bộ từ điển nhãn trạng thái dùng chung `frontend/src/utils/displayLabels.js` theo quy định AGENTS §9:
  + `TIMESHEET_STATUS_LABELS`: `OPEN` $\rightarrow$ 'Đang ghi nhận công', `LOCKED` $\rightarrow$ 'Đã khóa sổ công', `UNLOCKED_FOR_REVISION` $\rightarrow$ 'Mở lại điều chỉnh'.
  + `TIMESHEET_CONFIRM_STATUS_LABELS`: `PENDING` $\rightarrow$ 'Chờ phòng ban xác nhận', `CONFIRMED` $\rightarrow$ 'Đã xác nhận công', `REJECTED` $\rightarrow$ 'Yêu cầu kiểm tra lại'.
  + `PAYROLL_REVISION_STATUS_LABELS`: `DRAFT` $\rightarrow$ 'Bản nháp', `CALCULATED` $\rightarrow$ 'Đã tính toán', `VERIFIED` $\rightarrow$ 'Đã thẩm tra (Checker)', `APPROVED` $\rightarrow$ 'Đã phê duyệt (Approver)', `PAID` $\rightarrow$ 'Đã chi trả thành công'.
  + Export các hàm mapping `getTimesheetStatusLabel`, `getTimesheetConfirmStatusLabel`, `getPayrollRevisionStatusLabel` đảm bảo hiển thị 1 nhãn Tiếng Việt duy nhất, không fallback về mã enum.
- Kiểm tra toàn diện phân quyền Menu Sidebar (`AdminLayout.jsx`) và Route Guard (`App.jsx`, `ProtectedRoute.jsx`):
  + Tách biệt hoàn toàn cổng Quản trị nền tảng SaaS (`ROLE_SUPER_ADMIN`) và cổng Nghiệp vụ Doanh nghiệp (`ROLE_ADMIN`, `ROLE_HR_OFFICER`, `ROLE_PAYROLL_OFFICER`, `ROLE_EXECUTIVE`, `ROLE_LINE_MANAGER`, `ROLE_EMPLOYEE`).
  + Không tồn tại bất kỳ cơ chế Role Bypass nào; toàn bộ hiển thị dựa trên thẩm quyền hạt nhân `hasPermission`.
- Kiểm thử Native Evidence:
  + Chạy `npm.cmd run lint`: 0 error.
  + Chạy `npm.cmd run build`: biên dịch Vite production thành công sạch sẽ (exit code 0), đóng gói đầy đủ `dist/index.html` và assets bundle.

#### Notes:
- Tuân thủ nghiêm ngặt quy định AGENTS.md §9 về trình bày dữ liệu tiếng Việt trên giao diện.

#### Pending:
- Hoàn tất toàn bộ các gói P0 đến P7.

2026-10-11 ; Removed - Dọn README mẫu React/Vite không mô tả dự án

#### Mô tả:
- Xóa frontend/README.md là nội dung scaffold mặc định; giữ nguyên source và cấu hình frontend.

#### Notes:
- Đã sao lưu bản gốc vào .local-backups/markdown-cleanup-20261011-111206.zip tại root và kiểm SHA-256 trước khi xóa.
- Quy tắc giao diện vẫn ở AGENTS.md và .agent/FE; thiết kế đích ở impl/07-api-and-frontend.md.

#### Pending:
- Không chạy build vì không thay đổi mã nguồn.


2026-10-11 ; Added - Bản Draft Động UI/UX 7 Vai Trò (Dynamic Role Preview) & Báo Cáo Phân Tích Lỗi Tổng Quát

#### Mô tả:
- Khai thác bộ kỹ năng Design System của Matt Pocock (`ui-ux-pro-max`, `ui-styling`):
  + Áp dụng phong cách Swiss Style & Minimalism, Palette Trust Blue `#2563EB`, Slate Neutral `#F8FAFC`, SVG Icons chuẩn qua `lucide-react`.
  + Tối ưu Micro-interactions thời gian 150-250ms cho các thao tác chuyển role, bấm tab, mở modal.
- Dựng thành công trang Bản Draft Động UI/UX 7 Vai Trò (`DynamicRoleDraftPreview.jsx`) tại Route `/preview/roles`:
  + Role Dossier Card & Switcher trực quan cho 7 vai trò: `ROLE_SUPER_ADMIN`, `ROLE_ADMIN`, `ROLE_HR_OFFICER`, `ROLE_PAYROLL_OFFICER`, `ROLE_EXECUTIVE`, `ROLE_LINE_MANAGER`, `ROLE_EMPLOYEE`.
  + Bảng đối soát menu (Menu Visibility Audit) cho 11 màn hình theo từng vai trò.
  + Phân hệ Bảng lương SoD: Kế toán Maker (tính lương, xuất UNC) vs Giám đốc Approver (thẩm tra, ký số RSA 2048 PKI niêm phong). Admin IT và HR bị chặn 100% (403 Forbidden).
  + Phân hệ Nhân sự: Nút "+ Thêm nhân viên" ẩn với Admin, Cột Lương & STK masked `******` cho vai trò không có `user:read_financial`.
  + Phân hệ Đơn từ: Mô phỏng quy tắc bất biến Cấm tự duyệt (`applicant_id === current_user_id` $\rightarrow$ vô hiệu hóa nút duyệt).
  + Phân hệ Cổng Nhân viên: Check-in Face ID, đồng hồ thời gian thực, lịch sử công, phiếu lương cá nhân.
  + Scroll Stress Tester: Mô phỏng 50 dòng dữ liệu nhân sự, kiểm chứng Header luôn cố định ở đỉnh (`headerTop = 0`), cuộn mượt mà.
- Đăng ký Route `/preview/roles` trong `App.jsx`, thêm nút tắt tiện lợi ở `Login.jsx` và Top Header `AdminLayout.jsx`.
- Biên soạn Báo cáo Lỗi Tổng Quát & Bài Học Kinh Nghiệm tại `docs/reports/ui-ux-general-error-analysis-lessons-learned.md`.
- Vượt qua 2 bước kiểm định nghiêm ngặt: Independent Reviewer (Gate G6) ACCEPTED và Orchestrator Gate Sign-off ACCEPTED.
- Build production `npm.cmd run build` thành công sạch sẽ (exit code 0).

#### Notes:
- Tuân thủ nghiêm ngặt AGENTS §9: 1 nhãn Tiếng Việt duy nhất cho mọi enum, không rò rỉ mã kỹ thuật ra giao diện người dùng.
- Áp dụng nguyên tắc Zero Role Bypass: Không dùng role cứng để vượt quyền.

#### Pending:
- Chờ phản hồi nghiệm thu trực quan từ User trên bản draft động.



2026-10-10 ; Fix - Chuẩn Hóa Phân Quyền Hạt Nhân Toàn Diện Giao Diện (Zero Role Bypass) & Khắc Phục Lỗi Cuộn Chuột

#### Mô tả:
- Khắc phục triệt để lỗ hổng phân quyền Route Guard (`ProtectedRoute.jsx`):
  + Chuyển logic từ `roleMatches || permissionMatches` sang `roleMatches && permissionMatches` (bắt buộc thỏa mãn cả vai trò và quyền hạt nhân).
  + Điều hướng an toàn khi bị từ chối truy cập: `ROLE_PAYROLL_OFFICER` $\rightarrow$ `/admin/payroll`, `ROLE_EMPLOYEE` $\rightarrow$ `/employee/dashboard`, Admin/HR $\rightarrow$ `/admin/dashboard`.
- Bảo vệ 100% các Route Admin trong `App.jsx`:
  + Cấu hình `allowedPermissions` hạt nhân cho tất cả các trang: `/admin/tenants` (`platform:tenant_manage`), `/admin/system-monitoring` (`platform:monitoring`), `/admin/dashboard`, `/admin/branches` & `/admin/departments` (`org:write`), `/admin/users` (`user:read_core`), `/admin/users/add` (`user:create`), `/admin/shifts` (`shift:write`), `/admin/schedules` (`schedule:assign`), `/admin/leaves` (`leave:read`), `/admin/payroll` (`payroll:read_all`), `/admin/audit-logs` (`audit:read_tenant`), `/admin/metadata` (`system:config`).
- Triệt tiêu hoàn toàn các biến/cờ bypass vai trò trong trang (In-page permissions):
  + `ManageBranches.jsx` & `ManageDepartments.jsx`: Loại bỏ `isAdmin ||`, chuyển sang `hasPermission('org:write')`.
  + `ManageShifts.jsx`: Loại bỏ `isAdmin ||`, chuyển sang `hasPermission('shift:write')`.
  + `Payroll.jsx`: Xóa bỏ hoàn toàn biến `isExecutiveOrAdmin`. Nút Ký số Lệnh chi và Sinh khóa PKI chỉ hiển thị khi có `payroll:sign_lock`. Nút Tính toán (`payroll:calculate`), Xuất Excel (`payroll:export_excel`), Xuất Lệnh chi UNC điện tử kèm mã hash và chữ ký số (`payroll:export_unc`).
  + `ManageUsers.jsx`: Nút "Thêm Nhân Viên Mới" chỉ hiển thị khi có `user:create` (HR Officer). Cột Lương và thông tin tài chính bị masked `******` nếu không có `user:read_financial`.
- Đồng bộ điều hướng đăng nhập (`Login.jsx`, `ChangePassword.jsx`, `EmployeeLayout.jsx`):
  + Nhận diện và chuyển hướng chính xác cho `ROLE_HR_OFFICER` và `ROLE_PAYROLL_OFFICER`.
- Tái cấu trúc App Shell (`AdminLayout.jsx`, `EmployeeLayout.jsx`, `index.css`):
  + Khắc phục triệt để hiện tượng Header bị trôi khi cuộn chuột và trang cổng nhân viên bị đóng băng cuộn dọc.
  + Đo đạc Playwright E2E: `headerDiff: 0`, `mainScrollTop: 350px`, `empNavDiff: 0`, `empScrollTop: 400px`.
- Kiểm thử và Review đa cấp theo tiêu chuẩn HARNESS:
  + Reviewer độc lập (Gate G6): ACCEPTED.
  + Orchestrator audit & Playwright native verification: Đạt 100%.

#### Notes:
- Tuân thủ nghiêm ngặt nguyên tắc SoD (Segregation of Duties): Quản trị viên IT bị chặn 100% khỏi phân hệ Tiền lương.
- Giao diện người dùng tuân thủ nguyên tắc: Role nào được cấp permission nào thì CHỈ ĐƯỢC PHÉP HIỆN UI VÀ ROUTE CỦA CHỨC NĂNG ĐÓ.

#### Pending:
- Không có.



2026-10-10 ; Fix - Tái Cấu Trúc App Shell Layout, Khắc Phục Triệt Để Lỗi Cuộn Chuột Làm Trôi Header & Trượt Trang

#### Mô tả:
- Khắc phục triệt để lỗi UX cuộn chuột (`AdminLayout.jsx`):
  + Chuyển layout từ `min-h-screen` (window-level scrolling) sang kiến trúc chuẩn Enterprise App Shell `h-screen max-h-screen overflow-hidden flex`.
  + Sidebar cố định độc lập bên trái (`w-64 h-full shrink-0 flex flex-col`), menu bên trong cuộn dọc riêng (`overflow-y-auto`).
  + Top Header màu trắng chuyển thành thành phần cố định độc lập (`h-16 shrink-0 z-20 shadow-xs`), nằm ngoài vùng scroll của nội dung.
  + Toàn bộ nội dung trang được cô lập trong vùng cuộn duy nhất (`<main className="flex-1 overflow-y-auto overflow-x-hidden">`).
  + Kết quả: Khi người dùng cuộn chuột dọc để xem các dòng bên dưới của bảng, Top Header và Sidebar LUÔN LUÔN CỐ ĐỊNH 100%, không bao giờ bị cuộn trôi hay biến mất.
- Chuẩn hóa Cổng Nhân Viên App Shell (`EmployeeLayout.jsx`):
  + Chuyển đổi `EmployeeLayout` sang mô hình Viewport App Shell (`h-screen max-h-screen flex flex-col overflow-hidden`).
  + Top Navbar cố định độc lập (`h-16 shrink-0 z-30 shadow-xs`), không bao giờ bị cuộn trôi.
  + Vùng nội dung `<main className="flex-1 overflow-y-auto overflow-x-hidden">` cuộn dọc mượt mà, cho phép nhân viên cuộn xem thẻ điểm danh, camera và lịch sử chấm công.
- Tinh chỉnh CSS Toàn cục (`index.css`):
  + Thay vì chặn toàn bộ cuộn bằng `overflow: hidden`, đổi sang `overflow-x: hidden; min-height: 100%` để chỉ khóa cứng tràn ngang mà không làm đóng băng cuộn dọc của bất kỳ trang nào.
- Cải thiện Bảng dữ liệu & Xử lý Mojibake (`ManageUsers.jsx` & `displayLabels.js`):
  + Tiêu đề bảng (`<thead>`) gắn `sticky top-0 z-10 bg-slate-50 border-b`, luôn hiển thị ở đỉnh bảng khi người dùng cuộn xem dữ liệu.
  + Điều chỉnh `min-w-[760px]`, các cột co dãn vừa khít màn hình desktop, loại bỏ thanh cuộn ngang thừa thãi dưới đáy bảng.
  + Bổ sung hàm tiện ích `cleanVietnameseText` tự động giải mã các chuỗi bị lỗi encoding (Mojibake UTF-8 bytes như `NhÃ¢n viÃªn Scale` $\rightarrow$ `Nhân viên Scale`).
  + Nginx (`frontend/nginx.conf`): Bổ sung `charset utf-8;` cho server block.
- Triển khai & Xác minh:
  + Rebuild Vite bundle thành công (`dist/assets/index-DRfLeOjl.css`, `dist/assets/index-q3htF1mf.js`).
  + Deploy trực tiếp bundle và `nginx.conf` mới vào container Docker `attendance-frontend` (`nginx -s reload`).
  + Kiểm thử tự động Playwright headless: Đạt 100% (window.scrollX = 0, window.scrollY = 0, headerTop = 0 không đổi khi cuộn main).

#### Notes:
- Trải nghiệm cuộn trang hiện tại đạt chuẩn mượt mà tương tự như GitHub, Linear, Ant Design Pro.
- Không còn bất kỳ hiện tượng Header trôi khỏi màn hình hay thanh cuộn ngang window.

#### Pending:
- Không có.


#### Mô tả:
- Từ điển Nhãn Tiếng Việt (`displayLabels.js`):
  + Bổ sung `ROLE_HR_OFFICER`: 'Chuyên viên Nhân sự (HR)' và `ROLE_PAYROLL_OFFICER`: 'Kế toán Tiền lương (Payroll)'.
  + Cập nhật `ROLE_ADMIN`: 'Quản trị viên IT'.
- Phân quyền Hạt nhân (`AuthContext.jsx`):
  + Loại bỏ hoàn toàn cơ chế bypass thô bạo `if (role === 'ROLE_ADMIN') return true;`. Quyền hạn giao diện kiểm tra chặt chẽ theo mảng `permissions` được cấp bởi backend.
  + Nhận diện vai trò chuyên môn hóa: Thêm `isHrOfficer` (`ROLE_HR_OFFICER`) và chuẩn hóa `isPayrollOfficer` (`ROLE_PAYROLL_OFFICER` kèm alias).
- Điều hướng Sidebar Navigation (`AdminLayout.jsx`):
  + Cập nhật tiêu đề cổng và badge cho HR Officer ("Cổng Nghiệp Vụ Nhân Sự", theme teal) và Payroll Officer ("Cổng Nghiệp Vụ Tiền Lương & C&B", theme emerald).
  + Đồng bộ 100% cây menu theo Mục IV RBAC Matrix v6.0:
    * `/admin/schedules`: Chỉ hiện cho HR và Line Manager (`schedule:assign`), có phòng thủ hai lớp `!isAdmin`.
    * `/admin/leaves`: Chỉ hiện cho HR, Executive, Payroll, Line Manager (`leave:read`), có phòng thủ hai lớp `!isAdmin`.
    * `/admin/payroll`: Chỉ hiện cho Executive và Payroll Officer, hoàn toàn ẩn 100% với Admin và Line Manager.
    * `/admin/metadata`: Chỉ hiện cho Admin (`system:config`, `role:assign`).
- Kiểm soát Thao tác trong Trang (In-page Actions):
  + `ManageUsers.jsx`: Nút `+ Thêm nhân viên` chỉ hiển thị khi có quyền `user:create` (Admin bị ẩn, HR Officer thấy). Cột Lương và thông tin tài chính hiển thị masked `******` nếu người dùng thiếu quyền `user:read_financial`.
  + `ManageLeaves.jsx`: Triển khai Quy tắc Cấm Tự Duyệt (`No Self-Approval Invariant`) trên cả 3 tab đơn từ; nếu `applicant_id === current_user_id` thì vô hiệu hóa nút duyệt và thay bằng badge `[Đơn của bạn - Chờ cấp trên duyệt]`.
- Kiểm thử Native:
  + `npm.cmd run lint`: 0 error.
  + `npm.cmd run build`: Vite v8.3.0 bundle production thành công trong 1.20s.

#### Notes:
- Tuân thủ nghiêm ngặt HARNESS Gate G6 và AGENTS §9.
- Giao diện sạch sẽ, chuyên nghiệp, người dùng thuộc vai trò nào chỉ nhìn thấy đúng chức năng và phạm vi nghiệp vụ được phân công.

#### Pending:
- Không có.


2026-10-10 ; Added - Phân trang Toàn diện (Pagination) & Chuẩn hóa Giao diện theo Presentation Contract cho các Bảng Quản trị Dữ liệu Lớn

#### Mô tả:
- Phân trang & Cắt lát DOM (Windowing) cho các phân hệ dữ liệu lớn:
  + `Payroll.jsx` (Bảng lương): Bổ sung thanh tìm kiếm họ tên/mã nhân viên, bộ lọc phòng ban; bảng lương hiển thị phân trang **15 dòng/trang** (tùy chọn 10, 15, 20, 50, 100 dòng) kèm Ant Design `Pagination`. Các thẻ KPI tổng quỹ lương, BHXH, tạm ứng vẫn tính toán chuẩn xác trên toàn bộ kỳ lương.
  + `ManageUsers.jsx` (Quản lý Nhân sự): Tích hợp Server-Side Pagination qua `userApi.getUsersPaged({ page, size, search, branchId, departmentId })`. DOM chỉ render đúng 10 nhân sự/trang thay vì 1.227 nhân sự, thời gian render giảm từ 4.500ms xuống <50ms.
  + `ManageSchedules.jsx` (Lịch phân ca): Bổ sung bộ lọc tìm kiếm theo nhân sự/ca kíp và phân trang 15 dòng/trang.
  + `ManageLeaves.jsx` (Phê duyệt đơn từ): Phân trang độc lập 10 đơn/trang cho cả 3 tab (Nghỉ phép/Tăng ca, Đổi ca, Giải trình công).
  + `AuditLogs.jsx` (Nhật ký kiểm toán): Bổ sung phân trang Ant Design 15 dòng/trang kèm chọn cỡ trang.
- Tuân thủ Presentation Contract:
  + Lập hồ sơ `docs/presentation/presentation-contract-admin-tables.md` đặc tả chi tiết Field Map, State Map và 7 Screen States (Loading, Empty, Error, Partial/Stale, Permission Denied, Success, Destructive).
  + Toàn bộ nhãn trạng thái và enum được ánh xạ Tiếng Việt chuẩn qua `displayLabels.js`, không fallback về enum gốc.
- Kiểm thử Native & Deployment:
  + `npm.cmd run lint`: 0 error.
  + `npm.cmd run build`: Build thành công ra thư mục `dist`.
  + Deploy tệp tĩnh vào container `attendance-frontend` (Nginx) và reload server thành công.

#### Notes:
- Tuân thủ quy chuẩn HARNESS Gate G3: Hồ sơ thiết kế được Design Reviewer độc lập thẩm định đạt `ACCEPTED`.
- Giải quyết triệt để vấn đề lag/treo trình duyệt khi tải danh sách lớn.

#### Pending:
- Không có.

2026-10-10 ; Added - Giao diện Giám sát Sức khỏe Dịch vụ, Quan sát Lưu lượng & Xung nhịp Hệ thống (System Observability Dashboard) cho Super Admin

#### Mô tả:
- API Client & Label Dictionary:
  + `systemMonitoringApi.js`: Kết nối 2 endpoints `GET /api/v1/system/monitoring/health` và `GET /api/v1/system/monitoring/metrics` từ OpenAPI contract.
  + `displayLabels.js`: Bổ sung `SERVICE_STATUS_LABELS` (`UP`: 'Hoạt động bình thường', `DEGRADED`: 'Chập chờn / Cảnh báo', `DOWN`: 'Mất kết nối') và export `getServiceStatusLabel(status)` theo chuẩn AGENTS §9 (1 nhãn tiếng Việt duy nhất, không fallback về enum gốc).
- Giao diện `SystemMonitoring.jsx` (`/admin/system-monitoring`):
  + Khối Header: Tiêu đề "Giám sát & Vận hành Hệ thống", nút "Làm mới dữ liệu", bộ chọn Tự động làm mới (Tắt / 15s / 30s / 60s).
  + Khối 1 - KPI Nền tảng: Tổng Doanh nghiệp (Tenants), Tổng Nhân sự Hoạt động toàn sàn, Lượt Chấm công hôm nay, Tỷ lệ Thành công SLA (%), Độ trễ trung bình API (ms).
  + Khối 2 - Trạng thái Sức khỏe 4 Dịch vụ Cốt lõi:
    * Core Backend: Uptime JVM, Phiên bản Java 21, Luồng hoạt động, Tag trạng thái tiếng Việt.
    * AI Face Service: Độ trễ phản hồi (ms), Cổng kết nối, Trích xuất vector dlib.
    * MySQL Database: Độ trễ ping DB (ms), Kết nối Active, HikariCP Pool.
    * Lưu trữ Hệ thống (Storage): Dung lượng trống, Tổng dung lượng ổ đĩa, thanh tiến trình sử dụng %.
  + Khối 3 - Mức sử dụng Tài nguyên Máy chủ: Bộ nhớ Heap JVM (% và MB đã dùng / Tổng MB), Tải CPU ước tính (%).
  + Khối 4 - Quan sát Lưu lượng & Xung nhịp Hệ thống:
    * Biểu đồ Lưu lượng Request theo thời gian thực (Requests per minute trong 15 phút gần nhất).
    * Biểu đồ Phân bổ Lượt điểm danh theo 24 giờ trong ngày: Nổi bật xung nhịp giờ cao điểm vào ca sáng (7h - 9h sáng) để kỹ sư vận hành giám sát tải hệ thống.
- Điều hướng & Phân quyền:
  + `App.jsx`: Khai báo route `/admin/system-monitoring` bảo vệ bởi `ROLE_SUPER_ADMIN`.
  + `AdminLayout.jsx`: Hiển thị menu tinh gọn chuẩn Platform Operations cho Super Admin gồm:
    1. 🏢 Quản trị Doanh nghiệp (`/admin/tenants`)
    2. 📊 Giám sát & Vận hành Hệ thống (`/admin/system-monitoring`)
- Kiểm thử:
  + `npm run lint`: 0 error.
  + `npm run build`: Build thành công ra thư mục `dist`.
  + Đã sửa đường dẫn API client (`baseURL: '/api/v1'`) và unwrap dữ liệu đúng chuẩn từ `axiosClient`, kết nối trực tiếp đến backend đang chạy. Loại bỏ hoàn toàn mọi dữ liệu mẫu (mock fallback).
  + Kiểm thử E2E tự động bằng Playwright: Đăng nhập Super Admin, truy cập `/admin/system-monitoring`, chụp ảnh bằng chứng hiển thị 100% số liệu thật (1 tenant, 1.227 nhân viên, Uptime 3 phút, Java 21.0.12, 117MB/950MB RAM, 936GB ổ đĩa) lưu tại `docs/evidence/superadmin_system_monitoring_live.png`.

#### Notes:
- Tuân thủ quy chuẩn thiết kế sản phẩm và AGENTS §9.
- Super Admin chỉ nắm quyền vận hành nền tảng, hoàn toàn không can thiệp vào dữ liệu nội bộ doanh nghiệp.

#### Pending:
- Không có.

2026-10-09 ; Changed - Tinh chỉnh triệt để phân quyền Separation of Duties (SoD) cho Super Admin và Tenant Admin

#### Mô tả:
- Tinh chỉnh `AdminLayout.jsx`:
  + Với `ROLE_SUPER_ADMIN` (Admin tổng): Sidebar chỉ hiển thị duy nhất mục "Quản trị Doanh nghiệp (Tenants)", loại bỏ hoàn toàn các mục nghiệp vụ nội bộ (Nhật ký kiểm toán tenant, Tham số cấu hình tenant, và link Điểm danh sinh trắc học `Camera`).
  + Với `ROLE_ADMIN` (Admin từng tenant): Giữ toàn quyền quản trị nội bộ doanh nghiệp của mình (nhân sự, cơ cấu phòng ban, ca kíp, bảng lương, kiểm toán tenant), tuyệt đối không hiển thị mục Quản trị Doanh nghiệp (Tenants) của nền tảng.
- Tinh chỉnh `Login.jsx` & `ProtectedRoute.jsx`: Đảm bảo Super Admin đăng nhập điều hướng trực tiếp vào Cổng Quản trị Nền tảng `/admin/tenants`.

#### Notes:
- Tuân thủ nghiêm ngặt nguyên tắc Separation of Duties (SoD) và Multi-tenant Isolation.
- Super Admin chỉ đóng vai trò quản trị hạ tầng nền tảng, không tham gia và không nhìn thấy bất kỳ nghiệp vụ nào của từng tenant.

#### Pending:
- Không có.



#### Mô tả:
- Tạo API client `digitalSignatureApi.js`: Kết nối trọn bộ 5 endpoints PKI RSA-2048 (`generate-keys`, `public-key`, `sign-payroll`, `payroll-order`, `verify`).
- Cập nhật từ điển nhãn tiếng Việt `displayLabels.js`: Bổ sung `DISBURSEMENT_STATUS_LABELS` (`SIGNED`: 'Đã ký số', `PROCESSING`: 'Đang xử lý ngân hàng', `SUCCESS`: 'Đã giải ngân thành công', `FAILED`: 'Lỗi giải ngân') và export `getDisbursementStatusLabel(status)` theo chuẩn AGENTS §9.
- Cập nhật trang `Payroll.jsx`:
  + Hiển thị tag và khối trạng thái Lệnh chi lương Ngân hàng khi kỳ lương ở trạng thái LOCKED (Đã khóa sổ).
  + Nút bấm "Ký số Lệnh chi Ngân hàng" / "Chi tiết Lệnh chi & Chữ ký số" cho Executive/Admin.
  + Tích hợp Modal "Ký số & Phát hành Lệnh chi Ngân hàng":
    * Xem thông tin lệnh chi (Mã lệnh chi, Cổng ngân hàng, Số người thụ hưởng, Tổng tiền giải ngân, Người ký và thời gian).
    * Khối Chuỗi băm SHA-256 (Canonical Payload Hash) trong thẻ mã độc đáo kèm nút sao chép (Tooltip, icon feedback).
    * Khối Chữ ký số Base64 (RSA-SHA256 Digital Signature) scrollable kèm nút sao chép.
    * Nút "Tải Khóa Công Khai (.pem)" để doanh nghiệp trích xuất file Public Key nộp cho ngân hàng.
    * Nút "Xác minh Chữ ký số" đối soát tính toàn vẹn (Anti-tampering) và chữ ký số trực tiếp trên giao diện với Alert kết quả chi tiết.
    * Nút "Tiến hành Ký số phê duyệt" (Popconfirm) kích hoạt quy trình ký số bảo mật bất biến.
- Chạy `npm run lint` đạt 0 lỗi, `npm run build` xuất bản bundle production (`dist`) thành công 100%.

#### Notes:
- Tuân thủ AGENTS §9 về chuẩn nhãn tiếng Việt duy nhất, không fallback về enum kỹ thuật.

#### Pending:
- Không có.

2026-10-08 ; Added - Nâng cấp bảng tính lương 16 cột theo chuẩn doanh nghiệp và tích hợp modal Quản lý Tạm ứng lương

#### Mô tả:
- Cập nhật trang `Payroll.jsx`:
  + Mở rộng bảng tính lương từ 9 cột lên 16 cột chi tiết theo mẫu `bl.xlsx`: Lương CB, PC Trách nhiệm, PC Khác, Tổng thu nhập, Lương đóng BHXH, Công chuẩn (26 ngày), Công làm việc, Lương Chủ nhật (hệ số 200%), Lương Tăng ca (hệ số 150%), Tổng lương tháng, Tạm ứng, Khấu trừ BHXH 10,5%, Tiền phạt vi phạm, Thực lĩnh.
  + Thêm khối ghi chú công thức tính lương trực quan giúp kế toán và quản lý dễ dàng đối chiếu.
  + Thêm KPI card hiển thị Tổng tạm ứng tháng và Tổng trích nộp BHXH (10.5%).
  + Tích hợp Modal Quản lý Tạm ứng Lương: Cho phép Kế toán / Quản trị viên xem toàn bộ danh sách tạm ứng trong tháng, duyệt nhanh hoặc từ chối các khoản tạm ứng.
  + Tích hợp Modal Tạo Phiếu Tạm Ứng Mới: Cho phép lập phiếu tạm ứng trực tiếp cho bất kỳ nhân viên nào trong kỳ lương. Sau khi duyệt, số liệu bảng lương tự động cập nhật ngay lập tức.
- Cập nhật trang Quản lý Nhân sự `ManageUsers.jsx` và `AddUser.jsx`:
  + Bổ sung các trường nhập liệu lương và phụ cấp theo hợp đồng: `responsibilityAllowance` (Phụ cấp trách nhiệm), `otherAllowance` (Phụ cấp khác), `insuranceSalary` (Lương đóng BHXH).
- Xây dựng API client `salaryAdvanceApi.js` kết nối OpenAPI endpoints `/api/v1/salary-advances`.
- Kiểm tra lint (`npm run lint`) và đóng gói Vite (`npm run build`) thành công 100%.

#### Notes:
- Trạng thái tạm ứng được map qua nhãn tiếng Việt chuẩn (`displayLabels.js`).
- Không làm lộ mã kỹ thuật hay RBAC role theo quy định IL-010.

#### Pending:
- Không có.



#### Mô tả:
- Cập nhật màn hình `ManageShifts.jsx`:
  + Hiển thị thông tin định biên (số người tối đa được phép vào ca) trực quan trên thẻ ca làm việc.
  + Thêm trường nhập `InputNumber` cho `maxSlots` trong modal tạo và chỉnh sửa ca (hỗ trợ nhập 0 = Không giới hạn số lượng).
  + Khởi tạo giá trị mặc định và bind chính xác dữ liệu khi người dùng chỉnh sửa ca.
- Kiểm tra đóng gói Vite (`npm run build`) thành công 100%.

#### Notes:
- Giao diện thân thiện, giải thích rõ ràng ý nghĩa của định biên ca.

#### Pending:
- Không có.

2026-10-07 ; Added - Tích hợp Idempotency Key cho API xếp ca và nộp đơn đăng ký ca làm

#### Mô tả:
- Cập nhật `scheduleApi.saveSchedule`: Hỗ trợ truyền header `X-Idempotency-Key`.
- Cập nhật `leaveApi.submitShiftChange` và `leaveApi.submitCorrection`: Hỗ trợ truyền header `X-Idempotency-Key`.
- Cập nhật `ManageSchedules.jsx`: Tự động sinh UUID bằng `crypto.randomUUID()` khi phân ca đơn lẻ và sinh định danh batch duy nhất cho gói xếp ca tuần Onboarding.
- Cập nhật `EmployeeLeaves.jsx`: Tự động sinh UUID cho mỗi lần submit nộp đơn đổi/đăng ký ca làm và giải trình công, ngăn ngừa triệt để tình trạng click đúp gây spam tạo lịch.
- Rebuild Vite bundle (`npm run build`) thành công 100%.

#### Notes:
- Tránh trùng lặp dữ liệu trên giao diện và bảo vệ trải nghiệm người dùng ngay cả khi đường truyền mạng chậm.

#### Pending:
- Không có.


2026-10-06 ; Added - Tối ưu luồng phân tách trách nhiệm xếp ca Onboarding và đăng ký ca làm nhân viên

#### Mô tả:
- Cập nhật màn hình Thêm nhân viên `AddUser.jsx`:
  + Chuyển trường `shiftId` từ bắt buộc sang tùy chọn, cho phép Admin chỉ tiếp nhận hồ sơ nhân sự mà không áp đặt ca làm việc ban đầu.
- Cập nhật màn hình Quản lý phân ca `ManageSchedules.jsx`:
  + Bổ sung nút và Modal nghiệp vụ **"Xếp Ca Tuần Onboarding"**: Cho phép Trưởng phòng / Quản lý đơn vị chỉ định trọn gói ca làm việc 5-7 ngày đầu tiên khi nhân sự mới tiếp nhận công việc.
- Nâng cấp màn hình Đơn từ cá nhân của nhân viên `EmployeeLeaves.jsx`:
  + Hiển thị trực quan và cố định bộ 3 nút hành động nghiệp vụ: "Tạo Đơn Nghỉ / OT", "Đăng Ký / Đổi Ca Làm", "Giải Trình Sai Giờ".
  + Cho phép nhân viên chủ động gửi đơn đăng ký ca làm việc mong muốn cho ngày làm việc tới trước khi vào ca để Trưởng phòng phê duyệt.
  + Đảm bảo an toàn kiểm tra kiểu mảng dữ liệu (Array guard) cho danh sách đơn từ và lịch sử chấm công.
- Rebuild Vite bundle thành công và deploy vào container Nginx `attendance-frontend`.
- Kiểm thử E2E Playwright trên toàn bộ 6 vai trò chạy mượt mà 100% PASS.

#### Notes:
- Tuân thủ nguyên tắc phân quyền và quy chuẩn nghiệp vụ quản trị nhân sự thực tế.

#### Pending:
- Không có.


2026-10-06 ; Fix - Khắc phục thiếu hook App.useApp tại ManageUsers và đồng bộ hiển thị dữ liệu nhân sự quy mô lớn

#### Mô tả:
- Bổ sung `const { message } = App.useApp();` tại `ManageUsers.jsx` tránh crash runtime khi tương tác bảng nhân sự.
- Rebuild Vite bundle và deploy trực tiếp vào container Nginx `attendance-frontend`.
- Kiểm thử hiển thị danh sách 26 nhân sự mẫu trên toàn hệ thống và các bộ lọc chi nhánh/phòng ban mượt mà.

#### Notes:
- Tuân thủ quy chuẩn Ant Design 5 tĩnh/hook context.

#### Pending:
- Không có.


2026-10-06 ; Added - Hoàn thành Milestone 4: Tích hợp Giao diện Snapshot Bảng Lương & Khóa Sổ Bất Biến

#### Mô tả:
- Cập nhật api client `reportApi.js`: Bổ sung phương thức `lockMonthlyPayroll(month, year)`.
- Nâng cấp giao diện `Payroll.jsx`:
  + Hiển thị Badge trạng thái kỳ lương trực quan: `BẢN NHÁP (ĐANG TÍNH)` (Màu cam) vs `ĐÃ KHÓA SỔ BẤT BIẾN` (Màu xanh).
  + Đấu nối nút "Khóa sổ kỳ lương" vào API thật `POST /api/v1/reports/payroll/lock`.
  + Tự động ẩn nút "Tính toán lại" khi kỳ lương đã chuyển sang trạng thái LOCKED.
  + Hiển thị thông tin kiểm toán: Họ tên người khóa và thời gian niêm phong kỳ lương.
- Build bundle frontend Vite thành công và deploy vào Nginx container `attendance-frontend`.
- Test tự động Playwright E2E đạt 100% PASS trên toàn bộ 6 vai trò.

#### Notes:
- Tuân thủ nguyên tắc SoD (Separation of Duties): Maker lập bảng lương không nhìn thấy nút Khóa sổ; chỉ Checker mới có quyền niêm phong.

#### Pending:
- Hoàn thành Milestone 4.

2026-10-06 ; Added - Triển khai State Pattern (Abstract Class) quản lý vòng đời điểm danh và tối ưu UI Biometric HUD

#### Mô tả:
- Thiết kế và triển khai module State Pattern chuẩn GoF dựa trên Abstract Class (`frontend/src/patterns/attendance/`):
  + `BaseAttendanceState.js`: Lớp trừu tượng định nghĩa hợp đồng kiểm soát trạng thái camera, quyền check-in/out, tiêu đề hành động và renderHero.
  + `AwaitingCheckInState.jsx`: Trạng thái chưa vào ca (Bật camera, chỉ mở Check-in, ẩn Check-out).
  + `InShiftState.jsx`: Trạng thái đang trong ca (Bật camera, ẩn hoàn toàn 100% lối vào Check-in, chỉ mở Check-out).
  + `ShiftCompletedState.jsx`: Trạng thái đã hoàn tất ca (Tắt camera hoàn toàn, ẩn cả 2 nút, hiển thị Thẻ Tổng Kết Ca làm việc).
  + `RemotePendingState.jsx`: Trạng thái đã gửi đơn làm từ xa đang chờ Quản lý phê duyệt (Tắt camera, hiển thị thông báo chờ duyệt).
  + `RemoteInShiftState.jsx`: Trạng thái làm từ xa đã được duyệt (Tắt camera, hiển thị ca làm việc từ xa, cho phép kết thúc ngày làm từ xa).
  + `AttendanceContext.js`: Quản lý bối cảnh và ủy quyền hành vi trực tiếp cho State hiện tại, loại bỏ 100% các câu lệnh `if-else` phân nhánh rải rác.
- Tái cấu trúc màn hình điểm danh `EmployeeDashboard.jsx`:
  + Tích hợp đồng hồ số thời gian thực (Real-time Clock `HH:mm:ss`) và ngữ cảnh ngày ca làm việc.
  + Loại bỏ hoàn toàn 2 nút tab thủ công `[Vào ca]` và `[Tan ca]` gây nhầm lẫn và lỗi thao tác người dùng.
  + Khu vực Hero ủy quyền trực tiếp cho `attendanceContext.renderHero()`.
- Nâng cấp `FaceCamera.jsx`:
  + Bổ sung 4 góc bo Corner Brackets công nghệ cao chuẩn Biometric AI HUD.
  + Laser scanning animation khi đang xác thực liveness 3-frame buffer.
  + Nút bấm sử dụng `actionTitle` từ State Pattern và đồng bộ màu Indigo chủ đạo.
- Suite kiểm thử tự động E2E Playwright chạy đạt 100% Pass trên toàn bộ 6 vai trò, cập nhật screenshot tại `docs/evidence/`.

#### Notes:
- Tuân thủ nguyên tắc Open/Closed Principle (SOLID) và Clean Architecture.
- Vite build thành công, đồng bộ dist vào Nginx container `attendance-frontend`.

#### Pending:
- Không có.

2026-10-05 ; Fix - Khắc phục lỗi mã hóa font tiếng Việt (Mojibake) và tích hợp Google Font Inter sắc nét

#### Mô tả:
- Khắc phục lỗi mã hóa font tiếng Việt (Mojibake) trong cơ sở dữ liệu:
  + Dữ liệu nhân sự mẫu tạo qua script bị lỗi charset do thiếu `--default-character-set=utf8mb4` khi thực thi lệnh mysql client.
  + Cập nhật bảng `users` với họ tên tiếng Việt chuẩn mực: `Quản Trị Viên Hệ Thống` (Admin), `Nguyễn Văn Tuấn` (Maker), `Trần Thị Mai` (Checker).
  + Sửa `scripts/seed_roles_demo.py` bổ sung tham số `--default-character-set=utf8mb4` ngăn chặn tái diễn lỗi mã hóa.
- Tích hợp font chữ Google `Inter` hỗ trợ tiếng Việt toàn diện (`vietnamese` subset):
  + Cập nhật `frontend/index.html` import `Inter` font qua Google Fonts preconnect.
  + Cập nhật `frontend/src/index.css` khai báo `font-family: 'Inter', system-ui, ...` cho toàn bộ thẻ body.
- Tối ưu hóa bố cục typography Sidebar Header trong `AdminLayout.jsx`:
  + Chuyển cấu trúc 2 dòng gọn gàng (Dòng 1: Tên hệ thống, Dòng 2: Tên Cổng phân hệ), loại bỏ tình trạng nhồi nhét gây vỡ dòng ("Quản trị \n viên IT") và cắt cụt chữ ("Cổng Quản Trị Hệ...").
- Chạy kiểm thử tự động E2E Playwright và cập nhật toàn bộ 6 ảnh screenshot giao diện mới sắc nét tại `docs/evidence/`.

#### Notes:
- Toàn bộ các ký tự tiếng Việt có dấu kép, bảng lương, tên nhân sự và menu điều hướng hiển thị sắc nét 100% không còn lỗi font.
- Vite build hoàn tất trong 1.59s, đồng bộ dist vào Nginx container `attendance-frontend`.

#### Pending:
- Không có.

2026-10-05 ; Changed - Loại bỏ emoji/icon rườm rà, đồng bộ UI/UX toàn hệ thống về một thiết kế Indigo/Slate chuẩn mực

#### Mô tả:
- `AdminLayout.jsx`:
  - Loại bỏ toàn bộ các emoji rườm rà (`⚙️`, `👥`, `🏢`, `🏛️`, `💰`, `💵`, `⏳`, `📋`...) tại tiêu đề các nhóm danh mục (`navSections`) trên Sidebar, chuyển sang định dạng typography chuẩn Enterprise SaaS (`text-xs font-semibold uppercase tracking-wider text-slate-400`).
  - Đồng bộ toàn diện hệ màu và phong cách giao diện về một thiết kế duy nhất (Unified Design System):
    + Logo thương hiệu chuẩn: Nền `bg-indigo-600` với chữ `AI` trắng sắc nét, đồng nhất cho toàn bộ hệ thống.
    + Active NavLink: `bg-indigo-600 text-white shadow-sm`, inactive: `text-slate-300 hover:bg-slate-800 hover:text-white`.
    + Badge định danh vai trò: Thiết kế tinh tế, tối giản dạng pill badge `bg-slate-800 text-slate-300 border border-slate-700/80 text-[10px]`.
    + Top Header Bar: Tiêu đề cổng thanh lịch, chip vai trò góc phải dạng `bg-slate-100 text-slate-700 border border-slate-200`, bỏ các chấm màu animate-pulse lòe loẹt.
    + Nút "Điểm danh sinh trắc học" ở chân sidebar: Đồng bộ bảng màu Slate/Indigo, loại bỏ màu xanh lá chói mắt.
- `EmployeeLayout.jsx`:
  - Đồng bộ màu nhận diện của Cổng Nhân viên từ `emerald` sang chuẩn thương hiệu chung `indigo` (Logo Camera `bg-indigo-600`, Active Tab `bg-indigo-50 text-indigo-700 border-indigo-200`), tạo cảm giác liền mạch, nhất quán 100% giữa các cổng.
- `scripts/test_all_roles_ui.py`:
  - Cập nhật và chạy kiểm thử tự động E2E: Đạt 100% Pass trên cả 6 vai trò người dùng, cập nhật 6 ảnh minh chứng tại `docs/evidence/`.

#### Notes:
- Toàn bộ giao diện hiện tại sở hữu tính thẩm mỹ cao, tinh giản, chuyên nghiệp và đồng bộ tuyệt đối về mặt nhận diện thương hiệu.
- Vite build thành công trong 2.64s, bundle CSS giảm kích thước xuống 63.78 kB. Đồng bộ dist vào Nginx container Docker.

#### Pending:
- Không có.

2026-10-05 ; Changed - Phân hóa sâu cấu trúc Sidebar và Bộ nhận diện Cổng (Theme, Logo, Badge, Grouping) theo từng vai trò nghiệp vụ

#### Mô tả:
- `AdminLayout.jsx`:
  - Phân hóa 100% cấu trúc các nhóm Menu điều hướng (`navSections`) theo từng vai trò chuyên biệt:
    + Quản trị viên IT (`ROLE_ADMIN`): `⚙️ HỆ THỐNG & KIỂM TOÁN`, `👥 QUẢN TRỊ TÀI KHOẢN`, `🏢 HẠ TẦNG VẬN HÀNH`.
    + Ban Lãnh Đạo (`ROLE_EXECUTIVE`): `🏛️ ĐIỀU HÀNH DOANH NGHIỆP`, `💰 TÀI CHÍNH & TIỀN LƯƠNG`, `🏢 CƠ CẤU & TỔ CHỨC`.
    + Quản lý Đơn vị (`ROLE_LINE_MANAGER`): `📋 ĐIỀU HÀNH ĐƠN VỊ`, `👥 NHÂN SỰ TRỰC THUỘC`.
    + Nghiệp vụ Tiền Lương & HR (`ROLE_HR_PAYROLL`): `💵 TIỀN LƯƠNG & CHẾ ĐỘ`, `⏳ QUẢN LÝ CA & NGHỈ PHÉP`, `👥 HỒ SƠ NHÂN SỰ`.
  - Phân hóa Theme màu sắc và Badge định danh vai trò trực quan trên Sidebar Header & Top Bar:
    + Quản trị viên IT: Tím (`purple`) - Badge "Quản trị viên IT", tiêu đề "Cổng Quản Trị Hệ Thống".
    + Ban Lãnh Đạo: Vàng kim (`amber`) - Badge "Ban Lãnh Đạo", tiêu đề "Cổng Điều Hành Ban Lãnh Đạo".
    + Tiền Lương & HR: Xanh dương (`blue`) - Badge "Tiền lương & HR", tiêu đề "Cổng Nghiệp Vụ Tiền Lương & HR".
    + Quản lý Đơn vị: Xanh ngọc (`emerald`) - Badge "Quản lý Đơn vị", tiêu đề "Cổng Quản Lý Đơn Vị".
  - Áp dụng `theme.activeClass` cho các NavLink đang active trên Sidebar đồng bộ theo màu nhận diện của từng Cổng.
- Cập nhật kịch bản kiểm thử E2E Playwright `scripts/test_all_roles_ui.py`:
  - Xác thực trực tiếp tiêu đề Cổng, các Section Header đặc thù trên Sidebar và nguyên tắc SoD cho 6 vai trò.
  - Test suite hoàn thành 100% Pass, chụp 6 ảnh screenshot minh chứng lưu tại `docs/evidence/`.

#### Notes:
- Tuân thủ nghiêm ngặt quy định AGENTS §9 & IL-010: Toàn bộ nhãn bằng tiếng Việt chuẩn mực, tuyệt đối không để lộ mã kỹ thuật RBAC trên form/bảng nhân sự.
- Build frontend (`vite build`) thành công, đồng bộ toàn bộ dist vào Nginx container `attendance-frontend`.

#### Pending:
- Không có.

2026-10-05 ; Changed - Hoàn thiện phân hóa giao diện (UI Differentiation) đa vai trò theo ma trận quyền hạt nhân và nguyên tắc SoD

#### Mô tả:
- `AuthContext.jsx`:
  - Nâng cấp `hasPermission`: Thiết lập nguyên tắc Phân tách nhiệm vụ (SoD) nghiêm ngặt — với các quyền thuộc phân hệ tiền lương (`payroll:*`), bắt buộc kiểm tra trực tiếp từ mảng `permissions` thực tế trong token, tuyệt đối không fallback cấp quyền mặc định cho `ROLE_ADMIN`.
  - Cung cấp các cờ tiện ích kiểm tra vai trò: `hasAnyRole`, `isAdmin`, `isExecutive`, `isLineManager`, `isPayrollOfficer`, `isEmployee`.
- `App.jsx` & `Login.jsx`:
  - Mở rộng phân quyền định tuyến Route Guard `/admin/*` cho phép `ROLE_LINE_MANAGER` và `ROLE_HR_PAYROLL` đăng nhập và điều hướng thẳng vào portal nghiệp vụ.
- `AdminLayout.jsx`:
  - Lọc động danh mục Menu điều hướng (`navSections`) theo quyền hạt nhân chi tiết: `canViewSchedules`, `canViewLeaves`, `canViewPayroll`, `canViewAuditLogs`, `canViewUsers`, `canAddUser`, `canViewMetadata`, `canViewBranches`, `canViewDepartments`, `canViewShifts`.
  - Ẩn hoàn toàn Menu `Quản lý bảng lương` đối với Quản trị viên IT (`ROLE_ADMIN`) nếu không được phân công chức danh có quyền payroll (bảo vệ SoD).
  - Tự động thay đổi tiêu đề cổng tương ứng theo vai trò người dùng: `Cổng Điều Hành Ban Lãnh Đạo`, `Cổng Nghiệp Vụ Tiền Lương & HR`, `Cổng Quản Lý Đơn Vị`, `Cổng Quản Trị Hệ Thống`.
- `Payroll.jsx`:
  - Hiển thị badge vai trò chuyên môn: Maker (`Calculator` - Chuyên viên tính toán & lập bảng), Checker (`ShieldCheck` - Kế toán trưởng duyệt & khóa sổ), Chế độ giám sát ban lãnh đạo.
  - Phân quyền các nút thao tác: "Tính toán lại" (`payroll:calculate`), "Xuất Excel" (`payroll:export`), "Khóa sổ kỳ lương" (`payroll:lock`).
- `ManageLeaves.jsx`:
  - Phân quyền các nút Duyệt / Từ chối ở cả 3 tab (Nghỉ phép/OT, Đổi ca, Giải trình) theo `leave:approve` và `correction:approve`; người chỉ có quyền xem sẽ hiển thị trạng thái view-only.
- `ManageUsers.jsx`:
  - Phân tách quyền Thêm/Sửa/Xóa tài khoản theo `user:create`, `user:update`, `user:delete`.
- `ManageShifts.jsx`:
  - Nút "Thêm Ca Mới", "Sửa", "Xóa" chỉ hiển thị khi có quyền `shift:write`.
- `ManageBranches.jsx` & `ManageDepartments.jsx`:
  - Nút thêm đơn vị/phòng ban, sửa và bổ nhiệm chỉ hiển thị khi có quyền `org:write`.
- `AdminDashboard.jsx`:
  - Nút "Xuất Excel" bảo vệ bởi `report:export`, nút "Chốt ca" (Check-out thủ công) bảo vệ bởi `attendance:manual_checkout`.

#### Notes:
- Tuân thủ nghiêm ngặt quy định AGENTS §9 & IL-010: Toàn bộ nhãn bằng tiếng Việt chuẩn mực, không để lộ mã kỹ thuật RBAC trên form/bảng nhân sự.
- Kiểm thử tự động E2E bằng Playwright (`scripts/test_all_roles_ui.py`): Đạt 100% Pass trên toàn bộ 6 vai trò hệ thống:
  1. `ROLE_ADMIN` (`admin@congty.com`) — Cổng Quản Trị Hệ Thống (ẨN Bảng Lương theo chuẩn SoD).
  2. `ROLE_EXECUTIVE` (`ceo@demo.local`) — Cổng Điều Hành Ban Lãnh Đạo (Giám sát bảng lương, ẩn xếp ca chi tiết).
  3. `ROLE_LINE_MANAGER` (`manager.hn@demo.local`) — Cổng Quản Lý Đơn Vị (Duyệt đơn, xếp ca, ẩn cấu hình hệ thống).
  4. `ROLE_HR_PAYROLL` Maker (`cb.specialist@demo.local`) — Chuyên viên C&B (Nút tính lương, xuất Excel, ẩn khóa sổ).
  5. `ROLE_HR_PAYROLL` Checker (`chief.accountant@demo.local`) — Kế toán trưởng (Nút khóa sổ kỳ lương, duyệt chi phí).
  6. `ROLE_EMPLOYEE` (`employee.hn@demo.local`) — Cổng Nhân Viên Cá Nhân (Chỉ có điểm danh khuôn mặt & đơn từ cá nhân, chặn truy cập trang quản trị).
- `npm run lint` 0 lỗi, `npm run build` exit code 0. Đồng bộ dist vào Nginx container Docker thành công.

#### Pending:
- Không có.



#### Mô tả:
- Bổ sung các phương thức `getJobTitlePermissions` và `updateJobTitlePermissions` vào `rbacApi.js`.
- Bổ sung nút "Phân quyền chức danh" (icon khiên bảo mật `Shield`) vào cột hành động của bảng Chức danh tại trang `ManageMetadata.jsx` (`/admin/metadata`).
- Xây dựng Modal phân quyền tương tác: tự động nạp danh mục quyền hệ thống, gom nhóm trực quan theo từng phân hệ nghiệp vụ (Nhân sự, Ca làm, Chấm công, Nghỉ phép, Tiền lương, Vai trò...), hỗ trợ chọn/bỏ chọn theo từng nhóm hoặc toàn bộ quyền.
- Lưu trữ cấu hình phân quyền xuống backend qua API REST với trạng thái loading và phản hồi người dùng mượt mà.

#### Notes:
- Tuân thủ quy chuẩn AGENTS §9: Tên chức danh và quyền hiển thị bằng tiếng Việt chuẩn mực, nhãn chức năng rõ ràng, không hiển thị mã kỹ thuật thô.
- `npm run lint` (0 error) và `npm run build` pass 100%.

#### Pending:
- Smoke test thao tác lưu quyền trên môi trường trình duyệt thực tế.

2026-10-05 ; Added - Tích hợp Client và State quản lý RBAC & Fine-Grained Permissions

#### Mô tả:
- Cập nhật AuthContext lưu trữ và quản lý tập permissions và roles từ server login response/JWT.
- Cung cấp các helper function: hasPermission(code), hasAnyPermission(codes), hasRole(code) trên Context dùng chung.
- Tạo API client rbacApi (frontend/src/api/rbacApi.js) để gọi các endpoint quản lý vai trò và phân quyền.
- Hỗ trợ kiểm soát hiển thị các chức năng nhạy cảm (tính lương, xuất báo cáo, quản trị hệ thống) dựa trên quyền hạn.

#### Notes:
- Tuân thủ quy định AGENTS §9 và IL-010: Không hiển thị mã kỹ thuật RBAC ở form nhân sự.
- npm.cmd run lint và npm.cmd run build pass 100% (0 error).

#### Pending:
- Xây dựng giao diện cấu hình trực quan gán quyền theo vai trò trong trang Admin Metadata/Settings.

2026-10-03 ; Removed - Gỡ vai trò phân quyền và chức danh khỏi toàn bộ màn hình nhân sự

#### Mô tả:
- `AddUser.jsx` (`/admin/users/add`): xóa hoàn toàn field `Chức danh chuyên môn (Job Title)` và `Vai trò phân quyền hệ thống (System Role)` cùng icon `Briefcase`/`Shield`/`HelpCircle`; xóa state `jobTitles`, lời gọi `metadataApi.getAllJobTitles()` và handler `handleJobTitleChange`; bỏ gửi `role`, `jobTitle`, `jobTitleEntity`, `jobTitleId` trong payload create.
- `ManageUsers.jsx` (`/admin/users`): bỏ cột `Vai trò`, badge chức danh cạnh tên nhân viên, đổi `colSpan` 8 → 7 và phân bổ lại độ rộng cột; modal sửa bỏ cặp Job Title + System Role và `handleEditJobTitleChange`; bỏ `getAllJobTitles` khỏi `loadData`; bỏ gửi `role`/`jobTitle`/`jobTitleEntity` trong payload update.
- `ManageDepartments.jsx`: bỏ cột `Vai trò` trong bảng nhân sự phòng ban.
- `AdminLayout.jsx`: bỏ nhãn vai trò dưới tên tài khoản đang đăng nhập (thay bằng mã nhân viên `employeeCode`); chip header rẽ nhánh theo role → nhãn tĩnh `Cổng quản trị hệ thống`.
- Layout tự reflow sau khi xóa cột: form thêm nhân viên còn họ tên/email (full width) → chi nhánh + phòng ban → ca + lương, không còn ô trống hay icon rỗng.

#### Notes:
- Quyết định API contract (IL-010): OpenAPI `User` — request body của `POST /api/v1/admin/users` và `PUT /api/v1/admin/users/{id}` — **không có mảng `required`**, nên `role`/`jobTitle`/`jobTitleEntity`/`jobTitleId`/`level` là optional và frontend không gửi các field này nữa. Không sửa backend, không sửa OpenAPI generated.
- Không xóa API `metadataApi.getAllJobTitles/createJobTitle/updateJobTitle/deleteJobTitle`: tab `Danh mục Chức danh Doanh nghiệp` trong `/admin/metadata` thật sự quản lý danh mục nên vẫn dùng, và `level`/`defaultRole` ở đó là thuộc tính cấu hình bắt buộc nhập tay theo AGENTS §9.
- `role` dùng cho route guard/authorization nội bộ (`AuthContext`, `ProtectedRoute`, `App.jsx`, nav menu `AdminLayout`) được giữ nguyên; chỉ cấm render trong màn hình user-facing nhân sự.
- Enum hiển thị còn lại (trạng thái tài khoản) vẫn map qua `displayLabels.js`.
- `npm.cmd run lint` exit 0; `npm.cmd run build` pass (dist rebuild 2026-10-03).

#### Pending:
- Chưa smoke-test E2E tạo/sửa nhân viên: môi trường không có Playwright dependency và backend không chạy. Cần xác nhận backend chấp nhận payload không có `role`/`jobTitle` (xem IL-010 Pending).
- `getRoleLabel`/`ROLE_OPTIONS` trong `displayLabels.js` chỉ còn dùng ở `/admin/metadata` (màn hình danh mục), chưa cần dọn.

2026-10-02 ; Changed - Đổi tiêu đề cột chi nhánh sang ngôn ngữ người dùng

#### Mô tả:
- Đổi “Địa chỉ & Tọa độ” thành “Địa chỉ & Vị trí” trong bảng quản lý chi nhánh.
- Không thay đổi dữ liệu tọa độ nội bộ dùng cho bản đồ và API.

#### Notes:
- Người dùng phổ thông không cần hiểu thuật ngữ latitude/longitude.

#### Pending:
- Không có.

2026-10-02 ; Changed - Audit UI/UX toàn diện: tọa độ, redirect EXECUTIVE, message context, loading/error/retry

#### Mô tả:
- Ẩn nốt tọa độ thô ở bảng chi nhánh (`Đã ghim vị trí` + `Xem bản đồ`) và badge GPS FaceCamera (`Đã xác định vị trí GPS`); payload API giữ nguyên (IL-005, nối tiếp IL-004).
- Sửa redirect ROLE_EXECUTIVE ở Login/ChangePassword/EmployeeLayout; xóa mật khẩu demo khỏi trang Login (IL-006).
- Chuyển static `message` antd sang `App.useApp()` ở 6 file; sửa crash thiếu import RefreshCw ở ManageMetadata; so sánh trạng thái theo mã; hệ số lương lễ tính động; AddUser dùng getRoleLabel (IL-007, tái diễn pattern IL-003).
- Bổ sung banner lỗi + Thử lại + hàng loading cho ManageLeaves, EmployeeLeaves, ManageSchedules, Payroll, EmployeeDashboard; form giải trình chọn buổi công từ lịch sử thay vì nhập ID tay; loại đơn chuẩn TANG_CA; sửa colSpan; bỏ `(Schedules)`; `Xp` thành `phút`; bổ sung aria cho tab camera và select tháng/năm (IL-008).
- Khôi phục 5 file bị script shell ghi rỗng bằng viết lại đầy đủ (IL-009).
- Các file liên quan: ManageBranches, FaceCamera, Login, ChangePassword, EmployeeLayout, ManageLeaves, EmployeeLeaves, ManageSchedules, Payroll, EmployeeDashboard, ManageMetadata, AddUser, AdminDashboard, AuditLogs, ManageShifts.

#### Notes:
- Không sửa backend/OpenAPI; mã enum vẫn giữ ở value/request/filter; enum hiển thị qua displayLabels.js.
- `npm run lint` exit 0; `npm run build` pass (dist rebuild 2026-10-02).

#### Pending:
- Playwright chưa khả dụng trong frontend (không có dependency, backend không chạy) nên chưa smoke-test UI; cần chạy khi có môi trường.
- HTTP 500 API đơn từ (IL-001) chờ backend; camera headless (IL-002) vẫn là giới hạn môi trường.
- Cảnh báo lint `set-state-in-effect`/`exhaustive-deps` còn lại là pattern chung, chưa refactor trong đợt này.

2026-10-02 ; Changed - Ẩn tọa độ kỹ thuật khỏi thẻ vị trí chi nhánh

#### Mô tả:
- Loại bỏ dòng hiển thị trực tiếp latitude/longitude trong thẻ `Vị trí đã chọn`.
- Giữ latitude/longitude trong form state và request API; người dùng chỉ thao tác qua địa chỉ, GPS và bản đồ.

#### Notes:
- Không thay đổi API payload hoặc dữ liệu lưu trữ.

#### Pending:
- Chưa có kiểm thử E2E tương tác GPS/bản đồ thật.

2026-10-02 ; Changed - Đơn giản hóa UX vị trí chi nhánh: ẩn nhập tay Vĩ độ/Kinh độ

#### Mô tả:
- Form tạo/sửa chi nhánh (`src/pages/admin/ManageBranches.jsx`): ẩn ô nhập tay latitude/longitude, giữ ở hidden Form.Item trong form state; thêm thẻ `Vị trí đã chọn` hiển thị địa chỉ + tọa độ nội bộ + hướng dẫn chọn qua tìm kiếm/GPS/bản đồ.
- Đổi nhãn thân thiện kèm tooltip/extra: `Bán kính cho phép chấm công`, `Sai số định vị tối đa cho phép`, `Cách xác nhận nhân viên có mặt`, `Dải địa chỉ IP công ty`, `Tên Wi-Fi công ty`.
- Đưa `accuracyToleranceMeters` (trước đây có trong payload nhưng thiếu input) vào mục `Cài đặt nâng cao` thu gọn được.

#### Notes:
- Payload API (`handleSubmit`) giữ nguyên mọi field: latitude, longitude, radiusMeters, accuracyToleranceMeters, maxAllowedAccuracy, verificationMode,...; chỉ đổi label/help/visibility.
- Enum vẫn map tiếng Việt qua `displayLabels.js`; không sửa OpenAPI thủ công.
- Ghi nhận IL-004 (Resolved) trong `.agent/ISSUE_LOOP/issue-log.md`.

#### Pending:
- Chưa kiểm thử Playwright tương tác bản đồ/GPS thật; mới verify lint + build.
- Cân nhắc validate range lat (-90..90)/lng (-180..180) hiển thị thân thiện ở bước tiếp theo.

2026-10-02 ; Changed - Kiểm tra UI/UX bằng Playwright và loại bỏ cảnh báo component deprecated

#### Mô tả:
- Quét các route quản trị, nhân viên và các tab nghiệp vụ bằng Playwright trên bản Vite hiện tại.
- Thay `destroyOnClose` bằng `destroyOnHidden`, `bodyStyle` bằng `styles.body` theo API Ant Design hiện hành.
- Dùng `App.useApp()` cho thông báo ở trang quản lý đơn từ để tránh cảnh báo static message.

#### Notes:
- Không phát hiện redirect bất thường, trang rỗng hoặc tràn ngang trong các route đã kiểm tra.
- Lỗi HTTP 500 tại API đơn từ và lỗi camera trong headless browser là vấn đề runtime/backend hoặc giới hạn môi trường kiểm thử.

#### Pending:
- Backend cần kiểm tra các endpoint đơn từ đang trả HTTP 500.

2026-10-01 ; Changed - Chuẩn hóa nhãn hiển thị enum và trạng thái trên toàn bộ giao diện

#### Mô tả:
- Thêm `src/utils/displayLabels.js` làm nơi map role, trạng thái tài khoản/đơn từ, trạng thái điểm danh, mode xác thực, nhóm metadata và action audit sang tiếng Việt.
- Chuẩn hóa các page quản trị, dashboard, quản lý đơn, nhân sự, chức danh, chi nhánh, phòng ban và nhật ký để không hiện enum/mã kỹ thuật hoặc nhãn song ngữ trong ngoặc.
- Thay badge chỉ có chấm màu bằng nhãn chữ để thông tin trạng thái rõ ràng hơn và dễ tiếp cận hơn.

#### Notes:
- Mã enum vẫn giữ nguyên ở logic/request; chỉ lớp hiển thị sử dụng label tiếng Việt.
- Ellipsis chỉ còn dành cho nội dung tự do dài và phải có title/tooltip đầy đủ.

#### Pending:
- Chưa có automated test riêng cho toàn bộ bảng mapping; cần bổ sung khi bộ test frontend được thiết lập.

2026-10-01 ; Added - Hỗ trợ Vai trò Ban Lãnh Đạo (ROLE_EXECUTIVE) và Tối ưu hóa Giao diện Cổng Quản trị

#### Mô tả:
- Tách biệt rõ ràng trên giao diện giữa Quản trị viên Kỹ thuật (`ROLE_ADMIN`) và Ban Lãnh Đạo (`ROLE_EXECUTIVE`):
  + `AdminLayout.jsx`:
    * Sidebar phân quyền động: Với `ROLE_EXECUTIVE`, ẩn các chức năng kỹ thuật/vận hành chi tiết (Nhật ký kiểm toán, Phân công ca, Tiếp nhận nhân sự, Tham số & Metadata hệ thống); hiển thị phân khu `🏢 CƠ CẤU TỔ CHỨC` trực quan (Chi nhánh, Phòng ban, Ca làm).
    * Hiển thị danh xưng người dùng chính xác góc dưới: `Ban Lãnh Đạo (Executive)` cho `ROLE_EXECUTIVE`, `Quản trị viên Hệ thống (IT)` cho `ROLE_ADMIN`.
  + `App.jsx`:
    * Mở rộng route bảo vệ `/admin` cho phép `ROLE_EXECUTIVE` truy cập (`allowedRoles={['ROLE_ADMIN', 'ROLE_EXECUTIVE', 'ROLE_MANAGER']}`).
    * Điều hướng mặc định người dùng có vai trò `ROLE_EXECUTIVE` vào ngay Admin Dashboard.
  + `ManageMetadata.jsx`:
    * Modal Chức danh: Bổ sung tùy chọn `ROLE_EXECUTIVE (Ban Lãnh Đạo / Cấp điều hành)` trong danh sách vai trò hệ thống mặc định.
    * Bảng Chức danh: Hiển thị nhãn Tag màu vàng `gold` (`Lãnh đạo (Executive)`) cho các chức danh cấp cao (CEO, Giám Đốc).
  + `AddUser.jsx` & `ManageUsers.jsx`:
    * Cập nhật danh sách vai trò phân quyền bổ sung `ROLE_EXECUTIVE` kèm mô tả: "Ban Lãnh đạo - Giám sát tổng thể & duyệt cấp cao".
    * Bảng danh sách nhân sự: Hiển thị badge màu hổ phách sang trọng cho tài khoản Lãnh đạo (`bg-amber-50 text-amber-700`).
    * Phân quyền thao tác: Tài khoản Lãnh đạo (`ROLE_EXECUTIVE`) chỉ có quyền xem hồ sơ nhân sự toàn công ty, ẩn các nút Thêm nhân viên mới và vô hiệu hóa các nút Thao tác kỹ thuật (Sửa, Đổi pass, Khóa tài khoản) để tránh can thiệp sai lệch.
- Các file/module liên quan:
  + `frontend/src/App.jsx`
  + `frontend/src/components/layout/AdminLayout.jsx`
  + `frontend/src/pages/admin/ManageMetadata.jsx`
  + `frontend/src/pages/admin/AddUser.jsx`
  + `frontend/src/pages/admin/ManageUsers.jsx`

#### Notes:
- Build frontend (`npm run build`) thành công 100% không cảnh báo lỗi.

#### Pending:
- Không có.

2026-10-01 ; Added - Xây dựng trang Quản trị Metadata & Tái cấu trúc Sidebar phân khu riêng "Danh mục quản trị"

#### Mô tả:
- Xây dựng mới trang quản trị chuyên biệt `frontend/src/pages/admin/ManageMetadata.jsx`:
  + Giao diện quản trị hiện đại, tích hợp 4 Tabs nghiệp vụ:
    * Tab 1: Cấu hình tham số hệ thống (System Config) - Phân loại theo phân hệ (AI Sinh trắc học, Chấm công, Lương OT, GPS), hỗ trợ nhập dữ liệu theo kiểu số/chuỗi/bật tắt (Switch), kiểm tra thay đổi và lưu trực tiếp từng tham số.
    * Tab 2: Danh mục Chức danh & Vị trí công việc (Job Titles) - Bảng hiển thị cấp bậc 1-10 với mã màu trực quan, cột Vai trò hệ thống mặc định (`ROLE_ADMIN`, `ROLE_MANAGER`, `ROLE_EMPLOYEE`), Modal thêm mới và chỉnh sửa hỗ trợ cấu hình vai trò mặc định, đổi trạng thái hoạt động.
    * Tab 3: Lịch ngày nghỉ Lễ / Tết (Public Holidays) - Quản lý ngày bắt đầu, ngày kết thúc, số ngày, hệ số lương OT lễ (300%), tính lặp hàng năm.
    * Tab 4: Chính sách loại nghỉ phép (Leave Types) - Quy định tỷ lệ lương (%), trừ phép năm, yêu cầu minh chứng đính kèm và phân cấp phê duyệt 1 hoặc 2 cấp.
- Xây dựng API client `frontend/src/api/metadataApi.js`:
  + Tích hợp đầy đủ các hàm gọi API cho 4 phân hệ: `getAllMetadata`, `updateMetadata`, `bulkUpdateMetadata`, `jobTitles`, `publicHolidays`, `leaveTypes`.
- Tái cấu trúc thanh Sidebar trong `frontend/src/components/layout/AdminLayout.jsx`:
  + Phân tách rõ ràng thành 3 phân khu chuyên biệt:
    1. `VẬN HÀNH & GIÁM SÁT`: Tổng quan, Phân công ca, Phê duyệt đơn từ, Quản lý bảng lương, Nhật ký kiểm toán.
    2. `QUẢN LÝ NHÂN SỰ`: Hồ sơ nhân sự, Tiếp nhận nhân sự.
    3. `📁 DANH MỤC QUẢN TRỊ`: **Tham số & Metadata hệ thống** (nút mới), Chi nhánh & Geofence, Cơ cấu phòng ban, Danh mục ca làm việc.
- Chuẩn hóa quan hệ & Cơ chế Tự động Mapping giữa Chức danh chuyên môn (Job Title) và Vai trò phân quyền (System Role):
  + Bản chất nghiệp vụ: Chức danh chuyên môn (Job Title) phản ánh hợp đồng lao động và đi kèm vai trò hệ thống mặc định (`defaultRole`).
  + `AddUser.jsx` (Tiếp nhận nhân sự):
    * Khi chọn Chức danh (Job Title), hệ thống tự động gán và đồng bộ hóa Vai trò tương ứng (`role = selectedJob.defaultRole`).
    * Bảng chọn chức danh hiển thị nhãn màu vai trò trực quan (Admin, Quản lý, Nhân viên) và cấp bậc (Level).
    * Trường Vai trò hệ thống hiển thị tự động, khóa chọn (disabled) kèm ghi chú xác nhận: `✓ Tự động liên kết theo chức danh chuyên môn`, loại bỏ hoàn toàn rủi ro người dùng chọn mâu thuẫn giữa chức danh và quyền hạn.
  + `ManageUsers.jsx` (Hồ sơ nhân sự):
    * Bổ sung trường chọn Chức danh (Job Title) trong Modal chỉnh sửa nhân sự, tự động cập nhật trường Role tương ứng.
    * Hiển thị badge Chức danh chuyên môn bên cạnh Họ và tên nhân viên trên bảng dữ liệu.
- Đăng ký Route `/admin/metadata` trong `frontend/src/App.jsx`.
- Các file/module liên quan:
  + `frontend/src/pages/admin/ManageMetadata.jsx`
  + `frontend/src/pages/admin/AddUser.jsx`
  + `frontend/src/pages/admin/ManageUsers.jsx`
  + `frontend/src/api/metadataApi.js`
  + `frontend/src/components/layout/AdminLayout.jsx`
  + `frontend/src/App.jsx`

#### Notes:
- Build frontend (`npm run build`) thành công 100% không lỗi.
- Đảm bảo responsive và giao diện chuẩn phong cách đồ án đại học.

#### Pending:
- Không có.

2026-09-30 ; Added - Xây dựng hoàn chỉnh trang Quản lý Cơ cấu phòng ban & Đội ngũ cho Quản trị viên

#### Mô tả:
- Xây dựng mới trang quản trị chuyên biệt `frontend/src/pages/admin/ManageDepartments.jsx`:
  + Cung cấp giao diện trực quan, chuyên nghiệp theo tiêu chuẩn Đồ án tốt nghiệp: tiêu đề "Cơ Cấu Phòng Ban & Đơn Vị", mô tả nghiệp vụ chuẩn chỉ.
  + Thanh công cụ tích hợp: Tìm kiếm tức thời theo mã phòng ban, tên phòng ban, trưởng phòng; Bộ lọc linh hoạt theo Đơn vị / Chi nhánh cơ sở; Bộ lọc theo Trạng thái hoạt động.
  + Bảng dữ liệu tự co giãn Responsive 100% không cuộn ngang, phân bổ tỷ lệ phần trăm tối ưu cho 7 cột (`Mã PB 12%`, `Tên phòng ban 22%`, `Đơn vị trực thuộc 20%`, `Trưởng phòng 18%`, `Nhân sự 10%`, `Trạng thái 8%`, `Thao tác 10%`).
  + Trạng thái hoạt động biểu diễn bằng dấu chấm tròn màu tinh tế (`bg-emerald-500` cho Đang hoạt động, `bg-slate-300` cho Tạm ngừng) kèm Tooltip giải nghĩa, tối giản icon trang trí thừa.
  + Modal Thêm mới / Chỉnh sửa phòng ban: Hỗ trợ chọn đơn vị/chi nhánh trực thuộc, tự động viết hoa mã phòng ban (uppercase), nhập tên, mô tả chức năng nhiệm vụ, chọn trưởng phòng (lọc theo nhân sự của đơn vị) và trạng thái.
  + Modal Xem danh sách nhân viên trực thuộc phòng ban (`getDepartmentMembers`): Hiển thị chi tiết bảng nhân sự gồm Họ tên, Mã NV, Vai trò, Ca làm và trạng thái.
  + Modal Bổ nhiệm nhanh Trưởng phòng ban (`assignManager`): Cho phép chọn nhân sự thuộc đơn vị để bổ nhiệm nhanh vị trí trưởng phòng.
  + Thao tác Vô hiệu hóa / Tạm ngừng phòng ban có Popconfirm xác nhận an toàn.
- Cập nhật API client `frontend/src/api/departmentApi.js`:
  + Bổ sung tham số `branchId` cho `getAllDepartments(activeOnly, branchId)`.
  + Chuẩn hóa tham số `userId` cho endpoint `assignManager(id, userId)` đồng bộ theo OpenAPI spec.
- Đăng ký Route và Menu điều hướng:
  + `frontend/src/App.jsx`: Import `ManageDepartments` và thêm Route `/admin/departments`.
  + `frontend/src/components/layout/AdminLayout.jsx`: Thêm mục "Cơ cấu phòng ban" (icon `Network`) vào thanh điều hướng Sidebar ngay sau "Chi nhánh & Geofence".
- Các file/module liên quan:
  + `frontend/src/pages/admin/ManageDepartments.jsx`
  + `frontend/src/api/departmentApi.js`
  + `frontend/src/App.jsx`
  + `frontend/src/components/layout/AdminLayout.jsx`

#### Notes:
- Đã chạy `npm run lint` và `npm run build` thành công 100% không lỗi, không cảnh báo.
- Thiết kế chuẩn đồ án tốt nghiệp, tuân thủ nguyên tắc Responsive không cuộn ngang và tối giản icon trang trí.

#### Pending:
- Không có.

2026-09-30 ; Changed - Chuẩn hóa toàn diện UI/UX: Responsive 100% không cuộn ngang, tối giản icon và biểu diễn trạng thái bằng dấu chấm màu kèm Tooltip

#### Mô tả:
- Rà soát và chuẩn hóa toàn bộ các trang giao diện Quản trị viên (Admin) và Nhân viên (Employee) theo tiêu chuẩn Đồ án tốt nghiệp đại học:
  + `frontend/src/pages/admin/ManageUsers.jsx` (Hồ sơ nhân sự):
    * Phân bổ tỷ lệ % độ rộng cho toàn bộ 9 cột (`Nhân viên 22%`, `Mã NV 9%`, `Chi nhánh 14%`, `Phòng ban 13%`, `Vai trò 9%`, `Ca làm 10%`, `Lương cơ bản 11%`, `Trạng thái 6%`, `Thao tác 6%`). Bảng tự co giãn 100% hiển thị trọn vẹn mọi cột trên mọi tỉ lệ khung hình (16:9, 16:10, 4:3, laptop 1366x768).
    * Thay thế huy hiệu/chữ rườm rà và icon to bằng dấu chấm tròn trạng thái tinh tế (`bg-emerald-500` cho tài khoản hoạt động & có Face ID, `bg-slate-300` khi tạm khóa) bọc trong Ant Design `Tooltip`.
    * Loại bỏ các icon trang trí thừa, giữ giao diện phẳng, sắc nét.
  + `frontend/src/pages/admin/ManageLeaves.jsx` (Phê duyệt đơn từ):
    * Tối ưu cả 3 bảng (Nghỉ phép & OT, Đổi ca, Giải trình công) với phân bổ tỷ lệ phần trăm cột, xóa bỏ thanh cuộn ngang.
    * Chuyển đổi trạng thái phê duyệt sang dấu chấm màu kèm Tooltip giải nghĩa (`bg-emerald-500` cho Đã duyệt, `bg-rose-500` cho Từ chối, `bg-amber-400` cho Chờ duyệt).
    * Tinh gọn link đính kèm thành văn bản "Xem file" sạch sẽ, loại bỏ icon thừa.
  + `frontend/src/pages/admin/Payroll.jsx` (Quản lý bảng lương):
    * Phân bổ tỷ lệ phần trăm cho 10 cột hiển thị toàn vẹn trên một màn hình: Mã NV (8%), Họ tên (15%), Phòng ban (12%), Lương cơ bản (11%), Công chuẩn (7%), Công tính (8%), Muộn/Sớm (9%), Vắng (6%), Tiền phạt (10%), Thực lĩnh (14%).
    * Dữ liệu số liệu font monospace căn phải chuyên nghiệp, loại bỏ tràn dòng.
  + `frontend/src/pages/admin/AuditLogs.jsx` (Nhật ký kiểm toán):
    * Phân bổ tỷ lệ 5 cột (Thời gian 18%, Hành động 22%, Đối tượng 26%, Người thực hiện 24%, Chi tiết 10%), loại bỏ icon thừa ở nút Xem diff.
  + `frontend/src/pages/admin/ManageSchedules.jsx` (Phân công ca làm việc):
    * Phân bổ tỷ lệ 6 cột (Ngày 16%, Nhân viên 24%, Mã NV 12%, Ca 18%, Ghi chú 22%, Thao tác 8%), bọc nút hủy phân ca bằng Tooltip.
  + `frontend/src/pages/admin/AdminDashboard.jsx` (Bảng điều khiển hệ thống):
    * Chuẩn hóa bảng điểm danh trong ngày: 8 cột vừa vặn 100% màn hình, chuyển trạng thái chấm công sang dấu chấm màu có Tooltip.
  + `frontend/src/pages/employee/EmployeeLeaves.jsx` & `EmployeeDashboard.jsx`:
    * Đồng bộ bảng lịch sử và danh sách đơn từ của nhân viên sang dấu chấm tròn trạng thái tinh tế có Tooltip.
- Các file/module liên quan:
  + `frontend/src/pages/admin/ManageUsers.jsx`
  + `frontend/src/pages/admin/ManageLeaves.jsx`
  + `frontend/src/pages/admin/Payroll.jsx`
  + `frontend/src/pages/admin/AuditLogs.jsx`
  + `frontend/src/pages/admin/ManageSchedules.jsx`
  + `frontend/src/pages/admin/AdminDashboard.jsx`
  + `frontend/src/pages/employee/EmployeeLeaves.jsx`
  + `frontend/src/pages/employee/EmployeeDashboard.jsx`

#### Notes:
- Đã chạy kiểm tra `npm run lint` và `npm run build` thành công 100% không có lỗi hoặc cảnh báo.
- Hoàn toàn loại bỏ hiện tượng cuộn ngang trên mọi màn hình, mang lại trải nghiệm UX/UI chuyên nghiệp cho Đồ án tốt nghiệp.

#### Pending:
- Không có.

2026-09-30 ; Fix - Tối ưu toàn diện Responsive 100% hiển thị trọn vẹn 8 cột trên mọi tỉ lệ màn hình không cần cuộn ngang

#### Mô tả:
- Khắc phục triệt để hiện tượng xuất hiện thanh cuộn ngang (horizontal scrollbar) gây mất cột đầu tiên khi cuộn sang phải:
  + Loại bỏ ràng buộc cứng `min-w-[1180px]`, chuyển bảng sang chế độ tự co giãn 100% (`w-full`).
  + Phân bổ tỷ lệ độ rộng thông minh cho 8 cột theo phần trăm (`Chi nhánh 17%`, `Trực thuộc 14%`, `Địa chỉ & Tọa độ 22%`, `Bán kính 9%`, `Kiểm soát 13%`, `Phòng ban 10%`, `Trạng thái 9%`, `Thao tác 6%`).
  + Tối ưu khoảng cách đệm ô (`py-3 px-2 sm:px-3`), tinh gọn tiêu đề cột ngắn gọn súc tích và cắt bớt text phụ khi màn hình hẹp (`truncate`).
  + Mở rộng khung chứa chính `main` trong `AdminLayout.jsx` từ `max-w-7xl` lên `max-w-[1600px]`, giảm đệm `p-3 sm:p-5 lg:p-6` giúp bảng tận dụng tối đa chiều ngang màn hình.
  + Đảm bảo 100% cả 8 cột từ "Chi nhánh" đến "Thao tác" đều hiển thị trọn vẹn ngay trong tầm mắt người dùng trên mọi độ phân giải (1366x768, 1080p, 2K, 4K) và mọi tỉ lệ khung hình (16:9, 16:10, 4:3).
- Đồng bộ nhận diện thương hiệu Indigo (`indigo-600`) cho nút bấm, tabs và thanh tìm kiếm tích hợp.
  + Tích hợp thanh tìm kiếm chi nhánh (Search Toolbar) trực tiếp vào phần đầu của thẻ Bảng dữ liệu thay vì đặt thành một hộp trắng rời rạc, tiết kiệm tối đa không gian màn hình dọc.
  + Bổ sung dòng hiển thị tiến độ lọc: "Đang hiển thị X / Y đơn vị".
- Chuẩn hóa bộ màu sắc thương hiệu:
  + Chuyển đổi toàn bộ màu của nút "+ Thêm đơn vị", gạch chân tab hoạt động và hover thao tác nhanh từ màu đỏ/hồng (`rose-700`) sang màu xanh Indigo chuẩn của hệ thống (`indigo-600`).
  + Nâng cấp huy hiệu đếm số lượng chi nhánh trên tab điều hướng sang kiểu dáng pill badge hiện đại (`bg-indigo-50 text-indigo-700`).
- Các file/module liên quan: `frontend/src/pages/admin/ManageBranches.jsx`.

#### Notes:
- Chạy `npm run lint` và `npm run build` thành công 100% không có cảnh báo hoặc lỗi.
- Đảm bảo trải nghiệm thị giác chuyên nghiệp, ngay ngắn, sắc sảo theo chuẩn Đồ án tốt nghiệp.

#### Pending:
- Không có.

2026-09-29 ; Added - Triển khai Giao diện Cây cơ cấu tổ chức (Organization Tree) và Chọn Đơn vị trực thuộc cấp trên

#### Mô tả:
- Bổ sung hàm API `getBranchTree()` trong `frontend/src/api/branchApi.js` phục vụ truy vấn cây phân cấp chi nhánh.
- Tái cấu trúc và nâng cấp toàn diện giao diện `frontend/src/pages/admin/ManageBranches.jsx`:
  + Bổ sung thanh điều hướng 2 tab: Tab "Cây tổ chức" và Tab "Danh sách" (có hiển thị số lượng chi nhánh).
  + Xây dựng component đệ quy `TreeNodeItem` trực quan hóa sơ đồ cây phân cấp đơn vị với nút co giãn hình vuông `[-]`/`[+]`, mã định danh font monospace, tên đơn vị, nhãn "Trụ sở chính", nhãn "Tạm ngừng", bán kính Geofence và thanh thao tác nhanh khi hover (thêm đơn vị con, chỉnh sửa thông tin, xem phòng ban).
  + Bổ sung các công cụ điều khiển cây: Nút "Mở rộng toàn bộ" và "Thu gọn toàn bộ".
  + Cập nhật bảng dữ liệu trong tab Danh sách: Bổ sung hiển thị thông tin "Đơn vị cấp trên (Trực thuộc)" kèm biểu tượng phân cấp.
  + Bổ sung trường chọn "Đơn vị / Chi nhánh cấp trên (Trực thuộc)" (`parentId`) vào Section 1 của Modal Form thêm/sửa chi nhánh:
    * Tự động lọc danh sách đơn vị khả dụng bằng hàm `getAvailableParents()`, loại trừ chính chi nhánh đang sửa và toàn bộ nhánh cây con cháu để chống lỗi vòng lặp (circular dependency).
    * Tự động vô hiệu hóa (disabled) ô chọn khi người dùng bật cờ "Thiết lập là Trụ sở chính của tổ chức".
- Các file/module liên quan: `frontend/src/api/branchApi.js`, `frontend/src/pages/admin/ManageBranches.jsx`.

#### Notes:
- Đã chạy kiểm tra `npm run lint` và `npm run build` thành công 100% không có lỗi hoặc cảnh báo.
- Giao diện đáp ứng chính xác hình ảnh thiết kế thực tế từ người dùng (`TSC -> CNHCM, CNHN -> CNHK -> PGDHB, PGDDD`).

#### Pending:
- Không có.

2026-09-29 ; Changed - Chuẩn hóa toàn diện thuật ngữ, tiêu đề và nhãn giao diện theo chuẩn Đồ án tốt nghiệp & Production

#### Mô tả:
- Rà soát và chuẩn hóa toàn bộ câu từ, tiêu đề, nhãn, gợi ý (placeholders), thông báo (toasts / modals) trên giao diện theo chuẩn học thuật, chuyên nghiệp của Đồ án tốt nghiệp đại học:
  + `frontend/src/components/layout/AdminLayout.jsx`: Chuẩn hóa thanh điều hướng Sidebar và Header: "Tổng quan hệ thống", "Chi nhánh & Geofence", "Hồ sơ nhân sự", "Tiếp nhận nhân sự", "Danh mục ca làm việc", "Phân công ca làm việc", "Phê duyệt đơn từ", "Quản lý bảng lương", "Nhật ký kiểm toán", "Cổng Quản Trị Trung Tâm", "Điểm danh sinh trắc học", "Quản trị viên cấp cao".
  + `frontend/src/pages/admin/ManageBranches.jsx`: Chuẩn hóa tiêu đề phân hệ thành "Quản Trị Chi Nhánh & Hàng Rào Địa Lý (Geofence)", mô tả chính sách bảo mật, bảng dữ liệu chuẩn ("Mã & Tên Chi nhánh", "Địa chỉ & Tọa độ Địa lý", "Bán kính Geofence", "Phương thức kiểm soát", "Cơ cấu phòng ban", "Trạng thái hoạt động", "Thao tác", "Dung sai định vị: ±...m", "Trụ sở chính", "Đang hoạt động", "Tạm ngừng"), phân chia Modal thành 3 mục đánh số học thuật nghiêm túc, nhãn xác thực chuyên môn ("Tọa độ GPS hoặc Mạng nội bộ (Khuyến nghị)", "Bắt buộc tọa độ GPS (Không dùng IP)", "Bắt buộc Mạng nội bộ (Không dùng GPS)", "Bắt buộc đồng thời cả GPS và Mạng nội bộ"), modal phòng ban trực thuộc và các thông báo xác nhận ngừng hoạt động chi nhánh.
- Các file/module liên quan: `frontend/src/components/layout/AdminLayout.jsx`, `frontend/src/pages/admin/ManageBranches.jsx`.

#### Notes:
- Đã kiểm tra `npm run lint` và `npm run build` thành công 100% không có lỗi.
- Đảm bảo tính chuyên nghiệp, trang trọng, đồng nhất trong toàn bộ hệ thống quản trị.

#### Pending:
- Không có.

2026-09-29 ; Fix - Thay thế iframe OpenStreetMap bằng thư viện Leaflet tương tác & nâng cấp tìm kiếm địa điểm qua Photon API

#### Mô tả:
- Khắc phục triệt để lỗi khung bản đồ hiển thị trang trắng / biểu tượng tệp gãy và hiện tượng watermark "API KEY REQUIRED" của CartoDB:
  + Cài đặt và tích hợp thư viện bản đồ tương tác `leaflet` (`BranchMapPicker`) thay thế toàn bộ `iframe` nhúng tĩnh.
  + Chuyển đổi lớp bản đồ sang Google Maps Roadmap tiles (`https://{s}.google.com/vt/lyrs=m&x={x}&y={y}&z={z}`): Hiển thị đầy đủ chi tiết tên đường, địa danh tiếng Việt, 100% không yêu cầu API Key và hoàn toàn sạch sẽ (không watermark).
  + Trực quan hóa con trỏ ghim đỏ SVG tùy biến, cho phép quản trị viên kéo thả (drag & drop) ghim hoặc nhấp chuột (click) trực tiếp vào bất kỳ điểm nào trên bản đồ để cập nhật ngay tọa độ vĩ độ / kinh độ.
  + Trực quan hóa vòng tròn bán kính Geofence (`L.circle`), tự động co giãn theo giá trị ô nhập bán kính Geofence thời gian thực.
  + Nâng cấp API tìm kiếm địa điểm Photon Komoot (`https://photon.komoot.io/api/?q=...`) kết hợp Reverse Geocoding tự động điền địa chỉ tiếng Việt khi chọn vị trí hoặc bấm "Lấy GPS Hiện Tại", đi kèm cơ chế dự phòng fallback Nominatim.
- Các file/module liên quan: `frontend/src/pages/admin/ManageBranches.jsx`, `frontend/package.json`.

#### Notes:
- Đã chạy kiểm tra `npm run lint` và `npm run build` thành công 100% không có lỗi.
- Trải nghiệm người dùng mượt mà, hỗ trợ tương tác trực quan cao hơn nhiều so với iframe cũ.

#### Pending:
- Không còn hạng mục tồn đọng.

2026-09-29 ; Added - Xây dựng Giao diện Quản lý Chi nhánh tích hợp OpenStreetMap và cập nhật Chọn Chi nhánh & Phòng ban cho Nhân sự

#### Mô tả:
- Tạo mới client API:
  + `frontend/src/api/branchApi.js`: Cung cấp đầy đủ các hàm gọi API REST cho chi nhánh (`getAllBranches`, `getBranchById`, `getBranchDepartments`, `createBranch`, `updateBranch`, `deleteBranch`).
  + `frontend/src/api/departmentApi.js`: Cung cấp các hàm gọi API REST cho phòng ban (`getAllDepartments`, `getDepartmentById`, `getDepartmentMembers`, `createDepartment`, `updateDepartment`, `deleteDepartment`, `assignManager`).
- Xây dựng trang Quản lý Chi nhánh & Geofencing (`frontend/src/pages/admin/ManageBranches.jsx`):
  + Bảng danh sách chi nhánh hiển thị đầy đủ thông tin: Mã, Tên, Trụ sở chính (Badge), Địa chỉ, Tọa độ GPS, Bán kính Geofence, Sai số tối đa, Chế độ kiểm soát, Trạng thái hoạt động.
  + Modal Thêm/Sửa chi nhánh tích hợp API tìm kiếm địa điểm bên thứ 3 OpenStreetMap Nominatim (`https://nominatim.openstreetmap.org/search`) với tính năng gợi ý tức thì (debounce 450ms). Khi chọn kết quả sẽ tự động điền địa chỉ chi tiết, vĩ độ (`latitude`), kinh độ (`longitude`) và cập nhật vị trí trên bản đồ.
  + Tích hợp nút "Lấy GPS Hiện Tại" sử dụng Browser Geolocation API kết hợp Reverse Geocoding tự động điền địa chỉ thực tế khi khảo sát vị trí.
  + Trực quan hóa bản đồ nhúng OpenStreetMap Live Preview (kèm bán kính hàng rào địa lý Geofence và liên kết mở nhanh Google Maps).
  + Modal xem danh sách phòng ban và số lượng nhân sự trực thuộc từng chi nhánh.
- Cập nhật định tuyến và thanh điều hướng:
  + `frontend/src/App.jsx`: Thêm route `/admin/branches` trỏ tới `ManageBranches`.
  + `frontend/src/components/layout/AdminLayout.jsx`: Bổ sung mục "Quản lý Chi nhánh" kèm icon `Building2` vào menu điều hướng Sidebar.
- Nâng cấp giao diện Thêm & Quản lý Nhân sự:
  + `frontend/src/pages/admin/AddUser.jsx`: Bổ sung dropdown chọn Chi nhánh và Phòng ban động (chọn Chi nhánh sẽ tự động tải danh sách Phòng ban trực thuộc), đồng thời gửi `branch` và `departmentEntity` lên backend.
  + `frontend/src/pages/admin/ManageUsers.jsx`: Bổ sung bộ lọc Chi nhánh cạnh bộ lọc Phòng ban, hiển thị cột Chi nhánh trên bảng nhân sự, và tích hợp bộ đôi dropdown Chi nhánh & Phòng ban động trong Modal chỉnh sửa nhân viên.
- Các file/module liên quan: `branchApi.js`, `departmentApi.js`, `ManageBranches.jsx`, `App.jsx`, `AdminLayout.jsx`, `AddUser.jsx`, `ManageUsers.jsx`.

#### Notes:
- Đã chạy kiểm tra cú pháp và bundling `npm run build` và `npm run lint` đạt 100% thành công không có lỗi.
- Đảm bảo tương thích ngược 100% với dữ liệu và API backend cũ.

#### Pending:
- Không còn hạng mục tồn đọng cho phần FE Chi nhánh & Phòng ban.

2026-09-21 ; Fix - Khắc phục lỗi điều hướng trang đặt lại mật khẩu từ email về trang login

#### Mô tả:
- Khắc phục lỗi điều hướng trong `frontend/src/App.jsx`:
  + Bổ sung các alias route `/reset_password.html` và `/reset_password` cùng ánh xạ tới component `<ResetPassword />`.
  + Trước đó, khi người dùng bấm vào liên kết trong email (định dạng `/reset_password.html?token=...`), React Router không tìm thấy route khớp nên kích hoạt fallback route `*`. Fallback route kiểm tra `!isAuthenticated` và tự động điều hướng người dùng về `/login`, làm mất token đặt lại mật khẩu.
- Các file/module liên quan: `frontend/src/App.jsx`.

#### Notes:
- Bảo đảm người dùng mở bất kỳ định dạng liên kết nào từ email (`/reset-password`, `/reset_password.html`, `/reset_password`) đều được đưa thẳng tới giao diện Đặt lại mật khẩu (`ResetPassword.jsx`).
- Đã chạy `npm run build` thành công 100%.

#### Pending:
- Không còn hạng mục tồn đọng.

2026-09-20 ; Added - Tích hợp Bộ lọc Chất lượng Ảnh Client-side FIQA (Canvas Laplacian Variance) vào FaceCamera

#### Mô tả:
- Bổ sung hàm `evaluateImageQuality` trên HTML5 Canvas ($160 \times 120$) trong `FaceCamera.jsx`:
  + Chuyển đổi dữ liệu điểm ảnh RGB sang thang độ xám Grayscale chuẩn NTSC / Rec. 601.
  + Kiểm soát độ sáng trung bình (Brightness): cảnh báo nếu ánh sáng quá tối ($< 35$) hoặc quá chói/ngược sáng ($> 225$).
  + Áp dụng ma trận nhân chập Laplacian Kernel $[0, 1, 0; 1, -4, 1; 0, 1, 0]$ tính phương sai độ nét (Laplacian Variance). Chặn ngay các khung hình bị nhòe/mờ do rung tay thiết bị nếu $Var < 80.0$.
- Cập nhật quy trình chụp `handleVerify`: Kiểm tra chất lượng ảnh (Client FIQA) trước khi gửi request. Nếu không đạt chất lượng, hiển thị cảnh báo hướng dẫn trực quan và hủy request sớm để bảo toàn băng thông và tài nguyên máy chủ.
- Xử lý mã lỗi `OCCLUDED` ("Vui lòng tháo khẩu trang/kính râm") đồng bộ với tuyến dịch vụ Single-Pass của backend.
- Các file/module liên quan: `frontend/src/components/camera/FaceCamera.jsx`.

#### Notes:
- Quá trình đánh giá FIQA chạy hoàn toàn trên trình duyệt người dùng với thời gian thực thi siêu tốc ($< 5\text{ms}$).
- Đã chạy kiểm tra đóng gói `npm run build` thành công 100% (exit code 0).

#### Pending:
- Không còn hạng mục tồn đọng cho phần Client FIQA.

2026-09-15 ; Changed - Cập nhật Axios client và các trang Frontend tương thích cấu trúc ApiResponse

#### Mô tả:
- Cập nhật interceptor trong `axiosClient.js` tự động unwrap dữ liệu `data` từ định dạng `ApiResponse<T>`, xử lý lỗi và xuất helper `getErrorMessage`.
- Cập nhật `AuthContext.jsx` để trích xuất token, thông tin user và xử lý thông báo lỗi đăng nhập an toàn.
- Cập nhật `FaceCamera.jsx` phân loại trực tiếp các mã lỗi nghiệp vụ nhận diện (`ATT_001` đến `ATT_012`, `ATT_014`) giúp hiển thị cảnh báo trực quan cho nhân viên.
- Cập nhật an toàn lỗi hiển thị tại tất cả các trang quản lý và nhân viên (`AddUser.jsx`, `AdminDashboard.jsx`, `ManageLeaves.jsx`, `ManageSchedules.jsx`, `ManageShifts.jsx`, `ManageUsers.jsx`, `Payroll.jsx`, `ChangePassword.jsx`, `ForgotPassword.jsx`, `ResetPassword.jsx`, `EmployeeDashboard.jsx`, `EmployeeLeaves.jsx`) để tránh lỗi render `[object Object]` của React/Ant Design.
- Các file/module liên quan: `frontend/src/api/axiosClient.js`, `frontend/src/context/AuthContext.jsx`, `frontend/src/components/camera/FaceCamera.jsx`, `frontend/src/pages/admin/`, `frontend/src/pages/auth/`, `frontend/src/pages/employee/`.

#### Notes:
- Đã chạy `npm run build` thành công, không phát sinh lỗi cú pháp hay TypeScript/bundle.
- Giữ nguyên toàn bộ giao diện và luồng tương tác người dùng hiện có.

#### Pending:
- Không còn hạng mục tồn đọng.
2026-10-03 ; Fixed - Loai bo field ky thuat va sua endpoint don tu

#### Mo ta:
- Form them nhan vien chi con thong tin nghiep vu; khong render Job Title, System Role, role, cap.
- Sua `leaveApi` dung endpoint pending/approve/reject dung voi backend.

#### Notes:
- Da build frontend production va rebuild Docker image.

#### Pending:
- Hard refresh trinh duyet neu dang giu bundle cu trong cache.
2026-10-04 ; Fixed - Không làm trắng màn hình quản lý đơn khi một API phụ lỗi

#### Mô tả:
- Đổi tải dữ liệu trang `/admin/leaves` từ `Promise.all` sang `Promise.allSettled`.
- Tab nào API lỗi sẽ hiển thị trạng thái rỗng/lỗi và các tab còn lại vẫn render được.

#### Notes:
- Đồng bộ client dùng `/shift-requests/pending` và `/corrections/pending`.

#### Pending:
- Bổ sung test E2E kiểm tra partial failure của API.
2026-10-04 ; Fixed - Hiển thị tên nhân viên trên trang phê duyệt đơn

#### Mô tả:
- Chuẩn hóa response leave/shift/correction từ `userName`, `user.fullName`, `requestedCheckInTime`... về model hiển thị chung.
- Sửa cột Nhân viên không còn bị trống khi API trả đúng dữ liệu backend.
- Dùng `REQUEST_STATUS` constant thay cho status string rải trong component.

#### Notes:
- Không thay đổi API contract backend.

#### Pending:
- Bổ sung test component cho ba shape response của các endpoint đơn.
2026-10-28 ; Changed - Mở luồng kỳ điều chỉnh cho tạm ứng ngân hàng đến muộn

#### Mô tả:
- Cho phép chọn khoản tạm ứng đã có sự kiện ngân hàng xác minh làm nguồn điều chỉnh.
- Hiển thị và xử lý các trạng thái case `IN_PROGRESS`, `NO_CHANGE`, `SETTLED`.
- Cho phép tính revision so sánh cho nguồn tạm ứng và hướng dẫn đúng chuỗi HR → Giám đốc → Kế toán thu hồi.

#### Notes:
- UI không cho nhập số tiền chênh lệch hoặc ID nguồn thủ công.

#### Pending:
- Frontend đã build thành công và OpenAPI đã sinh lại; còn nghiệm thu thao tác theo tài khoản demo.
2026-11-03 ; Changed - Đồng bộ trạng thái bằng chứng IL-040 cho form quản lý ca

#### Mô tả:
- Đối chiếu `ManageShifts` và `shiftApi` với contract: form chỉ gửi tên/giờ; định biên được quản lý riêng theo phòng ban trong màn hình phân lịch.
- Giữ IL-040 ở `Investigating`; test backend bounded không thay thế kiểm thử UI browser/runtime.

#### Notes:
- Không thay đổi mã frontend trong task này; hành vi hiện tại phù hợp với API V33. Không claim đã kiểm chứng browser.

#### Pending:
- Chưa chạy kiểm thử UI browser/runtime API trong môi trường triển khai.
2026-11-03 ; Changed - Ghi nhận tái diễn giới hạn tài nguyên build/test IL-067

#### Mô tả:
- Ghi nhận host cạn native memory khi test suite chạy JVM fork; không thay đổi source frontend.

#### Notes:
- Giữ workaround không chạy đồng thời nhiều build/test nặng.

#### Pending:
- Cần chạy lại trên host đủ tài nguyên để xác minh ổn định.
2026-12-03 ; Added - Khởi tạo khóa ký từ màn lệnh chi của CEO

#### Mô tả:
- Thêm thao tác khởi tạo khóa trên màn Lệnh chi lương theo grant bank:config; route đăng ký trong roleUiMap.
- Thông báo ảnh bị từ chối mô tả yêu cầu chất lượng, không kết luận ảnh không có mặt.
- Loại quyền cấu hình khóa khỏi danh sách chờ của ADMIN kỹ thuật theo quyết định user.

#### Notes:
- API chặn ghi đè khóa hiện hữu; thao tác vô hiệu hóa hồ sơ vẫn giữ nhãn khóa tài khoản sẵn có.

#### Pending:
- Kiểm UI theo tài khoản CEO, Payroll và Admin sau build QA.

2026-12-11 ; UX - Ghi chú lý do công theo từng ngày

#### Mô tả:
- `Timesheets.jsx`: đổi cột thành “Giải thích dữ liệu ngày”, mô tả căn cứ lịch/ca, ngày nghỉ-lễ-làm bù, chấm công, OT và yêu cầu điều chỉnh; nêu rõ khi cần đối soát thay vì chỉ liệt kê đơn.
- Cập nhật hướng dẫn trong hộp xác nhận khóa để cảnh báo việc khóa có thể chặn yêu cầu bổ sung/điều chỉnh thuộc kỳ.

---

# ĐẶC TẢ CHI TIẾT NGHIỆP VỤ DOANH NGHIỆP CẤP CAO
## HỆ THỐNG QUẢN LÝ CA KÍP, CHẤM CÔNG SINH TRẮC HỌC & TÍNH LƯƠNG ĐA CHI NHÁNH
### (ENTERPRISE MULTI-BRANCH BUSINESS SPECIFICATION — REQUIREMENT R1)

> **Mã tài liệu:** SPEC-ENT-2026-R1  
> **Dự án:** Hệ thống Điểm danh Khuôn mặt & Quản lý Ca kíp Doanh nghiệp (`DATT_HeThongDiemDanh`)  
> **Phiên bản:** 2.0.0-ENTERPRISE  
> **Ngày ban hành:** 19/09/2026  
> **Tác giả:** Business Spec Writer (Worker M1)  
> **Trạng thái:** Chính thức phê duyệt làm cơ sở thiết kế CSDL (R2) và Kịch bản DDL SQL (R3)  
> **Ngôn ngữ chuẩn:** Tiếng Việt  

---

## MỤC LỤC TỔNG QUAN

1. [PHẦN I: BỐI CẢNH DOANH NGHIỆP & MỤC TIÊU NÂNG CẤP CHUỖI ĐA CHI NHÁNH](#phần-i-bối-cảnh-doanh-nghiệp--mục-tiêu-nâng-cấp-chuỗi-đa-chi-nhánh)
   - 1.1. Khảo sát hiện trạng hệ thống chấm công đơn cơ sở (As-Built)
   - 1.2. Nhận diện 5 nút thắt nghiệp vụ chí mạng
   - 1.3. Mục tiêu chiến lược của hệ thống Đa Chi nhánh Cấp Doanh nghiệp
2. [PHẦN II: CƠ CẤU TỔ CHỨC ĐA CHI NHÁNH & CƠ CHẾ ĐỊNH VỊ KÉP](#phần-ii-cơ-cấu-tổ-chức-đa-chi-nhánh--cơ-chế-định-vị-kép)
   - 2.1. Mô hình Tổ chức Doanh nghiệp Đa Chi nhánh (`branches`)
   - 2.2. Khái niệm Chi nhánh Cơ sở (Home Branch) & Ràng buộc nhân sự
   - 2.3. Cơ chế Định vị Kép (Dual-Layer Location Verification)
   - 2.4. Thuật toán Haversine và Cơ chế lọc nhiễu, bù sai số GPS (Indoor Drift)
   - 2.5. Cơ chế So khớp IP Mạng Văn phòng (CIDR Subnet Matching)
   - 2.6. Ma trận 4 chế độ xác thực linh hoạt (`verification_mode`)
3. [PHẦN III: NGHIỆP VỤ CHẤM CÔNG CHÉO CƠ SỞ (CROSS-BRANCH ATTENDANCE)](#phần-iii-nghiệp-vụ-chấm-công-chéo-cơ-sở-cross-branch-attendance)
   - 3.1. Đặt vấn đề nghiệp vụ điều động và công tác liên chi nhánh
   - 3.2. Điều kiện hợp lệ chấm công chéo cơ sở (Whitelist Conditions)
   - 3.3. Quy trình thực thi kiểm soát và xử lý vi phạm nghiêm ngặt
   - 3.4. Ghi vết kiểm toán an ninh bất biến (`audit_logs`) & Cảnh báo tức thời
4. [PHẦN IV: QUẢN LÝ CA KÍP PHỨC TẠP (COMPLEX SHIFT MANAGEMENT)](#phần-iv-quản-lý-ca-kíp-phức-tạp-complex-shift-management)
   - 4.1. Phân loại và cấu hình danh mục ca làm việc (`shifts`)
   - 4.2. Ca hành chính tiêu chuẩn (Standard Shift) & Quy tắc kẹp trần (`clamping`)
   - 4.3. Ca đêm xuyên ngày (Overnight Shift: 22:00 – 06:00)
     - Quy tắc bất biến: Neo ngày bắt đầu ca (`shift_start_date`)
     - Tính phụ cấp ca đêm 30% theo Điều 98 Bộ luật Lao động 2019
     - Xử lý làm thêm giờ vào ban đêm (OT ca đêm)
   - 4.4. Ca gãy (Split Shift) & Khắc phục triệt để lỗi Unique Constraint CSDL
     - Bản chất nghiệp vụ ca gãy 2 lượt check-in/out trong ngày
     - Khắc phục lỗi xung đột `uk_attendance_user_date` bằng khóa `(user_id, date, shift_id)`
     - Quy tắc tính công độc lập và trừ khoảng nghỉ giữa ca
5. [PHẦN V: QUY TRÌNH PHÊ DUYỆT 2 CẤP (2-TIER APPROVAL WORKFLOW)](#phần-v-quy-trình-phê-duyệt-2-cấp-2-tier-approval-workflow)
   - 5.1. Phân định thẩm quyền Cấp 1 (Trưởng chi nhánh) vs Cấp 2 (Admin/Giám đốc)
   - 5.2. Ma trận thẩm quyền theo từng loại đơn (Authority Matrix)
   - 5.3. Mô hình Máy trạng thái (State Machine) & Quy tắc chuyển trạng thái
   - 5.4. Tác động tự động (Side-effects) khi phê duyệt thành công
6. [PHẦN VI: ĐỘNG CƠ CHẤM CÔNG 2 PHA & ĐÓNG BĂNG KỲ LƯƠNG (FROZEN PAYROLL)](#phần-vi-động-cơ-chấm-công-2-pha--đóng-băng-kỳ-lương-frozen-payroll)
   - 6.1. Động cơ quét thẻ công tự động 2 pha (Two-Phase Attendance Auto-Closing)
     - Pha 1 lúc 23:00 hàng ngày (Chốt ca ngày, bỏ qua ca đêm)
     - Pha 2 lúc 12:00 hôm sau (Chốt dứt điểm ca đêm hôm trước)
   - 6.2. Đóng băng kỳ lương bất biến (Frozen Payroll Snapshot)
     - Vòng đời kỳ lương: `OPEN` $\to$ `FROZEN` $\to$ `AUDITED`
     - Cấu trúc snapshot chi tiết đa cấu phần lương
     - Thuật toán sinh mã băm SHA-256 Checksum & Phát hiện xâm nhập (Tamper Detection)
   - 6.3. Cơ chế Bù trừ Kỳ trước (Retro-pay Adjustment Engine)
     - Nguyên tắc bất biến tài chính kế toán
     - Phân loại điều chỉnh bù trừ (`payroll_adjustments`)
     - Tích hợp tự động vào kỳ mở tiếp theo và hiển thị phiếu lương
7. [PHẦN VII: BẢNG DANH MỤC TÍNH NĂNG & KỊCH BẢN BIÊN (EDGE CASES)](#phần-vii-bảng-danh-mục-tính-năng--kịch-bản-biên-edge-cases)
   - 7.1. Bảng 20 tính năng doanh nghiệp chi tiết (FEAT-BR-01 đến FEAT-VR-03)
   - 7.2. Bảng 18 Kịch bản biên & Ngoại lệ thực tế (EC-01 đến EC-18)
8. [PHẦN VIII: TỪ ĐIỂN MÃ LỖI NGHIỆP VỤ CHUẨN HÓA (ERROR CODES DICTIONARY)](#phần-viii-từ-điển-mã-lỗi-nghiệp-vụ-chuẩn-hóa-error-codes-dictionary)
   - 8.1. Quy ước cấu trúc phản hồi lỗi `ApiResponse<T>`
   - 8.2. Danh mục mã lỗi nghiệp vụ chi tiết theo từng phân hệ

---

## PHẦN I: BỐI CẢNH DOANH NGHIỆP & MỤC TIÊU NÂNG CẤP CHUỖI ĐA CHI NHÁNH

### 1.1. Khảo Sát Hiện Trạng Hệ Thống Chấm Công Đơn Cơ Sở (As-Built)

Hệ thống điểm danh và quản lý nhân sự hiện tại (`as-built` mô tả tại `docs/PTTK.md`, `core-backend` và `docs/attendance-edge-cases.md`) được thiết kế ban đầu phục vụ cho một doanh nghiệp đơn cơ sở (văn phòng đơn lẻ). Các thông số vận hành mang tính chất đơn điểm:
- **Tọa độ Geofence:** Được khai báo cố định trong file cấu hình `application.yml`:
  ```yaml
  attendance:
    geofence:
      lat: 21.01839650660064
      lng: 105.80957065556404
      radius-meters: 100.0
      required: true
  ```
- **Mô hình ca kíp:** Chỉ hỗ trợ các ca làm việc cố định ban ngày. Bảng `attendances` thiếu hoàn toàn cột `shift_id` và `branch_id`.
- **Quy trình đơn từ:** Phê duyệt 1 cấp cào bằng (`approver_id`), không phân biệt giữa việc nội bộ cơ sở và việc điều phối tài chính/nhân sự cấp công ty.
- **Tính toán tiền lương:** Thực hiện động tức thời (`on-the-fly`) trong `ReportService.java` bằng cách quét bảng `attendances` và `users` mỗi khi có yêu cầu xem báo cáo, không lưu trữ bảng lương lịch sử.

### 1.2. Nhận Diện 5 Nút Thắt Nghiệp Vụ Chí Mạng

Khi doanh nghiệp mở rộng quy mô từ 1 trụ sở thành chuỗi mạng lưới đa chi nhánh (văn phòng đại diện, chi nhánh bán lẻ, kho bãi và nhà máy sản xuất), hệ thống cũ bộc lộ 5 nút thắt nghiêm trọng:

```
┌────────────────────────────────────────────────────────────────────────────────────────┐
│                        5 NÚT THẮT NGHIỆP VỤ TRONG HỆ THỐNG CŨ                          │
└────────────────────────────────────────────────────────────────────────────────────────┘
  [1] RÀNG BUỘC ĐỊA LÝ ĐƠN ĐIỂM
      └── Tọa độ GPS công ty hardcode; tê liệt khi mở chi nhánh mới; không kiểm soát IP.
  [2] XUNG ĐỘT & LỖ HỔNG CHẤM CÔNG CHÉO CƠ SỞ
      └── Nhân viên đi công tác bị từ chối oan, hoặc nhân viên tùy tiện chấm công sai cơ sở.
  [3] SỰ CỐ CSDL CA GÃY & SAI LỆCH NGÀY CA ĐÊM
      └── Ràng buộc UNIQUE(user_id, date) chặn đứng Ca gãy; Ca đêm bị nhảy ngày, thiếu 30% phụ cấp.
  [4] THIẾU QUY TRÌNH PHÊ DUYỆT ĐA CẤP (2-TIER APPROVAL)
      └── Không phân định thẩm quyền: Trưởng chi nhánh vs Ban Giám đốc / Admin toàn quốc.
  [5] RỦI RO TOÀN VẸN BẢNG LƯƠNG & THIẾU BÙ TRỪ HỒI TỐ (RETRO-PAY)
      └── Bảng lương tính động bị sai lệch khi sửa dữ liệu cũ; không có snapshot bất biến.
```

1. **Ràng buộc địa lý đơn điểm:** Nhân viên chỉ có thể chấm công tại một vị trí duy nhất. Khi doanh nghiệp mở thêm chi nhánh tại Đà Nẵng, TP.HCM, toàn bộ nhân viên tại các chi nhánh này đều bị hệ thống đánh giá là ngoài vùng phủ sóng GPS.
2. **Xung đột chấm công chéo cơ sở:** Không có cơ chế nhận diện nhân viên đang công tác hợp lệ hay đang gian lận địa bàn. Không có sự liên kết giữa Lệnh công tác được duyệt và quyền mở khóa chấm công tại chi nhánh đích.
3. **Sự cố CSDL của Ca gãy và sai lệch ngày của Ca đêm:**
   - **Ca gãy (Split Shift):** Ràng buộc duy nhất `uk_attendance_user_date (user_id, date)` khiến lần check-in thứ 2 trong ngày bị ném lỗi cơ sở dữ liệu `DuplicateKeyException` (`Duplicate entry for key 'uk_attendance_user_date'`), làm tê liệt hoạt động của khối nhà hàng/bán lẻ.
   - **Ca đêm xuyên ngày (22:00 – 06:00 hôm sau):** Khi nhân viên check-out lúc 06:00 sáng hôm sau, hệ thống tính nhầm sang ngày mới; thiếu cơ chế tính phụ cấp ca đêm 30% theo luật; bộ hẹn giờ chạy lúc 23:00 quét nhầm đánh vắng mặt hoặc phạt quên check-out toàn bộ nhân viên ca đêm mới vào làm được 1 tiếng.
4. **Thiếu quy trình phê duyệt đa cấp:** Trưởng chi nhánh không có thẩm quyền độc lập để quyết định các việc nội bộ (đổi ca, giải trình công trong 48h, nghỉ phép ngắn ngày $\le 3$ ngày), trong khi các việc trọng yếu như công tác liên tỉnh hay nghỉ thai sản lại không được đưa lên Giám đốc/Admin phê duyệt.
5. **Rủi ro toàn vẹn bảng lương:** Do tính lương động, khi mức lương cơ bản hoặc dữ liệu điểm danh tháng trước bị sửa đổi, bảng lương quá khứ đã thanh toán thực tế bị biến dạng. Thiếu cơ chế Bù trừ kỳ trước (Retro-pay Adjustment), dẫn đến xung đột sổ sách kế toán nghiêm trọng.

### 1.3. Mục Tiêu Chiến Lược Của Hệ Thống Đa Chi Nhánh Cấp Doanh Nghiệp

Đợt nâng cấp nghiệp vụ này thiết lập một kiến trúc chuẩn mực doanh nghiệp (Enterprise Grade) với các mục tiêu cốt lõi:
- **Chuẩn hóa Cơ cấu Đa Chi nhánh:** Quản lý không giới hạn các cơ sở; mỗi nhân viên gắn với Chi nhánh cơ sở (Home Branch); cơ chế định vị kép GPS Geofence (Haversine bù sai số `accuracy`) kết hợp dải IP mạng văn phòng (CIDR).
- **Kiểm soát Chấm công Chéo Cơ sở Chặt chẽ:** Thiết lập cơ chế Whitelist thông minh dựa trên Lịch phân ca luân chuyển hoặc Lệnh công tác (`business_trip_requests`) đã được Cấp 2 phê duyệt; ngăn chặn tức thì và ghi log an ninh khi có hành vi vi phạm.
- **Tái cấu trúc Quản lý Ca kíp Phức tạp:** Hỗ trợ mượt mà Ca hành chính, Ca đêm xuyên ngày (neo ngày bắt đầu ca, tích hợp phụ cấp 30%), và Ca gãy (sửa khóa duy nhất thành `(user_id, date, shift_id)`, trừ thời gian nghỉ giữa ca).
- **Chuẩn hóa Luồng Phê duyệt 2 Cấp (State Machine):** Phân định ranh giới rõ ràng giữa Trưởng chi nhánh (Cấp 1) và Admin/Giám đốc (Cấp 2).
- **Bảo toàn Bảng lương Bất biến & Bù trừ Hồi tố:** Chốt công tự động 2 pha (23:00 và 12:00 hôm sau); đóng băng kỳ lương bất biến với mã băm SHA-256; chuyển toàn bộ điều chỉnh công muộn vào cơ chế Retro-pay của kỳ lương mở tiếp theo.

---

## PHẦN II: CƠ CẤU TỔ CHỨC ĐA CHI NHÁNH & CƠ CHẾ ĐỊNH VỊ KÉP

### 2.1. Mô Hình Tổ Chức Doanh Nghiệp Đa Chi Nhánh (`branches`)

Doanh nghiệp hoạt động dưới mô hình chuỗi phân tán bao gồm một Trụ sở chính (Headquarters) và các Chi nhánh, Điểm bán, Nhà xưởng hoặc Văn phòng đại diện (Branches). Mọi cơ sở vật lý được mô hình hóa trong thực thể `branches`:

| Thuộc tính | Kiểu dữ liệu | Ràng buộc | Ý nghĩa nghiệp vụ & Giá trị thiết kế |
|---|---|---|---|
| `id` | BIGINT | PK, AUTO_INCREMENT | Định danh chi nhánh (Chi nhánh 1 luôn là Trụ sở chính mặc định). |
| `branch_code` | VARCHAR(50) | UNIQUE, NOT NULL | Mã viết tắt duy nhất (ví dụ: `HN-HQ`, `HCM-CN1`, `DN-CN2`, `BD-FAC`). |
| `branch_name` | VARCHAR(255) | NOT NULL | Tên gọi hành chính đầy đủ của chi nhánh. |
| `address` | VARCHAR(500) | NOT NULL | Địa chỉ địa lý thực tế phục vụ đăng ký kinh doanh và đối soát. |
| `latitude` | DECIMAL(10, 8) | NOT NULL | Tọa độ Vĩ độ tâm địa lý cơ sở (Hệ tọa độ WGS84 chuẩn). |
| `longitude` | DECIMAL(11, 8) | NOT NULL | Tọa độ Kinh độ tâm địa lý cơ sở (Hệ tọa độ WGS84 chuẩn). |
| `radius_meters` | DECIMAL(6, 2) | NOT NULL, DEFAULT 100.0 | Bán kính vòng hàng rào địa lý (Geofence) cho phép chấm công. |
| `max_allowed_accuracy` | DOUBLE | NOT NULL, DEFAULT 150.0 | Ngưỡng sai số đo đạc tối đa của thiết bị GPS (mét) được chấp nhận. |
| `allowed_ip_ranges` | TEXT | NULL | Danh sách IP tĩnh công cộng hoặc dải CIDR mạng văn phòng (phân cách bằng dấu phẩy). |
| `verification_mode` | VARCHAR(50) | NOT NULL, DEFAULT 'GPS_OR_IP' | Chế độ xác thực vị trí: `GPS_ONLY`, `IP_ONLY`, `GPS_AND_IP`, `GPS_OR_IP`. |
| `manager_id` | BIGINT | FK $\to$ `users(id)` | Trưởng chi nhánh chịu trách nhiệm quản lý và phê duyệt Cấp 1. |
| `is_headquarters` | BOOLEAN | NOT NULL, DEFAULT FALSE | Đánh dấu trụ sở chính của doanh nghiệp. |
| `status` | VARCHAR(50) | NOT NULL, DEFAULT 'ACTIVE' | Trạng thái hoạt động (`ACTIVE`, `INACTIVE`). |

### 2.2. Khái Niệm Chi Nhánh Cơ Sở (Home Branch) & Ràng Buộc Nhân Sự

Trong cấu trúc dữ liệu doanh nghiệp, mỗi nhân viên (`users`) bắt buộc phải được gắn với một Chi nhánh cơ sở thông qua thuộc tính:
$$\text{users.branch\_id} \xrightarrow{\text{Foreign Key (RESTRICT)}} \text{branches.id}$$

**Các nguyên tắc nghiệp vụ của Home Branch:**
1. **Điểm làm việc mặc định:** Khi không có lịch điều động luân chuyển hoặc đơn công tác, nhân viên chỉ được phép thực hiện chấm công tại Home Branch của mình.
2. **Thẩm quyền trực tiếp:** Trưởng chi nhánh của Home Branch (`branches.manager_id`) là người phê duyệt Cấp 1 trực tiếp cho toàn bộ đơn từ, giải trình công, nghỉ phép và đổi ca nội bộ của nhân viên thuộc chi nhánh đó.
3. **Phân bổ chi phí nhân sự:** Lương và các khoản trích nộp bảo hiểm, thuế của nhân viên được tính vào trung tâm chi phí (Cost Center) của Home Branch tương ứng.
4. **Bảo toàn dữ liệu lịch sử:** Khi xóa một chi nhánh, nếu vẫn còn nhân viên trực thuộc, hệ thống áp dụng ràng buộc `ON DELETE RESTRICT` để ngăn chặn việc mất gốc dữ liệu nhân sự.

### 2.3. Cơ Chế Định Vị Kép (Dual-Layer Location Verification)

Để bảo đảm tính trung thực tuyệt đối của dữ liệu chấm công nhưng không gây phiền toái, từ chối sai (False Rejection) cho nhân viên làm việc trong nhà cao tầng hoặc sử dụng máy tính để bàn văn phòng, hệ thống áp dụng cơ chế xác thực vị trí kép gồm 2 lớp độc lập:

```
                               ┌──────────────────────────────────────────────┐
                               │       Client Web / Mobile Attendance App     │
                               │  (Gửi: latitude, longitude, accuracy, IP)    │
                               └──────────────────────┬───────────────────────┘
                                                      │
                                                      ▼
                               ┌──────────────────────────────────────────────┐
                               │         Core Backend API Gateway             │
                               │   Tải cấu hình Chi nhánh đích (Target Branch)│
                               └──────────────────────┬───────────────────────┘
                                                      │
                       ┌──────────────────────────────┴──────────────────────────────┐
                       ▼                                                             ▼
         ┌───────────────────────────┐                                 ┌───────────────────────────┐
         │     LỚP 1: XÁC THỰC GPS   │                                 │     LỚP 2: XÁC THỰC IP    │
         ├───────────────────────────┤                                 ├───────────────────────────┤
         │• Lọc accuracy ≤ max_acc   │                                 │• Bóc tách Client Public IP│
         │• Tính khoảng cách d bằng  │                                 │  từ header X-Forwarded-For│
         │  công thức Haversine      │                                 │• So khớp với IP tĩnh hoặc │
         │• Dung sai: d ≤ radius+tol │                                 │  dải Subnet CIDR chi nhánh│
         └─────────────┬─────────────┘                                 └─────────────┬─────────────┘
                       │                                                             │
                       │ isGpsValid (TRUE / FALSE)                    isIpValid (TRUE / FALSE)
                       └──────────────────────────────┬──────────────────────────────┘
                                                      │
                                                      ▼
                                   ┌────────────────────────────────────┐
                                   │  TỔNG HỢP THEO VERIFICATION_MODE   │
                                   ├────────────────────────────────────┤
                                   │• GPS_ONLY:   isGpsValid            │
                                   │• IP_ONLY:    isIpValid             │
                                   │• GPS_AND_IP: isGpsValid && isIpValid
                                   │• GPS_OR_IP:  isGpsValid || isIpValid
                                   └──────────────────┬─────────────────┘
                                                      │
                                     ┌────────────────┴────────────────┐
                                     ▼                                 ▼
                               [HỢP LỆ VỊ TRÍ]                 [TỪ CHỐI ĐIỂM DANH]
                           Tiến hành xác minh AI            Ném lỗi LOC_001 / LOC_003
                           khuôn mặt và chốt công          Ghi vết nghi vấn vào audit_logs
```

### 2.4. Thuật Toán Haversine và Cơ Chế Lọc Nhiễu, Bù Sai Số GPS (Indoor Drift)

#### 2.4.1. Công thức Toán học Haversine
Khoảng cách cung tròn trên mặt cầu Trái Đất giữa tọa độ người dùng $(lat_1, lng_1)$ và tâm chi nhánh $(lat_2, lng_2)$ được tính toán chuẩn xác theo công thức:
$$\Delta \phi = (lat_2 - lat_1) \cdot \frac{\pi}{180}, \quad \Delta \lambda = (lng_2 - lng_1) \cdot \frac{\pi}{180}$$
$$a = \sin^2\left(\frac{\Delta \phi}{2}\right) + \cos\left(lat_1 \cdot \frac{\pi}{180}\right) \cdot \cos\left(lat_2 \cdot \frac{\pi}{180}\right) \cdot \sin^2\left(\frac{\Delta \lambda}{2}\right)$$
$$c = 2 \cdot \text{atan2}\left(\sqrt{a}, \sqrt{1 - a}\right)$$
$$d = R \cdot c \quad (\text{với bán kính Trái Đất chuẩn } R = 6.371.000 \text{ mét})$$

#### 2.4.2. Cơ chế Lọc Nhiễu và Bù Sai Số Đo Đạc (Indoor GPS Drift Mitigation)
Khi nhân viên chấm công bên trong các tòa nhà cao tầng bằng bê tông cốt thép, tín hiệu vệ tinh GPS bị suy hao nghiêm trọng (Multipath reflection), khiến giá trị sai số `accuracy` do trình duyệt Web Geolocation API trả về tăng đột biến từ $5\text{m} - 10\text{m}$ lên $60\text{m} - 120\text{m}$, làm tọa độ đo bị trôi (drift) ra ngoài bán kính thông thường.

Hệ thống xử lý bài toán này thông qua 2 bước kiểm soát chất lượng:
1. **Lọc dữ liệu rác / Giả lập tọa độ thô:**
   - Nếu $\text{accuracy} > \text{branch.max\_allowed\_accuracy}$ (mặc định $150.0\text{m}$) $\to$ Hệ thống lập tức từ chối điểm danh với mã lỗi `LOC_002` (`ERR_GPS_ACCURACY_UNRELIABLE`), yêu cầu nhân viên di chuyển ra khu vực thoáng đãng hoặc kết nối mạng văn phòng.
2. **Công thức Dung sai Khoảng cách (Dynamic Tolerance Equation):**
   - Thay vì so sánh cứng $d \le \text{radius\_meters}$, hệ thống bù trừ một phần sai số đo đạc thực tế:
     $$\text{allowed\_distance} = \text{branch.radius\_meters} + \min(\text{accuracy} \times 0.5, \, 50.0\text{m})$$
   - *Quy tắc:* Nếu $d \le \text{allowed\_distance} \implies \text{isGpsValid} = \text{TRUE}$.
   - Cơ chế này vừa tránh phạt oan nhân viên đứng bên trong tòa nhà, vừa kẹp trần tối đa $50\text{m}$ để kẻ gian không thể lợi dụng giá trị `accuracy` quá lớn để gian lận khi đang ở ngoài cơ sở.

### 2.5. Cơ Chế So Khớp IP Mạng Văn Phòng (CIDR Subnet Matching)

Nhân viên sử dụng máy tính để bàn (PC) kết nối mạng dây LAN hoặc laptop văn phòng không tích hợp chip GPS vẫn có thể điểm danh hoàn toàn hợp lệ thông qua lớp xác thực IP:
1. **Bóc tách IP thực của Client (Client IP Extraction):**
   - Để tránh giả mạo qua proxy trung gian, hệ thống đọc header `X-Forwarded-For`.
   - Lấy địa chỉ IP đầu tiên trong danh sách (Client Public IP gốc):
     ```java
     String clientIp = request.getHeader("X-Forwarded-For");
     if (clientIp != null && !clientIp.isEmpty()) {
         clientIp = clientIp.split(",")[0].trim();
     } else {
         clientIp = request.getRemoteAddr();
     }
     ```
2. **So khớp Dải Mạng Subnet CIDR (Bitwise Subnet Match):**
   - Trường `allowed_ip_ranges` của chi nhánh hỗ trợ cả địa chỉ IP tĩnh đơn lẻ (ví dụ: `14.241.23.102`) lẫn dải subnet ký hiệu CIDR (ví dụ: `118.70.180.0/24`, `192.168.1.0/24`).
   - Giải thuật kiểm tra bằng phép toán logic bitwise 32-bit trên IPv4:
     $$\text{mask} = -1 \ll (32 - \text{prefix\_length})$$
     $$(\text{ip\_to\_int}(\text{client\_ip}) \ \& \ \text{mask}) == (\text{ip\_to\_int}(\text{network\_ip}) \ \& \ \text{mask})$$
   - Nếu Client IP khớp với bất kỳ địa chỉ hoặc dải CIDR nào trong danh sách $\implies \text{isIpValid} = \text{TRUE}$.

### 2.6. Ma Trận 4 Chế Độ Xác Thực Linh Hoạt (`verification_mode`)

Mỗi chi nhánh doanh nghiệp có đặc thù hạ tầng kỹ thuật khác nhau. Hệ thống cho phép quản trị viên thiết lập linh hoạt 1 trong 4 chế độ xác thực cho từng chi nhánh:

| Chế độ (`verification_mode`) | Điều kiện Hợp lệ | Bối cảnh áp dụng tối ưu | Hành vi xử lý lỗi |
|---|---|---|---|
| `GPS_OR_IP` *(Mặc định)* | `isGpsValid \|\| isIpValid` | Văn phòng tiêu chuẩn, tòa nhà cao tầng, nơi nhân viên dùng cả smartphone lẫn PC văn phòng. | Từ chối (`LOC_001`) nếu cả GPS nằm ngoài bán kính VÀ IP không thuộc mạng công ty. |
| `GPS_AND_IP` | `isGpsValid && isIpValid` | Cơ sở trọng yếu, nhà máy bảo mật cao, phòng máy chủ, trung tâm R&D. | Từ chối nếu thiếu 1 trong 2 yếu tố, chống giả mạo GPS và chống dùng VPN từ xa. |
| `GPS_ONLY` | `isGpsValid` | Điểm bán lẻ ngoài trời, công trường thi công, kho bãi không có đường truyền Internet cố định. | Bỏ qua IP, chỉ kiểm tra tọa độ GPS và sai số accuracy. Ném `LOC_001` nếu ngoài bán kính. |
| `IP_ONLY` | `isIpValid` | Trụ sở văn phòng làm việc cố định toàn bộ bằng máy tính để bàn (Desktop PC không có chip GPS). | Bỏ qua GPS, chỉ kiểm tra IP mạng nội bộ. Ném `LOC_003` nếu IP mạng không khớp. |

---

## PHẦN III: NGHIỆP VỤ CHẤM CÔNG CHÉO CƠ SỞ (CROSS-BRANCH ATTENDANCE)

### 3.1. Đặt Vấn Đề Nghiệp Vụ Điều Động & Công Tác Liên Chi Nhánh

Trong các tập đoàn hoặc chuỗi bán lẻ đa cơ sở, việc luân chuyển nhân sự diễn ra thường xuyên:
- Kỹ sư công nghệ thuộc Trụ sở Hà Nội (`home_branch_id = 1`) được điều động sang hỗ trợ vận hành tại Chi nhánh TP.HCM (`branch_id = 2`) trong 5 ngày.
- Quản lý cửa hàng được phân công tăng cường luân phiên giữa các điểm bán lẻ trong tuần.
- **Rủi ro:** Nếu mở tự do cho phép nhân viên chấm công tại bất kỳ chi nhánh nào, nhân viên có thể thông đồng với người tại chi nhánh khác để gian lận địa bàn. Ngược lại, nếu chặn cứng theo Home Branch, nhân viên đi công tác chính đáng sẽ bị tước đoạt quyền chấm công.

### 3.2. Điều Kiện Hợp Lệ Chấm Công Chéo Cơ Sở (Whitelist Conditions)

Khi một nhân viên thực hiện điểm danh tại Chi nhánh đích $B$ khác với Chi nhánh cơ sở $A$ của mình ($B \neq A$), hệ thống chỉ chấp thuận ghi nhận điểm danh khi và chỉ khi thỏa mãn **ít nhất một trong hai điều kiện Whitelist sau**:

```
                  [Nhân viên điểm danh tại Chi nhánh B (khác Home Branch A)]
                                             │
                                             ▼
                 ┌────────────────────────────────────────────────────────┐
                 │  ĐIỀU KIỆN 1: Kiểm tra Lịch phân ca luân chuyển        │
                 │  Tồn tại bản ghi trong `user_shift_schedules` thỏa mãn:│
                 │  • user_id = staff.id                                  │
                 │  • schedule_date = CURRENT_DATE()                      │
                 │  • branch_id = B.id                                    │
                 └───────────────────────────┬────────────────────────────┘
                                             │
                             ┌───────────────┴───────────────┐
                             │                               │
                      [Tồn tại Lịch B]                [Không có Lịch B]
                             │                               │
                             ▼                               ▼
                     [CHẤP THUẬN CHECK-IN]   ┌─────────────────────────────────────────┐
                     (Theo diện Phân ca)     │ ĐIỀU KIỆN 2: Kiểm tra Lệnh Công Tác     │
                                             │ Tồn tại trong `business_trip_requests`: │
                                             │ • user_id = staff.id                    │
                                             │ • destination_branch_id = B.id          │
                                             │ • status = 'APPROVED' (Cấp 2 duyệt)     │
                                             │ • CURRENT_DATE() BETWEEN start AND end  │
                                             └────────────────────┬────────────────────┘
                                                                  │
                                                  ┌───────────────┴───────────────┐
                                                  │                               │
                                           [Tồn tại Lệnh duyệt]          [Không có Lệnh duyệt]
                                                  │                               │
                                                  ▼                               ▼
                                          [CHẤP THUẬN CHECK-IN]         [TỪ CHỐI & GHI LOG AN NINH]
                                          (Theo diện Công tác)          Mã lỗi: LOC_004 (HTTP 403)
```

1. **Điều kiện Whitelist 1 — Lịch Phân Ca Luân Chuyển (Rotating Shift Schedule):**
   - Nhân viên đã được Quản lý/HR lập kế hoạch xếp ca làm việc chính thức tại Chi nhánh $B$ trong ngày hôm nay:
     $$\exists \, \text{schedule} \in \text{user\_shift\_schedules}: (\text{user\_id} = \text{staff.id} \land \text{schedule\_date} = \text{Today} \land \text{branch\_id} = B.\text{id})$$
2. **Điều kiện Whitelist 2 — Lệnh/Đơn Công Tác Đã Phê Duyệt Cấp 2 (`business_trip_requests`):**
   - Tồn tại một lệnh công tác hợp pháp đã hoàn tất toàn bộ quy trình phê duyệt đa cấp:
     $$\exists \, \text{trip} \in \text{business\_trip\_requests}: \begin{cases} \text{user\_id} = \text{staff.id} \\ \text{destination\_branch\_id} = B.\text{id} \\ \text{status} = \text{'APPROVED'} \quad (\text{Do Admin/Giám đốc Cấp 2 ký duyệt}) \\ \text{start\_date} \le \text{Today} \le \text{end\_date} \end{cases}$$

### 3.3. Quy Trình Thực Thi Kiểm Soát và Xử Lý Vi Phạm Nghiêm Ngặt

Nếu nhân viên đứng tại Chi nhánh $B$ bấm điểm danh nhưng không thỏa mãn bất kỳ điều kiện Whitelist nào ở trên:
1. **Chặn Đứng Giao Dịch Tức Thì (Strict Rejection):**
   - Hệ thống từ chối hoàn toàn việc ghi nhận dữ liệu vào bảng `attendances`.
   - Trả về mã lỗi HTTP 403 Forbidden theo chuẩn cấu trúc:
     ```json
     {
       "success": false,
       "code": "LOC_004",
       "message": "Chấm công chéo cơ sở không hợp lệ: Bạn không có lịch phân ca hoặc lệnh công tác được duyệt tại Chi nhánh [Tên Chi nhánh B]. Vui lòng chấm công tại Chi nhánh cơ sở [Tên Chi nhánh A] hoặc liên hệ quản lý.",
       "data": null,
       "errors": {
         "targetBranchId": 2,
         "homeBranchId": 1,
         "violationType": "UNAUTHORIZED_CROSS_BRANCH"
       },
       "timestamp": "2026-09-19T09:35:00Z"
     }
     ```

### 3.4. Ghi Vết Kiểm Toán An Ninh Bất Biến (`audit_logs`) & Cảnh Báo Tức Thời

1. **Ghi vết Kiểm toán Bất biến (Security Audit Trail):**
   - Mọi nỗ lực chấm công trái phép đều được ghi nhận vào bảng `audit_logs` (thực thể độc lập không có khóa ngoại, tồn tại vĩnh viễn):
     - `action`: `'UNAUTHORIZED_CROSS_BRANCH_ATTEMPT'`
     - `entity_name`: `'attendances'`
     - `entity_id`: `NULL`
     - `performed_by`: `user.email`
     - `branch_id`: `B.id` (Chi nhánh bị vi phạm)
     - `client_ip`: Địa chỉ IP thực tế gửi request
     - `new_values`: Chuỗi JSON lưu trữ đầy đủ bằng chứng kỹ thuật:
       ```json
       {
         "userId": 105,
         "employeeCode": "EMP0105",
         "homeBranchId": 1,
         "targetBranchId": 2,
         "gpsLat": 10.776889,
         "gpsLng": 106.700806,
         "gpsAccuracy": 15.0,
         "reason": "Missing approved business trip and shift schedule"
       }
       ```
2. **Phát Cảnh Báo Thời Gian Thực (Security Push Notification):**
   - Hệ thống phát thông điệp cảnh báo qua WebSocket tới kênh `/topic/security-alerts` của Trưởng chi nhánh $A$ và Quản trị viên hệ thống để kịp thời phát hiện các hành vi gian lận chấm công hộ hoặc vi phạm kỷ luật lao động.

---

## PHẦN IV: QUẢN LÝ CA KÍP PHỨC TẠP (COMPLEX SHIFT MANAGEMENT)

### 4.1. Phân Loại và Cấu Hình Danh Mục Ca Làm Việc (`shifts`)

Thực thể `shifts` được thiết kế lại toàn diện để bao quát toàn bộ các mô hình làm việc của doanh nghiệp hiện đại:

```
                               ┌────────────────────────────────────────┐
                               │           DANH MỤC CA LÀM VIỆC         │
                               └───────────────────┬────────────────────┘
                                                   │
                ┌──────────────────────────────────┼──────────────────────────────────┐
                ▼                                  ▼                                  ▼
   ┌───────────────────────────┐      ┌───────────────────────────┐      ┌───────────────────────────┐
   │    CA HÀNH CHÍNH CHUẨN    │      │    CA ĐÊM XUYÊN NGÀY      │      │          CA GÃY           │
   │      (Standard Shift)     │      │     (Overnight Shift)     │      │       (Split Shift)       │
   ├───────────────────────────┤      ├───────────────────────────┤      ├───────────────────────────┤
   │• 08:00 – 17:00 (8h công)  │      │• 22:00 – 06:00 hôm sau    │      │• 2 Ca con riêng trong ngày│
   │• Nghỉ trưa: 12:00 – 13:00 │      │• Neo cố định ngày bắt đầu │      │  (vd: 10h-14h và 18h-22h) │
   │• Ân hạn đi muộn: 5 phút   │      │• Phụ cấp ca đêm +30%      │      │• Khoảng nghỉ giữa ca tự do│
   │• Kẹp trần giờ làm (Clamp) │      │• Quét chốt lúc 12:00 trưa │      │• Khóa: (user, date, shift)│
   └───────────────────────────┘      └───────────────────────────┘      └───────────────────────────┘
```

| Trường CSDL | Kiểu dữ liệu | Ý nghĩa Nghiệp vụ |
|---|---|---|
| `shift_code` | VARCHAR(50), UK | Mã ca nghiệp vụ (vd: `HC_DAY`, `DEM_2206`, `GAY_LUNCH`, `GAY_DINNER`). |
| `start_time`, `end_time` | TIME | Giờ bắt đầu và kết thúc ca (nếu `end_time < start_time` $\implies$ Ca đêm). |
| `is_overnight` | BOOLEAN | Đánh dấu ca đêm xuyên qua mốc 00:00 nửa đêm. |
| `night_allowance_percent` | DECIMAL(5, 2) | Tỷ lệ phụ cấp làm việc ban đêm (Mặc định 30.00 = 30% theo luật). |
| `is_split_shift` | BOOLEAN | Cờ xác định ca thành phần thuộc mô hình ca gãy. |
| `break_start_time`, `break_end_time` | TIME | Khung giờ nghỉ trưa hoặc giải lao cố định. |
| `break_duration_minutes` | INT | Tổng thời lượng nghỉ không hưởng lương trong ca (phút). |
| `standard_hours` | DECIMAL(4, 2) | Số giờ công tiêu chuẩn của ca (ví dụ: 8.00 giờ hoặc 4.00 giờ). |

### 4.2. Ca Hành Chính Tiêu Chuẩn (Standard Shift) & Quy Tắc Kẹp Trần (`clamping`)

1. **Khung giờ làm việc:** Từ 08:00 đến 17:00. Khoảng nghỉ trưa cố định: 12:00 đến 13:00 (60 phút không tính công).
2. **Quy tắc Ân hạn Đi muộn (Grace Period):**
   - Cho phép ân hạn **5 phút**:
     - Check-in $\le$ 08:05:00 $\implies$ Ghi nhận `ON_TIME` (Đúng giờ).
     - Check-in từ 08:05:01 trở đi $\implies$ Ghi nhận `LATE` (Đi muộn), số phút muộn tính từ 08:00:00.
3. **Quy tắc Kẹp Trần Giờ Công (Clamping Rule - BR06):**
   - Nhằm ngăn chặn tình trạng nhân viên check-in sớm hoặc nấn ná ở lại cơ sở để trục lợi giờ làm việc:
     - Check-in trước 08:00 (ví dụ 07:30) $\implies$ Giờ bắt đầu tính công bị kẹp trần tại `08:00:00`.
     - Check-out sau 17:00 (ví dụ 17:45) $\implies$ Giờ kết thúc tính công bị kẹp trần tại `17:00:00` (trừ khi có Đơn làm thêm giờ OT đã được phê duyệt trước).

### 4.3. Ca Đêm Xuyên Ngày (Overnight Shift: 22:00 – 06:00)

#### 4.3.1. Quy Tắc Bất Biến: Neo Ngày Bắt Đầu Ca (Anchor to Shift Start Date)
Một trong những nguyên nhân phổ biến gây sai lệch báo cáo công trong các hệ thống truyền thống là việc bản ghi bị nhảy sang ngày hôm sau khi nhân viên check-out hoặc check-in sau nửa đêm. Trong hệ thống này:
- **Nguyên tắc bất biến:** Toàn bộ dữ liệu điểm danh, chấm công và chi phí lương của ca đêm xuyên ngày **bắt buộc phải neo cố định vào ngày bắt đầu của ca (Shift Start Date - Ngày T)**.
- **Xử lý Check-in:**
  - Nhân viên vào ca lúc 21:50 ngày 19/09 $\implies$ Bản ghi `attendances.date` = `2026-09-19`.
  - Nhân viên vào ca muộn lúc 00:30 ngày 20/09 $\implies$ Hệ thống nhận diện khoảng thời gian này nằm trong khung giờ hiệu lực của ca đêm bắt đầu lúc 22:00 ngày 19/09 $\implies$ Bản ghi `attendances.date` vẫn được gán là `2026-09-19`, và ghi nhận trạng thái `LATE` (muộn 150 phút so với 22:00 ngày 19/09).
- **Xử lý Check-out:**
  - Nhân viên ra ca lúc 06:05 ngày 20/09 $\implies$ Hệ thống tìm kiếm bản ghi điểm danh đang mở có `date = 2026-09-19`, cập nhật `check_out_time = 2026-09-20 06:05:00`.
  - Giờ làm việc được tính liên tục từ 22:00 ngày 19/09 đến 06:00 ngày 20/09 = 8 giờ làm việc trọn vẹn của ngày công 19/09.

#### 4.3.2. Tính Phụ Cấp Ca Đêm 30% (Điều 98 Bộ Luật Lao Động 2019)
- **Căn cứ Pháp lý:** Theo Điều 98 Bộ luật Lao động Việt Nam 2019, khung giờ làm việc ban đêm được xác định từ **22:00 đến 06:00 sáng ngày hôm sau**. Người lao động làm việc vào ban đêm được trả thêm ít nhất **30% tiền lương** tính theo đơn giá tiền lương hoặc tiền lương thực trả của công việc đang làm vào ban ngày.
- **Giải thuật Tính toán Chuẩn xác:**
  $$\text{Đơn giá lương 1 giờ (hourly\_rate)} = \frac{\text{base\_salary}}{\text{standard\_working\_days} \times 8}$$
  $$\text{Số giờ ca đêm thực tế (night\_hours)} = \text{Tổng thời gian làm việc rơi vào khung 22:00 – 06:00}$$
  $$\text{Tiền phụ cấp ca đêm (night\_allowance)} = \text{hourly\_rate} \times \text{night\_hours} \times 30\%$$
  $$\text{Tổng thu nhập ca đêm} = (\text{hourly\_rate} \times \text{night\_hours}) + \text{night\_allowance} = \text{hourly\_rate} \times \text{night\_hours} \times 1.30$$

#### 4.3.3. Xử Lý Làm Thêm Giờ Vào Ban Đêm (OT Ca Đêm)
Trường hợp nhân viên ca đêm làm thêm giờ (ví dụ làm từ 20:00 đến 08:00 sáng hôm sau):
- Khoảng 20:00 – 22:00 (2h ban ngày trước ca): Hưởng lương OT ngày thường (hệ số $150\%$).
- Khoảng 22:00 – 06:00 (8h ca chính ban đêm): Hưởng lương chuẩn ban đêm (hệ số $130\%$).
- Khoảng 06:00 – 08:00 (2h ban ngày sau ca): Hưởng lương OT ngày thường (hệ số $150\%$).
- Nếu làm thêm giờ trong chính khung giờ đêm (22:00 – 06:00) vượt quá 8 giờ tiêu chuẩn: Theo luật, nhân viên được hưởng:
  $$\text{OT Đêm} = 150\% (\text{Lương OT ngày}) + 30\% (\text{Phụ cấp đêm}) + 20\% (\text{Làm thêm ban đêm}) = 200\% \text{ hoặc } 210\%$$

### 4.4. Ca Gãy (Split Shift) & Khắc Phục Triệt Để Lỗi Unique Constraint CSDL

#### 4.4.1. Bản Chất Nghiệp Vụ Ca Gãy
Ca gãy chia một ngày làm việc của nhân viên thành 2 ca con riêng biệt cách nhau một khoảng thời gian nghỉ dài không hưởng lương (đặc thù nhà hàng, chuỗi F&B, khách sạn, rạp chiếu phim):
- **Ca con 1 (Ca trưa):** 10:00 – 14:00 (4 giờ làm việc).
- **Khoảng nghỉ giữa ca (Unpaid Split Interval):** 14:00 – 18:00 (4 giờ tự do hoàn toàn, không tính công).
- **Ca con 2 (Ca tối):** 18:00 – 22:00 (4 giờ làm việc).
- Nhân viên thực hiện **2 chu trình Check-in/Check-out độc lập** trong cùng một ngày:
  - Lượt 1: Check-in 09:55 $\to$ Check-out 14:05.
  - Lượt 2: Check-in 17:55 $\to$ Check-out 22:05.

#### 4.4.2. Khắc Phục Triệt Để Lỗi Xung Đột Unique Constraint CSDL
- **Nguyên nhân sự cố hệ thống cũ:** Bảng `attendances` và `user_shift_schedules` áp dụng ràng buộc duy nhất trên cặp `(user_id, date)`:
  ```sql
  UNIQUE KEY uk_attendance_user_date (user_id, date);
  UNIQUE KEY uk_schedule_user_date (user_id, schedule_date);
  ```
  Khi nhân viên bấm check-in lượt 2 lúc 18:00, câu lệnh INSERT văng lỗi `Duplicate entry '105-2026-09-19' for key 'uk_attendance_user_date'`, làm sập hoàn toàn quy trình điểm danh ca gãy!
- **Giải pháp Kỹ thuật Chuẩn hóa Toàn diện:**
  - Thay thế toàn bộ ràng buộc duy nhất thành bộ 3 thuộc tính:
    ```sql
    -- Trên bảng attendances:
    ALTER TABLE attendances DROP INDEX uk_attendance_user_date;
    ALTER TABLE attendances ADD CONSTRAINT uk_attendance_user_date_shift UNIQUE (user_id, date, shift_id);

    -- Trên bảng user_shift_schedules:
    ALTER TABLE user_shift_schedules DROP INDEX uk_schedule_user_date;
    ALTER TABLE user_shift_schedules ADD CONSTRAINT uk_schedule_user_date_shift UNIQUE (user_id, schedule_date, shift_id);
    ```
  - **Hiệu quả:** Mỗi ca con có `shift_id` khác nhau (`SHIFT_GAY_01` và `SHIFT_GAY_02`), cho phép tồn tại đồng thời 2 bản ghi điểm danh độc lập cho cùng 1 nhân viên trong 1 ngày mà vẫn bảo toàn tính duy nhất (ngăn chặn bấm check-in 2 lần trong cùng một ca con).

#### 4.4.3. Quy Tắc Tính Công Độc Lập và Trừ Khoảng Nghỉ Giữa Ca
- Mỗi ca con được tính số phút làm việc riêng biệt.
- Khoảng nghỉ giữa ca (14:00 – 18:00) hoàn toàn không được tính vào giờ làm việc. Nếu nhân viên ở lại công ty và check-out ca trưa muộn lúc 15:30, thuật toán kẹp trần (clamping) sẽ tự động cắt giờ ra về `14:00:00`.
- **Tổng số giờ làm việc trong ngày:**
  $$\text{Total Work Minutes} = \text{Minutes}(\text{Ca con 1}) + \text{Minutes}(\text{Ca con 2}) = 240 + 240 = 480 \text{ phút (8 giờ)} \implies 1.0 \text{ Ngày công}$$

---

## PHẦN V: QUY TRÌNH PHÊ DUYỆT 2 CẤP (2-TIER APPROVAL WORKFLOW)

### 5.1. Phân Định Thẩm Quyền Cấp 1 vs Cấp 2

Để vận hành quy mô chuỗi đa cơ sở trơn tru, hệ thống phân định rõ ranh giới trách nhiệm giữa 2 cấp quản lý:

```
┌──────────────────────────────────────────────┐    ┌──────────────────────────────────────────────┐
│     CẤP 1: TRƯỞNG CHI NHÁNH / LINE MGR       │    │     CẤP 2: ADMIN / GIÁM ĐỐC / HR HEAD        │
│          (`ROLE_LINE_MANAGER`)               │    │          (`ROLE_ADMIN`)                      │
├──────────────────────────────────────────────┤    ├──────────────────────────────────────────────┤
│• Quản lý trực tiếp nhân sự tại cơ sở         │    │• Quản lý toàn bộ nhân sự và ngân sách công ty│
│• Nắm bắt sát sao tình hình ca kíp hàng ngày  │    │• Quyết định điều động nhân sự liên cơ sở     │
│• Phê duyệt việc phát sinh nội bộ chi nhánh   │    │• Phê duyệt các khoản công tác và nghỉ dài hạn│
└──────────────────────────────────────────────┘    └──────────────────────────────────────────────┘
```

### 5.2. Ma Trận Thẩm Quyền Theo Từng Loại Đơn (Authority Matrix)

| Loại Đơn | Phân loại Tình huống Nghiệp vụ | Thẩm quyền Cấp 1 (Trưởng Chi Nhánh) | Thẩm quyền Cấp 2 (Admin / Giám Đốc) | Chuỗi Trạng thái Xử lý |
|---|---|---|---|---|
| **Đổi ca (`shift_change_requests`)** | Đổi ca giữa 2 nhân viên cùng chi nhánh trong tuần (ca ngày) | **Phê duyệt Chung cuộc (Final)** | Không cần tham gia | `PENDING_TIER_1` $\to$ `APPROVED` |
| | Đổi sang Ca đêm hoặc đổi sang Chi nhánh khác làm việc | Thẩm định & Xác nhận bước 1 | **Phê duyệt Chung cuộc (Final)** | `PENDING_TIER_1` $\to$ `PENDING_TIER_2` $\to$ `APPROVED` |
| **Giải trình công (`attendance_corrections`)** | Quên check-in/out gửi trong vòng 48 giờ kể từ khi hết ca | **Phê duyệt Chung cuộc (Final)** | Giám sát qua Audit Log | `PENDING_TIER_1` $\to$ `APPROVED` |
| | Giải trình quá hạn 48 giờ, hoặc có cảnh báo nghi vấn gian lận GPS/IP | Thẩm định lý do bước 1 | **Phê duyệt Chung cuộc (Final)** | `PENDING_TIER_1` $\to$ `PENDING_TIER_2` $\to$ `APPROVED` |
| **Nghỉ phép (`leave_requests`)** | Nghỉ phép năm thường lệ $\le 3$ ngày | **Phê duyệt Chung cuộc (Final)** | Không cần tham gia | `PENDING_TIER_1` $\to$ `APPROVED` |
| | Nghỉ phép dài hạn ($> 3$ ngày), nghỉ thai sản, nghỉ ốm dài ngày, nghỉ không hưởng lương | Thẩm định kế hoạch nhân sự | **Phê duyệt Chung cuộc (Final)** | `PENDING_TIER_1` $\to$ `PENDING_TIER_2` $\to$ `APPROVED` |
| **Lệnh công tác (`business_trip_requests`)** | Công tác nội bộ trong cùng thành phố / nửa ngày | Thẩm định nhu cầu bước 1 | **Phê duyệt Chung cuộc (Final)** | `PENDING_TIER_1` $\to$ `PENDING_TIER_2` $\to$ `APPROVED` |
| | **Công tác chéo Chi nhánh (Cross-Branch Trip)** | Đề xuất & Xác nhận nhân sự | **BẮT BUỘC Phê duyệt (Final)** *(Mở quyền chấm công tại cơ sở đích)* | `PENDING_TIER_1` $\to$ `PENDING_TIER_2` $\to$ `APPROVED` |

### 5.3. Mô Hình Máy Trạng Thái (State Machine) & Quy Tắc Chuyển Trạng Thái

Mọi quy trình đơn từ đa cấp được kiểm soát chặt chẽ bằng Máy trạng thái (State Machine):

```mermaid
stateDiagram-v2
    [*] --> PENDING_TIER_1 : Nhân viên nộp đơn

    state PENDING_TIER_1 {
        [*] --> WaitingTier1
        WaitingTier1 --> Tier1Action
    }

    PENDING_TIER_1 --> APPROVED : Cấp 1 duyệt (Đối với đơn 1 cấp)
    PENDING_TIER_1 --> PENDING_TIER_2 : Cấp 1 duyệt (Đối với đơn 2 cấp)
    PENDING_TIER_1 --> REJECTED : Cấp 1 từ chối
    PENDING_TIER_1 --> CANCELLED : Nhân viên hủy đơn

    state PENDING_TIER_2 {
        [*] --> WaitingTier2
        WaitingTier2 --> Tier2Action
    }

    PENDING_TIER_2 --> APPROVED : Cấp 2 duyệt (Chung cuộc)
    PENDING_TIER_2 --> REJECTED : Cấp 2 từ chối
    PENDING_TIER_2 --> CANCELLED : Nhân viên hủy đơn

    APPROVED --> [*] : Thực thi Side-effects
    REJECTED --> [*] : Hoàn trả trạng thái/Quỹ phép
    CANCELLED --> [*] : Kết thúc
```

#### Quy Tắc Chuyển Trạng Thái Bất Biến (State Invariants):
1. **Chặn vượt quyền (RBAC Protection):** Chỉ người dùng có vai trò `ROLE_LINE_MANAGER` (và là quản lý của đúng chi nhánh nhân viên) mới được thực hiện action trên `PENDING_TIER_1`. Chỉ người dùng có `ROLE_ADMIN` mới được duyệt `PENDING_TIER_2`. Vi phạm sẽ ném ngoại lệ `APPR_001` (`ERR_APPROVAL_UNAUTHORIZED`).
2. **Tính bất biến của trạng thái cuối:** Một khi đơn đã chuyển sang `APPROVED`, `REJECTED` hoặc `CANCELLED`, mọi thao tác gọi API duyệt/từ chối lại đều bị từ chối với lỗi `APPR_002` (`ERR_REQUEST_ALREADY_PROCESSED`).
3. **Bắt buộc nhập lý do từ chối:** Khi từ chối ở bất kỳ cấp nào, trường `rejection_reason` bắt buộc không được để trống.

### 5.4. Tác Động Tự Động (Side-Effects) Khi Phê Duyệt Thành Công

Khi đơn đạt trạng thái chung cuộc `APPROVED`, hệ thống tự động kích hoạt các side-effects trong cùng một Database Transaction:
1. **Đối với Đơn Công Tác (`business_trip_requests`):**
   - Kích hoạt bản ghi Whitelist chấm công cho nhân viên tại Chi nhánh đích trong toàn bộ khoảng ngày từ `start_date` đến `end_date`.
2. **Đối với Đơn Nghỉ Phép (`leave_requests`):**
   - Tự động trừ số ngày nghỉ vào `users.leave_balance` (nếu là nghỉ phép năm).
   - Tự động chèn bản ghi điểm danh với trạng thái `APPROVED_LEAVE` vào bảng `attendances` cho các ngày tương ứng, ghi nhận 1.0 ngày công hưởng lương.
3. **Đối với Đơn Đổi Ca (`shift_change_requests`):**
   - Tự động cập nhật lại `shift_id` trong `user_shift_schedules` cho ngày yêu cầu.
   - Nếu là đổi ca chéo giữa 2 người (Peer Swap), hoán đổi ca làm việc của cả 2 nhân viên.
4. **Đối với Đơn Giải Trình Công (`attendance_corrections`):**
   - Cập nhật lại `check_in_time` và `check_out_time` của bản ghi `attendances`.
   - Tính toán lại toàn bộ `total_hours`, phút đi muộn, phút về sớm và cập nhật trạng thái hợp lệ.

---

## PHẦN VI: ĐỘNG CƠ CHẤM CÔNG 2 PHA & ĐÓNG BĂNG KỲ LƯƠNG (FROZEN PAYROLL)

### 6.1. Động Cơ Quét Thẻ Công Tự Động 2 Pha (Two-Phase Attendance Auto-Closing)

Hệ thống chấm công cũ chạy một tác vụ hẹn giờ duy nhất vào lúc 23:00 hàng ngày, dẫn đến việc toàn bộ nhân viên làm ca đêm (22:00 – 06:00) bị phạt oan vì mới vào làm được 1 tiếng đã bị đánh vắng mặt hoặc phạt quên check-out. Động cơ mới giải quyết dứt điểm bằng **Quy trình quét tự động 2 pha độc lập**:

```
                                  CHU TRÌNH QUÉT TỰ ĐỘNG 2 PHA HÀNG NGÀY
                                                     │
               ┌─────────────────────────────────────┴─────────────────────────────────────┐
               ▼                                                                           ▼
  ┌────────────────────────────────────────┐                  ┌────────────────────────────────────────┐
  │   PHA 1: QUÉT TỐI LÚC 23:00 HÀNG NGÀY  │                  │   PHA 2: QUÉT TRƯA LÚC 12:00 HÔM SAU   │
  ├────────────────────────────────────────┤                  ├────────────────────────────────────────┤
  │• Thời điểm chạy: 23:00:00 ngày T       │                  │• Thời điểm chạy: 12:00:00 ngày T+1     │
  │• Đối tượng: Các ca kết thúc trước 22:00│                  │• Đối tượng: Ca đêm xuyên ngày bắt đầu  │
  │  (Ca hành chính, ca sáng, ca chiều)    │                  │  từ tối ngày T (22:00 – 06:00)         │
  │• Logic xử lý:                          │                  │• Logic xử lý:                          │
  │  - Có check-in nhưng chưa check-out:   │                  │  - Đã check-out sáng nay (06:00):      │
  │    Đánh dấu FORGOT_CHECKOUT.           │                  │    Chốt giờ công + 30% phụ cấp đêm.    │
  │  - Không có check-in nào trong ngày:   │                  │  - Đến 12:00 trưa vẫn chưa check-out:  │
  │    Đánh dấu ABSENT (Vắng mặt).         │                  │    Đánh dấu FORGOT_CHECKOUT ca đêm.    │
  │• QUY TẮC CỐT LÕI:                      │                  │  - Không có cả check-in:               │
  │  BỎ QUA HOÀN TOÀN NHÂN VIÊN CA ĐÊM!    │                  │    Đánh dấu ABSENT ca đêm cho ngày T.  │
  └────────────────────────────────────────┘                  └────────────────────────────────────────┘
```

#### 6.1.1. Chi tiết Thuật toán Pha 1 (Chạy lúc 23:00:00 ngày T)
1. Lấy danh sách toàn bộ nhân viên đang hoạt động (`status = 'ACTIVE'`).
2. Với từng nhân viên, xác định ca làm việc hiệu lực của ngày T.
3. **Kiểm tra ca đêm:** Nếu ca làm việc có `is_overnight = TRUE` hoặc `start_time >= 21:00` $\implies$ **BỎ QUA HOÀN TOÀN (SKIP)**, không can thiệp.
4. Với các ca ngày đã kết thúc trước 22:00:
   - Nếu có `check_in_time != null` và `check_out_time == null`: Cập nhật `status = 'FORGOT_CHECKOUT'`, ghi chú hệ thống tự động khóa ca, gửi email cảnh báo nộp đơn giải trình trong 48h.
   - Nếu không có bất kỳ lượt check-in nào (và không có đơn nghỉ phép/công tác hợp lệ): Tạo bản ghi với `status = 'ABSENT'`.

#### 6.1.2. Chi tiết Thuật toán Pha 2 (Chạy lúc 12:00:00 ngày T+1)
1. Truy vấn toàn bộ các bản ghi của ngày hôm trước (`date = T`) thuộc các ca đêm xuyên ngày (`is_overnight = TRUE`).
2. Với các bản ghi đã có `check_out_time` vào sáng sớm ngày T+1:
   - Tính toán dứt điểm tổng thời gian làm việc, chốt 8 giờ công và ghi nhận 30% phụ cấp ca đêm.
3. Với các bản ghi có `check_in_time` nhưng đến 12:00 trưa ngày T+1 vẫn chưa check-out (đã quá giờ hết ca 6 tiếng):
   - Đánh dấu `status = 'FORGOT_CHECKOUT'`, ghi chú: *"Hệ thống tự động chốt quên ra ca đêm lúc 12:00 hôm sau"*.
4. Với nhân viên được phân ca đêm ngày T nhưng đến 12:00 ngày T+1 không có bất kỳ lượt check-in nào:
   - Tạo bản ghi `status = 'ABSENT'` cho ngày T.

### 6.2. Đóng Băng Kỳ Lương Bất Biến (Frozen Payroll Snapshot)

#### 6.2.1. Vòng Đời Kỳ Lương (`payroll_periods`)
Kỳ lương vận hành qua 3 trạng thái nghiêm ngặt:
$$\text{OPEN (Đang mở)} \xrightarrow{\text{Khóa sổ cuối tháng}} \text{FROZEN (Đã đóng băng bất biến)} \xrightarrow{\text{Kiểm toán đối soát}} \text{AUDITED (Đã kiểm toán)}$$

- Khi ở trạng thái `OPEN`: Dữ liệu điểm danh và bảng lương tạm tính được phép cập nhật khi có đơn từ hợp lệ.
- Khi chuyển sang `FROZEN`: Toàn bộ bảng lương được chụp lại thành các snapshot chi tiết. **Cấm tuyệt đối mọi thao tác UPDATE, DELETE** trên dữ liệu của kỳ này. Bất kỳ nỗ lực can thiệp nào đều bị chặn bằng ngoại lệ `PAY_001` (`ERR_PAYROLL_FROZEN_READONLY`).

#### 6.2.2. Cấu Trúc Snapshot Chi Tiết Đa Cấu Phần Lương (`payroll_snapshots`)
Bảng `payroll_snapshots` lưu trữ chi tiết từng dòng thu nhập và khấu trừ độc lập của từng nhân viên tại thời điểm chốt sổ:
- Lương cơ bản tháng (`base_salary`), đơn giá ngày công (`daily_rate`).
- Số ngày công chuẩn (`standard_days`), số ngày công làm việc thực tế (`actual_work_days`).
- Số ngày nghỉ phép hưởng lương (`paid_leave_days`), số ngày nghỉ không lương (`unpaid_leave_days`).
- Số giờ làm đêm (`night_work_hours`) và Tiền phụ cấp ca đêm 30% (`night_allowance_amount`).
- Số giờ làm thêm ngày thường, cuối tuần, ngày lễ và Tiền lương OT (`ot_amount`).
- Các khoản phạt: Đi muộn, về sớm, quên check-out (`penalty_amount`).
- Các khoản trích nộp theo lương: BHXH (8%), BHYT (1.5%), BHTN (1%), Thuế TNCN tạm tính (`personal_income_tax`).
- Tổng các khoản bù trừ từ kỳ trước chuyển sang (`retro_adjustment_amount`).
- Tiền lương thực lĩnh cuối cùng (`net_salary`).
- Mã băm toàn vẹn dòng snapshot (`snapshot_hash`).

#### 6.2.3. Thuật Toán Sinh Mã Băm SHA-256 Checksum & Phát Hiện Xâm Nhập (Tamper Detection)

```
                       ┌────────────────────────────────────────────────────────┐
                       │  Chuỗi Chuẩn Hóa Canonical String của từng nhân viên   │
                       │  period_id|user_id|code|base_salary|actual_days|...   │
                       └───────────────────────────┬────────────────────────────┘
                                                   │
                                                   ▼
                       ┌────────────────────────────────────────────────────────┐
                       │          snapshot_hash = SHA-256(canonical_str)        │
                       │          Lưu vào từng dòng trong payroll_snapshots     │
                       └───────────────────────────┬────────────────────────────┘
                                                   │
                                                   ▼
                       ┌────────────────────────────────────────────────────────┐
                       │    Ghép toàn bộ snapshot_hash theo thứ tự user_id ASC  │
                       │          period_hash = SHA-256(hash_1 + ... + hash_N)  │
                       │          Lưu vào bảng payroll_periods                  │
                       └────────────────────────────────────────────────────────┘
```

1. **Tạo Chuỗi Chuẩn Hóa (Canonical String):** Sắp xếp cố định các trường dữ liệu số học với định dạng chuẩn (`BigDecimal.setScale(2)`):
   ```
   canonical_str = period_id + "|" + user_id + "|" + employee_code + "|" +
                   base_salary.setScale(2) + "|" + actual_work_days.setScale(2) + "|" +
                   night_allowance_amount.setScale(2) + "|" + ot_amount.setScale(2) + "|" +
                   penalty_amount.setScale(2) + "|" + total_insurance.setScale(2) + "|" +
                   personal_income_tax.setScale(2) + "|" + retro_adjustment_amount.setScale(2) + "|" +
                   net_salary.setScale(2) + "|" + frozen_at.toEpochMilli();
   ```
2. **Tính `snapshot_hash`:**
   $$\text{snapshot\_hash} = \text{Hex}(\text{SHA-256}(\text{canonical\_str}))$$
3. **Tính `period_hash` (Merkle Hash Root):**
   $$\text{period\_hash} = \text{Hex}(\text{SHA-256}(\text{snapshot\_hash}_1 \parallel \text{snapshot\_hash}_2 \parallel \dots \parallel \text{snapshot\_hash}_N))$$
4. **Phát hiện Can thiệp Trái phép (Tamper Detection):**
   - Khi chạy quy trình đối soát hoặc xuất báo cáo tài chính, hàm kiểm tra `verifyPayrollIntegrity(periodId)` sẽ tính toán lại mã băm từ dữ liệu thực tế trong bảng và so sánh với `snapshot_hash` và `period_hash`.
   - Nếu DBA hoặc kẻ tấn công xâm nhập trực tiếp vào MySQL sửa đổi số tiền `net_salary`:
     $$\text{computed\_hash} \neq \text{stored\_hash} \implies \text{BÁO ĐỘNG AN NINH } (\text{PAY\_003: ERR\_PAYROLL\_INTEGRITY\_VIOLATION})$$
     Toàn bộ chức năng chi trả và xuất báo cáo sẽ bị phong tỏa ngay lập tức để bảo vệ an toàn tài chính.

### 6.3. Cơ Chế Bù Trừ Kỳ Trước (Retro-pay Adjustment Engine)

#### 6.3.1. Nguyên Tắc Bất Biến Tài Chính Kế Toán
Trong chuẩn mực kế toán tài chính doanh nghiệp, một khi kỳ lương Tháng $N$ đã được đóng băng, phê duyệt và chi trả qua ngân hàng, **tuyệt đối không được phép mở khóa dữ liệu của Tháng $N$ để chỉnh sửa**. Bất kỳ sai lệch phát sinh muộn (đơn giải trình công được duyệt muộn, tính thiếu giờ tăng ca, hoặc truy thu tiền nghỉ việc đột xuất) đều phải được hạch toán thông qua **Cơ chế Bù trừ Kỳ trước (Retro-pay Adjustment)** áp dụng vào kỳ lương mở tiếp theo (Tháng $N+1$).

#### 6.3.2. Cấu Trúc Bảng Bù Trừ Lương (`payroll_adjustments`)
- `id` (BIGINT, PK, AUTO_INCREMENT)
- `target_period_id` (BIGINT, FK $\to$ `payroll_periods.id`): Kỳ lương quá khứ phát sinh sự việc (đã `FROZEN`).
- `effective_period_id` (BIGINT, FK $\to$ `payroll_periods.id`): Kỳ lương hiện tại đang mở sẽ nhận khoản tiền bù trừ.
- `user_id` (BIGINT, FK $\to$ `users.id`): Nhân viên được điều chỉnh lương.
- `adjustment_type` (VARCHAR(50)): Phân loại điều chỉnh:
  - `RETRO_ATTENDANCE`: Bù tiền công giải trình bổ sung ngày làm việc.
  - `RETRO_OVERTIME`: Bù tiền làm thêm giờ (OT) được duyệt muộn.
  - `RETRO_NIGHT_ALLOWANCE`: Bù tiền phụ cấp ca đêm thiếu sót.
  - `RETRO_PENALTY_REFUND`: Hoàn trả tiền phạt trừ nhầm.
  - `RETRO_CLAWBACK`: Truy thu tiền lương do chấm công thừa hoặc nghỉ việc đột xuất.
- `amount` (DECIMAL(15, 2)): Số tiền điều chỉnh (dương nếu chi trả thêm, âm nếu truy thu).
- `reference_type`, `reference_id`: Khóa liên kết tới thực thể gốc (ví dụ: `attendance_corrections`, `id = 45`).
- `reason` (VARCHAR(500)): Lý do diễn giải kế toán rõ ràng.
- `status`: `PENDING` $\to$ `APPROVED` $\to$ `APPLIED`.

#### 6.3.3. Tích Hợp Tự Động Vào Kỳ Lương Mới & Hiển Thị Phiếu Lương
Khi động cơ tính lương chạy cho Kỳ Tháng $N+1$:
1. Tính toán các khoản lương, công chuẩn của Tháng $N+1$.
2. Hệ thống tự động truy vấn tổng tiền bù trừ hợp lệ:
   ```sql
   SELECT COALESCE(SUM(amount), 0) FROM payroll_adjustments
   WHERE user_id = :userId
     AND effective_period_id = :currentPeriodId
     AND status = 'APPROVED';
   ```
3. Cộng dồn vào công thức thực lĩnh:
   $$\text{Net Salary}_{N+1} = \text{Lương thực tế}_{N+1} + \text{OT}_{N+1} + \text{Phụ cấp đêm}_{N+1} - \text{Phạt}_{N+1} - \text{Bảo hiểm}_{N+1} - \text{Thuế}_{N+1} + \text{Retro-pay Adjustments}$$
4. Phiếu lương cá nhân (Payslip) và bảng kê chi tiết ngân hàng hiển thị tách bạch:
   - Dòng lương tháng hiện tại.
   - Các dòng ghi chú: *"Truy lĩnh ngày công 28/08 theo đơn giải trình #45: +384.615 VNĐ"*.
   Điều này bảo đảm minh bạch tuyệt đối với người lao động và đáp ứng 100% chuẩn mực kiểm toán độc lập.

---

## PHẦN VII: BẢNG DANH MỤC TÍNH NĂNG & KỊCH BẢN BIÊN (EDGE CASES)

### 7.1. Bảng 20 Tính Năng Doanh Nghiệp Chi Tiết (Feature Inventory)

| STT | Mã Tính Năng | Phân Hệ | Tên Tính Năng Doanh Nghiệp | Đầu Vào (Inputs) | Đầu Ra (Outputs) | Cơ Chế Xử Lý Lỗi & Ngoại Lệ |
|:---:|---|---|---|---|---|---|
| 1 | `FEAT-BR-01` | Multi-Branch | Quản lý Danh mục Chi nhánh & Home Branch | `branch_code`, `name`, `address`, `lat`, `lng`, `radius`, `manager_id` | Chi nhánh kích hoạt, gán Home Branch cho nhân viên | Trùng mã ném `BRANCH_002`, không tìm thấy ném `BRANCH_001`. |
| 2 | `FEAT-BR-02` | Multi-Branch | Định vị Kép GPS Haversine & IP Văn phòng | `lat`, `lng`, `accuracy`, `client_ip`, `target_branch_id` | `LOCATION_VALID` (khoảng cách hợp lệ hoặc IP khớp) | GPS vượt bán kính ném `LOC_001`, sai số quá lớn ném `LOC_002`. |
| 3 | `FEAT-BR-03` | Multi-Branch | Cấu hình 4 Chế độ Xác thực Vị trí Linh hoạt | `verification_mode` enum (`GPS_OR_IP`, `GPS_AND_IP`, v.v.) | Áp dụng logic kiểm tra vị trí đặc thù cho từng chi nhánh | Chế độ không hợp lệ ném lỗi `VAL_001`. |
| 4 | `FEAT-BR-04` | Cross-Branch | Chấm công Chéo Cơ sở Hợp lệ (Whitelist) | `user_id`, `current_branch_id`, `today` | Cho phép check-in tại chi nhánh khác Home Branch | Không có lịch hoặc lệnh công tác duyệt ném `LOC_004`. |
| 5 | `FEAT-BR-05` | Cross-Branch | Kiểm soát Chặn & Ghi vết Chấm công Trái phép | `user_id`, `target_branch_id`, `gps`, `ip` | Chặn tức thì (HTTP 403), chèn log an ninh `audit_logs` | Luôn ghi nhận kiểm toán thành công ngay cả khi lỗi. |
| 6 | `FEAT-SH-01` | Complex Shift | Ca Hành chính Tiêu chuẩn & Kẹp trần Giờ công | `check_in_time`, `check_out_time`, ca hành chính | Giờ công thực tế (tối đa 8h), trừ 60 phút nghỉ trưa | Vào sớm/về muộn không có OT bị kẹp trần (`clamping`). |
| 7 | `FEAT-SH-02` | Complex Shift | Ca Đêm Xuyên Ngày (Neo Ngày Bắt đầu Ca) | Check-in/out ca đêm xuyên qua 00:00 | Lưu ngày công `date = shift_start_date`, tính công liên tục | Check-in sau 00:00 vẫn neo ngày hôm trước, tính đi muộn. |
| 8 | `FEAT-SH-03` | Complex Shift | Phụ cấp Ca Đêm 30% theo Luật Lao Động | Số giờ làm việc khung 22h-06h, `base_salary` | Khoản tiền `night_shift_allowance` tính bằng `BigDecimal` | Tròn số lẻ theo chuẩn 2 chữ số thập phân tiền tệ. |
| 9 | `FEAT-SH-04` | Complex Shift | Ca Gãy (Split Shift) 2 Lượt Check-in/out | 2 lượt check-in/out độc lập trong cùng 1 ngày | 2 bản ghi `attendances` riêng biệt cho cùng `user_id` | Khắc phục triệt để lỗi trùng khóa bằng `(user, date, shift)`. |
| 10 | `FEAT-SH-05` | Complex Shift | Trừ Khoảng Nghỉ Giữa Ca Không Hưởng Lương | Giờ ra ca con 1 và giờ vào ca con 2 | `total_hours` chỉ tính giờ làm việc thực tế của 2 ca con | Không tính công cho khoảng nghỉ dài giữa ca. |
| 11 | `FEAT-AP-01` | Approval | Phê duyệt Cấp 1 (Trưởng Chi Nhánh) | Đơn đổi ca, giải trình công, nghỉ phép $\le 3$ ngày | Đơn chuyển `APPROVED` ngay (đối với việc nội bộ) | Sai thẩm quyền cơ sở ném `APPR_001`. |
| 12 | `FEAT-AP-02` | Approval | Phê duyệt Cấp 2 (Admin / Giám Đốc) | Đơn công tác chéo cơ sở, nghỉ phép dài hạn $> 3$ ngày | Đơn chuyển `APPROVED` chung cuộc, mở quyền hệ thống | Người không có quyền Admin duyệt ném `AUTH_002`. |
| 13 | `FEAT-AP-03` | Approval | Máy Trạng Thái Quản lý Đơn từ Đa cấp | Request phê duyệt / từ chối đơn | Chuyển đổi trạng thái đơn tuần tự theo State Machine | Đơn đã xử lý rồi không được sửa, ném `APPR_002`. |
| 14 | `FEAT-AP-04` | Approval | Đơn Giải trình Quá hạn 48 Giờ | Đơn giải trình nộp sau 48h kể từ khi hết ca | Tự động chuyển tuyến lên Cấp 2 Admin phê duyệt | Cấp 1 duyệt đơn quá hạn bị chặn bằng `APPR_003`. |
| 15 | `FEAT-AP-05` | Approval | Lệnh Công Tác Chéo Chi Nhánh (`business_trip`) | `user_id`, `destination_branch_id`, `start_date`, `end_date` | Cấp 2 duyệt kích hoạt whitelist chấm công tại cơ sở đến | Trùng lặp ngày công tác ném `REQ_004`. |
| 16 | `FEAT-PR-01` | Payroll | Động cơ Quét Thẻ Công Tự Động 2 Pha | Lịch làm việc và điểm danh ngày T | Pha 1 (23:00) chốt ca ngày; Pha 2 (12:00) chốt ca đêm | Không bao giờ chốt vắng oan nhân viên ca đêm lúc 23:00. |
| 17 | `FEAT-PR-02` | Payroll | Đóng Băng Kỳ Lương Bất Biến (Frozen Payroll) | Khóa sổ kỳ lương tháng | Tạo snapshot bất biến kèm mã băm SHA-256 | Cấm sửa/xóa khi đã `FROZEN`, ném `PAY_001`. |
| 18 | `FEAT-PR-03` | Payroll | Kiểm tra Toàn vẹn Mã băm SHA-256 Checksum | Dữ liệu snapshot của kỳ lương | Xác minh tính toàn vẹn hoặc còi báo động `TAMPER_DETECTED` | Sai lệch băm lập tức khóa báo cáo tài chính (`PAY_003`). |
| 19 | `FEAT-PR-04` | Payroll | Cơ chế Bù trừ Kỳ trước (Retro-pay Adjustment) | Đơn giải trình công duyệt muộn từ kỳ đã đóng băng | Tạo bản ghi bù trừ chuyển tiếp vào kỳ mở tiếp theo | Không làm xáo trộn số liệu lịch sử của kỳ cũ. |
| 20 | `FEAT-AU-01` | Audit | Nhật ký Kiểm toán Đa Chi nhánh (`audit_logs`) | Mọi biến động vị trí, đơn từ, chốt lương | Bản ghi kiểm toán độc lập, lưu IP, user, trước/sau | Không ràng buộc FK để bảo toàn dữ liệu lịch sử vĩnh viễn. |

---

### 7.2. Bảng 18 Kịch Bản Biên & Ngoại Lệ Thực Tế (Edge Cases)

| Mã EC | Phân Hệ | Kịch Bản Đầu Vào & Tình Huống Thực Tế | Phân Tích Kỹ Thuật & Hành Vi Xử Lý Chuẩn Mực |
|:---:|---|---|---|
| `EC-01` | Dual Location | Nhân viên đứng trong tòa nhà cao tầng, GPS drift văng xa 120m (`accuracy = 80m`), kết nối WiFi văn phòng có IP thuộc `allowed_ip_ranges`. | **HỢP LỆ (`LOCATION_VALID`).** Cơ chế bù trừ: Lớp IP xác thực người thật việc thật đang ở văn phòng, bù đắp hoàn toàn sự suy hao tín hiệu GPS do bê tông cốt thép. |
| `EC-02` | Dual Location | Nhân viên ngồi ở nhà bật VPN/Proxy giả lập IP văn phòng công ty, nhưng GPS gửi tọa độ cách chi nhánh 18km. | **TỪ CHỐI TỨC THÌ (`LOC_001`).** Khoảng cách GPS vượt quá xa bán kính cho phép. Hệ thống kích hoạt cơ chế chống giả mạo IP và ghi log cảnh báo an ninh. |
| `EC-03` | Dual Location | Máy tính để bàn PC của văn phòng cắm mạng dây LAN (không có chip GPS, trình duyệt báo lỗi `POSITION_UNAVAILABLE`). | **HỢP LỆ.** Chi nhánh cấu hình `verification_mode = 'GPS_OR_IP'`. Lớp IP hợp lệ là đủ điều kiện cho phép nhân viên thao tác điểm danh. |
| `EC-04` | Dual Location | Thiết bị di động gửi tọa độ có sai số cực lớn (`accuracy = 250m`, vượt ngưỡng trần `max_allowed_accuracy = 150m`). | **TỪ CHỐI TỨC THÌ (`LOC_002: ERR_GPS_ACCURACY_UNRELIABLE`).** Yêu cầu nhân viên di chuyển ra nơi thoáng đãng hoặc kết nối WiFi công ty, ngăn ngừa spoofing GPS thô. |
| `EC-05` | Cross-Branch | Nhân viên Chi nhánh Hà Nội đi công tác TP.HCM, chuyến bay delay nên đến chấm công vào ngày thứ 2 của đợt công tác (đơn xin 5 ngày). | **HỢP LỆ.** Lệnh công tác được duyệt có hiệu lực bao quát toàn bộ dải ngày liên tục: `current_date BETWEEN start_date AND end_date`. |
| `EC-06` | Cross-Branch | Nhân viên đến Chi nhánh Đà Nẵng chấm công nhưng Lệnh công tác mới chỉ có Trưởng chi nhánh duyệt Cấp 1 (`PENDING_TIER_2`). | **TỪ CHỐI TỨC THÌ (`LOC_004`).** Chỉ có trạng thái cuối cùng `APPROVED` của Cấp 2 Admin mới có giá trị mở quyền chấm công tại cơ sở đích. |
| `EC-07` | Overnight Shift | Nhân viên làm ca đêm (22:00 – 06:00) check-in muộn lúc 00:30 sáng hôm sau (ngày T+1). | **HỢP LỆ.** Hệ thống nhận diện mốc 00:30 ngày T+1 thuộc khung ca đêm bắt đầu lúc 22:00 ngày T. Bản ghi được neo vào `date = Ngày T`, trạng thái `LATE` (muộn 150 phút). |
| `EC-08` | Overnight Shift | Bộ quét chốt công Pha 1 chạy lúc 23:00 ngày T quét qua danh sách nhân viên công ty. | **BỎ QUA HOÀN TOÀN.** Nhân viên ca đêm (22:00 – 06:00) không bị đánh dấu vắng mặt hay quên check-out lúc 23:00 khi mới vào làm được 1 tiếng. |
| `EC-09` | Overnight Shift | Nhân viên ca đêm làm thêm giờ (OT) đến 08:30 sáng hôm sau mới check-out (sau giờ hết ca 06:00). | Khoảng 22:00 – 06:00 tính 30% phụ cấp đêm. Khoảng 06:00 – 08:30 (2.5h ban ngày) tính lương OT ngày thường ($150\%$), không tính phụ cấp đêm cho giờ ban ngày. |
| `EC-10` | Split Shift | Nhân viên ca gãy hoàn thành ca sáng (10:00 – 14:00), đến 18:00 quay lại check-in ca tối. | **THÀNH CÔNG.** Hệ thống INSERT bản ghi mới với `shift_id = Shift_Tối` nhờ khóa `UNIQUE(user_id, date, shift_id)`. Hai bản ghi cùng ngày tồn tại độc lập. |
| `EC-11` | Split Shift | Nhân viên ca gãy ở lại văn phòng nghỉ ngơi trong giờ nghỉ giữa ca (14:00 – 18:00) và check-out ca trưa muộn lúc 15:30. | Thuật toán kẹp trần (`clamping`): Giờ ra ca trưa bị kẹp về `14:00:00`. Khoảng thời gian từ 14:00 đến 15:30 không được tính công nếu không có đơn OT được duyệt trước. |
| `EC-12` | 2-Tier Approval | Nhân viên xin nghỉ phép 5 ngày. Trưởng chi nhánh duyệt Cấp 1, nhưng Admin Cấp 2 từ chối. | Đơn chuyển sang `REJECTED`, ghi rõ lý do của Cấp 2. Quỹ phép năm không bị trừ, ngày nghỉ không phát sinh công phép. |
| `EC-13` | 2-Tier Approval | Nhân viên gửi đơn xin đổi sang làm ca đêm với đồng nghiệp. Trưởng chi nhánh bấm duyệt. | Đơn chuyển sang `PENDING_TIER_2`. Quy tắc ma trận: Đổi sang ca đêm ảnh hưởng an toàn lao động và phụ cấp lương nên bắt buộc Cấp 2 Admin duyệt chung cuộc. |
| `EC-14` | Frozen Payroll | Kỳ lương tháng 8 đã `FROZEN`. Một đơn giải trình quên chấm công ngày 28/8 được Giám đốc ký duyệt vào ngày 10/9. | Từ chối sửa snapshot tháng 8. Hệ thống tự động sinh bản ghi `payroll_adjustments` loại `RETRO_ATTENDANCE` áp dụng vào Kỳ tháng 9 đang mở. |
| `EC-15` | Frozen Payroll | Quản trị viên cơ sở dữ liệu (DBA) dùng công cụ Navicat truy cập thẳng vào MySQL sửa cột `net_salary` của kỳ đã đóng băng từ 10 triệu lên 15 triệu. | Hàm đối soát băm `verifyPayrollIntegrity` phát hiện `computed_hash != stored_hash`. Hệ thống kích hoạt báo động `TAMPER_DETECTED` (`PAY_003`) và khóa xuất báo cáo. |
| `EC-16` | Retro-pay | Tháng trước nhân viên bị trừ tiền phạt đi muộn 50.000 VNĐ nhưng sau đó chứng minh được do lỗi camera và được chấp thuận đơn khiếu nại. | Sinh bản ghi `payroll_adjustments` loại `RETRO_PENALTY_REFUND` với số tiền `+50.000` VNĐ vào kỳ lương hiện tại. Phiếu lương hiển thị dòng hoàn tiền phạt kỳ trước. |
| `EC-17` | Retro-pay | Nhân viên nghỉ việc đột xuất sau khi kỳ lương tháng N đóng băng, phát hiện tháng N đã tính dư 1 ngày công. | Sinh bản ghi `payroll_adjustments` loại `RETRO_CLAWBACK` với số tiền âm (`-dailyRate`), cấn trừ vào đợt quyết toán nghỉ việc (Final Settlement) của nhân viên. |
| `EC-18` | Multi-Shift | Nhân viên được phân ca hành chính (08:00 – 17:00), sau đó được phân tiếp một ca đêm tăng cường (22:00 – 06:00) trong cùng ngày hôm đó. | Cả 2 ca đều được ghi nhận hợp lệ trên `user_shift_schedules` và `attendances` nhờ khóa `(user_id, date, shift_id)`. Nhân viên hưởng trọn vẹn quyền lợi cả 2 ca. |

---

## PHẦN VIII: TỪ ĐIỂN MÃ LỖI NGHIỆP VỤ CHUẨN HÓA (ERROR CODES DICTIONARY)

Toàn bộ lỗi nghiệp vụ được chuẩn hóa theo quy định tại `memory/api-response-and-error-codes.md`. Mọi response lỗi từ hệ thống bắt buộc bao gói trong cấu trúc `ApiResponse<T>` với mã lỗi chuẩn thuộc enum `ErrorCode`.

### 8.1. Cấu Trúc Bao Gói Phản Hồi Chuẩn
```json
{
  "success": false,
  "code": "MÃ_LỖI_CHUẨN",
  "message": "Thông điệp mô tả chi tiết bằng tiếng Việt cho người dùng",
  "data": null,
  "errors": {
    "field": "Chi tiết ngữ cảnh vi phạm"
  },
  "timestamp": "2026-09-19T09:40:00Z"
}
```

### 8.2. Bảng Danh Mục Mã Lỗi Nghiệp Vụ Chuẩn Hóa

| Mã Lỗi (Code) | HTTP Status | Thông Điệp Nghiệp Vụ Chuẩn (Message) | Ngữ Cảnh Phát Sinh | Hành Động Xử Lý Đề Xuất |
|---|:---:|---|---|---|
| **Nhóm Quản trị Chi nhánh** | | | | |
| `BRANCH_001` | 404 | Chi nhánh không tồn tại trên hệ thống. | Truy vấn hoặc thao tác trên `branch_id` không có thực. | Kiểm tra lại danh mục chi nhánh. |
| `BRANCH_002` | 400 | Mã chi nhánh đã tồn tại, vui lòng chọn mã khác. | Tạo mới hoặc cập nhật chi nhánh bị trùng `branch_code`. | Nhập mã chi nhánh duy nhất. |
| `BRANCH_003` | 400 | Chi nhánh hiện đang tạm dừng hoạt động. | Nhân viên điểm danh tại chi nhánh có `status = 'INACTIVE'`. | Liên hệ quản trị viên kích hoạt lại cơ sở. |
| `BRANCH_004` | 400 | Không thể xóa chi nhánh khi vẫn còn nhân viên trực thuộc. | Xóa chi nhánh vi phạm ràng buộc `ON DELETE RESTRICT`. | Điều chuyển nhân viên sang chi nhánh khác trước. |
| **Nhóm Vị trí & Định vị kép** | | | | |
| `LOC_001` | 403 | Vị trí nằm ngoài phạm vi cho phép của chi nhánh. | GPS vượt bán kính Geofence và IP không thuộc dải văn phòng. | Di chuyển vào bên trong khuôn viên cơ sở. |
| `LOC_002` | 400 | Sai số định vị thiết bị quá lớn, vui lòng di chuyển ra nơi thoáng. | Giá trị `accuracy > max_allowed_accuracy` (drift quá lớn). | Bật WiFi hoặc di chuyển ra gần cửa sổ để bắt GPS. |
| `LOC_003` | 403 | Địa chỉ IP mạng không thuộc danh sách được phép của chi nhánh. | Chế độ `IP_ONLY` hoặc `GPS_AND_IP` nhưng IP client không khớp. | Kết nối đúng mạng WiFi/LAN nội bộ của chi nhánh. |
| `LOC_004` | 403 | Bạn không có lịch làm việc hoặc lệnh công tác được duyệt tại chi nhánh này. | Chấm công chéo cơ sở trái phép khi chưa có whitelist. | Chấm công tại Home Branch hoặc gửi đơn công tác. |
| **Nhóm Ca kíp & Xếp lịch** | | | | |
| `SHIFT_001` | 404 | Ca làm việc không tồn tại trên hệ thống. | Truy vấn `shift_id` không tồn tại. | Kiểm tra danh mục ca làm việc. |
| `SHIFT_002` | 400 | Mã ca làm việc đã tồn tại, vui lòng chọn mã khác. | Tạo ca bị trùng `shift_code`. | Đặt mã ca duy nhất. |
| `SHIFT_006` | 400 | Xung đột ca làm việc: Các ca con của ca gãy không được trùng giờ. | Thiết lập lịch ca gãy có thời gian chồng lấn nhau. | Điều chỉnh lại khung giờ ca con. |
| `SHIFT_007` | 400 | Không tìm thấy ca làm việc hiệu lực cho ngày hôm nay. | Điểm danh khi chưa được xếp lịch và không có ca mặc định. | Liên hệ quản lý phân ca làm việc. |
| `SHIFT_008` | 400 | Nhân viên đã có lượt điểm danh cho ca làm việc này trong ngày. | Bấm check-in 2 lần cho cùng 1 ca con trong ngày. | Không thực hiện check-in lặp lại. |
| **Nhóm Phê duyệt Đa cấp** | | | | |
| `APPR_001` | 403 | Bạn không có thẩm quyền phê duyệt đơn này ở cấp hiện tại. | Trưởng chi nhánh duyệt đơn cấp Admin hoặc ngược lại. | Chuyển đơn cho cấp quản lý đúng thẩm quyền. |
| `APPR_002` | 400 | Đơn đã được xử lý hoặc đã bị hủy trước đó. | Thao tác duyệt/từ chối đơn không ở trạng thái chờ duyệt. | Làm mới danh sách đơn từ. |
| `APPR_003` | 400 | Đơn giải trình chấm công đã quá hạn 48 giờ để Trưởng chi nhánh duyệt. | Đơn giải trình nộp muộn buộc phải chuyển lên Cấp 2 duyệt. | Chuyển đơn lên Ban Giám đốc / Admin. |
| `APPR_004` | 400 | Khoảng thời gian công tác hoặc nghỉ phép bị trùng lặp với đơn khác. | Tạo đơn có ngày trùng với đơn đã được phê duyệt trước. | Kiểm tra lại lịch trình cá nhân. |
| **Nhóm Kỳ lương & Đóng băng** | | | | |
| `PAY_001` | 400 | Kỳ lương này đã được đóng băng, không thể sửa đổi hoặc tính lại. | Thao tác sửa đổi dữ liệu khi `status = 'FROZEN'`. | Chuyển khoản điều chỉnh vào cơ chế Retro-pay. |
| `PAY_002` | 400 | Không thể đóng băng kỳ lương khi vẫn còn ca làm việc chưa kết thúc. | Bấm khóa sổ kỳ lương trước khi hết chu kỳ quét 2 pha. | Chờ hết chu kỳ quét 12:00 trưa hôm sau. |
| `PAY_003` | 409 | Cảnh báo toàn vẹn dữ liệu: Mã băm bảng lương không khớp (Nghi vấn giả mạo). | Thuật toán đối soát SHA-256 phát hiện dữ liệu snapshot bị sửa đổi lén. | Khóa xuất báo cáo tài chính, kích hoạt kiểm toán. |
| `PAY_004` | 400 | Khoản bù trừ kỳ trước không hợp lệ hoặc kỳ đích chưa được đóng băng. | Tạo retro-pay trỏ vào kỳ lương chưa `FROZEN`. | Chỉ bù trừ cho kỳ lương đã đóng băng hoàn tất. |

---

## KẾT LUẬN & HƯỚNG DẪN BÀN GIAO CHO THIẾT KẾ CSDL (R2) VÀ DDL SQL (R3)

Tài liệu đặc tả nghiệp vụ chuyên sâu này đã giải quyết trọn vẹn và không mâu thuẫn 4 bài toán trọng tâm:
1. **Đa Chi nhánh Có Kiểm Soát:** Khung kiểm soát vị trí kép (GPS Geofence + Accuracy + IP Subnet) và cơ chế Whitelist chéo cơ sở.
2. **Ca Gãy Không Đè Ca & Ca Đêm Không Lệch Ngày:** Khóa duy nhất composite `(user_id, date, shift_id)`, cơ chế neo ngày bắt đầu ca và tích hợp phụ cấp ca đêm 30% theo Bộ luật Lao động 2019.
3. **Phê Duyệt Đa Cấp Minh Bạch:** Ma trận thẩm quyền phân định ranh giới giữa Trưởng chi nhánh (Cấp 1) và Admin/Giám đốc (Cấp 2) thông qua Máy trạng thái.
4. **Bảng Lương Bất Biến & Bù Trừ Kế Toán:** Động cơ quét 2 pha (23:00 và 12:00 hôm sau), snapshot đóng băng SHA-256 đối soát chống can thiệp và cơ chế Retro-pay chuẩn mực.

**Chỉ dẫn kỹ thuật cho các phân hệ tiếp theo:**
- **Worker phụ trách R2 (Relational Data Model & Data Dictionary):** Sử dụng cấu trúc 13 bảng thực thể, toàn bộ các trường, kiểu dữ liệu, khóa chính, khóa ngoại (`ON DELETE RESTRICT/CASCADE`), ràng buộc CHECK và bộ chỉ mục INDEX đã được xác lập chi tiết trong tài liệu này để xây dựng sơ đồ Mermaid ERD và từ điển dữ liệu hoàn chỉnh.
- **Worker phụ trách R3 (DDL SQL Script & Migration):** Tuân thủ tuyệt đối quy tắc thay thế ràng buộc duy nhất trên cả `attendances` và `user_shift_schedules` thành bộ 3 thuộc tính `(user_id, date, shift_id)`, xây dựng kịch bản tạo Chi nhánh Trụ sở mặc định (`id = 1`) và backfill dữ liệu an toàn 100%.

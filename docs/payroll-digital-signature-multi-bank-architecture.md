# THIẾT KẾ KIẾN TRÚC CHỮ KÝ SỐ LỆNH CHI LƯƠNG & CỔNG KẾT NỐI ĐA NGÂN HÀNG (MULTI-TENANT MULTI-BANK DISBURSEMENT)

> **Tài liệu đặc tả kiến trúc kỹ thuật & thiết kế luồng nghiệp vụ chi lương tự động qua ngân hàng bằng chữ ký số bất đối xứng (PKI - RSA 2048-bit) hỗ trợ đa doanh nghiệp (Multi-tenant) và kết nối trực tiếp các Cổng ngân hàng thật (VietinBank iConnect, Vietcombank B2B Open API, SePay Bank Hub).**

---

## 1. Kiến trúc triển khai tổng thể (Architecture)

Hệ thống được thiết kế theo mô hình **Phân lớp (Layered Architecture)** kết hợp với **Strategy Pattern / Service Provider Interface (SPI)** và **Factory Pattern** để đáp ứng hai yêu cầu cốt lõi:
1. **Multi-tenant Isolation:** Mỗi doanh nghiệp (Tenant) sở hữu một hồ sơ tài khoản trích nợ riêng, cấu hình ngân hàng liên kết riêng và một cặp khóa mã hóa bất đối xứng (Private/Public Key) độc lập.
2. **Multi-bank Provider Agnostic:** Hệ thống không phụ thuộc cứng vào bất kỳ ngân hàng nào, hỗ trợ chuyển đổi linh hoạt hoặc đồng thời nhiều ngân hàng: VietinBank iConnect, Vietcombank B2B Open API, SePay Bank Hub hoặc các ngân hàng hỗ trợ Host-to-Host / Open Banking B2B.

```
                            [ DOANH NGHIỆP / TENANT ]
               ┌──────────────────────────────────────────────────┐
               │  • Tổng Giám Đốc (Nắm giữ Private Key RSA 2048)  │
               │  • Kế toán (Lập bảng lương & nộp đơn tạm ứng)   │
               │  • Nhân viên (Có số tài khoản & mã NAPAS BIN)    │
               └────────────────────────┬─────────────────────────┘
                                        │ 
                                        ▼
                       [ TẦNG APPLICATION CORE BACKEND ]
               ┌──────────────────────────────────────────────────┐
               │ 1. Payroll Engine: Tính lương theo bl.xlsx       │
               │ 2. Digital Signing Engine: RSA-SHA256 Signer     │
               │ 3. Bank Gateway Factory: Dynamic Resolver        │
               └────────────────────────┬─────────────────────────┘
                                        │
                                        ▼
                           [ MULTI-BANK ADAPTER LAYER ]
               ┌──────────────────────────────────────────────────┐
               │  • VietinBank iConnect Provider                  │
               │    (REST API, Header: x-signature, JSON)         │
               │  • Vietcombank B2B Provider                      │
               │    (REST API / mTLS, Header: X-VCB-Signature)    │
               │  • SePay Bank Hub Provider                       │
               │    (REST API, Bearer Token, Webhook HMAC)        │
               └────────────────────────┬─────────────────────────┘
                                        │ 
              HTTP Request (JSON Payload + Header Chữ ký số)
                                        │
                                        ▼
                 [ CỔNG OPEN BANKING NGÂN HÀNG (SANDBOX / PROD) ]
               ┌──────────────────────────────────────────────────┐
               │ 1. Server Ngân hàng tự động verify chữ ký số     │
               │    bằng Public Key công ty đã đăng ký trước      │
               │ 2. Core Banking tự động trích nợ TK Công ty      │
               │ 3. Hệ thống NAPAS 24/7 chuyển tiền cho nhân viên │
               │ 4. Phản hồi Response & Bắn Webhook trạng thái    │
               └──────────────────────────────────────────────────┘
```

---

## 2. Thiết kế Chi tiết Kiến trúc Hỗ trợ Đa Ngân Hàng (Multi-Bank Gateway Architecture)

### 2.1. Sơ đồ Thiết kế Lớp (Class Diagram) & Strategy Pattern

```mermaid
classDiagram
    class BankGatewayFactory {
        -Map~String, BankDisbursementProvider~ providers
        +getProvider(String bankCode) BankDisbursementProvider
        +registerProvider(BankDisbursementProvider provider)
    }

    class BankDisbursementProvider {
        <<interface>>
        +getProviderCode()* String
        +buildCanonicalPayload(TenantBankConfig config, DisbursementManifest manifest)* String
        +signPayload(TenantBankConfig config, String canonicalPayload)* String
        +executeDisbursement(TenantBankConfig config, String signedPayload)* DisbursementResult
        +verifyBankSignature(String payload, String bankSignature, String bankPublicKey)* boolean
        +queryTransactionStatus(TenantBankConfig config, String bankTxnId)* TransactionStatus
    }

    class VietinBankProvider {
        -HttpClient httpClient
        +getProviderCode() "VIETINBANK"
        +buildCanonicalPayload() JSON VietinBank iConnect
        +signPayload() Header x-signature (SHA256withRSA)
        +executeDisbursement() Gọi API VietinBank Sandbox/Prod
        +verifyBankSignature() Đối soát chữ ký phản hồi của VietinBank
    }

    class VietcombankProvider {
        -HttpClient httpClient
        +getProviderCode() "VIETCOMBANK"
        +buildCanonicalPayload() JSON/ISO20022 VCB
        +signPayload() Header X-VCB-Signature
        +executeDisbursement() Gọi cổng VCB Open Banking
        +verifyBankSignature() Đối soát chữ ký VCB
    }

    class SePayProvider {
        -HttpClient httpClient
        +getProviderCode() "SEPAY"
        +buildCanonicalPayload() SePay Batch Transfer Body
        +signPayload() API Bearer Token + Webhook Hash
        +executeDisbursement() Bắn lệnh qua SePay Bank Hub
        +verifyBankSignature() Kiểm tra Webhook Secret Hash
    }

    class TenantBankConfig {
        +Long id
        +Long tenantId
        +String bankProvider
        +String corporateAccountNo
        +String corporateAccountName
        +String clientId
        +String clientSecret
        +String publicKey
        +String privateKey
        +String bankPublicKey
        +String apiEndpoint
        +String webhookSecret
        +boolean isDefault
    }

    class DisbursementManifest {
        +String orderCode
        +int month
        +int year
        +Long totalAmount
        +int totalEmployees
        +List~RecipientLine~ recipients
    }

    BankGatewayFactory o-- BankDisbursementProvider
    BankDisbursementProvider <|.. VietinBankProvider
    BankDisbursementProvider <|.. VietcombankProvider
    BankDisbursementProvider <|.. SePayProvider
    BankDisbursementProvider ..> TenantBankConfig : Sử dụng cấu hình
    BankDisbursementProvider ..> DisbursementManifest : Đóng gói dữ liệu
```

---

### 2.2. Ma trận So sánh & Đặc tả Kỹ thuật giữa các Ngân hàng

| Tiêu chí | VietinBank iConnect | Vietcombank B2B Open API | SePay Bank Hub |
| :--- | :--- | :--- | :--- |
| **Mã Provider (`bank_provider`)** | `VIETINBANK` | `VIETCOMBANK` | `SEPAY` |
| **Giao thức kết nối** | REST API (HTTPS) | REST API (mTLS / HTTPS) | REST API / Webhook |
| **Định dạng dữ liệu** | JSON (Chuẩn iConnect) | JSON / ISO 20022 | JSON (SePay Schema) |
| **Cơ chế Chữ ký số gửi đi** | Header `x-signature`<br>`SHA256withRSA` (Base64) | Header `X-VCB-Signature`<br>`SHA256withRSA` | Header `Authorization: Bearer`<br>+ Checksum HMAC-SHA256 |
| **Chứng thực máy khách (Client Auth)** | Header `client-id`, `client-secret` | Client Certificate (mTLS) + API Key | API Token / Secret Key |
| **Đối soát kết quả từ ngân hàng** | Chữ ký số trong response hoặc webhook từ VietinBank | Chữ ký số trong response từ VCB | Webhook secret HMAC |
| **Môi trường tích hợp** | Sandbox iConnect Portal & Production | Sandbox Open API VCB & Production | Sandbox SePay Developer Hub & Production |

---

### 2.3. Cơ chế Định tuyến Động theo Tenant (Dynamic Bank Routing per Tenant)

Khi một Tenant thực hiện phát lương:
1. Hệ thống đọc `tenant_id` của phiên đăng nhập hiện tại.
2. Truy vấn bảng `tenant_bank_configs` để lấy cấu hình chi lương mặc định (`is_default = true`) của Tenant đó.
3. Trích xuất mã `bank_provider` (ví dụ: `VIETINBANK`).
4. `BankGatewayFactory` tự động chọn bean `VietinBankProvider`.
5. `VietinBankProvider` giải mã `private_key` của Tenant, sinh chuỗi chữ ký số `x-signature` đúng format VietinBank iConnect và bắn request sang cổng Sandbox/Production của ngân hàng.

---

## 3. Các thành phần bên trong kiến trúc (Components Breakdown)

### 3.1. Cấu trúc Cơ sở Dữ liệu (Database Schema) & Quy chuẩn Bảo mật Lưu trữ

Dựa trên yêu cầu tuân thủ an toàn dữ liệu tài chính (PCI-DSS & Nghị định 13/2023/NĐ-CP):

1. **Bảng hồ sơ nhân sự `users` (Bổ sung thông tin thụ hưởng chuyển khoản):**
   * `bank_account_number`: Số tài khoản ngân hàng của nhân viên (Plaintext có index phục vụ tra cứu, tính lương; masking `****1234` trên UI).
   * `bank_account_name`: Tên chủ tài khoản in hoa không dấu (ví dụ: `PHAM DUC LONG`) để ngân hàng đối soát qua mạng NAPAS.
   * `bank_name`: Tên ngân hàng nhận (Techcombank, VietinBank, Vietcombank, MB...).
   * `bank_bin`: Mã định danh quốc gia chuẩn NAPAS (NAPAS BIN Code, ví dụ: `970415` - VietinBank, `970436` - Vietcombank).

2. **Bảng cấu hình ngân hàng doanh nghiệp `tenant_bank_configs`:**
   * `id`: Khóa chính.
   * `tenant_id`: Định danh công ty/tenant.
   * `bank_provider`: Mã định danh loại ngân hàng (`VIETINBANK`, `VIETCOMBANK`, `SEPAY`).
   * `corporate_account_no`: Số tài khoản trích nợ của công ty tại ngân hàng liên kết (Plaintext).
   * `corporate_account_name`: Tên pháp nhân công ty đứng tên tài khoản.
   * `client_id`: Mã định danh kết nối do ngân hàng cấp cho doanh nghiệp.
   * `client_secret`: Khóa bí mật API do ngân hàng cấp (**Bắt buộc mã hóa AES-256-GCM**).
   * `public_key`: Khóa công khai RSA 2048-bit của doanh nghiệp (Plaintext - đã nộp cho ngân hàng lưu trữ khi mở cổng API).
   * `private_key`: Khóa bí mật RSA 2048-bit của Giám đốc (**Bắt buộc mã hóa AES-256-GCM** bằng Server Master Key).
   * `bank_public_key`: Khóa công khai của chính Ngân hàng (Dùng để kiểm tra tính chính thống của phản hồi/webhook ngân hàng trả về).
   * `api_endpoint`: URL gateway của ngân hàng (Sandbox hoặc Production).
   * `webhook_secret`: Khóa xác thực callback từ ngân hàng (**Mã hóa AES-256-GCM**).
   * `is_default`: Đánh dấu tài khoản chi lương chính của doanh nghiệp.

3. **Bảng Lệnh chi lương & Chữ ký số `bank_disbursement_orders`:**
   * `id`: Khóa chính.
   * `tenant_id`: Định danh tenant.
   * `payroll_period_id`: Liên kết kỳ lương đã khóa sổ (`payroll_periods`).
   * `order_code`: Mã lệnh chi (Mã duy nhất Idempotency Key, ví dụ: `DISB-202610-001`).
   * `bank_provider`: Ngân hàng thụ lý lệnh chi.
   * `total_amount`: Tổng số tiền chi trả thực tế.
   * `total_recipients`: Số lượng nhân viên thụ hưởng.
   * `payload_hash`: Chuỗi băm SHA-256 của toàn bộ danh sách thanh toán.
   * `signature`: Chữ ký số điện tử Base64 (`SHA256withRSA`).
   * `signed_by_user_id`: ID của Tổng Giám Đốc đã ký.
   * `signed_at`: Thời điểm ký số.
   * `bank_transaction_id`: Mã giao dịch FT do Core Banking ngân hàng phản hồi (ví dụ: `FT26281099887711`).
   * `status`: Trạng thái xử lý (`PENDING`, `SIGNED`, `PROCESSING`, `SUCCESS`, `FAILED`).
   * `error_details`: Chi tiết lỗi nếu ngân hàng từ chối.

---

### 3.2. Các thành phần Core Backend (Spring Boot 3.2.5)

* **`DigitalSignatureService`:** Chịu trách nhiệm mật mã học (PKI Engine):
  * Sinh cặp khóa bất đối xứng RSA 2048-bit theo chuẩn X.509 (`KeyPairGenerator`).
  * Xuất khóa công khai dạng PEM (`-----BEGIN PUBLIC KEY-----`) để nộp cho ngân hàng.
  * Thực hiện ký số dữ liệu chuỗi băm bằng thuật toán `SHA256withRSA`.
  * Xác minh tính hợp lệ của chữ ký số ngân hàng trả về bằng `bank_public_key`.
* **`BankDisbursementProvider` (Interface):**
  * Hợp đồng chung định nghĩa các phương thức: `getProviderCode()`, `buildCanonicalPayload()`, `executeDisbursement()`, `verifyBankSignature()`.
* **Các Implementation cụ thể:**
  * `VietinBankDisbursementProvider`: Đóng gói request chuẩn VietinBank iConnect Open API, chèn header `x-signature` và `client-id`.
  * `VietcombankDisbursementProvider`: Đóng gói định dạng chuẩn VCB Open Banking Gateway.
  * `SePayDisbursementProvider`: Kết nối với SePay Bank Hub Webhook/Bearer Token.
* **`BankGatewayFactory`:** Đọc `tenantBankConfig` của Tenant đang yêu cầu và tự động điều phối tới đúng Provider tương ứng.
* **`BankWebhookController`:** Tiếp nhận callback bất đồng bộ từ phía Server Ngân hàng thông báo trạng thái từng giao dịch chuyển khoản.

---

### 3.3. Các thành phần Giao diện Frontend (React + Vite)

* **Trang Cấu hình Ngân hàng Doanh nghiệp (`ManageBankSettings.jsx`):**
  * Giao diện thiết lập tài khoản trích nợ cho từng Tenant.
  * Nút "Khởi tạo Cặp khóa Chữ ký số" và "Tải Chứng thư số Công khai (.PEM)".
* **Trang Bảng Lương (`Payroll.jsx`):**
  * Nút "Ký số Lệnh chi Ngân hàng" (Dành cho vai trò `ROLE_EXECUTIVE` / `ROLE_ADMIN`).
  * Modal hiển thị thông tin bảng kê thanh toán, chuỗi băm SHA-256, trạng thái ký số và mã giao dịch ngân hàng trả về theo thời gian thực.

---

## 4. Nhiệm vụ xử lý của từng thành phần (Responsibilities)

| Thành phần | Trách nhiệm xử lý |
| :--- | :--- |
| **Tổng Giám Đốc** | Duyệt bảng lương, sở hữu Private Key và thực hiện hành động Ký số phê duyệt chi lương bằng mã PIN/Passphrase bí mật. |
| **Kế toán tiền lương** | Tính toán công, xử lý tạm ứng, chuẩn bị bảng lương và trình Giám đốc phê duyệt. |
| **Payroll Engine** | Tính toán lương chính xác theo công thức mẫu doanh nghiệp `bl.xlsx`, trừ tạm ứng và bảo hiểm. |
| **Digital Signing Engine** | Sinh chuỗi băm SHA-256 chuẩn hóa (Canonical Hash), ký số bất đối xứng RSA-2048 và kiểm tra toàn vẹn dữ liệu. |
| **Bank Gateway Factory** | Xác định ngân hàng mà Tenant đã liên kết để chọn đúng Adapter xử lý tương thích. |
| **Bank Provider Adapter** | Chuyển đổi lệnh chi của doanh nghiệp thành định dạng API chuyên biệt của từng ngân hàng (VietinBank / Vietcombank / SePay). |
| **Hệ thống Ngân hàng Ngoài** | Dùng Public Key đã đăng ký trước của công ty để xác minh chữ ký; nếu hợp lệ, Core Banking tiến hành trích nợ tài khoản công ty và phát tiền cho nhân viên qua NAPAS 24/7. |

---

## 5. Lý do thiết kế & Cơ sở kỹ thuật (Why & Rationale)

### 5.1. Giải quyết bài toán Chi phí 0đ mà vẫn Chuẩn Quốc tế
* **Vấn đề đặt ra:** Nếu mua chữ ký số từ các nhà mạng công cộng (VNPT-CA, Viettel-CA, FPT-CA), chi phí duy trì hàng năm rất tốn kém và không khả thi cho môi trường dev/đồ án. Nếu tự tạo mã băm nội bộ thì bên ngoài sẽ nghi ngờ tính chính chủ.
* **Giải pháp kỹ thuật:** Ứng dụng mô hình **Đăng ký trước Khóa công khai doanh nghiệp (Corporate Pre-registered Public Key)**:
  * Khi mở tài khoản doanh nghiệp tại ngân hàng hoặc đăng ký cổng Open Banking B2B, công ty bàn giao file Public Key của Tổng Giám đốc. Ngân hàng lưu Public Key này vào Core Banking (tương đương với mẫu dấu và chữ ký sống trên giấy).
  * Khi phát sinh lệnh chi, ngân hàng dùng chính Public Key này để Verify chữ ký trong header (`x-signature`).
  * $\rightarrow$ **Chi phí bằng 0**, nhưng về mặt lý thuyết toán học (Mật mã học bất đối xứng Asymmetric Cryptography) và nghiệp vụ ngân hàng Host-to-Host (H2H), đây là giải pháp bảo mật cấp cao nhất.

### 5.2. Cơ chế Chống gian lận và Chống chối bỏ (Non-repudiation)
* Danh sách chi lương được chuẩn hóa Canonical JSON bao gồm: `[Mã kỳ, Số TK công ty, Danh sách: (STK nhận, Tên, Ngân hàng, Số tiền)]`.
* Chuỗi băm SHA-256 có đặc tính: Chỉ cần thay đổi 1 chữ số trong tài khoản hoặc 1 đồng tiền lương, chuỗi băm sẽ thay đổi hoàn toàn.
* Do chữ ký số được tạo bằng Private Key chỉ duy nhất Tổng Giám đốc nắm giữ, không ai có thể làm giả chữ ký. Nếu kế toán hoặc IT cố tình sửa số tài khoản thành tài khoản cá nhân, ngân hàng verify sẽ phát hiện chữ ký bị sai lệch và lập tức từ chối lệnh chi.

### 5.3. Đáp ứng Kiến trúc Đa Doanh nghiệp (Multi-Tenant)
* Trong môi trường SaaS nhiều công ty cùng sử dụng:
  * Mỗi công ty có thể mở tài khoản ở các ngân hàng khác nhau (Tenant 1 dùng VietinBank, Tenant 2 dùng Vietcombank, Tenant 3 dùng SePay).
  * Cấu hình ngân hàng và cặp khóa mật mã được cô lập chặt chẽ theo `tenant_id`, đảm bảo nguyên tắc bảo mật Zero Trust giữa các tenant.

### 5.4. Bản chất Cơ chế Sinh khóa & Tại sao Ngân hàng KHÔNG cấp Private Key?
* **Nguyên tắc vàng của Mật mã học bất đối xứng (PKI):** Bên nào ký thì bên đó **tự sinh cặp khóa và tuyệt đối giữ kín Private Key**.
* **Lý do Ngân hàng tuyệt đối không cấp Private Key:**
  * Nếu Ngân hàng sinh và nắm giữ Private Key của doanh nghiệp, nguyên tắc **Bất khả chối bỏ (Non-repudiation)** sẽ bị phá vỡ hoàn toàn: Giám đốc có thể phủ nhận lệnh chi và kiện ngược ngân hàng rằng nhân viên IT của ngân hàng tự ký lệnh rút tiền của công ty.
  * Vì vậy, hệ thống ERP của doanh nghiệp tự sinh cặp khóa RSA 2048-bit (`java.security.KeyPairGenerator`). Private Key được lưu trữ mã hóa nội bộ trong CSDL (`AES-256-GCM`). Doanh nghiệp chỉ trích xuất **Public Key (X.509 PEM format)** để nộp cho ngân hàng.
* **Tại sao Ngân hàng đọc được Public Key của App?**
  * Thuật toán ký số và định dạng khóa là **chuẩn quốc tế mở chung (RFC 8017 cho RSA, RFC 5280 cho X.509 PEM, FIPS 180-4 cho SHA-256)**.
  * File Public Key (`.pem`) chứa các tham số toán học chuẩn: Modulus $n$ (2048-bit) và Public Exponent $e$ (65537). Phía ngân hàng (dù viết bằng Java, C++, Go hay IBM Mainframe) đều parse ra chính xác cặp số $(n, e)$ để giải mã toán học $S^e \pmod n$.

### 5.5. So sánh Luồng Thực tế: Môi trường Sandbox vs Production

Cơ chế ký số và xác thực ở cả 2 môi trường là **đồng nhất 100% về mặt thuật toán và mã nguồn (Code 1 lần dùng mãi mãi)**:

| Bước thực hiện | Môi trường Sandbox (Dev / Test) | Môi trường Production (Thực tế ngoài đời) |
| :--- | :--- | :--- |
| **1. Sinh cặp khóa** | Hệ thống tự sinh cặp khóa RSA 2048-bit cho Tenant. | Hệ thống tự sinh cặp khóa RSA 2048-bit (hoặc lưu trong HSM bảo mật). |
| **2. Bàn giao Public Key** | Đăng nhập **Developer Portal của Ngân hàng** $\rightarrow$ Dán/Upload file `public_key.pem` vào cấu hình App. | Ký hợp đồng B2B Open Banking với Ngân hàng $\rightarrow$ Nộp file `public_key.pem` kèm hồ sơ pháp lý công ty để import vào Core Banking. |
| **3. Cấp thông tin kết nối** | Ngân hàng cấp `client-id`, `client-secret` trên giao diện Portal. | Ngân hàng bàn giao biên bản nghiệm thu kỹ thuật chứa `client-id`, `client-secret`. |
| **4. Thuật toán Ký số** | Dùng Private Key ký theo chuẩn **`SHA256withRSA`**. | Dùng Private Key ký theo chuẩn **`SHA256withRSA`** *(Không đổi 1 dòng code!)*. |
| **5. Header gửi lệnh chi** | Header: `client-id`, `x-signature`. | Header: `client-id`, `x-signature`. |
| **6. Cơ chế Verify của Bank** | Bank đọc `client-id` $\rightarrow$ Lấy Public Key đã upload từ trước ra verify toán học. | Bank đọc `client-id` $\rightarrow$ Lấy Public Key trong hồ sơ doanh nghiệp ra verify. |
| **7. Điểm khác biệt DUY NHẤT** | Endpoint Sandbox (`https://sandbox-api.vietinbank.vn`) $\rightarrow$ Trừ tiền tài khoản test ảo. | Endpoint Thật (`https://api.vietinbank.vn`) $\rightarrow$ Trích nợ tiền thật trong tài khoản doanh nghiệp. |

---

## 6. Sơ đồ tuần tự luồng triển khai (Sequence Diagram)

```mermaid
sequenceDiagram
    autonumber
    actor NV as Nhân viên
    actor KT as Kế toán
    actor GD as Tổng Giám Đốc
    participant BE as Core Backend (PKI Engine)
    participant DB as CSDL (MySQL)
    actor NH as Ngân hàng (VietinBank / VCB / SePay)

    %% GIAI ĐOẠN 1: ĐĂNG KÝ BAN ĐẦU
    rect rgb(240, 248, 255)
    Note over GD, NH: GIAI ĐOẠN 1: Thiết lập Chứng thư số & Đăng ký Ngân hàng (1 lần duy nhất)
    GD->>BE: Yêu cầu khởi tạo Cặp khóa Doanh nghiệp cho Tenant
    BE->>BE: Sinh cặp khóa RSA 2048-bit (Private Key & Public Key X.509)
    BE->>DB: Lưu Private Key (mã hóa AES-256) & Public Key vào tenant_bank_configs
    GD->>BE: Tải file Khóa công khai (company_public_key.pem)
    GD->>NH: Đăng ký cổng B2B API kèm file Public Key
    NH->>NH: Lưu Public Key của Doanh nghiệp vào Core Banking để đối soát
    end

    %% GIAI ĐOẠN 2: THIẾT LẬP TÀI KHOẢN NHÂN SỰ
    rect rgb(245, 255, 250)
    Note over NV, DB: GIAI ĐOẠN 2: Cập nhật Thông tin Ngân hàng Thụ hưởng
    NV->>BE: Khai báo STK, Tên chủ TK (in hoa), Ngân hàng, Mã NAPAS BIN
    BE->>DB: Lưu thông tin thụ hưởng vào bảng users
    end

    %% GIAI ĐOẠN 3: TÍNH LƯƠNG & KHÓA SỔ
    rect rgb(255, 250, 240)
    Note over KT, GD: GIAI ĐOẠN 3: Lập Bảng Lương & Khóa sổ Kỳ
    KT->>BE: Tính toán lương theo bl.xlsx (Công 26 ngày, Chủ nhật x2, OT, trừ Tạm ứng & BHXH)
    KT->>GD: Trình bảng lương hoàn tất
    GD->>BE: Khóa sổ kỳ lương bất biến (LOCKED)
    BE->>DB: Lưu Snapshot bất biến và khởi tạo Lệnh chi lương (bank_disbursement_orders)
    end

    %% GIAI ĐOẠN 4: KÝ SỐ LỆNH CHI
    rect rgb(255, 240, 245)
    Note over GD, BE: GIAI ĐOẠN 4: Giám đốc Ký số Lệnh chi phát lương
    GD->>BE: Bấm "Ký số Lệnh chi Ngân hàng" (Nhập PIN/Passphrase xác nhận)
    BE->>DB: Lấy Private Key của Tenant (giải mã AES-256)
    BE->>BE: Chuẩn hóa dữ liệu lệnh chi -> Băm SHA-256 Canonical Hash
    BE->>BE: Dùng Private Key ký lên SHA-256 Hash -> Sinh Signature (Base64)
    BE->>DB: Cập nhật Signature và trạng thái SIGNED
    BE-->>GD: Thông báo ký số thành công, sẵn sàng bắn lệnh sang ngân hàng
    end

    %% GIAI ĐOẠN 5: NGÂN HÀNG TIẾP NHẬN & PHÁT LƯƠNG
    rect rgb(240, 255, 240)
    Note over BE, NH: GIAI ĐOẠN 5: Gửi API sang Ngân hàng & Tự động Giải ngân
    BE->>NH: HTTP POST /disbursement (Body: JSON Payload, Header: x-signature, client-id)
    NH->>NH: Dùng Public Key đã đăng ký trước đối soát chữ ký x-signature
    alt Chữ ký hợp lệ 100% (Dữ liệu toàn vẹn)
        NH->>NH: Core Banking trích nợ tài khoản công ty -> Chuyển tiền NAPAS 24/7 đến từng nhân viên
        NH-->>BE: Phản hồi HTTP 200 OK (Mã GD: FT-998877)
        BE->>DB: Cập nhật Lệnh chi = SUCCESS, lưu FT Code
        NH-->>NV: Tài khoản nhân viên nhận tiền lương tức thì!
    else Dữ liệu bị chỉnh sửa trái phép (Sai số tiền hoặc sai STK)
        NH-->>BE: Phản hồi HTTP 400/401: Invalid Signature
        BE->>DB: Cập nhật Lệnh chi = FAILED (Chữ ký không hợp lệ)
    end
    end
```

---

## 7. Kịch bản Kiểm thử & Nghiệm thu (Verification Matrix)

1. **Kiểm thử Sinh cặp khóa PKI:** Khởi tạo cặp khóa RSA 2048-bit, kiểm tra tính hợp lệ của định dạng Public Key X.509 PEM bằng OpenSSL.
2. **Kiểm thử Ký số Toàn vẹn:** Ký số một bảng kê chi lương mẫu, verify chữ ký số bằng Public Key thành công 100%.
3. **Kiểm thử Chống gian lận (Anti-tampering Test):**
   * Giả lập tình huống tấn công: Sửa đổi 1 chữ số trong tài khoản ngân hàng hoặc tăng 10.000 VNĐ tiền lương của 1 nhân viên sau khi Giám đốc đã ký.
   * Cổng ngân hàng thực hiện verify $\rightarrow$ Thuật toán toán học lập tức trả về `FALSE` (Chữ ký bị vỡ), hệ thống chặn giải ngân thành công.
4. **Kiểm thử Multi-tenant Routing:**
   * Tenant A cấu hình VietinBank $\rightarrow$ Điều phối gọi `VietinBankDisbursementProvider`.
   * Tenant B cấu hình SePay $\rightarrow$ Điều phối gọi `SePayDisbursementProvider`.
5. **Kiểm thử Xử lý Callback/Webhook:** Giả lập webhook thông báo giải ngân thành công từ ngân hàng và cập nhật trạng thái lệnh chi trên hệ thống.

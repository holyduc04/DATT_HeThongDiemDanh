package com.attendance.module.system.service;

import com.attendance.module.auth.model.User;
import com.attendance.module.system.dto.DigitalSignatureKeyResponseDTO;
import com.attendance.module.system.dto.DigitalSignatureVerifyRequestDTO;
import com.attendance.module.system.dto.DigitalSignatureVerifyResponseDTO;

import com.attendance.enums.DisbursementOrderStatus;
import com.attendance.enums.PayrollPeriodStatus;
import com.attendance.module.payroll.dto.DisbursementOrderResponseDTO;
import com.attendance.module.payroll.model.BankDisbursementOrder;
import com.attendance.module.payroll.model.PayrollPeriod;
import com.attendance.module.payroll.model.PayrollSnapshot;

import com.attendance.exception.AppException;
import com.attendance.enums.ErrorCode;
import com.attendance.module.payroll.repository.BankDisbursementOrderRepository;
import com.attendance.module.payroll.repository.PayrollPeriodRepository;
import com.attendance.module.payroll.repository.PayrollSnapshotRepository;
import com.attendance.module.system.model.SystemMetadata;
import com.attendance.module.system.repository.SystemMetadataRepository;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.time.LocalDateTime;
import java.util.*;

@Slf4j
@Service
@RequiredArgsConstructor
public class DigitalSignatureService {

    public static final String BANK_PKI_CONFIG_GROUP = "BANK_PKI";
    public static final String BANK_PKI_CONFIG_KEY = "bank.default.config";

    private final SystemMetadataRepository systemMetadataRepository;
    private final BankDisbursementOrderRepository bankDisbursementOrderRepository;
    private final PayrollPeriodRepository payrollPeriodRepository;
    private final PayrollSnapshotRepository payrollSnapshotRepository;

    @Value("${attendance.digital-signature.secret-key:attendance-digital-signature-aes256-key-32b!}")
    private String serverAesSecretKey;

    private static final String RSA_ALGORITHM = "RSA";
    private static final String SIGNATURE_ALGORITHM = "SHA256withRSA";
    private static final String AES_GCM_ALGORITHM = "AES/GCM/NoPadding";
    private static final int AES_GCM_IV_LENGTH_BYTES = 12; // 96-bit IV
    private static final int AES_GCM_TAG_LENGTH_BITS = 128; // 128-bit authentication tag

    private final ObjectMapper canonicalObjectMapper = new ObjectMapper()
            .configure(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS, true);

    // =========================================================================
    // 1. MẬT MÃ CỐT LÕI (CORE CRYPTOGRAPHY)
    // =========================================================================

    /**
     * Sinh cặp khóa RSA 2048-bit tiêu chuẩn công nghiệp
     */
    public KeyPair generateRsaKeyPair() {
        try {
            KeyPairGenerator keyGen = KeyPairGenerator.getInstance(RSA_ALGORITHM);
            keyGen.initialize(2048, new SecureRandom());
            return keyGen.generateKeyPair();
        } catch (NoSuchAlgorithmException e) {
            log.error("Lỗi khởi tạo RSA KeyPairGenerator: {}", e.getMessage(), e);
            throw new AppException(ErrorCode.INTERNAL_SERVER_ERROR, "Không thể khởi tạo thuật toán sinh khóa RSA 2048-bit");
        }
    }

    /**
     * Xuất Public Key chuẩn X.509 định dạng PEM
     */
    public String exportPublicKeyToPem(PublicKey publicKey) {
        String base64 = Base64.getMimeEncoder(64, new byte[]{'\n'}).encodeToString(publicKey.getEncoded());
        return "-----BEGIN PUBLIC KEY-----\n" + base64 + "\n-----END PUBLIC KEY-----";
    }

    /**
     * Xuất Private Key chuẩn PKCS#8 định dạng PEM
     */
    public String exportPrivateKeyToPem(PrivateKey privateKey) {
        String base64 = Base64.getMimeEncoder(64, new byte[]{'\n'}).encodeToString(privateKey.getEncoded());
        return "-----BEGIN PRIVATE KEY-----\n" + base64 + "\n-----END PRIVATE KEY-----";
    }

    /**
     * Chuyển đổi chuỗi Public Key PEM thành đối tượng PublicKey
     */
    public PublicKey parsePublicKeyFromPem(String pem) {
        try {
            String sanitized = pem.replace("-----BEGIN PUBLIC KEY-----", "")
                    .replace("-----END PUBLIC KEY-----", "")
                    .replaceAll("\\s+", "");
            byte[] keyBytes = Base64.getDecoder().decode(sanitized);
            X509EncodedKeySpec keySpec = new X509EncodedKeySpec(keyBytes);
            KeyFactory keyFactory = KeyFactory.getInstance(RSA_ALGORITHM);
            return keyFactory.generatePublic(keySpec);
        } catch (Exception e) {
            log.error("Lỗi phân tích Public Key PEM: {}", e.getMessage());
            throw new AppException(ErrorCode.INVALID_REQUEST, "Public Key không đúng định dạng X.509 PEM hợp lệ: " + e.getMessage());
        }
    }

    /**
     * Chuyển đổi chuỗi Private Key PEM thành đối tượng PrivateKey
     */
    public PrivateKey parsePrivateKeyFromPem(String pem) {
        try {
            String sanitized = pem.replace("-----BEGIN PRIVATE KEY-----", "")
                    .replace("-----END PRIVATE KEY-----", "")
                    .replaceAll("\\s+", "");
            byte[] keyBytes = Base64.getDecoder().decode(sanitized);
            PKCS8EncodedKeySpec keySpec = new PKCS8EncodedKeySpec(keyBytes);
            KeyFactory keyFactory = KeyFactory.getInstance(RSA_ALGORITHM);
            return keyFactory.generatePrivate(keySpec);
        } catch (Exception e) {
            log.error("Lỗi phân tích Private Key PEM: {}", e.getMessage());
            throw new AppException(ErrorCode.INVALID_REQUEST, "Private Key không đúng định dạng PKCS#8 PEM hợp lệ: " + e.getMessage());
        }
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class BankPkiConfig {
        @Builder.Default
        private String bankProvider = "VIETINBANK";
        private String corporateAccountNo;
        private String corporateAccountName;
        private String clientId;
        private String clientSecret;
        private String publicKey;
        private String privateKey;
        private String bankPublicKey;
        private String apiEndpoint;
        private String webhookSecret;
    }

    private BankPkiConfig parseBankConfig(SystemMetadata metadata) {
        if (metadata == null || metadata.getConfigValue() == null || metadata.getConfigValue().isBlank()) {
            return BankPkiConfig.builder().build();
        }
        try {
            return canonicalObjectMapper.readValue(metadata.getConfigValue(), BankPkiConfig.class);
        } catch (JsonProcessingException e) {
            log.error("Lỗi phân tích cấu hình ngân hàng PKI từ system_metadata: {}", e.getMessage());
            throw new AppException(ErrorCode.INTERNAL_SERVER_ERROR, "Dữ liệu cấu hình ngân hàng & chữ ký số không hợp lệ");
        }
    }

    private String serializeBankConfig(BankPkiConfig config) {
        try {
            return canonicalObjectMapper.writeValueAsString(config);
        } catch (JsonProcessingException e) {
            log.error("Lỗi tuần tự hóa cấu hình ngân hàng PKI: {}", e.getMessage());
            throw new AppException(ErrorCode.INTERNAL_SERVER_ERROR, "Không thể lưu cấu hình ngân hàng & chữ ký số");
        }
    }

    public PrivateKey getTenantPrivateKey(Long tenantId) {
        if (tenantId == null) return null;
        SystemMetadata metadata = systemMetadataRepository.findByConfigKey(BANK_PKI_CONFIG_KEY).orElse(null);
        if (metadata == null) return null;
        try {
            BankPkiConfig config = parseBankConfig(metadata);
            if (config.getPrivateKey() == null) return null;
            String pem = decryptAesGcm(config.getPrivateKey(), serverAesSecretKey);
            return parsePrivateKeyFromPem(pem);
        } catch (Exception e) {
            log.warn("Không thể giải mã private key của tenant {}: {}", tenantId, e.getMessage());
            return null;
        }
    }

    /**
     * Ký số chuỗi dữ liệu (Canonical JSON) bằng thuật toán SHA256withRSA -> Base64
     */
    public String signSha256WithRsa(String payload, PrivateKey privateKey) {
        try {
            Signature signer = Signature.getInstance(SIGNATURE_ALGORITHM);
            signer.initSign(privateKey);
            signer.update(payload.getBytes(StandardCharsets.UTF_8));
            byte[] signatureBytes = signer.sign();
            return Base64.getEncoder().encodeToString(signatureBytes);
        } catch (Exception e) {
            log.error("Lỗi ký số dữ liệu: {}", e.getMessage(), e);
            throw new AppException(ErrorCode.INTERNAL_SERVER_ERROR, "Không thể tạo chữ ký số: " + e.getMessage());
        }
    }

    /**
     * Xác thực tính hợp lệ của chữ ký số bằng Public Key (SHA256withRSA)
     */
    public boolean verifySha256WithRsa(String payload, String base64Signature, PublicKey publicKey) {
        try {
            Signature verifier = Signature.getInstance(SIGNATURE_ALGORITHM);
            verifier.initVerify(publicKey);
            verifier.update(payload.getBytes(StandardCharsets.UTF_8));
            byte[] sigBytes = Base64.getDecoder().decode(base64Signature.trim());
            return verifier.verify(sigBytes);
        } catch (Exception e) {
            log.warn("Xác thực chữ ký số thất bại hoặc chữ ký không hợp lệ: {}", e.getMessage());
            return false;
        }
    }

    /**
     * Tính mã băm SHA-256 (64 hex characters lowercase)
     */
    public String sha256Hex(String data) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(data.getBytes(StandardCharsets.UTF_8));
            StringBuilder hexString = new StringBuilder();
            for (byte b : hash) {
                String hex = Integer.toHexString(0xff & b);
                if (hex.length() == 1) {
                    hexString.append('0');
                }
                hexString.append(hex);
            }
            return hexString.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new AppException(ErrorCode.INTERNAL_SERVER_ERROR, "Thuật toán SHA-256 không khả dụng");
        }
    }

    // =========================================================================
    // 2. MÃ HÓA ĐỐI XỨNG AES-256-GCM (BẢO VỆ PRIVATE KEY VÀ CLIENT SECRET)
    // =========================================================================

    /**
     * Mã hóa AES-256-GCM chuỗi plain text với secret key máy chủ
     */
    public String encryptAesGcm(String plainText, String secretKey) {
        if (plainText == null) return null;
        try {
            byte[] keyBytes = derive256BitKey(secretKey);
            SecretKeySpec secretKeySpec = new SecretKeySpec(keyBytes, "AES");

            byte[] iv = new byte[AES_GCM_IV_LENGTH_BYTES];
            SecureRandom random = new SecureRandom();
            random.nextBytes(iv);

            Cipher cipher = Cipher.getInstance(AES_GCM_ALGORITHM);
            GCMParameterSpec spec = new GCMParameterSpec(AES_GCM_TAG_LENGTH_BITS, iv);
            cipher.init(Cipher.ENCRYPT_MODE, secretKeySpec, spec);

            byte[] cipherText = cipher.doFinal(plainText.getBytes(StandardCharsets.UTF_8));

            byte[] combined = new byte[iv.length + cipherText.length];
            System.arraycopy(iv, 0, combined, 0, iv.length);
            System.arraycopy(cipherText, 0, combined, iv.length, cipherText.length);

            return Base64.getEncoder().encodeToString(combined);
        } catch (Exception e) {
            log.error("Lỗi mã hóa AES-256-GCM: {}", e.getMessage(), e);
            throw new AppException(ErrorCode.INTERNAL_SERVER_ERROR, "Lỗi mã hóa dữ liệu bảo mật AES-256: " + e.getMessage());
        }
    }

    /**
     * Giải mã AES-256-GCM
     */
    public String decryptAesGcm(String cipherTextBase64, String secretKey) {
        if (cipherTextBase64 == null) return null;
        try {
            byte[] combined = Base64.getDecoder().decode(cipherTextBase64.trim());
            if (combined.length < AES_GCM_IV_LENGTH_BYTES + (AES_GCM_TAG_LENGTH_BITS / 8)) {
                throw new IllegalArgumentException("Dữ liệu mã hóa không hợp lệ (độ dài quá ngắn)");
            }

            byte[] keyBytes = derive256BitKey(secretKey);
            SecretKeySpec secretKeySpec = new SecretKeySpec(keyBytes, "AES");

            byte[] iv = new byte[AES_GCM_IV_LENGTH_BYTES];
            System.arraycopy(combined, 0, iv, 0, AES_GCM_IV_LENGTH_BYTES);

            int cipherLength = combined.length - AES_GCM_IV_LENGTH_BYTES;
            byte[] cipherText = new byte[cipherLength];
            System.arraycopy(combined, AES_GCM_IV_LENGTH_BYTES, cipherText, 0, cipherLength);

            Cipher cipher = Cipher.getInstance(AES_GCM_ALGORITHM);
            GCMParameterSpec spec = new GCMParameterSpec(AES_GCM_TAG_LENGTH_BITS, iv);
            cipher.init(Cipher.DECRYPT_MODE, secretKeySpec, spec);

            byte[] plainBytes = cipher.doFinal(cipherText);
            return new String(plainBytes, StandardCharsets.UTF_8);
        } catch (Exception e) {
            log.error("Lỗi giải mã AES-256-GCM: {}", e.getMessage(), e);
            throw new AppException(ErrorCode.INTERNAL_SERVER_ERROR, "Không thể giải mã dữ liệu bảo mật (sai khóa hoặc dữ liệu bị hỏng)");
        }
    }

    private byte[] derive256BitKey(String secretKey) throws NoSuchAlgorithmException {
        MessageDigest sha = MessageDigest.getInstance("SHA-256");
        return sha.digest(secretKey.getBytes(StandardCharsets.UTF_8));
    }

    // =========================================================================
    // 3. CANONICAL PAYLOAD CHO BẢNG LƯƠNG
    // =========================================================================

    /**
     * Xây dựng chuỗi JSON chuẩn hóa (Canonical JSON) từ dữ liệu kỳ lương và các bản ghi snapshot
     */
    public String buildCanonicalPayrollPayload(PayrollPeriod period, List<PayrollSnapshot> snapshots) {
        try {
            Map<String, Object> canonicalMap = new TreeMap<>();
            canonicalMap.put("tenantId", 1L);
            canonicalMap.put("periodId", period.getId());
            canonicalMap.put("month", period.getMonth());
            canonicalMap.put("year", period.getYear());
            canonicalMap.put("totalAmount", period.getTotalFund());
            canonicalMap.put("totalRecipients", snapshots.size());

            List<Map<String, Object>> recipientList = new ArrayList<>();
            List<PayrollSnapshot> sortedSnapshots = new ArrayList<>(snapshots);
            sortedSnapshots.sort(Comparator.comparing(s -> s.getEmployeeCode() != null ? s.getEmployeeCode() : ""));

            for (PayrollSnapshot snapshot : sortedSnapshots) {
                Map<String, Object> rec = new TreeMap<>();
                rec.put("employeeCode", snapshot.getEmployeeCode());
                rec.put("fullName", snapshot.getFullName());
                rec.put("finalSalary", snapshot.getFinalSalary() != null ? snapshot.getFinalSalary() : 0L);

                User user = snapshot.getUser();
                rec.put("bankAccountNumber", user != null && user.getBankAccountNumber() != null ? user.getBankAccountNumber() : "");
                rec.put("bankAccountName", user != null && user.getBankAccountName() != null ? user.getBankAccountName() : "");
                rec.put("bankName", user != null && user.getBankName() != null ? user.getBankName() : "");
                rec.put("bankBin", user != null && user.getBankBin() != null ? user.getBankBin() : "");

                recipientList.add(rec);
            }

            canonicalMap.put("recipients", recipientList);

            return canonicalObjectMapper.writeValueAsString(canonicalMap);
        } catch (JsonProcessingException e) {
            log.error("Lỗi chuẩn hóa Canonical JSON: {}", e.getMessage(), e);
            throw new AppException(ErrorCode.INTERNAL_SERVER_ERROR, "Lỗi tạo Canonical JSON bảng lương: " + e.getMessage());
        }
    }

    // =========================================================================
    // 4. NGHIỆP VỤ QUẢN LÝ KHÓA VÀ KÝ SỐ CHI LƯƠNG (BUSINESS LOGIC)
    // =========================================================================

    /**
     * Khởi tạo hoặc tái tạo cặp khóa RSA 2048-bit cho Tenant
     */
    @Transactional
    public DigitalSignatureKeyResponseDTO generateAndSaveTenantKeyPair(Long tenantId, String bankProvider) {
        if (tenantId == null) {
            throw new AppException(ErrorCode.INVALID_REQUEST, "Thiếu tenantId");
        }

        String provider = (bankProvider != null && !bankProvider.isBlank()) ? bankProvider.toUpperCase() : "VIETINBANK";

        SystemMetadata metadata = systemMetadataRepository.findByConfigKey(BANK_PKI_CONFIG_KEY)
                .orElseGet(() -> SystemMetadata.builder()
                        .configGroup(BANK_PKI_CONFIG_GROUP)
                        .configKey(BANK_PKI_CONFIG_KEY)
                        .configName("Cấu hình ngân hàng & chữ ký số PKI mặc định")
                        .dataType("JSON")
                        .description("Cấu hình kết nối ngân hàng và cặp khóa RSA PKI (dùng nội bộ bởi DigitalSignatureService)")
                        .isSystem(true)
                        .build());

        BankPkiConfig bankConfig = parseBankConfig(metadata);
        if (bankConfig.getPrivateKey() != null && !bankConfig.getPrivateKey().isBlank()) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Doanh nghiệp đã có khóa ký. Không thể khởi tạo đè lên khóa đang dùng.");
        }

        KeyPair keyPair = generateRsaKeyPair();
        String publicKeyPem = exportPublicKeyToPem(keyPair.getPublic());
        String privateKeyPem = exportPrivateKeyToPem(keyPair.getPrivate());

        String encryptedPrivateKey = encryptAesGcm(privateKeyPem, serverAesSecretKey);

        bankConfig.setBankProvider(provider);
        bankConfig.setPublicKey(publicKeyPem);
        bankConfig.setPrivateKey(encryptedPrivateKey);

        metadata.setConfigValue(serializeBankConfig(bankConfig));
        systemMetadataRepository.save(metadata);

        log.info("Đã sinh và lưu thành công cặp khóa RSA 2048-bit cho Tenant {}", tenantId);

        return DigitalSignatureKeyResponseDTO.builder()
                .bankProvider(bankConfig.getBankProvider())
                .corporateAccountNo(bankConfig.getCorporateAccountNo())
                .corporateAccountName(bankConfig.getCorporateAccountName())
                .publicKeyPem(publicKeyPem)
                .updatedAt(LocalDateTime.now())
                .message("Khởi tạo cặp khóa PKI RSA 2048-bit thành công. Private Key đã được bảo vệ bằng AES-256-GCM.")
                .build();
    }

    /**
     * Lấy thông tin Public Key của Tenant
     */
    @Transactional(readOnly = true)
    public DigitalSignatureKeyResponseDTO getTenantPublicKey(Long tenantId) {
        SystemMetadata metadata = systemMetadataRepository.findByConfigKey(BANK_PKI_CONFIG_KEY)
                .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND, "Chưa tìm thấy cấu hình ngân hàng & chữ ký số cho tổ chức này."));
        BankPkiConfig bankConfig = parseBankConfig(metadata);

        if (bankConfig.getPublicKey() == null || bankConfig.getPublicKey().isBlank()) {
            throw new AppException(ErrorCode.RESOURCE_NOT_FOUND, "Tổ chức chưa khởi tạo cặp khóa ký số. Vui lòng tạo khóa trước khi sử dụng.");
        }

        return DigitalSignatureKeyResponseDTO.builder()
                .bankProvider(bankConfig.getBankProvider())
                .corporateAccountNo(bankConfig.getCorporateAccountNo())
                .corporateAccountName(bankConfig.getCorporateAccountName())
                .publicKeyPem(bankConfig.getPublicKey())
                .updatedAt(metadata.getUpdatedAt() != null ? metadata.getUpdatedAt().toLocalDateTime() : null)
                .message("Lấy Public Key thành công")
                .build();
    }

    @Transactional
    public DisbursementOrderResponseDTO signPayrollPeriod(Long periodId, Integer month, Integer year, Long tenantId, User signer) {
        if (periodId == null) {
            if (month != null && year != null) {
                PayrollPeriod period = payrollPeriodRepository.findByMonthAndYear(month, year)
                        .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy kỳ lương Tháng " + month + "/" + year));
                periodId = period.getId();
            } else {
                throw new AppException(ErrorCode.INVALID_REQUEST, "Thiếu periodId hoặc (month, year)");
            }
        }
        return signPayrollPeriod(periodId, tenantId, signer);
    }

    /**
     * Ký số bảng lương của kỳ lương đã LOCKED
     */
    @Transactional
    public DisbursementOrderResponseDTO signPayrollPeriod(Long periodId, Long tenantId, User signer) {
        if (periodId == null || tenantId == null) {
            throw new AppException(ErrorCode.INVALID_REQUEST, "Thiếu periodId hoặc tenantId");
        }

        PayrollPeriod period = payrollPeriodRepository.findById(periodId)
                .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy kỳ lương hợp lệ trong tổ chức!"));

        if (!com.attendance.enums.PayrollPeriodStatus.LOCKED.matches(period.getStatus())) {
            throw new AppException(ErrorCode.INVALID_REQUEST, "Bảng lương chưa được khóa sổ! Kỳ lương phải ở trạng thái LOCKED mới được phép ký số phát lệnh chi.");
        }

        SystemMetadata metadata = systemMetadataRepository.findByConfigKey(BANK_PKI_CONFIG_KEY)
                .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND, "Chưa thiết lập chữ ký số cho Tenant. Vui lòng khởi tạo cặp khóa trước!"));
        BankPkiConfig bankConfig = parseBankConfig(metadata);

        if (bankConfig.getPrivateKey() == null || bankConfig.getPrivateKey().isBlank()) {
            throw new AppException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy Private Key của Tenant. Vui lòng khởi tạo lại cặp khóa!");
        }

        // 1. Giải mã Private Key bằng AES-256-GCM
        String privateKeyPem = decryptAesGcm(bankConfig.getPrivateKey(), serverAesSecretKey);
        PrivateKey privateKey = parsePrivateKeyFromPem(privateKeyPem);

        // 2. Lấy danh sách snapshot chi tiết lương
        List<PayrollSnapshot> snapshots = payrollSnapshotRepository.findByPeriodId(periodId);
        if (snapshots.isEmpty()) {
            throw new AppException(ErrorCode.INVALID_REQUEST, "Kỳ lương chưa có dữ liệu bảng lương snapshot!");
        }

        // 3. Xây dựng Canonical JSON và băm SHA-256
        String canonicalPayload = buildCanonicalPayrollPayload(period, snapshots);
        String payloadHash = sha256Hex(canonicalPayload);

        // 4. Ký số SHA256withRSA
        String signature = signSha256WithRsa(canonicalPayload, privateKey);

        // 5. Chuẩn bị lưu bản ghi BankDisbursementOrder
        BankDisbursementOrder order = bankDisbursementOrderRepository.findByPeriodId(periodId)
                .orElse(BankDisbursementOrder.builder()
                        .periodId(periodId)
                        .orderCode("DSB-" + tenantId + "-" + period.getMonth() + period.getYear() + "-" + System.currentTimeMillis() / 1000)
                        .bankProvider(bankConfig.getBankProvider())
                        .build());

        order.setTotalAmount(period.getTotalFund());
        order.setTotalRecipients(snapshots.size());
        order.setPayloadHash(payloadHash);
        order.setSignature(signature);
        order.setSignedByUserId(signer.getId());
        order.setSignedByName(signer.getFullName());
        order.setSignedAt(LocalDateTime.now());
        order.setStatus(com.attendance.enums.DisbursementOrderStatus.SIGNED);

        BankDisbursementOrder savedOrder = bankDisbursementOrderRepository.save(order);

        log.info("Tenant {} đã ký số thành công Lệnh chi lương kỳ ID={} (Tháng {}/{}), OrderCode={}",
                tenantId, periodId, period.getMonth(), period.getYear(), savedOrder.getOrderCode());

        return mapToDisbursementDTO(savedOrder, period);
    }

    /**
     * Lấy thông tin Lệnh chi và Chữ ký số của kỳ lương
     */
    @Transactional(readOnly = true)
    public DisbursementOrderResponseDTO getDisbursementOrderByPeriod(Long periodId, Long tenantId) {
        BankDisbursementOrder order = bankDisbursementOrderRepository.findByPeriodId(periodId)
                .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND, "Chưa tìm thấy lệnh chi lương ký số cho kỳ lương này!"));

        PayrollPeriod period = payrollPeriodRepository.findById(periodId).orElse(null);

        return mapToDisbursementDTO(order, period);
    }

    /**
     * Lấy thông tin Lệnh chi và Chữ ký số theo tháng và năm
     */
    @Transactional(readOnly = true)
    public DisbursementOrderResponseDTO getDisbursementOrderByMonthAndYear(Integer month, Integer year, Long tenantId) {
        PayrollPeriod period = payrollPeriodRepository.findByMonthAndYear(month, year)
                .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND, "Chưa tìm thấy kỳ lương Tháng " + month + "/" + year));
        return getDisbursementOrderByPeriod(period.getId(), tenantId);
    }

    /**
     * Xác thực tính toàn vẹn và chữ ký số của kỳ lương
     */
    @Transactional(readOnly = true)
    public DigitalSignatureVerifyResponseDTO verifyPayrollSignature(DigitalSignatureVerifyRequestDTO request, Long tenantId) {
        // Trường hợp 1: Verify theo periodId (hoặc month/year) đã lưu trữ trong hệ thống
        Long periodId = request.getPeriodId();
        if (periodId == null && request.getMonth() != null && request.getYear() != null) {
            PayrollPeriod p = payrollPeriodRepository.findByMonthAndYear(request.getMonth(), request.getYear())
                    .orElse(null);
            if (p != null) {
                periodId = p.getId();
            }
        }

        if (periodId != null) {
            BankDisbursementOrder order = bankDisbursementOrderRepository.findByPeriodId(periodId)
                    .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND, "Kỳ lương chưa có lệnh chi lương ký số để kiểm tra!"));

            PayrollPeriod period = payrollPeriodRepository.findById(periodId)
                    .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy thông tin kỳ lương!"));

            SystemMetadata metadata = systemMetadataRepository.findByConfigKey(BANK_PKI_CONFIG_KEY)
                    .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND, "Chưa có Public Key để xác thực!"));
            BankPkiConfig bankConfig = parseBankConfig(metadata);

            if (bankConfig.getPublicKey() == null || bankConfig.getPublicKey().isBlank()) {
                throw new AppException(ErrorCode.RESOURCE_NOT_FOUND, "Public Key của tổ chức không tồn tại!");
            }

            PublicKey publicKey = parsePublicKeyFromPem(bankConfig.getPublicKey());

            List<PayrollSnapshot> snapshots = payrollSnapshotRepository.findByPeriodId(periodId);
            String currentCanonicalPayload = buildCanonicalPayrollPayload(period, snapshots);
            String currentHash = sha256Hex(currentCanonicalPayload);

            // 1. Kiểm tra mã băm đối chiếu
            if (!currentHash.equalsIgnoreCase(order.getPayloadHash())) {
                log.warn("Cảnh báo giả mạo: Hash bảng lương hiện tại ({}) không khớp với hash lúc ký ({})!",
                        currentHash, order.getPayloadHash());
                return DigitalSignatureVerifyResponseDTO.builder()
                        .valid(false)
                        .orderCode(order.getOrderCode())
                        .payloadHash(currentHash)
                        .message("Dữ liệu bảng lương đã bị chỉnh sửa sau thời điểm ký số! Cảnh báo vi phạm toàn vẹn (Anti-tampering alert).")
                        .build();
            }

            // 2. Kiểm tra chữ ký số RSA-SHA256
            boolean signatureValid = verifySha256WithRsa(currentCanonicalPayload, order.getSignature(), publicKey);

            if (signatureValid) {
                return DigitalSignatureVerifyResponseDTO.builder()
                        .valid(true)
                        .orderCode(order.getOrderCode())
                        .payloadHash(currentHash)
                        .message("Chữ ký số hoàn toàn HỢP LỆ! Dữ liệu bảng lương được niêm phong toàn vẹn và chứng thực bởi đại diện doanh nghiệp.")
                        .build();
            } else {
                return DigitalSignatureVerifyResponseDTO.builder()
                        .valid(false)
                        .orderCode(order.getOrderCode())
                        .payloadHash(currentHash)
                        .message("Chữ ký số KHÔNG HỢP LỆ! Khóa ký không khớp hoặc chữ ký bị sai lệch.")
                        .build();
            }
        }

        // Trường hợp 2: Verify trực tiếp từ raw payload và signature truyền vào
        if (request.getPayload() != null && request.getSignature() != null) {
            String pem = request.getPublicKeyPem();
            if (pem == null || pem.isBlank()) {
                SystemMetadata metadata = systemMetadataRepository.findByConfigKey(BANK_PKI_CONFIG_KEY)
                        .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy Public Key mặc định!"));
                pem = parseBankConfig(metadata).getPublicKey();
            }

            PublicKey publicKey = parsePublicKeyFromPem(pem);
            boolean valid = verifySha256WithRsa(request.getPayload(), request.getSignature(), publicKey);
            String hash = sha256Hex(request.getPayload());

            return DigitalSignatureVerifyResponseDTO.builder()
                    .valid(valid)
                    .payloadHash(hash)
                    .message(valid ? "Chữ ký số hợp lệ với payload cung cấp" : "Chữ ký số không hợp lệ")
                    .build();
        }

        throw new AppException(ErrorCode.INVALID_REQUEST, "Cần cung cấp periodId hoặc cặp (payload, signature) để xác thực!");
    }

    private DisbursementOrderResponseDTO mapToDisbursementDTO(BankDisbursementOrder order, PayrollPeriod period) {
        return DisbursementOrderResponseDTO.builder()
                .id(order.getId())
                .periodId(order.getPeriodId())
                .month(period != null ? period.getMonth() : null)
                .year(period != null ? period.getYear() : null)
                .orderCode(order.getOrderCode())
                .bankProvider(order.getBankProvider())
                .totalAmount(order.getTotalAmount())
                .totalRecipients(order.getTotalRecipients())
                .payloadHash(order.getPayloadHash())
                .signature(order.getSignature())
                .signedByUserId(order.getSignedByUserId())
                .signedByName(order.getSignedByName())
                .signedAt(order.getSignedAt())
                .bankTransactionId(order.getBankTransactionId())
                .status(order.getStatus().value())
                .errorDetails(order.getErrorDetails())
                .build();
    }
}

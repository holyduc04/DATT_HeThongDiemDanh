package com.attendance.service;

import com.attendance.module.auth.model.User;
import com.attendance.module.system.service.DigitalSignatureService;

import com.attendance.enums.PayrollPeriodStatus;
import com.attendance.module.payroll.model.BankDisbursementOrder;
import com.attendance.module.payroll.model.PayrollPeriod;
import com.attendance.module.payroll.model.PayrollSnapshot;

import com.attendance.module.system.dto.DigitalSignatureKeyResponseDTO;
import com.attendance.module.system.dto.DigitalSignatureVerifyRequestDTO;
import com.attendance.module.system.dto.DigitalSignatureVerifyResponseDTO;
import com.attendance.module.payroll.dto.DisbursementOrderResponseDTO;
import com.attendance.exception.AppException;
import com.attendance.module.payroll.repository.BankDisbursementOrderRepository;
import com.attendance.module.payroll.repository.PayrollPeriodRepository;
import com.attendance.module.payroll.repository.PayrollSnapshotRepository;
import com.attendance.module.system.model.SystemMetadata;
import com.attendance.module.system.repository.SystemMetadataRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.security.KeyPair;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
public class DigitalSignatureServiceTest {

    @Mock
    private SystemMetadataRepository systemMetadataRepository;

    @Mock
    private BankDisbursementOrderRepository bankDisbursementOrderRepository;

    @Mock
    private PayrollPeriodRepository payrollPeriodRepository;

    @Mock
    private PayrollSnapshotRepository payrollSnapshotRepository;

    @InjectMocks
    private DigitalSignatureService digitalSignatureService;

    private static final String TEST_SECRET_KEY = "test-secret-key-super-secure-32bytes!";

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(digitalSignatureService, "serverAesSecretKey", TEST_SECRET_KEY);
    }

    @Test
    @DisplayName("1. Sinh cặp khóa RSA 2048-bit hợp lệ và xuất định dạng PEM chuẩn X.509 / PKCS#8")
    void testGenerateRsaKeyPairAndPemConversion() {
        KeyPair keyPair = digitalSignatureService.generateRsaKeyPair();
        assertNotNull(keyPair);
        assertNotNull(keyPair.getPublic());
        assertNotNull(keyPair.getPrivate());

        String publicKeyPem = digitalSignatureService.exportPublicKeyToPem(keyPair.getPublic());
        String privateKeyPem = digitalSignatureService.exportPrivateKeyToPem(keyPair.getPrivate());

        // Kiểm tra định dạng PEM
        assertTrue(publicKeyPem.startsWith("-----BEGIN PUBLIC KEY-----"));
        assertTrue(publicKeyPem.endsWith("-----END PUBLIC KEY-----"));
        assertTrue(privateKeyPem.startsWith("-----BEGIN PRIVATE KEY-----"));
        assertTrue(privateKeyPem.endsWith("-----END PRIVATE KEY-----"));

        // Kiểm tra khả năng phục hồi (parsing) từ PEM về đối tượng khóa
        PublicKey parsedPublic = digitalSignatureService.parsePublicKeyFromPem(publicKeyPem);
        PrivateKey parsedPrivate = digitalSignatureService.parsePrivateKeyFromPem(privateKeyPem);

        assertNotNull(parsedPublic);
        assertNotNull(parsedPrivate);
        assertArrayEquals(keyPair.getPublic().getEncoded(), parsedPublic.getEncoded());
        assertArrayEquals(keyPair.getPrivate().getEncoded(), parsedPrivate.getEncoded());
    }

    @Test
    @DisplayName("2. Ký số bằng SHA256withRSA và xác thực chữ ký (Verify) thành công")
    void testSignAndVerifySuccess() {
        KeyPair keyPair = digitalSignatureService.generateRsaKeyPair();
        String canonicalPayload = "{\"month\":10,\"periodId\":1,\"recipients\":[{\"employeeCode\":\"EMP001\",\"finalSalary\":15000000}],\"tenantId\":1,\"totalAmount\":15000000,\"year\":2026}";

        String signatureBase64 = digitalSignatureService.signSha256WithRsa(canonicalPayload, keyPair.getPrivate());
        assertNotNull(signatureBase64);
        assertFalse(signatureBase64.isBlank());

        boolean isValid = digitalSignatureService.verifySha256WithRsa(canonicalPayload, signatureBase64, keyPair.getPublic());
        assertTrue(isValid, "Chữ ký số phải hợp lệ với đúng payload và public key tương ứng");
    }

    @Test
    @DisplayName("3. Chống gian lận (Anti-tampering): Sửa đổi payload hoặc chữ ký -> Xác thực thất bại (false)")
    void testAntiTamperingWhenPayloadOrSignatureModified() {
        KeyPair keyPair = digitalSignatureService.generateRsaKeyPair();
        String originalPayload = "{\"month\":10,\"recipients\":[{\"employeeCode\":\"EMP001\",\"finalSalary\":15000000}],\"totalAmount\":15000000}";
        String tamperedPayload = "{\"month\":10,\"recipients\":[{\"employeeCode\":\"EMP001\",\"finalSalary\":99000000}],\"totalAmount\":99000000}";

        String signatureBase64 = digitalSignatureService.signSha256WithRsa(originalPayload, keyPair.getPrivate());

        // 3.1: Payload bị thay đổi số tiền từ 15tr lên 99tr
        boolean isTamperedValid = digitalSignatureService.verifySha256WithRsa(tamperedPayload, signatureBase64, keyPair.getPublic());
        assertFalse(isTamperedValid, "Anti-tampering: Payload bị chỉnh sửa dù chỉ 1 ký tự phải bị phát hiện và verify trả về false");

        // 3.2: Chữ ký bị can thiệp sửa đổi
        String corruptedSignature = signatureBase64.substring(0, signatureBase64.length() - 4) + "AAAA";
        boolean isCorruptedSigValid = digitalSignatureService.verifySha256WithRsa(originalPayload, corruptedSignature, keyPair.getPublic());
        assertFalse(isCorruptedSigValid, "Chữ ký bị hỏng hoặc sửa đổi phải verify trả về false");

        // 3.3: Dùng Public Key của tổ chức khác để verify
        KeyPair anotherKeyPair = digitalSignatureService.generateRsaKeyPair();
        boolean isWrongKeyValid = digitalSignatureService.verifySha256WithRsa(originalPayload, signatureBase64, anotherKeyPair.getPublic());
        assertFalse(isWrongKeyValid, "Xác thực bằng Public Key của bên khác phải trả về false");
    }

    @Test
    @DisplayName("4. Mã hóa đối xứng AES-256-GCM bảo vệ Private Key: Đúng khóa giải mã thành công, sai khóa ném lỗi")
    void testAes256GcmEncryptionAndDecryption() {
        KeyPair keyPair = digitalSignatureService.generateRsaKeyPair();
        String plainPrivateKeyPem = digitalSignatureService.exportPrivateKeyToPem(keyPair.getPrivate());

        // 4.1: Mã hóa AES-256-GCM
        String cipherText = digitalSignatureService.encryptAesGcm(plainPrivateKeyPem, TEST_SECRET_KEY);
        assertNotNull(cipherText);
        assertFalse(cipherText.contains("BEGIN PRIVATE KEY"), "Ciphertext không được chứa bất kỳ văn bản thô nào của Private Key");

        // 4.2: Giải mã đúng secret key
        String decryptedPem = digitalSignatureService.decryptAesGcm(cipherText, TEST_SECRET_KEY);
        assertEquals(plainPrivateKeyPem, decryptedPem, "Chuỗi giải mã phải trùng khớp 100% với Private Key PEM ban đầu");

        // 4.3: Giải mã sai secret key -> Phải ném ngoại lệ
        String wrongSecretKey = "wrong-secret-key-attacker-attempt!";
        assertThrows(AppException.class, () -> {
            digitalSignatureService.decryptAesGcm(cipherText, wrongSecretKey);
        }, "Giải mã với sai khóa bảo mật phải ném AppException");
    }

    @Test
    @DisplayName("5. Nghiệp vụ: Khởi tạo cặp khóa PKI và lưu trữ vào SystemMetadata")
    void testGenerateAndSaveTenantKeyPair() {
        Long tenantId = 1L;
        when(systemMetadataRepository.findByConfigKey(eq(DigitalSignatureService.BANK_PKI_CONFIG_KEY)))
                .thenReturn(Optional.empty());

        when(systemMetadataRepository.save(any(SystemMetadata.class))).thenAnswer(invocation -> invocation.getArgument(0));

        DigitalSignatureKeyResponseDTO response = digitalSignatureService.generateAndSaveTenantKeyPair(tenantId, "VIETINBANK");

        assertNotNull(response);
        assertEquals("VIETINBANK", response.getBankProvider());
        assertTrue(response.getPublicKeyPem().startsWith("-----BEGIN PUBLIC KEY-----"));

        verify(systemMetadataRepository, times(1)).save(argThat(metadata -> {
            if (!DigitalSignatureService.BANK_PKI_CONFIG_GROUP.equals(metadata.getConfigGroup())
                    || !DigitalSignatureService.BANK_PKI_CONFIG_KEY.equals(metadata.getConfigKey())) {
                return false;
            }
            try {
                DigitalSignatureService.BankPkiConfig cfg = new ObjectMapper()
                        .readValue(metadata.getConfigValue(), DigitalSignatureService.BankPkiConfig.class);
                return cfg.getPublicKey() != null
                        && cfg.getPublicKey().startsWith("-----BEGIN PUBLIC KEY-----")
                        && cfg.getPrivateKey() != null
                        && !cfg.getPrivateKey().contains("BEGIN PRIVATE KEY"); // Đã mã hóa AES-256
            } catch (Exception e) {
                return false;
            }
        }));
    }

    @Test
    @DisplayName("6. Nghiệp vụ Ký số Bảng lương: Từ chối nếu kỳ lương chưa LOCKED")
    void testSignPayrollPeriodFailsIfNotLocked() {
        Long tenantId = 1L;
        Long periodId = 100L;
        User signer = User.builder().id(10L).fullName("Tổng Giám Đốc").build();

        PayrollPeriod draftPeriod = PayrollPeriod.builder()
                .id(periodId)
                .month(10)
                .year(2026)
                .status(com.attendance.enums.PayrollPeriodStatus.DRAFT) // Chưa khóa sổ niêm phong
                .build();

        when(payrollPeriodRepository.findById(periodId)).thenReturn(Optional.of(draftPeriod));

        AppException ex = assertThrows(AppException.class, () -> {
            digitalSignatureService.signPayrollPeriod(periodId, tenantId, signer);
        });

        assertTrue(ex.getMessage().contains("LOCKED"), "Phải chặn ký số nếu bảng lương chưa được khóa sổ niêm phong");
    }

    @Test
    @DisplayName("7. Nghiệp vụ Ký số Bảng lương: Thành công khi kỳ lương đã LOCKED và lưu BankDisbursementOrder")
    void testSignPayrollPeriodSuccessWhenLocked() {
        Long tenantId = 1L;
        Long periodId = 100L;
        User signer = User.builder().id(10L).fullName("Tổng Giám Đốc").build();

        PayrollPeriod lockedPeriod = PayrollPeriod.builder()
                .id(periodId)
                .month(10)
                .year(2026)
                .status(com.attendance.enums.PayrollPeriodStatus.LOCKED)
                .totalFund(25000000L)
                .build();

        KeyPair keyPair = digitalSignatureService.generateRsaKeyPair();
        String pubPem = digitalSignatureService.exportPublicKeyToPem(keyPair.getPublic());
        String privPem = digitalSignatureService.exportPrivateKeyToPem(keyPair.getPrivate());
        String encPriv = digitalSignatureService.encryptAesGcm(privPem, TEST_SECRET_KEY);

        String metadataJson;
        try {
            metadataJson = new ObjectMapper().writeValueAsString(DigitalSignatureService.BankPkiConfig.builder()
                    .bankProvider("VIETINBANK")
                    .publicKey(pubPem)
                    .privateKey(encPriv)
                    .build());
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        SystemMetadata bankMetadata = SystemMetadata.builder()
                .configGroup(DigitalSignatureService.BANK_PKI_CONFIG_GROUP)
                .configKey(DigitalSignatureService.BANK_PKI_CONFIG_KEY)
                .configName("Bank PKI")
                .dataType("JSON")
                .configValue(metadataJson)
                .isSystem(true)
                .build();

        User emp = User.builder()
                .id(20L)
                .employeeCode("EMP001")
                .fullName("Trần Thị B")
                .bankAccountNumber("1020304050")
                .bankName("VietinBank")
                .bankBin("970415")
                .build();

        PayrollSnapshot snapshot = PayrollSnapshot.builder()
                .id(1L)
                .period(lockedPeriod)
                .user(emp)
                .employeeCode("EMP001")
                .fullName("Trần Thị B")
                .finalSalary(25000000L)
                .build();

        when(payrollPeriodRepository.findById(periodId)).thenReturn(Optional.of(lockedPeriod));
        when(systemMetadataRepository.findByConfigKey(DigitalSignatureService.BANK_PKI_CONFIG_KEY))
                .thenReturn(Optional.of(bankMetadata));
        when(payrollSnapshotRepository.findByPeriodId(periodId)).thenReturn(List.of(snapshot));
        when(bankDisbursementOrderRepository.findByPeriodId(periodId)).thenReturn(Optional.empty());
        when(bankDisbursementOrderRepository.save(any(BankDisbursementOrder.class))).thenAnswer(invocation -> {
            BankDisbursementOrder order = invocation.getArgument(0);
            order.setId(55L);
            return order;
        });

        DisbursementOrderResponseDTO result = digitalSignatureService.signPayrollPeriod(periodId, tenantId, signer);

        assertNotNull(result);
        assertEquals("SIGNED", result.getStatus());
        assertEquals(25000000L, result.getTotalAmount());
        assertEquals(1, result.getTotalRecipients());
        assertNotNull(result.getPayloadHash());
        assertNotNull(result.getSignature());
        assertEquals("Tổng Giám Đốc", result.getSignedByName());

        // Xác thực lại chữ ký được tạo ra có hợp lệ với public key không
        String canonicalPayload = digitalSignatureService.buildCanonicalPayrollPayload(lockedPeriod, List.of(snapshot));
        boolean valid = digitalSignatureService.verifySha256WithRsa(canonicalPayload, result.getSignature(), keyPair.getPublic());
        assertTrue(valid, "Chữ ký trong lệnh chi lương phải hợp lệ tuyệt đối");
    }

    @Test
    @DisplayName("8. Nghiệp vụ Verify Chữ ký số toàn vẹn: Phát hiện dữ liệu bảng lương bị sửa sau khi ký")
    void testVerifyPayrollSignatureDetectsTampering() {
        Long tenantId = 1L;
        Long periodId = 100L;

        PayrollPeriod lockedPeriod = PayrollPeriod.builder()
                .id(periodId)
                .month(10)
                .year(2026)
                .status(com.attendance.enums.PayrollPeriodStatus.LOCKED)
                .totalFund(25000000L)
                .build();

        KeyPair keyPair = digitalSignatureService.generateRsaKeyPair();
        String pubPem = digitalSignatureService.exportPublicKeyToPem(keyPair.getPublic());

        String metadataJson;
        try {
            metadataJson = new ObjectMapper().writeValueAsString(DigitalSignatureService.BankPkiConfig.builder()
                    .bankProvider("VIETINBANK")
                    .publicKey(pubPem)
                    .build());
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        SystemMetadata bankMetadata = SystemMetadata.builder()
                .configGroup(DigitalSignatureService.BANK_PKI_CONFIG_GROUP)
                .configKey(DigitalSignatureService.BANK_PKI_CONFIG_KEY)
                .configName("Bank PKI")
                .dataType("JSON")
                .configValue(metadataJson)
                .isSystem(true)
                .build();

        // Giả sử lúc ký số, snapshot có lương là 25tr -> tạo signature và hash tương ứng
        PayrollSnapshot originalSnapshot = PayrollSnapshot.builder()
                .id(1L)
                .period(lockedPeriod)
                .employeeCode("EMP001")
                .fullName("Trần Thị B")
                .finalSalary(25000000L)
                .build();

        String originalCanonicalPayload = digitalSignatureService.buildCanonicalPayrollPayload(lockedPeriod, List.of(originalSnapshot));
        String originalHash = digitalSignatureService.sha256Hex(originalCanonicalPayload);
        String originalSig = digitalSignatureService.signSha256WithRsa(originalCanonicalPayload, keyPair.getPrivate());

        BankDisbursementOrder order = BankDisbursementOrder.builder()
                .id(55L)
                .periodId(periodId)
                .orderCode("DSB-TEST-001")
                .payloadHash(originalHash)
                .signature(originalSig)
                .build();

        // Sau đó kẻ xấu sửa lén snapshot trong DB thành 50tr
        PayrollSnapshot tamperedSnapshot = PayrollSnapshot.builder()
                .id(1L)
                .period(lockedPeriod)
                .employeeCode("EMP001")
                .fullName("Trần Thị B")
                .finalSalary(50000000L) // Bị sửa
                .build();

        when(bankDisbursementOrderRepository.findByPeriodId(periodId)).thenReturn(Optional.of(order));
        when(payrollPeriodRepository.findById(periodId)).thenReturn(Optional.of(lockedPeriod));
        when(systemMetadataRepository.findByConfigKey(DigitalSignatureService.BANK_PKI_CONFIG_KEY))
                .thenReturn(Optional.of(bankMetadata));
        when(payrollSnapshotRepository.findByPeriodId(periodId)).thenReturn(List.of(tamperedSnapshot));

        DigitalSignatureVerifyRequestDTO request = DigitalSignatureVerifyRequestDTO.builder()
                .periodId(periodId)
                .build();

        DigitalSignatureVerifyResponseDTO verifyResult = digitalSignatureService.verifyPayrollSignature(request, tenantId);

        assertNotNull(verifyResult);
        assertFalse(verifyResult.isValid(), "Khi bảng lương bị sửa lén sau khi ký, verify bắt buộc phải trả về false");
        assertTrue(verifyResult.getMessage().contains("chỉnh sửa") || verifyResult.getMessage().contains("toàn vẹn"));
    }
}

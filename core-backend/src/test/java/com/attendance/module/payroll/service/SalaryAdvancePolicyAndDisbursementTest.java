package com.attendance.module.payroll.service;

import com.attendance.enums.ApprovalStatus;
import com.attendance.enums.ErrorCode;
import com.attendance.exception.AppException;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.auth.service.DataScopeService;
import com.attendance.module.payroll.dto.SalaryAdvancePolicyResponse;
import com.attendance.module.payroll.dto.SalaryAdvanceRequestDTO;
import com.attendance.module.payroll.dto.SalaryAdvanceResponseDTO;
import com.attendance.module.payroll.dto.SignedBankDisbursementResultRequest;
import com.attendance.module.payroll.model.SalaryAdvance;
import com.attendance.module.payroll.repository.SalaryAdvanceRepository;
import com.attendance.module.system.service.AuditLogService;
import com.attendance.module.system.service.DigitalSignatureService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class SalaryAdvancePolicyAndDisbursementTest {

    @Mock
    private SalaryAdvanceRepository salaryAdvanceRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private DataScopeService dataScopeService;

    @Mock
    private SalaryAdvancePolicyService salaryAdvancePolicyService;

    @Mock
    private AuditLogService auditLogService;

    @Mock
    private DigitalSignatureService digitalSignatureService;

    @Mock
    private JdbcTemplate jdbc;

    @Spy
    private ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();

    @InjectMocks
    private SalaryAdvanceService advanceService;

    private User employee;
    private User manager;
    private SalaryAdvancePolicyResponse activePolicy;

    @BeforeEach
    void setUp() {
        employee = User.builder()
                .id(100L)
                .fullName("Trần Thị B")
                .bankAccountNumber("1029384756")
                .bankAccountName("TRAN THI B")
                .bankName("VietinBank")
                .bankBin("970415")
                .build();

        manager = User.builder()
                .id(200L)
                .fullName("Trần Quản Lý")
                .build();

        // Hạn mức: tối đa 5.000.000 VNĐ / đơn, 10.000.000 VNĐ / tháng
        activePolicy = new SalaryAdvancePolicyResponse(
                1L, LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31),
                5_000_000L, 10_000_000L,
                "Chính sách tạm ứng Q2/2026", 1L
        );

        // Mặc định kỳ lương đang OPEN
        lenient().when(jdbc.queryForObject(eq("SELECT id FROM compensation_policy_locks WHERE id = 1 FOR UPDATE"), eq(Integer.class)))
                .thenReturn(1);
        lenient().when(jdbc.queryForObject(contains("SELECT COUNT(*) FROM payroll_revisions"), eq(Integer.class), any(), any()))
                .thenReturn(0);
    }

    @Nested
    @DisplayName("1. IL-061: Kiểm soát Hạn mức Tạm ứng (SalaryAdvancePolicyService & Limits)")
    class SalaryAdvanceLimitTests {

        @Test
        @DisplayName("Nộp đơn tạm ứng vượt hạn mức 1 đơn (> maxPerRequest): Ném VALIDATION_FAILED")
        void testSubmitExceedsPerRequestLimit() {
            when(salaryAdvancePolicyService.resolve(6, 2026)).thenReturn(activePolicy);

            SalaryAdvanceRequestDTO dto = SalaryAdvanceRequestDTO.builder()
                    .month(6).year(2026)
                    .amount(6_000_000L) // Vượt mức 5.000.000
                    .reason("Chi tiêu cá nhân đột xuất")
                    .build();

            assertThatThrownBy(() -> advanceService.createAdvance(employee, dto))
                    .isInstanceOf(AppException.class)
                    .hasMessageContaining("Số tiền tạm ứng vượt hạn mức một đơn");
        }

        @Test
        @DisplayName("Nộp đơn tạm ứng làm tổng tháng vượt mức (> maxPerMonth): Ném VALIDATION_FAILED")
        void testSubmitExceedsPerMonthLimit() {
            when(salaryAdvancePolicyService.resolve(6, 2026)).thenReturn(activePolicy);

            // Đã có 7.000.000 PENDING/APPROVED trong tháng
            when(salaryAdvanceRepository.sumForLimit(eq(100L), eq(6), eq(2026), anyList(), isNull()))
                    .thenReturn(7_000_000L);

            SalaryAdvanceRequestDTO dto = SalaryAdvanceRequestDTO.builder()
                    .month(6).year(2026)
                    .amount(4_000_000L) // 7tr + 4tr = 11tr > 10tr
                    .reason("Cần thêm chi phí")
                    .build();

            assertThatThrownBy(() -> advanceService.createAdvance(employee, dto))
                    .isInstanceOf(AppException.class)
                    .hasMessageContaining("vượt hạn mức tháng");
        }

        @Test
        @DisplayName("Nộp đơn tạm ứng hợp lệ trong hạn mức: Thành công tạo đơn PENDING")
        void testSubmitWithinLimit_Success() {
            when(salaryAdvancePolicyService.resolve(6, 2026)).thenReturn(activePolicy);
            when(salaryAdvanceRepository.sumForLimit(eq(100L), eq(6), eq(2026), anyList(), isNull()))
                    .thenReturn(3_000_000L); // 3tr + 4tr = 7tr <= 10tr

            when(salaryAdvanceRepository.save(any(SalaryAdvance.class))).thenAnswer(inv -> {
                SalaryAdvance sa = inv.getArgument(0);
                sa.setId(888L);
                return sa;
            });

            SalaryAdvanceRequestDTO dto = SalaryAdvanceRequestDTO.builder()
                    .month(6).year(2026)
                    .amount(4_000_000L)
                    .reason("Tạm ứng chi phí sinh hoạt")
                    .build();

            SalaryAdvanceResponseDTO res = advanceService.createAdvance(employee, dto);

            assertThat(res).isNotNull();
            assertThat(res.getAmount()).isEqualTo(4_000_000L);
            assertThat(res.getStatus()).isEqualTo("PENDING");
            verify(auditLogService, times(1)).record(eq("SUBMIT_SALARY_ADVANCE"), any(), any(), eq(employee), any(), any());
        }

        @Test
        @DisplayName("Duyệt đơn: Người nộp không được tự duyệt đơn của mình (AUTH_FORBIDDEN)")
        void testApprove_FailsWhenSelfApproving() {
            SalaryAdvance sa = SalaryAdvance.builder()
                    .id(1L).user(employee).month(6).year(2026).amount(2_000_000L)
                    .status(ApprovalStatus.PENDING).build();
            when(salaryAdvanceRepository.findById(1L)).thenReturn(Optional.of(sa));

            assertThatThrownBy(() -> advanceService.approveAdvance(1L, employee))
                    .isInstanceOf(AppException.class)
                    .hasMessageContaining("Không được tự duyệt tạm ứng của mình");
        }
    }

    @Nested
    @DisplayName("2. IL-065: Ghi nhận Chi Tạm ứng & Đối soát Chữ ký Ngân hàng (applySignedBankResult)")
    class SalaryAdvanceDisbursementTests {

        @Test
        @DisplayName("Lập yêu cầu chi: Chuyển PROCESSING và chụp snapshot tài khoản người nhận")
        void testRecordDisbursement_Success_MovesToProcessing() {
            SalaryAdvance sa = SalaryAdvance.builder()
                    .id(2L).user(employee).month(6).year(2026).amount(3_000_000L)
                    .status(ApprovalStatus.APPROVED).disbursementStatus("PENDING").build();
            when(salaryAdvanceRepository.findById(2L)).thenReturn(Optional.of(sa));
            when(userRepository.findById(100L)).thenReturn(Optional.of(employee));
            when(digitalSignatureService.sha256Hex("1029384756")).thenReturn("hashed-account-102938");
            lenient().when(jdbc.queryForObject(anyString(), eq(Integer.class), any(), any()))
                    .thenReturn(0);
            when(salaryAdvanceRepository.save(any(SalaryAdvance.class))).thenAnswer(inv -> inv.getArgument(0));

            SalaryAdvanceResponseDTO res = advanceService.recordDisbursement(2L, manager, "ADV-REF-001", "Chung tu lap lenh");

            assertThat(res.getDisbursementStatus()).isEqualTo("PROCESSING");
            assertThat(sa.getRecipientAccountHash()).isEqualTo("hashed-account-102938");
            assertThat(sa.getRecipientAccountName()).isEqualTo("TRAN THI B");
            assertThat(sa.getRecipientBankBin()).isEqualTo("970415");
            verify(auditLogService, times(1)).record(eq("SUBMIT_SALARY_ADVANCE_DISBURSEMENT"), any(), any(), eq(manager), any(), any());
        }

        @Test
        @DisplayName("Đối soát ngân hàng: Chữ ký số RSA hợp lệ -> Cập nhật DISBURSED và lưu bằng chứng kiểm toán")
        void testApplySignedBankResult_Success_Disbursed(@TempDir Path tempDir) throws Exception {
            SalaryAdvance sa = SalaryAdvance.builder()
                    .id(3L).user(employee).month(6).year(2026).amount(3_000_000L)
                    .status(ApprovalStatus.APPROVED).disbursementStatus("PROCESSING")
                    .disbursementReference("ADV-REF-003")
                    .disbursementRequestedAt(Timestamp.valueOf("2026-06-15 08:00:00"))
                    .recipientAccountHash("a".repeat(64))
                    .recipientAccountName("TRAN THI B")
                    .recipientBankName("VietinBank")
                    .recipientBankBin("970415")
                    .build();
            when(salaryAdvanceRepository.findById(3L)).thenReturn(Optional.of(sa));

            // Setup public key & provider
            Path keyPath = tempDir.resolve("bank-pub.pem");
            Files.writeString(keyPath, "dummy-pem-content");
            ReflectionTestUtils.setField(advanceService, "bankResultPublicKeyPath", keyPath.toString());
            ReflectionTestUtils.setField(advanceService, "trustedBankProvider", "VIETINBANK");

            KeyPair keyPair = KeyPairGenerator.getInstance("RSA").generateKeyPair();
            when(digitalSignatureService.parsePublicKeyFromPem(anyString())).thenReturn(keyPair.getPublic());
            when(digitalSignatureService.verifySha256WithRsa(anyString(), anyString(), any())).thenReturn(true);

            // Chống replay
            when(jdbc.queryForObject(contains("SELECT COUNT(*) FROM salary_advance_bank_result_evidence"), eq(Integer.class), eq("VIETINBANK"), eq("evt-999")))
                    .thenReturn(0);

            when(salaryAdvanceRepository.save(any(SalaryAdvance.class))).thenAnswer(inv -> inv.getArgument(0));

            String payload = """
                    {
                        "eventId": "evt-999",
                        "bankProvider": "VIETINBANK",
                        "advanceId": 3,
                        "userId": 100,
                        "amount": 3000000,
                        "currency": "VND",
                        "reference": "ADV-REF-003",
                        "status": "SUCCESS",
                        "bankTransactionId": "FT-VTB-7788",
                        "evidenceReference": "UNC-ADV-3322",
                        "occurredAt": "2026-06-15T10:00:00+07:00",
                        "recipientAccountHash": "%s",
                        "recipientAccountName": "TRAN THI B",
                        "recipientBankName": "VietinBank",
                        "recipientBankBin": "970415"
                    }
                    """.formatted("a".repeat(64));

            SignedBankDisbursementResultRequest req = new SignedBankDisbursementResultRequest(payload, "valid-signature-base64");

            SalaryAdvanceResponseDTO res = advanceService.applySignedBankResult(3L, req, manager);

            assertThat(res.getDisbursementStatus()).isEqualTo("DISBURSED");
            assertThat(sa.getBankTransactionId()).isEqualTo("FT-VTB-7788");
            assertThat(sa.getBankEvidenceReference()).isEqualTo("UNC-ADV-3322");
            verify(jdbc, times(1)).update(contains("INSERT INTO salary_advance_bank_result_evidence"), any(), any(), any(), any(), any(), any(), any(), any(), any());
            verify(auditLogService, times(1)).record(eq("RECONCILE_SALARY_ADVANCE_BANK_RESULT"), any(), any(), eq(manager), any(), any());
        }

        @Test
        @DisplayName("Đối soát ngân hàng: Bị chặn nếu chữ ký RSA không hợp lệ")
        void testApplySignedBankResult_InvalidSignature_ThrowsException(@TempDir Path tempDir) throws Exception {
            Path keyPath = tempDir.resolve("bank-pub.pem");
            Files.writeString(keyPath, "dummy-pem-content");
            ReflectionTestUtils.setField(advanceService, "bankResultPublicKeyPath", keyPath.toString());
            ReflectionTestUtils.setField(advanceService, "trustedBankProvider", "VIETINBANK");

            KeyPair keyPair = KeyPairGenerator.getInstance("RSA").generateKeyPair();
            when(digitalSignatureService.parsePublicKeyFromPem(anyString())).thenReturn(keyPair.getPublic());
            when(digitalSignatureService.verifySha256WithRsa(anyString(), anyString(), any())).thenReturn(false); // Chữ ký giả mạo

            String payload = "{\"eventId\":\"evt-bad\"}";
            SignedBankDisbursementResultRequest req = new SignedBankDisbursementResultRequest(payload, "bad-signature");

            assertThatThrownBy(() -> advanceService.applySignedBankResult(3L, req, manager))
                    .isInstanceOf(AppException.class)
                    .hasMessageContaining("Chữ ký phản hồi ngân hàng không hợp lệ");
        }
    }
}

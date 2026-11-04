package com.attendance.module.payroll.service;

import com.attendance.enums.*;
import com.attendance.exception.AppException;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.payroll.model.BankDisbursementOrder;
import com.attendance.module.payroll.model.DisbursementItem;
import com.attendance.module.payroll.model.PaymentObligation;
import com.attendance.module.payroll.model.PayrollRevision;
import com.attendance.module.payroll.repository.*;
import com.attendance.module.system.dto.DigitalSignatureKeyResponseDTO;
import com.attendance.module.system.service.AuditLogService;
import com.attendance.module.system.service.DigitalSignatureService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class DisbursementRetryAndSignatureSecurityTest {

    @Mock
    private BankDisbursementOrderRepository disbursementOrderRepository;

    @Mock
    private PaymentObligationRepository paymentObligationRepository;

    @Mock
    private DisbursementItemRepository disbursementItemRepository;

    @Mock
    private PayrollRevisionRepository payrollRevisionRepository;

    @Mock
    private PayrollLineRepository payrollLineRepository;

    @Mock
    private PayrollRunRepository payrollRunRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private DigitalSignatureService digitalSignatureService;

    @Mock
    private AuditLogService auditLogService;

    @Mock
    private JdbcTemplate jdbc;

    @Spy
    private ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();

    @InjectMocks
    private DisbursementWorkflowService workflowService;

    private User creator;
    private User signer;

    @BeforeEach
    void setUp() {
        creator = User.builder().id(100L).fullName("Kế toán Maker").role(UserRole.PAYROLL_OFFICER.value()).build();
        signer = User.builder().id(200L).fullName("Ban Giám Đốc Signer").role(UserRole.EXECUTIVE.value()).build();
    }

    @Nested
    @DisplayName("1. IL-054: Ký số Lệnh chi & Kiểm soát An toàn Khóa số (Digital Signature & SoD)")
    class SignatureAndSoDTests {

        @Test
        @DisplayName("Vi phạm SoD: Người lập lệnh chi (Maker) tự ký số lệnh chi -> Ném lỗi Forbidden")
        void testSignOrder_FailsWhenCreatorIsSigner() {
            BankDisbursementOrder order = BankDisbursementOrder.builder()
                    .id(1L).status(DisbursementOrderStatus.DRAFT).createdByUserId(100L).build();
            when(disbursementOrderRepository.findForUpdate(1L)).thenReturn(Optional.of(order));

            assertThatThrownBy(() -> workflowService.signDisbursementOrder(1L, 1L, creator))
                    .isInstanceOf(AppException.class)
                    .hasMessageContaining("SoD");
        }

        @Test
        @DisplayName("Thiếu khóa private key của tổ chức -> Ném lỗi không tìm thấy khóa")
        void testSignOrder_FailsWhenPrivateKeyMissing() {
            BankDisbursementOrder order = BankDisbursementOrder.builder()
                    .id(1L).orderCode("DISB-001").totalAmount(10_000_000L).totalRecipients(1)
                    .status(DisbursementOrderStatus.DRAFT).createdByUserId(100L).build();
            when(disbursementOrderRepository.findForUpdate(1L)).thenReturn(Optional.of(order));

            DisbursementItem item = DisbursementItem.builder()
                    .id(1L).orderId(1L).obligationId(10L).recipientUserId(10L)
                    .recipientName("NV 10").recipientAccountName("NV 10").recipientBankName("VCB")
                    .recipientAccountLast4("1234").recipientAccountHash("a".repeat(64))
                    .amount(BigDecimal.valueOf(10_000_000L)).currency("VND").activeAttempt(true)
                    .build();
            when(disbursementItemRepository.findByOrderId(1L)).thenReturn(List.of(item));

            when(digitalSignatureService.getTenantPrivateKey(1L)).thenReturn(null);

            assertThatThrownBy(() -> workflowService.signDisbursementOrder(1L, 1L, signer))
                    .isInstanceOf(AppException.class)
                    .hasMessageContaining("khóa ký số");
        }

        @Test
        @DisplayName("Ký số thành công: Ký số bởi Signer hợp lệ -> Chuyển trạng thái SIGNED kèm hash và chữ ký RSA")
        void testSignOrder_Success() {
            BankDisbursementOrder order = BankDisbursementOrder.builder()
                    .id(1L).orderCode("DISB-001").totalAmount(10_000_000L).totalRecipients(1)
                    .status(DisbursementOrderStatus.DRAFT).createdByUserId(100L).build();
            when(disbursementOrderRepository.findForUpdate(1L)).thenReturn(Optional.of(order));

            DisbursementItem item = DisbursementItem.builder()
                    .id(1L).orderId(1L).obligationId(10L).recipientUserId(10L)
                    .recipientName("NV 10").recipientAccountName("NV 10").recipientBankName("VCB")
                    .recipientAccountLast4("1234").recipientAccountHash("a".repeat(64))
                    .amount(BigDecimal.valueOf(10_000_000L)).currency("VND").activeAttempt(true)
                    .build();
            when(disbursementItemRepository.findByOrderId(1L)).thenReturn(List.of(item));

            PrivateKey mockKey = mock(PrivateKey.class);
            PublicKey mockPubKey = mock(PublicKey.class);
            when(digitalSignatureService.getTenantPrivateKey(1L)).thenReturn(mockKey);
            when(digitalSignatureService.getTenantPublicKey(1L)).thenReturn(
                    DigitalSignatureKeyResponseDTO.builder().publicKeyPem("pem-public-key").build()
            );
            when(digitalSignatureService.parsePublicKeyFromPem("pem-public-key")).thenReturn(mockPubKey);
            when(digitalSignatureService.sha256Hex(anyString())).thenReturn("payload-sha256-hash");
            when(digitalSignatureService.signSha256WithRsa(anyString(), any())).thenReturn("rsa-signature-base64");
            when(digitalSignatureService.verifySha256WithRsa(anyString(), anyString(), any())).thenReturn(true);
            when(disbursementOrderRepository.save(any(BankDisbursementOrder.class))).thenAnswer(inv -> inv.getArgument(0));

            BankDisbursementOrder signed = workflowService.signDisbursementOrder(1L, 1L, signer);

            assertThat(signed.getStatus()).isEqualTo(DisbursementOrderStatus.SIGNED);
            assertThat(signed.getPayloadHash()).isEqualTo("payload-sha256-hash");
            assertThat(signed.getSignature()).isEqualTo("rsa-signature-base64");
            assertThat(signed.getSignedByUserId()).isEqualTo(200L);
            verify(auditLogService, times(1)).record(eq("SIGN_DISBURSEMENT_ORDER"), any(), any(), eq(signer), any(), any());
        }

        @Test
        @DisplayName("Xuất UNC: Thất bại nếu lệnh chi chưa được ký số (chưa SIGNED)")
        void testExportUnc_FailsWhenNotSigned() {
            BankDisbursementOrder draftOrder = BankDisbursementOrder.builder()
                    .id(1L).status(DisbursementOrderStatus.DRAFT).build();
            when(disbursementOrderRepository.findForUpdate(1L)).thenReturn(Optional.of(draftOrder));

            assertThatThrownBy(() -> workflowService.exportUnc(1L, 1L, creator))
                    .isInstanceOf(AppException.class)
                    .hasMessageContaining("đã được ký số");
        }
    }

    @Nested
    @DisplayName("2. IL-053: Thử lại Lệnh chi Thất bại & Partial Retry (retryFailedOrder)")
    class RetryFailedOrderTests {

        @Test
        @DisplayName("Thử lại lệnh chi: Thất bại nếu trạng thái không phải FAILED")
        void testRetry_FailsWhenOrderStatusNotFailed() {
            BankDisbursementOrder order = BankDisbursementOrder.builder()
                    .id(2L).status(DisbursementOrderStatus.DRAFT).build();
            when(disbursementOrderRepository.findForUpdate(2L)).thenReturn(Optional.of(order));

            assertThatThrownBy(() -> workflowService.retryFailedOrder(1L, 2L, "Lập lại sau lỗi kết nối", creator))
                    .isInstanceOf(AppException.class)
                    .hasMessageContaining("Chỉ được lập lại lệnh chi đã đối soát thất bại");
        }

        @Test
        @DisplayName("Thử lại lệnh chi: Thất bại nếu lý do bị để trống hoặc rỗng")
        void testRetry_FailsWhenReasonIsBlank() {
            assertThatThrownBy(() -> workflowService.retryFailedOrder(1L, 2L, "    ", creator))
                    .isInstanceOf(AppException.class)
                    .hasMessageContaining("Cần lý do lập lại lệnh chi");
        }

        @Test
        @DisplayName("Partial Retry: Snapshot attempt cũ, bảo toàn dòng SUCCESS, chỉ đưa dòng FAILED vào draft mới")
        void testPartialRetry_Success_PreservesSuccessfulItems() {
            BankDisbursementOrder order = BankDisbursementOrder.builder()
                    .id(2L).payrollRevisionId(50L).orderCode("UNC-FAILED-001")
                    .status(DisbursementOrderStatus.FAILED)
                    .totalAmount(15_000_000L).totalRecipients(2)
                    .payloadHash("signed-hash").signature("rsa-sig")
                    .createdByUserId(100L).signedByUserId(200L).signedByName("Ban Giám Đốc")
                    .build();
            when(disbursementOrderRepository.findForUpdate(2L)).thenReturn(Optional.of(order));

            PayrollRevision revision = PayrollRevision.builder()
                    .id(50L).state(PayrollRevisionState.APPROVED).build();
            when(payrollRevisionRepository.findById(50L)).thenReturn(Optional.of(revision));

            // Dòng 1: Đã chi thành công 10 triệu
            DisbursementItem itemSuccess = DisbursementItem.builder()
                    .id(101L).orderId(2L).obligationId(1L).recipientUserId(101L)
                    .amount(BigDecimal.valueOf(10_000_000L)).currency("VND")
                    .status(DisbursementItemStatus.SUCCESS).activeAttempt(true)
                    .bankTransactionId("FT-SUCCESS-1").evidenceReference("UNC-1")
                    .recipientName("Nhân viên 1").recipientAccountName("NV 1").recipientBankName("VCB")
                    .recipientAccountLast4("1111").recipientAccountHash("a".repeat(64))
                    .build();

            // Dòng 2: Chi thất bại 5 triệu
            DisbursementItem itemFailed = DisbursementItem.builder()
                    .id(102L).orderId(2L).obligationId(2L).recipientUserId(102L)
                    .amount(BigDecimal.valueOf(5_000_000L)).currency("VND")
                    .status(DisbursementItemStatus.FAILED).activeAttempt(true)
                    .bankTransactionId("FT-FAILED-2").evidenceReference("UNC-2")
                    .recipientName("Nhân viên 2").recipientAccountName("NV 2").recipientBankName("CTG")
                    .recipientAccountLast4("2222").recipientAccountHash("b".repeat(64))
                    .failureReason("Sai số tài khoản ngân hàng")
                    .build();

            when(disbursementItemRepository.findByOrderId(2L)).thenReturn(List.of(itemSuccess, itemFailed));

            PaymentObligation oblSuccess = PaymentObligation.builder()
                    .id(1L).amount(BigDecimal.valueOf(10_000_000L)).status(PaymentObligationStatus.PAID).build();
            PaymentObligation oblFailed = PaymentObligation.builder()
                    .id(2L).amount(BigDecimal.valueOf(5_000_000L)).status(PaymentObligationStatus.RESERVED).build();

            when(paymentObligationRepository.findById(1L)).thenReturn(Optional.of(oblSuccess));
            when(paymentObligationRepository.findById(2L)).thenReturn(Optional.of(oblFailed));

            // Mock verify signed order
            when(digitalSignatureService.sha256Hex(anyString())).thenReturn("signed-hash");
            when(digitalSignatureService.getTenantPublicKey(1L)).thenReturn(
                    DigitalSignatureKeyResponseDTO.builder().publicKeyPem("pem-public-key").build()
            );
            when(digitalSignatureService.parsePublicKeyFromPem("pem-public-key")).thenReturn(mock(PublicKey.class));
            when(digitalSignatureService.verifySha256WithRsa(anyString(), anyString(), any())).thenReturn(true);

            when(jdbc.queryForObject(contains("SELECT COALESCE(MAX(attempt_number), 0) + 1"), eq(Integer.class), eq(2L)))
                    .thenReturn(1);
            when(disbursementOrderRepository.save(any(BankDisbursementOrder.class))).thenAnswer(inv -> inv.getArgument(0));

            BankDisbursementOrder retried = workflowService.retryFailedOrder(
                    1L, 2L, "Thử lại dòng chi bị lỗi tài khoản", creator
            );

            // Kiểm tra:
            // 1. Trạng thái order chuyển về DRAFT để bắt đầu quy trình ký số mới
            assertThat(retried.getStatus()).isEqualTo(DisbursementOrderStatus.DRAFT);
            // 2. Chỉ có 1 người nhận (dòng thất bại) với số tiền 5 triệu
            assertThat(retried.getTotalRecipients()).isEqualTo(1);
            assertThat(retried.getTotalAmount()).isEqualTo(5_000_000L);
            assertThat(retried.getOrderCode()).startsWith("DISB-R-2-");
            // 3. Dòng thành công được bảo toàn activeAttempt = false
            assertThat(itemSuccess.getActiveAttempt()).isFalse();
            // 4. Dòng thất bại được chuyển về RESERVED và xóa thông tin bank cũ để chi lại
            assertThat(itemFailed.getStatus()).isEqualTo(DisbursementItemStatus.RESERVED);
            assertThat(itemFailed.getBankTransactionId()).isNull();

            // 5. Đã lưu lịch sử snapshot attempt cũ vào DB
            verify(jdbc, times(1)).update(contains("INSERT INTO disbursement_attempt_history"), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any());
            verify(auditLogService, times(1)).record(eq("RETRY_DISBURSEMENT_ORDER"), any(), any(), eq(creator), any(), any());
        }
    }
}

package com.attendance.service;

import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.system.dto.DigitalSignatureKeyResponseDTO;
import com.attendance.module.system.service.AuditLogService;
import com.attendance.module.system.service.DigitalSignatureService;

import com.attendance.enums.DisbursementItemStatus;
import com.attendance.enums.DisbursementOrderStatus;
import com.attendance.enums.PaymentObligationStatus;
import com.attendance.enums.PayrollRevisionState;
import com.attendance.module.payroll.model.BankDisbursementOrder;
import com.attendance.module.payroll.model.DisbursementItem;
import com.attendance.module.payroll.model.PaymentObligation;
import com.attendance.module.payroll.model.PayrollLine;
import com.attendance.module.payroll.model.PayrollRevision;
import com.attendance.module.payroll.repository.BankDisbursementOrderRepository;
import com.attendance.module.payroll.repository.DisbursementItemRepository;
import com.attendance.module.payroll.repository.PaymentObligationRepository;
import com.attendance.module.payroll.repository.PayrollLineRepository;
import com.attendance.module.payroll.repository.PayrollRevisionRepository;
import com.attendance.module.payroll.repository.PayrollRunRepository;
import com.attendance.module.payroll.service.DisbursementWorkflowService;

import com.attendance.enums.UserRole;
import com.attendance.module.payroll.dto.SignedBankDisbursementResultRequest;
import com.attendance.exception.AppException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.nio.file.Path;
import java.nio.file.Files;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
public class DisbursementWorkflowTest {

    @Mock
    private BankDisbursementOrderRepository disbursementOrderRepository;

    @Mock
    private PaymentObligationRepository paymentObligationRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private DisbursementItemRepository disbursementItemRepository;

    @Mock
    private PayrollRevisionRepository payrollRevisionRepository;

    @Mock
    private PayrollLineRepository payrollLineRepository;

    @Mock
    private PayrollRunRepository payrollRunRepository;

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
        creator = User.builder().id(100L).fullName("Payroll Officer (Creator)").role(UserRole.PAYROLL_OFFICER.value()).build();
        signer = User.builder().id(200L).fullName("CEO (Signer)").role(UserRole.EXECUTIVE.value()).build();
    }

    @Test
    @DisplayName("Tạo lệnh chi: Thất bại nếu bản tính lương chưa được Ban Giám Đốc phê duyệt (APPROVED)")
    void testCreateOrder_FailsWhenPayrollNotApproved() {
        PayrollRevision rev = PayrollRevision.builder().id(50L).state(com.attendance.enums.PayrollRevisionState.VERIFIED).build();
        when(payrollRevisionRepository.findById(50L)).thenReturn(Optional.of(rev));

        AppException ex = assertThrows(AppException.class,
                () -> workflowService.createDisbursementOrder(1L, 50L, creator));
        assertTrue(ex.getMessage().contains("chưa được Ban Giám Đốc phê duyệt"));
    }

    @Test
    @DisplayName("Tạo lệnh chi: Chống chi trùng (Double Disbursement) - Thất bại nếu nghĩa vụ đã bị RESERVED")
    void testCreateOrder_FailsWhenObligationAlreadyReserved() {
        PayrollRevision rev = PayrollRevision.builder().id(50L).state(com.attendance.enums.PayrollRevisionState.APPROVED).build();
        when(payrollRevisionRepository.findById(50L)).thenReturn(Optional.of(rev));

        PayrollLine line = PayrollLine.builder().id(1L).payrollRevisionId(50L).userId(10L).netSalary(BigDecimal.valueOf(10000000)).build();
        when(payrollLineRepository.findByPayrollRevisionId(50L)).thenReturn(List.of(line));

        PaymentObligation reservedObl = PaymentObligation.builder()
                .id(999L).payrollLineId(1L).payrollRevisionId(50L).status(com.attendance.enums.PaymentObligationStatus.RESERVED).amount(BigDecimal.valueOf(10000000)).build();
        when(paymentObligationRepository.findByPayrollLineIdAndPayrollRevisionId(1L, 50L))
                .thenReturn(Optional.of(reservedObl));

        AppException ex = assertThrows(AppException.class,
                () -> workflowService.createDisbursementOrder(1L, 50L, creator));
        assertTrue(ex.getMessage().contains("Chống chi trùng"));
    }

    @Test
    @DisplayName("Tạo lệnh chi: Thành công sinh lệnh chi DRAFT và chuyển nghĩa vụ thanh toán sang RESERVED")
    void testCreateOrder_Success_GeneratesDraftOrderAndItem() {
        PayrollRevision rev = PayrollRevision.builder().id(50L).state(com.attendance.enums.PayrollRevisionState.APPROVED).build();
        when(payrollRevisionRepository.findById(50L)).thenReturn(Optional.of(rev));

        PayrollLine line = PayrollLine.builder().id(1L).payrollRevisionId(50L).userId(10L).netSalary(BigDecimal.valueOf(10000000)).build();
        when(payrollLineRepository.findByPayrollRevisionId(50L)).thenReturn(List.of(line));

        when(paymentObligationRepository.findByPayrollLineIdAndPayrollRevisionId(1L, 50L))
                .thenReturn(Optional.empty());

        PaymentObligation savedObl = PaymentObligation.builder()
                .id(1001L).payrollLineId(1L).payrollRevisionId(50L).userId(10L).amount(BigDecimal.valueOf(10000000)).status(com.attendance.enums.PaymentObligationStatus.PENDING).build();
        when(paymentObligationRepository.save(any(PaymentObligation.class))).thenReturn(savedObl);

        User recipient = User.builder()
                .id(10L)
                .fullName("Nguyễn Văn An")
                .bankAccountNumber("0123456789")
                .bankAccountName("NGUYEN VAN AN")
                .bankName("Vietcombank")
                .build();
        when(userRepository.findById(10L)).thenReturn(Optional.of(recipient));
        when(digitalSignatureService.sha256Hex("0123456789")).thenReturn("b".repeat(64));

        when(disbursementOrderRepository.save(any(BankDisbursementOrder.class))).thenAnswer(inv -> {
            BankDisbursementOrder o = inv.getArgument(0);
            o.setId(888L);
            return o;
        });

        BankDisbursementOrder result = workflowService.createDisbursementOrder(1L, 50L, creator);

        assertNotNull(result);
        assertEquals(com.attendance.enums.DisbursementOrderStatus.DRAFT, result.getStatus());
        assertEquals(creator.getId(), result.getCreatedByUserId());
        assertEquals(10000000L, result.getTotalAmount());
        assertEquals(1, result.getTotalRecipients());
        verify(disbursementItemRepository, times(1)).save(any(DisbursementItem.class));
        verify(auditLogService, times(1)).record(eq("CREATE_DISBURSEMENT_ORDER"), any(), any(), any(User.class), any(), any());
    }

    @Test
    @DisplayName("Ký số lệnh chi: Vi phạm SoD nếu Người lập lệnh chi (Creator) tự ký số (Signer)")
    void testSignOrder_FailsWhenCreatorIsSigner_SoDViolation() {
        BankDisbursementOrder order = BankDisbursementOrder.builder()
                .id(888L).status(com.attendance.enums.DisbursementOrderStatus.DRAFT).createdByUserId(creator.getId()).build();
        when(disbursementOrderRepository.findForUpdate(888L)).thenReturn(Optional.of(order));

        // Người gọi sign chính là creator
        AppException ex = assertThrows(AppException.class,
                () -> workflowService.signDisbursementOrder(1L, 888L, creator));
        assertTrue(ex.getMessage().contains("SoD"));
        assertTrue(ex.getMessage().contains("không được tự ký số"));
    }

    @Test
    @DisplayName("Ký số lệnh chi: Thành công khi Signer khác Creator -> Niêm phong chữ ký số SIGNED")
    void testSignOrder_Success_WhenDifferentSigner() {
        BankDisbursementOrder order = BankDisbursementOrder.builder()
                .id(888L).orderCode("DISB-001").totalAmount(10000000L).totalRecipients(1)
                .status(com.attendance.enums.DisbursementOrderStatus.DRAFT).createdByUserId(creator.getId()).build();
        when(disbursementOrderRepository.findForUpdate(888L)).thenReturn(Optional.of(order));
        DisbursementItem item = DisbursementItem.builder().id(1L).orderId(888L).obligationId(1001L)
                .amount(BigDecimal.valueOf(10000000)).currency("VND")
                .recipientUserId(10L).recipientName("Nguyễn Văn An")
                .recipientAccountName("NGUYEN VAN AN").recipientBankName("Vietcombank")
                .recipientAccountHash("b".repeat(64)).recipientAccountLast4("6789").build();
        when(disbursementItemRepository.findByOrderId(888L)).thenReturn(List.of(item));
        when(digitalSignatureService.sha256Hex(anyString())).thenReturn("abc123hash");
        java.security.PrivateKey mockKey = mock(java.security.PrivateKey.class);
        java.security.PublicKey mockPubKey = mock(java.security.PublicKey.class);
        when(digitalSignatureService.getTenantPrivateKey(1L)).thenReturn(mockKey);
        when(digitalSignatureService.getTenantPublicKey(1L)).thenReturn(
                DigitalSignatureKeyResponseDTO.builder().publicKeyPem("tenant-pub-pem").build());
        when(digitalSignatureService.parsePublicKeyFromPem("tenant-pub-pem")).thenReturn(mockPubKey);
        when(digitalSignatureService.signSha256WithRsa(anyString(), any())).thenReturn("base64Signature==");
        when(digitalSignatureService.verifySha256WithRsa(anyString(), eq("base64Signature=="), eq(mockPubKey))).thenReturn(true);
        when(disbursementOrderRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        BankDisbursementOrder signed = workflowService.signDisbursementOrder(1L, 888L, signer);

        assertEquals(com.attendance.enums.DisbursementOrderStatus.SIGNED, signed.getStatus());
        assertEquals("abc123hash", signed.getPayloadHash());
        assertEquals("base64Signature==", signed.getSignature());
        assertEquals(signer.getId(), signed.getSignedByUserId());
        verify(auditLogService, times(1)).record(eq("SIGN_DISBURSEMENT_ORDER"), any(), any(), any(User.class), any(), any());
    }

    @Test
    @DisplayName("Xuất UNC: Thất bại nếu lệnh chi chưa ký số SIGNED")
    void testExportUnc_FailsWhenOrderNotSigned() {
        BankDisbursementOrder draftOrder = BankDisbursementOrder.builder()
                .id(888L).status(com.attendance.enums.DisbursementOrderStatus.DRAFT).build();
        when(disbursementOrderRepository.findForUpdate(888L)).thenReturn(Optional.of(draftOrder));

        AppException ex = assertThrows(AppException.class,
                () -> workflowService.exportUnc(1L, 888L, creator));
        assertTrue(ex.getMessage().contains("đã được ký số"));
    }

    @Test
    @DisplayName("Đối soát thanh toán: Thành công cập nhật trạng thái PAID đồng bộ cả obligation và revision")
    void testReconcile_Success_UpdatesObligationAndRevisionToPaid(@TempDir Path tempDir) throws Exception {
        BankDisbursementOrder order = BankDisbursementOrder.builder()
                .id(888L).payrollRevisionId(50L).orderCode("UNC-888")
                .totalAmount(10L).totalRecipients(1)
                .bankProvider("VIETINBANK")
                .payloadHash("signed-payload")
                .signature("signed-order-signature")
                .status(com.attendance.enums.DisbursementOrderStatus.EXPORTED_PENDING_RECONCILIATION).build();
        when(disbursementOrderRepository.findForUpdate(888L)).thenReturn(Optional.of(order));
        when(digitalSignatureService.sha256Hex(anyString())).thenReturn("signed-payload");
        when(digitalSignatureService.getTenantPublicKey(1L)).thenReturn(
                DigitalSignatureKeyResponseDTO.builder().publicKeyPem("tenant-pub-pem").build());

        DisbursementItem item = DisbursementItem.builder().id(1L).orderId(888L).obligationId(1001L)
                .amount(java.math.BigDecimal.TEN).status(com.attendance.enums.DisbursementItemStatus.EXPORTED)
                .recipientUserId(10L).recipientName("Nguyễn Văn An")
                .recipientAccountName("NGUYEN VAN AN").recipientBankName("Ngân hàng mẫu")
                .recipientAccountHash("a".repeat(64)).recipientAccountLast4("1234").build();
        when(disbursementItemRepository.findByOrderId(888L)).thenReturn(List.of(item));

        PaymentObligation obl = PaymentObligation.builder().id(1001L).amount(java.math.BigDecimal.TEN)
                .status(com.attendance.enums.PaymentObligationStatus.RESERVED).build();
        when(paymentObligationRepository.findById(1001L)).thenReturn(Optional.of(obl));

        PayrollRevision rev = PayrollRevision.builder().id(50L).state(com.attendance.enums.PayrollRevisionState.APPROVED).build();
        when(payrollRevisionRepository.findById(50L)).thenReturn(Optional.of(rev));

        when(disbursementOrderRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        Path bankKeyFile = tempDir.resolve("bank-public.pem");
        Files.writeString(bankKeyFile, "bank-public-key-fixture");
        ReflectionTestUtils.setField(workflowService, "bankResultPublicKeyPath", bankKeyFile.toString());
        ReflectionTestUtils.setField(workflowService, "trustedBankProvider", "VIETINBANK");
        KeyPair keyPair = KeyPairGenerator.getInstance("RSA").generateKeyPair();
        when(digitalSignatureService.parsePublicKeyFromPem(anyString())).thenReturn(keyPair.getPublic());
        when(digitalSignatureService.verifySha256WithRsa(anyString(), anyString(), any())).thenReturn(true);
        when(jdbc.queryForObject(anyString(), eq(Integer.class), eq("VIETINBANK"), eq("evt-1"))).thenReturn(0);
        String bankPayload = """
                {"eventId":"evt-1","bankProvider":"VIETINBANK","orderCode":"UNC-888",
                "orderPayloadHash":"signed-payload","itemId":1,"amount":10,"currency":"VND",
                "recipientAccountHash":"%s","status":"SUCCESS","bankTransactionId":"FT998877",
                "evidenceReference":"SAO-KE-001","occurredAt":"2026-10-26T12:00:00+07:00"}
                """.formatted("a".repeat(64));
        BankDisbursementOrder reconciled = workflowService.applySignedBankResult(1L, 888L,
                new SignedBankDisbursementResultRequest(bankPayload, "signature"), creator);

        assertEquals(com.attendance.enums.DisbursementOrderStatus.SUCCESS, reconciled.getStatus());
        assertEquals("FT998877", item.getBankTransactionId());
        assertEquals(com.attendance.enums.PaymentObligationStatus.PAID, obl.getStatus());
        assertEquals(com.attendance.enums.PayrollRevisionState.PAID, rev.getState());
        verify(auditLogService, times(1)).record(eq("RECONCILE_DISBURSEMENT_ITEM"), any(), any(), any(User.class), any(), any());
    }
}

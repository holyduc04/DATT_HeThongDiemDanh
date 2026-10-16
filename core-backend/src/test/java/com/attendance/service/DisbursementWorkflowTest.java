package com.attendance.service;

import com.attendance.enums.UserRole;
import com.attendance.exception.AppException;
import com.attendance.model.*;
import com.attendance.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.security.KeyPair;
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

    @InjectMocks
    private DisbursementWorkflowService workflowService;

    private User creator;
    private User signer;

    @BeforeEach
    void setUp() {
        creator = User.builder().id(100L).tenantId(1L).fullName("Payroll Officer (Creator)").role(UserRole.PAYROLL_OFFICER.value()).build();
        signer = User.builder().id(200L).tenantId(1L).fullName("CEO (Signer)").role(UserRole.EXECUTIVE.value()).build();
    }

    @Test
    @DisplayName("Tạo lệnh chi: Thất bại nếu bản tính lương chưa được Ban Giám Đốc phê duyệt (APPROVED)")
    void testCreateOrder_FailsWhenPayrollNotApproved() {
        PayrollRevision rev = PayrollRevision.builder().id(50L).tenantId(1L).state(com.attendance.enums.PayrollRevisionState.VERIFIED).build();
        when(payrollRevisionRepository.findByTenantIdAndId(1L, 50L)).thenReturn(Optional.of(rev));

        AppException ex = assertThrows(AppException.class,
                () -> workflowService.createDisbursementOrder(1L, 50L, creator));
        assertTrue(ex.getMessage().contains("chưa được Ban Giám Đốc phê duyệt"));
    }

    @Test
    @DisplayName("Tạo lệnh chi: Chống chi trùng (Double Disbursement) - Thất bại nếu nghĩa vụ đã bị RESERVED")
    void testCreateOrder_FailsWhenObligationAlreadyReserved() {
        PayrollRevision rev = PayrollRevision.builder().id(50L).tenantId(1L).state(com.attendance.enums.PayrollRevisionState.APPROVED).build();
        when(payrollRevisionRepository.findByTenantIdAndId(1L, 50L)).thenReturn(Optional.of(rev));

        PayrollLine line = PayrollLine.builder().id(1L).tenantId(1L).payrollRevisionId(50L).userId(10L).netSalary(BigDecimal.valueOf(10000000)).build();
        when(payrollLineRepository.findByTenantIdAndPayrollRevisionId(1L, 50L)).thenReturn(List.of(line));

        PaymentObligation reservedObl = PaymentObligation.builder()
                .id(999L).tenantId(1L).payrollLineId(1L).payrollRevisionId(50L).status(com.attendance.enums.PaymentObligationStatus.RESERVED).amount(BigDecimal.valueOf(10000000)).build();
        when(paymentObligationRepository.findByTenantIdAndPayrollLineIdAndPayrollRevisionId(1L, 1L, 50L))
                .thenReturn(Optional.of(reservedObl));

        AppException ex = assertThrows(AppException.class,
                () -> workflowService.createDisbursementOrder(1L, 50L, creator));
        assertTrue(ex.getMessage().contains("Chống chi trùng"));
    }

    @Test
    @DisplayName("Tạo lệnh chi: Thành công sinh lệnh chi DRAFT và chuyển nghĩa vụ thanh toán sang RESERVED")
    void testCreateOrder_Success_GeneratesDraftOrderAndItem() {
        PayrollRevision rev = PayrollRevision.builder().id(50L).tenantId(1L).state(com.attendance.enums.PayrollRevisionState.APPROVED).build();
        when(payrollRevisionRepository.findByTenantIdAndId(1L, 50L)).thenReturn(Optional.of(rev));

        PayrollLine line = PayrollLine.builder().id(1L).tenantId(1L).payrollRevisionId(50L).userId(10L).netSalary(BigDecimal.valueOf(10000000)).build();
        when(payrollLineRepository.findByTenantIdAndPayrollRevisionId(1L, 50L)).thenReturn(List.of(line));

        when(paymentObligationRepository.findByTenantIdAndPayrollLineIdAndPayrollRevisionId(1L, 1L, 50L))
                .thenReturn(Optional.empty());

        PaymentObligation savedObl = PaymentObligation.builder()
                .id(1001L).tenantId(1L).payrollLineId(1L).payrollRevisionId(50L).amount(BigDecimal.valueOf(10000000)).status(com.attendance.enums.PaymentObligationStatus.PENDING).build();
        when(paymentObligationRepository.save(any(PaymentObligation.class))).thenReturn(savedObl);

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
                .id(888L).tenantId(1L).status(com.attendance.enums.DisbursementOrderStatus.DRAFT).createdByUserId(creator.getId()).build();
        when(disbursementOrderRepository.findById(888L)).thenReturn(Optional.of(order));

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
                .id(888L).tenantId(1L).orderCode("DISB-001").totalAmount(10000000L).totalRecipients(1)
                .status(com.attendance.enums.DisbursementOrderStatus.DRAFT).createdByUserId(creator.getId()).build();
        when(disbursementOrderRepository.findById(888L)).thenReturn(Optional.of(order));
        when(digitalSignatureService.sha256Hex(anyString())).thenReturn("abc123hash");
        java.security.PrivateKey mockKey = mock(java.security.PrivateKey.class);
        when(digitalSignatureService.getTenantPrivateKey(1L)).thenReturn(mockKey);
        when(digitalSignatureService.signSha256WithRsa(anyString(), any())).thenReturn("base64Signature==");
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
                .id(888L).tenantId(1L).status(com.attendance.enums.DisbursementOrderStatus.DRAFT).build();
        when(disbursementOrderRepository.findById(888L)).thenReturn(Optional.of(draftOrder));

        AppException ex = assertThrows(AppException.class,
                () -> workflowService.exportUnc(1L, 888L, creator));
        assertTrue(ex.getMessage().contains("đã được ký số"));
    }

    @Test
    @DisplayName("Đối soát thanh toán: Thành công cập nhật trạng thái PAID đồng bộ cả obligation và revision")
    void testReconcile_Success_UpdatesObligationAndRevisionToPaid() {
        BankDisbursementOrder order = BankDisbursementOrder.builder()
                .id(888L).tenantId(1L).payrollRevisionId(50L).status(com.attendance.enums.DisbursementOrderStatus.EXPORTED_PENDING_RECONCILIATION).build();
        when(disbursementOrderRepository.findById(888L)).thenReturn(Optional.of(order));

        DisbursementItem item = DisbursementItem.builder().id(1L).orderId(888L).obligationId(1001L).build();
        when(disbursementItemRepository.findByTenantIdAndOrderId(1L, 888L)).thenReturn(List.of(item));

        PaymentObligation obl = PaymentObligation.builder().id(1001L).status(com.attendance.enums.PaymentObligationStatus.RESERVED).build();
        when(paymentObligationRepository.findById(1001L)).thenReturn(Optional.of(obl));

        PayrollRevision rev = PayrollRevision.builder().id(50L).tenantId(1L).state(com.attendance.enums.PayrollRevisionState.APPROVED).build();
        when(payrollRevisionRepository.findByTenantIdAndId(1L, 50L)).thenReturn(Optional.of(rev));

        when(disbursementOrderRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        BankDisbursementOrder reconciled = workflowService.reconcilePayment(1L, 888L, true, "FT998877", creator);

        assertEquals(com.attendance.enums.DisbursementOrderStatus.SUCCESS, reconciled.getStatus());
        assertEquals("FT998877", reconciled.getBankTransactionId());
        assertEquals(com.attendance.enums.PaymentObligationStatus.PAID, obl.getStatus());
        assertEquals(com.attendance.enums.PayrollRevisionState.PAID, rev.getState());
        verify(auditLogService, times(1)).record(eq("RECONCILE_PAYMENT"), any(), any(), any(User.class), any(), any());
    }
}

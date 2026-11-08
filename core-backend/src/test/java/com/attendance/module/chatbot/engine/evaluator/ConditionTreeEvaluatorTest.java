package com.attendance.module.chatbot.engine.evaluator;

import com.attendance.enums.AttendanceStatus;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.service.DataScopeService;
import com.attendance.module.chatbot.engine.logic.AttributeKey;
import com.attendance.module.chatbot.engine.logic.ComparisonOp;
import com.attendance.module.chatbot.engine.logic.ConditionNode;
import com.attendance.module.chatbot.engine.logic.LogicalOp;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

class ConditionTreeEvaluatorTest {

    private AttributeDataProvider dataProvider;
    private DataScopeService dataScopeService;
    private ConditionTreeEvaluator evaluator;

    private User currentUser;

    @BeforeEach
    void setUp() {
        dataProvider = Mockito.mock(AttributeDataProvider.class);
        dataScopeService = Mockito.mock(DataScopeService.class);
        evaluator = new ConditionTreeEvaluator(dataProvider, dataScopeService);

        currentUser = User.builder()
                .id(1L)
                .fullName("Tôi Đang Hỏi")
                .email("toi@congty.com")
                .build();
    }

    @Test
    @DisplayName("EVALUATOR: Cây điều kiện AND đa miền (Chấm công muộn VÀ Còn phép năm)")
    void shouldEvaluateAndConditionTreeCorrectly() {
        Set<Long> candidates = Set.of(1L, 2L, 3L);

        // Giả sử user 1 và user 2 đi muộn
        when(dataProvider.evaluatePredicate(eq(1L), eq(AttributeKey.TODAY_CHECKIN_STATUS), eq(ComparisonOp.EQ), eq("LATE"), any()))
                .thenReturn(true);
        when(dataProvider.evaluatePredicate(eq(2L), eq(AttributeKey.TODAY_CHECKIN_STATUS), eq(ComparisonOp.EQ), eq("LATE"), any()))
                .thenReturn(true);
        when(dataProvider.evaluatePredicate(eq(3L), eq(AttributeKey.TODAY_CHECKIN_STATUS), eq(ComparisonOp.EQ), eq("LATE"), any()))
                .thenReturn(false);

        // Giả sử chỉ user 1 còn phép (> 0)
        when(dataProvider.evaluatePredicate(eq(1L), eq(AttributeKey.LEAVE_BALANCE), eq(ComparisonOp.GT), eq(0.0), any()))
                .thenReturn(true);
        when(dataProvider.evaluatePredicate(eq(2L), eq(AttributeKey.LEAVE_BALANCE), eq(ComparisonOp.GT), eq(0.0), any()))
                .thenReturn(false);

        // Cả user 1 và user 2 đều được phép truy cập
        when(dataScopeService.canAccessUser(any(), any())).thenReturn(true);

        ConditionNode cond1 = new ConditionNode.AtomicPredicateNode(
                AttributeKey.TODAY_CHECKIN_STATUS,
                ComparisonOp.EQ,
                "LATE",
                null
        );

        ConditionNode cond2 = new ConditionNode.AtomicPredicateNode(
                AttributeKey.LEAVE_BALANCE,
                ComparisonOp.GT,
                0.0,
                null
        );

        ConditionNode andTree = new ConditionNode.LogicalGroupNode(LogicalOp.AND, List.of(cond1, cond2));

        var result = evaluator.evaluate(andTree, candidates, currentUser);

        assertEquals(Set.of(1L), result.matchingUserIds(), "Chỉ có user 1 thỏa mãn cả 2 điều kiện");
        assertTrue(result.unauthorizedUserIds().isEmpty());
    }

    @Test
    @DisplayName("RBAC PRE-FILTER: Chặn kiểm tra thuộc tính PROTECTED khi không có quyền, chuyển vào unauthorizedUserIds")
    void shouldPreFilterProtectedAttributesWhenUnauthorized() {
        Set<Long> candidates = Set.of(1L, 99L); // 1L là currentUser, 99L là người khác

        // User hỏi (1L) không có quyền xem thông tin PROTECTED của 99L
        when(dataScopeService.canAccessUser(eq(99L), any())).thenReturn(false);

        when(dataProvider.evaluatePredicate(eq(1L), eq(AttributeKey.BASE_SALARY), eq(ComparisonOp.GT), eq(10000000), any()))
                .thenReturn(true);

        ConditionNode salaryCond = new ConditionNode.AtomicPredicateNode(
                AttributeKey.BASE_SALARY,
                ComparisonOp.GT,
                10000000,
                null
        );

        var result = evaluator.evaluate(salaryCond, candidates, currentUser);

        // User 1L là bản thân -> được đánh giá và khớp
        // User 99L là người khác và không có quyền -> bị chặn và ghi nhận vào unauthorizedUserIds
        assertEquals(Set.of(1L), result.matchingUserIds());
        assertEquals(Set.of(99L), result.unauthorizedUserIds());
    }

    @Test
    @DisplayName("PUBLIC ATTRIBUTES: Thuộc tính PUBLIC không bị chặn bởi RBAC Pre-filter")
    void shouldAllowPublicAttributesForEveryone() {
        Set<Long> candidates = Set.of(1L, 99L);

        when(dataProvider.evaluatePredicate(eq(1L), eq(AttributeKey.DEPARTMENT_NAME), eq(ComparisonOp.EQ), eq("Phòng Kỹ Thuật"), any()))
                .thenReturn(true);
        when(dataProvider.evaluatePredicate(eq(99L), eq(AttributeKey.DEPARTMENT_NAME), eq(ComparisonOp.EQ), eq("Phòng Kỹ Thuật"), any()))
                .thenReturn(true);

        ConditionNode deptCond = new ConditionNode.AtomicPredicateNode(
                AttributeKey.DEPARTMENT_NAME,
                ComparisonOp.EQ,
                "Phòng Kỹ Thuật",
                null
        );

        var result = evaluator.evaluate(deptCond, candidates, currentUser);

        assertEquals(Set.of(1L, 99L), result.matchingUserIds());
        assertTrue(result.unauthorizedUserIds().isEmpty());
    }

    @Test
    @DisplayName("RBAC NOT-NODE SECURITY: NotNode tuyệt đối phải loại bỏ unauthorizedUserIds khỏi tập kết quả phủ định")
    void shouldExcludeUnauthorizedUsersFromNotNodeNegationResult() {
        // Ứng viên: 1L (bản thân), 2L (đồng nghiệp được cấp quyền), 99L (đồng nghiệp KHÔNG có quyền xem chấm công)
        Set<Long> candidates = Set.of(1L, 2L, 99L);

        when(dataScopeService.canAccessUser(eq(2L), any())).thenReturn(true);
        when(dataScopeService.canAccessUser(eq(99L), any())).thenReturn(false);

        // Giả sử 1L đi muộn (true), 2L không đi muộn (false)
        when(dataProvider.evaluatePredicate(eq(1L), eq(AttributeKey.TODAY_CHECKIN_STATUS), eq(ComparisonOp.EQ), eq("LATE"), any()))
                .thenReturn(true);
        when(dataProvider.evaluatePredicate(eq(2L), eq(AttributeKey.TODAY_CHECKIN_STATUS), eq(ComparisonOp.EQ), eq("LATE"), any()))
                .thenReturn(false);

        ConditionNode isLateNode = new ConditionNode.AtomicPredicateNode(
                AttributeKey.TODAY_CHECKIN_STATUS,
                ComparisonOp.EQ,
                "LATE",
                null
        );
        ConditionNode notLateNode = new ConditionNode.NotNode(isLateNode);

        var result = evaluator.evaluate(notLateNode, candidates, currentUser);

        // User 1L đi muộn -> bị loại bởi phủ định NOT
        // User 2L được phép xem và không đi muộn -> nằm trong matchingUserIds
        // User 99L KHÔNG có quyền xem -> bắt buộc nằm trong unauthorizedUserIds và KHÔNG ĐƯỢC lọt vào matchingUserIds!
        assertEquals(Set.of(2L), result.matchingUserIds(), "Chỉ user 2L hợp lệ mới được nằm trong tập phủ định");
        assertFalse(result.matchingUserIds().contains(99L), "Tuyệt đối không được để lọt user không có quyền vào NotNode");
        assertEquals(Set.of(99L), result.unauthorizedUserIds(), "User 99L phải được ghi nhận vào unauthorizedUserIds");
    }
}

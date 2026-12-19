package com.attendance.module.chatbot.engine.meta;

import com.attendance.module.auth.model.User;
import com.attendance.module.auth.service.DataScopeService;
import com.attendance.module.chatbot.engine.tool.ToolExecutionContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class MetaApiToolArchitectureTest {

    private ApiCatalogRegistry registry;
    private PendingApiDraftStore draftStore;
    private DataScopeService dataScopeService;
    private InspectApiCatalogTool inspectTool;
    private ProposeApiActionTool proposeTool;
    private User employee;

    @BeforeEach
    void setUp() {
        registry = new ApiCatalogRegistry();
        draftStore = new PendingApiDraftStore();
        dataScopeService = mock(DataScopeService.class);

        registry.registerForTest(new ApiCatalogRegistry.ApiOperationSpec(
                "create_leave_or_overtime_request",
                "Đơn xin nghỉ phép / Làm thêm giờ (OT)",
                "Gửi đơn xin nghỉ phép hoặc OT",
                "",
                "POST",
                "/api/v1/leaves/submit",
                true,
                List.of(),
                List.of(
                        new ApiCatalogRegistry.FieldSpec("startDate", "string", true, "Ngày bắt đầu YYYY-MM-DD"),
                        new ApiCatalogRegistry.FieldSpec("reason", "string", true, "Lý do cụ thể"),
                        new ApiCatalogRegistry.FieldSpec("acceptUnpaidExcess", "boolean", false, "Đồng ý vượt quỹ không lương")
                )
        ));
        registry.registerForTest(new ApiCatalogRegistry.ApiOperationSpec(
                "create_salary_advance",
                "Đơn đề nghị tạm ứng lương",
                "Tạm ứng lương",
                "salary-advance:submit_own",
                "POST",
                "/api/v1/salary-advances",
                false,
                List.of(),
                List.of(
                        new ApiCatalogRegistry.FieldSpec("amount", "number", true, "Số tiền tạm ứng"),
                        new ApiCatalogRegistry.FieldSpec("reason", "string", true, "Lý do tạm ứng")
                )
        ));
        registry.registerForTest(new ApiCatalogRegistry.ApiOperationSpec(
                "cancel_leave_or_overtime_request",
                "Thu hồi đơn nghỉ phép / OT",
                "Hủy đơn theo ID",
                "",
                "PUT",
                "/api/v1/leaves/{id}/cancel",
                false,
                List.of(new ApiCatalogRegistry.FieldSpec("id", "integer", true, "Mã đơn")),
                List.of(new ApiCatalogRegistry.FieldSpec("reason", "string", false, "Lý do hủy"))
        ));

        inspectTool = new InspectApiCatalogTool(registry);
        ReflectionTestUtils.setField(inspectTool, "dataScopeService", dataScopeService);

        proposeTool = new ProposeApiActionTool(registry, draftStore);
        ReflectionTestUtils.setField(proposeTool, "dataScopeService", dataScopeService);

        employee = new User();
        employee.setId(7L);
        employee.setFullName("Vũ Ngọc Mai");
    }

    @Test
    @DisplayName("1. InspectApiCatalogTool chỉ hiển thị API trong phạm vi quyền RBAC và chặn gọi vượt quyền")
    void shouldFilterOperationsByPermissionAndDenyUnauthorizedInspect() {
        when(dataScopeService.canAccessUser(7L, "salary-advance:submit_own")).thenReturn(false);

        ToolExecutionContext ctx = new ToolExecutionContext(employee, LocalDate.now(), Set.of(), null, "xem danh mục");
        String listOut = inspectTool.execute(ctx, Map.of());
        assertTrue(listOut.contains("create_leave_or_overtime_request"));
        assertFalse(listOut.contains("create_salary_advance"), "Không được lộ API user không có quyền");

        String denied = inspectTool.execute(ctx, Map.of("operationId", "create_salary_advance"));
        assertTrue(denied.startsWith("PERMISSION_DENIED"));
    }

    @Test
    @DisplayName("2. ProposeApiActionTool chặn khi thiếu trường bắt buộc (reason) và không tạo ActionDraft")
    void shouldRejectProposeWhenMissingRequiredReason() {
        ToolExecutionContext ctx = new ToolExecutionContext(employee, LocalDate.now(), Set.of(), null, "xin nghỉ 21/12");
        String res = proposeTool.execute(ctx, Map.of(
                "operationId", "create_leave_or_overtime_request",
                "payload", Map.of("startDate", "2026-12-21")
        ));

        assertTrue(res.startsWith("MISSING_REQUIRED_FIELDS"));
        assertTrue(res.contains("reason"));
        assertNull(ctx.toCanonicalTurnBundle().actionDraft());
    }

    @Test
    @DisplayName("3. ProposeApiActionTool tạo draftId server-side khóa cứng theo userId và chống dùng lại 2 lần")
    void shouldStoreOneTimeServerSideDraftBoundToOwnerUser() {
        ToolExecutionContext ctx = new ToolExecutionContext(employee, LocalDate.now(), Set.of(), null, "hủy đơn 55");
        String res = proposeTool.execute(ctx, Map.of(
                "operationId", "cancel_leave_or_overtime_request",
                "pathParams", Map.of("id", 55),
                "payload", Map.of("reason", "Thay đổi kế hoạch"),
                "displayFields", List.of(Map.of("label", "Mã đơn", "value", "55"))
        ));

        assertTrue(res.startsWith("DRAFT_READY"));
        var draft = ctx.toCanonicalTurnBundle().actionDraft();
        assertNotNull(draft);
        assertEquals(ProposeApiActionTool.META_ACTION_TYPE, draft.getActionType());
        String draftId = String.valueOf(draft.getPayload().get("draftId"));
        assertNotNull(draftId);

        // User khác không thể consume draftId của user 7
        assertTrue(draftStore.consumeForUser(draftId, 99L).isEmpty());

        // Đúng user 7 consume thành công lần 1, path đã resolve /api/v1/leaves/55/cancel
        var consumed = draftStore.consumeForUser(draftId, 7L);
        assertTrue(consumed.isPresent());
        assertEquals("/api/v1/leaves/55/cancel", consumed.get().resolvedPath());

        // Dùng lại lần 2 phải bị chặn (one-time use)
        assertTrue(draftStore.consumeForUser(draftId, 7L).isEmpty());
    }
}

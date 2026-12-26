package com.attendance.module.system.service;

import com.attendance.enums.ErrorCode;
import com.attendance.exception.AppException;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.service.AuthenticatedUserService;
import com.attendance.module.auth.service.DataScopeService;
import com.attendance.module.auth.service.RbacService;
import com.attendance.module.system.dto.WorkflowNotificationDTO;
import com.attendance.module.system.dto.WorkflowNotificationDTO.NotificationFeedResponse;
import com.attendance.module.system.dto.WorkflowNotificationDTO.NotificationItem;
import com.attendance.module.system.dto.WorkflowNotificationDTO.PendingReminderItem;
import com.attendance.module.system.dto.WorkflowNotificationDTO.PendingRemindersResponse;
import com.attendance.module.system.model.WorkflowNotification;
import com.attendance.module.system.repository.WorkflowNotificationRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.CompletableFuture;

/**
 * Dịch vụ thông báo luồng nghiệp vụ tập trung:
 * <ul>
 *   <li>Lưu bền vào bảng {@code workflow_notifications} (người nhận offline đăng nhập lại vẫn thấy).</li>
 *   <li>Đẩy realtime sau commit qua WebSocket STOMP {@code /topic/workflow-notifications/{userId}}.</li>
 *   <li>Tùy chọn gửi email bất đồng bộ khi SMTP đã cấu hình.</li>
 *   <li>Tổng hợp nhắc việc nghiệp vụ theo trạng thái sống trong DB đúng theo quyền & luật SoD của từng tài khoản.</li>
 * </ul>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WorkflowNotificationService {

    private final WorkflowNotificationRepository notificationRepository;
    private final JdbcTemplate jdbc;
    private final RbacService rbacService;
    private final DataScopeService dataScopeService;
    private final AuthenticatedUserService authenticatedUserService;

    @Autowired(required = false)
    private SimpMessagingTemplate messagingTemplate;

    @Autowired(required = false)
    private JavaMailSender mailSender;

    @Value("${spring.mail.username:}")
    private String mailUsername;

    /**
     * Gửi thông báo tới đúng 1 nhân sự cụ thể.
     */
    @Transactional
    public void notifyUser(
            Long recipientUserId,
            String eventType,
            String module,
            String title,
            String message,
            String actionUrl,
            String entityType,
            Long entityId,
            String severity
    ) {
        if (recipientUserId == null || title == null || title.isBlank() || message == null || message.isBlank()) {
            return;
        }
        notifyUsers(List.of(recipientUserId), eventType, module, title, message, actionUrl, entityType, entityId, severity);
    }

    /**
     * Tự động tìm tất cả nhân sự ACTIVE đang giữ quyền {@code permissionCode} (loại trừ các user vi phạm SoD)
     * và gửi thông báo tới họ.
     */
    @Transactional
    public void notifyByPermission(
            String permissionCode,
            Collection<Long> excludedUserIds,
            String eventType,
            String module,
            String title,
            String message,
            String actionUrl,
            String entityType,
            Long entityId,
            String severity
    ) {
        if (permissionCode == null || permissionCode.isBlank() || jdbc == null) {
            return;
        }
        Set<Long> excluded = new HashSet<>();
        if (excludedUserIds != null) {
            for (Long id : excludedUserIds) {
                if (id != null) excluded.add(id);
            }
        }
        List<Long> recipients = findActiveUsersWithPermission(permissionCode).stream()
                .filter(uid -> !excluded.contains(uid))
                .distinct()
                .toList();
        if (recipients.isEmpty()) {
            return;
        }
        notifyUsers(recipients, eventType, module, title, message, actionUrl, entityType, entityId, severity);
    }

    @Transactional
    public void notifyUsers(
            Collection<Long> recipientUserIds,
            String eventType,
            String module,
            String title,
            String message,
            String actionUrl,
            String entityType,
            Long entityId,
            String severity
    ) {
        if (recipientUserIds == null || recipientUserIds.isEmpty()) {
            return;
        }
        Set<Long> distinctIds = new LinkedHashSet<>();
        for (Long id : recipientUserIds) {
            if (id != null) distinctIds.add(id);
        }
        if (distinctIds.isEmpty()) {
            return;
        }
        String safeSeverity = (severity == null || severity.isBlank()) ? "INFO" : severity.trim().toUpperCase(Locale.ROOT);
        List<WorkflowNotification> toSave = new ArrayList<>(distinctIds.size());
        LocalDateTime now = LocalDateTime.now();
        for (Long uid : distinctIds) {
            toSave.add(WorkflowNotification.builder()
                    .recipientUserId(uid)
                    .eventType(eventType != null ? eventType : "WORKFLOW_EVENT")
                    .module(module != null ? module : "SYSTEM")
                    .title(truncate(title, 200))
                    .message(truncate(message, 1000))
                    .actionUrl(actionUrl)
                    .entityType(entityType)
                    .entityId(entityId)
                    .severity(safeSeverity)
                    .isRead(false)
                    .createdAt(now)
                    .build());
        }
        List<WorkflowNotification> saved = notificationRepository.saveAll(toSave);
        List<NotificationItem> dtos = saved.stream().map(NotificationItem::from).toList();
        dispatchAfterCommit(dtos);
    }

    @Transactional(readOnly = true)
    public NotificationFeedResponse listForCurrentUser(int limit) {
        User current = authenticatedUserService.getCurrentUser();
        int safeLimit = Math.max(1, Math.min(limit <= 0 ? 30 : limit, 100));
        long unread = notificationRepository.countByRecipientUserIdAndIsReadFalse(current.getId());
        List<NotificationItem> items = notificationRepository
                .findByRecipientUserIdOrderByCreatedAtDescIdDesc(current.getId(), PageRequest.of(0, safeLimit))
                .stream()
                .map(NotificationItem::from)
                .toList();
        return new NotificationFeedResponse(unread, items);
    }

    @Transactional
    public NotificationItem markRead(Long notificationId) {
        User current = authenticatedUserService.getCurrentUser();
        WorkflowNotification notif = notificationRepository.findByIdAndRecipientUserId(notificationId, current.getId())
                .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy thông báo"));
        if (!Boolean.TRUE.equals(notif.getIsRead())) {
            notif.setIsRead(true);
            notif.setReadAt(LocalDateTime.now());
            notif = notificationRepository.save(notif);
        }
        return NotificationItem.from(notif);
    }

    @Transactional
    public int markAllRead() {
        User current = authenticatedUserService.getCurrentUser();
        return notificationRepository.markAllReadForUser(current.getId(), LocalDateTime.now());
    }

    /**
     * Quét trực tiếp trạng thái sống trong DB để tổng hợp toàn bộ đầu việc nghiệp vụ
     * đang chờ chính {@code currentUser} xử lý (tôn trọng quyền & tách biệt trách nhiệm SoD).
     * Dùng chung cho Chatbot nhắc việc chủ động, hỏi đáp trợ lý AI và kiểm tra offline khi đăng nhập lại.
     */
    @Transactional(readOnly = true)
    public PendingRemindersResponse getPendingRemindersForCurrentUser() {
        User current = authenticatedUserService.getCurrentUser();
        return getPendingReminders(current);
    }

    @Transactional(readOnly = true)
    public PendingRemindersResponse getPendingReminders(User currentUser) {
        if (currentUser == null || currentUser.getId() == null) {
            return new PendingRemindersResponse(0, List.of());
        }
        Long uid = currentUser.getId();
        Set<String> perms = rbacService != null ? rbacService.getPermissionsForUser(currentUser) : Set.of();
        if (perms == null || perms.isEmpty()) {
            return new PendingRemindersResponse(0, List.of());
        }
        List<PendingReminderItem> items = new ArrayList<>();

        // 1. Kỳ công đã khóa nhưng chưa có bản lương đang chạy / đã chốt -> nhắc Maker (payroll:calculate)
        if (perms.contains("payroll:calculate")) {
            List<Map<String, Object>> rows = jdbc.queryForList("""
                    SELECT tp.id, tp.month, tp.year, tp.current_revision
                    FROM timesheet_periods tp
                    WHERE tp.status = 'LOCKED'
                      AND NOT EXISTS (
                        SELECT 1 FROM payroll_runs pr
                        JOIN payroll_revisions r ON r.run_id = pr.id
                        WHERE pr.timesheet_period_id = tp.id
                          AND (r.state IN ('APPROVED', 'PAID')
                               OR (r.state IN ('CALCULATED', 'VERIFIED', 'HR_CONFIRMED')
                                   AND r.timesheet_revision_number = tp.current_revision))
                      )
                    ORDER BY tp.year DESC, tp.month DESC
                    LIMIT 5
                    """);
            for (Map<String, Object> row : rows) {
                int m = ((Number) row.get("month")).intValue();
                int y = ((Number) row.get("year")).intValue();
                long pid = ((Number) row.get("id")).longValue();
                items.add(new PendingReminderItem(
                        "PAYROLL_READY_TO_CALCULATE", "PAYROLL", "HIGH",
                        String.format("Kỳ công Tháng %02d/%d đã khóa — chờ tính lương", m, y),
                        String.format("Kỳ công Tháng %02d/%d đã chốt xong và chưa có bản tính lương. Vui lòng tạo bản tính lương.", m, y),
                        "Tính lương ngay", "/manager/payroll", pid));
            }
        }

        // 2. Bản lương CALCULATED chờ Checker thẩm tra (SoD: maker_id != uid)
        if (perms.contains("payroll:verify")) {
            List<Map<String, Object>> rows = jdbc.queryForList("""
                    SELECT r.id, r.revision_number, tp.month, tp.year
                    FROM payroll_revisions r
                    JOIN payroll_runs pr ON pr.id = r.run_id
                    JOIN timesheet_periods tp ON tp.id = pr.timesheet_period_id
                    WHERE r.state = 'CALCULATED'
                      AND (r.maker_id IS NULL OR r.maker_id <> ?)
                      AND NOT EXISTS (
                        SELECT 1 FROM payroll_revisions r2
                        WHERE r2.run_id = r.run_id AND r2.state IN ('APPROVED', 'PAID')
                      )
                    ORDER BY tp.year DESC, tp.month DESC, r.revision_number DESC
                    LIMIT 5
                    """, uid);
            for (Map<String, Object> row : rows) {
                int m = ((Number) row.get("month")).intValue();
                int y = ((Number) row.get("year")).intValue();
                int revNo = ((Number) row.get("revision_number")).intValue();
                long revId = ((Number) row.get("id")).longValue();
                items.add(new PendingReminderItem(
                        "PAYROLL_AWAITING_VERIFY", "PAYROLL", "HIGH",
                        String.format("Bản lương Lần %d Tháng %02d/%d chờ thẩm tra", revNo, m, y),
                        String.format("Chuyên viên tiền lương đã tính xong bảng lương Tháng %02d/%d (Lần %d). Cần Kế toán trưởng thẩm tra.", m, y, revNo),
                        "Mở bảng lương thẩm tra", "/manager/payroll", revId));
            }
        }

        // 3. Bản lương VERIFIED chờ Nhân sự xác nhận (SoD: maker_id != uid && checker_id != uid)
        if (perms.contains("payroll:hr_confirm")) {
            List<Map<String, Object>> rows = jdbc.queryForList("""
                    SELECT r.id, r.revision_number, tp.month, tp.year
                    FROM payroll_revisions r
                    JOIN payroll_runs pr ON pr.id = r.run_id
                    JOIN timesheet_periods tp ON tp.id = pr.timesheet_period_id
                    WHERE r.state = 'VERIFIED'
                      AND (r.maker_id IS NULL OR r.maker_id <> ?)
                      AND (r.checker_id IS NULL OR r.checker_id <> ?)
                      AND NOT EXISTS (
                        SELECT 1 FROM payroll_revisions r2
                        WHERE r2.run_id = r.run_id AND r2.state IN ('APPROVED', 'PAID')
                      )
                    ORDER BY tp.year DESC, tp.month DESC, r.revision_number DESC
                    LIMIT 5
                    """, uid, uid);
            for (Map<String, Object> row : rows) {
                int m = ((Number) row.get("month")).intValue();
                int y = ((Number) row.get("year")).intValue();
                int revNo = ((Number) row.get("revision_number")).intValue();
                long revId = ((Number) row.get("id")).longValue();
                items.add(new PendingReminderItem(
                        "PAYROLL_AWAITING_HR_CONFIRM", "PAYROLL", "HIGH",
                        String.format("Bản lương Lần %d Tháng %02d/%d chờ Nhân sự xác nhận", revNo, m, y),
                        String.format("Kế toán trưởng đã thẩm tra xong bảng lương Tháng %02d/%d (Lần %d). Cần Trưởng phòng Nhân sự đối chiếu và xác nhận.", m, y, revNo),
                        "Xác nhận bảng lương", "/manager/payroll", revId));
            }
        }

        // 4. Bản lương HR_CONFIRMED chờ Tổng Giám đốc phê duyệt (SoD)
        if (perms.contains("payroll:approve")) {
            List<Map<String, Object>> rows = jdbc.queryForList("""
                    SELECT r.id, r.revision_number, tp.month, tp.year
                    FROM payroll_revisions r
                    JOIN payroll_runs pr ON pr.id = r.run_id
                    JOIN timesheet_periods tp ON tp.id = pr.timesheet_period_id
                    WHERE r.state = 'HR_CONFIRMED'
                      AND (r.maker_id IS NULL OR r.maker_id <> ?)
                      AND (r.checker_id IS NULL OR r.checker_id <> ?)
                      AND (r.hr_confirmer_id IS NULL OR r.hr_confirmer_id <> ?)
                      AND NOT EXISTS (
                        SELECT 1 FROM payroll_revisions r2
                        WHERE r2.run_id = r.run_id AND r2.state IN ('APPROVED', 'PAID')
                      )
                    ORDER BY tp.year DESC, tp.month DESC, r.revision_number DESC
                    LIMIT 5
                    """, uid, uid, uid);
            for (Map<String, Object> row : rows) {
                int m = ((Number) row.get("month")).intValue();
                int y = ((Number) row.get("year")).intValue();
                int revNo = ((Number) row.get("revision_number")).intValue();
                long revId = ((Number) row.get("id")).longValue();
                items.add(new PendingReminderItem(
                        "PAYROLL_AWAITING_APPROVE", "PAYROLL", "HIGH",
                        String.format("Bản lương Lần %d Tháng %02d/%d chờ phê duyệt", revNo, m, y),
                        String.format("Nhân sự đã xác nhận bảng lương Tháng %02d/%d (Lần %d). Chờ Ban Giám đốc phê duyệt để lập lệnh chi.", m, y, revNo),
                        "Phê duyệt bảng lương", "/manager/payroll", revId));
            }
        }

        // 5. Bản lương APPROVED chưa có lệnh chi -> nhắc người lập lệnh chi (disbursement:create)
        if (perms.contains("disbursement:create")) {
            List<Map<String, Object>> rows = jdbc.queryForList("""
                    SELECT r.id, r.revision_number, tp.month, tp.year
                    FROM payroll_revisions r
                    JOIN payroll_runs pr ON pr.id = r.run_id
                    JOIN timesheet_periods tp ON tp.id = pr.timesheet_period_id
                    WHERE r.state = 'APPROVED'
                      AND NOT EXISTS (
                        SELECT 1 FROM bank_disbursement_orders o
                        WHERE o.payroll_revision_id = r.id
                      )
                    ORDER BY tp.year DESC, tp.month DESC
                    LIMIT 5
                    """);
            for (Map<String, Object> row : rows) {
                int m = ((Number) row.get("month")).intValue();
                int y = ((Number) row.get("year")).intValue();
                long revId = ((Number) row.get("id")).longValue();
                items.add(new PendingReminderItem(
                        "DISBURSEMENT_AWAITING_CREATE", "DISBURSEMENT", "HIGH",
                        String.format("Bản lương Tháng %02d/%d đã duyệt — cần tạo Lệnh chi", m, y),
                        String.format("Tổng Giám đốc đã phê duyệt bảng lương Tháng %02d/%d. Vui lòng tạo Lệnh chi lương nháp để trình ký số.", m, y),
                        "Tạo lệnh chi lương", "/manager/disbursements", revId));
            }
        }

        // 6. Lệnh chi DRAFT chờ Tổng Giám đốc ký số PKI (SoD: created_by_user_id != uid)
        if (perms.contains("disbursement:sign_approve")) {
            List<Map<String, Object>> rows = jdbc.queryForList("""
                    SELECT o.id, o.order_code, o.total_amount, tp.month, tp.year
                    FROM bank_disbursement_orders o
                    JOIN payroll_revisions r ON r.id = o.payroll_revision_id
                    JOIN payroll_runs pr ON pr.id = r.run_id
                    JOIN timesheet_periods tp ON tp.id = pr.timesheet_period_id
                    WHERE o.status = 'DRAFT'
                      AND (o.created_by_user_id IS NULL OR o.created_by_user_id <> ?)
                    ORDER BY o.id DESC
                    LIMIT 5
                    """, uid);
            for (Map<String, Object> row : rows) {
                int m = ((Number) row.get("month")).intValue();
                int y = ((Number) row.get("year")).intValue();
                long oid = ((Number) row.get("id")).longValue();
                String code = Objects.toString(row.get("order_code"), "#" + oid);
                items.add(new PendingReminderItem(
                        "DISBURSEMENT_AWAITING_SIGN", "DISBURSEMENT", "HIGH",
                        String.format("Lệnh chi %s (Tháng %02d/%d) chờ ký số PKI", code, m, y),
                        String.format("Lệnh chi lương %s cho kỳ Tháng %02d/%d đang ở trạng thái Nháp và chờ Tổng Giám đốc ký số phê duyệt.", code, m, y),
                        "Ký lệnh chi", "/manager/disbursements", oid));
            }
        }

        // 7. Lệnh chi SIGNED chờ xuất UNC / gửi ngân hàng (payroll:export_unc)
        if (perms.contains("payroll:export_unc")) {
            List<Map<String, Object>> rows = jdbc.queryForList("""
                    SELECT o.id, o.order_code, tp.month, tp.year
                    FROM bank_disbursement_orders o
                    JOIN payroll_revisions r ON r.id = o.payroll_revision_id
                    JOIN payroll_runs pr ON pr.id = r.run_id
                    JOIN timesheet_periods tp ON tp.id = pr.timesheet_period_id
                    WHERE o.status = 'SIGNED'
                    ORDER BY o.id DESC
                    LIMIT 5
                    """);
            for (Map<String, Object> row : rows) {
                int m = ((Number) row.get("month")).intValue();
                int y = ((Number) row.get("year")).intValue();
                long oid = ((Number) row.get("id")).longValue();
                String code = Objects.toString(row.get("order_code"), "#" + oid);
                items.add(new PendingReminderItem(
                        "DISBURSEMENT_AWAITING_DISPATCH", "DISBURSEMENT", "MEDIUM",
                        String.format("Lệnh chi %s đã ký số — cần gửi ngân hàng / xuất UNC", code),
                        String.format("Lệnh chi lương Tháng %02d/%d (%s) đã được ký số PKI. Có thể xuất UNC hoặc gửi ngân hàng xử lý.", m, y, code),
                        "Mở lệnh chi lương", "/manager/disbursements", oid));
            }
        }

        // 8. Lệnh chi EXPORTED_PENDING_RECONCILIATION chờ đối soát (payroll:reconcile_paid)
        if (perms.contains("payroll:reconcile_paid")) {
            List<Map<String, Object>> rows = jdbc.queryForList("""
                    SELECT o.id, o.order_code, tp.month, tp.year
                    FROM bank_disbursement_orders o
                    JOIN payroll_revisions r ON r.id = o.payroll_revision_id
                    JOIN payroll_runs pr ON pr.id = r.run_id
                    JOIN timesheet_periods tp ON tp.id = pr.timesheet_period_id
                    WHERE o.status IN ('EXPORTED_PENDING_RECONCILIATION', 'PROCESSING')
                      AND NOT EXISTS (
                        SELECT 1 FROM bank_reconciliation_jobs j
                        WHERE j.order_id = o.id AND j.status IN ('WAITING_BANK', 'QUEUED', 'PROCESSING')
                      )
                    ORDER BY o.id DESC
                    LIMIT 5
                    """);
            for (Map<String, Object> row : rows) {
                int m = ((Number) row.get("month")).intValue();
                int y = ((Number) row.get("year")).intValue();
                long oid = ((Number) row.get("id")).longValue();
                String code = Objects.toString(row.get("order_code"), "#" + oid);
                items.add(new PendingReminderItem(
                        "DISBURSEMENT_AWAITING_RECONCILE", "DISBURSEMENT", "MEDIUM",
                        String.format("Lệnh chi %s (Tháng %02d/%d) chờ đối soát ngân hàng", code, m, y),
                        String.format("Lệnh chi %s đang chờ nạp phản hồi ngân hàng ký số hoặc gửi lại ngân hàng xử lý.", code),
                        "Đối soát lệnh chi", "/manager/disbursements", oid));
            }
        }

        // 9. Kỳ công đang mở chờ khóa (timesheet:lock_company)
        if (perms.contains("timesheet:lock_company")) {
            List<Map<String, Object>> rows = jdbc.queryForList("""
                    SELECT id, month, year, status
                    FROM timesheet_periods
                    WHERE status IN ('OPEN', 'REOPENED')
                    ORDER BY year DESC, month DESC
                    LIMIT 3
                    """);
            for (Map<String, Object> row : rows) {
                int m = ((Number) row.get("month")).intValue();
                int y = ((Number) row.get("year")).intValue();
                long pid = ((Number) row.get("id")).longValue();
                items.add(new PendingReminderItem(
                        "TIMESHEET_OPEN", "TIMESHEET", "MEDIUM",
                        String.format("Kỳ bảng công Tháng %02d/%d đang mở", m, y),
                        String.format("Kỳ công Tháng %02d/%d chưa khóa. Kiểm tra xác nhận các phòng ban và khóa bảng công khi đủ điều kiện.", m, y),
                        "Mở bảng công kỳ", "/manager/timesheets", pid));
            }
        }

        // 10. Đơn nghỉ/OT/giải trình chờ duyệt trong phạm vi quản lý
        if (perms.contains("leave:approve") || perms.contains("correction:approve")) {
            Set<Long> visibleUsers = new LinkedHashSet<>();
            if (dataScopeService != null) {
                if (perms.contains("leave:approve")) visibleUsers.addAll(dataScopeService.visibleUserIds("leave:approve"));
                if (perms.contains("correction:approve")) visibleUsers.addAll(dataScopeService.visibleUserIds("correction:approve"));
            }
            visibleUsers.remove(uid);
            if (!visibleUsers.isEmpty()) {
                String ph = String.join(",", Collections.nCopies(visibleUsers.size(), "?"));
                Long pendingReqCount = jdbc.queryForObject(
                        "SELECT COUNT(*) FROM employee_requests WHERE user_id IN (" + ph + ") AND status IN ('PENDING','PENDING_TIER_1','PENDING_TIER_2')",
                        Long.class, visibleUsers.toArray());
                if (pendingReqCount != null && pendingReqCount > 0) {
                    items.add(new PendingReminderItem(
                            "PENDING_EMPLOYEE_REQUESTS", "REQUEST", "MEDIUM",
                            String.format("Có %d đơn nghỉ/OT/giải trình chờ bạn duyệt", pendingReqCount),
                            String.format("Hiện có %d đơn từ của nhân sự thuộc phạm vi quản lý đang chờ phê duyệt.", pendingReqCount),
                            "Xem danh sách đơn", "/manager/leaves", null));
                }
            }
        }

        // 11. Chấm công từ xa chờ duyệt
        if (perms.contains("attendance:approve_remote") && dataScopeService != null) {
            Set<Long> visibleUsers = new LinkedHashSet<>(dataScopeService.visibleUserIds("attendance:approve_remote"));
            visibleUsers.remove(uid);
            if (!visibleUsers.isEmpty()) {
                String ph = String.join(",", Collections.nCopies(visibleUsers.size(), "?"));
                Long remoteCount = jdbc.queryForObject(
                        "SELECT COUNT(*) FROM attendances WHERE user_id IN (" + ph + ") AND status IN ('PENDING_REMOTE','PENDING_REMOTE_CHECKOUT')",
                        Long.class, visibleUsers.toArray());
                if (remoteCount != null && remoteCount > 0) {
                    items.add(new PendingReminderItem(
                            "PENDING_REMOTE_ATTENDANCE", "ATTENDANCE", "MEDIUM",
                            String.format("Có %d lượt chấm công từ xa chờ duyệt", remoteCount),
                            String.format("Nhân sự thuộc phạm vi quản lý có %d lượt chấm công từ xa đang chờ bạn xác nhận.", remoteCount),
                            "Duyệt chấm công từ xa", "/manager/attendance", null));
                }
            }
        }

        return new PendingRemindersResponse(items.size(), items);
    }

    /**
     * Trả danh sách tên người phụ trách bước kế tiếp theo permission (hỗ trợ Chatbot giải đáp "chờ ai xử lý").
     */
    @Transactional(readOnly = true)
    public List<String> findActiveUserNamesWithPermission(String permissionCode, Collection<Long> excludedUserIds) {
        if (permissionCode == null || permissionCode.isBlank() || jdbc == null) {
            return List.of();
        }
        Set<Long> excluded = excludedUserIds == null ? Set.of() : new HashSet<>(excludedUserIds);
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT DISTINCT u.id, u.full_name, u.job_title
                FROM permission_grants pg
                JOIN permissions p ON p.id = pg.permission_id
                JOIN users u ON u.id = pg.user_id
                WHERE p.code = ?
                  AND pg.status = 'ACTIVE'
                  AND u.status = 'ACTIVE'
                ORDER BY u.id
                """, permissionCode);
        List<String> names = new ArrayList<>();
        for (Map<String, Object> r : rows) {
            long id = ((Number) r.get("id")).longValue();
            if (excluded.contains(id)) continue;
            String name = Objects.toString(r.get("full_name"), "NV#" + id);
            String title = r.get("job_title") != null ? " (" + r.get("job_title") + ")" : "";
            names.add(name + title);
        }
        return names;
    }

    public List<Long> findActiveUsersWithPermission(String permissionCode) {
        if (permissionCode == null || permissionCode.isBlank() || jdbc == null) {
            return List.of();
        }
        return jdbc.queryForList("""
                SELECT DISTINCT u.id
                FROM permission_grants pg
                JOIN permissions p ON p.id = pg.permission_id
                JOIN users u ON u.id = pg.user_id
                WHERE p.code = ?
                  AND pg.status = 'ACTIVE'
                  AND u.status = 'ACTIVE'
                """, Long.class, permissionCode);
    }

    private void dispatchAfterCommit(List<NotificationItem> dtos) {
        Runnable pushAction = () -> {
            for (NotificationItem dto : dtos) {
                if (messagingTemplate != null) {
                    try {
                        messagingTemplate.convertAndSend("/topic/workflow-notifications/" + dto.recipientUserId(), dto);
                    } catch (Exception e) {
                        log.warn("[WORKFLOW_NOTIF] Lỗi đẩy WebSocket cho user={}: {}", dto.recipientUserId(), e.getMessage());
                    }
                }
                sendAsyncEmailIfConfigured(dto);
            }
        };
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    pushAction.run();
                }
            });
        } else {
            pushAction.run();
        }
    }

    private void sendAsyncEmailIfConfigured(NotificationItem dto) {
        if (mailSender == null || mailUsername == null || mailUsername.isBlank() || jdbc == null) {
            return;
        }
        if (!"HIGH".equalsIgnoreCase(dto.severity()) && !"WARNING".equalsIgnoreCase(dto.severity())
                && !"SUCCESS".equalsIgnoreCase(dto.severity())) {
            return;
        }
        CompletableFuture.runAsync(() -> {
            try {
                List<String> emails = jdbc.queryForList(
                        "SELECT email FROM users WHERE id = ? AND status = 'ACTIVE'",
                        String.class, dto.recipientUserId());
                if (emails.isEmpty() || emails.get(0) == null || emails.get(0).isBlank()) return;
                String to = emails.get(0).trim();
                if (to.endsWith(".local")) return; // Không gửi SMTP ra domain demo nội bộ
                SimpleMailMessage mail = new SimpleMailMessage();
                mail.setFrom(mailUsername);
                mail.setTo(to);
                mail.setSubject("[Chấm Công AI] " + dto.title());
                mail.setText(dto.message() + "\n\nVui lòng đăng nhập hệ thống để xử lý.");
                mailSender.send(mail);
            } catch (Exception e) {
                log.debug("[WORKFLOW_NOTIF] Bỏ qua gửi email async cho user={}: {}", dto.recipientUserId(), e.getMessage());
            }
        });
    }

    private static String truncate(String text, int maxLen) {
        if (text == null) return "";
        String t = text.trim();
        return t.length() <= maxLen ? t : t.substring(0, maxLen - 3) + "...";
    }
}

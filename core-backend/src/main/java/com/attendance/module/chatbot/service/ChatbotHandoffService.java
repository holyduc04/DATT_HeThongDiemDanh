package com.attendance.module.chatbot.service;

import com.attendance.enums.AccountStatus;
import com.attendance.enums.ErrorCode;
import com.attendance.exception.AppException;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.UserRepository;
import com.attendance.module.auth.service.DataScopeService;
import com.attendance.module.auth.service.RbacService;
import com.attendance.module.chatbot.dto.ChatbotHandoffDTO;
import com.attendance.module.chatbot.model.ChatbotHandoff;
import com.attendance.module.chatbot.repository.ChatbotHandoffRepository;
import com.attendance.module.system.service.AuditLogService;
import com.attendance.module.system.service.EmailService;
import com.attendance.security.ResourceContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.text.Normalizer;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.regex.Pattern;

/**
 * Dịch vụ điều phối hỗ trợ trung gian của Chatbot (Agent-Mediated Handoff).
 * <p>
 * Nguyên lý:
 * 1. Lưu bền vững vào DB (chatbot_handoffs) để người phụ trách luôn nhận được kể cả khi offline.
 * 2. Định tuyến theo đúng thẩm quyền RBAC + Scope thực tế (không để user ping sai người không có quyền).
 * 3. Phân ranh giới rõ giữa trường hồ sơ an toàn (autoUpdatable = true) và trường cấu trúc/phân quyền/lương (autoUpdatable = false -> mở màn hình quản trị).
 * 4. Đẩy WebSocket STOMP realtime cho cả 2 chiều (gửi yêu cầu & báo kết quả xử lý) + ghi AuditLog.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ChatbotHandoffService {

    private static final Pattern PHONE_PATTERN = Pattern.compile("^\\+?[0-9]{9,15}$");
    private static final Pattern EMAIL_PATTERN = Pattern.compile("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$");
    private static final Pattern CCCD_PATTERN = Pattern.compile("^[0-9]{9,12}$");

    private static final Set<String> AUTO_UPDATABLE_FIELDS = Set.of(
            "phoneNumber", "personalEmail", "fullName", "citizenId", "dateOfBirth", "gender"
    );

    private final ChatbotHandoffRepository handoffRepository;
    private final UserRepository userRepository;
    private final RbacService rbacService;
    private final DataScopeService dataScopeService;

    @Autowired(required = false)
    private AuditLogService auditLogService;

    @Autowired(required = false)
    private SimpMessagingTemplate messagingTemplate;

    @Autowired(required = false)
    private EmailService emailService;

    public record FieldSpec(
            String normalizedField,
            String fieldLabel,
            String domainCode,
            String domainLabel,
            List<String> requiredPermissions,
            boolean autoUpdatable,
            String managementRoute,
            String uiScreenLabel
    ) {}

    public record TargetUserResolution(
            User targetUser,
            String errorMessage
    ) {}

    public record AssigneeResolution(
            User selectedAssignee,
            List<User> eligibleAssignees,
            String rejectionMessage
    ) {}

    public boolean isAmbiguousField(String rawField) {
        String norm = normalizeKey(rawField);
        if (norm.isBlank()) return true;
        return Set.of(
                "thong tin ca nhan", "thong tin", "ho so", "ho so ca nhan", "ho so nhan vien",
                "du lieu", "du lieu ca nhan", "profile", "info", "other", "khac", "ca nhan"
        ).contains(norm);
    }

    public boolean isSelfServiceContactField(String normalizedField) {
        return "phoneNumber".equals(normalizedField) || "personalEmail".equals(normalizedField);
    }

    public FieldSpec classifyField(String rawField) {
        String norm = normalizeKey(rawField);
        if (norm.contains("sdt") || norm.contains("dien thoai") || norm.contains("phone")) {
            return new FieldSpec("phoneNumber", "Số điện thoại cá nhân", "HR_PROFILE", "Hồ sơ nhân sự",
                    List.of("user:update"), true, "/manager/users", "Quản lý nhân sự");
        }
        if (norm.contains("email ca nhan") || norm.contains("personalemail") || norm.contains("personal_email")) {
            return new FieldSpec("personalEmail", "Email cá nhân", "HR_PROFILE", "Hồ sơ nhân sự",
                    List.of("user:update"), true, "/manager/users", "Quản lý nhân sự");
        }
        if (norm.contains("ho ten") || norm.contains("ho va ten") || norm.contains("fullname") || norm.equals("ten")) {
            return new FieldSpec("fullName", "Họ và tên", "HR_PROFILE", "Hồ sơ nhân sự",
                    List.of("user:update"), true, "/manager/users", "Quản lý nhân sự");
        }
        if (norm.contains("cccd") || norm.contains("cmnd") || norm.contains("dinh danh") || norm.contains("citizen")) {
            return new FieldSpec("citizenId", "Số CCCD / Mã định danh", "HR_PROFILE", "Hồ sơ nhân sự",
                    List.of("user:update"), true, "/manager/users", "Quản lý nhân sự");
        }
        if (norm.contains("ngay sinh") || norm.contains("sinh nhat") || norm.contains("dob") || norm.contains("dateofbirth")) {
            return new FieldSpec("dateOfBirth", "Ngày sinh", "HR_PROFILE", "Hồ sơ nhân sự",
                    List.of("user:update"), true, "/manager/users", "Quản lý nhân sự");
        }
        if (norm.contains("gioi tinh") || norm.contains("gender")) {
            return new FieldSpec("gender", "Giới tính", "HR_PROFILE", "Hồ sơ nhân sự",
                    List.of("user:update"), true, "/manager/users", "Quản lý nhân sự");
        }
        if (norm.contains("phong ban") || norm.contains("department")) {
            return new FieldSpec("department", "Phòng ban trực thuộc", "ORG_STRUCTURE", "Cơ cấu tổ chức",
                    List.of("user:update"), false, "/manager/users", "Quản lý nhân sự");
        }
        if (norm.contains("chi nhanh") || norm.contains("branch")) {
            return new FieldSpec("branch", "Chi nhánh làm việc", "ORG_STRUCTURE", "Cơ cấu tổ chức",
                    List.of("user:update"), false, "/manager/users", "Quản lý nhân sự");
        }
        if (norm.contains("chuc danh") || norm.contains("chuc vu") || norm.contains("jobtitle") || norm.contains("hop dong")) {
            return new FieldSpec("jobTitle", "Chức danh / Hợp đồng", "ORG_STRUCTURE", "Cơ cấu tổ chức",
                    List.of("user:update"), false, "/manager/users", "Quản lý nhân sự");
        }
        if (norm.contains("khuon mat") || norm.contains("face") || norm.contains("anh the") || norm.contains("avatar")) {
            return new FieldSpec("faceId", "Ảnh nhận diện khuôn mặt", "FACE_ID", "Nhận diện khuôn mặt",
                    List.of("face:manage", "user:update"), false, "/manager/users", "Quản lý nhân sự");
        }
        if (norm.contains("luong") || norm.contains("phu cap") || norm.contains("bao hiem") || norm.contains("che do") || norm.contains("salary") || norm.contains("payroll")) {
            return new FieldSpec("salary", "Lương & chế độ", "COMPENSATION", "Lương & chế độ",
                    List.of("contract:salary_propose", "payroll:manage", "contract:salary_read"), false, "/manager/compensation", "Lương & chế độ");
        }
        if (norm.contains("quyen") || norm.contains("vai tro") || norm.contains("role") || norm.contains("email cong vu") || norm.contains("tai khoan")) {
            return new FieldSpec("role", "Vai trò / Quyền truy cập", "ACCESS_ROLE", "Phân quyền & Tài khoản",
                    List.of("role:manage", "user:update"), false, "/admin/roles", "Phân quyền hệ thống");
        }
        if (norm.contains("phan ca") || norm.contains("lich ca") || norm.contains("schedule")) {
            return new FieldSpec("schedule", "Phân ca làm việc", "ATTENDANCE", "Lịch & Phân ca",
                    List.of("schedule:manage", "schedule:assign"), false, "/manager/schedules", "Quản lý phân ca");
        }
        if (norm.contains("duyet don") || norm.contains("phe duyet")) {
            return new FieldSpec("leaveApproval", "Phê duyệt đơn từ", "ATTENDANCE", "Đơn từ",
                    List.of("leave:approve", "leave:approve_ot"), false, "/manager/leaves", "Quản lý đơn từ");
        }
        if (norm.contains("quy che") || norm.contains("chinh sach") || norm.contains("policy")) {
            return new FieldSpec("policy", "Quy chế & Chính sách", "SYSTEM", "Quy chế công ty",
                    List.of("policy:manage", "system:config"), false, "/admin/policies", "Quản lý quy chế");
        }
        if (norm.contains("gps") || norm.contains("cau hinh") || norm.contains("he thong") || norm.contains("config")) {
            return new FieldSpec("systemConfig", "Cấu hình hệ thống", "SYSTEM", "Cấu hình hệ thống",
                    List.of("system:config", "metadata:manage"), false, "/admin/metadata", "Cấu hình hệ thống");
        }
        return new FieldSpec("other", rawField != null && !rawField.isBlank() ? rawField.trim() : "Thông tin hồ sơ",
                "GENERAL", "Hỗ trợ nhân sự", List.of("user:update"), false, "/manager/users", "Quản lý nhân sự");
    }

    @Transactional(readOnly = true)
    public TargetUserResolution resolveTargetUser(User actor, String targetUserName) {
        if (targetUserName == null || targetUserName.isBlank()) {
            return new TargetUserResolution(actor, null);
        }
        String query = normalizeKey(targetUserName);
        if (Set.of("toi", "cua toi", "minh", "ban than", "self", "me").contains(query)) {
            return new TargetUserResolution(actor, null);
        }
        if (actor != null && matchesUser(actor, query)) {
            return new TargetUserResolution(actor, null);
        }
        List<User> matched = userRepository.findAll().stream()
                .filter(u -> u.getStatus() == null || u.getStatus() == AccountStatus.ACTIVE)
                .filter(u -> matchesUser(u, query))
                .toList();
        if (matched.isEmpty()) {
            return new TargetUserResolution(null, "Không tìm thấy nhân sự nào khớp với tên \"" + targetUserName + "\".");
        }
        if (matched.size() > 1) {
            String names = matched.stream().limit(4).map(this::formatUserDisplay).reduce((a, b) -> a + ", " + b).orElse("");
            return new TargetUserResolution(null,
                    "Có nhiều nhân sự khớp với tên \"" + targetUserName + "\": " + names + ". Vui lòng nêu rõ họ tên đầy đủ hoặc email công vụ.");
        }
        return new TargetUserResolution(matched.get(0), null);
    }

    @Transactional(readOnly = true)
    public boolean canActorOperateOnTarget(User actor, User target, FieldSpec spec) {
        if (actor == null || actor.getId() == null || target == null || target.getId() == null || spec == null) {
            return false;
        }
        ResourceContext resource = dataScopeService.createResourceContext(target);
        boolean isSelf = actor.getId().equals(target.getId());
        if (isSelf && isSelfServiceContactField(spec.normalizedField())) {
            if (rbacService.hasPermissionWithScope(actor.getId(), "user:update_contact_own", resource)) {
                return true;
            }
        }
        return hasAnyPermission(actor.getId(), spec.requiredPermissions(), resource);
    }

    @Transactional
    public User applyDirectFieldUpdate(User actor, Long targetUserId, String rawField, String rawValue) {
        if (actor == null || actor.getId() == null) {
            throw new AppException(ErrorCode.UNAUTHENTICATED, "Thiếu thông tin người thực hiện.");
        }
        FieldSpec spec = classifyField(rawField);
        if (!spec.autoUpdatable() || !AUTO_UPDATABLE_FIELDS.contains(spec.normalizedField())) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Mục " + spec.fieldLabel() + " cần được thực hiện trực tiếp tại màn hình " + spec.uiScreenLabel() + ".");
        }
        User target = userRepository.findById(targetUserId)
                .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy nhân sự cần cập nhật."));
        if (!canActorOperateOnTarget(actor, target, spec)) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN,
                    "Bạn không có thẩm quyền cập nhật mục " + spec.fieldLabel() + " cho " + target.getFullName() + ".");
        }
        String oldVal = readCurrentValue(target, spec.normalizedField());
        applyFieldToUser(target, spec.normalizedField(), rawValue);
        User saved = userRepository.save(target);

        boolean isSelf = actor.getId().equals(target.getId());
        if (auditLogService != null) {
            auditLogService.record(
                    isSelf ? "UPDATE_OWN_PROFILE_CHATBOT" : "UPDATE_USER_PROFILE_CHATBOT",
                    "User",
                    saved.getId(),
                    actor,
                    spec.normalizedField() + "=" + oldVal,
                    spec.normalizedField() + "=" + readCurrentValue(saved, spec.normalizedField()));
        }
        if (!isSelf) {
            autoResolveMatchingHandoffs(saved.getId(), Set.of(spec.normalizedField()), actor);
        }
        return saved;
    }

    public String readCurrentValue(User user, String normalizedField) {
        if (user == null || normalizedField == null) return null;
        return switch (normalizedField) {
            case "phoneNumber" -> user.getPhoneNumber();
            case "personalEmail" -> user.getPersonalEmail();
            case "fullName" -> user.getFullName();
            case "citizenId" -> user.getCitizenId();
            case "dateOfBirth" -> user.getDateOfBirth() != null ? user.getDateOfBirth().format(DateTimeFormatter.ofPattern("dd/MM/yyyy")) : null;
            case "gender" -> formatGenderLabel(user.getGender());
            case "department" -> user.getDepartment();
            case "branch" -> user.getBranch() != null ? user.getBranch().getBranchName() : null;
            case "jobTitle" -> user.getJobTitle();
            default -> null;
        };
    }

    @Transactional(readOnly = true)
    public AssigneeResolution resolveEligibleAssignees(User requester, FieldSpec spec, String preferredName) {
        if (requester == null || requester.getId() == null) {
            return new AssigneeResolution(null, List.of(), "Không xác định được người gửi yêu cầu.");
        }
        ResourceContext resource = dataScopeService.createResourceContext(requester);
        List<User> allActive = userRepository.findAll().stream()
                .filter(u -> u.getId() != null && !u.getId().equals(requester.getId()))
                .filter(u -> u.getStatus() == null || u.getStatus() == AccountStatus.ACTIVE)
                .toList();

        List<User> eligible = allActive.stream()
                .filter(candidate -> hasAnyPermission(candidate.getId(), spec.requiredPermissions(), resource))
                .sorted(Comparator
                        .comparing((User u) -> !isSameBranch(u, requester))
                        .thenComparing(u -> !isHrOrFinanceDepartment(u, spec.domainCode()))
                        .thenComparing(u -> isTopExecutiveOrAdmin(u))
                        .thenComparing(u -> u.getFullName() != null ? u.getFullName() : ""))
                .toList();

        if (eligible.isEmpty()) {
            return new AssigneeResolution(null, List.of(),
                    "Hiện chưa tìm thấy nhân sự phụ trách có thẩm quyền xử lý mục **" + spec.fieldLabel() + "** trong hệ thống.");
        }

        if (preferredName != null && !preferredName.isBlank()) {
            String query = normalizeKey(preferredName);
            List<User> matchedEligible = eligible.stream()
                    .filter(u -> matchesUser(u, query))
                    .toList();
            if (matchedEligible.size() == 1) {
                return new AssigneeResolution(matchedEligible.get(0), eligible, null);
            }
            if (matchedEligible.size() > 1) {
                String names = matchedEligible.stream().limit(3).map(this::formatUserDisplay).reduce((a, b) -> a + ", " + b).orElse("");
                return new AssigneeResolution(null, eligible,
                        "Có nhiều người phụ trách khớp với \"" + preferredName + "\": " + names + ". Vui lòng nêu rõ hơn.");
            }
            // Kiểm tra xem người dùng chỉ định có tồn tại nhưng không có quyền không
            Optional<User> unauthorizedPerson = allActive.stream().filter(u -> matchesUser(u, query)).findFirst();
            String suggested = eligible.stream().limit(3).map(this::formatUserDisplay).reduce((a, b) -> a + "; " + b).orElse("");
            if (unauthorizedPerson.isPresent()) {
                return new AssigneeResolution(null, eligible,
                        formatUserDisplay(unauthorizedPerson.get()) + " không có thẩm quyền xử lý mục **" + spec.fieldLabel()
                                + "**. Bạn có thể chuyển yêu cầu tới người phụ trách phù hợp: " + suggested + ".");
            }
            return new AssigneeResolution(null, eligible,
                    "Không tìm thấy nhân sự phụ trách phù hợp với tên \"" + preferredName
                            + "\". Người có thẩm quyền xử lý mục này gồm: " + suggested + ".");
        }

        return new AssigneeResolution(eligible.get(0), eligible, null);
    }

    @Transactional
    public ChatbotHandoff createHandoff(
            User requester,
            Long assigneeId,
            String rawTargetField,
            String proposedValue,
            String summary) {
        if (requester == null || requester.getId() == null) {
            throw new AppException(ErrorCode.UNAUTHENTICATED, "Thiếu thông tin người gửi.");
        }
        FieldSpec spec = classifyField(rawTargetField);
        User assignee = userRepository.findById(assigneeId)
                .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy người tiếp nhận hỗ trợ."));

        ResourceContext resource = dataScopeService.createResourceContext(requester);
        if (!hasAnyPermission(assignee.getId(), spec.requiredPermissions(), resource)) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN,
                    "Người tiếp nhận được chọn không có thẩm quyền xử lý mục " + spec.fieldLabel() + ".");
        }

        boolean autoUpdatable = spec.autoUpdatable()
                && AUTO_UPDATABLE_FIELDS.contains(spec.normalizedField())
                && proposedValue != null && !proposedValue.isBlank();

        String cleanProposed = proposedValue != null && !proposedValue.isBlank() ? proposedValue.trim() : null;
        if (autoUpdatable) {
            cleanProposed = validateAndNormalizeFieldValue(spec.normalizedField(), cleanProposed, requester.getId());
            if (isSameAsCurrentValue(requester, spec.normalizedField(), cleanProposed)) {
                throw new AppException(ErrorCode.VALIDATION_FAILED,
                        "Thông tin " + spec.fieldLabel() + " hiện tại trên hệ thống đã giống với giá trị bạn đề nghị.");
            }
        }

        if (handoffRepository.existsByRequesterIdAndAssigneeIdAndTargetFieldAndStatus(
                requester.getId(), assignee.getId(), spec.normalizedField(), "PENDING")) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Bạn đã có một yêu cầu hỗ trợ đang chờ xử lý cho mục " + spec.fieldLabel() + " gửi tới " + assignee.getFullName() + ".");
        }

        String currentValue = readCurrentValue(requester, spec.normalizedField());
        ChatbotHandoff handoff = ChatbotHandoff.builder()
                .requesterId(requester.getId())
                .assigneeId(assignee.getId())
                .domainCode(spec.domainCode())
                .targetField(spec.normalizedField())
                .currentValue(currentValue)
                .proposedValue(cleanProposed)
                .summary(summary != null && !summary.isBlank() ? summary.trim() : "Đề nghị hỗ trợ kiểm tra mục " + spec.fieldLabel())
                .autoUpdatable(autoUpdatable)
                .managementRoute(spec.managementRoute())
                .status("PENDING")
                .build();

        ChatbotHandoff saved = handoffRepository.save(handoff);
        if (auditLogService != null) {
            auditLogService.record("CREATE_CHATBOT_HANDOFF", "ChatbotHandoff", saved.getId(), requester,
                    null, "assigneeId=" + assignee.getId() + ",field=" + spec.normalizedField() + ",autoUpdatable=" + autoUpdatable);
        }

        ChatbotHandoffDTO dto = toDto(saved);
        pushWebSocketEvent(assignee.getId(), "HANDOFF_CREATED", dto);
        sendEmailNotificationSafely(assignee, dto);
        return saved;
    }

    @Transactional(readOnly = true)
    public List<ChatbotHandoffDTO> getInbox(Long userId, String statusFilter) {
        List<ChatbotHandoff> list = (statusFilter != null && !statusFilter.isBlank() && !"ALL".equalsIgnoreCase(statusFilter))
                ? handoffRepository.findByAssigneeIdAndStatusOrderByCreatedAtDesc(userId, statusFilter.trim().toUpperCase())
                : handoffRepository.findByAssigneeIdOrderByCreatedAtDesc(userId);
        return list.stream().map(this::toDto).toList();
    }

    @Transactional(readOnly = true)
    public List<ChatbotHandoffDTO> getSent(Long userId) {
        return handoffRepository.findByRequesterIdOrderByCreatedAtDesc(userId).stream()
                .map(this::toDto)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<ChatbotHandoffDTO> getUnseenUpdatesForRequester(Long requesterId) {
        return handoffRepository
                .findByRequesterIdAndStatusInAndRequesterSeenAtIsNullOrderByResolvedAtDesc(
                        requesterId, List.of("RESOLVED", "REJECTED"))
                .stream()
                .map(this::toDto)
                .toList();
    }

    @Transactional
    public ChatbotHandoffDTO acknowledgeRequesterUpdate(Long handoffId, User requester) {
        if (requester == null || requester.getId() == null) {
            throw new AppException(ErrorCode.UNAUTHENTICATED, "Thiếu thông tin người dùng.");
        }
        ChatbotHandoff handoff = handoffRepository.findById(handoffId)
                .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy yêu cầu hỗ trợ #" + handoffId));
        if (!requester.getId().equals(handoff.getRequesterId())) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Bạn không có quyền xác nhận thông báo này.");
        }
        if (handoff.getRequesterSeenAt() == null) {
            handoff.setRequesterSeenAt(LocalDateTime.now());
            handoff = handoffRepository.save(handoff);
        }
        return toDto(handoff);
    }

    /**
     * Tự động đối chiếu và đóng các yêu cầu hỗ trợ đang PENDING khi HR/Admin cập nhật trực tiếp
     * hồ sơ / Face ID / vai trò trên màn hình quản trị (không đi qua Chatbot).
     */
    @Transactional
    public int autoResolveMatchingHandoffs(Long targetUserId, Set<String> changedFields, User actor) {
        if (targetUserId == null || changedFields == null || changedFields.isEmpty()) {
            return 0;
        }
        List<ChatbotHandoff> pendingList = handoffRepository
                .findByRequesterIdAndStatusOrderByCreatedAtDesc(targetUserId, "PENDING");
        if (pendingList.isEmpty()) {
            return 0;
        }
        String actorName = actor != null && actor.getFullName() != null && !actor.getFullName().isBlank()
                ? actor.getFullName()
                : "Bộ phận phụ trách";
        int resolvedCount = 0;
        LocalDateTime now = LocalDateTime.now();
        for (ChatbotHandoff h : pendingList) {
            if (h.getTargetField() == null || !changedFields.contains(h.getTargetField())) {
                continue;
            }
            FieldSpec spec = classifyField(h.getTargetField());
            h.setStatus("RESOLVED");
            h.setResolvedBy(actor != null ? actor.getId() : h.getAssigneeId());
            h.setResolvedAt(now);
            if (h.getReadAt() == null) h.setReadAt(now);
            h.setResolutionNote("Thông tin " + spec.fieldLabel() + " của bạn đã được " + actorName + " cập nhật trực tiếp trên hệ thống.");
            ChatbotHandoff saved = handoffRepository.save(h);
            resolvedCount++;

            if (auditLogService != null) {
                auditLogService.record("AUTO_RESOLVE_CHATBOT_HANDOFF", "ChatbotHandoff", saved.getId(), actor,
                        "PENDING", "RESOLVED (auto-reconciled on direct update of " + h.getTargetField() + ")");
            }
            ChatbotHandoffDTO dto = toDto(saved);
            pushWebSocketEvent(saved.getRequesterId(), "HANDOFF_RESOLVED", dto);
            pushWebSocketEvent(saved.getAssigneeId(), "HANDOFF_UPDATED", dto);
        }
        return resolvedCount;
    }

    @Transactional(readOnly = true)
    public long countPendingInbox(Long userId) {
        return handoffRepository.countByAssigneeIdAndStatus(userId, "PENDING");
    }

    @Transactional
    public ChatbotHandoffDTO applyAutoUpdateAndResolve(Long handoffId, User actor, String note) {
        ChatbotHandoff handoff = loadPendingForAssignee(handoffId, actor);
        if (!handoff.isAutoUpdatable() || !AUTO_UPDATABLE_FIELDS.contains(handoff.getTargetField())) {
            throw new AppException(ErrorCode.VALIDATION_FAILED,
                    "Mục này thuộc dữ liệu cấu trúc/quản trị, không cho phép cập nhật tự động qua Chatbot. Vui lòng cập nhật trên màn hình quản lý rồi đánh dấu đã xử lý.");
        }
        if (handoff.getProposedValue() == null || handoff.getProposedValue().isBlank()) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Yêu cầu không có giá trị đề nghị mới để cập nhật tự động.");
        }

        User targetUser = userRepository.findById(handoff.getRequesterId())
                .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy nhân viên gửi yêu cầu."));

        ResourceContext resource = dataScopeService.createResourceContext(targetUser);
        if (!rbacService.hasPermissionWithScope(actor.getId(), "user:update", resource)) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Bạn không còn quyền cập nhật hồ sơ của nhân viên này.");
        }

        String oldVal = readCurrentValue(targetUser, handoff.getTargetField());
        String newVal = handoff.getProposedValue().trim();
        applyFieldToUser(targetUser, handoff.getTargetField(), newVal);
        userRepository.save(targetUser);

        handoff.setStatus("RESOLVED");
        handoff.setResolvedBy(actor.getId());
        handoff.setResolvedAt(LocalDateTime.now());
        if (handoff.getReadAt() == null) handoff.setReadAt(LocalDateTime.now());
        handoff.setResolutionNote(note != null && !note.isBlank()
                ? note.trim()
                : "Đã cập nhật tự động qua Chatbot theo xác nhận của " + actor.getFullName());
        ChatbotHandoff saved = handoffRepository.save(handoff);

        if (auditLogService != null) {
            auditLogService.record("RESOLVE_CHATBOT_HANDOFF_AUTO", "User", targetUser.getId(), actor,
                    handoff.getTargetField() + "=" + oldVal,
                    handoff.getTargetField() + "=" + newVal + " (handoffId=" + saved.getId() + ")");
        }

        ChatbotHandoffDTO dto = toDto(saved);
        pushWebSocketEvent(handoff.getRequesterId(), "HANDOFF_RESOLVED", dto);
        pushWebSocketEvent(actor.getId(), "HANDOFF_UPDATED", dto);
        return dto;
    }

    @Transactional
    public ChatbotHandoffDTO markResolvedManually(Long handoffId, User actor, String note) {
        ChatbotHandoff handoff = loadPendingForAssignee(handoffId, actor);
        handoff.setStatus("RESOLVED");
        handoff.setResolvedBy(actor.getId());
        handoff.setResolvedAt(LocalDateTime.now());
        if (handoff.getReadAt() == null) handoff.setReadAt(LocalDateTime.now());
        handoff.setResolutionNote(note != null && !note.isBlank()
                ? note.trim()
                : "Đã xử lý trực tiếp trên hệ thống bởi " + actor.getFullName());
        ChatbotHandoff saved = handoffRepository.save(handoff);

        if (auditLogService != null) {
            auditLogService.record("RESOLVE_CHATBOT_HANDOFF_MANUAL", "ChatbotHandoff", saved.getId(), actor,
                    "PENDING", "RESOLVED; note=" + saved.getResolutionNote());
        }

        ChatbotHandoffDTO dto = toDto(saved);
        pushWebSocketEvent(handoff.getRequesterId(), "HANDOFF_RESOLVED", dto);
        pushWebSocketEvent(actor.getId(), "HANDOFF_UPDATED", dto);
        return dto;
    }

    @Transactional
    public ChatbotHandoffDTO rejectHandoff(Long handoffId, User actor, String reason) {
        ChatbotHandoff handoff = loadPendingForAssignee(handoffId, actor);
        String cleanReason = reason != null && !reason.isBlank()
                ? reason.trim()
                : "Cần bổ sung thêm thông tin / chứng từ đối chiếu.";
        handoff.setStatus("REJECTED");
        handoff.setResolvedBy(actor.getId());
        handoff.setResolvedAt(LocalDateTime.now());
        if (handoff.getReadAt() == null) handoff.setReadAt(LocalDateTime.now());
        handoff.setResolutionNote(cleanReason);
        ChatbotHandoff saved = handoffRepository.save(handoff);

        if (auditLogService != null) {
            auditLogService.record("REJECT_CHATBOT_HANDOFF", "ChatbotHandoff", saved.getId(), actor,
                    "PENDING", "REJECTED; reason=" + cleanReason);
        }

        ChatbotHandoffDTO dto = toDto(saved);
        pushWebSocketEvent(handoff.getRequesterId(), "HANDOFF_REJECTED", dto);
        pushWebSocketEvent(actor.getId(), "HANDOFF_UPDATED", dto);
        return dto;
    }

    public ChatbotHandoffDTO toDto(ChatbotHandoff h) {
        User requester = userRepository.findById(h.getRequesterId()).orElse(null);
        User assignee = userRepository.findById(h.getAssigneeId()).orElse(null);
        FieldSpec spec = classifyField(h.getTargetField());
        return ChatbotHandoffDTO.builder()
                .id(h.getId())
                .requesterId(h.getRequesterId())
                .requesterName(requester != null ? requester.getFullName() : "Nhân viên")
                .requesterEmail(requester != null ? requester.getEmail() : null)
                .requesterDepartment(requester != null ? requester.getDepartment() : null)
                .requesterBranch(requester != null && requester.getBranch() != null ? requester.getBranch().getBranchName() : null)
                .assigneeId(h.getAssigneeId())
                .assigneeName(assignee != null ? assignee.getFullName() : "Người phụ trách")
                .assigneeEmail(assignee != null ? assignee.getEmail() : null)
                .assigneeJobTitle(assignee != null ? assignee.getJobTitle() : null)
                .domainCode(h.getDomainCode())
                .domainLabel(spec.domainLabel())
                .targetField(h.getTargetField())
                .targetFieldLabel(spec.fieldLabel())
                .currentValue(h.getCurrentValue())
                .proposedValue(h.getProposedValue())
                .summary(h.getSummary())
                .autoUpdatable(h.isAutoUpdatable())
                .managementRoute(h.getManagementRoute())
                .status(h.getStatus())
                .statusLabel(formatStatusLabel(h.getStatus()))
                .resolutionNote(h.getResolutionNote())
                .readAt(h.getReadAt())
                .resolvedAt(h.getResolvedAt())
                .requesterSeenAt(h.getRequesterSeenAt())
                .createdAt(h.getCreatedAt())
                .build();
    }

    private ChatbotHandoff loadPendingForAssignee(Long handoffId, User actor) {
        if (actor == null || actor.getId() == null) {
            throw new AppException(ErrorCode.UNAUTHENTICATED, "Thiếu thông tin người xử lý.");
        }
        ChatbotHandoff handoff = handoffRepository.findById(handoffId)
                .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy yêu cầu hỗ trợ #" + handoffId));
        if (!actor.getId().equals(handoff.getAssigneeId())) {
            throw new AppException(ErrorCode.AUTH_FORBIDDEN, "Yêu cầu hỗ trợ này không được giao cho bạn.");
        }
        if (!"PENDING".equalsIgnoreCase(handoff.getStatus())) {
            throw new AppException(ErrorCode.REQUEST_ALREADY_PROCESSED, "Yêu cầu hỗ trợ này đã được xử lý trước đó.");
        }
        return handoff;
    }

    public String validateAndNormalizeFieldValue(String field, String rawValue, Long targetUserId) {
        if (rawValue == null || rawValue.isBlank()) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Giá trị đề nghị không được để trống.");
        }
        String value = rawValue.trim();
        return switch (field) {
            case "phoneNumber" -> {
                String cleaned = value.replaceAll("[\\s\\-.]", "");
                if (!PHONE_PATTERN.matcher(cleaned).matches()) {
                    throw new AppException(ErrorCode.VALIDATION_FAILED,
                            "Số điện thoại không hợp lệ (cần gồm 9 đến 15 chữ số, có thể bắt đầu bằng +).");
                }
                yield cleaned;
            }
            case "personalEmail" -> {
                String cleaned = value.toLowerCase(Locale.ROOT);
                if (cleaned.length() > 150 || !EMAIL_PATTERN.matcher(cleaned).matches()) {
                    throw new AppException(ErrorCode.VALIDATION_FAILED, "Email cá nhân không hợp lệ (ví dụ: ten@gmail.com).");
                }
                yield cleaned;
            }
            case "citizenId" -> {
                String cleaned = value.replaceAll("[\\s\\-]", "");
                if (!CCCD_PATTERN.matcher(cleaned).matches()) {
                    throw new AppException(ErrorCode.VALIDATION_FAILED, "Số CCCD không hợp lệ (phải gồm 9 đến 12 chữ số).");
                }
                userRepository.findByCitizenId(cleaned).ifPresent(existing -> {
                    if (targetUserId == null || !existing.getId().equals(targetUserId)) {
                        throw new AppException(ErrorCode.VALIDATION_FAILED,
                                "Số CCCD này đã được đăng ký cho nhân viên khác trên hệ thống.");
                    }
                });
                yield cleaned;
            }
            case "dateOfBirth" -> {
                LocalDate dob = parseDate(value);
                if (dob == null) {
                    throw new AppException(ErrorCode.VALIDATION_FAILED,
                            "Ngày sinh không hợp lệ (vui lòng nhập theo định dạng DD/MM/YYYY hoặc YYYY-MM-DD).");
                }
                LocalDate today = LocalDate.now();
                if (dob.isAfter(today)) {
                    throw new AppException(ErrorCode.VALIDATION_FAILED, "Ngày sinh không được lớn hơn ngày hiện tại.");
                }
                if (dob.isBefore(LocalDate.of(1940, 1, 1)) || dob.isAfter(today.minusYears(15))) {
                    throw new AppException(ErrorCode.VALIDATION_FAILED,
                            "Ngày sinh không hợp lệ (nhân sự cần từ đủ 15 tuổi trở lên và sau năm 1940).");
                }
                yield dob.format(DateTimeFormatter.ofPattern("dd/MM/yyyy"));
            }
            case "gender" -> {
                String normalized = normalizeGender(value);
                if (normalized == null) {
                    throw new AppException(ErrorCode.VALIDATION_FAILED, "Giới tính không hợp lệ (chỉ nhận Nam, Nữ hoặc Khác).");
                }
                yield formatGenderLabel(normalized);
            }
            case "fullName" -> {
                String cleaned = value.replaceAll("\\s+", " ");
                if (cleaned.length() < 2 || cleaned.length() > 120) {
                    throw new AppException(ErrorCode.VALIDATION_FAILED, "Họ và tên phải từ 2 đến 120 ký tự.");
                }
                yield cleaned;
            }
            default -> value;
        };
    }

    public boolean isSameAsCurrentValue(User user, String field, String normalizedProposed) {
        if (user == null || field == null || normalizedProposed == null) return false;
        String current = readCurrentValue(user, field);
        if (current == null || current.isBlank()) return false;
        if ("personalEmail".equals(field)) {
            return current.trim().equalsIgnoreCase(normalizedProposed.trim());
        }
        if ("gender".equals(field)) {
            return Objects.equals(normalizeGender(current), normalizeGender(normalizedProposed));
        }
        return current.trim().equals(normalizedProposed.trim());
    }

    private void applyFieldToUser(User user, String field, String value) {
        String normalized = validateAndNormalizeFieldValue(field, value, user.getId());
        switch (field) {
            case "phoneNumber" -> user.setPhoneNumber(normalized);
            case "personalEmail" -> user.setPersonalEmail(normalized);
            case "fullName" -> user.setFullName(normalized);
            case "citizenId" -> user.setCitizenId(normalized);
            case "dateOfBirth" -> user.setDateOfBirth(parseDate(normalized));
            case "gender" -> user.setGender(normalizeGender(normalized));
            default -> throw new AppException(ErrorCode.VALIDATION_FAILED, "Trường không hỗ trợ cập nhật tự động: " + field);
        }
    }

    private LocalDate parseDate(String value) {
        if (value == null || value.isBlank()) return null;
        String clean = value.trim();
        for (DateTimeFormatter fmt : List.of(
                DateTimeFormatter.ISO_LOCAL_DATE,
                DateTimeFormatter.ofPattern("dd/MM/yyyy"),
                DateTimeFormatter.ofPattern("d/M/yyyy"),
                DateTimeFormatter.ofPattern("dd-MM-yyyy"))) {
            try {
                return LocalDate.parse(clean, fmt);
            } catch (Exception ignored) {}
        }
        return null;
    }

    private String normalizeGender(String raw) {
        String norm = normalizeKey(raw);
        if (norm.equals("nam") || norm.equals("male")) return "MALE";
        if (norm.equals("nu") || norm.equals("female")) return "FEMALE";
        if (norm.equals("khac") || norm.equals("other")) return "OTHER";
        return null;
    }

    private String formatGenderLabel(String gender) {
        if (gender == null) return null;
        return switch (gender.toUpperCase(Locale.ROOT)) {
            case "MALE" -> "Nam";
            case "FEMALE" -> "Nữ";
            case "OTHER" -> "Khác";
            default -> gender;
        };
    }

    private String formatStatusLabel(String status) {
        if (status == null) return "Chờ xử lý";
        return switch (status.toUpperCase(Locale.ROOT)) {
            case "PENDING" -> "Chờ xử lý";
            case "RESOLVED" -> "Đã xử lý";
            case "REJECTED" -> "Đã từ chối";
            default -> "Chưa xác định";
        };
    }

    private boolean hasAnyPermission(Long userId, List<String> permissions, ResourceContext resource) {
        for (String perm : permissions) {
            if (rbacService.hasPermissionWithScope(userId, perm, resource)) {
                return true;
            }
        }
        return false;
    }

    private boolean isSameBranch(User a, User b) {
        return a.getBranch() != null && b.getBranch() != null
                && Objects.equals(a.getBranch().getId(), b.getBranch().getId());
    }

    private boolean isHrOrFinanceDepartment(User u, String domainCode) {
        String dept = normalizeKey(u.getDepartment());
        if ("COMPENSATION".equals(domainCode)) {
            return dept.contains("ke toan") || dept.contains("tai chinh") || dept.contains("nhan su") || dept.contains("c&b");
        }
        if ("ACCESS_ROLE".equals(domainCode)) {
            return dept.contains("it") || dept.contains("cong nghe") || dept.contains("he thong") || dept.contains("nhan su");
        }
        return dept.contains("nhan su") || dept.contains("hanh chinh") || dept.contains("hr");
    }

    private boolean isTopExecutiveOrAdmin(User u) {
        String role = u.getRole() != null ? u.getRole().toUpperCase(Locale.ROOT) : "";
        return role.contains("ADMIN") || role.contains("DIRECTOR");
    }

    private boolean matchesUser(User u, String normalizedQuery) {
        if (normalizedQuery.isBlank()) return false;
        String name = normalizeKey(u.getFullName());
        String email = normalizeKey(u.getEmail());
        return (!name.isBlank() && (name.contains(normalizedQuery) || normalizedQuery.contains(name)))
                || (!email.isBlank() && email.contains(normalizedQuery));
    }

    private String formatUserDisplay(User u) {
        StringBuilder sb = new StringBuilder(u.getFullName() != null ? u.getFullName() : u.getEmail());
        if (u.getJobTitle() != null && !u.getJobTitle().isBlank()) {
            sb.append(" (").append(u.getJobTitle());
            if (u.getDepartment() != null && !u.getDepartment().isBlank()) {
                sb.append(" - ").append(u.getDepartment());
            }
            sb.append(")");
        }
        return sb.toString();
    }

    private void pushWebSocketEvent(Long targetUserId, String eventType, ChatbotHandoffDTO dto) {
        if (messagingTemplate == null || targetUserId == null || dto == null) return;
        try {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("eventType", eventType);
            payload.put("handoff", dto);
            messagingTemplate.convertAndSend("/topic/chatbot-handoffs/user/" + targetUserId, payload);
        } catch (Exception e) {
            log.warn("Không thể gửi WebSocket thông báo handoff tới user {}: {}", targetUserId, e.getMessage());
        }
    }

    private void sendEmailNotificationSafely(User assignee, ChatbotHandoffDTO dto) {
        if (emailService == null || assignee == null || assignee.getEmail() == null || assignee.getEmail().isBlank()) {
            return;
        }
        try {
            emailService.sendSupportHandoffEmail(
                    assignee.getEmail(),
                    assignee.getFullName(),
                    dto.getRequesterName(),
                    dto.getTargetFieldLabel(),
                    dto.getSummary(),
                    dto.getCurrentValue(),
                    dto.getProposedValue()
            );
        } catch (Exception e) {
            log.debug("Bỏ qua lỗi gửi email handoff tới {}: {}", assignee.getEmail(), e.getMessage());
        }
    }

    private String normalizeKey(String raw) {
        if (raw == null) return "";
        String decomposed = Normalizer.normalize(raw, Normalizer.Form.NFD)
                .replaceAll("\\p{InCombiningDiacriticalMarks}+", "")
                .replace('đ', 'd')
                .replace('Đ', 'd');
        return decomposed.toLowerCase(Locale.ROOT).trim();
    }
}

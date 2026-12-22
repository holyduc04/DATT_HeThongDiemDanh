package com.attendance.module.system.service;

import com.attendance.enums.AccountStatus;
import com.attendance.enums.ErrorCode;
import com.attendance.exception.AppException;
import com.attendance.module.auth.model.Department;
import com.attendance.module.auth.model.Permission;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.repository.DepartmentRepository;
import com.attendance.module.auth.repository.PermissionRepository;
import com.attendance.module.auth.service.AuthenticatedUserService;
import com.attendance.module.chatbot.service.DocumentParserService;
import com.attendance.module.chatbot.service.PolicyEmbeddingService;
import com.attendance.module.system.dto.PolicyDTO;
import com.attendance.module.system.model.Policy;
import com.attendance.module.system.model.PolicyDocumentType;
import com.attendance.module.system.model.PolicyVisibility;
import com.attendance.module.system.repository.PolicyRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class PolicyService {

    private final PolicyRepository policyRepository;
    private final PermissionRepository permissionRepository;
    private final DepartmentRepository departmentRepository;
    private final AuthenticatedUserService authenticatedUserService;
    private final AuditLogService auditLogService;
    private final FileStorageService fileStorageService;
    private final DocumentParserService documentParserService;
    private final PolicyEmbeddingService policyEmbeddingService;
    private final SystemMetadataService systemMetadataService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.attendance.module.leave.service.PublicHolidayService publicHolidayService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.attendance.module.leave.service.WorkingDayOverrideService workingDayOverrideService;

    @org.springframework.context.annotation.Lazy
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.attendance.module.payroll.service.CompensationAdministrationService compensationAdministrationService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.attendance.module.leave.service.OvertimePolicyService overtimePolicyService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.attendance.module.payroll.service.SalaryAdvancePolicyService salaryAdvancePolicyService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private AnnouncementScheduleSyncService announcementScheduleSyncService;

    @Transactional(readOnly = true)
    public List<PolicyDTO.Response> listVisible(Authentication authentication) {
        User currentUser = authenticatedUserService.getCurrentUser();
        Set<String> authorities = authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .collect(Collectors.toSet());
        boolean canManage = canManage(authorities);
        LocalDate today = LocalDate.now();
        return policyRepository.findAllByIsActiveTrueOrderByUpdatedAtDesc().stream()
                .filter(policy -> canManage || isEffective(policy, today))
                .filter(policy -> canView(policy, authorities, currentUser.getDepartmentId()))
                .map(policy -> toResponse(policy, canManage))
                .toList();
    }

    @Transactional(readOnly = true)
    public PolicyDTO.Response getVisible(Long id, Authentication authentication) {
        User currentUser = authenticatedUserService.getCurrentUser();
        Set<String> authorities = authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .collect(Collectors.toSet());
        boolean canManage = canManage(authorities);
        Policy policy = getPolicy(id);
        if (!canManage) {
            if (!policy.getIsActive() || !isEffective(policy, LocalDate.now())
                    || !canView(policy, authorities, currentUser.getDepartmentId())) {
                throw new AppException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy chính sách");
            }
        }
        return toResponse(policy, canManage);
    }

    @Transactional(readOnly = true)
    public PolicyDTO.LiveParametersResponse getLiveParameters() {
        LocalDate today = LocalDate.now();
        PolicyDTO.LiveParametersResponse res = new PolicyDTO.LiveParametersResponse();
        res.setGracePeriodMinutes(systemMetadataService.getIntConfig("attendance_grace_period_late_minutes", 5));
        res.setStandardWorkHoursPerDay(systemMetadataService.getDoubleConfig("attendance_standard_work_hours_per_day", 8.0));
        res.setMonth(today.getMonthValue());
        res.setYear(today.getYear());
        if (salaryAdvancePolicyService != null) {
            try {
                var advancePolicy = salaryAdvancePolicyService.resolve(today.getMonthValue(), today.getYear());
                if (advancePolicy != null) {
                    res.setAdvanceMaxPerRequest(advancePolicy.maxPerRequest());
                    res.setAdvanceMaxPerMonth(advancePolicy.maxPerMonth());
                    res.setAdvancePolicySourceNote(advancePolicy.sourceNote());
                }
            } catch (Exception ignored) {
                // Chưa ban hành chính sách tạm ứng cho kỳ hiện tại -> giữ null
            }
        }
        if (overtimePolicyService != null) {
            try {
                for (var ot : overtimePolicyService.list()) {
                    if (ot == null || ot.multiplier() == null) continue;
                    if (!"DAY".equalsIgnoreCase(ot.timeBand())) continue;
                    if (ot.effectiveFrom() != null && ot.effectiveFrom().isAfter(today)) continue;
                    if (ot.effectiveTo() != null && ot.effectiveTo().isBefore(today)) continue;
                    if ("WORKDAY".equalsIgnoreCase(ot.dayType()) && res.getOtWeekdayRate() == null) {
                        res.setOtWeekdayRate(ot.multiplier());
                    } else if ("REST_DAY".equalsIgnoreCase(ot.dayType()) && res.getOtWeekendRate() == null) {
                        res.setOtWeekendRate(ot.multiplier());
                    } else if ("HOLIDAY".equalsIgnoreCase(ot.dayType()) && res.getOtHolidayRate() == null) {
                        res.setOtHolidayRate(ot.multiplier());
                    }
                }
            } catch (Exception ignored) {
                // Giữ null nếu chưa có bảng hệ số OT
            }
        }
        return res;
    }

    @Transactional
    public PolicyDTO.Response create(PolicyDTO.Request request) {
        User actor = authenticatedUserService.getCurrentUser();
        Policy policy = new Policy();
        applyRequest(policy, request);
        policy.setCreatedBy(actor);
        policy.setUpdatedBy(actor);
        Policy saved = policyRepository.save(policy);
        PolicyDTO.ScheduleSyncSummary syncSummary = applySideEffectsByDocumentType(saved, request, actor);
        if (request.getReplacesPolicyId() != null && !request.getReplacesPolicyId().equals(saved.getId())) {
            Policy oldPolicy = getPolicy(request.getReplacesPolicyId());
            String oldAudit = auditValue(oldPolicy);
            oldPolicy.setIsActive(false);
            oldPolicy.setUpdatedBy(actor);
            policyRepository.save(oldPolicy);
            // Bảo vệ dữ liệu lịch sử: không xóa lịch lễ/làm bù/hệ số OT lịch sử, chỉ tắt văn bản & gỡ khỏi Chatbot
            try {
                policyEmbeddingService.indexPolicy(oldPolicy);
            } catch (Exception e) {
                log.warn("Không thể cập nhật chỉ mục embedding khi thay thế chính sách cũ id={}: {}", oldPolicy.getId(), e.getMessage());
            }
            auditLogService.record("REPLACE_POLICY", "Policy", oldPolicy.getId(), actor,
                    oldAudit, "replacedBy=" + saved.getId() + ", active=false");
        }
        try {
            policyEmbeddingService.indexPolicy(saved);
        } catch (Exception e) {
            log.warn("Không thể lập chỉ mục embedding cho chính sách id={}: {}", saved.getId(), e.getMessage());
        }
        auditLogService.record("CREATE_POLICY", "Policy", saved.getId(), actor,
                null, auditValue(saved));
        PolicyDTO.Response resp = toResponse(saved, true);
        resp.setSyncSummary(syncSummary);
        return resp;
    }

    @Transactional
    public PolicyDTO.Response update(Long id, PolicyDTO.Request request) {
        User actor = authenticatedUserService.getCurrentUser();
        Policy policy = getPolicy(id);
        String oldValue = auditValue(policy);
        applyRequest(policy, request);
        policy.setUpdatedBy(actor);
        Policy saved = policyRepository.save(policy);
        PolicyDTO.ScheduleSyncSummary syncSummary = null;
        if (Boolean.TRUE.equals(saved.getIsActive())) {
            syncSummary = applySideEffectsByDocumentType(saved, request, actor);
        }
        try {
            policyEmbeddingService.indexPolicy(saved);
        } catch (Exception e) {
            log.warn("Không thể lập chỉ mục embedding cho chính sách id={}: {}", saved.getId(), e.getMessage());
        }
        auditLogService.record("UPDATE_POLICY", "Policy", saved.getId(), actor,
                oldValue, auditValue(saved));
        PolicyDTO.Response resp = toResponse(saved, true);
        resp.setSyncSummary(syncSummary);
        return resp;
    }

    @Transactional
    public void deactivate(Long id) {
        User actor = authenticatedUserService.getCurrentUser();
        Policy policy = getPolicy(id);
        policy.setIsActive(false);
        policy.setUpdatedBy(actor);
        policyRepository.save(policy);
        // Bảo vệ dữ liệu lịch sử: giữ nguyên quá khứ & kỳ công đã khóa;
        // với ANNOUNCEMENT chỉ hoàn tác các ngày ngoại lệ tương lai chưa khóa
        if (policy.getDocumentType() == PolicyDocumentType.ANNOUNCEMENT && announcementScheduleSyncService != null) {
            announcementScheduleSyncService.rollbackFutureUnlockedOnDeactivate(policy, actor);
        }
        try {
            policyEmbeddingService.indexPolicy(policy);
        } catch (Exception e) {
            log.warn("Không thể cập nhật chỉ mục embedding khi ngừng chính sách id={}: {}", policy.getId(), e.getMessage());
        }
        auditLogService.record("DEACTIVATE_POLICY", "Policy", id, actor,
                auditValue(policy), "active=false");
    }

    @Transactional(readOnly = true)
    public PolicyDTO.ScheduleSyncSummary previewScheduleSync(PolicyDTO.ScheduleSyncPreviewRequest request) {
        if (announcementScheduleSyncService == null) {
            return new PolicyDTO.ScheduleSyncSummary();
        }
        return announcementScheduleSyncService.preview(request);
    }

    private PolicyDTO.ScheduleSyncSummary applySideEffectsByDocumentType(Policy saved, PolicyDTO.Request request, User actor) {
        if (!Boolean.TRUE.equals(saved.getIsActive())) {
            return null;
        }
        PolicyDocumentType docType = saved.getDocumentType() != null ? saved.getDocumentType() : PolicyDocumentType.POLICY;
        if (docType == PolicyDocumentType.POLICY) {
            if (saved.getEffectiveFrom() == null || !saved.getEffectiveFrom().isAfter(LocalDate.now())) {
                syncSafeOperationalParameters(saved, request);
            }
            if (Boolean.TRUE.equals(request.getSyncOvertimeRatePolicies())) {
                syncReviewedOvertimeRatePolicies(saved, request, actor);
            }
            return null;
        } else if (docType == PolicyDocumentType.ANNOUNCEMENT) {
            if (announcementScheduleSyncService != null) {
                return announcementScheduleSyncService.syncReviewedAnnouncement(saved, request, actor);
            }
            syncReviewedScheduleData(saved, request);
            return null;
        }
        return null;
    }

    private void syncSafeOperationalParameters(Policy saved, PolicyDTO.Request request) {
        if (!Boolean.TRUE.equals(request.getSyncOperationalParameters())) {
            return;
        }
        Long policyId = saved != null ? saved.getId() : null;
        String policyTitle = saved != null ? saved.getTitle() : null;
        if (request.getGracePeriodMinutes() != null && request.getGracePeriodMinutes() >= 0) {
            systemMetadataService.updateConfigValue(
                    "attendance_grace_period_late_minutes",
                    String.valueOf(request.getGracePeriodMinutes()),
                    policyId,
                    policyTitle);
        }
        Double workHours = request.getStandardWorkHours() != null
                ? request.getStandardWorkHours()
                : request.getStandardWorkHoursPerDay();
        if (workHours != null && workHours > 0) {
            systemMetadataService.updateConfigValue(
                    "attendance_standard_work_hours_per_day",
                    String.valueOf(workHours),
                    policyId,
                    policyTitle);
        }
    }

    private void syncReviewedScheduleData(Policy saved, PolicyDTO.Request request) {
        boolean isActive = Boolean.TRUE.equals(saved.getIsActive());
        if (publicHolidayService != null && (Boolean.TRUE.equals(request.getSyncHolidays()) || request.getHolidays() != null)) {
            try {
                List<com.attendance.module.leave.service.PublicHolidayService.ReviewedHolidayItem> items =
                        request.getHolidays() == null ? List.of()
                                : request.getHolidays().stream()
                                        .filter(h -> h != null && h.getStartDate() != null)
                                        .map(h -> new com.attendance.module.leave.service.PublicHolidayService.ReviewedHolidayItem(
                                                h.getHolidayName(),
                                                h.getStartDate(),
                                                h.getEndDate() != null ? h.getEndDate() : h.getStartDate(),
                                                h.getPayMultiplier()))
                                        .toList();
                publicHolidayService.syncReviewedHolidays(saved.getId(), isActive, items);
            } catch (Exception e) {
                log.warn("Không thể đồng bộ danh sách nghỉ lễ đã review từ Policy id={}: {}", saved.getId(), e.getMessage());
            }
        }
        if (workingDayOverrideService != null
                && (Boolean.TRUE.equals(request.getSyncWorkingDayOverrides()) || request.getWorkingDayOverrides() != null)) {
            try {
                List<com.attendance.module.leave.service.WorkingDayOverrideService.OverrideItem> items =
                        request.getWorkingDayOverrides() == null ? List.of()
                                : request.getWorkingDayOverrides().stream()
                                        .filter(o -> o != null && o.getWorkDate() != null)
                                        .map(o -> new com.attendance.module.leave.service.WorkingDayOverrideService.OverrideItem(
                                                o.getWorkDate(),
                                                o.getIsWorkingDay(),
                                                o.getReason()))
                                        .toList();
                workingDayOverrideService.syncReviewedOverrides(saved.getId(), isActive, items);
            } catch (Exception e) {
                log.warn("Không thể đồng bộ danh sách ngày làm bù đã review từ Policy id={}: {}", saved.getId(), e.getMessage());
            }
        }
    }

    private void syncReviewedRoleCompensationPolicies(Policy saved, PolicyDTO.Request request, User actor) {
        if (compensationAdministrationService == null || saved == null || saved.getId() == null) {
            return;
        }
        boolean shouldSync = Boolean.TRUE.equals(request.getSyncRoleCompensationPolicies())
                || (request.getRoleCompensationPolicies() != null && !request.getRoleCompensationPolicies().isEmpty());
        if (!shouldSync || request.getRoleCompensationPolicies() == null || request.getRoleCompensationPolicies().isEmpty()) {
            return;
        }
        List<com.attendance.module.payroll.service.CompensationAdministrationService.RoleCompensationPolicyRequest> mapped =
                request.getRoleCompensationPolicies().stream()
                        .filter(item -> item != null && (item.getRoleId() != null || (item.getRoleCode() != null && !item.getRoleCode().isBlank())))
                        .map(item -> new com.attendance.module.payroll.service.CompensationAdministrationService.RoleCompensationPolicyRequest(
                                item.getRoleId(),
                                item.getRoleCode(),
                                item.getRoleLevel(),
                                item.getDomain(),
                                item.getMinBaseSalary(),
                                item.getReferenceBaseSalary(),
                                item.getMaxBaseSalary(),
                                item.getMonthlyAllowance(),
                                item.getEffectiveFrom() != null ? item.getEffectiveFrom() : saved.getEffectiveFrom(),
                                item.getDecisionReference(),
                                saved.getId(),
                                item.getNotes(),
                                false,
                                null))
                        .toList();
        compensationAdministrationService.syncRolePoliciesFromPolicy(saved, mapped, actor);
    }

    private void deactivateLinkedEffects(Long policyId) {
        if (publicHolidayService != null) {
            try {
                publicHolidayService.removeBySourcePolicyId(policyId);
            } catch (Exception e) {
                log.warn("Không thể gỡ ngày lễ liên kết khi ngừng chính sách id={}: {}", policyId, e.getMessage());
            }
        }
        if (workingDayOverrideService != null) {
            try {
                workingDayOverrideService.removeBySourcePolicyId(policyId);
            } catch (Exception e) {
                log.warn("Không thể gỡ ngày làm bù liên kết khi ngừng chính sách id={}: {}", policyId, e.getMessage());
            }
        }
        if (overtimePolicyService != null) {
            try {
                overtimePolicyService.deactivateBySourcePolicy(policyId);
            } catch (Exception e) {
                log.warn("Không thể đóng chính sách tăng ca liên kết khi ngừng quy chế id={}: {}", policyId, e.getMessage());
            }
        }
    }

    private void syncReviewedOvertimeRatePolicies(Policy saved, PolicyDTO.Request request, User actor) {
        if (overtimePolicyService == null || saved == null || saved.getId() == null
                || !Boolean.TRUE.equals(saved.getIsActive())) {
            return;
        }
        List<PolicyDTO.OvertimeRatePolicyItem> items = new java.util.ArrayList<>();
        if (Boolean.TRUE.equals(request.getSyncOvertimeRatePolicies()) && request.getOvertimeRatePolicies() != null) {
            items.addAll(request.getOvertimeRatePolicies());
        } else if (Boolean.TRUE.equals(request.getSyncOperationalParameters()) && request.getOtRateNormal() != null) {
            PolicyDTO.OvertimeRatePolicyItem normalItem = new PolicyDTO.OvertimeRatePolicyItem();
            normalItem.setDayType("WORKDAY");
            normalItem.setTimeBand("DAY");
            normalItem.setMultiplier(java.math.BigDecimal.valueOf(request.getOtRateNormal())
                    .setScale(2, java.math.RoundingMode.HALF_UP));
            items.add(normalItem);
        } else {
            return;
        }
        if (items.isEmpty()) {
            overtimePolicyService.deactivateBySourcePolicy(saved.getId());
            return;
        }
        String note = "Đồng bộ từ Quy chế #" + saved.getId() + ": " + saved.getTitle();
        List<com.attendance.module.leave.service.OvertimePolicyService.RateSyncItem> syncItems = items.stream()
                .filter(i -> i != null && i.getDayType() != null && i.getMultiplier() != null)
                .map(i -> new com.attendance.module.leave.service.OvertimePolicyService.RateSyncItem(
                        i.getDayType().trim().toUpperCase(java.util.Locale.ROOT),
                        i.getTimeBand() == null || i.getTimeBand().isBlank()
                                ? "DAY" : i.getTimeBand().trim().toUpperCase(java.util.Locale.ROOT),
                        i.getMultiplier(),
                        saved.getEffectiveFrom(),
                        saved.getEffectiveTo(),
                        note))
                .toList();
        overtimePolicyService.syncPolicyRates(saved.getId(), syncItems, actor != null ? actor.getId() : null);
    }

    public void syncOvertimePoliciesFromPolicyContent(Policy policy, User actor) {
        if (overtimePolicyService == null || policy == null || policy.getId() == null
                || !Boolean.TRUE.equals(policy.getIsActive())) {
            return;
        }
        try {
            if (!overtimePolicyService.findBySourcePolicyId(policy.getId()).isEmpty()) {
                return;
            }
            if (documentParserService == null || policy.getContent() == null || policy.getContent().isBlank()) {
                return;
            }
            DocumentParserService.ExtractedParameters extracted = documentParserService.extractParameters(policy.getContent());
            if (extracted == null || extracted.suggestedOvertimeRatePolicies() == null
                    || extracted.suggestedOvertimeRatePolicies().isEmpty()) {
                return;
            }
            String note = "Đồng bộ từ Quy chế #" + policy.getId() + ": " + policy.getTitle();
            List<com.attendance.module.leave.service.OvertimePolicyService.RateSyncItem> syncItems =
                    extracted.suggestedOvertimeRatePolicies().stream()
                            .map(r -> new com.attendance.module.leave.service.OvertimePolicyService.RateSyncItem(
                                    r.dayType(), r.timeBand(), r.multiplier(),
                                    policy.getEffectiveFrom(), policy.getEffectiveTo(), note))
                            .toList();
            Long actorId = actor != null ? actor.getId()
                    : (policy.getUpdatedBy() != null ? policy.getUpdatedBy().getId()
                    : (policy.getCreatedBy() != null ? policy.getCreatedBy().getId() : null));
            overtimePolicyService.syncPolicyRates(policy.getId(), syncItems, actorId);
        } catch (Exception e) {
            log.warn("Không thể đồng bộ hệ số tăng ca từ quy chế id={}: {}", policy.getId(), e.getMessage());
        }
    }

    /**
     * Không tự động ghi ngầm PUBLIC_HOLIDAY từ regex nền (tránh rãi ngày linh tinh vào bảng ngày lễ 300%).
     * Lịch lễ / làm bù chỉ được đồng bộ khi người dùng xem trước (Preview) và xác nhận tường minh.
     */
    public void syncHolidayAnnouncement(Policy policy) {
        if (policy == null || policy.getId() == null) {
            return;
        }
        log.debug("Bỏ qua tự đồng bộ regex ngầm cho Policy id={} — chỉ đồng bộ lịch sau khi người dùng xác nhận Preview", policy.getId());
    }

    @Transactional
    public PolicyDTO.DocumentUploadResponse uploadDocument(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new AppException(ErrorCode.INVALID_REQUEST, "Tệp tải lên không được để trống");
        }
        String originalFilename = file.getOriginalFilename();
        String lowerName = originalFilename != null ? originalFilename.toLowerCase() : "";
        if (!lowerName.endsWith(".pdf") && !lowerName.endsWith(".docx") && !lowerName.endsWith(".txt")) {
            throw new AppException(ErrorCode.INVALID_REQUEST, "Chỉ hỗ trợ tệp định dạng .pdf, .docx hoặc .txt");
        }

        User actor = authenticatedUserService.getCurrentUser();
        String fileUrl = fileStorageService.uploadFile(file, "policy", actor.getId());
        if (fileUrl == null) {
            throw new AppException(ErrorCode.FILE_STORAGE_ERROR, "Không thể lưu tệp vào hệ thống lưu trữ");
        }

        String fileType = lowerName.endsWith(".pdf") ? "PDF" : (lowerName.endsWith(".docx") ? "DOCX" : "TXT");
        String extractedText = "";
        try {
            extractedText = documentParserService.extractText(file.getBytes(), originalFilename);
        } catch (Exception e) {
            log.warn("Không thể bóc tách nội dung từ tệp {}: {}", originalFilename, e.getMessage());
        }

        DocumentParserService.ExtractedParameters extractedParams = documentParserService.extractParameters(extractedText);

        int currentGrace = systemMetadataService.getIntConfig("attendance_grace_period_late_minutes", 5);
        long currentPenalty = systemMetadataService.getLongConfig("attendance_penalty_per_incident", 50000L);
        double currentWorkHours = systemMetadataService.getDoubleConfig("attendance_standard_work_hours_per_day", 8.0);
        double currentOtRate = systemMetadataService.getDoubleConfig("payroll_ot_rate_normal", 1.5);

        boolean isGraceDoc = extractedParams.suggestedGracePeriodMinutes() != null;
        boolean isPenaltyDoc = extractedParams.suggestedPenaltyAmount() != null;
        boolean isWorkHoursDoc = extractedParams.suggestedStandardWorkHours() != null;
        boolean isOtRateDoc = extractedParams.suggestedOtRateNormal() != null;

        PolicyDTO.DocumentUploadResponse response = new PolicyDTO.DocumentUploadResponse();
        response.setDetectedCategory(extractedParams.detectedCategory());
        response.setSuggestedGracePeriodMinutes(isGraceDoc ? extractedParams.suggestedGracePeriodMinutes() : currentGrace);
        response.setSuggestedPenaltyAmount(isPenaltyDoc ? extractedParams.suggestedPenaltyAmount() : currentPenalty);
        response.setSuggestedStandardWorkHours(isWorkHoursDoc ? extractedParams.suggestedStandardWorkHours() : currentWorkHours);
        response.setSuggestedOtRateNormal(isOtRateDoc ? extractedParams.suggestedOtRateNormal() : currentOtRate);
        response.setSuggestedEffectiveFrom(extractedParams.suggestedEffectiveFrom() != null ? extractedParams.suggestedEffectiveFrom() : LocalDate.now());
        response.setIsGracePeriodFromDocument(isGraceDoc);
        response.setIsPenaltyAmountFromDocument(isPenaltyDoc);
        response.setIsStandardWorkHoursFromDocument(isWorkHoursDoc);
        response.setIsOtRateNormalFromDocument(isOtRateDoc);
        response.setFileUrl(fileUrl);
        response.setFileName(originalFilename);
        response.setFileType(fileType);
        response.setExtractedText(extractedText);
        response.setSuggestedHolidays(toHolidayItems(extractedParams.suggestedHolidays()));
        response.setSuggestedWorkingDayOverrides(toOverrideItems(extractedParams.suggestedWorkingDayOverrides()));
        response.setSuggestedRoleCompensationPolicies(toRolePolicyItems(extractedParams.suggestedRoleCompensationPolicies()));
        response.setSuggestedOvertimeRatePolicies(toOvertimeRateItems(extractedParams.suggestedOvertimeRatePolicies()));
        response.setAiExtracted(extractedParams.aiExtracted());
        return response;
    }

    @Transactional(readOnly = true)
    public PolicyDTO.ExtractParametersResponse extractParametersFromRequest(PolicyDTO.ExtractParametersRequest request) {
        if (request == null) {
            return extractParametersFromText("");
        }
        String combined = (request.getTitle() != null && !request.getTitle().isBlank())
                ? request.getTitle().trim() + "\n" + (request.getText() != null ? request.getText() : "")
                : request.getText();
        PolicyDTO.ExtractParametersResponse res = extractParametersFromText(combined);
        if (request.getEffectiveFrom() != null && res.getSuggestedEffectiveFrom() == null) {
            res.setSuggestedEffectiveFrom(request.getEffectiveFrom());
        }
        return res;
    }

    @Transactional(readOnly = true)
    public PolicyDTO.ExtractParametersResponse extractParametersFromText(String text) {
        DocumentParserService.ExtractedParameters extractedParams = documentParserService.extractParameters(text);

        int currentGrace = systemMetadataService.getIntConfig("attendance_grace_period_late_minutes", 5);
        long currentPenalty = systemMetadataService.getLongConfig("attendance_penalty_per_incident", 50000L);
        double currentWorkHours = systemMetadataService.getDoubleConfig("attendance_standard_work_hours_per_day", 8.0);
        double currentOtRate = systemMetadataService.getDoubleConfig("payroll_ot_rate_normal", 1.5);

        boolean isGraceDoc = extractedParams.suggestedGracePeriodMinutes() != null;
        boolean isPenaltyDoc = extractedParams.suggestedPenaltyAmount() != null;
        boolean isWorkHoursDoc = extractedParams.suggestedStandardWorkHours() != null;
        boolean isOtRateDoc = extractedParams.suggestedOtRateNormal() != null;

        PolicyDTO.ExtractParametersResponse response = new PolicyDTO.ExtractParametersResponse();
        response.setDetectedCategory(extractedParams.detectedCategory());
        response.setSuggestedGracePeriodMinutes(isGraceDoc ? extractedParams.suggestedGracePeriodMinutes() : currentGrace);
        response.setSuggestedPenaltyAmount(isPenaltyDoc ? extractedParams.suggestedPenaltyAmount() : currentPenalty);
        response.setSuggestedStandardWorkHours(isWorkHoursDoc ? extractedParams.suggestedStandardWorkHours() : currentWorkHours);
        response.setSuggestedOtRateNormal(isOtRateDoc ? extractedParams.suggestedOtRateNormal() : currentOtRate);
        response.setSuggestedEffectiveFrom(extractedParams.suggestedEffectiveFrom() != null ? extractedParams.suggestedEffectiveFrom() : LocalDate.now());
        response.setIsGracePeriodFromDocument(isGraceDoc);
        response.setIsPenaltyAmountFromDocument(isPenaltyDoc);
        response.setIsStandardWorkHoursFromDocument(isWorkHoursDoc);
        response.setIsOtRateNormalFromDocument(isOtRateDoc);
        response.setSuggestedHolidays(toHolidayItems(extractedParams.suggestedHolidays()));
        response.setSuggestedWorkingDayOverrides(toOverrideItems(extractedParams.suggestedWorkingDayOverrides()));
        response.setSuggestedRoleCompensationPolicies(toRolePolicyItems(extractedParams.suggestedRoleCompensationPolicies()));
        response.setSuggestedOvertimeRatePolicies(toOvertimeRateItems(extractedParams.suggestedOvertimeRatePolicies()));
        response.setAiExtracted(extractedParams.aiExtracted());
        response.setWarnings(extractedParams.warnings());
        return response;
    }

    private List<PolicyDTO.OvertimeRatePolicyItem> toOvertimeRateItems(
            List<DocumentParserService.SuggestedOvertimeRatePolicy> list) {
        if (list == null || list.isEmpty()) return List.of();
        return list.stream().map(r -> {
            PolicyDTO.OvertimeRatePolicyItem item = new PolicyDTO.OvertimeRatePolicyItem();
            item.setDayType(r.dayType());
            item.setTimeBand(r.timeBand());
            item.setMultiplier(r.multiplier());
            return item;
        }).toList();
    }

    private List<PolicyDTO.RoleCompensationPolicyItem> toRolePolicyItems(
            List<DocumentParserService.SuggestedRoleCompensationPolicy> list) {
        if (list == null || list.isEmpty()) return List.of();
        return list.stream().map(r -> {
            PolicyDTO.RoleCompensationPolicyItem item = new PolicyDTO.RoleCompensationPolicyItem();
            item.setRoleCode(r.roleCode());
            item.setRoleLevel(r.roleLevel());
            item.setDomain(r.domain());
            item.setMinBaseSalary(r.minBaseSalary());
            item.setReferenceBaseSalary(r.referenceBaseSalary());
            item.setMaxBaseSalary(r.maxBaseSalary());
            item.setMonthlyAllowance(r.monthlyAllowance());
            item.setDecisionReference(r.decisionReference());
            item.setNotes(r.notes());
            return item;
        }).toList();
    }

    private List<PolicyDTO.HolidayItem> toHolidayItems(List<DocumentParserService.SuggestedHoliday> list) {
        if (list == null || list.isEmpty()) return List.of();
        return list.stream().map(h -> {
            PolicyDTO.HolidayItem item = new PolicyDTO.HolidayItem();
            item.setHolidayName(h.holidayName());
            item.setStartDate(h.startDate());
            item.setEndDate(h.endDate());
            item.setPayMultiplier(h.payMultiplier() != null ? h.payMultiplier() : new java.math.BigDecimal("3.00"));
            item.setSourceSnippet(h.sourceSnippet());
            return item;
        }).toList();
    }

    private List<PolicyDTO.WorkingDayOverrideItem> toOverrideItems(List<DocumentParserService.SuggestedWorkingDayOverride> list) {
        if (list == null || list.isEmpty()) return List.of();
        return list.stream().map(o -> {
            PolicyDTO.WorkingDayOverrideItem item = new PolicyDTO.WorkingDayOverrideItem();
            item.setWorkDate(o.workDate());
            item.setEndDate(o.endDate());
            item.setIsWorkingDay(o.isWorkingDay() != null ? o.isWorkingDay() : Boolean.TRUE);
            item.setReason(o.reason());
            item.setSourceSnippet(o.sourceSnippet());
            item.setBranchId(o.branchId());
            item.setDepartmentId(o.departmentId());
            item.setShiftId(o.shiftId());
            item.setOverrideStartTime(o.overrideStartTime());
            item.setOverrideEndTime(o.overrideEndTime());
            item.setCountsInNominalWorkdays(o.countsInNominalWorkdays());
            item.setExcusePayRate(o.excusePayRate());
            item.setExemptAnnualLeave(o.exemptAnnualLeave());
            item.setOtDayType(o.otDayType());
            item.setWaiveLate(o.waiveLate());
            item.setWaiveEarlyLeave(o.waiveEarlyLeave());
            item.setAllowRemoteWithoutGps(o.allowRemoteWithoutGps());
            item.setScopeWarning(o.scopeWarning());
            return item;
        }).toList();
    }

    @Transactional(readOnly = true)
    public List<PolicyDTO.PermissionOption> permissionOptions() {
        return permissionRepository.findAllByOrderByModuleAscCodeAsc().stream().map(permission -> {
            PolicyDTO.PermissionOption option = new PolicyDTO.PermissionOption();
            option.setCode(permission.getCode());
            option.setName(permission.getName());
            option.setModule(permission.getModule());
            return option;
        }).toList();
    }

    @Transactional(readOnly = true)
    public List<PolicyDTO.DepartmentOption> departmentOptions() {
        return departmentRepository.findByStatus(AccountStatus.ACTIVE).stream().map(department -> {
            PolicyDTO.DepartmentOption option = new PolicyDTO.DepartmentOption();
            option.setId(department.getId());
            option.setName(department.getDepartmentName());
            return option;
        }).toList();
    }

    private void applyRequest(Policy policy, PolicyDTO.Request request) {
        if (request.getEffectiveFrom() != null && request.getEffectiveTo() != null
                && request.getEffectiveTo().isBefore(request.getEffectiveFrom())) {
            throw new AppException(ErrorCode.INVALID_REQUEST, "Ngày kết thúc phải sau hoặc bằng ngày bắt đầu");
        }
        Permission requiredPermission = null;
        Department department = null;
        if (request.getVisibility() == PolicyVisibility.PRIVATE) {
            if (request.getRequiredPermission() == null || request.getRequiredPermission().isBlank()) {
                throw new AppException(ErrorCode.INVALID_REQUEST, "Chính sách riêng tư phải chỉ định quyền được xem");
            }
            requiredPermission = permissionRepository.findByCode(request.getRequiredPermission().trim())
                    .orElseThrow(() -> new AppException(ErrorCode.INVALID_REQUEST, "Quyền xem không tồn tại"));
            if (request.getDepartmentId() != null) {
                department = departmentRepository.findById(request.getDepartmentId())
                        .orElseThrow(() -> new AppException(ErrorCode.INVALID_REQUEST, "Phòng ban không tồn tại"));
            }
        }
        policy.setTitle(request.getTitle().trim());
        policy.setCategory(request.getCategory().trim());
        policy.setDocumentType(request.getDocumentType() != null ? request.getDocumentType() : PolicyDocumentType.POLICY);
        policy.setSummary(trimToNull(request.getSummary()));
        policy.setContent(request.getContent().trim());
        policy.setAttachmentUrl(trimToNull(request.getAttachmentUrl()));
        policy.setAttachmentName(trimToNull(request.getAttachmentName()));
        policy.setFileType(trimToNull(request.getFileType()));
        policy.setVisibility(request.getVisibility());
        policy.setRequiredPermission(requiredPermission);
        policy.setDepartment(department);
        policy.setEffectiveFrom(request.getEffectiveFrom() != null ? request.getEffectiveFrom() : LocalDate.now());
        policy.setEffectiveTo(request.getEffectiveTo());
        policy.setIsActive(request.getActive() == null || request.getActive());
    }

    private boolean canView(Policy policy, Set<String> authorities, Long departmentId) {
        if (policy.getVisibility() == PolicyVisibility.PUBLIC) {
            return true;
        }
        if (canManage(authorities)) {
            return true;
        }
        if (policy.getRequiredPermission() == null || !authorities.contains(policy.getRequiredPermission().getCode())) {
            return false;
        }
        return policy.getDepartment() == null || policy.getDepartment().getId().equals(departmentId);
    }

    private boolean canManage(Set<String> authorities) {
        return authorities.contains("policy:manage");
    }

    private boolean isEffective(Policy policy, LocalDate today) {
        return (policy.getEffectiveFrom() == null || !policy.getEffectiveFrom().isAfter(today))
                && (policy.getEffectiveTo() == null || !policy.getEffectiveTo().isBefore(today));
    }

    private Policy getPolicy(Long id) {
        return policyRepository.findById(id)
                .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy chính sách"));
    }

    
    public void syncOperationalParametersFromContent(String content) {
        if (content == null || content.isBlank() || documentParserService == null) return;
        DocumentParserService.ExtractedParameters extracted = documentParserService.extractParameters(content);
        if (extracted != null) {
            if (extracted.suggestedGracePeriodMinutes() != null && extracted.suggestedGracePeriodMinutes() >= 0) {
                systemMetadataService.updateConfigValue(
                        "attendance_grace_period_late_minutes", String.valueOf(extracted.suggestedGracePeriodMinutes()), null, null);
            }
            if (extracted.suggestedStandardWorkHours() != null && extracted.suggestedStandardWorkHours() > 0) {
                systemMetadataService.updateConfigValue(
                        "attendance_standard_work_hours_per_day", String.valueOf(extracted.suggestedStandardWorkHours()), null, null);
            }
        }
    }

    private void syncOperationalParameters(PolicyDTO.Request request) {
        syncSafeOperationalParameters(null, request);
    }

    private PolicyDTO.Response toResponse(Policy policy, boolean includeAccessMetadata) {
        PolicyDTO.Response response = new PolicyDTO.Response();
        response.setId(policy.getId());
        response.setTitle(policy.getTitle());
        response.setCategory(policy.getCategory());
        response.setDocumentType(policy.getDocumentType() != null ? policy.getDocumentType() : PolicyDocumentType.POLICY);
        response.setSummary(policy.getSummary());
        response.setContent(policy.getContent());
        response.setAttachmentUrl(policy.getAttachmentUrl());
        response.setAttachmentName(policy.getAttachmentName());
        response.setFileType(policy.getFileType());
        response.setVisibility(policy.getVisibility());
        if (includeAccessMetadata) {
            response.setRequiredPermission(policy.getRequiredPermission() == null ? null : policy.getRequiredPermission().getCode());
            response.setDepartmentId(policy.getDepartment() == null ? null : policy.getDepartment().getId());
            response.setDepartmentName(policy.getDepartment() == null ? null : policy.getDepartment().getDepartmentName());
        }
        response.setEffectiveFrom(policy.getEffectiveFrom());
        response.setEffectiveTo(policy.getEffectiveTo());
        response.setActive(policy.getIsActive());
        if (publicHolidayService != null && policy.getId() != null) {
            response.setHolidays(publicHolidayService.findBySourcePolicyId(policy.getId()).stream().map(h -> {
                PolicyDTO.HolidayItem item = new PolicyDTO.HolidayItem();
                item.setHolidayName(h.getTitle());
                item.setStartDate(h.getStartDate());
                item.setEndDate(h.getEndDate());
                item.setPayMultiplier(h.getPayMultiplier());
                return item;
            }).toList());
        } else {
            response.setHolidays(List.of());
        }
        if (workingDayOverrideService != null && policy.getId() != null) {
            response.setWorkingDayOverrides(workingDayOverrideService.findBySourcePolicyId(policy.getId()).stream().map(o -> {
                PolicyDTO.WorkingDayOverrideItem item = new PolicyDTO.WorkingDayOverrideItem();
                item.setWorkDate(o.workDate());
                item.setEndDate(o.endDate());
                item.setIsWorkingDay(o.isWorkingDay());
                item.setReason(o.reason());
                item.setBranchId(o.branchId());
                item.setDepartmentId(o.departmentId());
                item.setShiftId(o.shiftId());
                item.setOverrideStartTime(o.overrideStartTime());
                item.setOverrideEndTime(o.overrideEndTime());
                item.setCountsInNominalWorkdays(o.countsInNominalWorkdays());
                item.setExcusePayRate(o.excusePayRate());
                item.setExemptAnnualLeave(o.exemptAnnualLeave());
                item.setOtDayType(o.otDayType());
                item.setWaiveLate(o.waiveLate());
                item.setWaiveEarlyLeave(o.waiveEarlyLeave());
                item.setAllowRemoteWithoutGps(o.allowRemoteWithoutGps());
                return item;
            }).toList());
        } else {
            response.setWorkingDayOverrides(List.of());
        }
        if (compensationAdministrationService != null && policy.getId() != null) {
            response.setRoleCompensationPolicies(
                    compensationAdministrationService.roleCompensationPoliciesBySourcePolicy(policy.getId()).stream()
                            .map(r -> {
                                PolicyDTO.RoleCompensationPolicyItem item = new PolicyDTO.RoleCompensationPolicyItem();
                                item.setRoleId(r.roleId());
                                item.setRoleCode(r.roleCode());
                                item.setRoleName(r.roleName());
                                item.setRoleLevel(r.roleLevel());
                                item.setDomain(r.domain());
                                item.setMinBaseSalary(r.minBaseSalary());
                                item.setReferenceBaseSalary(r.referenceBaseSalary());
                                item.setMaxBaseSalary(r.maxBaseSalary());
                                item.setMonthlyAllowance(r.monthlyAllowance());
                                item.setEffectiveFrom(r.effectiveFrom());
                                item.setDecisionReference(r.decisionReference());
                                item.setNotes(r.notes());
                                return item;
                            }).toList());
        } else {
            response.setRoleCompensationPolicies(List.of());
        }
        if (overtimePolicyService != null && policy.getId() != null) {
            List<PolicyDTO.OvertimeRatePolicyItem> otItems = overtimePolicyService.findBySourcePolicyId(policy.getId())
                    .stream()
                    .map(r -> {
                        PolicyDTO.OvertimeRatePolicyItem item = new PolicyDTO.OvertimeRatePolicyItem();
                        item.setDayType(r.dayType());
                        item.setTimeBand(r.timeBand());
                        item.setMultiplier(r.multiplier());
                        if ("WORKDAY".equals(r.dayType()) && "DAY".equals(r.timeBand()) && r.multiplier() != null) {
                            response.setOtRateNormal(r.multiplier().doubleValue());
                        }
                        return item;
                    }).toList();
            response.setOvertimeRatePolicies(otItems);
        } else {
            response.setOvertimeRatePolicies(List.of());
        }
        return response;
    }

    private String auditValue(Policy policy) {
        return "title=" + policy.getTitle() + ";visibility=" + policy.getVisibility()
                + ";permission=" + (policy.getRequiredPermission() == null ? "" : policy.getRequiredPermission().getCode())
                + ";departmentId=" + (policy.getDepartment() == null ? "" : policy.getDepartment().getId());
    }

    private String trimToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}


package com.attendance.module.system.service;

import com.attendance.enums.ErrorCode;
import com.attendance.exception.AppException;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.service.AuthenticatedUserService;
import com.attendance.module.system.dto.PolicyDTO;
import com.attendance.module.system.dto.SystemMetadataDTO;
import com.attendance.module.system.model.Policy;
import com.attendance.module.system.model.PolicyDocumentType;
import com.attendance.module.system.model.PolicyVisibility;
import com.attendance.module.system.model.SystemMetadata;
import com.attendance.module.system.repository.PolicyRepository;
import com.attendance.module.system.repository.SystemMetadataRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class SystemMetadataService {

    public static final String BANK_PKI_GROUP = "BANK_PKI";
    private static final String BANK_KEY_PREFIX = "bank.";
    private static final ObjectMapper AUDIT_JSON = new ObjectMapper();

    private final SystemMetadataRepository metadataRepository;

    @Lazy
    @Autowired(required = false)
    private AuditLogService auditLogService;

    @Lazy
    @Autowired(required = false)
    private AuthenticatedUserService authenticatedUserService;

    @Lazy
    @Autowired(required = false)
    private PolicyRepository policyRepository;

    @Lazy
    @Autowired(required = false)
    private PolicyService policyService;

    private boolean isRestricted(SystemMetadata item) {
        return item != null && (isRestrictedGroup(item.getConfigGroup()) || isRestrictedKey(item.getConfigKey()));
    }

    private boolean isRestrictedGroup(String group) {
        return group != null && BANK_PKI_GROUP.equalsIgnoreCase(group.trim());
    }

    private boolean isRestrictedKey(String key) {
        return key != null && key.trim().toLowerCase().startsWith(BANK_KEY_PREFIX);
    }

    public List<SystemMetadataDTO.Response> getAllMetadata() {
        return metadataRepository.findAll().stream()
                .filter(item -> !isRestricted(item))
                .map(this::fromEntity)
                .collect(Collectors.toList());
    }

    public List<SystemMetadataDTO.Response> getMetadataByGroup(String group) {
        if (isRestrictedGroup(group)) {
            return List.of();
        }
        return metadataRepository.findByConfigGroupOrderByConfigKeyAsc(group).stream()
                .filter(item -> !isRestricted(item))
                .map(this::fromEntity)
                .collect(Collectors.toList());
    }

    public Map<String, List<SystemMetadataDTO.Response>> getAllGrouped() {
        return metadataRepository.findAll().stream()
                .filter(item -> !isRestricted(item))
                .map(this::fromEntity)
                .collect(Collectors.groupingBy(SystemMetadataDTO.Response::getConfigGroup));
    }

    public SystemMetadataDTO.Response getMetadataByKey(String key) {
        if (isRestrictedKey(key)) {
            throw new AppException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy tham số cấu hình: " + key);
        }
        SystemMetadata item = metadataRepository.findByConfigKey(key)
                .filter(found -> !isRestricted(found))
                .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy tham số cấu hình: " + key));
        return fromEntity(item);
    }

    public String getConfigValue(String key, String defaultValue) {
        if (isRestrictedKey(key)) {
            return defaultValue;
        }
        return metadataRepository.findByConfigKey(key)
                .filter(item -> !isRestricted(item))
                .map(SystemMetadata::getConfigValue)
                .orElse(defaultValue);
    }

    public int getIntConfig(String key, int defaultValue) {
        try {
            String val = getConfigValue(key, null);
            return val != null ? Integer.parseInt(val.trim()) : defaultValue;
        } catch (Exception e) {
            log.warn("Loi doc tham so int [{}], dung default {}: {}", key, defaultValue, e.getMessage());
            return defaultValue;
        }
    }

    public long getLongConfig(String key, long defaultValue) {
        try {
            String val = getConfigValue(key, null);
            return val != null ? Long.parseLong(val.trim()) : defaultValue;
        } catch (Exception e) {
            log.warn("Loi doc tham so long [{}], dung default {}: {}", key, defaultValue, e.getMessage());
            return defaultValue;
        }
    }

    public double getDoubleConfig(String key, double defaultValue) {
        try {
            String val = getConfigValue(key, null);
            return val != null ? Double.parseDouble(val.trim()) : defaultValue;
        } catch (Exception e) {
            log.warn("Loi doc tham so double [{}], dung default {}: {}", key, defaultValue, e.getMessage());
            return defaultValue;
        }
    }

    @Transactional
    public SystemMetadataDTO.Response updateMetadata(SystemMetadataDTO.UpdateRequest request) {
        if (isRestrictedKey(request.getConfigKey())) {
            throw new AppException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy tham số: " + request.getConfigKey());
        }
        SystemMetadata item = metadataRepository.findByConfigKey(request.getConfigKey())
                .filter(found -> !isRestricted(found))
                .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy tham số: " + request.getConfigKey()));

        String oldValue = item.getConfigValue();
        String newValue = request.getConfigValue().trim();
        validateValueFormat(newValue, item.getDataType(), item.getConfigKey());

        Policy sourcePolicy = null;
        if (request.getSourcePolicyId() != null) {
            if (policyRepository == null) {
                throw new AppException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy quy chế liên kết");
            }
            sourcePolicy = policyRepository.findById(request.getSourcePolicyId())
                    .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy quy chế liên kết"));
        }

        item.setConfigValue(newValue);
        SystemMetadata saved = metadataRepository.save(item);

        User actor = resolveCurrentUserSafely();
        String trimmedReason = request.getReason() != null && !request.getReason().isBlank()
                ? request.getReason().trim() : null;
        String sourcePolicyTitle = sourcePolicy != null ? sourcePolicy.getTitle() : null;

        if (auditLogService != null) {
            Map<String, Object> oldPayload = new LinkedHashMap<>();
            oldPayload.put("configKey", saved.getConfigKey());
            oldPayload.put("configName", saved.getConfigName());
            oldPayload.put("oldValue", oldValue);

            Map<String, Object> newPayload = new LinkedHashMap<>();
            newPayload.put("configKey", saved.getConfigKey());
            newPayload.put("configName", saved.getConfigName());
            newPayload.put("oldValue", oldValue);
            newPayload.put("newValue", newValue);
            newPayload.put("reason", trimmedReason);
            newPayload.put("sourcePolicyId", request.getSourcePolicyId());
            newPayload.put("sourcePolicyTitle", sourcePolicyTitle);
            newPayload.put("acknowledgedResponsibility", Boolean.TRUE.equals(request.getAcknowledgedResponsibility()));
            newPayload.put("publishAnnouncement", Boolean.TRUE.equals(request.getPublishAnnouncement()));

            auditLogService.record(
                    "UPDATE_SYSTEM_METADATA",
                    "system_metadata",
                    saved.getId(),
                    actor,
                    toAuditJson(oldPayload),
                    toAuditJson(newPayload));
        }

        if (Boolean.TRUE.equals(request.getPublishAnnouncement()) && policyService != null) {
            publishMetadataChangeAnnouncement(saved, oldValue, newValue, trimmedReason, sourcePolicyTitle);
        }

        log.info("Cap nhat tham so he thong [{}] = {} (cu: {})", saved.getConfigKey(), saved.getConfigValue(), oldValue);
        return fromEntity(saved);
    }

    private void publishMetadataChangeAnnouncement(
            SystemMetadata saved,
            String oldValue,
            String newValue,
            String reason,
            String sourcePolicyTitle) {
        String rawTitle = "Thông báo điều chỉnh tham số: " + saved.getConfigName();
        String title = rawTitle.length() <= 200 ? rawTitle : rawTitle.substring(0, 200);
        String summaryRaw = String.format("Điều chỉnh %s từ %s sang %s%s",
                saved.getConfigName(), oldValue, newValue,
                reason != null ? " — Lý do: " + reason : "");
        String summary = summaryRaw.length() <= 500 ? summaryRaw : summaryRaw.substring(0, 500);

        StringBuilder content = new StringBuilder();
        content.append("Hệ thống xin thông báo điều chỉnh tham số vận hành **")
                .append(saved.getConfigName())
                .append("** (mã `").append(saved.getConfigKey()).append("`):\n")
                .append("- Giá trị trước đây: ").append(oldValue).append("\n")
                .append("- Giá trị áp dụng mới: ").append(newValue).append("\n")
                .append("- Ngày hiệu lực: ").append(LocalDate.now()).append("\n");
        if (reason != null) {
            content.append("- Căn cứ / Lý do điều chỉnh: ").append(reason).append("\n");
        }
        if (sourcePolicyTitle != null) {
            content.append("- Quy chế / Quyết định liên kết: ").append(sourcePolicyTitle).append("\n");
        }

        PolicyDTO.Request announcementReq = new PolicyDTO.Request();
        announcementReq.setDocumentType(PolicyDocumentType.ANNOUNCEMENT);
        announcementReq.setCategory("ATTENDANCE_RULES".equalsIgnoreCase(saved.getConfigGroup())
                ? "CHẤM CÔNG" : "THONG_BAO_CHUNG");
        announcementReq.setVisibility(PolicyVisibility.PUBLIC);
        announcementReq.setActive(true);
        announcementReq.setEffectiveFrom(LocalDate.now());
        announcementReq.setTitle(title);
        announcementReq.setSummary(summary);
        announcementReq.setContent(content.toString().trim());
        policyService.create(announcementReq);
    }

    @Transactional
    public List<SystemMetadataDTO.Response> bulkUpdate(SystemMetadataDTO.BulkUpdateRequest request) {
        if (request.getConfigs() == null || request.getConfigs().isEmpty()) {
            throw new AppException(ErrorCode.INVALID_REQUEST, "Danh sách tham số cập nhật không được rỗng");
        }

        return request.getConfigs().stream()
                .map(this::updateMetadata)
                .collect(Collectors.toList());
    }

    private void validateValueFormat(String value, String dataType, String key) {
        if ("NUMBER".equalsIgnoreCase(dataType)) {
            try {
                Double.parseDouble(value.trim());
            } catch (NumberFormatException e) {
                throw new AppException(ErrorCode.INVALID_REQUEST, "Giá trị của tham số " + key + " phải là định dạng số");
            }
        } else if ("BOOLEAN".equalsIgnoreCase(dataType)) {
            if (!"true".equalsIgnoreCase(value.trim()) && !"false".equalsIgnoreCase(value.trim())) {
                throw new AppException(ErrorCode.INVALID_REQUEST, "Giá trị của tham số " + key + " phải là true hoặc false");
            }
        }
    }

    @Transactional
    public void updateConfigValue(String configKey, String configValue) {
        updateConfigValue(configKey, configValue, null, null);
    }

    @Transactional
    public void updateConfigValue(String configKey, String configValue, Long sourcePolicyId, String sourcePolicyTitle) {
        if (configKey == null || configValue == null || isRestrictedKey(configKey)) {
            return;
        }
        SystemMetadata item = metadataRepository.findByConfigKey(configKey).orElse(null);
        if (item != null && !isRestricted(item)) {
            String oldValue = item.getConfigValue();
            String newValue = configValue.trim();
            validateValueFormat(newValue, item.getDataType(), item.getConfigKey());
            item.setConfigValue(newValue);
            SystemMetadata saved = metadataRepository.save(item);
            if (auditLogService != null) {
                Map<String, Object> oldPayload = new LinkedHashMap<>();
                oldPayload.put("configKey", saved.getConfigKey());
                oldPayload.put("configName", saved.getConfigName());
                oldPayload.put("oldValue", oldValue);

                Map<String, Object> newPayload = new LinkedHashMap<>();
                newPayload.put("configKey", saved.getConfigKey());
                newPayload.put("configName", saved.getConfigName());
                newPayload.put("oldValue", oldValue);
                newPayload.put("newValue", newValue);
                newPayload.put("sourcePolicyId", sourcePolicyId);
                newPayload.put("sourcePolicyTitle", sourcePolicyTitle);

                auditLogService.record(
                        "SYNC_METADATA_FROM_POLICY",
                        "system_metadata",
                        saved.getId(),
                        resolveCurrentUserSafely(),
                        toAuditJson(oldPayload),
                        toAuditJson(newPayload));
            }
            log.info("Tự động đồng bộ tham số hệ thống [{}] = {} (từ policyId={})", configKey, newValue, sourcePolicyId);
        }
    }

    private User resolveCurrentUserSafely() {
        if (authenticatedUserService == null) {
            return null;
        }
        try {
            return authenticatedUserService.getCurrentUser();
        } catch (Exception ignored) {
            return null;
        }
    }

    private String toAuditJson(Map<String, Object> payload) {
        try {
            return AUDIT_JSON.writeValueAsString(payload);
        } catch (Exception e) {
            return String.valueOf(payload);
        }
    }

    public SystemMetadataDTO.Response fromEntity(SystemMetadata entity) {
        return SystemMetadataDTO.Response.builder()
                .id(entity.getId())
                .configGroup(entity.getConfigGroup())
                .configKey(entity.getConfigKey())
                .configName(entity.getConfigName())
                .configValue(entity.getConfigValue())
                .dataType(entity.getDataType())
                .description(entity.getDescription())
                .isSystem(entity.getIsSystem())
                .updatedAt(entity.getUpdatedAt())
                .build();
    }
}

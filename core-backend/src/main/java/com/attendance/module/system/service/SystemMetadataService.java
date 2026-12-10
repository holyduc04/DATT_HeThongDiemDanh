package com.attendance.module.system.service;

import com.attendance.enums.ErrorCode;
import com.attendance.exception.AppException;
import com.attendance.module.system.dto.SystemMetadataDTO;
import com.attendance.module.system.model.SystemMetadata;
import com.attendance.module.system.repository.SystemMetadataRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class SystemMetadataService {

    public static final String BANK_PKI_GROUP = "BANK_PKI";
    private static final String BANK_KEY_PREFIX = "bank.";

    private final SystemMetadataRepository metadataRepository;

    @org.springframework.context.annotation.Lazy
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.attendance.module.leave.service.OvertimePolicyService overtimePolicyService;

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

        validateValueFormat(request.getConfigValue(), item.getDataType(), item.getConfigKey());

        item.setConfigValue(request.getConfigValue().trim());
        SystemMetadata saved = metadataRepository.save(item);
        syncOvertimePolicyFromMetadata(saved);
        log.info("Cap nhat tham so he thong [{}] = {}", saved.getConfigKey(), saved.getConfigValue());
        return fromEntity(saved);
    }

    private void syncOvertimePolicyFromMetadata(SystemMetadata saved) {
        if (overtimePolicyService == null || saved == null || saved.getConfigKey() == null) {
            return;
        }
        String dayType;
        String timeBand;
        switch (saved.getConfigKey()) {
            case "payroll_ot_rate_normal" -> { dayType = "WORKDAY"; timeBand = "DAY"; }
            case "payroll_ot_rate_normal_night" -> { dayType = "WORKDAY"; timeBand = "NIGHT"; }
            case "payroll_ot_rate_weekend" -> { dayType = "REST_DAY"; timeBand = "DAY"; }
            case "payroll_ot_rate_weekend_night" -> { dayType = "REST_DAY"; timeBand = "NIGHT"; }
            case "payroll_ot_rate_holiday" -> { dayType = "HOLIDAY"; timeBand = "DAY"; }
            case "payroll_ot_rate_holiday_night" -> { dayType = "HOLIDAY"; timeBand = "NIGHT"; }
            default -> { return; }
        }
        java.math.BigDecimal multiplier = new java.math.BigDecimal(saved.getConfigValue().trim())
                .setScale(2, java.math.RoundingMode.HALF_UP);
        overtimePolicyService.syncSingleFromMetadata(
                dayType, timeBand, multiplier,
                "Đồng bộ từ Cấu hình hệ thống (" + saved.getConfigKey() + ")", null);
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
        if (configKey == null || configValue == null || isRestrictedKey(configKey)) {
            return;
        }
        SystemMetadata item = metadataRepository.findByConfigKey(configKey).orElse(null);
        if (item != null && !isRestricted(item)) {
            validateValueFormat(configValue, item.getDataType(), item.getConfigKey());
            item.setConfigValue(configValue.trim());
            metadataRepository.save(item);
            log.info("Tự động đồng bộ tham số hệ thống [{}] = {}", configKey, configValue);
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

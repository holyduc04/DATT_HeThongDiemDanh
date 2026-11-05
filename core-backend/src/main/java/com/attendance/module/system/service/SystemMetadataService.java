package com.attendance.module.system.service;

import com.attendance.module.system.dto.SystemMetadataDTO;
import com.attendance.exception.AppException;
import com.attendance.enums.ErrorCode;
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

    private final SystemMetadataRepository metadataRepository;

    public List<SystemMetadataDTO.Response> getAllMetadata() {
        return metadataRepository.findAll().stream()
                .map(this::fromEntity)
                .collect(Collectors.toList());
    }

    public List<SystemMetadataDTO.Response> getMetadataByGroup(String group) {
        return metadataRepository.findByConfigGroupOrderByConfigKeyAsc(group).stream()
                .map(this::fromEntity)
                .collect(Collectors.toList());
    }

    public Map<String, List<SystemMetadataDTO.Response>> getAllGrouped() {
        return metadataRepository.findAll().stream()
                .map(this::fromEntity)
                .collect(Collectors.groupingBy(SystemMetadataDTO.Response::getConfigGroup));
    }

    public SystemMetadataDTO.Response getMetadataByKey(String key) {
        SystemMetadata item = metadataRepository.findByConfigKey(key)
                .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy tham số cấu hình: " + key));
        return fromEntity(item);
    }

    public String getConfigValue(String key, String defaultValue) {
        return metadataRepository.findByConfigKey(key)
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
        SystemMetadata item = metadataRepository.findByConfigKey(request.getConfigKey())
                .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy tham số: " + request.getConfigKey()));

        // Validate data type if needed
        validateValueFormat(request.getConfigValue(), item.getDataType(), item.getConfigKey());

        item.setConfigValue(request.getConfigValue().trim());
        SystemMetadata saved = metadataRepository.save(item);
        log.info("Cap nhat tham so he thong [{}] = {}", saved.getConfigKey(), saved.getConfigValue());
        return fromEntity(saved);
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
        if (configKey == null || configValue == null) {
            return;
        }
        SystemMetadata item = metadataRepository.findByConfigKey(configKey).orElse(null);
        if (item != null) {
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
                .createdAt(entity.getCreatedAt())
                .updatedAt(entity.getUpdatedAt())
                .build();
    }
}

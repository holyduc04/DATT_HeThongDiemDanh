package com.attendance.module.system.service;

import com.attendance.enums.ErrorCode;
import com.attendance.exception.AppException;
import com.attendance.module.auth.model.User;
import com.attendance.module.auth.service.AuthenticatedUserService;
import com.attendance.module.system.model.SystemConfig;
import com.attendance.module.system.repository.SystemConfigRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class SystemConfigService {

    private final SystemConfigRepository configRepository;

    @Lazy
    @Autowired(required = false)
    private AuditLogService auditLogService;

    @Lazy
    @Autowired(required = false)
    private AuthenticatedUserService authenticatedUserService;

    public List<SystemConfig> getAllConfigs() {
        return configRepository.findAllByOrderByConfigGroupAscConfigKeyAsc();
    }

    public List<SystemConfig> getConfigsByGroup(String group) {
        return configRepository.findByConfigGroupOrderByConfigKeyAsc(group);
    }

    public String getString(String key, String defaultValue) {
        return configRepository.findByConfigKey(key)
                .map(SystemConfig::getConfigValue)
                .filter(v -> v != null && !v.isBlank())
                .map(String::trim)
                .orElse(defaultValue);
    }

    public boolean getBoolean(String key, boolean defaultValue) {
        String raw = getString(key, null);
        if (raw == null) {
            return defaultValue;
        }
        if ("true".equalsIgnoreCase(raw) || "1".equals(raw)) {
            return true;
        }
        if ("false".equalsIgnoreCase(raw) || "0".equals(raw)) {
            return false;
        }
        return defaultValue;
    }

    public double getDouble(String key, double defaultValue) {
        String raw = getString(key, null);
        if (raw == null) {
            return defaultValue;
        }
        try {
            return Double.parseDouble(raw);
        } catch (NumberFormatException ex) {
            log.warn("Giá trị cấu hình {}='{}' không phải số thực hợp lệ, dùng mặc định {}", key, raw, defaultValue);
            return defaultValue;
        }
    }

    public int getInt(String key, int defaultValue) {
        String raw = getString(key, null);
        if (raw == null) {
            return defaultValue;
        }
        try {
            return Integer.parseInt(raw);
        } catch (NumberFormatException ex) {
            log.warn("Giá trị cấu hình {}='{}' không phải số nguyên hợp lệ, dùng mặc định {}", key, raw, defaultValue);
            return defaultValue;
        }
    }

    @Transactional
    public SystemConfig updateConfig(String key, String newValue, String reason) {
        if (newValue == null || newValue.isBlank()) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Giá trị cấu hình không được để trống.");
        }
        SystemConfig cfg = configRepository.findByConfigKey(key)
                .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND, "Không tìm thấy cấu hình: " + key));
        String trimmed = newValue.trim();
        validateByDataType(cfg.getDataType(), trimmed);

        String oldValue = cfg.getConfigValue();
        cfg.setConfigValue(trimmed);
        User actor = null;
        if (authenticatedUserService != null) {
            try {
                actor = authenticatedUserService.getCurrentUser();
            } catch (Exception ignored) {
                // Bỏ qua nếu gọi ngoài ngữ cảnh HTTP có phiên đăng nhập
            }
        }
        if (actor != null) {
            cfg.setUpdatedBy(actor.getId());
        }
        SystemConfig saved = configRepository.save(cfg);

        if (auditLogService != null) {
            String detail = "key=" + key + ", newValue=" + trimmed + (reason != null && !reason.isBlank() ? ", reason=" + reason.trim() : "");
            auditLogService.record("UPDATE_SYSTEM_CONFIG", "SystemConfig", saved.getId(), actor, "key=" + key + ", oldValue=" + oldValue, detail);
        }
        return saved;
    }

    private void validateByDataType(String dataType, String value) {
        if ("BOOLEAN".equalsIgnoreCase(dataType)) {
            if (!"true".equalsIgnoreCase(value) && !"false".equalsIgnoreCase(value)) {
                throw new AppException(ErrorCode.VALIDATION_FAILED, "Giá trị kiểu BOOLEAN chỉ chấp nhận 'true' hoặc 'false'.");
            }
        } else if ("NUMBER".equalsIgnoreCase(dataType)) {
            try {
                Double.parseDouble(value);
            } catch (NumberFormatException ex) {
                throw new AppException(ErrorCode.VALIDATION_FAILED, "Giá trị kiểu NUMBER không hợp lệ: " + value);
            }
        }
    }
}

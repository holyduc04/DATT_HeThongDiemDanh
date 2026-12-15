package com.attendance.module.system.controller;

import com.attendance.module.system.dto.ApiResponse;
import com.attendance.module.system.model.SystemConfig;
import com.attendance.module.system.service.SystemConfigService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/system-configs")
@RequiredArgsConstructor
public class SystemConfigController {

    private final SystemConfigService systemConfigService;

    @GetMapping
    @PreAuthorize("hasAuthority('system:config')")
    public ResponseEntity<ApiResponse<List<SystemConfig>>> getAll(
            @RequestParam(value = "group", required = false) String group) {
        List<SystemConfig> list = (group != null && !group.isBlank())
                ? systemConfigService.getConfigsByGroup(group.trim())
                : systemConfigService.getAllConfigs();
        return ResponseEntity.ok(ApiResponse.success("Lấy danh sách cấu hình động thành công", list));
    }

    @PutMapping("/{key}")
    @PreAuthorize("hasAuthority('system:config')")
    public ResponseEntity<ApiResponse<SystemConfig>> update(
            @PathVariable String key,
            @RequestBody Map<String, String> body) {
        String value = body != null ? body.get("configValue") : null;
        if (value == null && body != null) {
            value = body.get("value");
        }
        String reason = body != null ? body.get("reason") : null;
        SystemConfig updated = systemConfigService.updateConfig(key, value, reason);
        return ResponseEntity.ok(ApiResponse.success("Cập nhật cấu hình hệ thống thành công", updated));
    }
}

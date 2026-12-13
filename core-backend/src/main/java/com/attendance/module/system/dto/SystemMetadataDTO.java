package com.attendance.module.system.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.*;

import java.sql.Timestamp;
import java.util.List;

public class SystemMetadataDTO {

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Response {
        private Long id;
        private String configGroup;
        private String configKey;
        private String configName;
        private String configValue;
        private String dataType;
        private String description;
        private Boolean isSystem;
        private Timestamp updatedAt;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class UpdateRequest {
        @NotBlank(message = "Mã tham số không được để trống")
        private String configKey;

        @NotBlank(message = "Giá trị tham số không được để trống")
        private String configValue;

        @Size(max = 500, message = "Lý do thay đổi không được vượt quá 500 ký tự")
        private String reason;

        private Long sourcePolicyId;
        private Boolean publishAnnouncement;
        private Boolean acknowledgedResponsibility;

        public UpdateRequest(String configKey, String configValue) {
            this.configKey = configKey;
            this.configValue = configValue;
        }
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class BulkUpdateRequest {
        private List<UpdateRequest> configs;
    }
}

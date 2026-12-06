package com.attendance.module.auth.dto;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.HashSet;
import java.util.Set;

public final class ContactUpdateRequest {
    private final String phoneNumber;
    private final String personalEmail;
    private final Set<String> unknownFields = new HashSet<>();

    @JsonCreator
    public ContactUpdateRequest(@JsonProperty("phoneNumber") String phoneNumber,
                                @JsonProperty("personalEmail") String personalEmail) {
        this.phoneNumber = phoneNumber;
        this.personalEmail = personalEmail;
    }

    @JsonProperty("phoneNumber")
    @Schema(requiredMode = Schema.RequiredMode.REQUIRED, maxLength = 15,
            description = "Để trống để xóa; nếu có giá trị, gồm 9-15 chữ số, có thể bắt đầu bằng + nhưng tối đa 15 ký tự")
    public String phoneNumber() { return phoneNumber; }

    @JsonProperty("personalEmail")
    @Schema(requiredMode = Schema.RequiredMode.REQUIRED, maxLength = 150,
            description = "Để trống để xóa; nếu có giá trị, phải là email cá nhân hợp lệ")
    public String personalEmail() { return personalEmail; }

    @JsonAnySetter
    public void rejectUnknownField(String name, Object value) { unknownFields.add(name); }

    @JsonIgnore
    public boolean hasUnknownFields() { return !unknownFields.isEmpty(); }
}

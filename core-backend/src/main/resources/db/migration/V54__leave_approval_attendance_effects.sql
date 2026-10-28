ALTER TABLE leave_requests
    ADD COLUMN approval_effects_recorded BOOLEAN NOT NULL DEFAULT FALSE;

CREATE TABLE leave_approval_attendance_effects (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    leave_request_id BIGINT NOT NULL,
    attendance_id BIGINT NOT NULL,
    created_for_leave BOOLEAN NOT NULL,
    previous_status VARCHAR(50) NULL,
    previous_note VARCHAR(500) NULL,
    applied_note VARCHAR(500) NULL,
    CONSTRAINT fk_leave_effect_request FOREIGN KEY (leave_request_id) REFERENCES leave_requests(id),
    CONSTRAINT fk_leave_effect_attendance FOREIGN KEY (attendance_id) REFERENCES attendances(id),
    CONSTRAINT uk_leave_effect_attendance UNIQUE (leave_request_id, attendance_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

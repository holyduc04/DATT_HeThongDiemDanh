-- Link overtime_rate_policies to Policy documents, align HOLIDAY floor with 300% policy,
-- expose NIGHT OT keys in system_metadata, and backfill missing active rates from system_metadata/policy.

SET @add_ot_source_policy_sql = IF(
    (SELECT COUNT(*) FROM information_schema.columns
     WHERE table_schema = DATABASE()
       AND table_name = 'overtime_rate_policies'
       AND column_name = 'source_policy_id') = 0,
    'ALTER TABLE overtime_rate_policies ADD COLUMN source_policy_id BIGINT NULL AFTER created_by',
    'SELECT 1'
);
PREPARE add_ot_source_policy_stmt FROM @add_ot_source_policy_sql;
EXECUTE add_ot_source_policy_stmt;
DEALLOCATE PREPARE add_ot_source_policy_stmt;

SET @add_ot_source_idx_sql = IF(
    (SELECT COUNT(*) FROM information_schema.statistics
     WHERE table_schema = DATABASE()
       AND table_name = 'overtime_rate_policies'
       AND index_name = 'idx_overtime_policy_source') = 0,
    'ALTER TABLE overtime_rate_policies ADD KEY idx_overtime_policy_source (source_policy_id)',
    'SELECT 1'
);
PREPARE add_ot_source_idx_stmt FROM @add_ot_source_idx_sql;
EXECUTE add_ot_source_idx_stmt;
DEALLOCATE PREPARE add_ot_source_idx_stmt;

SET @add_ot_source_fk_sql = IF(
    (SELECT COUNT(*) FROM information_schema.table_constraints
     WHERE constraint_schema = DATABASE()
       AND table_name = 'overtime_rate_policies'
       AND constraint_name = 'fk_overtime_policy_source_policy'
       AND constraint_type = 'FOREIGN KEY') = 0,
    'ALTER TABLE overtime_rate_policies ADD CONSTRAINT fk_overtime_policy_source_policy FOREIGN KEY (source_policy_id) REFERENCES policies(id) ON DELETE SET NULL',
    'SELECT 1'
);
PREPARE add_ot_source_fk_stmt FROM @add_ot_source_fk_sql;
EXECUTE add_ot_source_fk_stmt;
DEALLOCATE PREPARE add_ot_source_fk_stmt;

-- Align HOLIDAY floor with Labor Code & policy documents (300% = 3.00)
SET @drop_ot_floor_sql = IF(
    (SELECT COUNT(*) FROM information_schema.table_constraints
     WHERE constraint_schema = DATABASE()
       AND table_name = 'overtime_rate_policies'
       AND constraint_name = 'chk_overtime_policy_floor'
       AND constraint_type = 'CHECK') > 0,
    'ALTER TABLE overtime_rate_policies DROP CHECK chk_overtime_policy_floor',
    'SELECT 1'
);
PREPARE drop_ot_floor_stmt FROM @drop_ot_floor_sql;
EXECUTE drop_ot_floor_stmt;
DEALLOCATE PREPARE drop_ot_floor_stmt;

ALTER TABLE overtime_rate_policies
    ADD CONSTRAINT chk_overtime_policy_floor CHECK (
        (day_type = 'WORKDAY' AND multiplier >= 1.50) OR
        (day_type = 'REST_DAY' AND multiplier >= 2.00) OR
        (day_type = 'HOLIDAY' AND multiplier >= 3.00)
    );

-- Ensure explicit editable NIGHT OT rate keys exist in system_metadata (without overwriting custom values)
INSERT IGNORE INTO system_metadata
    (config_group, config_key, config_name, config_value, data_type, description, is_system)
VALUES
    ('PAYROLL_POLICIES', 'payroll_ot_rate_normal_night',
     'Hệ số tăng ca ban đêm ngày thường', '2.0', 'NUMBER',
     'Hệ số nhân lương khi làm thêm giờ ban đêm (22:00 - 06:00) vào ngày làm việc bình thường', TRUE),
    ('PAYROLL_POLICIES', 'payroll_ot_rate_weekend_night',
     'Hệ số tăng ca ban đêm ngày nghỉ hàng tuần', '2.7', 'NUMBER',
     'Hệ số nhân lương khi làm thêm giờ ban đêm (22:00 - 06:00) vào ngày nghỉ hàng tuần', TRUE),
    ('PAYROLL_POLICIES', 'payroll_ot_rate_holiday_night',
     'Hệ số tăng ca ban đêm ngày Lễ / Tết', '3.9', 'NUMBER',
     'Hệ số nhân lương khi làm thêm giờ ban đêm (22:00 - 06:00) vào ngày nghỉ Lễ, Tết', TRUE);

-- Seed missing active overtime_rate_policies rows from active OT policy + system_metadata
INSERT INTO overtime_rate_policies
    (day_type, time_band, multiplier, effective_from, effective_to, source_note, created_by, source_policy_id)
SELECT
    band_map.day_type,
    band_map.time_band,
    CAST(meta.config_value AS DECIMAL(5, 2)),
    COALESCE(
        (SELECT DATE_ADD(MAX(hist.effective_to), INTERVAL 1 DAY)
         FROM overtime_rate_policies hist
         WHERE hist.day_type = band_map.day_type
           AND hist.time_band = band_map.time_band
           AND hist.effective_to IS NOT NULL
           AND hist.effective_to < CURDATE()),
        COALESCE(pol.effective_from, CURDATE())
    ),
    pol.effective_to,
    CASE
        WHEN pol.id IS NOT NULL THEN LEFT(CONCAT('Đồng bộ từ Quy chế #', pol.id, ': ', pol.title), 500)
        ELSE CONCAT('Đồng bộ từ tham số hệ thống (', meta.config_key, ')')
    END,
    COALESCE(pol.updated_by, pol.created_by, (SELECT MIN(id) FROM users)),
    pol.id
FROM (
    SELECT 'WORKDAY' AS day_type, 'DAY' AS time_band, 'payroll_ot_rate_normal' AS meta_key
    UNION ALL SELECT 'WORKDAY', 'NIGHT', 'payroll_ot_rate_normal_night'
    UNION ALL SELECT 'REST_DAY', 'DAY', 'payroll_ot_rate_weekend'
    UNION ALL SELECT 'REST_DAY', 'NIGHT', 'payroll_ot_rate_weekend_night'
    UNION ALL SELECT 'HOLIDAY', 'DAY', 'payroll_ot_rate_holiday'
    UNION ALL SELECT 'HOLIDAY', 'NIGHT', 'payroll_ot_rate_holiday_night'
) band_map
JOIN system_metadata meta ON meta.config_key = band_map.meta_key
LEFT JOIN policies pol ON pol.id = (
    SELECT p.id FROM policies p
    WHERE p.is_active = 1
      AND (p.effective_from IS NULL OR p.effective_from <= CURDATE())
      AND (p.effective_to IS NULL OR p.effective_to >= CURDATE())
      AND (p.category = 'CHẤM CÔNG' OR p.content LIKE '%Làm thêm giờ%')
    ORDER BY p.id ASC
    LIMIT 1
)
WHERE EXISTS (SELECT 1 FROM users)
  AND NOT EXISTS (
      SELECT 1 FROM overtime_rate_policies cur
      WHERE cur.day_type = band_map.day_type
        AND cur.time_band = band_map.time_band
        AND cur.effective_from <= CURDATE()
        AND (cur.effective_to IS NULL OR cur.effective_to >= CURDATE())
  );

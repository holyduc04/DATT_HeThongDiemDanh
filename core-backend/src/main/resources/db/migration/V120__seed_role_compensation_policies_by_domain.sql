-- IL-130: Seed distinct internal demo compensation benchmarks per department domain
-- for the base entry role (ROLE_EMPLOYEE / ROLE_STAFF, role_level = 0).
-- Idempotent: skips any domain that already has a policy row for that role/level.
-- Uses first day of the current month so historical periods are unaffected and
-- current-month payroll never hits a mid-period allowance rule split.
SET NAMES utf8mb4;

SET @entry_role_id := (
    SELECT sr.id
    FROM system_roles sr
    WHERE UPPER(sr.role_code) IN ('ROLE_STAFF', 'ROLE_EMPLOYEE')
    ORDER BY (
        EXISTS (SELECT 1 FROM user_roles ur WHERE ur.role_id = sr.id)
        OR EXISTS (SELECT 1 FROM role_compensation_policies p WHERE p.role_id = sr.id)
    ) DESC, sr.id ASC
    LIMIT 1
);

SET @domain_eff_from := DATE_FORMAT(CURRENT_DATE, '%Y-%m-01');

INSERT INTO role_compensation_policies (
    role_id, role_level, domain,
    min_base_salary, reference_base_salary, max_base_salary,
    monthly_amount, included_in_insurance_basis,
    effective_from, effective_to,
    decision_reference, legal_reference, approved_by, source_policy_id, notes
)
SELECT
    @entry_role_id, 0, seed.domain,
    seed.min_sal, seed.ref_sal, seed.max_sal,
    seed.allowance, TRUE,
    @domain_eff_from, NULL,
    'QD-DEMO-KL-DOMAIN-2026',
    'Nghị định 158/2025/NĐ-CP Điều 7; khung lương & phụ cấp mẫu theo miền phòng ban',
    NULL, NULL,
    seed.notes
FROM (
    SELECT 'GENERAL'  AS domain,  7000000.00 AS min_sal,  9000000.00 AS ref_sal, 12000000.00 AS max_sal,  500000.00 AS allowance, 'Khung mẫu điều hành chung (có thể chỉnh sửa trên Lương & chế độ)' AS notes
    UNION ALL
    SELECT 'HR',                  8000000.00,            10000000.00,            14000000.00,             800000.00,            'Khung mẫu khối nhân sự (có thể chỉnh sửa trên Lương & chế độ)'
    UNION ALL
    SELECT 'PAYROLL',             9000000.00,            11000000.00,            15000000.00,            1000000.00,            'Khung mẫu khối tiền lương (có thể chỉnh sửa trên Lương & chế độ)'
    UNION ALL
    SELECT 'BUSINESS',            8000000.00,            11000000.00,            16000000.00,            1200000.00,            'Khung mẫu khối kinh doanh (có thể chỉnh sửa trên Lương & chế độ)'
    UNION ALL
    SELECT 'TECH',               10000000.00,            14000000.00,            22000000.00,            1500000.00,            'Khung mẫu khối kỹ thuật (có thể chỉnh sửa trên Lương & chế độ)'
) seed
WHERE @entry_role_id IS NOT NULL
  AND NOT EXISTS (
      SELECT 1 FROM role_compensation_policies existing
      WHERE existing.role_id = @entry_role_id
        AND existing.role_level = 0
        AND existing.domain = seed.domain
  );

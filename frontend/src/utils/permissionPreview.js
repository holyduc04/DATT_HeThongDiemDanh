// Bản xem trước quyền nền của tài khoản mới. API tạo nhân sự luôn cấp ROLE_STAFF;
// quyền mở rộng theo chức danh do backend xét sau khi lưu và không được suy từ level chức danh.
export const SELF_SERVICE_PERMISSIONS = [
  'attendance:checkin', 'attendance:read_own', 'correction:submit',
  'schedule:read_own', 'shift:read', 'shift:swap_propose', 'shift:swap_accept',
  'leave:read_own', 'leave:submit', 'leave:submit_own', 'leave:cancel_own',
  'payroll:read_own', 'compensation:read_own', 'insurance:read_own',
  'salary-advance:read_own', 'salary-advance:submit_own',
  'user:read_own', 'user:update_contact_own', 'user:update_bank_own',
  'face:register_first', 'face:request_reregister', 'policy:read',
];

const STAFF_DOMAIN_CORE = {
  HR: ['user:onboard', 'face:manage', 'contract:salary_read', 'contract:salary_propose',
    'timesheet:read_locked', 'salary-advance:read', 'salary-advance:create_for_employee'],
  PAYROLL: ['payroll:calculate', 'contract:salary_read', 'timesheet:read_locked',
    'salary-advance:read', 'salary-advance:create_for_employee', 'disbursement:create',
    'payroll:export_unc', 'payroll:adjustment_create'],
};

export const buildPermissionPreview = (roleCode, domainCode) => {
  const role = String(roleCode || '').toUpperCase();
  const domain = String(domainCode || '').toUpperCase();
  const isStaff = role === 'ROLE_STAFF' || role === 'ROLE_EMPLOYEE';
  return {
    selfService: isStaff ? SELF_SERVICE_PERMISSIONS : [],
    domain: isStaff ? (STAFF_DOMAIN_CORE[domain] || []) : [],
    domainCode: domain || null,
  };
};

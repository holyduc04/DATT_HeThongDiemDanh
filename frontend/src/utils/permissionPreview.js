// Bản xem trước (chỉ hiển thị) của MDO-RBAC Engine phía Backend.
// Quyền hiệu lực thật do Backend cấp qua permission_grants; file này chỉ giúp Admin hình dung trước khi tạo tài khoản.

export const SELF_SERVICE_PERMISSIONS = [
  'attendance:checkin', 'attendance:read_own', 'correction:submit',
  'schedule:read_own', 'shift:read', 'shift:swap_propose', 'shift:swap_accept',
  'leave:read_own', 'leave:submit_own', 'leave:cancel_own',
  'payroll:read_own', 'compensation:read_own', 'insurance:read_own',
  'salary-advance:read_own', 'salary-advance:submit_own',
  'user:read_own', 'user:update_contact_own', 'user:update_bank_own',
  'face:register_first', 'face:request_reregister', 'policy:read',
];

const MANAGEMENT_BY_TITLE = {
  CEO: ['attendance:read_all', 'leave:read_all', 'leave:approve', 'leave:approve_ot', 'correction:approve',
    'schedule:read', 'schedule:assign', 'payroll:read_all', 'payroll:approve', 'payroll:sign_lock',
    'salary:change_approve', 'report:executive', 'report:payroll_summary', 'org:structure_approve', 'audit:read_tenant'],
  DIRECTOR: ['attendance:read_scope', 'leave:read_scope', 'leave:approve', 'leave:approve_ot', 'correction:approve',
    'schedule:read', 'schedule:assign', 'timesheet:unlock', 'report:branch', 'salary-advance:read'],
  DEPT_HEAD: ['attendance:read_dept', 'attendance:approve_remote', 'leave:read_scope', 'leave:approve', 'leave:approve_ot',
    'correction:approve', 'schedule:read', 'schedule:assign', 'shift:swap_approve', 'timesheet:confirm_dept', 'report:department'],
};

const DOMAIN_PERMISSIONS = {
  HR: ['schedule:assign', 'user:onboard', 'face:manage', 'attendance:export'],
  PAYROLL: ['payroll:calculate', 'payroll:verify', 'disbursement:create', 'insurance:enrollment_manage', 'payroll:export'],
  TECH: ['org:device_location_manage', 'system:config'],
  BUSINESS: ['report:department', 'report:export', 'org:read'],
};

const MANAGER_TITLES = ['CEO', 'DIRECTOR', 'DEPT_HEAD'];

export const buildPermissionPreview = (jobTitle, department) => {
  const titleCode = String(jobTitle?.titleCode || '').toUpperCase();
  const domain = String(department?.domain || '').toUpperCase();
  const management = MANAGEMENT_BY_TITLE[titleCode] || [];
  let domainPerms = DOMAIN_PERMISSIONS[domain] || [];
  // Chỉ Trưởng phòng trở lên mới xem lịch ca của phòng; Chuyên viên/Nhân viên chỉ thấy lịch của mình.
  if (!MANAGER_TITLES.includes(titleCode)) {
    domainPerms = domainPerms.filter((code) => code !== 'schedule:read');
  }
  const domainOnly = domainPerms.filter((code) => !management.includes(code));
  return { selfService: SELF_SERVICE_PERMISSIONS, management, domain: domainOnly, domainCode: domain || null };
};

import type { ComponentType } from 'react';
import { EmployeeDashboard } from '../pages/employee/EmployeeDashboard';
import { EmployeeAttendanceHistory } from '../pages/employee/EmployeeAttendanceHistory';
import { EmployeeSchedule } from '../pages/employee/EmployeeSchedule';
import { EmployeeLeaves } from '../pages/employee/EmployeeLeaves';
import { EmployeeProfile } from '../pages/employee/EmployeeProfile';
import { EmployeeCompensation } from '../pages/employee/EmployeeCompensation';
import { EmployeeLateRequests } from '../pages/employee/EmployeeLateRequests';
import { AdminDashboard } from '../pages/admin/AdminDashboard';
import { ManageUsers } from '../pages/admin/ManageUsers';
import { AddUser } from '../pages/admin/AddUser';
import { ManageBranches } from '../pages/admin/ManageBranches';
import { ManageDepartments } from '../pages/admin/ManageDepartments';
import { ManageSchedules } from '../pages/admin/ManageSchedules';
import { ManageShifts } from '../pages/admin/ManageShifts';
import { AdminAttendance } from '../pages/admin/AdminAttendance';
import { Timesheets } from '../pages/admin/Timesheets';
import { ManageLeaves } from '../pages/admin/ManageLeaves';
import { PayrollWorkflow } from '../pages/admin/PayrollWorkflow';
import { SalaryAdvances } from '../pages/admin/SalaryAdvances';
import { Disbursements } from '../pages/admin/Disbursements';
import { CompensationPolicies } from '../pages/admin/CompensationPolicies';
import { AuditLogs } from '../pages/admin/AuditLogs';
import { ManageMetadata } from '../pages/admin/ManageMetadata';
import { SystemMonitoring } from '../pages/admin/SystemMonitoring';
import { ManageRoles } from '../pages/admin/ManageRoles';
import { LateRequestIntakes } from '../pages/admin/LateRequestIntakes';
import { PayrollAdjustments } from '../pages/admin/PayrollAdjustments';
import { EmployeePolicies } from '../pages/employee/EmployeePolicies';
import { ShiftCatalog } from '../pages/employee/ShiftCatalog';
import { OrganizationCatalog } from '../pages/employee/OrganizationCatalog';

export type UiPortal = 'employee' | 'manager' | 'admin';
export type UiDomain = 'personal' | 'hr_org' | 'attendance_shift' | 'payroll' | 'system';

export type UiDomainMeta = {
  id: UiDomain;
  label: string;
  description: string;
};

export const UI_DOMAINS: readonly UiDomainMeta[] = [
  { id: 'personal', label: 'Cá nhân', description: 'Điểm danh, lịch làm việc, đơn từ và thu nhập của bạn' },
  { id: 'hr_org', label: 'Nhân sự & Tổ chức', description: 'Hồ sơ nhân sự, cơ cấu tổ chức và chính sách quy chế' },
  { id: 'attendance_shift', label: 'Ca kíp & Chấm công', description: 'Phân ca, lịch làm Thứ 7, bảng công và phê duyệt đơn từ' },
  { id: 'payroll', label: 'Tiền lương & Chế độ', description: 'Bảng lương, điều chỉnh, tạm ứng, lệnh chi và chế độ' },
  { id: 'system', label: 'Hệ thống', description: 'Cấu hình danh mục, phân quyền, giám sát và kiểm toán' },
];

export type UiRoute = {
  path: string;
  slug: string;
  label: string;
  section: string;
  domain: UiDomain;
  portal: UiPortal;
  component: ComponentType;
  permissions: readonly string[];
  roles: readonly string[];
  /** Nếu user có bất kỳ permission nào trong danh sách này thì ẩn trang chỉ-đọc để tránh trùng chức năng */
  supersededByPermissions?: readonly string[];
};
type RouteSpec = Omit<UiRoute, 'path' | 'portal' | 'roles'>;

const route = (
  slug: string,
  component: ComponentType,
  label: string,
  section: string,
  domain: UiDomain,
  permissions: readonly string[],
  supersededByPermissions?: readonly string[]
): RouteSpec => ({ slug, component, label, section, domain, permissions, supersededByPermissions });

// 1. Màn hình cá nhân
const personalSpecs: readonly RouteSpec[] = [
  route('dashboard', EmployeeDashboard, 'Điểm danh', 'Chấm công', 'personal', ['attendance:checkin', 'attendance:read_own']),
  route('history', EmployeeAttendanceHistory, 'Lịch sử công', 'Chấm công', 'personal', ['attendance:read_own']),
  route('schedule', EmployeeSchedule, 'Lịch làm việc của tôi', 'Lịch làm việc', 'personal', ['schedule:read_own']),
  route('leaves', EmployeeLeaves, 'Đơn từ của tôi', 'Đơn từ', 'personal', ['leave:read_own', 'leave:submit', 'leave:submit_own', 'shift:swap_propose', 'shift:swap_accept', 'correction:submit']),
  route('late-requests', EmployeeLateRequests, 'Đơn sau kỳ lương', 'Đơn từ', 'personal', ['leave:submit', 'leave:submit_own', 'correction:submit']),
  route('profile', EmployeeProfile, 'Thông tin cá nhân', 'Hồ sơ', 'personal', ['user:read_own']),
  route('compensation', EmployeeCompensation, 'Lương và bảo hiểm của tôi', 'Hồ sơ', 'personal', ['payroll:read_own', 'compensation:read_own', 'insurance:read_own', 'salary-advance:read_own', 'salary-advance:submit_own']),
  // Danh mục chỉ-đọc: gom đúng về domain nghiệp vụ, tự ẩn nếu user đã có màn hình quản trị tương ứng
  route('organization', OrganizationCatalog, 'Danh mục tổ chức', 'Tổ chức', 'hr_org', ['org:read'], ['org:write']),
  route('policies', EmployeePolicies, 'Chính sách và quy chế', 'Chính sách', 'hr_org', ['policy:read', 'policy:manage']),
  route('shifts', ShiftCatalog, 'Khung giờ ca', 'Ca kíp', 'attendance_shift', ['shift:read'], ['shift:write']),
];
// 2. Màn hình nghiệp vụ quản trị (mở 100% theo permission hiệu lực)
const businessSpecs: readonly RouteSpec[] = [
  route('dashboard', AdminDashboard, 'Tổng quan', 'Tổng quan', 'hr_org', ['report:executive', 'report:department']),
  route('users', ManageUsers, 'Hồ sơ nhân sự', 'Nhân sự', 'hr_org', ['user:read_core', 'user:read', 'user:onboard']),
  route('users/add', AddUser, 'Thêm nhân viên', 'Nhân sự', 'hr_org', ['user:create', 'user:onboard']),
  route('schedules', ManageSchedules, 'Phân công ca làm việc', 'Ca kíp', 'attendance_shift', ['schedule:read', 'schedule:assign']),
  route('shifts', ManageShifts, 'Quản lý khung giờ ca', 'Ca kíp', 'attendance_shift', ['shift:write']),
  route('attendance', AdminAttendance, 'Bảng chấm công', 'Chấm công & Đơn từ', 'attendance_shift', ['attendance:read', 'attendance:read_all', 'attendance:read_dept', 'attendance:read_scope', 'attendance:approve_remote']),
  route('timesheets', Timesheets, 'Bảng công kỳ', 'Chấm công & Đơn từ', 'attendance_shift', ['timesheet:read_locked', 'timesheet:confirm_dept', 'timesheet:reject_dept', 'timesheet:lock_company', 'timesheet:unlock']),
  route('leaves', ManageLeaves, 'Phê duyệt đơn từ', 'Chấm công & Đơn từ', 'attendance_shift', ['leave:read', 'leave:read_all', 'leave:read_scope', 'leave:approve', 'leave:approve_ot', 'correction:approve', 'shift:swap_approve']),
  route('late-requests', LateRequestIntakes, 'Tiếp nhận đơn muộn', 'Chấm công & Đơn từ', 'attendance_shift', ['timesheet:unlock']),
  route('payroll', PayrollWorkflow, 'Quản lý bảng lương', 'Tiền lương', 'payroll', ['payroll:read_all', 'payroll:calculate', 'payroll:verify', 'payroll:hr_confirm', 'payroll:approve']),
  route('payroll-adjustments', PayrollAdjustments, 'Kỳ điều chỉnh lương', 'Tiền lương', 'payroll', ['payroll:adjustment_create', 'payroll:hr_confirm', 'payroll:approve', 'disbursement:create', 'disbursement:sign_approve', 'payroll:export_unc', 'payroll:reconcile_paid']),
  route('advances', SalaryAdvances, 'Tạm ứng lương', 'Tiền lương', 'payroll', ['salary-advance:read', 'salary-advance:approve', 'salary-advance:create_for_employee', 'disbursement:create', 'payroll:reconcile_paid', 'salary-advance:policy_manage']),
  route('disbursements', Disbursements, 'Lệnh chi lương', 'Tiền lương', 'payroll', ['disbursement:create', 'disbursement:sign_approve', 'payroll:export_unc', 'payroll:reconcile_paid', 'payroll:read_all', 'bank:config']),
  route('compensation', CompensationPolicies, 'Lương & chế độ', 'Tiền lương', 'payroll', ['contract:salary_read', 'contract:salary_propose', 'payroll:read_all', 'salary:change_approve', 'allowance:policy_approve', 'insurance:enrollment_manage', 'insurance:declaration_approve', 'leave:policy_manage']),
];

// 3. Màn hình tổ chức & quản trị hệ thống
const systemSpecs: readonly RouteSpec[] = [
  route('branches', ManageBranches, 'Chi nhánh & Geofence', 'Tổ chức', 'hr_org', ['org:write']),
  route('departments', ManageDepartments, 'Cơ cấu phòng ban', 'Tổ chức', 'hr_org', ['org:write']),
  route('metadata', ManageMetadata, 'Cấu hình & Danh mục', 'Hệ thống', 'system', ['system:config', 'holiday:manage', 'leave:policy_manage']),
  route('system-monitoring', SystemMonitoring, 'Giám sát hệ thống', 'Hệ thống', 'system', ['system:config']),
  route('audit-logs', AuditLogs, 'Nhật ký kiểm toán', 'Hệ thống', 'system', ['audit:read_tenant', 'audit:read_platform', 'audit:read']),
  route('roles', ManageRoles, 'Quản lý vai trò', 'Hệ thống', 'system', ['role:manage']),
];

const portalRoutes = (portal: UiPortal, specs: readonly RouteSpec[]): UiRoute[] =>
  specs.map((spec) => ({ ...spec, path: `/${portal}/${spec.slug}`, portal, roles: [] }));

/** 100% Permission-Driven UI, gom chuẩn 5 Domain nghiệp vụ không trùng lặp. */
export const UI_ROUTES: readonly UiRoute[] = [
  ...portalRoutes('manager', businessSpecs),
  ...portalRoutes('admin', systemSpecs),
  ...portalRoutes('employee', personalSpecs),
];

const ALL_PATHS = UI_ROUTES.map((entry) => entry.path);

export type RoleUiDefinition = { landing: string; routes: readonly string[]; pending: readonly string[] };
export const ROLE_UI_MAP: Readonly<Record<string, RoleUiDefinition>> = {
  ROLE_ADMIN: { landing: '/admin/system-monitoring', routes: ALL_PATHS, pending: [] },
  ROLE_DIRECTOR: { landing: '/manager/dashboard', routes: ALL_PATHS, pending: [] },
  ROLE_MANAGER: { landing: '/manager/dashboard', routes: ALL_PATHS, pending: [] },
  ROLE_STAFF: { landing: '/employee/dashboard', routes: ALL_PATHS, pending: [] },
  ROLE_EMPLOYEE: { landing: '/employee/dashboard', routes: ALL_PATHS, pending: [] },
  ROLE_INTERN: { landing: '/employee/dashboard', routes: ALL_PATHS, pending: [] },
};

export const getUiRoute = (path: string): UiRoute | undefined => UI_ROUTES.find((entry) => entry.path === path);

export const canOpenUiRoute = (path: string, permissions: readonly string[] = []): boolean => {
  const target = getUiRoute(path);
  return Boolean(target && target.permissions.some((code) => permissions.includes(code)));
};
export const getVisibleUiRoutes = (permissions: readonly string[] = [], _userRoles: readonly string[] = [], portal?: UiPortal): UiRoute[] =>
  UI_ROUTES.filter((entry) => {
    if (portal && entry.portal !== portal) return false;
    if (!canOpenUiRoute(entry.path, permissions)) return false;
    if (entry.supersededByPermissions?.some((code) => permissions.includes(code))) return false;
    return true;
  });

const LANDING_ROLE_PRIORITY = ['ROLE_DIRECTOR', 'ROLE_MANAGER', 'ROLE_ADMIN', 'ROLE_STAFF', 'ROLE_EMPLOYEE', 'ROLE_INTERN'];
export const getRoleLandingPath = (userRoles: readonly string[] = [], permissions: readonly string[] = []): string => {
  const normalizedRoles = [...new Set(userRoles.filter(Boolean))];
  const orderedRoles = [
    ...LANDING_ROLE_PRIORITY.filter((candidate) => normalizedRoles.includes(candidate)),
    ...normalizedRoles.filter((candidate) => !LANDING_ROLE_PRIORITY.includes(candidate)),
  ];
  for (const userRole of orderedRoles) {
    if (userRole === 'ROLE_DIRECTOR' && canOpenUiRoute('/manager/dashboard', permissions)) return '/manager/dashboard';
    if (userRole === 'ROLE_MANAGER' && permissions.includes('payroll:verify') && canOpenUiRoute('/manager/payroll', permissions)) {
      return '/manager/payroll';
    }
    if (userRole === 'ROLE_MANAGER' && permissions.includes('user:onboard') && canOpenUiRoute('/manager/users', permissions)) {
      return '/manager/users';
    }
    if ((userRole === 'ROLE_STAFF' || userRole === 'ROLE_EMPLOYEE') && permissions.includes('user:onboard') && canOpenUiRoute('/manager/users', permissions)) {
      return '/manager/users';
    }
    if ((userRole === 'ROLE_STAFF' || userRole === 'ROLE_EMPLOYEE') && permissions.includes('payroll:calculate') && canOpenUiRoute('/manager/payroll', permissions)) {
      return '/manager/payroll';
    }
    const preferred = ROLE_UI_MAP[userRole]?.landing;
    if (preferred && canOpenUiRoute(preferred, permissions)) return preferred;
    const preferredPortal = preferred?.split('/')[1] as UiPortal | undefined;
    const samePortalFallback = preferredPortal && getVisibleUiRoutes(permissions, normalizedRoles, preferredPortal)[0]?.path;
    if (samePortalFallback) return samePortalFallback;
  }
  return getVisibleUiRoutes(permissions, normalizedRoles)[0]?.path || '/employee/dashboard';
};

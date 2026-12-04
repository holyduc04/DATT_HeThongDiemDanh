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

export type UiPortal = 'employee' | 'manager' | 'hr' | 'payroll' | 'executive' | 'admin';
export type UiRoute = { path: string; slug: string; label: string; section: string; portal: UiPortal; component: ComponentType; permissions: readonly string[]; roles: readonly string[] };
type RouteSpec = Omit<UiRoute, 'path' | 'portal' | 'roles'>;

const PERSONAL_ROLES = ['ROLE_INTERN', 'ROLE_EMPLOYEE', 'ROLE_STAFF', 'ROLE_SPECIALIST', 'ROLE_LINE_MANAGER', 'ROLE_MANAGER', 'ROLE_DIRECTOR', 'ROLE_HR_OFFICER', 'ROLE_PAYROLL_OFFICER', 'ROLE_HR_PAYROLL', 'ROLE_EXECUTIVE'];
const MANAGER_ROLES = ['ROLE_LINE_MANAGER', 'ROLE_MANAGER', 'ROLE_DIRECTOR'];
const HR_ROLES = ['ROLE_HR_OFFICER', 'ROLE_MANAGER', 'ROLE_EMPLOYEE', 'ROLE_STAFF'];
const PAYROLL_ROLES = ['ROLE_PAYROLL_OFFICER', 'ROLE_HR_PAYROLL', 'ROLE_MANAGER', 'ROLE_EMPLOYEE', 'ROLE_STAFF'];
const EXECUTIVE_ROLES = ['ROLE_EXECUTIVE', 'ROLE_DIRECTOR'];
const ADMIN_ROLES = ['ROLE_ADMIN'];
const route = (slug: string, component: ComponentType, label: string, section: string, permissions: readonly string[]): RouteSpec => ({ slug, component, label, section, permissions });

const personalSpecs: readonly RouteSpec[] = [
  route('dashboard', EmployeeDashboard, 'Điểm danh', 'CHẤM CÔNG', ['attendance:checkin', 'attendance:read_own']),
  route('history', EmployeeAttendanceHistory, 'Lịch sử công', 'CHẤM CÔNG', ['attendance:read_own']),
  route('schedule', EmployeeSchedule, 'Lịch làm việc', 'LỊCH LÀM VIỆC', ['schedule:read_own']),
  route('leaves', EmployeeLeaves, 'Đơn từ', 'ĐƠN TỪ', ['leave:read_own', 'leave:submit', 'leave:submit_own', 'shift:swap_propose', 'shift:swap_accept', 'correction:submit']),
  route('late-requests', EmployeeLateRequests, 'Đơn sau kỳ lương', 'ĐƠN TỪ', ['leave:submit', 'leave:submit_own', 'correction:submit']),
  route('profile', EmployeeProfile, 'Thông tin cá nhân', 'CÁ NHÂN', ['user:read_own']),
  route('compensation', EmployeeCompensation, 'Lương và bảo hiểm của tôi', 'LƯƠNG VÀ CHẾ ĐỘ', ['payroll:read_own', 'compensation:read_own', 'insurance:read_own', 'salary-advance:read_own', 'salary-advance:submit_own']),
  route('policies', EmployeePolicies, 'Chính sách và quy chế', 'CHÍNH SÁCH', ['policy:read']),
];
const dashboard = route('dashboard', AdminDashboard, 'Tổng quan', 'TỔNG QUAN', ['report:executive', 'report:department']);
const users = route('users', ManageUsers, 'Hồ sơ nhân sự', 'NHÂN SỰ', ['user:read_core', 'user:read', 'user:onboard']);
const addUser = route('users/add', AddUser, 'Thêm nhân viên', 'NHÂN SỰ', ['user:create', 'user:onboard']);
const branches = route('branches', ManageBranches, 'Chi nhánh & Geofence', 'TỔ CHỨC', ['org:read', 'org:write']);
const departments = route('departments', ManageDepartments, 'Cơ cấu phòng ban', 'TỔ CHỨC', ['org:read', 'org:write']);
const schedules = route('schedules', ManageSchedules, 'Phân công ca làm việc', 'CA KÍP', ['schedule:read', 'schedule:assign']);
const shifts = route('shifts', ManageShifts, 'Khung giờ ca', 'CA KÍP', ['shift:write']);
const attendance = route('attendance', AdminAttendance, 'Bảng chấm công', 'CHẤM CÔNG & ĐƠN TỪ', ['attendance:read', 'attendance:read_all', 'attendance:read_dept', 'attendance:read_scope', 'attendance:approve_remote']);
const timesheets = route('timesheets', Timesheets, 'Bảng công kỳ', 'CHẤM CÔNG & ĐƠN TỪ', ['timesheet:read_locked', 'timesheet:confirm_dept', 'timesheet:reject_dept', 'timesheet:lock_company', 'timesheet:unlock']);
const leaves = route('leaves', ManageLeaves, 'Phê duyệt đơn từ', 'CHẤM CÔNG & ĐƠN TỪ', ['leave:read_all', 'leave:read_scope', 'leave:approve', 'leave:approve_ot', 'correction:approve', 'shift:swap_approve']);
const lateRequests = route('late-requests', LateRequestIntakes, 'Tiếp nhận đơn muộn', 'CHẤM CÔNG & ĐƠN TỪ', ['timesheet:unlock']);
const payroll = route('payroll', PayrollWorkflow, 'Quản lý bảng lương', 'TIỀN LƯƠNG', ['payroll:read_all', 'payroll:calculate', 'payroll:verify', 'payroll:hr_confirm', 'payroll:approve']);
const payrollAdjustments = route('payroll-adjustments', PayrollAdjustments, 'Kỳ điều chỉnh lương', 'TIỀN LƯƠNG', ['payroll:adjustment_create', 'payroll:hr_confirm', 'payroll:approve', 'disbursement:create', 'disbursement:sign_approve', 'payroll:export_unc', 'payroll:reconcile_paid']);
const advances = route('advances', SalaryAdvances, 'Tạm ứng lương', 'TIỀN LƯƠNG', ['salary-advance:read', 'salary-advance:approve', 'salary-advance:create_for_employee', 'disbursement:create', 'payroll:reconcile_paid', 'salary-advance:policy_manage']);
const disbursements = route('disbursements', Disbursements, 'Lệnh chi lương', 'TIỀN LƯƠNG', ['disbursement:create', 'disbursement:sign_approve', 'payroll:export_unc', 'payroll:reconcile_paid', 'payroll:read_all', 'bank:config']);
const compensation = route('compensation', CompensationPolicies, 'Lương & chế độ', 'TIỀN LƯƠNG', ['contract:salary_read', 'contract:salary_propose', 'payroll:read_all', 'salary:change_approve', 'allowance:policy_approve', 'insurance:enrollment_manage', 'insurance:declaration_approve']);
const auditLogs = route('audit-logs', AuditLogs, 'Nhật ký kiểm toán', 'HỆ THỐNG', ['audit:read_tenant', 'audit:read_platform', 'audit:read']);
const metadata = route('metadata', ManageMetadata, 'Cấu hình & Danh mục', 'HỆ THỐNG', ['system:config', 'holiday:manage', 'leave:policy_manage']);
const policies = route('policies', EmployeePolicies, 'Chính sách và quy chế', 'HỆ THỐNG', ['policy:read']);
const monitoring = route('system-monitoring', SystemMonitoring, 'Giám sát hệ thống', 'HỆ THỐNG', ['system:config']);
const roleManagement = route('roles', ManageRoles, 'Quản lý vai trò', 'HỆ THỐNG', ['role:manage']);
const portalRoutes = (portal: UiPortal, allowedRoles: readonly string[], specs: readonly RouteSpec[]): UiRoute[] => specs.map((spec) => ({ ...spec, path: `/${portal}/${spec.slug}`, portal, roles: allowedRoles }));

/** Role là baseline portal; permission grant hiệu lực mới mở route/action trong baseline đó. */
export const UI_ROUTES: readonly UiRoute[] = [
  ...portalRoutes('employee', PERSONAL_ROLES, personalSpecs),
  ...portalRoutes('manager', MANAGER_ROLES, [dashboard, users, schedules, attendance, timesheets, leaves, auditLogs]),
  ...portalRoutes('hr', HR_ROLES, [dashboard, users, addUser, branches, departments, schedules, shifts, attendance, timesheets, leaves, lateRequests, payroll, payrollAdjustments, advances, compensation]),
  ...portalRoutes('payroll', PAYROLL_ROLES, [payroll, payrollAdjustments, advances, disbursements, compensation, users, attendance, timesheets, leaves]),
  ...portalRoutes('executive', EXECUTIVE_ROLES, [dashboard, users, attendance, timesheets, leaves, payroll, payrollAdjustments, advances, disbursements, compensation, auditLogs, metadata]),
  // Admin IT quản lý hạ tầng tổ chức (chi nhánh, phòng ban), cấu hình/master data, tài khoản kỹ thuật và giám sát.
  ...portalRoutes('admin', ADMIN_ROLES, [branches, departments, users, addUser, metadata, policies, monitoring, auditLogs, roleManagement]),
];

const paths = (portal: UiPortal) => UI_ROUTES.filter((entry) => entry.portal === portal).map((entry) => entry.path);
const PERSONAL = paths('employee');
export type RoleUiDefinition = { landing: string; routes: readonly string[]; pending: readonly string[] };
export const ROLE_UI_MAP: Readonly<Record<string, RoleUiDefinition>> = {
  ROLE_INTERN: { landing: '/employee/dashboard', routes: PERSONAL, pending: [] },
  ROLE_EMPLOYEE: { landing: '/employee/dashboard', routes: [...PERSONAL, ...paths('hr'), ...paths('payroll')], pending: ['user:update_contact_own', 'face:register_first', 'face:request_reregister', 'shift:read'] },
  ROLE_STAFF: { landing: '/employee/dashboard', routes: [...PERSONAL, ...paths('hr'), ...paths('payroll')], pending: ['user:update_contact_own', 'face:register_first', 'face:request_reregister', 'shift:read'] },
  ROLE_SPECIALIST: { landing: '/employee/dashboard', routes: PERSONAL, pending: ['user:update_contact_own', 'face:register_first', 'face:request_reregister', 'shift:read'] },
  ROLE_DIRECTOR: { landing: '/executive/dashboard', routes: [...PERSONAL, ...paths('manager'), ...paths('executive')], pending: ['approval:delegate', 'report:branch'] },
  ROLE_LINE_MANAGER: { landing: '/manager/dashboard', routes: [...PERSONAL, ...paths('manager')], pending: ['approval:delegate', 'org:read', 'shift:read'] },
  ROLE_MANAGER: { landing: '/manager/dashboard', routes: [...PERSONAL, ...paths('manager'), ...paths('hr'), ...paths('payroll')], pending: ['approval:delegate', 'org:read', 'shift:read'] },
  ROLE_HR_OFFICER: { landing: '/hr/dashboard', routes: [...PERSONAL, ...paths('hr')], pending: ['user:import', 'face:verify_manage', 'org:structure_propose', 'shift:policy_propose'] },
  ROLE_PAYROLL_OFFICER: { landing: '/payroll/payroll', routes: [...PERSONAL, ...paths('payroll')], pending: ['payroll:confirm_paid', 'payroll:dispute_handle', 'report:payroll_summary'] },
  ROLE_HR_PAYROLL: { landing: '/payroll/payroll', routes: [...PERSONAL, ...paths('payroll')], pending: ['payroll:confirm_paid', 'payroll:dispute_handle', 'report:payroll_summary'] },
  ROLE_EXECUTIVE: { landing: '/executive/dashboard', routes: [...PERSONAL, ...paths('executive')], pending: ['org:structure_approve', 'payroll:reopen', 'role:assign_privileged_approve'] },
  ROLE_ADMIN: { landing: '/admin/system-monitoring', routes: paths('admin'), pending: ['user:lock', 'user:reset_pwd_tech', 'role:assign_standard'] },
};

export const getUiRoute = (path: string): UiRoute | undefined => UI_ROUTES.find((entry) => entry.path === path);
export const canOpenUiRoute = (path: string, permissions: readonly string[] = [], userRoles: readonly string[] = []): boolean => {
  const target = getUiRoute(path);
  return Boolean(target && target.roles.some((code) => userRoles.includes(code)) && target.permissions.some((code) => permissions.includes(code)));
};
export const getVisibleUiRoutes = (permissions: readonly string[] = [], userRoles: readonly string[] = [], portal?: UiPortal): UiRoute[] => UI_ROUTES.filter((entry) => (!portal || entry.portal === portal) && canOpenUiRoute(entry.path, permissions, userRoles));
const LANDING_ROLE_PRIORITY = ['ROLE_EXECUTIVE', 'ROLE_DIRECTOR', 'ROLE_HR_OFFICER', 'ROLE_PAYROLL_OFFICER', 'ROLE_HR_PAYROLL', 'ROLE_LINE_MANAGER', 'ROLE_MANAGER', 'ROLE_ADMIN', 'ROLE_SPECIALIST', 'ROLE_STAFF', 'ROLE_EMPLOYEE', 'ROLE_INTERN'];
export const getRoleLandingPath = (userRoles: readonly string[] = [], permissions: readonly string[] = []): string => {
  const normalizedRoles = [...new Set(userRoles.filter(Boolean))];
  const orderedRoles = [
    ...LANDING_ROLE_PRIORITY.filter((candidate) => normalizedRoles.includes(candidate)),
    ...normalizedRoles.filter((candidate) => !LANDING_ROLE_PRIORITY.includes(candidate)),
  ];
  for (const userRole of orderedRoles) {
    if (userRole === 'ROLE_DIRECTOR' && !canOpenUiRoute('/executive/dashboard', permissions, normalizedRoles)
        && canOpenUiRoute('/manager/dashboard', permissions, normalizedRoles)) return '/manager/dashboard';
    if (userRole === 'ROLE_MANAGER' && permissions.includes('payroll:verify')) {
      const payrollLanding = getVisibleUiRoutes(permissions, normalizedRoles, 'payroll')[0]?.path;
      if (payrollLanding) return payrollLanding;
    }
    if (userRole === 'ROLE_MANAGER' && permissions.includes('user:onboard')) {
      const hrLanding = getVisibleUiRoutes(permissions, normalizedRoles, 'hr')[0]?.path;
      if (hrLanding) return hrLanding;
    }
    if ((userRole === 'ROLE_STAFF' || userRole === 'ROLE_EMPLOYEE') && permissions.includes('user:onboard')) {
      const hrLanding = getVisibleUiRoutes(permissions, normalizedRoles, 'hr')[0]?.path;
      if (hrLanding) return hrLanding;
    }
    if ((userRole === 'ROLE_STAFF' || userRole === 'ROLE_EMPLOYEE') && permissions.includes('payroll:calculate')) {
      const payrollLanding = getVisibleUiRoutes(permissions, normalizedRoles, 'payroll')[0]?.path;
      if (payrollLanding) return payrollLanding;
    }
    const preferred = ROLE_UI_MAP[userRole]?.landing;
    if (preferred && canOpenUiRoute(preferred, permissions, normalizedRoles)) return preferred;
    const preferredPortal = preferred?.split('/')[1] as UiPortal | undefined;
    const samePortalFallback = preferredPortal && getVisibleUiRoutes(permissions, normalizedRoles, preferredPortal)[0]?.path;
    if (samePortalFallback) return samePortalFallback;
  }
  return getVisibleUiRoutes(permissions, normalizedRoles)[0]?.path || '/employee/dashboard';
};

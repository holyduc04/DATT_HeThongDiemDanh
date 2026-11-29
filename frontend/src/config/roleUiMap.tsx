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
export type UiRoute = {
  path: string;
  slug: string;
  label: string;
  section: string;
  portal: UiPortal;
  component: ComponentType;
  permissions: readonly string[];
  roles: readonly string[];
};
type RouteSpec = Omit<UiRoute, 'path' | 'portal' | 'roles'>;

const route = (
  slug: string,
  component: ComponentType,
  label: string,
  section: string,
  permissions: readonly string[]
): RouteSpec => ({ slug, component, label, section, permissions });

// 1. Màn hình cá nhân (mỗi màn hình chỉ khai báo duy nhất 1 lần)
const personalSpecs: readonly RouteSpec[] = [
  route('dashboard', EmployeeDashboard, 'Điểm danh', 'CHẤM CÔNG', ['attendance:checkin', 'attendance:read_own']),
  route('history', EmployeeAttendanceHistory, 'Lịch sử công', 'CHẤM CÔNG', ['attendance:read_own']),
  route('schedule', EmployeeSchedule, 'Lịch làm việc', 'LỊCH LÀM VIỆC', ['schedule:read_own']),
  route('shifts', ShiftCatalog, 'Khung giờ ca', 'LỊCH LÀM VIỆC', ['shift:read']),
  route('organization', OrganizationCatalog, 'Danh mục tổ chức', 'TỔ CHỨC', ['org:read']),
  route('leaves', EmployeeLeaves, 'Đơn từ', 'ĐƠN TỪ', ['leave:read_own', 'leave:submit', 'leave:submit_own', 'shift:swap_propose', 'shift:swap_accept', 'correction:submit']),
  route('late-requests', EmployeeLateRequests, 'Đơn sau kỳ lương', 'ĐƠN TỪ', ['leave:submit', 'leave:submit_own', 'correction:submit']),
  route('profile', EmployeeProfile, 'Thông tin cá nhân', 'CÁ NHÂN', ['user:read_own']),
  route('compensation', EmployeeCompensation, 'Lương và bảo hiểm của tôi', 'LƯƠNG VÀ CHẾ ĐỘ', ['payroll:read_own', 'compensation:read_own', 'insurance:read_own', 'salary-advance:read_own', 'salary-advance:submit_own']),
  route('policies', EmployeePolicies, 'Chính sách và quy chế', 'CHÍNH SÁCH', ['policy:read', 'policy:manage']),
];

// 2. Màn hình nghiệp vụ quản trị (mở 100% theo permission hiệu lực, không chặn theo role)
const businessSpecs: readonly RouteSpec[] = [
  route('dashboard', AdminDashboard, 'Tổng quan', 'TỔNG QUAN', ['report:executive', 'report:department']),
  route('users', ManageUsers, 'Hồ sơ nhân sự', 'NHÂN SỰ', ['user:read_core', 'user:read']),
  route('users/add', AddUser, 'Thêm nhân viên', 'NHÂN SỰ', ['user:create']),
  route('schedules', ManageSchedules, 'Phân công ca làm việc', 'CA KÍP', ['schedule:read', 'schedule:assign']),
  route('shifts', ManageShifts, 'Quản lý khung giờ ca', 'CA KÍP', ['shift:write']),
  route('attendance', AdminAttendance, 'Bảng chấm công', 'CHẤM CÔNG & ĐƠN TỪ', ['attendance:read', 'attendance:read_all', 'attendance:read_dept', 'attendance:read_scope', 'attendance:approve_remote']),
  route('timesheets', Timesheets, 'Bảng công kỳ', 'CHẤM CÔNG & ĐƠN TỪ', ['timesheet:read_locked', 'timesheet:confirm_dept', 'timesheet:reject_dept', 'timesheet:lock_company', 'timesheet:unlock']),
  route('leaves', ManageLeaves, 'Phê duyệt đơn từ', 'CHẤM CÔNG & ĐƠN TỪ', ['leave:read', 'leave:read_all', 'leave:read_scope', 'leave:approve', 'leave:approve_ot', 'leave:policy_manage', 'correction:approve', 'shift:swap_approve']),
  route('late-requests', LateRequestIntakes, 'Tiếp nhận đơn muộn', 'CHẤM CÔNG & ĐƠN TỪ', ['timesheet:unlock']),
  route('payroll', PayrollWorkflow, 'Quản lý bảng lương', 'TIỀN LƯƠNG', ['payroll:read_all', 'payroll:calculate', 'payroll:verify', 'payroll:hr_confirm', 'payroll:approve']),
  route('payroll-adjustments', PayrollAdjustments, 'Kỳ điều chỉnh lương', 'TIỀN LƯƠNG', ['payroll:adjustment_create', 'payroll:hr_confirm', 'payroll:approve', 'disbursement:create', 'disbursement:sign_approve', 'payroll:export_unc', 'payroll:reconcile_paid']),
  route('advances', SalaryAdvances, 'Tạm ứng lương', 'TIỀN LƯƠNG', ['salary-advance:read', 'salary-advance:approve', 'salary-advance:create_for_employee', 'disbursement:create', 'payroll:reconcile_paid', 'salary-advance:policy_manage']),
  route('disbursements', Disbursements, 'Lệnh chi lương', 'TIỀN LƯƠNG', ['disbursement:create', 'disbursement:sign_approve', 'payroll:export_unc', 'payroll:reconcile_paid', 'payroll:read_all']),
  route('compensation', CompensationPolicies, 'Lương & chế độ', 'TIỀN LƯƠNG', ['contract:salary_read', 'contract:salary_propose', 'payroll:read_all', 'salary:change_approve', 'allowance:policy_approve', 'insurance:enrollment_manage', 'insurance:declaration_approve']),
];

// 3. Màn hình quản trị hệ thống & cấu hình (mở 100% theo permission hiệu lực)
const systemSpecs: readonly RouteSpec[] = [
  route('branches', ManageBranches, 'Chi nhánh & Geofence', 'TỔ CHỨC', ['org:write']),
  route('departments', ManageDepartments, 'Cơ cấu phòng ban', 'TỔ CHỨC', ['org:write']),
  route('metadata', ManageMetadata, 'Cấu hình & Danh mục', 'HỆ THỐNG', ['system:config', 'holiday:manage', 'leave:policy_manage']),
  route('system-monitoring', SystemMonitoring, 'Giám sát hệ thống', 'HỆ THỐNG', ['system:config']),
  route('audit-logs', AuditLogs, 'Nhật ký kiểm toán', 'HỆ THỐNG', ['audit:read_tenant', 'audit:read_platform', 'audit:read']),
  route('roles', ManageRoles, 'Quản lý vai trò', 'HỆ THỐNG', ['role:manage']),
];

const portalRoutes = (portal: UiPortal, specs: readonly RouteSpec[]): UiRoute[] =>
  specs.map((spec) => ({ ...spec, path: `/${portal}/${spec.slug}`, portal, roles: [] }));

/** 100% Permission-Driven UI: mọi route chỉ mở khi user có ít nhất 1 permission hiệu lực tương ứng. */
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
  ROLE_EMPLOYEE: { landing: '/employee/dashboard', routes: ALL_PATHS, pending: [] },
  ROLE_INTERN: { landing: '/employee/dashboard', routes: ALL_PATHS, pending: [] },
};

export const getUiRoute = (path: string): UiRoute | undefined => UI_ROUTES.find((entry) => entry.path === path);

export const canOpenUiRoute = (path: string, permissions: readonly string[] = []): boolean => {
  const target = getUiRoute(path);
  return Boolean(target && target.permissions.some((code) => permissions.includes(code)));
};

export const getVisibleUiRoutes = (permissions: readonly string[] = [], _userRoles: readonly string[] = [], portal?: UiPortal): UiRoute[] =>
  UI_ROUTES.filter((entry) => (!portal || entry.portal === portal) && canOpenUiRoute(entry.path, permissions));

const LANDING_ROLE_PRIORITY = ['ROLE_DIRECTOR', 'ROLE_MANAGER', 'ROLE_ADMIN', 'ROLE_EMPLOYEE', 'ROLE_INTERN'];
export const getRoleLandingPath = (userRoles: readonly string[] = [], permissions: readonly string[] = []): string => {
  const normalizedRoles = [...new Set(userRoles.filter(Boolean))];
  const orderedRoles = [
    ...LANDING_ROLE_PRIORITY.filter((candidate) => normalizedRoles.includes(candidate)),
    ...normalizedRoles.filter((candidate) => !LANDING_ROLE_PRIORITY.includes(candidate)),
  ];
  for (const userRole of orderedRoles) {
    const preferred = ROLE_UI_MAP[userRole]?.landing;
    if (preferred && canOpenUiRoute(preferred, permissions)) return preferred;
    const preferredPortal = preferred?.split('/')[1] as UiPortal | undefined;
    const samePortalFallback = preferredPortal && getVisibleUiRoutes(permissions, normalizedRoles, preferredPortal)[0]?.path;
    if (samePortalFallback) return samePortalFallback;
  }
  return getVisibleUiRoutes(permissions, normalizedRoles)[0]?.path || '/employee/dashboard';
};

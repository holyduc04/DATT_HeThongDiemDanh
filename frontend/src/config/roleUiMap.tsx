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

/**
 * Bản đồ UI dùng ở runtime. Role mô tả bộ màn hình dự kiến và trang đầu;
 * permission grant của phiên đăng nhập mới quyết định màn hình được mở.
 * Khi thêm route, cập nhật entry này và ROLE_UI_MAP; App.jsx đăng ký từ entry.
 */
export type UiRoute = {
  path: string;
  label: string;
  section: string;
  portal: 'employee' | 'admin';
  component: ComponentType;
  permissions: readonly string[];
};

export const UI_ROUTES: readonly UiRoute[] = [
  { path: '/employee/dashboard', component: EmployeeDashboard, label: 'Điểm danh', section: 'CHẤM CÔNG', portal: 'employee', permissions: ['attendance:checkin', 'attendance:read_own'] },
  { path: '/employee/history', component: EmployeeAttendanceHistory, label: 'Lịch sử công', section: 'CHẤM CÔNG', portal: 'employee', permissions: ['attendance:read_own'] },
  { path: '/employee/schedule', component: EmployeeSchedule, label: 'Lịch làm việc', section: 'LỊCH LÀM VIỆC', portal: 'employee', permissions: ['schedule:read_own', 'schedule:read', 'schedule:assign'] },
  { path: '/employee/leaves', component: EmployeeLeaves, label: 'Đơn từ', section: 'ĐƠN TỪ', portal: 'employee', permissions: ['leave:read_own', 'leave:submit', 'leave:submit_own', 'shift:swap_propose', 'shift:swap_accept', 'correction:submit'] },
  { path: '/employee/late-requests', component: EmployeeLateRequests, label: 'Đơn sau kỳ lương', section: 'ĐƠN TỪ', portal: 'employee', permissions: ['leave:submit', 'leave:submit_own', 'correction:submit'] },
  { path: '/employee/profile', component: EmployeeProfile, label: 'Thông tin cá nhân', section: 'CÁ NHÂN', portal: 'employee', permissions: ['user:read_own'] },
  { path: '/employee/compensation', component: EmployeeCompensation, label: 'Lương và bảo hiểm của tôi', section: 'LƯƠNG VÀ CHẾ ĐỘ', portal: 'employee', permissions: ['payroll:read_own'] },
  { path: '/admin/dashboard', component: AdminDashboard, label: 'Tổng quan', section: 'TỔNG QUAN', portal: 'admin', permissions: ['report:executive', 'report:department'] },
  { path: '/admin/users', component: ManageUsers, label: 'Hồ sơ nhân sự', section: 'NHÂN SỰ', portal: 'admin', permissions: ['user:read_core', 'user:read'] },
  { path: '/admin/users/add', component: AddUser, label: 'Thêm nhân viên', section: 'NHÂN SỰ', portal: 'admin', permissions: ['user:create'] },
  { path: '/admin/branches', component: ManageBranches, label: 'Chi nhánh & Geofence', section: 'NHÂN SỰ', portal: 'admin', permissions: ['org:write'] },
  { path: '/admin/departments', component: ManageDepartments, label: 'Cơ cấu phòng ban', section: 'NHÂN SỰ', portal: 'admin', permissions: ['org:write'] },
  { path: '/admin/schedules', component: ManageSchedules, label: 'Phân công ca làm việc', section: 'CA KÍP', portal: 'admin', permissions: ['schedule:assign'] },
  { path: '/admin/shifts', component: ManageShifts, label: 'Khung giờ ca', section: 'CA KÍP', portal: 'admin', permissions: ['shift:write'] },
  { path: '/admin/attendance', component: AdminAttendance, label: 'Bảng chấm công', section: 'CHẤM CÔNG & ĐƠN TỪ', portal: 'admin', permissions: ['attendance:read', 'attendance:read_all', 'attendance:read_dept', 'attendance:read_scope', 'attendance:approve_remote'] },
  { path: '/admin/timesheets', component: Timesheets, label: 'Bảng công kỳ', section: 'CHẤM CÔNG & ĐƠN TỪ', portal: 'admin', permissions: ['timesheet:read_locked', 'timesheet:confirm_dept', 'timesheet:reject_dept', 'timesheet:lock_company', 'timesheet:unlock'] },
  { path: '/admin/leaves', component: ManageLeaves, label: 'Phê duyệt đơn từ', section: 'CHẤM CÔNG & ĐƠN TỪ', portal: 'admin', permissions: ['leave:read', 'leave:read_all', 'leave:read_scope', 'leave:approve', 'leave:approve_ot', 'leave:policy_manage', 'correction:approve', 'shift:swap_approve'] },
  { path: '/admin/late-requests', component: LateRequestIntakes, label: 'Tiếp nhận đơn muộn', section: 'CHẤM CÔNG & ĐƠN TỪ', portal: 'admin', permissions: ['timesheet:unlock'] },
  { path: '/admin/payroll', component: PayrollWorkflow, label: 'Quản lý bảng lương', section: 'TIỀN LƯƠNG', portal: 'admin', permissions: ['payroll:read_all', 'payroll:calculate', 'payroll:verify', 'payroll:hr_confirm', 'payroll:approve'] },
  { path: '/admin/payroll-adjustments', component: PayrollAdjustments, label: 'Kỳ điều chỉnh lương', section: 'TIỀN LƯƠNG', portal: 'admin', permissions: ['payroll:adjustment_create', 'payroll:hr_confirm', 'payroll:approve', 'disbursement:create', 'payroll:reconcile_paid'] },
  { path: '/admin/advances', component: SalaryAdvances, label: 'Tạm ứng lương', section: 'TIỀN LƯƠNG', portal: 'admin', permissions: ['payroll:read_all', 'payroll:adjustment_create', 'payroll:hr_confirm', 'disbursement:create', 'salary-advance:policy_manage'] },
  { path: '/admin/disbursements', component: Disbursements, label: 'Lệnh chi lương', section: 'TIỀN LƯƠNG', portal: 'admin', permissions: ['disbursement:create', 'disbursement:sign_approve', 'payroll:export_unc', 'payroll:reconcile_paid', 'payroll:read_all'] },
  { path: '/admin/compensation', component: CompensationPolicies, label: 'Lương & chế độ', section: 'TIỀN LƯƠNG', portal: 'admin', permissions: ['contract:salary_read', 'contract:salary_propose', 'payroll:read_all', 'salary:change_approve', 'allowance:policy_approve', 'insurance:enrollment_manage', 'insurance:declaration_approve'] },
  { path: '/admin/audit-logs', component: AuditLogs, label: 'Nhật ký kiểm toán', section: 'HỆ THỐNG', portal: 'admin', permissions: ['audit:read_tenant', 'audit:read_platform', 'audit:read'] },
  { path: '/admin/metadata', component: ManageMetadata, label: 'Chính sách & cấu hình', section: 'HỆ THỐNG', portal: 'admin', permissions: ['system:config', 'holiday:manage', 'leave:policy_manage'] },
  { path: '/admin/system-monitoring', component: SystemMonitoring, label: 'Giám sát hệ thống', section: 'HỆ THỐNG', portal: 'admin', permissions: ['system:config'] },
  { path: '/admin/roles', component: ManageRoles, label: 'Quản lý vai trò', section: 'HỆ THỐNG', portal: 'admin', permissions: ['role:manage'] },
];

const PERSONAL = ['/employee/dashboard', '/employee/history', '/employee/schedule', '/employee/leaves', '/employee/late-requests', '/employee/profile', '/employee/compensation'];

export type RoleUiDefinition = {
  landing: string;
  routes: readonly string[];
  pending: readonly string[];
};

const manager: RoleUiDefinition = {
  landing: '/admin/dashboard',
  routes: [...PERSONAL, '/admin/dashboard', '/admin/users', '/admin/schedules', '/admin/attendance', '/admin/timesheets', '/admin/leaves', '/admin/audit-logs'],
  pending: ['approval:delegate', 'org:read', 'shift:read'],
};

const payroll: RoleUiDefinition = {
  landing: '/admin/payroll',
  routes: [...PERSONAL, '/admin/payroll', '/admin/payroll-adjustments', '/admin/advances', '/admin/disbursements', '/admin/compensation', '/admin/users', '/admin/attendance', '/admin/timesheets', '/admin/leaves'],
  pending: ['payroll:confirm_paid', 'payroll:adjustment_create', 'payroll:dispute_handle', 'payroll:reconcile_paid', 'disbursement:create', 'report:payroll_summary'],
};

export const ROLE_UI_MAP: Readonly<Record<string, RoleUiDefinition>> = {
  ROLE_EMPLOYEE: {
    landing: '/employee/dashboard',
    routes: PERSONAL,
    pending: ['user:update_contact_own', 'face:register_first', 'face:request_reregister', 'shift:read'],
  },
  ROLE_LINE_MANAGER: manager,
  ROLE_MANAGER: manager,
  ROLE_HR_OFFICER: {
    landing: '/admin/dashboard',
  routes: [...PERSONAL, '/admin/dashboard', '/admin/users', '/admin/users/add', '/admin/branches', '/admin/departments', '/admin/schedules', '/admin/attendance', '/admin/timesheets', '/admin/leaves', '/admin/late-requests', '/admin/payroll', '/admin/payroll-adjustments', '/admin/advances', '/admin/compensation', '/admin/metadata'],
    pending: ['user:import', 'user:onboard', 'face:verify_manage', 'org:structure_propose', 'shift:policy_propose'],
  },
  ROLE_PAYROLL_OFFICER: payroll,
  ROLE_HR_PAYROLL: payroll, // Mã hiển thị legacy: quyền vẫn lấy từ grant thực tế.
  ROLE_EXECUTIVE: {
    landing: '/admin/dashboard',
    routes: [...PERSONAL, '/admin/dashboard', '/admin/users', '/admin/attendance', '/admin/timesheets', '/admin/leaves', '/admin/payroll', '/admin/payroll-adjustments', '/admin/advances', '/admin/disbursements', '/admin/compensation', '/admin/audit-logs', '/admin/metadata'],
    pending: ['org:structure_approve', 'payroll:reopen', 'role:assign_privileged_approve'],
  },
  ROLE_ADMIN: {
    landing: '/admin/system-monitoring',
    routes: [...PERSONAL, '/admin/system-monitoring', '/admin/users', '/admin/users/add', '/admin/shifts', '/admin/attendance', '/admin/audit-logs', '/admin/metadata', '/admin/roles'],
    pending: ['user:lock', 'user:reset_pwd_tech', 'role:assign_standard', 'org:device_location_manage', 'bank:config'],
  },
};

export const getUiRoute = (path: string): UiRoute | undefined => UI_ROUTES.find((entry) => entry.path === path);

export const canOpenUiRoute = (path: string, permissions: readonly string[] = []): boolean => {
  const route = getUiRoute(path);
  return Boolean(route && route.permissions.some((code) => permissions.includes(code)));
};

export const getVisibleUiRoutes = (permissions: readonly string[] = [], portal?: UiRoute['portal']): UiRoute[] =>
  UI_ROUTES.filter((entry) => (!portal || entry.portal === portal) && canOpenUiRoute(entry.path, permissions));

export const getRoleLandingPath = (roles: readonly string[] = [], permissions: readonly string[] = []): string => {
  for (const role of roles) {
    const preferred = ROLE_UI_MAP[role]?.landing;
    if (preferred && canOpenUiRoute(preferred, permissions)) return preferred;
  }
  return getVisibleUiRoutes(permissions, 'admin')[0]?.path
    || getVisibleUiRoutes(permissions, 'employee')[0]?.path
    || '/employee/dashboard';
};

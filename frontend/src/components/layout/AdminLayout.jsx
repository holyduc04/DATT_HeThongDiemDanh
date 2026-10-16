import React, { useState, useEffect } from 'react';
import { Outlet, NavLink, useNavigate, useLocation, Link } from 'react-router-dom';
import { useAuth } from '../../context/AuthContext';
import {
  LayoutDashboard,
  Building2,
  Network,
  Users,
  UserPlus,
  Clock,
  Calendar,
  FileCheck,
  BadgeDollarSign,
  ShieldAlert,
  LogOut,
  KeyRound,
  Camera,
  Menu,
  X,
  Bell,
  User as UserIcon,
  Sliders,
  Landmark,
  Activity,
} from 'lucide-react';
import { notification, Badge } from 'antd';
import { Client } from '@stomp/stompjs';
import SockJS from 'sockjs-client';

export const AdminLayout = () => {
  const navigate = useNavigate();
  const location = useLocation();
  const [sidebarOpen, setSidebarOpen] = useState(false);
  const [api, contextHolder] = notification.useNotification();

  // Kết nối WebSocket thông báo đơn từ
  useEffect(() => {
    let stompClient = null;
    try {
      stompClient = new Client({
        webSocketFactory: () => new SockJS('/ws-attendance'),
        reconnectDelay: 5000,
        heartbeatIncoming: 4000,
        heartbeatOutgoing: 4000,
        onConnect: () => {
          stompClient.subscribe('/topic/leaves', (message) => {
            if (message.body) {
              api.info({
                message: 'Thông báo đơn mới',
                description: message.body,
                placement: 'topRight',
                duration: 5,
              });
            }
          });
        },
      });
      stompClient.activate();
    } catch (err) {
      console.warn('WebSocket connection error:', err);
    }

    return () => {
      if (stompClient && stompClient.active) {
        stompClient.deactivate();
      }
    };
  }, [api]);

  const {
    user,
    role,
    hasPermission,
    hasAnyPermission,
    hasAnyRole,
    isSuperAdmin,
    isAdmin,
    isHrOfficer,
    isExecutive,
    isLineManager,
    isPayrollOfficer,
    logout,
  } = useAuth();

  const getRoleInfo = () => {
    if (isSuperAdmin) {
      return {
        portalTitle: 'Cổng Quản Trị Nền Tảng (Super Admin)',
        badgeText: 'Super Admin',
        badgeClass: 'bg-purple-100 text-purple-700 border-purple-200',
      };
    }
    if (isAdmin) {
      return {
        portalTitle: 'Cổng Quản Trị Hệ Thống IT',
        badgeText: 'Quản trị viên IT',
        badgeClass: 'bg-blue-100 text-blue-700 border-blue-200',
      };
    }
    if (isHrOfficer) {
      return {
        portalTitle: 'Cổng Nghiệp Vụ Nhân Sự',
        badgeText: 'Chuyên viên Nhân sự',
        badgeClass: 'bg-teal-100 text-teal-700 border-teal-200',
      };
    }
    if (isPayrollOfficer) {
      return {
        portalTitle: 'Cổng Nghiệp Vụ Tiền Lương & C&B',
        badgeText: 'Kế toán Tiền lương',
        badgeClass: 'bg-emerald-100 text-emerald-700 border-emerald-200',
      };
    }
    if (isExecutive) {
      return {
        portalTitle: 'Cổng Điều Hành Ban Lãnh Đạo',
        badgeText: 'Ban Lãnh Đạo',
        badgeClass: 'bg-amber-100 text-amber-700 border-amber-200',
      };
    }
    if (isLineManager) {
      return {
        portalTitle: 'Cổng Quản Lý Đơn Vị',
        badgeText: 'Quản lý Đơn vị',
        badgeClass: 'bg-indigo-100 text-indigo-700 border-indigo-200',
      };
    }
    return {
      portalTitle: 'Cổng Quản Trị Trung Tâm',
      badgeText: 'Quản trị viên',
      badgeClass: 'bg-slate-100 text-slate-700 border-slate-200',
    };
  };

  const roleInfo = getRoleInfo();

  // Xây dựng danh mục phân nhóm Sidebar theo Hồ sơ Ma Trận Phân Quyền v6.0 (docs/presentation/rbac-presentation-matrix.md)
  const getNavSections = () => {
    // 1. Phân hệ Nền tảng (Chỉ dành riêng cho Super Admin)
    if (hasAnyPermission(['platform:tenant_manage', 'platform:monitoring'])) {
      return [
        {
          title: 'QUẢN TRỊ NỀN TẢNG',
          items: [
            { to: '/admin/tenants', icon: Landmark, label: 'Quản trị Doanh nghiệp', highlight: true },
            { to: '/admin/system-monitoring', icon: Activity, label: 'Giám sát & Vận hành Hệ thống' },
          ],
        },
      ];
    }

    // 2. Danh mục Doanh nghiệp theo Mục IV Bảng Ánh Xạ UI của Matrix v6.0
    const sections = [];

    // Nhóm TỔNG QUAN: /admin/dashboard khi có report:executive hoặc report:department
    const dashboardItems = [];
    if (hasAnyPermission(['report:executive', 'report:department'])) {
      dashboardItems.push({ to: '/admin/dashboard', icon: LayoutDashboard, label: 'Dashboard Quản trị' });
    }
    if (dashboardItems.length > 0) {
      sections.push({ title: 'TỔNG QUAN', items: dashboardItems });
    }

    // Nhóm NHÂN SỰ:
    // - /admin/users (Hồ sơ nhân sự): Chỉ hiện khi có user:read_core hoặc user:read
    // - /admin/branches (Chi nhánh & Geofence): Chỉ hiện khi có org:write
    // - /admin/departments (Cơ cấu phòng ban): Chỉ hiện khi có org:write
    const userItems = [];
    if (hasAnyPermission(['user:read_core', 'user:read'])) {
      userItems.push({ to: '/admin/users', icon: Users, label: 'Hồ sơ nhân sự' });
    }
    if (hasPermission('org:write')) {
      userItems.push({ to: '/admin/branches', icon: Building2, label: 'Chi nhánh & Geofence' });
      userItems.push({ to: '/admin/departments', icon: Network, label: 'Cơ cấu phòng ban' });
    }
    if (userItems.length > 0) {
      sections.push({ title: 'NHÂN SỰ', items: userItems });
    }

    // Nhóm CA KÍP:
    // - /admin/schedules (Phân công ca): Chỉ hiện khi có schedule:assign
    // - /admin/shifts (Danh mục ca): Chỉ hiện khi có shift:write
    const opItems = [];
    if (hasPermission('schedule:assign')) {
      opItems.push({ to: '/admin/schedules', icon: Calendar, label: 'Phân công ca làm việc' });
    }
    if (hasPermission('shift:write')) {
      opItems.push({ to: '/admin/shifts', icon: Clock, label: 'Danh mục ca' });
    }
    if (opItems.length > 0) {
      sections.push({ title: 'CA KÍP', items: opItems });
    }

    // Nhóm CHẤM CÔNG & ĐƠN TỪ:
    // - /admin/attendance (Bảng chấm công): Chỉ hiện khi có attendance:read hoặc attendance:read_all hoặc attendance:read_dept
    // - /admin/leaves (Đơn từ & Phê duyệt): Chỉ hiện khi có leave:read hoặc leave:read_all hoặc leave:approve hoặc correction:approve
    const attendanceItems = [];
    if (hasAnyPermission(['attendance:read', 'attendance:read_all', 'attendance:read_dept'])) {
      attendanceItems.push({ to: '/admin/attendance', icon: Clock, label: 'Bảng chấm công' });
    }
    if (hasAnyPermission(['leave:read', 'leave:read_all', 'leave:approve', 'correction:approve'])) {
      attendanceItems.push({ to: '/admin/leaves', icon: FileCheck, label: 'Phê duyệt đơn từ' });
    }
    if (attendanceItems.length > 0) {
      sections.push({ title: 'CHẤM CÔNG & ĐƠN TỪ', items: attendanceItems });
    }

    // Nhóm TIỀN LƯƠNG:
    // - /admin/payroll (Quản lý bảng lương): Chỉ hiện khi có payroll:calculate hoặc payroll:approve hoặc payroll:sign_lock hoặc payroll:read_all. Hoàn toàn ẩn với Admin và Line Manager!
    const payrollItems = [];
    if (hasAnyPermission(['payroll:calculate', 'payroll:approve', 'payroll:sign_lock', 'payroll:read_all'])) {
      payrollItems.push({ to: '/admin/payroll', icon: BadgeDollarSign, label: 'Quản lý bảng lương' });
    }
    if (payrollItems.length > 0) {
      sections.push({ title: 'TIỀN LƯƠNG', items: payrollItems });
    }

    // Nhóm HỆ THỐNG:
    // - /admin/audit-logs: Chỉ hiện khi có audit:read_tenant hoặc audit:read_platform hoặc audit:read
    // - /admin/metadata: Chỉ hiện khi có system:config hoặc role:assign hoặc role:manage (Chỉ Admin)
    const systemItems = [];
    if (hasAnyPermission(['audit:read_tenant', 'audit:read_platform', 'audit:read'])) {
      systemItems.push({ to: '/admin/audit-logs', icon: ShieldAlert, label: 'Nhật ký kiểm toán' });
    }
    if (hasAnyPermission(['system:config', 'role:assign', 'role:manage'])) {
      systemItems.push({ to: '/admin/metadata', icon: Sliders, label: 'Cấu hình hệ thống', highlight: true });
    }
    if (systemItems.length > 0) {
      sections.push({ title: 'HỆ THỐNG', items: systemItems });
    }

    return sections;
  };

  const navSections = getNavSections();

  return (
    <div className="h-screen max-h-screen bg-slate-100 flex w-full max-w-full overflow-hidden">
      {contextHolder}

      {/* Mobile Sidebar Backdrop */}
      {sidebarOpen && (
        <div
          className="fixed inset-0 bg-slate-900/50 z-40 lg:hidden"
          onClick={() => setSidebarOpen(false)}
        />
      )}

      {/* Sidebar */}
      <aside
        className={`fixed inset-y-0 left-0 z-50 w-64 bg-slate-900 text-slate-100 flex flex-col transition-transform duration-300 ease-in-out lg:static lg:translate-x-0 lg:shrink-0 ${
          sidebarOpen ? 'translate-x-0' : '-translate-x-full'
        }`}
      >
        {/* Logo */}
        <div className="h-16 shrink-0 flex items-center justify-between px-6 border-b border-slate-800">
          <div className="flex items-center gap-3">
            <div className="w-9 h-9 rounded-lg bg-indigo-600 flex items-center justify-center font-bold text-white shadow-md shadow-indigo-500/20">
              AI
            </div>
            <div className="min-w-0 flex-1">
              <div className="font-semibold text-sm leading-tight text-white truncate">Hệ Thống Điểm Danh AI</div>
              <div className="text-[11px] text-slate-400 font-medium truncate mt-0.5">
                {roleInfo.portalTitle}
              </div>
            </div>
          </div>
          <button
            onClick={() => setSidebarOpen(false)}
            className="lg:hidden text-slate-400 hover:text-white"
          >
            <X size={20} />
          </button>
        </div>

        {/* Navigation */}
        <nav className="flex-1 overflow-y-auto py-4 px-3 space-y-4">
          {navSections.map((section, idx) => (
            <div key={idx} className="space-y-1">
              <div className="px-3 pb-1 text-[11px] font-semibold text-slate-400 uppercase tracking-wider">
                {section.title}
              </div>
              {section.items.map((item) => {
                const Icon = item.icon;
                const isActive = location.pathname === item.to;
                return (
                  <NavLink
                    key={item.to}
                    to={item.to}
                    onClick={() => setSidebarOpen(false)}
                    className={`flex items-center gap-3 px-3.5 py-2 rounded-lg text-sm font-medium transition-all ${
                      isActive
                        ? 'bg-indigo-600 text-white shadow-sm'
                        : 'text-slate-300 hover:bg-slate-800 hover:text-white'
                    }`}
                  >
                    <Icon size={17} className={isActive ? 'text-white' : item.highlight ? 'text-indigo-400' : 'text-slate-400'} />
                    <span>{item.label}</span>
                  </NavLink>
                );
              })}
            </div>
          ))}

          {!isSuperAdmin && (
            <div className="pt-2 border-t border-slate-800">
              <NavLink
                to="/employee/dashboard"
                className="flex items-center gap-3 px-3.5 py-2 rounded-lg text-sm font-medium text-slate-300 hover:bg-slate-800 hover:text-white transition-all"
              >
                <Camera size={17} className="text-indigo-400" />
                <span>Điểm danh sinh trắc học</span>
              </NavLink>
            </div>
          )}
        </nav>

        {/* User Info & Logout */}
        <div className="shrink-0 p-4 border-t border-slate-800 bg-slate-950/40">
          <div className="flex items-center gap-3 mb-3">
            {user?.avatarPath ? (
              <img
                src={user.avatarPath}
                alt="Avatar"
                className="w-10 h-10 rounded-full object-cover border border-slate-700"
              />
            ) : (
              <div className="w-10 h-10 rounded-full bg-slate-700 flex items-center justify-center text-slate-300">
                <UserIcon size={20} />
              </div>
            )}
            <div className="flex-1 min-w-0">
              <div className="text-xs font-semibold text-white truncate">
                {user?.fullName || 'Quản trị viên hệ thống'}
              </div>
              <div className="text-[11px] text-slate-400 truncate">
                {user?.employeeCode || 'Tài khoản quản trị'}
              </div>
            </div>
          </div>
          <div className="flex gap-2">
            <button
              onClick={() => navigate('/change-password')}
              title="Đổi mật khẩu tài khoản"
              className="flex-1 flex items-center justify-center gap-1.5 py-1.5 px-2 bg-slate-800 hover:bg-slate-700 rounded text-xs text-slate-300 transition"
            >
              <KeyRound size={14} />
              <span>Đổi mật khẩu</span>
            </button>
            <button
              onClick={logout}
              title="Đăng xuất khỏi hệ thống"
              className="flex items-center justify-center p-1.5 bg-red-900/30 hover:bg-red-800/50 text-red-400 rounded text-xs transition"
            >
              <LogOut size={16} />
            </button>
          </div>
        </div>
      </aside>

      {/* Main Content Area */}
      <div className="flex-1 h-full min-w-0 flex flex-col overflow-hidden bg-slate-100">
        {/* Top Header: Cố định 100% ở đỉnh vùng content, shrink-0, không bao giờ trôi */}
        <header className="h-16 shrink-0 bg-white border-b border-slate-200 flex items-center justify-between px-4 sm:px-6 z-20 shadow-xs w-full">
          <div className="flex items-center gap-3 min-w-0">
            <button
              onClick={() => setSidebarOpen(true)}
              className="lg:hidden p-2 rounded-lg text-slate-600 hover:bg-slate-100 shrink-0"
            >
              <Menu size={22} />
            </button>
            <h1 className="text-base sm:text-lg font-bold text-slate-800 truncate">
              {roleInfo.portalTitle}
            </h1>
          </div>

          <div className="flex items-center gap-3 shrink-0">
            <Link
              to="/preview/roles"
              className="inline-flex items-center gap-1.5 px-2.5 py-1 rounded-full text-xs font-semibold bg-indigo-50 text-indigo-700 hover:bg-indigo-100 border border-indigo-200 transition"
              title="Xem trước giao diện động theo 7 vai trò"
            >
              <span>🎨 Draft 7 Roles</span>
            </Link>
            <span className={`hidden sm:inline-flex items-center px-2.5 py-1 rounded-full text-xs font-medium border ${roleInfo.badgeClass || 'bg-slate-100 text-slate-700 border-slate-200'}`}>
              {roleInfo.badgeText}
            </span>
          </div>
        </header>

        {/* Page Outlet: Vùng cuộn duy nhất của trang */}
        <main className="flex-1 overflow-y-auto overflow-x-hidden p-3 sm:p-5 lg:p-6 min-w-0">
          <div className="w-full max-w-[1600px] mx-auto min-w-0 space-y-6">
            <Outlet />
          </div>
        </main>
      </div>
    </div>
  );
};

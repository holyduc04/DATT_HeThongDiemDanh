import React, { useState, useEffect } from 'react';
import { Outlet, NavLink, useNavigate, useLocation } from 'react-router-dom';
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
    isAdmin,
    isExecutive,
    isLineManager,
    isPayrollOfficer,
    logout,
  } = useAuth();

  const getPortalRoleTitle = () => {
    if (isExecutive) return 'Cổng Điều Hành Ban Lãnh Đạo';
    if (isPayrollOfficer) return 'Cổng Nghiệp Vụ Tiền Lương & HR';
    if (isLineManager) return 'Cổng Quản Lý Đơn Vị';
    if (isAdmin) return 'Cổng Quản Trị Hệ Thống';
    return 'Cổng Quản Trị Trung Tâm';
  };

  const canViewSchedules =
    !isExecutive &&
    (hasAnyPermission(['schedule:read', 'schedule:assign']) ||
      hasAnyRole(['ROLE_ADMIN', 'ROLE_MANAGER', 'ROLE_LINE_MANAGER', 'ROLE_HR_PAYROLL']));
  const canViewLeaves =
    hasAnyPermission(['leave:approve', 'leave:read_all', 'correction:approve']) ||
    hasAnyRole(['ROLE_ADMIN', 'ROLE_EXECUTIVE', 'ROLE_MANAGER', 'ROLE_LINE_MANAGER', 'ROLE_HR_PAYROLL']);
  const canViewPayroll =
    hasAnyPermission(['payroll:read_all', 'payroll:calculate', 'payroll:approve', 'payroll:lock', 'payroll:export']) ||
    isExecutive ||
    isPayrollOfficer;
  const canViewAuditLogs = hasPermission('audit:read') || isAdmin;
  const canViewUsers =
    hasPermission('user:read') ||
    hasAnyRole(['ROLE_ADMIN', 'ROLE_EXECUTIVE', 'ROLE_MANAGER', 'ROLE_LINE_MANAGER', 'ROLE_HR_PAYROLL']);
  const canAddUser = hasPermission('user:create') || isAdmin || isPayrollOfficer;
  const canViewMetadata = hasAnyPermission(['system:config', 'role:manage']) || isAdmin;
  const canViewBranches = hasAnyPermission(['org:read', 'org:write']) || isAdmin || isExecutive;
  const canViewDepartments = hasAnyPermission(['org:read', 'org:write']) || isAdmin || isExecutive || isLineManager;
  const canViewShifts = hasAnyPermission(['shift:read', 'shift:write']) || isAdmin || isPayrollOfficer;

  const navSections = [
    {
      title: 'VẬN HÀNH & GIÁM SÁT',
      items: [
        { to: '/admin/dashboard', icon: LayoutDashboard, label: 'Tổng quan hệ thống' },
        ...(canViewSchedules ? [{ to: '/admin/schedules', icon: Calendar, label: 'Phân công ca làm việc' }] : []),
        ...(canViewLeaves ? [{ to: '/admin/leaves', icon: FileCheck, label: 'Phê duyệt đơn từ' }] : []),
        ...(canViewPayroll ? [{ to: '/admin/payroll', icon: BadgeDollarSign, label: 'Quản lý bảng lương' }] : []),
        ...(canViewAuditLogs ? [{ to: '/admin/audit-logs', icon: ShieldAlert, label: 'Nhật ký kiểm toán' }] : []),
      ],
    },
    {
      title: 'QUẢN LÝ NHÂN SỰ',
      items: [
        ...(canViewUsers ? [{ to: '/admin/users', icon: Users, label: 'Hồ sơ nhân sự' }] : []),
        ...(canAddUser ? [{ to: '/admin/users/add', icon: UserPlus, label: 'Tiếp nhận nhân sự' }] : []),
      ],
    },
    {
      title: isExecutive ? '🏢 CƠ CẤU TỔ CHỨC' : '📁 DANH MỤC QUẢN TRỊ',
      items: [
        ...(canViewMetadata
          ? [{ to: '/admin/metadata', icon: Sliders, label: 'Tham số & Metadata hệ thống', highlight: true }]
          : []),
        ...(canViewBranches ? [{ to: '/admin/branches', icon: Building2, label: 'Chi nhánh & Geofence' }] : []),
        ...(canViewDepartments ? [{ to: '/admin/departments', icon: Network, label: 'Cơ cấu phòng ban' }] : []),
        ...(canViewShifts ? [{ to: '/admin/shifts', icon: Clock, label: 'Danh mục ca làm việc' }] : []),
      ],
    },
  ].filter((sec) => sec.items.length > 0);

  return (
    <div className="min-h-screen bg-slate-100 flex">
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
        className={`fixed top-0 bottom-0 left-0 z-50 w-64 bg-slate-900 text-slate-100 flex flex-col transition-transform duration-300 ease-in-out lg:translate-x-0 ${
          sidebarOpen ? 'translate-x-0' : '-translate-x-full'
        }`}
      >
        {/* Logo */}
        <div className="h-16 flex items-center justify-between px-6 border-b border-slate-800">
          <div className="flex items-center gap-3">
            <div className="w-9 h-9 rounded-lg bg-indigo-600 flex items-center justify-center font-bold text-white shadow-md shadow-indigo-500/30">
              AI
            </div>
            <div>
              <div className="font-semibold text-sm leading-tight text-white">Hệ Thống Điểm Danh AI</div>
              <div className="text-[11px] text-indigo-400 font-medium truncate">{getPortalRoleTitle()}</div>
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

          <div className="pt-2 border-t border-slate-800">
            <NavLink
              to="/employee/dashboard"
              className="flex items-center gap-3 px-3.5 py-2.5 rounded-lg text-sm font-medium text-emerald-400 hover:bg-slate-800 transition-all"
            >
              <Camera size={18} />
              <span>Điểm danh sinh trắc học</span>
            </NavLink>
          </div>
        </nav>

        {/* User Info & Logout */}
        <div className="p-4 border-t border-slate-800 bg-slate-950/40">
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
      <div className="flex-1 flex flex-col lg:pl-64 min-w-0">
        {/* Top Header */}
        <header className="h-16 bg-white border-b border-slate-200 flex items-center justify-between px-4 sm:px-6 sticky top-0 z-30 shadow-xs">
          <div className="flex items-center gap-3">
            <button
              onClick={() => setSidebarOpen(true)}
              className="lg:hidden p-2 rounded-lg text-slate-600 hover:bg-slate-100"
            >
              <Menu size={22} />
            </button>
            <h1 className="text-base sm:text-lg font-bold text-slate-800 truncate">
              Hệ Thống Chấm Công & Quản Lý Ca
            </h1>
          </div>

          <div className="flex items-center gap-3">
            <span className="hidden sm:inline-flex items-center gap-1.5 px-2.5 py-1 bg-indigo-50 text-indigo-700 rounded-full text-xs font-medium border border-indigo-200">
              <span className="w-1.5 h-1.5 rounded-full bg-indigo-600 animate-pulse"></span>
              {getPortalRoleTitle()}
            </span>
          </div>
        </header>

        {/* Page Outlet */}
        <main className="flex-1 p-3 sm:p-5 lg:p-6 w-full max-w-[1600px] mx-auto">
          <Outlet />
        </main>
      </div>
    </div>
  );
};

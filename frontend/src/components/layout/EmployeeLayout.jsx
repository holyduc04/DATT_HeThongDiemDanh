import React from 'react';
import { Outlet, NavLink, useNavigate } from 'react-router-dom';
import { useAuth } from '../../context/AuthContext';
import {
  Camera,
  FileText,
  Shield,
  KeyRound,
  LogOut,
  User as UserIcon,
} from 'lucide-react';

export const EmployeeLayout = () => {
  const { user, role, hasAnyPermission, logout } = useAuth();
  const navigate = useNavigate();

  return (
    <div className="h-screen max-h-screen bg-slate-100 flex flex-col overflow-hidden w-full max-w-full">
      {/* Top Navbar: Cố định 100% ở đỉnh, shrink-0, không bao giờ trôi */}
      <header className="h-16 shrink-0 bg-white border-b border-slate-200 z-30 shadow-xs w-full">
        <div className="max-w-5xl mx-auto px-4 sm:px-6 h-full flex items-center justify-between">
          <div className="flex items-center gap-3">
            <div className="w-9 h-9 rounded-lg bg-indigo-600 flex items-center justify-center font-bold text-white shadow-md shadow-indigo-500/20">
              <Camera size={20} />
            </div>
            <div>
              <div className="font-semibold text-sm leading-tight text-slate-800">
                Chấm Công AI
              </div>
              <div className="text-[11px] text-slate-500">Cổng Nhân Viên</div>
            </div>
          </div>

          {/* Navigation Links */}
          <nav className="flex items-center gap-1 sm:gap-2">
            <NavLink
              to="/employee/dashboard"
              className={({ isActive }) =>
                `flex items-center gap-1.5 px-3 py-1.5 rounded-lg text-sm font-medium transition ${
                  isActive
                    ? 'bg-indigo-50 text-indigo-700 border border-indigo-200'
                    : 'text-slate-600 hover:bg-slate-100'
                }`
              }
            >
              <Camera size={16} />
              <span>Điểm danh</span>
            </NavLink>

            <NavLink
              to="/employee/leaves"
              className={({ isActive }) =>
                `flex items-center gap-1.5 px-3 py-1.5 rounded-lg text-sm font-medium transition ${
                  isActive
                    ? 'bg-indigo-50 text-indigo-700 border border-indigo-200'
                    : 'text-slate-600 hover:bg-slate-100'
                }`
              }
            >
              <FileText size={16} />
              <span>Đơn từ</span>
            </NavLink>

            {hasAnyPermission([
              'platform:tenant_manage', 'platform:monitoring',
              'report:executive', 'report:department',
              'user:read_core', 'user:read', 'user:create',
              'org:write', 'shift:write', 'schedule:assign',
              'attendance:read', 'leave:read', 'leave:approve',
              'payroll:read_all', 'payroll:calculate', 'payroll:approve', 'payroll:sign_lock',
              'audit:read_tenant', 'system:config'
            ]) && (
              <NavLink
                to={
                  hasAnyPermission(['platform:tenant_manage', 'platform:monitoring'])
                    ? '/admin/tenants'
                    : (hasAnyPermission(['payroll:calculate', 'payroll:read_all', 'payroll:sign_lock']) && !hasAnyPermission(['report:executive', 'report:department']))
                    ? '/admin/payroll'
                    : '/admin/dashboard'
                }
                className="hidden sm:flex items-center gap-1.5 px-3 py-1.5 rounded-lg text-sm font-medium text-indigo-600 hover:bg-indigo-50 transition border border-indigo-200"
              >
                <Shield size={16} />
                <span>Trang Nghiệp vụ / Quản trị</span>
              </NavLink>
            )}
          </nav>

          {/* User Controls */}
          <div className="flex items-center gap-2">
            <div className="hidden sm:flex items-center gap-2 pr-2 border-r border-slate-200 text-right">
              <div>
                <div className="text-xs font-semibold text-slate-800 truncate max-w-[120px]">
                  {user?.fullName || 'Nhân viên'}
                </div>
              </div>
            </div>

            <button
              onClick={() => navigate('/change-password')}
              title="Đổi mật khẩu"
              className="p-2 text-slate-500 hover:text-slate-700 hover:bg-slate-100 rounded-lg transition"
            >
              <KeyRound size={18} />
            </button>
            <button
              onClick={logout}
              title="Đăng xuất"
              className="p-2 text-red-500 hover:text-red-700 hover:bg-red-50 rounded-lg transition"
            >
              <LogOut size={18} />
            </button>
          </div>
        </div>
      </header>

      {/* Main Content: Vùng cuộn dọc mượt mà của Cổng Nhân Viên */}
      <main className="flex-1 overflow-y-auto overflow-x-hidden w-full">
        <div className="max-w-5xl mx-auto p-4 sm:p-6">
          <Outlet />
        </div>
      </main>
    </div>
  );
};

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
  const { user, role, logout } = useAuth();
  const navigate = useNavigate();

  return (
    <div className="min-h-screen bg-slate-100 flex flex-col">
      {/* Top Navbar */}
      <header className="bg-white border-b border-slate-200 sticky top-0 z-30 shadow-xs">
        <div className="max-w-5xl mx-auto px-4 sm:px-6 h-16 flex items-center justify-between">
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

            {['ROLE_ADMIN', 'ROLE_EXECUTIVE', 'ROLE_MANAGER', 'ROLE_LINE_MANAGER', 'ROLE_HR_PAYROLL'].includes(role) && (
              <NavLink
                to="/admin/dashboard"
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

      {/* Main Content */}
      <main className="flex-1 max-w-5xl w-full mx-auto p-4 sm:p-6">
        <Outlet />
      </main>
    </div>
  );
};

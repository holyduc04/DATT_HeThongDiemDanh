import React, { useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { useAuth } from '../../context/AuthContext';
import { authApi } from '../../api/authApi';
import { KeyRound, Lock, AlertCircle, CheckCircle2, ShieldAlert } from 'lucide-react';

export const ChangePassword = () => {
  const { mustChangePassword, markPasswordChanged, role, hasAnyPermission, logout } = useAuth();
  const navigate = useNavigate();

  const [currentPassword, setCurrentPassword] = useState('');
  const [newPassword, setNewPassword] = useState('');
  const [confirmPassword, setConfirmPassword] = useState('');
  const [loading, setLoading] = useState(false);
  const [errorMsg, setErrorMsg] = useState('');
  const [successMsg, setSuccessMsg] = useState('');

  const handleSubmit = async (e) => {
    e.preventDefault();
    setErrorMsg('');
    setSuccessMsg('');

    if (newPassword.length < 8) {
      setErrorMsg('Mật khẩu mới phải có ít nhất 8 ký tự!');
      return;
    }
    if (newPassword !== confirmPassword) {
      setErrorMsg('Xác nhận mật khẩu mới không khớp!');
      return;
    }

    setLoading(true);
    try {
      await authApi.changePassword({ currentPassword, newPassword, confirmPassword });
      markPasswordChanged();
      setSuccessMsg('Đổi mật khẩu thành công! Đang chuyển hướng...');
      setTimeout(() => {
        if (hasAnyPermission(['platform:tenant_manage', 'platform:monitoring'])) {
          navigate('/admin/tenants');
        } else if (
          (hasAnyPermission(['payroll:calculate', 'payroll:read_all', 'payroll:sign_lock'])) &&
          !hasAnyPermission(['report:executive', 'report:department'])
        ) {
          navigate('/admin/payroll');
        } else if (
          hasAnyPermission([
            'report:executive', 'report:department',
            'user:read_core', 'user:read', 'user:create',
            'org:write', 'shift:write', 'schedule:assign',
            'attendance:read', 'leave:read',
            'audit:read_tenant', 'system:config'
          ])
        ) {
          navigate('/admin/dashboard');
        } else {
          navigate('/employee/dashboard');
        }
      }, 1500);
    } catch (err) {
      setErrorMsg(err.response?.data?.message || (typeof err.response?.data === 'string' ? err.response?.data : null) || 'Đổi mật khẩu thất bại. Vui lòng kiểm tra lại mật khẩu hiện tại!');
    } finally {
      setLoading(false);
    }
  };

  return (
    <div className="min-h-screen bg-slate-900 flex flex-col justify-center py-12 sm:px-6 lg:px-8">
      <div className="sm:mx-auto sm:w-full sm:max-w-md">
        <div className="flex justify-center">
          <div className="w-12 h-12 rounded-2xl bg-indigo-600 flex items-center justify-center text-white shadow-lg">
            <KeyRound size={24} />
          </div>
        </div>
        <h2 className="mt-3 text-center text-2xl font-bold text-white">Đổi Mật Khẩu</h2>
        {mustChangePassword ? (
          <div className="mt-2 p-2.5 bg-amber-900/30 border border-amber-700/50 rounded-lg flex items-center gap-2 text-amber-300 text-xs justify-center">
            <ShieldAlert size={16} className="shrink-0" />
            <span>Đây là lần đăng nhập đầu tiên. Bạn bắt buộc phải đổi mật khẩu để tiếp tục!</span>
          </div>
        ) : (
          <p className="mt-1 text-center text-sm text-slate-400">
            Cập nhật mật khẩu định kỳ để bảo vệ tài khoản.
          </p>
        )}
      </div>

      <div className="mt-6 sm:mx-auto sm:w-full sm:max-w-md">
        <div className="bg-slate-800 py-8 px-6 shadow-xl rounded-2xl sm:px-10 border border-slate-700">
          {successMsg ? (
            <div className="text-center space-y-3">
              <div className="flex justify-center">
                <CheckCircle2 size={44} className="text-emerald-400" />
              </div>
              <p className="text-sm text-emerald-300 font-medium">{successMsg}</p>
            </div>
          ) : (
            <form className="space-y-4" onSubmit={handleSubmit}>
              {errorMsg && (
                <div className="p-3 bg-red-900/30 border border-red-700/50 rounded-lg flex items-center gap-2 text-red-200 text-xs">
                  <AlertCircle size={16} className="text-red-400 shrink-0" />
                  <span>{errorMsg}</span>
                </div>
              )}

              <div>
                <label className="block text-xs font-semibold text-slate-300 uppercase tracking-wider mb-1.5">
                  Mật khẩu hiện tại
                </label>
                <div className="relative rounded-lg shadow-xs">
                  <div className="absolute inset-y-0 left-0 pl-3.5 flex items-center pointer-events-none text-slate-400">
                    <Lock size={16} />
                  </div>
                  <input
                    type="password"
                    value={currentPassword}
                    onChange={(e) => setCurrentPassword(e.target.value)}
                    placeholder="Nhập mật khẩu cũ"
                    required
                    className="block w-full pl-10 pr-3 py-2 bg-slate-900/80 border border-slate-700 rounded-lg text-white placeholder-slate-500 text-sm focus:outline-none focus:ring-2 focus:ring-indigo-500"
                  />
                </div>
              </div>

              <div>
                <label className="block text-xs font-semibold text-slate-300 uppercase tracking-wider mb-1.5">
                  Mật khẩu mới
                </label>
                <div className="relative rounded-lg shadow-xs">
                  <div className="absolute inset-y-0 left-0 pl-3.5 flex items-center pointer-events-none text-slate-400">
                    <Lock size={16} />
                  </div>
                  <input
                    type="password"
                    value={newPassword}
                    onChange={(e) => setNewPassword(e.target.value)}
                    placeholder="Tối thiểu 8 ký tự, gồm chữ và số"
                    required
                    className="block w-full pl-10 pr-3 py-2 bg-slate-900/80 border border-slate-700 rounded-lg text-white placeholder-slate-500 text-sm focus:outline-none focus:ring-2 focus:ring-indigo-500"
                  />
                </div>
              </div>

              <div>
                <label className="block text-xs font-semibold text-slate-300 uppercase tracking-wider mb-1.5">
                  Xác nhận mật khẩu mới
                </label>
                <div className="relative rounded-lg shadow-xs">
                  <div className="absolute inset-y-0 left-0 pl-3.5 flex items-center pointer-events-none text-slate-400">
                    <Lock size={16} />
                  </div>
                  <input
                    type="password"
                    value={confirmPassword}
                    onChange={(e) => setConfirmPassword(e.target.value)}
                    placeholder="Nhập lại mật khẩu mới"
                    required
                    className="block w-full pl-10 pr-3 py-2 bg-slate-900/80 border border-slate-700 rounded-lg text-white placeholder-slate-500 text-sm focus:outline-none focus:ring-2 focus:ring-indigo-500"
                  />
                </div>
              </div>

              <div className="pt-2 flex gap-3">
                <button
                  type="button"
                  onClick={logout}
                  className="flex-1 py-2.5 px-3 rounded-lg border border-slate-600 text-xs font-semibold text-slate-300 hover:bg-slate-700 transition"
                >
                  Đăng xuất
                </button>
                <button
                  type="submit"
                  disabled={loading}
                  className="flex-2 py-2.5 px-4 rounded-lg shadow-md text-xs font-semibold text-white bg-indigo-600 hover:bg-indigo-500 focus:outline-none disabled:opacity-50 transition"
                >
                  {loading ? 'Đang cập nhật...' : 'Cập nhật mật khẩu'}
                </button>
              </div>
            </form>
          )}
        </div>
      </div>
    </div>
  );
};

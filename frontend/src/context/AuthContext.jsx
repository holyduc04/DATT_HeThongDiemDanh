import React, { createContext, useContext, useState, useEffect } from 'react';
import { authApi } from '../api/authApi';

const AuthContext = createContext(null);

export const AuthProvider = ({ children }) => {
  const [token, setToken] = useState(() => localStorage.getItem('jwt_token'));
  const [user, setUser] = useState(() => {
    const name = localStorage.getItem('user_name');
    const id = localStorage.getItem('user_id');
    const employeeCode = localStorage.getItem('employee_code');
    const role = localStorage.getItem('user_role');
    const avatar = localStorage.getItem('user_avatar');
    return name ? { id, fullName: name, role, employeeCode, avatarPath: avatar } : null;
  });
  const [role, setRole] = useState(() => localStorage.getItem('user_role'));
  const [roles, setRoles] = useState(() => {
    try {
      const stored = localStorage.getItem('user_roles');
      return stored ? JSON.parse(stored) : [];
    } catch {
      return [];
    }
  });
  const [permissions, setPermissions] = useState(() => {
    try {
      const stored = localStorage.getItem('user_permissions');
      return stored ? JSON.parse(stored) : [];
    } catch {
      return [];
    }
  });
  const [mustChangePassword, setMustChangePassword] = useState(
    () => localStorage.getItem('must_change_password') === 'true'
  );
  const [loading, setLoading] = useState(false);

  // Tự động đồng bộ permissions và thông tin người dùng từ backend khi mở app
  useEffect(() => {
    if (!token) return;
    authApi.getMe().then((res) => {
      // res: { user, roles, permissions, employeeCode, mustChangePassword }
      if (!res) return;
      const userData = res.user || {};
      const userRoles = Array.isArray(res.roles) ? res.roles : (userData.role ? [userData.role] : []);
      const userPermissions = Array.isArray(res.permissions) ? res.permissions : [];
      const userRole = userRoles[0] || userData.role || role;

      if (userData.id) localStorage.setItem('user_id', userData.id);
      if (userData.fullName) localStorage.setItem('user_name', userData.fullName);
      if (userRole) localStorage.setItem('user_role', userRole);
      localStorage.setItem('user_roles', JSON.stringify(userRoles));
      localStorage.setItem('user_permissions', JSON.stringify(userPermissions));
      if (userData.avatarPath) localStorage.setItem('user_avatar', userData.avatarPath);

      setUser((prev) => ({ ...prev, ...userData }));
      setRole(userRole);
      setRoles(userRoles);
      setPermissions(userPermissions);
      if (res.mustChangePassword !== undefined) {
        setMustChangePassword(Boolean(res.mustChangePassword));
      }
    }).catch((err) => {
      console.warn('Lỗi đồng bộ phiên đăng nhập:', err);
    });
  }, [token]);

  const login = async (credentials) => {
    setLoading(true);
    try {
      const data = await authApi.login(credentials);
      // data: { token, user: UserResponseDTO, employeeCode, mustChangePassword, roles, permissions }
      const authToken = data.token;
      const userData = data.user || {};
      const userRole = userData.role || 'ROLE_EMPLOYEE';
      const changePass = Boolean(data.mustChangePassword);
      const userRoles = Array.isArray(data.roles) ? data.roles : [userRole];
      const userPermissions = Array.isArray(data.permissions) ? data.permissions : [];

      localStorage.setItem('jwt_token', authToken);
      localStorage.setItem('user_id', userData.id || '');
      localStorage.setItem('user_name', userData.fullName || '');
      localStorage.setItem('user_role', userRole);
      localStorage.setItem('user_roles', JSON.stringify(userRoles));
      localStorage.setItem('user_permissions', JSON.stringify(userPermissions));
      localStorage.setItem('employee_code', userData.employeeCode || data.employeeCode || '');
      localStorage.setItem('must_change_password', changePass ? 'true' : 'false');
      if (userData.avatarPath) {
        localStorage.setItem('user_avatar', userData.avatarPath);
      }

      setToken(authToken);
      setUser(userData);
      setRole(userRole);
      setRoles(userRoles);
      setPermissions(userPermissions);
      setMustChangePassword(changePass);

      return { success: true, role: userRole, roles: userRoles, permissions: userPermissions, mustChangePassword: changePass };
    } catch (error) {
      const message = error.response?.data?.message || (typeof error.response?.data === 'string' ? error.response?.data : error.message) || 'Đăng nhập thất bại. Vui lòng kiểm tra lại!';
      return { success: false, message };
    } finally {
      setLoading(false);
    }
  };

  const logout = () => {
    localStorage.removeItem('jwt_token');
    localStorage.removeItem('user_id');
    localStorage.removeItem('user_name');
    localStorage.removeItem('user_role');
    localStorage.removeItem('user_roles');
    localStorage.removeItem('user_permissions');
    localStorage.removeItem('employee_code');
    localStorage.removeItem('must_change_password');
    localStorage.removeItem('user_avatar');

    setToken(null);
    setUser(null);
    setRole(null);
    setRoles([]);
    setPermissions([]);
    setMustChangePassword(false);
    window.location.href = '/login';
  };

  const markPasswordChanged = (authData) => {
    setMustChangePassword(false);
    localStorage.setItem('must_change_password', 'false');
    if (authData && typeof authData === 'object') {
      if (authData.token) {
        localStorage.setItem('jwt_token', authData.token);
        setToken(authData.token);
      }
      if (authData.user && typeof authData.user === 'object') {
        setUser((prev) => ({ ...prev, ...authData.user }));
        if (authData.user.id) localStorage.setItem('user_id', authData.user.id);
        if (authData.user.fullName) localStorage.setItem('user_name', authData.user.fullName);
        if (authData.user.avatarPath) localStorage.setItem('user_avatar', authData.user.avatarPath);
      }
      if (Array.isArray(authData.roles)) {
        const nextRole = authData.roles[0] || authData.user?.role || role;
        localStorage.setItem('user_roles', JSON.stringify(authData.roles));
        if (nextRole) {
          localStorage.setItem('user_role', nextRole);
          setRole(nextRole);
        }
        setRoles(authData.roles);
      }
      if (Array.isArray(authData.permissions)) {
        localStorage.setItem('user_permissions', JSON.stringify(authData.permissions));
        setPermissions(authData.permissions);
      }
    }
  };

  const hasPermission = (code) => {
    if (!code) return false;
    return permissions.includes(code);
  };

  const hasAnyPermission = (codes = []) => {
    if (!codes || codes.length === 0) return false;
    return codes.some((code) => hasPermission(code));
  };

  const hasRole = (code) => {
    return role === code || roles.includes(code);
  };

  const hasAnyRole = (codeList = []) => {
    return codeList.some((c) => role === c || roles.includes(c));
  };

  const isAdmin = role === 'ROLE_ADMIN' || roles.includes('ROLE_ADMIN');
  const isDirector = role === 'ROLE_DIRECTOR' || roles.includes('ROLE_DIRECTOR');
  const isManager = role === 'ROLE_MANAGER' || roles.includes('ROLE_MANAGER');
  const isEmployee = role === 'ROLE_EMPLOYEE' || roles.includes('ROLE_EMPLOYEE');

  return (
    <AuthContext.Provider
      value={{
        token,
        user,
        role,
        roles,
        permissions,
        hasPermission,
        hasAnyPermission,
        hasRole,
        hasAnyRole,
        mustChangePassword,
        loading,
        login,
        logout,
        markPasswordChanged,
        isAuthenticated: Boolean(token),
        isAdmin,
        isDirector,
        isManager,
        isEmployee,
      }}
    >
      {children}
    </AuthContext.Provider>
  );
};

export const useAuth = () => useContext(AuthContext);

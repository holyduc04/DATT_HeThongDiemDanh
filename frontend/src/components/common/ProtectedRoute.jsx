import React from 'react';
import { Navigate, useLocation } from 'react-router-dom';
import { useAuth } from '../../context/AuthContext';
import { getLandingPath } from '../../utils/navigation';

export const ProtectedRoute = ({ children, allowedPermissions, allowedRoles }) => {
  const { isAuthenticated, hasPermission, hasAnyRole, permissions, role, roles, mustChangePassword } = useAuth();
  const location = useLocation();

  if (!isAuthenticated) {
    return <Navigate to="/login" state={{ from: location }} replace />;
  }

  if (mustChangePassword && location.pathname !== '/change-password') {
    return <Navigate to="/change-password" replace />;
  }

  const permissionMatches = !allowedPermissions || allowedPermissions.some((p) => hasPermission(p));
  const roleMatches = !allowedRoles || hasAnyRole(allowedRoles);

  if (!permissionMatches || !roleMatches) {
    const fallback = getLandingPath(permissions, [role, ...roles]);
    return fallback === location.pathname
      ? <div role="alert" className="p-6 text-slate-700">Bạn không có quyền truy cập trang này.</div>
      : <Navigate to={fallback} replace />;
  }

  return children;
};

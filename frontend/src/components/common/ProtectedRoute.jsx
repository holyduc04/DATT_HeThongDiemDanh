import React from 'react';
import { Navigate, useLocation } from 'react-router-dom';
import { useAuth } from '../../context/AuthContext';

export const ProtectedRoute = ({ children, allowedPermissions }) => {
  const { isAuthenticated, hasPermission, hasAnyPermission, mustChangePassword } = useAuth();
  const location = useLocation();

  if (!isAuthenticated) {
    return <Navigate to="/login" state={{ from: location }} replace />;
  }

  if (mustChangePassword && location.pathname !== '/change-password') {
    return <Navigate to="/change-password" replace />;
  }

  const permissionMatches = !allowedPermissions || allowedPermissions.some((p) => hasPermission(p));

  if (!permissionMatches) {
    if (hasAnyPermission(['payroll:calculate', 'payroll:verify', 'payroll:approve', 'payroll:read_all'])) {
      return <Navigate to="/admin/payroll" replace />;
    }
    if (hasAnyPermission(['attendance:checkin', 'leave:submit_own', 'schedule:read_own'])) {
      return <Navigate to="/employee/dashboard" replace />;
    }
    return <Navigate to="/admin/dashboard" replace />;
  }

  return children;
};

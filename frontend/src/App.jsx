import React from 'react';
import { Routes, Route, Navigate } from 'react-router-dom';
import { useAuth } from './context/AuthContext';

// Layouts
import { AdminLayout } from './components/layout/AdminLayout';
import { EmployeeLayout } from './components/layout/EmployeeLayout';
import { ProtectedRoute } from './components/common/ProtectedRoute';

// Auth Pages
import { Login } from './pages/auth/Login';
import { ForgotPassword } from './pages/auth/ForgotPassword';
import { ResetPassword } from './pages/auth/ResetPassword';
import { ChangePassword } from './pages/auth/ChangePassword';

// Employee Pages
import { EmployeeDashboard } from './pages/employee/EmployeeDashboard';
import { EmployeeLeaves } from './pages/employee/EmployeeLeaves';

// Admin Pages
import { AdminDashboard } from './pages/admin/AdminDashboard';
import { ManageTenants } from './pages/admin/ManageTenants';
import { ManageBranches } from './pages/admin/ManageBranches';
import { ManageDepartments } from './pages/admin/ManageDepartments';
import { ManageUsers } from './pages/admin/ManageUsers';
import { AddUser } from './pages/admin/AddUser';
import { ManageShifts } from './pages/admin/ManageShifts';
import { ManageSchedules } from './pages/admin/ManageSchedules';
import { ManageLeaves } from './pages/admin/ManageLeaves';
import { Payroll } from './pages/admin/Payroll';
import { AuditLogs } from './pages/admin/AuditLogs';
import { ManageMetadata } from './pages/admin/ManageMetadata';
import { SystemMonitoring } from './pages/admin/SystemMonitoring';
import { DynamicRoleDraftPreview } from './pages/preview/DynamicRoleDraftPreview';

export default function App() {
  const { isAuthenticated, mustChangePassword, hasAnyPermission } = useAuth();

  const getDefaultRedirect = () => {
    if (!isAuthenticated) return <Navigate to="/login" replace />;
    if (mustChangePassword) return <Navigate to="/change-password" replace />;
    if (hasAnyPermission(['platform:tenant_manage', 'platform:monitoring'])) {
      return <Navigate to="/admin/tenants" replace />;
    }
    if (hasAnyPermission(['payroll:calculate', 'payroll:read_all', 'payroll:sign_lock']) && !hasAnyPermission(['report:executive', 'report:department'])) {
      return <Navigate to="/admin/payroll" replace />;
    }
    if (hasAnyPermission([
      'report:executive', 'report:department',
      'user:read_core', 'user:read', 'user:create',
      'org:write', 'shift:write', 'schedule:assign',
      'attendance:read', 'leave:read', 'leave:approve',
      'audit:read_tenant', 'system:config'
    ])) {
      return <Navigate to="/admin/dashboard" replace />;
    }
    return <Navigate to="/employee/dashboard" replace />;
  };

  return (
    <Routes>
      {/* Root Route */}
      <Route path="/" element={getDefaultRedirect()} />

      {/* Auth Public Routes */}
      <Route path="/login" element={<Login />} />
      <Route path="/forgot-password" element={<ForgotPassword />} />
      <Route path="/reset-password" element={<ResetPassword />} />
      <Route path="/reset_password.html" element={<ResetPassword />} />
      <Route path="/reset_password" element={<ResetPassword />} />
      <Route path="/preview/roles" element={<DynamicRoleDraftPreview />} />

      {/* Forced Change Password Route */}
      <Route
        path="/change-password"
        element={
          <ProtectedRoute>
            <ChangePassword />
          </ProtectedRoute>
        }
      />

      {/* Employee Portal Routes */}
      <Route
        path="/employee"
        element={
          <ProtectedRoute>
            <EmployeeLayout />
          </ProtectedRoute>
        }
      >
        <Route index element={<Navigate to="/employee/dashboard" replace />} />
        <Route path="dashboard" element={<EmployeeDashboard />} />
        <Route path="leaves" element={<EmployeeLeaves />} />
      </Route>

      {/* Admin / Executive / Manager / HR Portal Routes */}
      <Route
        path="/admin"
        element={
          <ProtectedRoute allowedPermissions={[
            'platform:tenant_manage', 'platform:monitoring',
            'report:executive', 'report:department',
            'user:read_core', 'user:read', 'user:create',
            'org:write', 'shift:write', 'schedule:assign',
            'attendance:read', 'leave:read', 'leave:approve',
            'payroll:read_all', 'payroll:calculate', 'payroll:approve', 'payroll:sign_lock',
            'audit:read_tenant', 'system:config'
          ]}>
            <AdminLayout />
          </ProtectedRoute>
        }
      >
        <Route
          index
          element={
            hasAnyPermission(['platform:tenant_manage', 'platform:monitoring']) ? (
              <Navigate to="/admin/tenants" replace />
            ) : (hasAnyPermission(['payroll:calculate', 'payroll:read_all', 'payroll:sign_lock']) && !hasAnyPermission(['report:executive', 'report:department'])) ? (
              <Navigate to="/admin/payroll" replace />
            ) : (
              <Navigate to="/admin/dashboard" replace />
            )
          }
        />
        <Route
          path="tenants"
          element={
            <ProtectedRoute
              allowedRoles={['ROLE_SUPER_ADMIN']}
              allowedPermissions={['platform:tenant_manage', 'tenant:read_all']}
            >
              <ManageTenants />
            </ProtectedRoute>
          }
        />
        <Route
          path="system-monitoring"
          element={
            <ProtectedRoute
              allowedRoles={['ROLE_SUPER_ADMIN']}
              allowedPermissions={['platform:monitoring', 'system:monitoring', 'system:config']}
            >
              <SystemMonitoring />
            </ProtectedRoute>
          }
        />
        <Route
          path="dashboard"
          element={
            <ProtectedRoute allowedPermissions={['report:executive', 'report:department']}>
              <AdminDashboard />
            </ProtectedRoute>
          }
        />
        <Route
          path="branches"
          element={
            <ProtectedRoute allowedPermissions={['org:write']}>
              <ManageBranches />
            </ProtectedRoute>
          }
        />
        <Route
          path="departments"
          element={
            <ProtectedRoute allowedPermissions={['org:write']}>
              <ManageDepartments />
            </ProtectedRoute>
          }
        />
        <Route
          path="users"
          element={
            <ProtectedRoute allowedPermissions={['user:read_core', 'user:read']}>
              <ManageUsers />
            </ProtectedRoute>
          }
        />
        <Route
          path="users/add"
          element={
            <ProtectedRoute allowedPermissions={['user:create']}>
              <AddUser />
            </ProtectedRoute>
          }
        />
        <Route
          path="shifts"
          element={
            <ProtectedRoute allowedPermissions={['shift:write']}>
              <ManageShifts />
            </ProtectedRoute>
          }
        />
        <Route
          path="schedules"
          element={
            <ProtectedRoute allowedPermissions={['schedule:assign']}>
              <ManageSchedules />
            </ProtectedRoute>
          }
        />
        <Route
          path="leaves"
          element={
            <ProtectedRoute allowedPermissions={['leave:read', 'leave:read_all', 'leave:approve', 'correction:approve']}>
              <ManageLeaves />
            </ProtectedRoute>
          }
        />
        <Route
          path="payroll"
          element={
            <ProtectedRoute allowedPermissions={['payroll:read_all', 'payroll:calculate', 'payroll:approve', 'payroll:sign_lock']}>
              <Payroll />
            </ProtectedRoute>
          }
        />
        <Route
          path="audit-logs"
          element={
            <ProtectedRoute allowedPermissions={['audit:read_tenant', 'audit:read_platform', 'audit:read']}>
              <AuditLogs />
            </ProtectedRoute>
          }
        />
        <Route
          path="metadata"
          element={
            <ProtectedRoute allowedPermissions={['system:config', 'role:assign', 'role:manage']}>
              <ManageMetadata />
            </ProtectedRoute>
          }
        />
      </Route>

      {/* Fallback */}
      <Route path="*" element={getDefaultRedirect()} />
    </Routes>
  );
}

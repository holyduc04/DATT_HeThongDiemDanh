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

export default function App() {
  const { isAuthenticated, mustChangePassword, hasAnyRole } = useAuth();

  const getDefaultRedirect = () => {
    if (!isAuthenticated) return <Navigate to="/login" replace />;
    if (mustChangePassword) return <Navigate to="/change-password" replace />;
    if (hasAnyRole(['ROLE_ADMIN', 'ROLE_EXECUTIVE', 'ROLE_MANAGER', 'ROLE_LINE_MANAGER', 'ROLE_HR_PAYROLL'])) {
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
          <ProtectedRoute allowedRoles={['ROLE_ADMIN', 'ROLE_EXECUTIVE', 'ROLE_MANAGER', 'ROLE_LINE_MANAGER', 'ROLE_HR_PAYROLL']}>
            <AdminLayout />
          </ProtectedRoute>
        }
      >
        <Route index element={<Navigate to="/admin/dashboard" replace />} />
        <Route path="dashboard" element={<AdminDashboard />} />
        <Route path="branches" element={<ManageBranches />} />
        <Route path="departments" element={<ManageDepartments />} />
        <Route path="users" element={<ManageUsers />} />
        <Route path="users/add" element={<AddUser />} />
        <Route path="shifts" element={<ManageShifts />} />
        <Route path="schedules" element={<ManageSchedules />} />
        <Route path="leaves" element={<ManageLeaves />} />
        <Route path="payroll" element={<Payroll />} />
        <Route path="audit-logs" element={<AuditLogs />} />
        <Route path="metadata" element={<ManageMetadata />} />
      </Route>

      {/* Fallback */}
      <Route path="*" element={getDefaultRedirect()} />
    </Routes>
  );
}

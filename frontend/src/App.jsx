import React from 'react';
import { Routes, Route, Navigate } from 'react-router-dom';
import { useAuth } from './context/AuthContext';

// Layouts
import { WorkspaceLayout } from './components/layout/WorkspaceLayout';
import { ProtectedRoute } from './components/common/ProtectedRoute';

// Auth Pages
import { Login } from './pages/auth/Login';
import { ForgotPassword } from './pages/auth/ForgotPassword';
import { ResetPassword } from './pages/auth/ResetPassword';
import { ChangePassword } from './pages/auth/ChangePassword';

import { getLandingPath } from './utils/navigation';
import { UI_ROUTES, getVisibleUiRoutes } from './config/roleUiMap';

const PORTALS = ['employee', 'manager', 'hr', 'payroll', 'executive', 'admin'];

export default function App() {
  const { isAuthenticated, mustChangePassword, permissions, role, roles } = useAuth();

  const getDefaultRedirect = () => {
    if (!isAuthenticated) return <Navigate to="/login" replace />;
    if (mustChangePassword) return <Navigate to="/change-password" replace />;
    return <Navigate to={getLandingPath(permissions, [role, ...roles])} replace />;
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

      {PORTALS.map((portal) => {
        const portalEntries = UI_ROUTES.filter((entry) => entry.portal === portal);
        const portalRoles = [...new Set(portalEntries.flatMap((entry) => entry.roles))];
        return <Route key={portal} path={`/${portal}`} element={<ProtectedRoute allowedRoles={portalRoles}><WorkspaceLayout /></ProtectedRoute>}>
          <Route index element={<Navigate to={getVisibleUiRoutes(permissions, [role, ...roles], portal)[0]?.path || getLandingPath(permissions, [role, ...roles])} replace />} />
          {portalEntries.map((entry) => {
            const Page = entry.component;
            return <Route key={entry.path} path={entry.slug} element={<ProtectedRoute allowedRoles={entry.roles} allowedPermissions={entry.permissions}><Page /></ProtectedRoute>} />;
          })}
        </Route>;
      })}

      {/* Fallback */}
      <Route path="*" element={getDefaultRedirect()} />
    </Routes>
  );
}

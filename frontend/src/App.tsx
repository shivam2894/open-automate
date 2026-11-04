import React from 'react';
import { BrowserRouter, Routes, Route, Navigate } from 'react-router-dom';
import { AuthProvider } from './context/AuthContext';
import { ProtectedRoute } from './components/auth/ProtectedRoute';
import { LoginPage } from './pages/LoginPage';
import { AppLayout } from './components/layout/AppLayout';
import { ProjectsListPage } from './pages/ProjectsListPage';
import { ProjectWorkspacePage } from './pages/ProjectWorkspacePage';
import { UsersManagementPage } from './pages/UsersManagementPage';
import { AdminProjectsPage } from './pages/AdminProjectsPage';
import { PersonalAccessTokensPage } from './pages/PersonalAccessTokensPage';
import { AdminAuditLogPage } from './pages/AdminAuditLogPage';
import { AdminMaintenancePage } from './pages/AdminMaintenancePage';
import { AdminLogExplorerPage } from './pages/AdminLogExplorerPage';
import { AdminMetricsPage } from './pages/AdminMetricsPage';
import { GridWorkersPage } from './pages/admin/GridWorkersPage';
import { GridQueuePage } from './pages/admin/GridQueuePage';
import { AdminRoute } from './components/auth/AdminRoute';

export const App: React.FC = () => {
  return (
    <BrowserRouter>
      <AuthProvider>
        <Routes>
          <Route path="/login" element={<LoginPage />} />
          <Route element={<ProtectedRoute />}>
            <Route path="/" element={<AppLayout />}>
              <Route index element={<ProjectsListPage />} />
              <Route path="workspace/:id" element={<ProjectWorkspacePage />} />
              <Route path="settings/tokens" element={<PersonalAccessTokensPage />} />
              <Route element={<AdminRoute />}>
                <Route path="admin/users" element={<UsersManagementPage />} />
                <Route path="admin/projects" element={<AdminProjectsPage />} />
                <Route path="admin/grid/workers" element={<GridWorkersPage />} />
                <Route path="admin/grid/queue" element={<GridQueuePage />} />
                <Route path="admin/audit" element={<AdminAuditLogPage />} />
                <Route path="admin/maintenance" element={<AdminMaintenancePage />} />
                <Route path="admin/logs" element={<AdminLogExplorerPage />} />
                <Route path="admin/metrics" element={<AdminMetricsPage />} />
              </Route>
              <Route path="*" element={<Navigate to="/" replace />} />
            </Route>
          </Route>
        </Routes>
      </AuthProvider>
    </BrowserRouter>
  );
};

export default App;

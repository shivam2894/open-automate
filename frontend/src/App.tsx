import React, { Suspense } from 'react';
import { BrowserRouter, Routes, Route, Navigate } from 'react-router-dom';
import { AuthProvider } from './context/AuthContext';
import { ToastProvider } from './context/ToastContext';
import { ProtectedRoute } from './components/auth/ProtectedRoute';
import { LoginPage } from './pages/LoginPage';
import { AppLayout } from './components/layout/AppLayout';
import { ProjectsListPage } from './pages/ProjectsListPage';
import { ProjectWorkspacePage } from './pages/ProjectWorkspacePage';
import { UsersManagementPage } from './pages/UsersManagementPage';
import { AdminProjectsPage } from './pages/AdminProjectsPage';
import { PersonalAccessTokensPage } from './pages/PersonalAccessTokensPage';
import { LocalAgentsPage } from './pages/LocalAgentsPage';
import { AdminAuditLogPage } from './pages/AdminAuditLogPage';
import { AdminMaintenancePage } from './pages/AdminMaintenancePage';
import { AdminLogExplorerPage } from './pages/AdminLogExplorerPage';
import { AdminMetricsPage } from './pages/AdminMetricsPage';
import { GridWorkersPage } from './pages/admin/GridWorkersPage';
import { GridQueuePage } from './pages/admin/GridQueuePage';
import { IncidentsPage } from './pages/admin/IncidentsPage';
import { DlqRecordsPage } from './pages/admin/DlqRecordsPage';
import { GrafanaConsolePage } from './pages/admin/GrafanaConsolePage';
import { RabbitMqConsolePage } from './pages/admin/RabbitMqConsolePage';
import { PortainerConsolePage } from './pages/admin/PortainerConsolePage';
import { LocalAgentErrorReportsPage } from './pages/admin/LocalAgentErrorReportsPage';
import { AdminRoute } from './components/auth/AdminRoute';
import { DevAdminRoute } from './components/auth/DevAdminRoute';

const ArchitectureGuidePage = React.lazy(() => import('./pages/admin/ArchitectureGuidePage'));
const FeatureExplorerPage = React.lazy(() => import('./pages/FeatureExplorerPage'));

export const App: React.FC = () => {
  return (
    <ToastProvider>
      <BrowserRouter>
        <AuthProvider>
        <Routes>
          <Route path="/login" element={<LoginPage />} />
          <Route element={<ProtectedRoute />}>
            <Route path="/" element={<AppLayout />}>
              <Route index element={<ProjectsListPage />} />
              <Route path="workspace/:id" element={<ProjectWorkspacePage />} />
              <Route path="settings/tokens" element={<PersonalAccessTokensPage />} />
              <Route path="settings/local-agents" element={<LocalAgentsPage />} />
              <Route
                path="feature-explorer"
                element={
                  <Suspense
                    fallback={
                      <div className="p-6 text-xs font-mono text-muted-foreground">
                        Loading Feature Explorer...
                      </div>
                    }
                  >
                    <FeatureExplorerPage />
                  </Suspense>
                }
              />
              <Route element={<AdminRoute />}>
                <Route path="admin/users" element={<UsersManagementPage />} />
                <Route path="admin/projects" element={<AdminProjectsPage />} />
                <Route path="admin/grid/workers" element={<GridWorkersPage />} />
                <Route path="admin/grid/queue" element={<GridQueuePage />} />
                <Route path="admin/audit" element={<AdminAuditLogPage />} />
                <Route path="admin/maintenance" element={<AdminMaintenancePage />} />
                <Route path="admin/local-agent-reports" element={<LocalAgentErrorReportsPage />} />
              </Route>
              <Route element={<DevAdminRoute />}>
                <Route path="admin/workers" element={<GridWorkersPage />} />
                <Route path="admin/queues" element={<GridQueuePage />} />
                <Route path="admin/logs" element={<AdminLogExplorerPage />} />
                <Route path="admin/metrics" element={<AdminMetricsPage />} />
                <Route path="admin/incidents" element={<IncidentsPage />} />
                <Route path="admin/dlq" element={<DlqRecordsPage />} />
                <Route path="admin/grafana" element={<GrafanaConsolePage />} />
                <Route path="admin/rabbitmq" element={<RabbitMqConsolePage />} />
                <Route path="admin/portainer" element={<PortainerConsolePage />} />
                <Route
                  path="admin/architecture"
                  element={
                    <Suspense
                      fallback={
                        <div className="p-6 text-xs font-mono text-muted-foreground">
                          Loading Architecture Guide...
                        </div>
                      }
                    >
                      <ArchitectureGuidePage />
                    </Suspense>
                  }
                />
              </Route>
              <Route path="*" element={<Navigate to="/" replace />} />
            </Route>
          </Route>
        </Routes>
        </AuthProvider>
      </BrowserRouter>
    </ToastProvider>
  );
};

export default App;

import React, { Suspense } from 'react';
import { BrowserRouter, Routes, Route, Navigate } from 'react-router-dom';
import { MotionConfig } from 'motion/react';
import { AuthProvider } from './context/AuthContext';
import { ThemeProvider } from './context/ThemeContext';
import { ToastProvider } from './context/ToastContext';
import { ProtectedRoute } from './components/auth/ProtectedRoute';
import { LoginPage } from './pages/LoginPage';
import { AppLayout } from './components/layout/AppLayout';
import { ProjectsListPage } from './pages/ProjectsListPage';
import { RootErrorBoundary } from './components/common/RootErrorBoundary';
import { AdminEmailSettingsPage } from './pages/admin/AdminEmailSettingsPage';
import { AdminRoute } from './components/auth/AdminRoute';
import { DevAdminRoute } from './components/auth/DevAdminRoute';

const ProjectWorkspacePage = React.lazy(() =>
  import('./pages/ProjectWorkspacePage').then((m) => ({ default: m.ProjectWorkspacePage }))
);
const UsersManagementPage = React.lazy(() =>
  import('./pages/UsersManagementPage').then((m) => ({ default: m.UsersManagementPage }))
);
const AdminProjectsPage = React.lazy(() =>
  import('./pages/AdminProjectsPage').then((m) => ({ default: m.AdminProjectsPage }))
);
const PersonalAccessTokensPage = React.lazy(() =>
  import('./pages/PersonalAccessTokensPage').then((m) => ({ default: m.PersonalAccessTokensPage }))
);
const LocalAgentsPage = React.lazy(() =>
  import('./pages/LocalAgentsPage').then((m) => ({ default: m.LocalAgentsPage }))
);
const AdminAuditLogPage = React.lazy(() =>
  import('./pages/AdminAuditLogPage').then((m) => ({ default: m.AdminAuditLogPage }))
);
const AdminMaintenancePage = React.lazy(() =>
  import('./pages/AdminMaintenancePage').then((m) => ({ default: m.AdminMaintenancePage }))
);
const AdminLogExplorerPage = React.lazy(() =>
  import('./pages/AdminLogExplorerPage').then((m) => ({ default: m.AdminLogExplorerPage }))
);
const AdminMetricsPage = React.lazy(() =>
  import('./pages/AdminMetricsPage').then((m) => ({ default: m.AdminMetricsPage }))
);
const GridWorkersPage = React.lazy(() =>
  import('./pages/admin/GridWorkersPage').then((m) => ({ default: m.GridWorkersPage }))
);
const GridQueuePage = React.lazy(() =>
  import('./pages/admin/GridQueuePage').then((m) => ({ default: m.GridQueuePage }))
);
const IncidentsPage = React.lazy(() => import('./pages/admin/IncidentsPage'));
const DlqRecordsPage = React.lazy(() => import('./pages/admin/DlqRecordsPage'));
const GrafanaConsolePage = React.lazy(() => import('./pages/admin/GrafanaConsolePage'));
const RabbitMqConsolePage = React.lazy(() => import('./pages/admin/RabbitMqConsolePage'));
const PortainerConsolePage = React.lazy(() => import('./pages/admin/PortainerConsolePage'));
const LocalAgentErrorReportsPage = React.lazy(() =>
  import('./pages/admin/LocalAgentErrorReportsPage').then((m) => ({ default: m.LocalAgentErrorReportsPage }))
);
const ArchitectureGuidePage = React.lazy(() => import('./pages/admin/ArchitectureGuidePage'));
const FeatureExplorerPage = React.lazy(() => import('./pages/FeatureExplorerPage'));

const RouteSuspense: React.FC<{ label?: string; children: React.ReactNode }> = ({
  label = 'Loading...',
  children,
}) => (
  <RootErrorBoundary>
    <Suspense
      fallback={
        <div className="p-6 text-xs font-mono text-muted-foreground">{label}</div>
      }
    >
      {children}
    </Suspense>
  </RootErrorBoundary>
);

export const App: React.FC = () => {
  return (
    <ThemeProvider>
    <MotionConfig reducedMotion="user">
    <ToastProvider>
      <BrowserRouter>
        <AuthProvider>
        <Routes>
          <Route path="/login" element={<LoginPage />} />
          <Route element={<ProtectedRoute />}>
            <Route path="/" element={<AppLayout />}>
              <Route index element={<ProjectsListPage />} />
              <Route path="workspace/:id" element={<RouteSuspense label="Loading Workspace..."><ProjectWorkspacePage /></RouteSuspense>} />
              <Route path="settings/tokens" element={<RouteSuspense label="Loading Access Tokens..."><PersonalAccessTokensPage /></RouteSuspense>} />
              <Route path="settings/local-agents" element={<RouteSuspense label="Loading Local Agents..."><LocalAgentsPage /></RouteSuspense>} />
              <Route
                path="feature-explorer"
                element={
                  <RouteSuspense label="Loading Feature Explorer...">
                    <FeatureExplorerPage />
                  </RouteSuspense>
                }
              />
              <Route element={<AdminRoute />}>
                <Route path="admin/users" element={<RouteSuspense label="Loading Users..."><UsersManagementPage /></RouteSuspense>} />
                <Route path="admin/projects" element={<RouteSuspense label="Loading Projects..."><AdminProjectsPage /></RouteSuspense>} />
                <Route path="admin/grid/workers" element={<RouteSuspense label="Loading Grid Workers..."><GridWorkersPage /></RouteSuspense>} />
                <Route path="admin/grid/queue" element={<RouteSuspense label="Loading Dispatch Queue..."><GridQueuePage /></RouteSuspense>} />
                <Route path="admin/audit" element={<RouteSuspense label="Loading Audit Logs..."><AdminAuditLogPage /></RouteSuspense>} />
                <Route path="admin/maintenance" element={<RouteSuspense label="Loading Maintenance..."><AdminMaintenancePage /></RouteSuspense>} />
                <Route path="admin/email-settings" element={<RouteSuspense label="Loading Email Settings..."><AdminEmailSettingsPage /></RouteSuspense>} />
              </Route>
              <Route element={<DevAdminRoute />}>
                <Route path="admin/local-agent-reports" element={<RouteSuspense label="Loading Local Agent Reports..."><LocalAgentErrorReportsPage /></RouteSuspense>} />
                <Route path="admin/workers" element={<RouteSuspense label="Loading Grid Workers..."><GridWorkersPage /></RouteSuspense>} />
                <Route path="admin/queues" element={<RouteSuspense label="Loading Dispatch Queue..."><GridQueuePage /></RouteSuspense>} />
                <Route path="admin/logs" element={<RouteSuspense label="Loading Log Explorer..."><AdminLogExplorerPage /></RouteSuspense>} />
                <Route path="admin/metrics" element={<RouteSuspense label="Loading System Metrics..."><AdminMetricsPage /></RouteSuspense>} />
                <Route path="admin/incidents" element={<RouteSuspense label="Loading Incidents..."><IncidentsPage /></RouteSuspense>} />
                <Route path="admin/dlq" element={<RouteSuspense label="Loading DLQ Records..."><DlqRecordsPage /></RouteSuspense>} />
                <Route path="admin/grafana" element={<RouteSuspense label="Loading Grafana..."><GrafanaConsolePage /></RouteSuspense>} />
                <Route path="admin/rabbitmq" element={<RouteSuspense label="Loading RabbitMQ..."><RabbitMqConsolePage /></RouteSuspense>} />
                <Route path="admin/portainer" element={<RouteSuspense label="Loading Portainer..."><PortainerConsolePage /></RouteSuspense>} />
                <Route
                  path="admin/architecture"
                  element={
                    <RouteSuspense label="Loading Architecture Guide...">
                      <ArchitectureGuidePage />
                    </RouteSuspense>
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
    </MotionConfig>
    </ThemeProvider>
  );
};

export default App;

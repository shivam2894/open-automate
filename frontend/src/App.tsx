import React, { Suspense } from 'react';
import { BrowserRouter, Routes, Route, Navigate } from 'react-router-dom';
import { MotionConfig } from 'motion/react';
import { AuthProvider, useAuth } from './context/AuthContext';
import { ThemeProvider } from './context/ThemeContext';
import { ToastProvider } from './context/ToastContext';
import { ProtectedRoute } from './components/auth/ProtectedRoute';
import { LoginPage } from './pages/LoginPage';
import { AppLayout } from './components/layout/AppLayout';
import { ProjectsListPage } from './pages/ProjectsListPage';
import { RootErrorBoundary } from './components/common/RootErrorBoundary';
import { AdminRoute } from './components/auth/AdminRoute';
import { DevAdminRoute } from './components/auth/DevAdminRoute';
import { Terminal } from 'lucide-react';

const LandingPage = React.lazy(() =>
  import('./features/landing/LandingPage').then((m) => ({ default: m.LandingPage }))
);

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

const RootEntryRoute: React.FC = () => {
  const { isAuthenticated, isLoading } = useAuth();

  if (isLoading) {
    return (
      <div className="h-screen w-screen flex flex-col items-center justify-center bg-[#0B1114] text-[#F3F7F6] font-sans space-y-4">
        <div className="w-12 h-12 rounded-2xl bg-gradient-to-br from-brand-400 to-brand-600 flex items-center justify-center text-slate-950 font-black shadow-lg shadow-brand-500/20 animate-pulse">
          <Terminal className="w-6 h-6" />
        </div>
        <div className="flex items-center gap-2 text-xs font-medium text-slate-400">
          <span className="w-3.5 h-3.5 border-2 border-brand-500/20 border-t-brand-400 rounded-full animate-spin" />
          <span>Verifying authentication session...</span>
        </div>
      </div>
    );
  }

  if (!isAuthenticated) {
    return (
      <RouteSuspense label="Loading OpenAutomate...">
        <LandingPage />
      </RouteSuspense>
    );
  }

  return (
    <ProtectedRoute>
      <AppLayout />
    </ProtectedRoute>
  );
};

export const App: React.FC = () => {
  return (
    <ThemeProvider>
    <MotionConfig reducedMotion="user">
    <ToastProvider>
      <BrowserRouter>
        <AuthProvider>
        <Routes>
          <Route path="/login" element={<LoginPage />} />
          <Route path="/" element={<RootEntryRoute />}>
            <Route index element={<ProjectsListPage />} />
          </Route>
          <Route element={<ProtectedRoute />}>
            <Route path="/" element={<AppLayout />}>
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

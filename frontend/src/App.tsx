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
              <Route element={<AdminRoute />}>
                <Route path="admin/users" element={<UsersManagementPage />} />
                <Route path="admin/projects" element={<AdminProjectsPage />} />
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

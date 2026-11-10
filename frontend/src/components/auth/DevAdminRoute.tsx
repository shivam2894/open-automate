import React from 'react';
import { Navigate, Outlet } from 'react-router-dom';
import { useAuth } from '../../context/AuthContext';

export const DevAdminRoute: React.FC<{ children?: React.ReactNode }> = ({ children }) => {
  const { user, isAuthenticated, isLoading } = useAuth();

  if (isLoading) {
    return null;
  }

  if (!isAuthenticated) {
    return <Navigate to="/login" replace />;
  }

  const isDevAdmin = user?.roles?.includes('ROLE_DEV_ADMIN');
  if (!isDevAdmin) {
    return <Navigate to="/" replace />;
  }

  return <>{children ? children : <Outlet />}</>;
};


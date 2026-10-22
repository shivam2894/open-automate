import React from 'react';
import { Navigate, useLocation, Outlet } from 'react-router-dom';
import { useAuth } from '../../context/AuthContext';
import { ChangePasswordModal } from './ChangePasswordModal';
import { Terminal } from 'lucide-react';

export const ProtectedRoute: React.FC<{ children?: React.ReactNode }> = ({ children }) => {
  const { isAuthenticated, isLoading, mustChangePassword } = useAuth();
  const location = useLocation();

  if (isLoading) {
    return (
      <div className="h-screen w-screen flex flex-col items-center justify-center bg-slate-950 text-slate-100 font-sans space-y-4">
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
    return <Navigate to="/login" state={{ from: location }} replace />;
  }

  if (mustChangePassword) {
    return <ChangePasswordModal isOpen={true} forceModal={true} />;
  }

  return <>{children ? children : <Outlet />}</>;
};

import React, { createContext, useContext, useState, useEffect, useCallback } from 'react';
import { api } from '../api/client';
import { UserSafeProfile, LoginPayload, ChangePasswordPayload } from '../types';

export interface AuthContextType {
  user: UserSafeProfile | null;
  isAuthenticated: boolean;
  isLoading: boolean;
  mustChangePassword: boolean;
  login: (payload: LoginPayload) => Promise<UserSafeProfile>;
  logout: () => Promise<void>;
  changePassword: (payload: ChangePasswordPayload) => Promise<void>;
  refreshSession: () => Promise<void>;
}

const AuthContext = createContext<AuthContextType | undefined>(undefined);

export const AuthProvider: React.FC<{ children: React.ReactNode }> = ({ children }) => {
  const [user, setUser] = useState<UserSafeProfile | null>(null);
  const [isLoading, setIsLoading] = useState<boolean>(true);

  const refreshSession = useCallback(async () => {
    try {
      // Ensure CSRF token is initialized
      try {
        await api.getCsrfToken();
      } catch {
        // CSRF priming failure is non-fatal
      }
      const currentUser = await api.getCurrentUser();
      setUser(currentUser);
    } catch (err) {
      setUser(null);
    } finally {
      setIsLoading(false);
    }
  }, []);

  useEffect(() => {
    refreshSession();
  }, [refreshSession]);

  const login = async (payload: LoginPayload): Promise<UserSafeProfile> => {
    // Prime CSRF token cookie before login
    try {
      await api.getCsrfToken();
    } catch {
      // CSRF priming failure is non-fatal
    }
    const loggedInUser = await api.login(payload);
    setUser(loggedInUser);
    return loggedInUser;
  };

  const logout = async (): Promise<void> => {
    try {
      await api.logout();
    } catch {
      // Even if network failure or already expired, clear local state
    } finally {
      setUser(null);
    }
  };

  const changePassword = async (payload: ChangePasswordPayload): Promise<void> => {
    await api.changePassword(payload);
    if (user) {
      setUser({ ...user, mustChangePassword: false });
    }
  };

  const value: AuthContextType = {
    user,
    isAuthenticated: !!user,
    isLoading,
    mustChangePassword: !!user?.mustChangePassword,
    login,
    logout,
    changePassword,
    refreshSession,
  };

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
};

export const useAuth = (): AuthContextType => {
  const context = useContext(AuthContext);
  if (!context) {
    return {
      user: null,
      isAuthenticated: false,
      isLoading: false,
      mustChangePassword: false,
      login: async () => ({} as UserSafeProfile),
      logout: async () => {},
      changePassword: async () => {},
      refreshSession: async () => {},
    };
  }
  return context;
};

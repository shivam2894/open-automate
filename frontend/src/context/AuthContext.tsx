import React, { createContext, useContext, useState, useEffect, useCallback, useMemo, useRef } from 'react';
import { api, registerUnauthorizedHandler, resetUnauthorizedNotification } from '../api/client';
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
  const userRef = useRef<UserSafeProfile | null>(null);
  const isLoggingOutRef = useRef<boolean>(false);

  useEffect(() => {
    userRef.current = user;
  }, [user]);

  useEffect(() => {
    return registerUnauthorizedHandler(() => {
      if (isLoggingOutRef.current || !userRef.current) {
        return;
      }
      userRef.current = null;
      setUser(null);
    });
  }, []);

  const refreshSession = useCallback(async () => {
    try {
      // Ensure CSRF token is initialized
      try {
        await api.getCsrfToken();
      } catch {
        // CSRF priming failure is non-fatal
      }
      const currentUser = await api.getCurrentUser();
      resetUnauthorizedNotification();
      userRef.current = currentUser;
      setUser(currentUser);
    } catch (err) {
      userRef.current = null;
      setUser(null);
    } finally {
      setIsLoading(false);
    }
  }, []);

  useEffect(() => {
    refreshSession();
  }, [refreshSession]);

  const login = useCallback(async (payload: LoginPayload): Promise<UserSafeProfile> => {
    // Prime CSRF token cookie before login
    try {
      await api.getCsrfToken();
    } catch {
      // CSRF priming failure is non-fatal
    }
    const loggedInUser = await api.login(payload);
    resetUnauthorizedNotification();
    userRef.current = loggedInUser;
    setUser(loggedInUser);
    return loggedInUser;
  }, []);

  const logout = useCallback(async (): Promise<void> => {
    isLoggingOutRef.current = true;
    try {
      await api.logout();
    } catch {
      // Even if network failure or already expired, clear local state
    } finally {
      userRef.current = null;
      setUser(null);
      isLoggingOutRef.current = false;
    }
  }, []);

  const changePassword = useCallback(async (payload: ChangePasswordPayload): Promise<void> => {
    await api.changePassword(payload);
    setUser((prev) => (prev ? { ...prev, mustChangePassword: false } : prev));
  }, []);

  const value = useMemo<AuthContextType>(
    () => ({
      user,
      isAuthenticated: !!user,
      isLoading,
      mustChangePassword: !!user?.mustChangePassword,
      login,
      logout,
      changePassword,
      refreshSession,
    }),
    [user, isLoading, login, logout, changePassword, refreshSession]
  );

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

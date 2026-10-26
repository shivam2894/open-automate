import React, { useState, useEffect } from 'react';
import { useNavigate, useLocation } from 'react-router-dom';
import { useAuth } from '../context/AuthContext';
import { ApiClientError } from '../api/client';
import { LoginPage as LovableLoginPage } from '../components/login/LoginPage';
import type { LoginFormValues } from '../components/login/LoginForm';

export const LoginPage: React.FC = () => {
  const navigate = useNavigate();
  const location = useLocation();
  const { login, isAuthenticated } = useAuth();

  const [isSubmitting, setIsSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);

  // Determine safe internal return destination (strict open-redirect defense)
  const rawFrom = (location.state as { from?: { pathname?: string } })?.from?.pathname || '/';
  const from = (rawFrom.startsWith('/') && !rawFrom.startsWith('//')) ? rawFrom : '/';

  useEffect(() => {
    if (isAuthenticated) {
      navigate(from, { replace: true });
    }
  }, [isAuthenticated, navigate, from]);

  const handleSubmit = async (values: LoginFormValues) => {
    setError(null);
    setIsSubmitting(true);
    try {
      await login({ email: values.email.trim(), password: values.password });
      navigate(from, { replace: true });
    } catch (err) {
      if (err instanceof ApiClientError) {
        setError(err.message || 'Invalid email or password.');
      } else {
        setError('Unable to connect to the authentication server. Please try again.');
      }
    } finally {
      setIsSubmitting(false);
    }
  };

  return (
    <LovableLoginPage
      formProps={{
        onSubmit: handleSubmit,
        isLoading: isSubmitting,
        error: error,
      }}
    />
  );
};

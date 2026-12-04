import { describe, it, expect, beforeEach } from 'vitest';
import { render, screen, fireEvent } from '@testing-library/react';
import React from 'react';
import { RabbitMqConsolePage } from '../pages/admin/RabbitMqConsolePage';

describe('RabbitMqConsolePage (Phase 08 RabbitMQ Management Console)', () => {
  beforeEach(() => {
    localStorage.clear();
  });

  it('renders header, embedded iframe, and clears legacy RabbitMQ credential keys without touching unrelated storage', () => {
    localStorage.setItem('rabbitmq.credentials', 'stale-legacy-value');
    localStorage.setItem('rabbitmq.auth-scheme', 'Basic');
    localStorage.setItem('unrelated.preference', 'keep-me');

    render(<RabbitMqConsolePage />);
    expect(screen.getByText('RabbitMQ Cluster Management')).toBeInTheDocument();
    expect(screen.getByText(/Cluster message broker operations/)).toBeInTheDocument();
    expect(screen.getByTitle('RabbitMQ Management Console')).toBeInTheDocument();
    expect(screen.getByText('Open Tab')).toHaveAttribute('href', '/rabbitmq/');

    expect(localStorage.getItem('rabbitmq.credentials')).toBeNull();
    expect(localStorage.getItem('rabbitmq.auth-scheme')).toBeNull();
    expect(localStorage.getItem('unrelated.preference')).toBe('keep-me');

    // Re-adding legacy keys and clicking Reload / Open Tab cleans them up without seeding
    localStorage.setItem('rabbitmq.credentials', 'stale-legacy-value');
    fireEvent.click(screen.getByText('Reload'));
    expect(localStorage.getItem('rabbitmq.credentials')).toBeNull();

    localStorage.setItem('rabbitmq.auth-scheme', 'Basic');
    fireEvent.click(screen.getByText('Open Tab'));
    expect(localStorage.getItem('rabbitmq.auth-scheme')).toBeNull();
  });

  it('toggles fullscreen mode', () => {
    render(<RabbitMqConsolePage />);
    const toggleBtn = screen.getByText('Fullscreen');
    fireEvent.click(toggleBtn);
    expect(screen.getByText('Exit Fullscreen')).toBeInTheDocument();
    fireEvent.click(screen.getByText('Exit Fullscreen'));
    expect(screen.getByText('Fullscreen')).toBeInTheDocument();
  });
});

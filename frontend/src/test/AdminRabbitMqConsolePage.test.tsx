import { describe, it, expect } from 'vitest';
import { render, screen, fireEvent } from '@testing-library/react';
import React from 'react';
import { RabbitMqConsolePage } from '../pages/admin/RabbitMqConsolePage';

describe('RabbitMqConsolePage (Phase 08 RabbitMQ Management Console)', () => {
  it('renders header, security badge, and embedded iframe', () => {
    render(<RabbitMqConsolePage />);
    expect(screen.getByText('RabbitMQ Cluster Management')).toBeInTheDocument();
    expect(screen.getByText(/Cluster message broker operations/)).toBeInTheDocument();
    expect(screen.getByTitle('RabbitMQ Management Console')).toBeInTheDocument();
    expect(screen.getByText('Open Tab')).toHaveAttribute('href', '/rabbitmq/');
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

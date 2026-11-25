import { describe, it, expect } from 'vitest';
import { render, screen, fireEvent } from '@testing-library/react';
import React from 'react';
import { GrafanaConsolePage } from '../pages/admin/GrafanaConsolePage';

describe('GrafanaConsolePage (Phase 08 Grafana Operational Console)', () => {
  it('renders header, security pill, and embedded iframe', () => {
    render(<GrafanaConsolePage />);
    expect(screen.getByText('Grafana Operational Console')).toBeInTheDocument();
    expect(screen.getByText(/Real-time operational dashboards/)).toBeInTheDocument();
    expect(screen.getByTitle('Grafana Operational Console')).toBeInTheDocument();
  });

  it('toggles fullscreen mode', () => {
    render(<GrafanaConsolePage />);
    const toggleBtn = screen.getByText('Fullscreen');
    fireEvent.click(toggleBtn);
    expect(screen.getByText('Exit Fullscreen')).toBeInTheDocument();
    fireEvent.click(screen.getByText('Exit Fullscreen'));
    expect(screen.getByText('Fullscreen')).toBeInTheDocument();
  });
});

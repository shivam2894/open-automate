import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import React from 'react';
import { PortainerConsolePage } from '../pages/admin/PortainerConsolePage';

describe('PortainerConsolePage (Docker Fleet Management)', () => {
  beforeEach(() => {
    vi.stubGlobal(
      'fetch',
      vi.fn().mockResolvedValue({
        ok: true,
        json: async () => ({ jwt: 'mock-jwt-token' }),
      })
    );
  });

  it('renders header, description, and embedded iframe', async () => {
    render(<PortainerConsolePage />);
    expect(screen.getByText('Docker Fleet Management (Portainer)')).toBeInTheDocument();
    expect(
      screen.getByText(/Visual container orchestration & infrastructure operations/)
    ).toBeInTheDocument();

    await waitFor(() => {
      expect(screen.getByTitle('Portainer Docker Fleet Management')).toBeInTheDocument();
    });
  });

  it('toggles fullscreen mode', async () => {
    render(<PortainerConsolePage />);
    const toggleBtn = screen.getByText('Fullscreen');
    fireEvent.click(toggleBtn);
    expect(screen.getByText('Exit Fullscreen')).toBeInTheDocument();
    fireEvent.click(screen.getByText('Exit Fullscreen'));
    expect(screen.getByText('Fullscreen')).toBeInTheDocument();
  });
});

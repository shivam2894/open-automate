import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, fireEvent } from '@testing-library/react';
import React from 'react';
import { PortainerConsolePage } from '../pages/admin/PortainerConsolePage';

describe('PortainerConsolePage (Docker Fleet Management)', () => {
  let fetchMock: ReturnType<typeof vi.fn>;

  beforeEach(() => {
    fetchMock = vi.fn();
    vi.stubGlobal('fetch', fetchMock);
  });

  it('renders header, establishes server-side SSO session, and embeds iframe without credential literals', async () => {
    fetchMock.mockResolvedValue({ ok: true, status: 204 });
    render(<PortainerConsolePage />);
    expect(screen.getByText('Docker Fleet Management (Portainer)')).toBeInTheDocument();
    expect(
      screen.getByText(/Visual container orchestration & infrastructure operations/)
    ).toBeInTheDocument();

    const iframe = await screen.findByTitle('Portainer Docker Fleet Management');
    expect(iframe).toBeInTheDocument();
    expect(iframe).toHaveAttribute('src', '/portainer/#!/1/docker/containers');
    expect(screen.getByText('Open Tab')).toHaveAttribute('href', '/portainer/#!/1/docker/containers');

    expect(fetchMock).toHaveBeenCalledWith(
      '/api/v1/admin/portainer/session',
      expect.objectContaining({ method: 'POST', credentials: 'include' })
    );
    expect(fetchMock).not.toHaveBeenCalledWith('/portainer/api/auth', expect.anything());

    fireEvent.click(screen.getByText('Reload'));
    expect(fetchMock).toHaveBeenCalledTimes(2);
  });

  it('toggles fullscreen mode', () => {
    render(<PortainerConsolePage />);
    const toggleBtn = screen.getByText('Fullscreen');
    fireEvent.click(toggleBtn);
    expect(screen.getByText('Exit Fullscreen')).toBeInTheDocument();
    fireEvent.click(screen.getByText('Exit Fullscreen'));
    expect(screen.getByText('Fullscreen')).toBeInTheDocument();
  });
});

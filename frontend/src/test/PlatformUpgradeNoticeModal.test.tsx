import { describe, it, expect, beforeEach } from 'vitest';
import { render, screen, fireEvent } from '@testing-library/react';
import { PlatformUpgradeNoticeModal } from '../components/common/PlatformUpgradeNoticeModal';

describe('PlatformUpgradeNoticeModal', () => {
  beforeEach(() => {
    localStorage.clear();
  });

  it('shows the polite upgrade notice immediately after user logs in and persists acknowledgement', () => {
    render(<PlatformUpgradeNoticeModal userId="user-123" />);

    expect(screen.getByRole('dialog')).toBeInTheDocument();
    expect(screen.getByText('Platform Upgrade Notice')).toBeInTheDocument();
    expect(
      screen.getByText(/all previous projects, saved objects, and execution history have been cleared/i)
    ).toBeInTheDocument();

    fireEvent.click(screen.getByRole('button', { name: /I Understand, Continue/i }));
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(localStorage.getItem('oa_upgrade_notice_ack_locator_self_healing_v1_user-123')).toBe('1');
  });

  it('does not re-open once acknowledged by the same user', () => {
    localStorage.setItem('oa_upgrade_notice_ack_locator_self_healing_v1_user-123', '1');
    render(<PlatformUpgradeNoticeModal userId="user-123" />);
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
  });
});

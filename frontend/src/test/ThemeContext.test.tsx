import React from 'react';
import { describe, it, expect, beforeEach } from 'vitest';
import { render, screen, fireEvent } from '@testing-library/react';
import { ThemeProvider, useTheme } from '../context/ThemeContext';

const ThemeHarness: React.FC = () => {
  const { theme, resolvedTheme, setTheme, toggleTheme } = useTheme();
  return (
    <div>
      <span data-testid="theme-pref">{theme}</span>
      <span data-testid="theme-resolved">{resolvedTheme}</span>
      <button type="button" onClick={toggleTheme}>
        Toggle
      </button>
      <button type="button" onClick={() => setTheme('light')}>
        Light
      </button>
      <button type="button" onClick={() => setTheme('dark')}>
        Dark
      </button>
    </div>
  );
};

describe('ThemeProvider (Light / Dark / System)', () => {
  beforeEach(() => {
    window.localStorage.clear();
    document.documentElement.dataset.theme = 'dark';
  });

  it('defaults to dark mode and toggles cleanly between dark and light', () => {
    render(
      <ThemeProvider>
        <ThemeHarness />
      </ThemeProvider>
    );

    expect(screen.getByTestId('theme-pref').textContent).toBe('dark');
    expect(screen.getByTestId('theme-resolved').textContent).toBe('dark');
    expect(document.documentElement.dataset.theme).toBe('dark');

    fireEvent.click(screen.getByText('Toggle'));
    expect(screen.getByTestId('theme-pref').textContent).toBe('light');
    expect(screen.getByTestId('theme-resolved').textContent).toBe('light');
    expect(document.documentElement.dataset.theme).toBe('light');
    expect(window.localStorage.getItem('openautomate_theme')).toBe('light');

    fireEvent.click(screen.getByText('Dark'));
    expect(screen.getByTestId('theme-resolved').textContent).toBe('dark');
    expect(document.documentElement.dataset.theme).toBe('dark');
  });
});

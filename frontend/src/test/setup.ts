import '@testing-library/jest-dom';
import { afterEach } from 'vitest';
import { cleanup, configure } from '@testing-library/react';

configure({ asyncUtilTimeout: 10000 });

// Automatically cleanup after each test
afterEach(() => {
  cleanup();
});

/*
 * Registers DOM matchers and resets mounted components and session state after each test.
 */
import '@testing-library/jest-dom/vitest';
import { cleanup } from '@testing-library/react';
import { afterEach } from 'vitest';
import { clearSession } from '../utils/session.js';

afterEach(() => {
  cleanup();
  clearSession();
});

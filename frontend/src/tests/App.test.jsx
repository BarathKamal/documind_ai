/*
 * Verifies the authentication routes, protected workspace and document lifecycle UI.
 */
import { act, fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { AxiosError } from 'axios';
import { MemoryRouter } from 'react-router-dom';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import App from '../App.jsx';
import api from '../services/api.js';
import { readSession, saveSession } from '../utils/session.js';

const account = { token: 'synthetic-jwt', tokenType: 'Bearer', expiresIn: 3600,
  user: { id: 41, displayName: 'Asha', email: 'asha@example.test' } };
const originalAdapter = api.defaults.adapter;

// Create an Axios adapter response that follows the public REST contract.
function response(config, data, status = 200) {
  return { data, status, statusText: String(status), headers: {}, config };
}

// Reject HTTP errors exactly as the network adapter would.
function reject(config, status, data) {
  return Promise.reject(new AxiosError('Synthetic HTTP error', AxiosError.ERR_BAD_REQUEST, config, null,
    response(config, data, status)));
}

// Build a server pagination DTO for the requested slice.
function page(items, index = 0, totalElements = items.length) {
  return { items, page: index, size: 10, totalElements, totalPages: Math.ceil(totalElements / 10) };
}

// Create a representative document DTO with different lifecycle states.
function document(id, overrides = {}) {
  return { id, filename: 'policy-' + id + '.txt', mimeType: 'text/plain', sizeBytes: 2048,
    status: 'READY', deletionPending: false, chunkCount: 3, failureReason: null,
    createdAt: '2026-01-01T12:00:00Z', updatedAt: '2026-01-01T12:00:00Z', ...overrides };
}

// Mount the actual application router with an initial navigation path.
function renderApp(path = '/documents') {
  return render(<MemoryRouter initialEntries={[path]}><App /></MemoryRouter>);
}

beforeEach(() => {
  api.defaults.adapter = vi.fn(async (config) => {
    if (config.url === '/api/documents') return response(config, page([]));
    throw new Error('Unexpected synthetic request: ' + config.url);
  });
});

afterEach(() => {
  api.defaults.adapter = originalAdapter;
  vi.useRealTimers();
});

describe('authentication and shared layout', () => {
  it('redirects anonymous visitors to login without making a private request', async () => {
    renderApp('/documents');
    expect(await screen.findByRole('heading', { name: 'Sign in' })).toBeInTheDocument();
    expect(api.defaults.adapter).not.toHaveBeenCalled();
  });

  it('registers using the exact backend request, shows the workspace, and signs out', async () => {
    const user = userEvent.setup();
    api.defaults.adapter = vi.fn(async (config) => {
      if (config.url === '/api/auth/register') {
        expect(config.headers.get('Authorization')).toBeUndefined();
        expect(JSON.parse(config.data)).toEqual({ displayName: 'Asha', email: 'asha@example.test', password: 'good-password' });
        return response(config, account, 201);
      }
      expect(config.headers.get('Authorization')).toBe('Bearer synthetic-jwt');
      return response(config, page([]));
    });
    renderApp('/register');
    await user.type(screen.getByLabelText('Full name'), 'Asha');
    await user.type(screen.getByLabelText('Email address'), 'asha@example.test');
    await user.type(screen.getByLabelText('Password', { exact: true }), 'good-password');
    await user.click(screen.getByRole('button', { name: 'Create account' }));
    expect(await screen.findByRole('heading', { name: 'Documents', exact: true })).toBeInTheDocument();
    expect(await screen.findByText('No documents yet')).toBeInTheDocument();
    expect(screen.getByText('asha@example.test')).toBeInTheDocument();
    expect(readSession().user.id).toBe(41);
    await user.click(screen.getByRole('link', { name: 'Chat' }));
    expect(await screen.findByRole('heading', { name: 'Chat with your documents' })).toBeInTheDocument();
    expect(within(screen.getByRole('banner')).getByText('Chat')).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Sign out' }));
    expect(await screen.findByRole('heading', { name: 'Sign in' })).toBeInTheDocument();
    expect(readSession()).toBeNull();
  });

  it('validates inputs, exposes safe credential errors, and accepts a successful login', async () => {
    const user = userEvent.setup();
    let loginAttempts = 0;
    api.defaults.adapter = vi.fn(async (config) => {
      if (config.url === '/api/auth/login') {
        loginAttempts += 1;
        expect(config.headers.get('Authorization')).toBeUndefined();
        expect(JSON.parse(config.data).email).toBe('asha@example.test');
        if (loginAttempts === 1) return reject(config, 401, { code: 'INVALID_CREDENTIALS', message: 'Invalid email or password.' });
        return response(config, account);
      }
      return response(config, page([]));
    });
    renderApp('/login');
    await user.click(screen.getByRole('button', { name: 'Sign in' }));
    expect(screen.getByText('Enter a valid email address.')).toBeInTheDocument();
    expect(screen.getByText('Use 8–72 UTF-8 bytes.')).toBeInTheDocument();
    expect(loginAttempts).toBe(0);
    await user.type(screen.getByLabelText('Email address'), 'asha@example.test');
    await user.type(screen.getByLabelText('Password', { exact: true }), 'good-password');
    await user.click(screen.getByRole('button', { name: 'Sign in' }));
    expect(await screen.findByRole('alert')).toHaveTextContent('Invalid email or password.');
    expect(readSession()).toBeNull();
    await user.click(screen.getByRole('button', { name: 'Sign in' }));
    expect(await screen.findByRole('heading', { name: 'Documents', exact: true })).toBeInTheDocument();
  });

  it('clears the session when a protected API request receives 401', async () => {
    saveSession(account);
    api.defaults.adapter = vi.fn(async (config) => {
      expect(config.headers.get('Authorization')).toBe('Bearer synthetic-jwt');
      return reject(config, 401, { code: 'UNAUTHORIZED', message: 'Authentication required.' });
    });
    renderApp();
    expect(await screen.findByRole('heading', { name: 'Sign in' })).toBeInTheDocument();
    expect(readSession()).toBeNull();
  });

  it('expires an authenticated session automatically when its server lifetime ends', async () => {
    vi.useFakeTimers();
    saveSession({ ...account, expiresIn: 1 });
    renderApp();
    expect(screen.getByRole('heading', { name: 'Documents', exact: true })).toBeInTheDocument();
    await act(async () => vi.advanceTimersByTimeAsync(1100));
    expect(screen.getByRole('heading', { name: 'Sign in' })).toBeInTheDocument();
    expect(readSession()).toBeNull();
  });
});

describe('document dashboard', () => {
  beforeEach(() => saveSession(account));

  it('rejects unsupported, oversized and empty files before sending requests', async () => {
    const user = userEvent.setup({ applyAccept: false });
    renderApp();
    await screen.findByText('No documents yet');
    const chooser = screen.getByLabelText('Choose document file');
    await user.upload(chooser, new File(['x'], 'evil.exe', { type: 'application/octet-stream' }));
    expect(screen.getByRole('alert')).toHaveTextContent('Only PDF, DOCX and TXT');
    await user.upload(chooser, new File([], 'empty.txt', { type: 'text/plain' }));
    expect(screen.getByRole('alert')).toHaveTextContent('must not be empty');
    await user.upload(chooser, new File([new Uint8Array(10 * 1024 * 1024 + 1)], 'large.txt', { type: 'text/plain' }));
    expect(screen.getByRole('alert')).toHaveTextContent('at most 10 MB');
    expect(screen.getByRole('button', { name: 'Upload document' })).toBeDisabled();
    expect(api.defaults.adapter.mock.calls.some(([config]) => config.method === 'post')).toBe(false);
  });

  it('uploads a multipart file, polls processing status, confirms deletion, and clears the library', async () => {
    const user = userEvent.setup();
    let uploaded = null;
    let readsAfterUpload = 0;
    let deleteCalls = 0;
    api.defaults.adapter = vi.fn(async (config) => {
      expect(config.headers.get('Authorization')).toBe('Bearer synthetic-jwt');
      if (config.method === 'post') {
        const file = config.data.get('file');
        expect(file.name).toBe('leave.txt');
        uploaded = document(7, { filename: 'leave.txt', status: 'PROCESSING', chunkCount: 0 });
        return response(config, uploaded, 202);
      }
      if (config.method === 'delete') {
        expect(config.url).toBe('/api/documents/7');
        deleteCalls += 1;
        uploaded = null;
        return response(config, null, 204);
      }
      if (uploaded && ++readsAfterUpload >= 2) uploaded = { ...uploaded, status: 'READY', chunkCount: 2 };
      return response(config, page(uploaded ? [uploaded] : []));
    });
    renderApp();
    await screen.findByText('No documents yet');
    await user.upload(screen.getByLabelText('Choose document file'), new File(['annual leave'], 'leave.txt', { type: 'text/plain' }));
    await user.click(screen.getByRole('button', { name: 'Upload document' }));
    expect(await screen.findByText('Processing', { exact: true })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Delete leave.txt' })).toBeDisabled();
    expect(await screen.findByText('Ready', { exact: true }, { timeout: 5000 })).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Delete leave.txt' }));
    const dialog = screen.getByRole('dialog');
    expect(within(dialog).getByText('leave.txt')).toBeInTheDocument();
    await user.click(within(dialog).getByRole('button', { name: 'Cancel' }));
    expect(deleteCalls).toBe(0);
    await user.click(screen.getByRole('button', { name: 'Delete leave.txt' }));
    await user.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Delete document' }));
    expect(await screen.findByText('No documents yet')).toBeInTheDocument();
    expect(deleteCalls).toBe(1);
  }, 10_000);

  it('shows failed ingestion and deletion-pending states and supports a safe retry', async () => {
    const user = userEvent.setup();
    let item = document(8, { status: 'FAILED', failureReason: 'Document indexing failed.' });
    let attempts = 0;
    api.defaults.adapter = vi.fn(async (config) => {
      if (config.method === 'delete') {
        attempts += 1;
        if (attempts === 1) {
          item = { ...item, deletionPending: true };
          return reject(config, 503, { code: 'RAG_UNAVAILABLE', message: 'The document indexing service is unavailable.' });
        }
        item = null;
        return response(config, null, 204);
      }
      return response(config, page(item ? [item] : []));
    });
    renderApp();
    expect(await screen.findByText('Document indexing failed.')).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Delete policy-8.txt' }));
    await user.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Delete document' }));
    expect(await screen.findByRole('alert')).toHaveTextContent('indexing service is unavailable');
    expect(await screen.findByText('Deletion pending', { exact: true })).toBeInTheDocument();
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
    await user.click(screen.getByRole('button', { name: 'Retry deletion of policy-8.txt' }));
    await user.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Delete document' }));
    expect(await screen.findByText('No documents yet')).toBeInTheDocument();
    expect(attempts).toBe(2);
  });

  it('uses server pagination and recovers after the final item on a page is deleted', async () => {
    const user = userEvent.setup();
    let items = Array.from({ length: 11 }, (_, index) => document(index + 1));
    api.defaults.adapter = vi.fn(async (config) => {
      if (config.method === 'delete') {
        items = items.filter((item) => item.id !== 11);
        return response(config, null, 204);
      }
      const index = config.params.page;
      expect(config.params.size).toBe(10);
      return response(config, page(items.slice(index * 10, (index + 1) * 10), index, items.length));
    });
    renderApp();
    expect(await screen.findByText('Showing 1–10 of 11')).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Next' }));
    expect(await screen.findByText('Showing 11–11 of 11')).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Delete policy-11.txt' }));
    await user.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Delete document' }));
    expect(await screen.findByText('Showing 1–10 of 10')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Next' })).toBeDisabled();
  });

  it('recovers a failed document list request through refresh', async () => {
    const user = userEvent.setup();
    let calls = 0;
    api.defaults.adapter = vi.fn(async (config) => {
      if (++calls === 1) return reject(config, 503, { code: 'RAG_UNAVAILABLE', message: 'Service unavailable.' });
      return response(config, page([document(1)]));
    });
    renderApp();
    expect(await screen.findByRole('alert')).toHaveTextContent('Service unavailable.');
    await user.click(screen.getByRole('button', { name: 'Refresh' }));
    expect(await screen.findByText('policy-1.txt')).toBeInTheDocument();
  });
});

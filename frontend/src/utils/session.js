/*
 * Stores the current browser session and coordinates expiry across the API and auth context.
 */
const STORAGE_KEY = 'documind.session';
export const SESSION_EXPIRED_EVENT = 'documind:session-expired';

let temporarySession = null;

// Validate only the public authentication response fields needed by the browser.
function validSession(session) {
  return session && typeof session.token === 'string' && session.token.length > 0
    && Number.isFinite(session.expiresAt) && session.user && Number.isFinite(session.user.id)
    && session.user.id > 0 && typeof session.user.displayName === 'string'
    && typeof session.user.email === 'string';
}

// Read a persisted session without exposing credentials through error messages.
function storedSession() {
  try {
    const raw = sessionStorage.getItem(STORAGE_KEY);
    return raw ? JSON.parse(raw) : temporarySession;
  } catch {
    return temporarySession;
  }
}

// Return only a valid and unexpired browser session.
export function readSession() {
  const session = storedSession();
  if (validSession(session) && session.expiresAt > Date.now()) return session;
  clearSession();
  return null;
}

// Save the backend's bearer token with its server-provided lifetime.
export function saveSession(response) {
  if (!Number.isFinite(response?.expiresIn) || response.expiresIn <= 0
    || response.tokenType?.toLowerCase() !== 'bearer') {
    throw new Error('The authentication response was invalid.');
  }
  const session = { token: response.token, user: response.user, expiresAt: Date.now() + response.expiresIn * 1000 };
  if (!validSession(session)) throw new Error('The authentication response was invalid.');
  temporarySession = session;
  try {
    sessionStorage.setItem(STORAGE_KEY, JSON.stringify(session));
  } catch {
    // A restricted browser can retain the session in memory until the page closes.
  }
  return session;
}

// Remove session credentials from memory and browser storage.
export function clearSession() {
  temporarySession = null;
  try {
    sessionStorage.removeItem(STORAGE_KEY);
  } catch {
    // Nothing persisted in this browser.
  }
}

// Expire only the token that failed, so an older response cannot revoke a new login.
export function expireSession(token) {
  const current = storedSession();
  if (current && current.token !== token) return;
  clearSession();
  window.dispatchEvent(new CustomEvent(SESSION_EXPIRED_EVENT, { detail: token }));
}

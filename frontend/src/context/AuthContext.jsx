/*
 * Owns the authenticated session, account actions and automatic token expiry.
 */
import { createContext, useCallback, useEffect, useMemo, useState } from 'react';
import { loginAccount, registerAccount } from '../services/authService.js';
import { clearSession, expireSession, readSession, saveSession, SESSION_EXPIRED_EVENT } from '../utils/session.js';

export const AuthContext = createContext(null);

// Supply shared authentication state and actions to the application routes.
export function AuthProvider({ children }) {
  const [session, setSession] = useState(readSession);

  useEffect(() => {
    // Ignore any expiry notification for an older login.
    function onExpiry(event) {
      setSession((current) => current?.token === event.detail ? null : current);
    }
    window.addEventListener(SESSION_EXPIRED_EVENT, onExpiry);
    return () => window.removeEventListener(SESSION_EXPIRED_EVENT, onExpiry);
  }, []);

  useEffect(() => {
    if (!session) return undefined;
    let timer;
    // Schedule expiry using the server-provided duration, including long-lived sessions.
    function scheduleExpiry() {
      const remaining = session.expiresAt - Date.now();
      if (remaining <= 0) {
        expireSession(session.token);
        setSession((current) => current?.token === session.token ? null : current);
      } else {
        timer = setTimeout(scheduleExpiry, Math.min(remaining, 2_147_000_000));
      }
    }
    scheduleExpiry();
    return () => clearTimeout(timer);
  }, [session]);

  // Authenticate and retain the response only after the server accepts it.
  const login = useCallback(async (fields) => {
    const next = saveSession(await loginAccount(fields));
    setSession(next);
    return next.user;
  }, []);

  // Register and start the authenticated session using the same response contract.
  const register = useCallback(async (fields) => {
    const next = saveSession(await registerAccount(fields));
    setSession(next);
    return next.user;
  }, []);

  // End the browser session without storing a password or refreshing a token.
  const logout = useCallback(() => {
    clearSession();
    setSession(null);
  }, []);

  const value = useMemo(() => ({
    user: session?.user ?? null,
    isAuthenticated: Boolean(session),
    login,
    register,
    logout,
  }), [session, login, register, logout]);
  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

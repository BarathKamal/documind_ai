/*
 * Provides the shared authentication context to feature components and routes.
 */
import { useContext } from 'react';
import { AuthContext } from '../context/AuthContext.jsx';

// Read the current authentication state from its application provider.
export function useAuth() {
  const auth = useContext(AuthContext);
  if (!auth) throw new Error('useAuth requires AuthProvider.');
  return auth;
}

/*
 * Keeps sign-in and registration pages available only to unauthenticated visitors.
 */
import { Navigate, Outlet, useLocation } from 'react-router-dom';
import { useAuth } from '../hooks/useAuth.js';

// Validate a return path within this application.
function destination(from) {
  const path = from?.pathname;
  if (typeof path !== 'string' || !path.startsWith('/') || path.startsWith('//') || /^\/(login|register)(\/|$)/.test(path)) {
    return '/documents';
  }
  return path + (from.search || '') + (from.hash || '');
}

// Route successful authentication back to the requested workspace page.
export default function GuestRoute() {
  const { isAuthenticated } = useAuth();
  const location = useLocation();
  return isAuthenticated ? <Navigate to={destination(location.state?.from)} replace /> : <Outlet />;
}

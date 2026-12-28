/*
 * Shows the workspace breadcrumb, current authenticated owner and sign-out action.
 */
import { useAuth } from '../hooks/useAuth.js';

// Render the account area using only the authenticated user's public profile.
export default function Navbar({ section = 'Documents' }) {
  const { user, logout } = useAuth();
  const initial = user?.displayName?.trim().charAt(0).toUpperCase() || 'U';
  return (
    <header className="workspace-navbar">
      <div className="breadcrumb"><span>Workspace</span><span aria-hidden="true">/</span><strong>{section}</strong></div>
      <div className="account-area">
        <span className="account-avatar" aria-hidden="true">{initial}</span>
        <div className="account-name"><strong>{user.displayName}</strong><span>{user.email}</span></div>
        <button type="button" className="button button--outline logout-button" onClick={logout}>Sign out</button>
      </div>
    </header>
  );
}

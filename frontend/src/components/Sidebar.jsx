/*
 * Provides shared workspace navigation for the implemented document feature.
 */
import { NavLink } from 'react-router-dom';
import Brand from './Brand.jsx';

const DOCUMENT_ITEMS = [{ to: '/documents', label: 'Documents' }];

// Render only available feature routes from the shared navigation list.
export default function Sidebar({ items = DOCUMENT_ITEMS }) {
  return (
    <aside className="workspace-sidebar">
      <Brand compact />
      <nav className="workspace-nav" aria-label="Workspace">
        <p className="nav-caption">Workspace</p>
        {items.map((item) => (
          <NavLink key={item.to} to={item.to} className={({ isActive }) => 'nav-item' + (isActive ? ' nav-item--active' : '')}>
            <span className="nav-symbol nav-symbol--document" aria-hidden="true" /> {item.label}
          </NavLink>
        ))}
      </nav>
      <div className="sidebar-footer"><span className="private-indicator" /> Private workspace</div>
    </aside>
  );
}

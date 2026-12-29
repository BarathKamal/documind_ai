/*
 * Composes the reusable authenticated workspace shell and nested feature routes.
 */
import { Outlet, useLocation } from 'react-router-dom';
import Navbar from './Navbar.jsx';
import Sidebar from './Sidebar.jsx';

const WORKSPACE_ITEMS = [
  { to: '/documents', label: 'Documents' },
  { to: '/chat', label: 'Chat' },
];

// Render shared navigation around the current protected feature.
export default function WorkspaceLayout({ section = 'Documents', navItems = WORKSPACE_ITEMS }) {
  const { pathname } = useLocation();
  const activeSection = navItems.find((item) => item.to === pathname)?.label ?? section;
  return (
    <div className="workspace-layout">
      <Sidebar items={navItems} />
      <div className="workspace-main min-w-0">
        <Navbar section={activeSection} />
        <main className="workspace-content" id="workspace-content"><Outlet /></main>
      </div>
    </div>
  );
}

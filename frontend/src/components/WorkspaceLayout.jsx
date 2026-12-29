/*
 * Composes the reusable authenticated workspace shell and nested feature routes.
 */
import { Outlet } from 'react-router-dom';
import Navbar from './Navbar.jsx';
import Sidebar from './Sidebar.jsx';

const WORKSPACE_ITEMS = [
  { to: '/documents', label: 'Documents' },
  { to: '/chat', label: 'Chat' },
];

// Render shared navigation around the current protected feature.
export default function WorkspaceLayout({ section = 'Documents', navItems = WORKSPACE_ITEMS }) {
  return (
    <div className="workspace-layout">
      <Sidebar items={navItems} />
      <div className="workspace-main">
        <Navbar section={section} />
        <main className="workspace-content" id="workspace-content"><Outlet /></main>
      </div>
    </div>
  );
}

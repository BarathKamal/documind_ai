/*
 * Renders the shared DocuMind brand across the authentication and workspace surfaces.
 */
import { Link } from 'react-router-dom';

// Render a compact typographic brand linked to the document workspace.
export default function Brand({ compact = false }) {
  return (
    <Link className={'brand' + (compact ? ' brand--compact' : '')} to="/" aria-label="DocuMind home">
      <span className="brand-mark" aria-hidden="true">D</span>
      <span className="brand-name">DocuMind<span className="brand-dot">.</span></span>
    </Link>
  );
}

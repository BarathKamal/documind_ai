/*
 * Presents a consistent, accessible authentication layout.
 */
import Brand from './Brand.jsx';

// Frame registration and login forms with the product identity.
export default function AuthLayout({ children }) {
  return (
    <main className="auth-layout">
      <aside className="auth-aside">
        <Brand />
        <div className="auth-aside-content">
          <span className="auth-kicker">Private document workspace</span>
          <h2>Make your documents <span>easier to use.</span></h2>
          <p>Upload your files, manage their indexing status and discover answers grounded in your own documents.</p>
          <div className="auth-formats" aria-label="Supported file types">
            <span className="auth-format">PDF</span><span className="auth-format">DOCX</span><span className="auth-format">TXT</span>
          </div>
        </div>
        <p className="auth-aside-footer">Your documents are scoped to your account.</p>
      </aside>
      <section className="auth-content">
        <div className="auth-mobile-brand"><Brand /></div>
        {children}
      </section>
    </main>
  );
}

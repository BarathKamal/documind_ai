/* Defines the minimal React application shell for frontend foundation setup. */

export default function App() {
  /* Render the setup landing screen until feature tasks add application pages. */
  return (
    <main className="app-shell">
      <section className="welcome-card" aria-labelledby="welcome-title">
        <span className="brand-mark" aria-hidden="true">D</span>
        <p className="eyebrow">Your knowledge, connected</p>
        <h1 id="welcome-title">DocuMind</h1>
        <p className="welcome-copy">The frontend foundation is ready for the document and chat experience.</p>
      </section>
    </main>
  );
}

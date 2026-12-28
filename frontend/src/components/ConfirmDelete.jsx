/*
 * Confirms document deletion and keeps keyboard focus within the active dialog.
 */
import { useEffect, useId, useRef } from 'react';

// Prompt the document owner before sending the scoped deletion request.
export default function ConfirmDelete({ document, busy, onCancel, onConfirm }) {
  const title = useId();
  const description = useId();
  const cancelButton = useRef(null);
  const confirmButton = useRef(null);

  useEffect(() => {
    const previous = window.document.activeElement;
    cancelButton.current?.focus();
    return () => previous?.focus?.();
  }, []);

  // Support Escape and keep tab focus inside the confirmation until it closes.
  function onKeyDown(event) {
    if (event.key === 'Escape' && !busy) onCancel();
    if (event.key === 'Tab') {
      if (event.shiftKey && window.document.activeElement === cancelButton.current) {
        event.preventDefault();
        confirmButton.current?.focus();
      } else if (!event.shiftKey && window.document.activeElement === confirmButton.current) {
        event.preventDefault();
        cancelButton.current?.focus();
      }
    }
  }

  return (
    <div className="dialog-overlay" onKeyDown={onKeyDown}>
      <section className="confirm-dialog" role="dialog" aria-modal="true" aria-busy={busy} aria-labelledby={title} aria-describedby={description}>
        <h2 id={title}>{document.deletionPending ? 'Retry document deletion?' : 'Delete document?'}</h2>
        <p id={description}><strong>{document.filename}</strong> and its indexed document content will be removed from your library. This action cannot be undone.</p>
        <div className="dialog-actions">
          <button type="button" ref={cancelButton} className="button button--outline" onClick={onCancel} disabled={busy}>Cancel</button>
          <button type="button" ref={confirmButton} className="button button--danger" onClick={onConfirm} disabled={busy}>{busy ? 'Deleting…' : 'Delete document'}</button>
        </div>
      </section>
    </div>
  );
}

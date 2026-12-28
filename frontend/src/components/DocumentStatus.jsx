/*
 * Maps server lifecycle state to a visible document status and its failure details.
 */

// Derive the display state from the server, including pending deletion.
export default function DocumentStatus({ document }) {
  const status = document.deletionPending ? 'DELETION_PENDING' : document.status;
  const labels = {
    READY: ['Ready', 'ready'],
    PROCESSING: ['Processing', 'processing'],
    FAILED: ['Failed', 'failed'],
    DELETION_PENDING: ['Deletion pending', 'pending'],
  };
  const [label, variant] = labels[status] || ['Unknown', 'unknown'];
  return (
    <div className="document-status">
      <span className={'status-pill status-pill--' + variant}><span className="status-dot" aria-hidden="true" />{label}</span>
      {status === 'FAILED' && document.failureReason && <span className="status-detail">{document.failureReason}</span>}
    </div>
  );
}

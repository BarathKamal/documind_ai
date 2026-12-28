/*
 * Displays the owner's paginated documents and their server-provided indexing states.
 */
import DocumentStatus from './DocumentStatus.jsx';
import { fileExtension, formatDocumentDate, formatFileSize } from '../utils/formatDocument.js';

// Render the library, empty/loading/error states and pagination controls.
export default function DocumentList({ documents, onDelete, onRefresh, onPageChange }) {
  const { items, page, size, totalElements, totalPages, loading, error, deletingId, uploading } = documents;
  const busy = uploading || deletingId !== null;
  const first = totalElements ? page * size + 1 : 0;
  const last = Math.min(totalElements, page * size + items.length);
  return (
    <section className="panel library-panel" aria-labelledby="library-heading">
      <div className="panel-heading library-heading">
        <div><h2 id="library-heading">Your documents</h2><p>{totalElements} {totalElements === 1 ? 'document' : 'documents'} in your library</p></div>
        <button className="button button--outline" type="button" onClick={onRefresh} disabled={loading || busy}>Refresh</button>
      </div>
      {error && <div className="notice notice--error library-notice" role="alert">{error} <button type="button" className="text-button" onClick={onRefresh}>Try again</button></div>}
      {loading ? (
        <div className="library-state" role="status"><span className="loading-spinner" aria-hidden="true" /><p>Loading your documents…</p></div>
      ) : items.length === 0 ? (
        <div className="library-state">
          <span className="empty-file-icon" aria-hidden="true" />
          <h3>{error ? 'Documents unavailable' : 'No documents yet'}</h3>
          {!error && <p>Upload your first document to make it available for retrieval.</p>}
        </div>
      ) : (
        <div className="table-scroll" tabIndex={0} role="region" aria-label="Document list table">
          <table className="document-table" role="table">
            <thead role="rowgroup"><tr role="row"><th scope="col">Document</th><th scope="col">Size</th><th scope="col">Status</th><th scope="col">Chunks</th><th scope="col">Uploaded</th><th scope="col">Action</th></tr></thead>
            <tbody role="rowgroup">
              {items.map((document) => {
                const extension = fileExtension(document.filename);
                const processing = document.status === 'PROCESSING' && !document.deletionPending;
                return (
                  <tr key={document.id} role="row">
                    <td className="document-name-cell" role="cell"><div className="document-name"><span className={'file-type file-type--' + extension}>{extension.toUpperCase()}</span>
                      <div><strong title={document.filename}>{document.filename}</strong><span>{extension.toUpperCase()} document</span></div></div></td>
                    <td data-label="File size" role="cell">{formatFileSize(document.sizeBytes)}</td>
                    <td data-label="Status" role="cell"><DocumentStatus document={document} /></td>
                    <td data-label="Chunks" role="cell">{document.chunkCount}</td>
                    <td data-label="Uploaded" role="cell">{formatDocumentDate(document.createdAt)}</td>
                    <td className="document-action-cell" role="cell"><button type="button" className="text-button text-button--danger"
                      aria-label={(document.deletionPending ? 'Retry deletion of ' : 'Delete ') + document.filename}
                      title={processing ? 'Deletion is unavailable while the document is processing.' : undefined}
                      onClick={() => onDelete(document)} disabled={busy || processing}>
                      {deletingId === document.id ? 'Deleting…' : document.deletionPending ? 'Retry delete' : 'Delete'}
                    </button></td>
                  </tr>
                );
              })}
            </tbody>
          </table>
        </div>
      )}
      {totalElements > 0 && !loading && (
        <div className="pagination">
          <span>Showing {first}–{last} of {totalElements}</span>
          <div className="pagination-controls">
            <button type="button" className="button button--outline pagination-button" onClick={() => onPageChange(page - 1)} disabled={page === 0 || loading || busy}>Previous</button>
            <span>Page {page + 1} of {totalPages}</span>
            <button type="button" className="button button--outline pagination-button" onClick={() => onPageChange(page + 1)} disabled={page + 1 >= totalPages || loading || busy}>Next</button>
          </div>
        </div>
      )}
    </section>
  );
}

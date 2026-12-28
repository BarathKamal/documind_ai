/*
 * Composes the authenticated document upload and paginated library.
 */
import { useState } from 'react';
import { useDocuments } from '../hooks/useDocuments.js';
import DocumentUpload from '../components/DocumentUpload.jsx';
import DocumentList from '../components/DocumentList.jsx';
import ConfirmDelete from '../components/ConfirmDelete.jsx';

// Render document state and user-confirmed lifecycle actions.
export default function Dashboard() {
  const documents = useDocuments();
  const [notice, setNotice] = useState('');
  const [selected, setSelected] = useState(null);

  // Report upload acceptance without assuming the asynchronous index is ready.
  async function upload(file, progress) {
    setNotice('');
    const created = await documents.upload(file, progress);
    if (created) setNotice(created.filename + ' was accepted for indexing.');
    return created;
  }

  // Delete only the document the owner confirmed and display the result.
  async function confirmDeletion() {
    if (!selected || documents.deletingId !== null) return;
    setNotice('');
    const filename = selected.filename;
    const success = await documents.remove(selected.id);
    if (success) setNotice(filename + ' was deleted.');
    setSelected(null);
  }

  return (
    <div className="dashboard">
      <div className="dashboard-heading">
        <div><span className="section-kicker">Document workspace</span><h1>Documents</h1><p>Upload files and manage the documents available for retrieval.</p></div>
      </div>
      {notice && <div className="notice notice--success" role="status"><span aria-hidden="true">✓</span><span>{notice}</span><button type="button" className="text-button" onClick={() => setNotice('')} aria-label="Dismiss message">×</button></div>}
      {documents.actionError && <div className="notice notice--error" role="alert">{documents.actionError}</div>}
      <DocumentUpload onUpload={upload} uploading={documents.uploading} disabled={documents.deletingId !== null} />
      <DocumentList documents={documents} onDelete={setSelected} onRefresh={documents.refresh} onPageChange={documents.setPage} />
      {selected && <ConfirmDelete document={selected} busy={documents.deletingId !== null} onCancel={() => setSelected(null)} onConfirm={confirmDeletion} />}
    </div>
  );
}

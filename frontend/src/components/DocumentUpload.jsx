/*
 * Accepts one supported file, validates it and displays multipart upload progress.
 */
import { useId, useRef, useState } from 'react';
import { DOCUMENT_ACCEPT, validateDocument } from '../utils/validation.js';
import { fileExtension, formatFileSize } from '../utils/formatDocument.js';

// Render an accessible file chooser and optional drag-and-drop area.
export default function DocumentUpload({ onUpload, uploading, disabled }) {
  const inputId = useId();
  const inputRef = useRef(null);
  const [file, setFile] = useState(null);
  const [error, setError] = useState('');
  const [dragging, setDragging] = useState(false);
  const [progress, setProgress] = useState(null);

  // Validate one selected file and replace any previous selection.
  function selectFiles(files) {
    if (!files?.length || disabled || uploading) return;
    if (files.length !== 1) {
      setFile(null);
      setError('Please select one file at a time.');
      return;
    }
    const selected = files[0];
    const validationError = validateDocument(selected);
    setError(validationError || '');
    setFile(validationError ? null : selected);
    setProgress(null);
  }

  // Reset the file input so the same file can be selected again.
  function changeFile(event) {
    selectFiles(event.target.files);
    event.target.value = '';
  }

  // Prevent the browser from navigating to a dropped document.
  function dropFile(event) {
    event.preventDefault();
    setDragging(false);
    selectFiles(event.dataTransfer.files);
  }

  // Convert reported request progress into a bounded display percentage.
  function reportProgress(event) {
    const fraction = event.progress ?? (event.total ? event.loaded / event.total : null);
    setProgress(Number.isFinite(fraction) ? Math.min(100, Math.max(0, Math.round(fraction * 100))) : null);
  }

  // Submit one validated file, clearing selection only once the server accepts it.
  async function submit(event) {
    event.preventDefault();
    if (uploading || disabled) return;
    const problem = validateDocument(file);
    if (problem) {
      setError(problem);
      return;
    }
    setError('');
    setProgress(null);
    const created = await onUpload(file, reportProgress);
    if (created) {
      setFile(null);
      setProgress(null);
    }
  }

  // Clear the pending file without making a server-side request.
  function clearFile() {
    setFile(null);
    setError('');
    setProgress(null);
  }

  return (
    <section className="panel upload-panel" aria-labelledby="upload-heading">
      <div className="panel-heading"><div><h2 id="upload-heading">Upload a document</h2><p>PDF, DOCX or TXT files up to 10 MB.</p></div></div>
      <form onSubmit={submit} className="upload-form">
        <div className={'drop-zone' + (dragging ? ' drop-zone--active' : '') + (disabled ? ' drop-zone--disabled' : '')}
          onDragOver={(event) => { event.preventDefault(); if (!disabled && !uploading) setDragging(true); }}
          onDragLeave={() => setDragging(false)} onDrop={dropFile}>
          <input ref={inputRef} id={inputId} className="sr-only" type="file" accept={DOCUMENT_ACCEPT}
            onChange={changeFile} aria-label="Choose document file" tabIndex={-1} disabled={disabled || uploading} />
          <span className="upload-symbol" aria-hidden="true"><span>↑</span></span>
          <div className="drop-zone-copy"><strong>Drag and drop a file here</strong><span>or browse from your device</span></div>
          <button type="button" className="button button--outline choose-file-button" disabled={disabled || uploading}
            aria-controls={inputId} onClick={() => inputRef.current?.click()}>Choose file</button>
        </div>
        {error && <p className="field-error upload-error" role="alert">{error}</p>}
        {file && (
          <div className="selected-file">
            <span className={'file-type file-type--' + fileExtension(file.name)}>{fileExtension(file.name).toUpperCase()}</span>
            <div className="selected-file-description"><strong title={file.name}>{file.name}</strong><span>{formatFileSize(file.size)}</span></div>
            <button type="button" className="text-button" onClick={clearFile} disabled={uploading} aria-label="Remove selected file">Remove</button>
          </div>
        )}
        {uploading && <div className="upload-progress" role="status"><progress max={100} value={progress ?? undefined} aria-label="Upload progress" /><span>{progress === null ? 'Uploading…' : 'Uploading ' + progress + '%'}</span></div>}
        <div className="upload-actions">
          <p>Indexing begins after your upload is accepted.</p>
          <button type="submit" className="button button--primary" disabled={!file || uploading || disabled}>
            {uploading ? 'Uploading…' : 'Upload document'}
          </button>
        </div>
      </form>
    </section>
  );
}

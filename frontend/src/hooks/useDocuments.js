/*
 * Loads and refreshes the authenticated owner's server-paginated document list.
 */
import { useCallback, useEffect, useRef, useState } from 'react';
import { deleteDocument, listDocuments, uploadDocument } from '../services/documentService.js';
import { describeApiError } from '../utils/apiError.js';

const PAGE_SIZE = 10;
const POLL_INTERVAL = 2500;
const EMPTY_PAGE = { items: [], page: 0, size: PAGE_SIZE, totalElements: 0, totalPages: 0 };

// Expose document state and lifecycle actions for the dashboard and future features.
export function useDocuments() {
  const [page, setPage] = useState(0);
  const [data, setData] = useState(EMPTY_PAGE);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [actionError, setActionError] = useState('');
  const [uploading, setUploading] = useState(false);
  const [deletingId, setDeletingId] = useState(null);
  const requestRef = useRef(null);
  const activeRef = useRef(false);
  const mutationRef = useRef(false);

  useEffect(() => {
    activeRef.current = true;
    return () => {
      activeRef.current = false;
      requestRef.current?.abort();
    };
  }, []);

  // Load a page, cancel an obsolete request and ignore any late response.
  const loadPage = useCallback(async (index, silent = false) => {
    requestRef.current?.abort();
    const controller = new AbortController();
    requestRef.current = controller;
    if (!silent) setLoading(true);
    try {
      const result = await listDocuments(index, PAGE_SIZE, controller.signal);
      if (controller.signal.aborted || !activeRef.current || requestRef.current !== controller) return;
      const lastPage = Math.max(0, result.totalPages - 1);
      if (index > lastPage) {
        setPage(lastPage);
        return;
      }
      setData(result);
      setError('');
    } catch (failure) {
      if (!controller.signal.aborted && activeRef.current && requestRef.current === controller) {
        setError(describeApiError(failure, 'Unable to load your documents. Please try again.').message);
      }
    } finally {
      if (!controller.signal.aborted && activeRef.current && requestRef.current === controller) setLoading(false);
    }
  }, []);

  useEffect(() => {
    loadPage(page);
  }, [page, loadPage]);

  const hasProcessing = data.items.some((document) => document.status === 'PROCESSING');

  useEffect(() => {
    if (!loading && hasProcessing && !uploading && deletingId === null) {
      let stopped = false;
      let timer;
      // Schedule the next status check only after the preceding request finishes.
      async function poll() {
        await loadPage(page, true);
        if (!stopped) timer = setTimeout(poll, POLL_INTERVAL);
      }
      timer = setTimeout(poll, POLL_INTERVAL);
      return () => {
        stopped = true;
        clearTimeout(timer);
      };
    }
    return undefined;
  }, [page, loading, hasProcessing, uploading, deletingId, loadPage]);

  // Refresh the current page while preserving the existing rows during background updates.
  const refresh = useCallback(() => loadPage(page, true), [page, loadPage]);

  // Upload the original document and return to the most recent page after acceptance.
  const upload = useCallback(async (file, onUploadProgress) => {
    if (mutationRef.current) return null;
    mutationRef.current = true;
    setUploading(true);
    setActionError('');
    try {
      const created = await uploadDocument(file, onUploadProgress);
      if (!activeRef.current) return null;
      if (page === 0) await loadPage(0, true);
      else setPage(0);
      return created;
    } catch (failure) {
      if (activeRef.current) {
        setActionError(describeApiError(failure, 'Upload could not be completed. Please check your documents before retrying.').message);
        await loadPage(page, true);
      }
      return null;
    } finally {
      mutationRef.current = false;
      if (activeRef.current) setUploading(false);
    }
  }, [page, loadPage]);

  // Delete a document or retry pending deletion, then reload the server's current state.
  const remove = useCallback(async (documentId) => {
    if (mutationRef.current) return false;
    mutationRef.current = true;
    setDeletingId(documentId);
    setActionError('');
    let success = false;
    try {
      await deleteDocument(documentId);
      success = true;
    } catch (failure) {
      if (activeRef.current) {
        setActionError(describeApiError(failure, 'Unable to delete this document. Please retry.').message);
      }
    } finally {
      if (activeRef.current) await loadPage(page, true);
      mutationRef.current = false;
      if (activeRef.current) setDeletingId(null);
    }
    return success;
  }, [page, loadPage]);

  return {
    ...data, page, loading, error, actionError, uploading, deletingId, hasProcessing,
    setPage, refresh, upload, remove,
  };
}

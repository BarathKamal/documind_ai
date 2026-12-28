/*
 * Calls the Spring Boot document endpoints using the authenticated Axios client.
 */
import api from './api.js';

// Request one server-paginated document list.
export async function listDocuments(page = 0, size = 10, signal) {
  const { data } = await api.get('/api/documents', { params: { page, size }, signal });
  return data;
}

// Transfer the original file as multipart form data, allowing Axios to set its boundary.
export async function uploadDocument(file, onUploadProgress) {
  const form = new FormData();
  form.append('file', file);
  const { data } = await api.post('/api/documents', form, { timeout: 60_000, onUploadProgress });
  return data;
}

// Delete an owned document and its indexed vectors through Spring Boot.
export async function deleteDocument(documentId) {
  await api.delete('/api/documents/' + encodeURIComponent(documentId));
}

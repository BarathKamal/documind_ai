/*
 * Formats document metadata for the library without changing server identifiers.
 */

// Format a byte count using binary units, matching the 10 MB upload limit.
export function formatFileSize(bytes) {
  if (!Number.isFinite(bytes) || bytes < 0) return '—';
  if (bytes < 1024) return bytes + ' B';
  if (bytes < 1024 * 1024) return (bytes / 1024).toFixed(1) + ' KB';
  return (bytes / (1024 * 1024)).toFixed(1) + ' MB';
}

// Format an ISO timestamp in the user's local time zone.
export function formatDocumentDate(value) {
  if (!value) return '—';
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return '—';
  return new Intl.DateTimeFormat(undefined, { month: 'short', day: 'numeric', year: 'numeric' }).format(date);
}

// Return the visible supported extension used for a document badge.
export function fileExtension(filename) {
  const extension = filename?.split('.').pop()?.toLowerCase();
  return ['pdf', 'docx', 'txt'].includes(extension) ? extension : 'file';
}

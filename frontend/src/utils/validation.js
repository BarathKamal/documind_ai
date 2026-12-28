/*
 * Mirrors browser-visible authentication and document validation limits from Spring Boot.
 */
export const MAX_DOCUMENT_BYTES = 10 * 1024 * 1024;
export const DOCUMENT_ACCEPT = '.pdf,.docx,.txt';
const MIME_TYPES = {
  pdf: ['application/pdf'],
  docx: ['application/vnd.openxmlformats-officedocument.wordprocessingml.document', 'application/zip'],
  txt: ['text/plain'],
};

// Validate the exact browser account fields before sending them to Spring Boot.
export function validateAuthFields(fields, mode) {
  const errors = {};
  if (mode === 'register' && (!fields.displayName.trim() || fields.displayName.trim().length > 100)) {
    errors.displayName = 'Enter a name of 1–100 characters.';
  }
  const email = fields.email.trim();
  if (email.length > 254 || !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email)) {
    errors.email = 'Enter a valid email address.';
  }
  const passwordBytes = new TextEncoder().encode(fields.password).length;
  if (passwordBytes < 8 || passwordBytes > 72) errors.password = 'Use 8–72 UTF-8 bytes.';
  return errors;
}

// Check file size, extension and declared media type before a multipart upload.
export function validateDocument(file) {
  if (!file) return 'Choose a PDF, DOCX or TXT file.';
  if (file.size === 0) return 'The file must not be empty.';
  if (file.size > MAX_DOCUMENT_BYTES) return 'The file must be at most 10 MB.';
  const name = file.name.trim();
  const dot = name.lastIndexOf('.');
  if (dot <= 0 || name.length > 255) return 'Choose a file with a valid filename and extension.';
  const extension = name.slice(dot + 1).toLowerCase();
  if (!Object.hasOwn(MIME_TYPES, extension)) return 'Only PDF, DOCX and TXT files are supported.';
  const mediaType = (file.type || '').split(';', 1)[0].toLowerCase();
  if (mediaType && mediaType !== 'application/octet-stream' && !MIME_TYPES[extension].includes(mediaType)) {
    return 'The file type does not match its extension.';
  }
  return null;
}

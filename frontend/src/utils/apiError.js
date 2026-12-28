/*
 * Selects user-facing structured Spring Boot errors without exposing raw diagnostics.
 */

// Return the backend's safe validation message or a useful transport fallback.
export function describeApiError(error, fallback) {
  const body = error?.response?.data;
  if (body && typeof body.code === 'string' && typeof body.message === 'string' && body.message.trim()) {
    return { message: body.message, fieldErrors: body.fieldErrors || {} };
  }
  if (error?.code === 'ECONNABORTED' || error?.code === 'ETIMEDOUT') {
    return { message: 'The request timed out. Please check the connection and try again.', fieldErrors: {} };
  }
  if (error?.response?.status === 401) {
    return { message: 'Your sign-in could not be verified. Please try again.', fieldErrors: {} };
  }
  return { message: fallback, fieldErrors: {} };
}

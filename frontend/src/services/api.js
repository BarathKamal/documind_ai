/*
 * Shares the Axios client and bearer-token lifecycle for public Spring Boot requests.
 */
import axios from 'axios';
import { expireSession, readSession } from '../utils/session.js';

const api = axios.create({
  baseURL: import.meta.env.VITE_API_BASE_URL || '',
  headers: { Accept: 'application/json' },
  timeout: 30_000,
});

// Attach the current bearer token only to protected application requests.
api.interceptors.request.use((config) => {
  if (config.requiresAuth === false) return config;
  const session = readSession();
  if (session) config.headers.set('Authorization', 'Bearer ' + session.token);
  return config;
});

// Revoke the matching session when the backend rejects its credentials.
api.interceptors.response.use((response) => response, (error) => {
  if (error.response?.status === 401 && error.config?.requiresAuth !== false) {
    const authorization = error.config?.headers?.get?.('Authorization') || error.config?.headers?.Authorization;
    if (authorization?.startsWith('Bearer ')) expireSession(authorization.slice(7));
  }
  return Promise.reject(error);
});

export default api;

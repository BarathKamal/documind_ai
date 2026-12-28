/*
 * Calls the Spring Boot registration and login endpoints with public JSON requests.
 */
import api from './api.js';

// Register a new document owner.
export async function registerAccount(fields) {
  const { data } = await api.post('/api/auth/register', fields, { requiresAuth: false });
  return data;
}

// Authenticate an existing owner.
export async function loginAccount(fields) {
  const { data } = await api.post('/api/auth/login', fields, { requiresAuth: false });
  return data;
}

/* Creates the shared Axios client for browser requests to the Spring Boot API. */
import axios from 'axios';

const api = axios.create({
  baseURL: import.meta.env.VITE_API_BASE_URL || '',
  headers: { Accept: 'application/json' },
  timeout: 30_000,
});

export default api;

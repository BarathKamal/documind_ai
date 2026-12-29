# Frontend guidance

- Follow the React, JSX, Vite, and Axios stack in the project specification.
- The browser calls Spring Boot only. Never expose the internal RAG service or its token to frontend code.
- Use `VITE_API_BASE_URL` for the browser API base URL. During local development, `/api` is proxied to `VITE_BACKEND_PROXY_TARGET`.
- Add feature pages, contexts, hooks, services, and components when their assigned tasks are implemented.
- Keep API calls and session behavior consistent with the Spring Boot API contract.
- Add a multiline file comment at the top of each source file and a single-line comment above each function or method describing its purpose.
- Run `npm test` and `npm run build` before submitting frontend changes.


## Phase 8 shared frontend interfaces

- Abhinav's routes are `/login`, `/register`, `/documents` (with `/dashboard` redirecting to documents). Protected routes nest inside `ProtectedRoute` and `WorkspaceLayout`. Extend the navigation through `WorkspaceLayout`'s `navItems` and `section` props when adding available chat/history routes.
- Use `useAuth()` for the public user profile, authentication state, and sign-out. The shared `api.js` automatically attaches the current session's bearer token and expires matching sessions after a protected 401. Public auth requests use `requiresAuth: false`.
- Reuse `documentService.listDocuments(page, size, signal)` for server-paginated owned documents. Only READY, non-deletion-pending documents are eligible for chat selection. The dashboard uses `useDocuments()` to poll processing status, upload, delete, and synchronize pagination.
- The chat/history views, Docker/Nginx deployment and frontend CI are integrated. Tailwind CSS is compiled by the Vite plugin. Use Tailwind utilities in JSX and @apply in shared component styles, with the existing CSS design tokens and responsive styles. Tailwind Preflight is intentionally omitted because the app has its own base reset.

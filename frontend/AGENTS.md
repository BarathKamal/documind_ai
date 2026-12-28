# Frontend guidance

- Follow the React, JSX, Vite, and Axios stack in the project specification.
- The browser calls Spring Boot only. Never expose the internal RAG service or its token to frontend code.
- Use `VITE_API_BASE_URL` for the browser API base URL. During local development, `/api` is proxied to `VITE_BACKEND_PROXY_TARGET`.
- Add feature pages, contexts, hooks, services, and components when their assigned tasks are implemented.
- Keep API calls and session behavior consistent with the Spring Boot API contract.
- Add a multiline file comment at the top of each source file and a single-line comment above each function or method describing its purpose.
- Run `npm test` and `npm run build` before submitting frontend changes.

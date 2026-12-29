# DocuMind AI

DocuMind is a team-built knowledge assistant. Users upload PDF, DOCX, or TXT documents and ask questions about their own collection. Answers cite the source passages, and the assistant reports when it cannot find evidence.

## Architecture

- **React** provides sign-in, document management, chat, and conversation history. It calls the Spring Boot API.
- **Spring Boot** handles authentication, document ownership, and application data in MySQL. It calls FastAPI over an internal REST interface.
- **FastAPI** extracts and indexes document text in ChromaDB. Its Retriever and Answer agents find user-scoped evidence and produce cited answers.

## Live frontend

[Open DocuMind on Render](https://documind-frontend-eawc.onrender.com) — the deployed React interface for registration, sign-in, document management, and document-grounded chat. Render builds the static site from `frontend/` on the GitHub `main` branch. The interface is available now; account and document features require a publicly accessible Spring Boot API. Configure `VITE_API_BASE_URL` for that API and allow the Render site origin in backend CORS before using those features online.

## Development

The monorepo is organized around `backend/`, `frontend/`, and `rag-service/`. Each feature branch starts from `main` and returns through a reviewed pull request after checks pass.

### Run the local stack

1. Copy `.env.example` to `.env`. Set distinct local passwords for the application and MySQL root accounts, replace `RAG_SERVICE_TOKEN` with a long random value, and set `JWT_SECRET` to a randomly generated Base64-encoded key of at least 32 bytes. Generate a JWT key with `openssl rand -base64 32` or in PowerShell with `$key = New-Object byte[] 32; [Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($key); [Convert]::ToBase64String($key)`. Set your own OpenAI API key in `OPENAI_API_KEY` for question answering. Keep generated values local.
2. With Docker running, start the frontend, backend, MySQL, RAG service, and ChromaDB with `docker compose up --build -d`.
3. Check startup with `docker compose ps` and view logs using `docker compose logs -f frontend backend rag-service chroma`. The frontend listens on `http://127.0.0.1:3000` and the backend on `http://127.0.0.1:8080`; the RAG service listens on `http://127.0.0.1:8000` by default. Change `FRONTEND_PORT`, `BACKEND_PORT`, or `RAG_SERVICE_PORT` in `.env` to select different local ports. Registration and login are public; protected backend requests require a bearer token.

### Run the React frontend

For production-style local serving, open `http://127.0.0.1:3000` after `docker compose up --build -d`; Nginx serves the React app and proxies `/api` to Spring Boot. For Vite development, start the backend and RAG stack first. From `frontend/`, run `npm ci`, configure frontend variables in the root `.env` if needed, and start Vite with `npm run dev`. The development server proxies `/api` requests to `http://localhost:8080` by default.

The frontend compiles Tailwind CSS with the Vite plugin and retains its shared CSS theme. The `/login` and `/register` routes provide authentication and redirect to the protected `/documents` dashboard, where uploads, server-side pagination, indexing status and deletion are available. Use `npm test` and `npm run build` to verify frontend changes. The shared authentication context and API client are also available for the chat and history feature integration.

### Optional Langfuse tracing

Set `LANGFUSE_PUBLIC_KEY`, `LANGFUSE_SECRET_KEY` and the matching regional `LANGFUSE_BASE_URL` in the root `.env`, then restart the RAG service. With either key absent, Langfuse export is disabled. Traces show ingestion, vector deletion, retrieval, answer generation and grounding-check timings. The integration does not export raw questions, document text, prompts, answers, citation text or credentials. The existing `X-Request-ID` HTTP logging remains separate. Use a Langfuse project in the selected region and keep its secret key local.

### RAG service

The Python 3.11 service installs the full pinned runtime from `rag-service/requirements-ingestion.txt`, including the CPU embedding model dependencies. Compose connects FastAPI to ChromaDB at `chroma:8000` and supplies the internal service token and OpenAI settings. ChromaDB data persists in `chroma-data`; the MiniLM model downloads on first use and is cached in `embedding-model-cache`.

All four internal endpoints (`POST /ingest`, `DELETE /documents/{id}?userId=...`, `POST /query`, and `GET /health`) require the `X-Service-Token` header. A successful authenticated health request verifies the embedding model and ChromaDB readiness.

The query workflow uses scoped similarity retrieval, one contextual retrieval retry, a retrieval-only semantic cache, structured OpenAI answering, citation verification and an independent grounding self-check. The cache defaults to a 0.97 similarity threshold and 900-second expiry. The query-stage model deadline defaults to 25 seconds within Spring Boot's 30-second HTTP timeout.

To run Python tests locally with Python 3.11 and an isolated virtual environment, execute from `rag-service/`:

```sh
python -m pip install --index-url https://download.pytorch.org/whl/cpu torch==2.8.0
python -m pip install -r requirements-ingestion-dev.txt
python -m pytest -q
```

Set `DOCUMIND_RUN_NATIVE_TESTS=1` to include the real MiniLM, isolated HTTP ChromaDB and labeled retrieval evaluation. The RAG Service CI workflow also builds the Docker stack and verifies live Spring Boot document uploads and deletions against MySQL and ChromaDB. Provider tests use synthetic responses and do not consume OpenAI credits.

Use `docker compose down` to stop the services while retaining the MySQL and ChromaDB named volumes. Flyway manages the database schema. Future migrations go in `backend/src/main/resources/db/migration/`.

With Java 17 and Maven installed, run `mvn -B -ntp -f backend/pom.xml verify` to verify the backend build. Backend CI also starts the backend and database and checks that Spring Boot responds and Flyway creates its schema history in MySQL.

## Team

Mailaram Abhinav and Barath Kamal

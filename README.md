# DocuMind AI

DocuMind is a team-built knowledge assistant. Users upload PDF, DOCX, or TXT documents and ask questions about their own collection. Answers cite the source passages, and the assistant reports when it cannot find evidence.

## Architecture

- **React** provides sign-in, document management, chat, and conversation history. It calls the Spring Boot API.
- **Spring Boot** handles authentication, document ownership, and application data in MySQL. It calls FastAPI over an internal REST interface.
- **FastAPI** extracts and indexes document text in ChromaDB. Its Retriever and Answer agents find user-scoped evidence and produce cited answers.

## Development

The monorepo is organized around `backend/`, `frontend/`, and `rag-service/`. Each feature branch starts from `main` and returns through a reviewed pull request after checks pass.

### Run the local stack

1. Copy `.env.example` to `.env`. Set distinct local passwords for the application and MySQL root accounts, replace `RAG_SERVICE_TOKEN` with a long random value, and set `JWT_SECRET` to a randomly generated Base64-encoded key of at least 32 bytes. Generate a JWT key with `openssl rand -base64 32` or in PowerShell with `$key = New-Object byte[] 32; [Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($key); [Convert]::ToBase64String($key)`. Keep generated values local.
2. With Docker running, start the backend, MySQL, RAG service, and ChromaDB with `docker compose up --build -d`.
3. Check startup with `docker compose ps` and view logs using `docker compose logs -f backend rag-service chroma`. The backend listens on `http://127.0.0.1:8080`; the RAG service listens on `http://127.0.0.1:8000` by default. Change `BACKEND_PORT` or `RAG_SERVICE_PORT` in `.env` to select different local ports. Registration and login are public; protected backend requests require a bearer token.

### Run the frontend foundation

From `frontend/`, run `npm install`, configure frontend variables in the root `.env` if needed, and start Vite with `npm run dev`. The development server proxies `/api` requests to `http://localhost:8080` by default. Use `npm test` and `npm run build` to verify frontend changes.

The RAG service is a Python 3.11 FastAPI application built from `rag-service/`. Its dependencies are pinned in `rag-service/requirements.txt`. Compose connects it to ChromaDB at `chroma:8000` and provides the shared internal token through `RAG_SERVICE_TOKEN`. ChromaDB is not published to the host; its data persists in the `chroma-data` volume.

Use `docker compose down` to stop the services while retaining the MySQL and ChromaDB named volumes. Flyway manages the database schema. Future migrations go in `backend/src/main/resources/db/migration/`.

With Java 17 and Maven installed, run `mvn -B -ntp -f backend/pom.xml verify` to verify the backend build. Backend CI also starts the backend and database and checks that Spring Boot responds and Flyway creates its schema history in MySQL.

## Team

Mailaram Abhinav and Barath Kamal

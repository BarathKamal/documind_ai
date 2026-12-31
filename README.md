# DocuMind AI

DocuMind is a document-grounded knowledge assistant. Users can create an account, upload PDF, DOCX, or TXT files, and ask questions about their own documents. The application returns answers with source citations and reports when it cannot find relevant evidence.

**Live application:** [DocuMind on Render](https://documind-frontend-eawc.onrender.com)

## Features

- JWT-based registration and sign-in, with documents and conversations scoped to each user.
- Asynchronous document ingestion with `PROCESSING`, `READY`, and `FAILED` status.
- Document-grounded chat with source citations and saved conversation history.
- Owner-scoped document deletion that removes the original file and indexed vectors.
- Input, retrieval, system, and output guardrails; bounded retrieval retry and an optional semantic retrieval cache.
- Optional Langfuse tracing for RAG workflow timings.

## Architecture

```mermaid
flowchart TD
    U[User] --> R[React frontend<br/>Render]
    R -->|HTTPS REST API| S[Spring Boot backend<br/>AWS EC2]
    S -->|JWT authentication and ownership| M[(MySQL)]
    S -->|Store uploaded files| F[(Document storage)]
    S -->|Internal REST + service token| P[FastAPI RAG service]

    P -->|Load and split documents| E[Sentence Transformers<br/>embeddings]
    E --> C[(ChromaDB)]

    P -->|User-scoped retrieval| C
    P --> G[Input, retrieval, system<br/>and output guardrails]
    G --> A[Retriever Agent → Answer Agent]
    A -->|Grounded prompt| O[OpenAI model]
    O -->|Answer with citations| P
    P --> S
    S --> R
```

The browser calls the Spring Boot API. Spring Boot authenticates the user, enforces document ownership, stores application records in MySQL, and keeps original uploaded files in document storage. It calls the private FastAPI service to index or delete vectors and to answer questions. FastAPI stores document embeddings in ChromaDB and returns a grounded answer with citations. Chat uses HTTP requests; there is no WebSocket dependency.

### Application flow

1. **Register or sign in:** React sends credentials to Spring Boot. The backend stores or verifies the account in MySQL and returns a JWT. React sends that token on protected requests.
2. **Upload:** Spring Boot validates the file, stores the original, creates a `PROCESSING` document record, and returns `202 Accepted`. A background task sends the file and trusted user/document IDs to FastAPI. FastAPI extracts text, splits it into chunks, creates local Sentence Transformers embeddings, and writes them to ChromaDB. Spring Boot then marks the document `READY` or `FAILED`; the dashboard fetches its status.
3. **Ask a question:** Spring Boot checks the JWT, rate limit, ownership, and `READY` document IDs. It sends the question, allowed document IDs, and recent conversation context to FastAPI. The RAG workflow checks input, retrieves user-scoped evidence, verifies it, and uses the OpenAI model to produce a cited answer when relevant context exists. Spring Boot saves the exchange and citation snapshots in MySQL before returning the response.
4. **Review history:** React requests the user's conversation list or messages from Spring Boot. History and saved citations come from MySQL.
5. **Delete:** Spring Boot verifies ownership, marks deletion pending, asks FastAPI to remove that document's vectors, removes the original file, and deletes its database record. A document still being processed cannot be deleted until processing finishes.

## Technology stack

| Layer | Technologies | Responsibility |
| --- | --- | --- |
| Frontend | React, Vite, Tailwind CSS, Axios | Authentication screens, document dashboard, chat, and history |
| Public API | Java 17, Spring Boot, Spring Security, JWT, Spring Data JPA, Flyway | Authentication, ownership, application data, and orchestration |
| Application storage | MySQL, file storage | Users, documents, conversations, citations, and original files |
| RAG service | Python 3.11, FastAPI, Pydantic, LangChain | Ingestion and agent workflow |
| Retrieval | Sentence Transformers, ChromaDB | Local document embeddings and scoped vector search |
| Answering | OpenAI API | Grounded answer generation |

## API endpoints

The frontend uses the **Spring Boot public API**. Send `Authorization: Bearer <JWT>` for protected routes. Request and response bodies are JSON unless otherwise noted.

| Method | Endpoint | Purpose | Access |
| --- | --- | --- | --- |
| `POST` | `/api/auth/register` | Create an account and return an auth response | Public |
| `POST` | `/api/auth/login` | Sign in and return an auth response | Public |
| `POST` | `/api/documents` | Upload a file as `multipart/form-data` using the `file` field; returns `202 Accepted` | JWT |
| `GET` | `/api/documents?page=0&size=20` | List the user's documents with pagination and processing status | JWT |
| `DELETE` | `/api/documents/{id}` | Delete an owned document; returns `204 No Content` | JWT |
| `POST` | `/api/chat` | Submit a question and receive an answer with citations | JWT |
| `GET` | `/api/chat/history?page=0&size=20` | List the user's conversations | JWT |
| `GET` | `/api/chat/history?conversationId={id}&page=0&size=20` | Read messages in an owned conversation | JWT |

For `POST /api/chat`, send a `question` and, optionally, a `documentId` to restrict retrieval or a `conversationId` to continue an existing conversation. The response includes the answer, source citations, and grounding status. Document list and history endpoints default to page `0` and size `20` (maximum `100`).

Spring Boot alone calls the **internal FastAPI API** with `X-Service-Token`; these routes are not intended for browser use.

| Method | Endpoint | Purpose |
| --- | --- | --- |
| `POST` | `/ingest` | Index a multipart document using `file`, `userId`, `documentId`, and `filename` |
| `DELETE` | `/documents/{id}?userId={userId}` | Remove that user's document vectors |
| `POST` | `/query` | Retrieve scoped evidence and return an answer with citations |
| `GET` | `/health` | Check ChromaDB and embedding-model readiness |

## Deployment

The [React frontend](https://documind-frontend-eawc.onrender.com) is a Render static site built from `frontend/` on GitHub `main`. The Spring Boot backend runs on AWS EC2. The frontend's Render build uses `VITE_API_BASE_URL` to reach the backend over HTTPS; the current configured address is a Cloudflare `trycloudflare.com` tunnel. Tunnel addresses can change, so the Render variable and a new frontend deployment must be updated if that address changes. The backend permits the Render frontend origin through CORS.

MySQL, document storage, FastAPI, and ChromaDB run behind the application API. The browser does not connect directly to those services or to OpenAI. The deployed frontend has been exercised for login, document upload, and chat.

## Run locally

### Prerequisites

- Docker with Compose.
- An OpenAI API key for live answer generation.

1. Copy `.env.example` to `.env` at the repository root. Set distinct MySQL passwords, a long random `RAG_SERVICE_TOKEN`, a Base64-encoded `JWT_SECRET` containing at least 32 random bytes, and `OPENAI_API_KEY`. Keep `.env` local and out of Git.
2. Start the stack: `docker compose up --build -d`.
3. Check it: `docker compose ps` and `docker compose logs -f frontend backend rag-service chroma`.
4. Open `http://127.0.0.1:3000`. The backend listens on `http://127.0.0.1:8080` and FastAPI on `http://127.0.0.1:8000` by default. The local Nginx frontend proxies `/api` to Spring Boot.
5. Stop the stack with `docker compose down`. Named volumes retain MySQL data, ChromaDB data, uploaded files, and the embedding model cache.

For frontend development, run `npm ci` and `npm run dev` from `frontend/` after starting its backend dependencies. Vite proxies `/api` to `VITE_BACKEND_PROXY_TARGET` (default `http://localhost:8080`). `VITE_API_BASE_URL` sets the browser API origin for a separately hosted frontend.

The first RAG startup may download the local MiniLM embedding model. Flyway applies MySQL migrations from `backend/src/main/resources/db/migration/`.

## Tests and CI

| Component | Local command | Coverage |
| --- | --- | --- |
| Spring Boot | `mvn -B -ntp -f backend/pom.xml verify` | Backend unit and integration checks |
| React | `npm test` and `npm run build` from `frontend/` | UI tests and production build |
| FastAPI | `python -m pytest -q` from `rag-service/` after installing `requirements-ingestion-dev.txt` | Ingestion, retrieval, agents, APIs, and guardrails |

The RAG CI workflow also checks the Docker integration path across Spring Boot, FastAPI, MySQL, and ChromaDB. Set `DOCUMIND_RUN_NATIVE_TESTS=1` for optional real embedding and ChromaDB tests. Provider tests use synthetic responses and do not consume OpenAI credits.

## Optional observability

Set `LANGFUSE_PUBLIC_KEY`, `LANGFUSE_SECRET_KEY`, and the matching regional `LANGFUSE_BASE_URL` in the local environment to enable RAG tracing. Without both keys, export is disabled. Traces cover ingestion, deletion, retrieval, answer generation, and grounding checks without exporting raw questions, document text, prompts, answers, or credentials.

## Repository layout

| Path | Contents |
| --- | --- |
| `frontend/` | React application and UI tests |
| `backend/` | Spring Boot API, persistence, security, and migrations |
| `rag-service/` | FastAPI service, document indexing, agents, guardrails, and tests |
| `.github/workflows/` | Continuous integration workflows |
| `docker-compose.yml` | Local multi-service stack |

Development uses feature branches created from `main`; completed work returns through a reviewed pull request after required checks pass.

## Contributors

Mailaram Abhinav and Barath Kamal.

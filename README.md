# DocuMind AI

DocuMind is a team-built knowledge assistant. Users upload PDF, DOCX, or TXT documents and ask questions about their own collection. Answers cite the source passages, and the assistant reports when it cannot find evidence.

## Architecture

- **React** provides sign-in, document management, chat, and conversation history. It calls the Spring Boot API.
- **Spring Boot** handles authentication, document ownership, and application data in MySQL. It calls FastAPI over an internal REST interface.
- **FastAPI** extracts and indexes document text in ChromaDB. Its Retriever and Answer agents find user-scoped evidence and produce cited answers.

## Development

The monorepo is organized around `backend/`, `frontend/`, and `rag-service/`. Each feature branch starts from `main` and returns through a reviewed pull request after checks pass.

### Run the backend foundation

1. Copy `.env.example` to `.env`, set distinct local passwords for the application and MySQL root accounts, and set `JWT_SECRET` to a randomly generated Base64-encoded key of at least 32 bytes.
   Generate one with `openssl rand -base64 32` or in PowerShell with `$key = New-Object byte[] 32; [Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($key); [Convert]::ToBase64String($key)`. Keep the generated value local.
2. With Docker running, start the backend and database with `docker compose up --build -d`.
3. Run `docker compose logs -f backend` and wait for `Started DocuMindApplication`. The backend listens on `http://127.0.0.1:8080` unless you change `BACKEND_PORT`. Registration and login are public; protected requests require a bearer token.

Use `docker compose down` to stop the services and retain the MySQL data volume. Flyway manages the database schema. Future migrations go in `backend/src/main/resources/db/migration/`.

With Java 17 and Maven installed, run `mvn -B -ntp -f backend/pom.xml verify` to verify the backend build. Backend CI also starts the Compose stack and checks that Spring Boot responds and Flyway creates its schema history in MySQL.

## Team

Mailaram Abhinav and Bharat Kamal

# DocuMind AI

DocuMind is a team-built knowledge assistant. Users upload PDF, DOCX, or TXT documents and ask questions about their own collection. Answers cite the source passages, and the assistant reports when it cannot find evidence.

## Architecture

- **React** provides sign-in, document management, chat, and conversation history. It calls the Spring Boot API.
- **Spring Boot** handles authentication, document ownership, and application data in MySQL. It calls FastAPI over an internal REST interface.
- **FastAPI** extracts and indexes document text in ChromaDB. Its Retriever and Answer agents find user-scoped evidence and produce cited answers.

## Development

The monorepo is organized around `backend/`, `frontend/`, and `rag-service/`. Each feature branch starts from `main` and returns through a reviewed pull request after checks pass.

The backend and MySQL foundation is the first implementation phase. Setup commands will be added when that foundation lands.

## Team

Mailaram Abhinav and Bharat Kamal

# DocuMind RAG service

This service implements the Python side of DocuMind using Python 3.11, FastAPI, Pydantic, LangChain, OpenAI, Sentence Transformers and ChromaDB. Spring Boot is the public API, authenticates users and owns MySQL. Python is reached through the internal REST contract and owns vector operations.

## Package layout

Use these package boundaries and introduce Python modules when their assigned functionality is implemented. Empty directories are tracked with zero-byte `.gitkeep` files. Add `__init__.py` as needed when implementing Python packages.

| Package | Responsibility and planned modules |
| --- | --- |
| `app/` | Application entry point, environment-backed configuration and dependency wiring (`main.py`, `config.py`, `dependencies.py`). |
| `agents/` | Retriever Agent, Answer Agent and shared execution state (`retriever_agent.py`, `answer_agent.py`, `state.py`). |
| `tools/` | Retriever tools (`search_documents.py`, `list_documents.py`). |
| `prompts/` | Agent-specific prompt files (`retriever_prompt.txt`, `answer_prompt.txt`). |
| `workflows/` | Ingestion pipeline, two-agent orchestration and conditional routing (`ingestion_workflow.py`, `agent_workflow.py`, `routing.py`). |
| `models/` | Configured OpenAI model, Sentence Transformers embedding model and shared model-aware token budgeting (`llm.py`, `embeddings.py`, `token_limit.py`). |
| `memory/` | Bounded conversation context supplied by Spring Boot (`context_manager.py`). |
| `knowledge_base/` | Document loading, ingestion, chunking, scoped vector storage, retrieval and semantic caching (`document_loader.py`, `ingestion.py`, `chunking.py`, `vector_store.py`, `retriever.py`, `semantic_cache.py`). |
| `services/` | Business operation boundaries (`ingestion_service.py`, `query_service.py`, `document_service.py`) that delegate to workflows and knowledge-base operations. |
| `guardrails/` | Input, retrieval and output safety checks (`input_guardrail.py`, `retrieval_guardrail.py`, `output_guardrail.py`). |
| `evaluation/` | Evaluation cases, evaluators and quality metrics (`test_cases.json`, `evaluators.py`, `metrics.py`). |
| `observability/` | Safe logging, request tracing and runtime metrics (`logging.py`, `tracing.py`, `metrics.py`). |
| `routers/` | FastAPI HTTP routers for ingestion, document deletion, query and health (`ingestion.py`, `documents.py`, `query.py`, `health.py`). |
| `api/` | Shared transport middleware and internal service authentication (`middleware.py`). |
| `schemas/api/` | Pydantic HTTP request/response and error contracts (`ingestion.py`, `documents.py`, `query.py`, `health.py`, `errors.py`). |
| `schemas/internal/` | Pydantic domain and agent data contracts (`document_chunk.py`, `retrieval.py`, `answer.py`, `citation.py`, `cache.py`). |
| `exceptions/` | Domain-specific exceptions and their transport mappings (`document_exceptions.py`, `retrieval_exceptions.py`, `llm_exceptions.py`, `handlers.py`). |
| `utils/` | Small reusable helpers, validators and retry primitives (`helpers.py`, `validators.py`, `retry.py`). |
| `tests/` | Unit, integration and adversarial tests for each assigned feature, including ingestion, retrieval, cache, agents, tools, prompts, workflows, guardrails and APIs. |

Mount HTTP routers in `app/main.py`. Use `workflows/routing.py` for decisions inside the agentic workflow. Place HTTP and internal schemas in their respective `schemas/` subpackages, with model providers in `models/`. Keep exception definitions and exception mappings in `exceptions/`.

## Ownership

- Mailaram Abhinav owns document ingestion and deletion endpoints, the ingestion pipeline, embedding and vector-store operations, the Retriever Agent and its tools, input and retrieval guardrails, scoped retrieval tests, and the approved ChromaDB semantic cache planned for Phase 7.
- Bharat Kamal owns the query and health endpoints, OpenAI LLM configuration, the Answer Agent, agent orchestration, conversation context, output and system guardrails, assigned AI evaluation and query tests, and Python/ChromaDB deployment and CI.
- Coordinate shared configuration, dependencies, schema contracts, middleware, exception mappings, observability, token budgeting, reusable utilities and agent state before changing another feature's interfaces. Each owner implements and tests the portion needed for their assigned functionality.
- The Dockerfile installs the complete ingestion/runtime dependencies and copies all Python packages. The root Compose file remains the shared service configuration. For the Phase 5–7 completion checkpoint, Abhinav is authorized to integrate the remaining shared Python functionality, Docker packaging and RAG CI; subsequent feature ownership remains as allocated.

## Integration contracts

- Internal endpoints are `POST /ingest`, `DELETE /documents/{id}?userId=...`, `POST /query` and `GET /health`. Use the approved API contract for field names, statuses, response structures and validation. Internal calls use `X-Service-Token`.
- Spring Boot supplies the trusted user ID, allowed READY document IDs and bounded conversation history. Apply owner and document scope before vector matching or deletion. Preserve source metadata and stable chunk IDs.
- The Retriever Agent returns ranked evidence or an insufficient-context outcome. The orchestration invokes the Answer Agent only when relevant evidence is available. Validate returned citations against retrieved evidence and maintain the approved safe fallback responses.
- Semantic caching is an Abhinav Phase 7 extension. Coordinate the cache contract, user and authorized-document isolation, expiry, model configuration and invalidation after document changes. Coordinate answer-cache integration with the Answer Agent and orchestration owner if final answers are cached.
- Keep OpenAI model credentials, service tokens and other secrets in environment variables. Use bounded timeouts, token budgets, and eligible transient-failure retries within the overall request deadline. Preserve the Retriever Agent's at-most-one retrieval retry and the Spring Boot owner's rate-limit contract.
- Keep conversation history in MySQL via Spring Boot. Python receives bounded transient context. Treat retrieved document text as untrusted data and keep raw document text, prompts and credentials out of routine logs.

## Team Git workflow

1. Fetch and update `main` before creating a feature branch. Review relevant existing teammate changes and the current task allocation.
2. Use task-specific branches such as `feature/abhinav/document-ingestion` and `feature/barath/query-api`.
3. Use `[Abhinav]: Short task description` or `[Barath]: Short task description` commits as appropriate.
4. Run the relevant tests, push the branch and open a pull request against `main`. Include the implemented scope, test results, shared dependencies and AI assistance in the PR.
5. Review changes and merge after applicable GitHub checks pass. Preserve teammate functionality and coordinate shared dependencies.

When an assigned task depends on an unfinished component owned by the other team member, identify the dependency and coordinate with the owner before implementing the affected functionality. Record blocked work accurately and keep the API and package contracts aligned.

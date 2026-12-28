"""One process-wide embedding model and Chroma store shared by all API routes."""
from functools import lru_cache
from threading import RLock
import logging

from app.config import settings
from exceptions.document_exceptions import DependencyUnavailable
from exceptions.llm_exceptions import AnswerGenerationError

_logger = logging.getLogger(__name__)
_lock = RLock()


@lru_cache(maxsize=1)
def _vector_store():
    from knowledge_base.vector_store import ChromaVectorStore

    return ChromaVectorStore.connect(settings.chroma_host, settings.chroma_port,
                                     settings.chroma_collection, settings.embedding_model,
                                     settings.embedding_dimension)


@lru_cache(maxsize=1)
def _embedding_model():
    from models.embeddings import SentenceTransformerEmbeddings

    embeddings = SentenceTransformerEmbeddings(settings.embedding_model)
    if embeddings.dimension != settings.embedding_dimension:
        raise DependencyUnavailable()
    return embeddings


def _storage_components():
    return _embedding_model(), _vector_store()


def get_storage_components():
    # Lock initialization so concurrent first requests share the same model, store and scope locks.
    with _lock:
        try:
            return _storage_components()
        except DependencyUnavailable:
            raise
        except Exception as error:
            raise DependencyUnavailable() from error


def get_ingestion_service():
    from services.ingestion_service import IngestionService
    from workflows.ingestion_workflow import IngestionWorkflow

    embeddings, store = get_storage_components()
    return IngestionService(IngestionWorkflow(embeddings, settings.chunk_size, settings.chunk_overlap), store)


def get_document_service():
    from services.document_service import DocumentService

    # Deletion can proceed when the model is unavailable; it only needs ChromaDB.
    with _lock:
        return DocumentService(_vector_store())


@lru_cache(maxsize=1)
def _runtime_components():
    from agents.answer_agent import AnswerAgent
    from agents.query_rewriter import QueryRewriter
    from agents.retriever_agent import RetrieverAgent
    from knowledge_base.retriever import Retriever
    from models.llm import create_chat_model
    from schemas.internal.cache import CachePolicy
    from schemas.internal.retrieval import RetrievalPolicy
    from services.query_service import QueryService

    embeddings, store = get_storage_components()
    cache = None
    if settings.cache_enabled:
        try:
            cache = store.create_retrieval_cache(settings.cache_collection, CachePolicy(
                similarity_threshold=settings.cache_similarity_threshold, ttl_seconds=settings.cache_ttl_seconds))
        except Exception as error:
            _logger.warning("Semantic cache initialization failed: %s", type(error).__name__)
    retriever = Retriever(embeddings, store, RetrievalPolicy(top_k=settings.retrieval_top_k,
                                                            min_score=settings.retrieval_min_score), cache)
    model = create_chat_model()
    private_values = (settings.rag_service_token.get_secret_value(), settings.openai_api_key.get_secret_value())
    answerer = AnswerAgent(model, model_name=settings.openai_model,
                           input_token_limit=settings.max_input_tokens,
                           max_answer_characters=settings.max_answer_characters,
                           private_values=private_values)
    rewriter = QueryRewriter(model, settings.openai_model, settings.max_input_tokens)
    service = QueryService(RetrieverAgent(retriever), answerer, rewriter=rewriter,
                           timeout_seconds=settings.query_deadline_seconds)
    return embeddings, store, service


def get_runtime_components():
    with _lock:
        return _runtime_components()


def get_query_service():
    try:
        return get_runtime_components()[2]
    except (AnswerGenerationError, DependencyUnavailable):
        raise
    except Exception as error:
        raise AnswerGenerationError("The query service could not be initialized.") from error

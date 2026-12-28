"""Build and cache the shared retrieval and answer dependencies used by API routes."""

from functools import lru_cache

from app.config import settings
from exceptions.llm_exceptions import AnswerGenerationError


@lru_cache(maxsize=1)
def get_storage_components():
    """Create the process-wide embedding model and Chroma store once."""
    from knowledge_base.vector_store import ChromaVectorStore
    from models.embeddings import SentenceTransformerEmbeddings

    embeddings = SentenceTransformerEmbeddings(settings.embedding_model)
    vector_store = ChromaVectorStore.connect(
        settings.chroma_host,
        settings.chroma_port,
        settings.chroma_collection,
        settings.embedding_model,
        settings.embedding_dimension,
    )
    return embeddings, vector_store


@lru_cache(maxsize=1)
def get_runtime_components():
    """Create the process-wide model, Chroma store and scoped query service once."""
    from agents.answer_agent import AnswerAgent
    from agents.retriever_agent import RetrieverAgent
    from knowledge_base.retriever import Retriever
    from models.llm import create_chat_model
    from services.query_service import QueryService

    embeddings, vector_store = get_storage_components()
    retriever = Retriever(embeddings, vector_store)
    service = QueryService(RetrieverAgent(retriever), AnswerAgent(create_chat_model()))
    return embeddings, vector_store, service


def get_query_service():
    """Return the cached application query service for an endpoint invocation."""
    try:
        return get_runtime_components()[2]
    except AnswerGenerationError:
        raise
    except Exception as error:
        raise AnswerGenerationError("The query service could not be initialized.") from error

"""Environment-backed settings for the DocuMind RAG service."""
from pydantic import Field, SecretStr, field_validator, model_validator
from pydantic_settings import BaseSettings, SettingsConfigDict


class Settings(BaseSettings):
    model_config = SettingsConfigDict(env_prefix="DOCUMIND_", env_file=".env", env_file_encoding="utf-8", extra="ignore")

    rag_service_token: SecretStr
    chroma_host: str = "localhost"
    chroma_port: int = Field(default=8000, ge=1, le=65535)
    openai_api_key: SecretStr | None = None
    openai_model: str = "gpt-4.1-mini"
    openai_timeout_seconds: float = Field(default=20.0, gt=0)
    openai_max_retries: int = Field(default=1, ge=0, le=2)
    openai_max_output_tokens: int = Field(default=1200, ge=64, le=4000)
    query_deadline_seconds: float = Field(default=25.0, gt=0)
    max_input_tokens: int = Field(default=12000, ge=2048)
    max_answer_characters: int = Field(default=4000, ge=128, le=16000)
    embedding_model: str = "sentence-transformers/all-MiniLM-L6-v2"
    embedding_dimension: int = Field(default=384, gt=0)
    chroma_collection: str = "documind_chunks_v1"
    chunk_size: int = Field(default=500, ge=1)
    chunk_overlap: int = Field(default=50, ge=0)
    retrieval_top_k: int = Field(default=5, ge=1, le=50)
    retrieval_min_score: float = Field(default=0.35, gt=0, le=1)
    cache_enabled: bool = True
    cache_collection: str = "documind_retrieval_cache_v1"
    cache_similarity_threshold: float = Field(default=0.97, gt=0, le=1)
    cache_ttl_seconds: int = Field(default=900, ge=1, le=86400)

    @field_validator("rag_service_token")
    @classmethod
    def nonempty_token(cls, token: SecretStr) -> SecretStr:
        if not token.get_secret_value().strip():
            raise ValueError("The internal service token must not be blank.")
        return token

    @model_validator(mode="after")
    def valid_settings(self):
        if self.chunk_overlap >= self.chunk_size:
            raise ValueError("Chunk overlap must be smaller than chunk size.")
        if self.cache_collection == self.chroma_collection:
            raise ValueError("Cache and document collections must be distinct.")
        return self


settings = Settings()

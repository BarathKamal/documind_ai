"""Environment-backed settings for the DocuMind RAG service."""

from pydantic import SecretStr
from pydantic_settings import BaseSettings, SettingsConfigDict


class Settings(BaseSettings):
    """Runtime configuration supplied by the process environment."""

    model_config = SettingsConfigDict(
        env_prefix="DOCUMIND_",
        env_file=".env",
        env_file_encoding="utf-8",
        extra="ignore",
    )

    rag_service_token: SecretStr
    chroma_host: str = "localhost"
    chroma_port: int = 8000


settings = Settings()

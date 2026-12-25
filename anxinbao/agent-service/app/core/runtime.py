from uuid import UUID

from pydantic import BaseModel, Field
from sqlalchemy import text

from app.core.config import settings
from app.infra.database import AsyncSessionFactory

DEFAULT_EMBEDDING = "qwen3-embedding:0.6b"
DEFAULT_RERANK = "gte-rerank-v2"
MODEL_PATTERN = r"^[a-zA-Z0-9][a-zA-Z0-9._:-]{0,119}$"


class RuntimeSettings(BaseModel):
    """仅保存运行参数。模型凭证由服务端环境提供。"""

    chat_model: str = Field(default=settings.llm.chat_model, pattern=MODEL_PATTERN)
    embedding_model: str = Field(default=DEFAULT_EMBEDDING, pattern=MODEL_PATTERN)
    rerank_model: str | None = Field(default=DEFAULT_RERANK, pattern=MODEL_PATTERN)
    advisor_prompt: str = Field(default="", max_length=6000)
    candidate_tool: bool = True
    clause_tool: bool = True


async def prepare_runtime_schema():
    async with AsyncSessionFactory.begin() as session:
        await session.execute(text("""
            CREATE TABLE IF NOT EXISTS agent_config_versions (
              id UUID PRIMARY KEY, config JSONB NOT NULL, created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
            )
        """))
        await session.execute(text("""
            CREATE TABLE IF NOT EXISTS agent_config_state (
              singleton BOOLEAN PRIMARY KEY CHECK (singleton), version UUID REFERENCES agent_config_versions(id)
            )
        """))
        await session.execute(text("INSERT INTO agent_config_state VALUES (TRUE, NULL) ON CONFLICT DO NOTHING"))
        await session.execute(text("ALTER TABLE knowledge_releases ADD COLUMN IF NOT EXISTS embedding_model TEXT"))


async def active_runtime() -> tuple[UUID | None, RuntimeSettings]:
    async with AsyncSessionFactory() as session:
        row = (await session.execute(text("""
            SELECT v.id, v.config FROM agent_config_state s JOIN agent_config_versions v ON v.id = s.version
            WHERE s.singleton
        """))).first()
    return (row.id, RuntimeSettings.model_validate(row.config)) if row else (None, RuntimeSettings())

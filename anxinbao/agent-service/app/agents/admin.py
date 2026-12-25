from asyncio import TimeoutError, to_thread, wait_for
from typing import Literal
from uuid import UUID, uuid4

from fastapi import APIRouter, Depends, HTTPException
from langchain.chat_models import init_chat_model
from sqlalchemy import text

from app.core.config import settings
from app.core.runtime import RuntimeSettings, active_runtime
from app.infra.database import AsyncSessionFactory
from app.rag.admin import require_admin

router = APIRouter(prefix="/internal/agent-config", dependencies=[Depends(require_admin)], include_in_schema=False)


@router.get("")
async def read_config():
    version, config = await active_runtime()
    async with AsyncSessionFactory() as session:
        versions = (await session.execute(text("""
            SELECT id, created_at, config->>'chat_model' AS chat_model,
                   config->>'embedding_model' AS embedding_model, config->>'rerank_model' AS rerank_model
            FROM agent_config_versions ORDER BY created_at DESC, id DESC LIMIT 50
        """))).mappings().all()
    return {"version": version, "config": config, "versions": versions}


@router.post("/publish")
async def publish_config(config: RuntimeSettings):
    version = uuid4()
    async with AsyncSessionFactory.begin() as session:
        await session.execute(text("INSERT INTO agent_config_versions (id, config) VALUES (:id, CAST(:config AS jsonb))"),
                              {"id": version, "config": config.model_dump_json()})
        await session.execute(text("UPDATE agent_config_state SET version = :id WHERE singleton"), {"id": version})
    return {"version": version}


@router.post("/rollback/{version}")
async def rollback_config(version: str):
    try:
        selected = None if version == "default" else UUID(version)
    except ValueError as exc:
        raise HTTPException(404) from exc
    async with AsyncSessionFactory.begin() as session:
        if selected and not await session.scalar(text("SELECT id FROM agent_config_versions WHERE id = :id"), {"id": selected}):
            raise HTTPException(404)
        await session.execute(text("UPDATE agent_config_state SET version = :id WHERE singleton"), {"id": selected})
    return {"version": selected}


@router.post("/test/{kind}")
async def test_model(kind: Literal["chat", "embedding", "rerank"], config: RuntimeSettings):
    """用固定探测内容测试服务，返回状态，不返回凭证或服务端异常。"""
    try:
        if kind == "chat":
            model = init_chat_model(config.chat_model, model_provider="deepseek", api_key=settings.llm.api_key,
                                    timeout=10, max_retries=0, extra_body={"thinking": {"type": "disabled"}})
            reply = await wait_for(model.ainvoke("请回复 OK。"), timeout=12)
            return {"ok": bool(reply.text), "message": "聊天模型已响应" if reply.text else "聊天模型返回空内容"}
        if kind == "embedding":
            from app.rag import embedding_for
            vector = await wait_for(embedding_for(config.embedding_model).aembed_query("安心保连接测试"), timeout=12)
            return {"ok": bool(vector), "message": f"向量维度 {len(vector)}"}
        if not config.rerank_model:
            return {"ok": True, "message": "已关闭精排，使用基础混合检索"}
        async with AsyncSessionFactory() as session:
            release = (await session.execute(text("""
                SELECT collection, embedding_model FROM knowledge_releases ORDER BY product_id LIMIT 1
            """))).first()
        if release is None:
            return {"ok": False, "message": "至少发布一份条款后才能通过 Milvus 测试精排"}
        from app.rag import open_vector_store
        from app.rag.retriever import create_cross_encoder_ranker

        def probe():
            store = open_vector_store(release.collection, release.embedding_model)
            try:
                return store.similarity_search("保险条款", k=1, fetch_k=5, timeout=10,
                                               reranker=create_cross_encoder_ranker("保险条款", config.rerank_model))
            finally:
                store.client.close()

        results = await wait_for(to_thread(probe), timeout=15)
        return {"ok": bool(results), "message": "Milvus 精排已返回结果" if results else "没有可用于精排的切片"}
    except TimeoutError:
        return {"ok": False, "message": "模型服务响应超时"}
    except Exception:
        return {"ok": False, "message": "模型调用失败，请检查模型名称、服务和本地凭证"}

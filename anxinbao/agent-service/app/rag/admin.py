from asyncio import to_thread
from pathlib import Path
from tempfile import TemporaryDirectory
from types import SimpleNamespace
from uuid import UUID, uuid4
import json
import os

import httpx
from fastapi import APIRouter, BackgroundTasks, Depends, HTTPException, Request
from langchain_core.documents import Document
from pymilvus import MilvusClient
from sqlalchemy import text
from sqlalchemy.exc import IntegrityError

from app.core.config import APP_ROOT, settings
from app.core.logging import get_logger
from app.core.runtime import active_runtime
from app.infra.database import AsyncSessionFactory
from app.rag import open_vector_store
from app.rag.models import ParentChunk
from app.rag.pipeline import DocumentParseError, RAGPipeline

logger = get_logger(__name__)
MAX_PDF_BYTES = 20 * 1024 * 1024
MAX_MARKDOWN = 500_000
FIELDS = "id, product_id, filename, status, error, updated_at"
ACTIVE_RELEASE = """EXISTS (
    SELECT 1 FROM knowledge_releases r WHERE r.product_id = knowledge_jobs.product_id
    AND r.collection = 'insurance_release_' || replace(knowledge_jobs.attempt::text, '-', '')
) AS active"""


class ProductRemovedError(RuntimeError):
    """发布期间关联商品已被移除。"""


async def prepare_schema():
    """为现有安装补齐任务和版本表。"""
    async with AsyncSessionFactory.begin() as session:
        await session.execute(text("""
            CREATE TABLE IF NOT EXISTS knowledge_jobs (
                id UUID PRIMARY KEY, product_id BIGINT NOT NULL, filename TEXT NOT NULL,
                status TEXT NOT NULL, pdf BYTEA, preview JSONB, error TEXT, attempt UUID,
                updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
            )
        """))
        await session.execute(text("""
            CREATE TABLE IF NOT EXISTS knowledge_releases (
                product_id BIGINT PRIMARY KEY, collection TEXT NOT NULL
            )
        """))
        await session.execute(text("""
            CREATE UNIQUE INDEX IF NOT EXISTS knowledge_one_publication
              ON knowledge_jobs (product_id) WHERE status = 'publishing'
        """))
        await session.execute(text("""
            CREATE INDEX IF NOT EXISTS knowledge_jobs_updated ON knowledge_jobs (updated_at DESC)
        """))


async def require_admin(request: Request):
    """内部接口直连时也通过 Java 检查当前管理员会话。"""
    authorization = request.headers.get("authorization")
    if not authorization:
        raise HTTPException(401)
    url = os.getenv("ANXINBAO_ADMIN_CHECK_URL", "http://127.0.0.1:18082/api/v1/admin/session")
    try:
        async with httpx.AsyncClient(timeout=4, trust_env=False) as client:
            response = await client.get(url, headers={"Authorization": authorization})
    except httpx.HTTPError as exc:
        raise HTTPException(503) from exc
    if response.status_code != 204:
        raise HTTPException(response.status_code if response.status_code in (401, 403) else 503)


router = APIRouter(prefix="/internal/knowledge/jobs", dependencies=[Depends(require_admin)], include_in_schema=False)


@router.get("")
async def list_jobs():
    async with AsyncSessionFactory() as session:
        rows = await session.execute(text(f"SELECT {FIELDS}, {ACTIVE_RELEASE} FROM knowledge_jobs ORDER BY updated_at DESC LIMIT 100"))
        return [dict(row) for row in rows.mappings()]


@router.get("/{job_id}")
async def detail(job_id: UUID):
    async with AsyncSessionFactory() as session:
        row = (await session.execute(text(f"SELECT {FIELDS}, {ACTIVE_RELEASE}, preview FROM knowledge_jobs WHERE id = :id"),
                                     {"id": job_id})).mappings().first()
        if row is None:
            raise HTTPException(404)
        return dict(row)


def drop_release_collection(collection: str):
    client = MilvusClient(uri=settings.rag.milvus_url, timeout=5)
    try:
        if client.has_collection(collection):
            client.drop_collection(collection)
    finally:
        client.close()


@router.delete("/{job_id}", status_code=204)
async def delete_job(job_id: UUID):
    """删除上传任务和对应条款。仅在删除当前版本时清除商品的后台发布指针。"""
    collection = None
    async with AsyncSessionFactory.begin() as session:
        product_id = await session.scalar(text("SELECT product_id FROM knowledge_jobs WHERE id = :id"), {"id": job_id})
        if product_id is None:
            raise HTTPException(404)
        # 与发布统一按商品再任务的顺序加锁，避免删除时发布指针被并发改写。
        await session.scalar(text("SELECT id FROM products WHERE id = :id FOR NO KEY UPDATE"), {"id": product_id})
        job = (await session.execute(text("""
            SELECT status, attempt, preview->'parents' AS parents FROM knowledge_jobs WHERE id = :id FOR UPDATE
        """), {"id": job_id})).mappings().first()
        if job is None:
            raise HTTPException(404)
        if job["status"] in ("parsing", "publishing"):
            raise HTTPException(409)
        if job["attempt"] and job["status"] in ("published", "publish_failed"):
            collection = f"insurance_release_{job['attempt'].hex}"
            await session.execute(text("""
                DELETE FROM knowledge_releases WHERE product_id = :product AND collection = :collection
            """), {"product": product_id, "collection": collection})
        if job["status"] == "published" and job["parents"]:
            await session.execute(text("""
                DELETE FROM parent_chunks WHERE product_id = :product AND id = ANY(:ids)
            """), {"product": product_id, "ids": [UUID(parent["id"]) for parent in job["parents"]]})
        await session.execute(text("DELETE FROM knowledge_jobs WHERE id = :id"), {"id": job_id})
    # 先提交数据库变更，再清理独立集合。即使 Milvus 暂时不可用，顾问也不会再使用已删除的版本。
    if collection:
        try:
            await to_thread(drop_release_collection, collection)
        except Exception as exc:
            logger.warning("知识库向量集合清理失败", collection=collection, error_type=type(exc).__name__)


@router.post("")
async def upload(request: Request, product_id: int, filename: str):
    if product_id < 1 or len(filename) > 240 or not filename.lower().endswith(".pdf"):
        raise HTTPException(400)
    filename = filename.replace("\\", "/").rsplit("/", 1)[-1]
    buffer = bytearray()
    async for data in request.stream():
        if len(buffer) + len(data) > MAX_PDF_BYTES:
            raise HTTPException(413)
        buffer.extend(data)
    if not buffer.startswith(b"%PDF-"):
        raise HTTPException(400)
    async with AsyncSessionFactory.begin() as session:
        exists = await session.scalar(text("SELECT id FROM products WHERE id = :id AND status <> 'deleted' FOR SHARE"), {"id": product_id})
        if exists is None:
            raise HTTPException(404)
        row = await session.execute(text(f"""
            INSERT INTO knowledge_jobs (id, product_id, filename, status, pdf)
            VALUES (:id, :product, :filename, 'uploaded', :pdf) RETURNING {FIELDS}
        """), {"id": uuid4(), "product": product_id, "filename": filename, "pdf": bytes(buffer)})
        return dict(row.mappings().one())


def parse_pdf(pdf: bytes, product_id: int, filename: str):
    pipeline = RAGPipeline(None)
    try:
        with TemporaryDirectory(dir=APP_ROOT) as directory:
            path = Path(directory) / "document.pdf"
            path.write_bytes(pdf)
            markdown = pipeline.parse_file(path)
        if len(markdown) > MAX_MARKDOWN:
            raise DocumentParseError("整理后的 Markdown 超出预览大小限制，请拆分文档后上传。")
        parents, children = pipeline.chunk(markdown, SimpleNamespace(id=product_id, clause_name=filename))
        if not parents or not children:
            raise DocumentParseError("正文没有生成父子切片，请检查 PDF 是否包含可识别的文本。")
        return {"markdown": markdown,
                "parents": [{"id": str(p.id), "section_path": p.section_path, "content": p.content} for p in parents],
                "children": [{"parent_id": c.metadata["parent_id"], "content": c.page_content} for c in children]}
    finally:
        pipeline.close()


def write_vectors(collection: str, product_id: int, sources: list[dict], embedding_model: str):
    store = open_vector_store(collection, embedding_model)
    try:
        store.add_documents([Document(page_content=chunk["content"], metadata={
            "product_id": product_id, "parent_id": chunk["parent_id"],
        }) for chunk in sources])
        store.client.flush(collection_name=collection)
    finally:
        store.client.close()


async def run_job(job_id: UUID, attempt: UUID, action: str):
    try:
        async with AsyncSessionFactory() as session:
            job = (await session.execute(text("SELECT * FROM knowledge_jobs WHERE id = :id AND attempt = :attempt"),
                                         {"id": job_id, "attempt": attempt})).mappings().first()
        if job is None:
            return
        if action == "parse":
            preview = await to_thread(parse_pdf, job["pdf"], job["product_id"], job["filename"])
            async with AsyncSessionFactory.begin() as session:
                await session.execute(text("""
                    UPDATE knowledge_jobs SET status = 'ready', pdf = NULL, preview = CAST(:preview AS jsonb),
                      updated_at = CURRENT_TIMESTAMP WHERE id = :id AND attempt = :attempt
                """), {"id": job_id, "attempt": attempt, "preview": json.dumps(preview, ensure_ascii=False)})
        else:
            # 每次尝试用独立集合。向量写完后才在 PostgreSQL 同一事务提交父块和检索指针。
            collection = f"insurance_release_{attempt.hex}"
            _, config = await active_runtime()
            await to_thread(write_vectors, collection, job["product_id"], job["preview"]["children"], config.embedding_model)
            async with AsyncSessionFactory.begin() as session:
                # 发布提交时再次检查商品，防止向量写入期间商品被删除。
                product = await session.scalar(text("""
                    SELECT id FROM products WHERE id = :id AND status <> 'deleted' FOR SHARE
                """), {"id": job["product_id"]})
                if product is None:
                    raise ProductRemovedError
                result = await session.execute(text("""
                    UPDATE knowledge_jobs SET status = 'published', updated_at = CURRENT_TIMESTAMP
                      WHERE id = :id AND attempt = :attempt RETURNING id
                """), {"id": job_id, "attempt": attempt})
                if result.scalar_one_or_none() is None:
                    return
                session.add_all([ParentChunk(id=UUID(parent["id"]), product_id=job["product_id"],
                                             clause_name=job["filename"], section_path=parent["section_path"],
                                             content=parent["content"]) for parent in job["preview"]["parents"]])
                await session.execute(text("""
                    INSERT INTO knowledge_releases (product_id, collection, embedding_model)
                    VALUES (:product, :collection, :model) ON CONFLICT (product_id) DO UPDATE
                    SET collection = EXCLUDED.collection, embedding_model = EXCLUDED.embedding_model
                """), {"product": job["product_id"], "collection": collection, "model": config.embedding_model})
    except Exception as exc:
        logger.error(f"知识库任务 {job_id} {action} 失败 ({type(exc).__name__})")
        status = f"{action}_failed"
        error = "解析失败，请检查 PDF、MinerU 和模型服务后重试" if action == "parse" else "入库失败，请检查 Ollama 和 Milvus 后重试"
        if action == "parse" and isinstance(exc, DocumentParseError):
            error = str(exc)
        elif isinstance(exc, ProductRemovedError):
            error = "关联商品已删除，条款无法发布。"
        async with AsyncSessionFactory.begin() as session:
            await session.execute(text("""
                UPDATE knowledge_jobs SET status = :status, error = :error, updated_at = CURRENT_TIMESTAMP
                WHERE id = :id AND attempt = :attempt
            """), {"id": job_id, "attempt": attempt, "status": status, "error": error})


@router.post("/{job_id}/{action}")
async def start(job_id: UUID, action: str, background: BackgroundTasks):
    if action not in ("parse", "publish"):
        raise HTTPException(404)
    attempt = uuid4()
    running = "parsing" if action == "parse" else "publishing"
    initial = "uploaded" if action == "parse" else "ready"
    try:
        async with AsyncSessionFactory.begin() as session:
            # 恢复一小时前被中断的任务。清除尝试编号，旧线程即使返回也无法提交结果。
            await session.execute(text("""
                UPDATE knowledge_jobs SET status = CASE status WHEN 'parsing' THEN 'parse_failed' ELSE 'publish_failed' END,
                    attempt = NULL, error = '任务中断，请重试', updated_at = CURRENT_TIMESTAMP
                WHERE status IN ('parsing', 'publishing') AND updated_at < CURRENT_TIMESTAMP - INTERVAL '1 hour'
            """))
            result = await session.execute(text(f"""
                UPDATE knowledge_jobs SET status = :running, attempt = :attempt, error = NULL, updated_at = CURRENT_TIMESTAMP
                WHERE id = :id AND status IN (:initial, :failed)
                    AND EXISTS (SELECT 1 FROM products WHERE id = knowledge_jobs.product_id AND status <> 'deleted')
                RETURNING {FIELDS}
            """), {"running": running, "attempt": attempt, "id": job_id, "initial": initial, "failed": f"{action}_failed"})
            row = result.mappings().first()
            if row is None:
                raise HTTPException(409)
            job = dict(row)
    except IntegrityError as exc:
        raise HTTPException(409) from exc
    background.add_task(run_job, job_id, attempt, action)
    return job

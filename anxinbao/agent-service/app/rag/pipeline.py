from pathlib import Path
from uuid import uuid4

from httpx import HTTPStatusError
from mineru.exceptions import AuthError, NoAuthClientError, QuotaExceededError, TimeoutError as MinerUTimeout

from langchain.chat_models import init_chat_model
from langchain_core.documents import Document
from langchain_milvus import Milvus
from langchain_text_splitters import (
    MarkdownHeaderTextSplitter,
    RecursiveCharacterTextSplitter,
)
from mineru import MinerU

from app.core.config import APP_ROOT, settings
from app.infra.database import AsyncSessionFactory
from app.modules.product.models import Product
from app.rag.models import ParentChunk
from app.rag.repository import ParentChunkRepository
from app.core.logging import get_logger
logger = get_logger(__name__)


MARKDOWN_OPTIMIZATION_PROMPT = """
下面这份 Markdown 文档是从保险条款 PDF 解析得来，由于 PDF 中的各个小节是以表格形式存在，所以解析时出现错乱。你分析内容，帮我转为格式正确的 Markdown，特别是标题编号要正确。
- 标题等级要从 1 级标题开始，逐层增加，目录和文档名不计入标题等级。
- 输出结果中不要包含正文开始之前的部分。
- 输出结果只包含 Markdown 正文，不要解释或代码围栏。
- 不要修改保险条款。
""".strip()


class DocumentParseError(RuntimeError):
    """可直接展示给管理员的固定提示，避免日志和页面泄露服务响应。"""


class RAGPipeline:

    def __init__(self, vector_store: Milvus | None) -> None:
        self._vector_store = vector_store

        # 1.初始化文档解析工具
        self._mineru = MinerU(settings.rag.mineru_token)

        # 2.初始化文档切分工具
        self._markdown_splitter = MarkdownHeaderTextSplitter(
            headers_to_split_on=[
                ("#", "h1"),
                ("##", "h2"),
                ("###", "h3"),
                ("####", "h4"),
            ],
            strip_headers=True,
        )
        self._child_splitter = RecursiveCharacterTextSplitter(
            chunk_size=500,
            chunk_overlap=50,
            separators=["\n\n", "\n", "。", "；", ";", "，", ","],
            keep_separator="end",
        )
        logger.info("RAG Pipeline 初始化完成✅️")

    async def ingest(self, product: Product) -> None:
        # 1.解析并优化保险条款
        markdown = self._parse_and_optimize(product.clause_name)

        # 2.切分父块和子块
        parent_chunks, child_chunks = self.chunk(markdown, product)

        # 3.子块存入Milvus
        self._save_child_chunks(product.id, child_chunks)

        # 4.父块存入PostgreSQL
        await self._save_parent_chunks(product.id, parent_chunks)

    def _parse_and_optimize(self, clause_name: str) -> str:
        # 1.使用MinerU解析PDF
        file_path = Path(APP_ROOT / "data" / "raw" / "kb" / clause_name)
        return self.parse_file(file_path)

    def parse_file(self, file_path: Path) -> str:
        """复用课程链路解析指定的 PDF 并整理 Markdown。"""
        try:
            result = self._mineru.extract(str(file_path), timeout=300)
        except (AuthError, NoAuthClientError) as exc:
            raise DocumentParseError("MinerU 认证失败，请检查或更新 MINERU_TOKEN，重启 Python 后重试。") from exc
        except HTTPStatusError as exc:
            if exc.response.status_code in (401, 403):
                raise DocumentParseError("MinerU 拒绝请求，请检查 MINERU_TOKEN 是否有效且有解析权限，重启 Python 后重试。") from exc
            raise DocumentParseError("MinerU 请求失败，请检查服务和网络后重试。") from exc
        except QuotaExceededError as exc:
            raise DocumentParseError("MinerU 解析额度已用完，请恢复额度后重试。") from exc
        except MinerUTimeout as exc:
            raise DocumentParseError("MinerU 解析超时，请稍后重试。") from exc
        except Exception as exc:
            raise DocumentParseError("MinerU 提取正文失败，请检查 PDF 是否可正常打开且未加密。") from exc
        if not result.markdown or not result.markdown.strip():
            raise DocumentParseError("MinerU 没有提取到正文，请检查 PDF 是否包含可识别的内容。")

        # 先确认 MinerU 有输出，再调用模型整理标题和表格。
        try:
            model = init_chat_model(
                settings.llm.chat_model,
                api_key=settings.llm.api_key,
                extra_body={"thinking": {"type": "disabled"}},
                max_tokens=10000,
            )
            response = model.invoke([
                {"role": "system", "content": MARKDOWN_OPTIMIZATION_PROMPT},
                {"role": "user", "content": result.markdown},
            ])
        except Exception as exc:
            if getattr(exc, "status_code", None) in (401, 403):
                raise DocumentParseError("Markdown 整理模型认证失败，请检查聊天模型凭证和权限。") from exc
            raise DocumentParseError("Markdown 整理模型调用失败，请检查聊天模型配置和网络。") from exc
        if not isinstance(response.content, str) or not response.content.strip():
            raise DocumentParseError("Markdown 整理模型返回空正文，请检查 PDF 内容后重试。")
        return response.content

    def chunk(
        self,
        markdown: str,
        product: Product,
    ) -> tuple[list[ParentChunk], list[Document]]:
        # 1.按照Markdown标题切分父块
        sections = self._markdown_splitter.split_text(markdown)
        parent_chunks: list[ParentChunk] = []
        child_chunks: list[Document] = []

        # 2.遍历父块，继续切分子块
        for section in sections:
            section_path = list(section.metadata.values())
            parent = ParentChunk(
                id=uuid4(),
                product_id=product.id,
                clause_name=product.clause_name,
                section_path=section_path,
                content=section.page_content,
            )
            parent_chunks.append(parent)

            # 子块通过parent_id关联父块
            section.metadata = {
                "product_id": product.id,
                "parent_id": str(parent.id),
            }
            children = self._child_splitter.split_documents([section])

            # 把章节路径拼接到子块正文中，补充语义上下文
            section_header = "\n".join(section_path) + "\n"
            for child in children:
                child.page_content = section_header + child.page_content
            child_chunks.extend(children)

        return parent_chunks, child_chunks

    def _save_child_chunks(
        self,
        product_id: int,
        child_chunks: list[Document],
    ) -> None:
        # Collection存在时，先删除该产品的旧子块
        if self._vector_store.client.has_collection(
            self._vector_store.collection_name
        ):
            self._vector_store.delete(expr=f"product_id == {product_id}")
        # 再新增子块
        self._vector_store.add_documents(child_chunks)

    async def _save_parent_chunks(
        self,
        product_id: int,
        parent_chunks: list[ParentChunk],
    ) -> None:
        async with AsyncSessionFactory() as session:
            async with session.begin():
                repository = ParentChunkRepository(session)
                # 历史父块可能仍被独立发布集合引用，保留父块以支持在途检索。
                repository.add_all(parent_chunks)

    def close(self):
        """关闭mineru连接"""

        self._mineru.close()
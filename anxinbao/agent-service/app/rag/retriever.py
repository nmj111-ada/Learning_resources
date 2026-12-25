from asyncio import to_thread
from pymilvus import Function, FunctionType
from pymilvus.exceptions import MilvusException

from app.core.logging import get_logger
from app.core.runtime import DEFAULT_RERANK, active_runtime
from sqlalchemy import text

from app.infra.database import AsyncSessionFactory
from .repository import ParentChunkRepository

logger = get_logger(__name__)


def create_cross_encoder_ranker(query: str, model: str = DEFAULT_RERANK):
    return Function(
        name="dashscope_semantic_ranker",  # ranker名词，唯一即可
        input_field_names=["text"],  # 原始文档字段
        function_type=FunctionType.RERANK,  # ranker类型，这里是固定值
        params={
            "reranker": "model",  # rerank类型，基于模型rerank，也就是cross-encoder
            "provider": "ali",  # rerank模型提供者
            "model_name": model,  # rerank模型名称
            "queries": [query],  # 查询条件
            "max_client_batch_size": 5,  # 向模型发送请求时的批处理限制
        },
    )


class ParentChunkRetriever:

    async def retrieve(self, query: str, k: int, product_id: int):
        from app.rag import open_vector_store

        _, config = await active_runtime()
        async with AsyncSessionFactory() as session:
            release = (await session.execute(text(
                "SELECT collection, embedding_model FROM knowledge_releases WHERE product_id = :product_id"
            ), {"product_id": product_id})).first()

        def search_with(reranker=None):
            store = open_vector_store(release.collection if release else "insurance_collection",
                                      release.embedding_model if release else None)
            try:
                return store.similarity_search(
                    query, k=k, fetch_k=max(10, k), expr=f"product_id == {product_id}", reranker=reranker,
                )
            finally:
                store.client.close()

        def search():
            if not config.rerank_model:
                return search_with()
            try:
                return search_with(create_cross_encoder_ranker(query, config.rerank_model))
            except MilvusException as failure:
                message = str(failure).lower()
                # 精排凭证失效时，用新的查询对象退回基础混合排序。
                if "invalidapikey" not in message and not ("401" in message and "unauthorized" in message):
                    raise
                logger.warning("条款精排认证失败，改用基础混合检索", product_id=product_id)
                return search_with()

        child_chunks = await to_thread(search)

        # 2.从子块中拿到parent_id，并且去重
        parent_ids = list(
            dict.fromkeys(
                child.metadata.get("parent_id") for child in child_chunks
            )
        )
        if not parent_ids:
            return []

        # 3.查询父块
        async with AsyncSessionFactory() as session:
            repo = ParentChunkRepository(session)
            parents = await repo.query_by_ids(parent_ids)


        # 4.把parents按照检索回来的顺序排序

        # 4.1.把parents变成一个字典，key是parent_id，值是parent
        parent_id_dict = {
            str(parent.id): parent
            for parent in parents
        }

        # 4.2.遍历parent_ids，逐一找到parent，放到列表中
        parent_chunks = [
            parent_id_dict[parent_id]
            for parent_id in parent_ids if parent_id in parent_id_dict
        ]

        return parent_chunks

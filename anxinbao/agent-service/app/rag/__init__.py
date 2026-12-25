from functools import lru_cache

from langchain_ollama import OllamaEmbeddings
from langchain_milvus import Milvus, BM25BuiltInFunction
from app.core.config import settings
from app.core.runtime import DEFAULT_EMBEDDING
from app.rag.retriever import ParentChunkRetriever

# 1.初始化向量模型
@lru_cache(maxsize=8)
def embedding_for(model: str) -> OllamaEmbeddings:
    return OllamaEmbeddings(model=model, dimensions=1024)

def open_vector_store(collection: str, embedding_model: str | None = None) -> Milvus:
    return Milvus(
        embedding_function=embedding_for(embedding_model or DEFAULT_EMBEDDING),
        collection_name=collection,
        builtin_function=BM25BuiltInFunction(analyzer_params={"type": "chinese"}),
        vector_field=["dense", "sparse"],
        connection_args={"uri": settings.rag.milvus_url},
        auto_id=True,
    )


retriever = ParentChunkRetriever()

__all__ = ['retriever']
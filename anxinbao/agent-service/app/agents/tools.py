from decimal import Decimal

from langchain.tools import tool
from fastapi.encoders import jsonable_encoder
from sqlalchemy import select

from app.infra.database import AsyncSessionFactory
from app.modules.product.models import Product
from app.modules.product.service import ProductService
from app.rag.models import ParentChunk


@tool
async def query_candidate_products(
    categories: list[str],
    premium_min: Decimal | None = None,
    limit_per_category: int = 5
):
    """
    根据险种和保费条件查询可用于推荐的候选保险产品。当用户咨询具体保险产品或需要保险产品推荐时使用。

    Args:
        categories: 产品分类列表，可选值为 medical、critical_illness、life、accident。
        premium_min: 最低保费上限，可选参数，只返回最低保费小于该值的产品。
        limit_per_category: 每个险种最多返回的产品数量，可选参数，默认5。
    """

    async with AsyncSessionFactory() as session:
        # 1.初始化Service
        service = ProductService(session)
        # 2.调用Service，得到候选产品
        products: list[Product] = await service.list_candidates(
            categories,
            premium_min,
            limit_per_category
        )
        # 3.返回给AI，最好把Product处理成json返回，json就是字符串
        return jsonable_encoder(products)

@tool
async def retrieve_insurance_clause(
    query: str,
    k: int,
    product_id: int
):
    """查询指定保险产品的条款内容。

    Args:
        query: 需要从保险条款中查询的问题。
        k: 返回的文档的数量
        product_id: 保险产品ID。
    """

    # 1.导入Retriever
    from app.rag import retriever

    # 2.检索
    chunks: list[ParentChunk] = await retriever.retrieve(query, k, product_id)

    # 3.把查询到的ParentChunk变成字符串
    results = [
        f"section_path: {chunk.section_path}\n content:{chunk.content}"
        for chunk in chunks
    ]

    return results

@tool
async def prepare_recommended_plan(name: str, product_ids: list[int], summary: str):
    """用户要求推荐方案且已确定产品时，生成可由用户主动保存的方案卡片。

    product_ids 必须来自本轮查询到的商品，最多十个。name 是方案名称，summary 是简短推荐说明。
    """
    ids = list(dict.fromkeys(product_ids))
    if not 1 <= len(ids) <= 10:
        return {"error": "方案需要包含一至十个有效商品"}
    async with AsyncSessionFactory() as session:
        products = (await session.scalars(select(Product).where(Product.id.in_(ids), Product.status == "active"))).all()
    product_by_id = {product.id: product for product in products}
    if len(product_by_id) != len(ids):
        return {"error": "请重新查询并选择已上架商品"}
    return {"plan": {"name": name.strip()[:120] or "顾问推荐方案", "summary": summary.strip()[:2000],
                     "items": [{"product_id": item, "name": product_by_id[item].name,
                                "category": product_by_id[item].category} for item in ids]},
            "confirm_info": "可将这份顾问推荐添加到我的保险", "action": []}

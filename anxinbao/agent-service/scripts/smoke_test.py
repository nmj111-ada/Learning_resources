"""检查运行中的安心保及指定商品当前发布的条款，无需写入业务数据。"""

import argparse
import asyncio
import sys

import httpx

from app.rag import retriever


async def run(args: argparse.Namespace) -> None:
    async with httpx.AsyncClient(base_url=args.web_url, timeout=5, trust_env=False) as client:
        (await client.get("/admin")).raise_for_status()
        (await client.get("/api/v1/products")).raise_for_status()
        download = (await client.get("/api/v1/claims/application-form")).raise_for_status()
        if "attachment" not in download.headers.get("content-disposition", ""):
            raise RuntimeError("理赔表接口没有返回下载响应")
    async with httpx.AsyncClient(timeout=5, trust_env=False) as client:
        (await client.get(f"{args.agent_url.rstrip('/')}/health")).raise_for_status()
    print("前端、商品接口、Python 健康检查和理赔表下载正常")

    if args.product_id is not None:
        parents = await retriever.retrieve(args.query, k=5, product_id=args.product_id)
        matched = any(args.expect in chunk.content for chunk in parents)
        if not matched:
            raise RuntimeError(f"条款检索未命中预期内容，返回 {len(parents)} 个父块")
        print(f"商品 {args.product_id} 检索命中预期内容，共返回 {len(parents)} 个父块")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--web-url", default="http://127.0.0.1:5173")
    parser.add_argument("--agent-url", default="http://127.0.0.1:18081")
    parser.add_argument("--product-id", type=int)
    parser.add_argument("--query")
    parser.add_argument("--expect")
    args = parser.parse_args()
    if any(value is not None for value in (args.product_id, args.query, args.expect)) and not all(
        (args.product_id, args.query, args.expect)
    ):
        parser.error("条款检索须同时提供 --product-id、--query 和 --expect")
    loop_factory = asyncio.SelectorEventLoop if sys.platform == "win32" else None
    with asyncio.Runner(loop_factory=loop_factory) as runner:
        runner.run(run(args))


if __name__ == "__main__":
    main()

from asyncio import Lock
from contextlib import asynccontextmanager

from fastapi import FastAPI, Request
from fastapi.responses import JSONResponse
from fastapi.middleware.cors import CORSMiddleware

from app.core.config import settings
from app.core.exceptions import ApplicationError
from app.core.logging import configure_logging, get_logger
from app.agents.orchestrator import init_insurance_agent
from app.core.runtime import active_runtime, prepare_runtime_schema
import uvicorn

# 初始化日志系统
# 日志配置
configure_logging(settings.logging.level)
# 获取日志记录器
logger = get_logger(__name__)

# 初始化生命周期钩子
@asynccontextmanager
async def lifespan(app: FastAPI):
    logger.info(f"【{settings.app.name}】应用启动中...")
    from app.infra.database import check_database, close_database
    from app.infra.checkpointer import init_checkpointer, close_checkpointer

    try:
        # 1.初始化数据库连接池
        await check_database()
        await prepare_schema()
        await prepare_runtime_schema()
        # 2.初始化Checkpointer
        checkpointer = await init_checkpointer()
        # 3.初始化Agent,并将其保存在FastAPI的全局State中，一切进入FastAPI的请求都共享这个State
        app.state.checkpointer = checkpointer
        app.state.agent_lock = Lock()
        app.state.agent_version, config = await active_runtime()
        app.state.agent = await init_insurance_agent(checkpointer, config)
        yield
    finally:
        logger.info("应用关闭中... ")
        # 5.关闭数据库连接池
        await close_database()
        # 6.关闭Checkpointer连接池
        await close_checkpointer()


# 初始化FastAPI
app = FastAPI(
    title=settings.app.name,
    debug=settings.app.debug,
    lifespan=lifespan
)

# CORS配置，解决跨域问题
app.add_middleware(
    CORSMiddleware,
    allow_origins=["http://localhost:5173", "http://127.0.0.1:5173"],
    allow_credentials=True,
    allow_methods=["*"],
    allow_headers=["*"],
)

@app.get("/health", summary="健康检测接口")
async def health_check() -> dict[str, str]:
    logger.info("健康监测接口正常使用")
    return {"status": "ok"}

# 统一处理异常信息，发现是ChatThreadNotFound，返回对应的错误状态码和错误信息
@app.exception_handler(ApplicationError)
def handle_exception(request: Request, exc: ApplicationError):
    logger.error(f"处理异常, 请求路径: {request.url}, 异常信息: {exc}")
    return JSONResponse(
        status_code=exc.status_code,  # http状态码
        content={
            "code": exc.code,        # 错误码， error_code
            "message": exc.message     # 错误消息，error_message
        }
    )

from app.modules.product.router import router as product_router
from app.modules.chat_thread.router import router as chat_thread_router
from app.modules.chat.router import router as chat_router
app.include_router(chat_router)
app.include_router(chat_thread_router)
app.include_router(product_router)
from app.rag.admin import router as knowledge_router, prepare_schema
app.include_router(knowledge_router)
from app.agents.admin import router as agent_config_router
app.include_router(agent_config_router)

if __name__ == "__main__":
    import sys
    uvicorn.run(
        "app.main:app",
        host=settings.app.host,
        port=settings.app.port,
        reload=False,
        loop= "asyncio:SelectorEventLoop" if sys.platform == "win32" else "auto",
    )
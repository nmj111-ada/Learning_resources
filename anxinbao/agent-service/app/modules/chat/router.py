from typing import Annotated

from sqlalchemy.ext.asyncio import AsyncSession

from fastapi import APIRouter, Depends, Request, Header
from fastapi.sse import EventSourceResponse, ServerSentEvent
from app.infra.database import get_session
from app.agents.orchestrator import init_insurance_agent
from app.core.runtime import active_runtime
from .schema import ChatRequest
from .service import ChatService

router = APIRouter(prefix="/api/v1/chat", tags=["与AI对话接口"])


async def get_chat_service(
    request: Request,
    session: AsyncSession = Depends(get_session)
):
    # 切换已发布版本时重建顾问，保留现有会话的 Checkpointer。
    state = request.app.state
    async with state.agent_lock:
        version, config = await active_runtime()
        if version != state.agent_version:
            state.agent = await init_insurance_agent(state.checkpointer, config)
            state.agent_version = version
        return ChatService(session, state.agent)

# sse两步走：
# 1.响应类型response_class=EventSourceResponse，标记响应格式是event_stream格式
# 2.返回值必须用ServerSentEvent包装

@router.post("", response_class=EventSourceResponse)
async def chat(
    request: ChatRequest,
    user_id: Annotated[int, Header(alias="x-user-id")],
    service: ChatService=Depends(get_chat_service)
):
    # Generator, 用yield不断生成内容，形成动态列表
    async for sse in service.chat_stream(user_id, request):
        yield sse

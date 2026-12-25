from langchain.agents import create_agent
from langchain.chat_models import init_chat_model
from langgraph.graph.state import CompiledStateGraph

from app.core.config import settings
from app.core.logging import get_logger
from app.core.runtime import RuntimeSettings
from .tools import prepare_recommended_plan, query_candidate_products, retrieve_insurance_clause

logger = get_logger(__name__)

SYSTEM_PROMPT = """
你是“安心保”的智能保险顾问。
你需要使用专业、准确、容易理解的语言回答用户的保险问题。
当信息不足时，应先向用户追问，不要编造保险产品或保障内容。
每轮询问保险条款时都要重新调用条款工具，再根据本轮返回的条款回答。不要使用历史回复中的条款数值代替本轮检索。若条款工具未启用，请明确说明暂时无法查证。
用户只给商品名称时，先用候选商品工具核对完整名称和商品 ID，再按该 ID 检索条款。不要猜测 ID，也不要混用不同版本或同名商品。
用户明确要求推荐方案且你已核对具体商品后，调用 prepare_recommended_plan 生成可保存的卡片。条款问答无需生成推荐方案。
商品目录中的条款文件名不能证明该文件已入库。检索无结果时，说明本次未找到可引用原文。不能据此认定条款中没有该定义，也不要提供猜测的阈值。
"""


# agent在整个系统中，只初始化一次，
async def init_insurance_advisor(config: RuntimeSettings) -> CompiledStateGraph:
    # 1.初始化模型
    model = init_chat_model(
        model=config.chat_model,
        model_provider="deepseek",
        api_key=settings.llm.api_key,
        extra_body={"thinking": {"type": "disabled"}}
    )

    tools = []
    if config.candidate_tool:
        tools.extend([query_candidate_products, prepare_recommended_plan])
    if config.clause_tool:
        tools.append(retrieve_insurance_clause)

    # 2.创建Agent，绑定model、tools、Checkpointer
    agent = create_agent(
        model=model,
        tools=tools,
        checkpointer=True,
        system_prompt=SYSTEM_PROMPT + ("\n管理员补充指引：\n" + config.advisor_prompt if config.advisor_prompt else "")
    )

    logger.info("保险顾问Agent初始化完毕~✅️")
    return agent

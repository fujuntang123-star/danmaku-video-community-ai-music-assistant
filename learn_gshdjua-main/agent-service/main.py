import json
import logging
import os
from pathlib import Path

from dotenv import load_dotenv
from fastapi import FastAPI, HTTPException
from fastapi.responses import StreamingResponse
from langchain_openai import ChatOpenAI
from pydantic import BaseModel, Field

# 当前 Python 文件所在的 agent-service 目录。
SERVICE_DIR = Path(__file__).resolve().parent

# 从 agent-service/.env 加载模型配置和 API Key。
# 密钥只保存在服务进程中，不返回给前端。
load_dotenv(SERVICE_DIR / ".env")

# 读取默认模型服务商；未设置时使用 DeepSeek。
PROVIDER = os.getenv("LLM_PROVIDER", "deepseek").strip().lower()

# 读取模型名称；未设置时使用 deepseek-chat。
MODEL = os.getenv("LLM_MODEL", "deepseek-chat").strip()

# 读取 DeepSeek API Key。
DEEPSEEK_API_KEY = os.getenv("DEEPSEEK_API_KEY", "").strip()

# 读取 DeepSeek API 地址，并移除末尾多余的斜杠。
DEEPSEEK_BASE_URL = os.getenv(
    "DEEPSEEK_BASE_URL",
    "https://api.deepseek.com/v1"
).strip().rstrip("/")

# 配置服务日志；发生模型调用错误时可以在终端查看详细堆栈。
logging.basicConfig(level=logging.INFO)
logger = logging.getLogger(__name__)

# 创建 FastAPI 应用对象，uvicorn 会通过 main:app 找到它。
app = FastAPI(
    title="Learn Music Agent",
    version="0.1.0"
)


class ChatRequest(BaseModel):
    """定义聊天接口的请求体。"""

    # 接收用户问题，并限制长度，避免传入过长文本。
    message: str = Field(min_length=1, max_length=2000)


@app.get("/health")
def health():
    """检查服务是否启动，以及是否读取到 DeepSeek 配置。"""

    return {
        "status": "ready",
        "provider": PROVIDER,
        "model": MODEL,

        # 只返回是否配置，不返回 API Key 本身。
        "configured": PROVIDER == "deepseek" and bool(DEEPSEEK_API_KEY),

        # 返回接口地址，方便检查配置。
        "baseUrl": DEEPSEEK_BASE_URL
    }


@app.post("/chat")
def chat(payload: ChatRequest):
    """接收一条消息，调用 DeepSeek 并返回完整回答。"""

    # 当前这一步只实现 DeepSeek，避免配置为其他服务商时误调用。
    if PROVIDER != "deepseek":
        raise HTTPException(
            status_code=503,
            detail="当前 Agent 配置的模型服务商不是 DeepSeek"
        )

    # 没有读取到密钥时，不尝试请求模型。
    if not DEEPSEEK_API_KEY:
        raise HTTPException(
            status_code=503,
            detail="没有读取到 DeepSeek API Key，请检查 agent-service/.env"
        )

    # 清理首尾空格，并再次检查消息内容。
    user_message = payload.message.strip()
    if not user_message:
        raise HTTPException(
            status_code=400,
            detail="消息不能为空"
        )

    try:
        # 创建 LangChain 的聊天模型客户端。
        # DeepSeek 兼容 OpenAI API 格式，所以使用 ChatOpenAI 连接。
        deepseek_model = ChatOpenAI(
            api_key=DEEPSEEK_API_KEY,
            base_url=DEEPSEEK_BASE_URL,
            model=MODEL,
            temperature=0.2,
            timeout=30,
            max_retries=0
        )

        # 同步调用模型，取得完整回答。
        model_response = deepseek_model.invoke(user_message)

        # 返回回答和模型信息，不返回密钥。
        return {
            "answer": model_response.content,
            "provider": PROVIDER,
            "model": MODEL
        }

    except Exception as error:
        # 详细错误只写入 Agent 终端日志。
        logger.exception("DeepSeek 模型调用失败")

        # HTTP 响应不暴露密钥等内部信息。
        raise HTTPException(
            status_code=502,
            detail=(
                f"DeepSeek 调用失败：{type(error).__name__}。"
                "请检查 Agent 终端日志。"
            )
        ) from error

    def encode_sse_event(event_name: str, event_data: dict) -> str:
        """将事件名称和 JSON 数据编码为一条 SSE 消息。"""

        # ensure_ascii=False 保留中文字符，避免事件数据变成 Unicode 转义序列。
        json_data = json.dumps(event_data, ensure_ascii=False)

        # SSE 用 event 指定事件类型，用 data 携带事件数据，并以空行结束。
        return f"event: {event_name}\ndata: {json_data}\n\n"

    @app.post("/chat/stream")
    def chat_stream(payload: ChatRequest):
        """调用 DeepSeek，并将回答按片段通过 SSE 发送给调用方。"""

        # 当前 Agent 只连接 DeepSeek。
        if PROVIDER != "deepseek":
            raise HTTPException(
                status_code=503,
                detail="当前 Agent 配置的模型服务商不是 DeepSeek"
            )

        # 没有读取到密钥时，不开始流式请求。
        if not DEEPSEEK_API_KEY:
            raise HTTPException(
                status_code=503,
                detail="没有读取到 DeepSeek API Key，请检查 agent-service/.env"
            )

        # 去掉用户输入首尾空格，并再次检查是否为空。
        user_message = payload.message.strip()
        if not user_message:
            raise HTTPException(
                status_code=400,
                detail="消息不能为空"
            )

        def generate_events():
            """调用模型并逐条生成 start、delta、done 或 error 事件。"""

            # 告知调用方本次请求已开始。
            yield encode_sse_event("start", {
                "provider": PROVIDER,
                "model": MODEL
            })

            # 用于收集完整回答，最后放进 done 事件。
            answer_parts = []

            try:
                # 创建 LangChain 聊天模型客户端。
                deepseek_model = ChatOpenAI(
                    api_key=DEEPSEEK_API_KEY,
                    base_url=DEEPSEEK_BASE_URL,
                    model=MODEL,
                    temperature=0.2,
                    timeout=30,
                    max_retries=0
                )

                # stream() 会逐段取得模型输出，而不是等完整回答结束。
                for chunk in deepseek_model.stream(user_message):
                    content = chunk.content

                    # 忽略空片段，只转发文本内容。
                    if not isinstance(content, str) or not content:
                        continue

                    # 保存片段，以便 done 事件返回完整回答。
                    answer_parts.append(content)

                    # 向调用方发送新生成的回答片段。
                    yield encode_sse_event("delta", {
                        "content": content
                    })

                # 所有片段结束后，发送完整回答和模型信息。
                yield encode_sse_event("done", {
                    "answer": "".join(answer_parts),
                    "provider": PROVIDER,
                    "model": MODEL
                })

            except Exception as error:
                # 完整异常记录在 Agent 终端，不返回密钥或内部堆栈。
                logger.exception("DeepSeek 流式调用失败")

                # 发送 SSE 错误事件，让 Spring Boot 和前端能识别失败。
                yield encode_sse_event("error", {
                    "message": (
                        f"DeepSeek 调用失败：{type(error).__name__}。"
                        "请检查 Agent 终端日志。"
                    )
                })

        # 返回 SSE 响应，并关闭代理缓冲，便于事件及时到达调用方。
        return StreamingResponse(
            generate_events(),
            media_type="text/event-stream",
            headers={
                "Cache-Control": "no-cache",
                "X-Accel-Buffering": "no"
            }
        )
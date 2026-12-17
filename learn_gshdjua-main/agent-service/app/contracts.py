from typing import Literal

from pydantic import BaseModel, Field

class ChatHistoryMessage(BaseModel):
    """表示前端传入的一条历史消息。"""

    # 只允许用户消息和助手消息进入上下文。
    role: Literal["user", "assistant"]

    # 限制单条历史消息长度，避免上下文无限增大。
    content: str = Field(
        min_length=1,
        max_length=4000,
    )

    songRefs: str = Field(default="[]", description="历史回复保存的歌曲卡片 JSON")


class ChatRequest(BaseModel):
    """普通聊天和流式聊天接口共用的请求结构。"""

    # 当前用户本轮发送的问题。
    message: str = Field(
        min_length=1,
        max_length=2000,
        description="用户发送的问题",
    )

    # 可选的历史消息，默认没有历史记录。
    history: list[ChatHistoryMessage] = Field(
        default_factory=list,
        max_length=20,
        description="最近几轮用户和助手消息",
    )
    # 当前登录用户 ID，由经过认证的 Java 后端传入。
    user_id: int | None = Field(
        default=None,
        ge=1,
        description="当前登录用户 ID",
    )


class ChatResponse(BaseModel):
    """普通聊天接口返回的完整回答结构。"""
    # 与 agent_execution_audit 表中的 trace_id 对应。
    traceId: str = Field(description="本次请求的审计追踪 ID")
    # 模型生成的完整回答文本。
    answer: str = Field(description="模型回答")

    # 本轮回答中实际使用到的歌曲引用。
    songs: list[dict] = Field(
        default_factory=list,
        description="回答关联的歌曲结构化信息",
    )

    # 本次请求使用的模型服务商。
    provider: str = Field(description="模型服务商")

    # 本次请求使用的模型名称。
    model: str = Field(description="模型名称")

class StreamStartEvent(BaseModel):
    """SSE 流开始时发送的事件数据。"""
    # 与 agent_execution_audit 表中的 trace_id 对应。
    traceId: str = Field(description="本次请求的审计追踪 ID")
    provider: str = Field(description="模型服务商")
    model: str = Field(description="模型名称")


class StreamDeltaEvent(BaseModel):
    """SSE 流式回答中的一段新增文本。"""

    content: str = Field(description="本次生成的文本片段")


class StreamDoneEvent(BaseModel):
    """SSE 流结束时发送的完整回答。"""
    # 与 agent_execution_audit 表中的 trace_id 对应。
    traceId: str = Field(description="本次请求的审计追踪 ID")
    # 完整回答文本。
    answer: str = Field(description="完整回答")

    # 本轮回答中实际使用到的歌曲引用。
    songs: list[dict] = Field(
        default_factory=list,
        description="回答关联的歌曲结构化信息",
    )

    # 本次请求使用的模型服务商。
    provider: str = Field(description="模型服务商")

    # 本次请求使用的模型名称。
    model: str = Field(description="模型名称")


class StreamErrorEvent(BaseModel):
    """SSE 流发生错误时发送的提示。"""
    # 与 agent_execution_audit 表中的 trace_id 对应。
    traceId: str = Field(description="本次请求的审计追踪 ID")
    message: str = Field(description="错误说明")
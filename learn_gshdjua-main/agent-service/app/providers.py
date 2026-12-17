from collections.abc import Iterator

from langchain_openai import ChatOpenAI
from openai import APIConnectionError, APIStatusError
from app.config import (
    DEEPSEEK_API_KEY,
    DEEPSEEK_BASE_URL,
    LLM_FALLBACK_MODEL,
    LLM_FALLBACK_PROVIDER,
    LLM_MODEL,
    LLM_PROVIDER,
    QWEN_API_KEY,
    QWEN_BASE_URL,
)


def get_provider_connection(provider: str) -> tuple[str, str] | None:
    return {
        "deepseek": (DEEPSEEK_API_KEY, DEEPSEEK_BASE_URL),
        "qwen": (QWEN_API_KEY, QWEN_BASE_URL),
    }.get(provider)

def configured_chat_models() -> list[dict[str, str | bool]]:
    primary = (LLM_PROVIDER, LLM_MODEL)
    fallback = (LLM_FALLBACK_PROVIDER, LLM_FALLBACK_MODEL)
    items = []

    for provider, model in dict.fromkeys((primary, fallback)):
        connection = get_provider_connection(provider)
        if not model or connection is None or not all(connection):
            continue

        items.append({
            "id": f"{provider}:{model}",
            "provider": provider,
            "model": model,
            "default": (provider, model) == primary,
        })

    return items
def create_chat_model(
    provider: str = LLM_PROVIDER,
    model_name: str = LLM_MODEL,
    timeout_seconds: float = 30,
) -> ChatOpenAI:
    connection = get_provider_connection(provider)
    if connection is None:
        raise RuntimeError(f"不支持的模型服务商：{provider}")

    api_key, base_url = connection
    if not api_key or not base_url or not model_name:
        raise RuntimeError(f"{provider} 的密钥、接口地址或模型名未配置")

    extra_body = (
        {"enable_thinking": False}
        if provider == "qwen" and model_name == "qwen4-max"
        else None
    )
    return ChatOpenAI(
        api_key=api_key,
        base_url=base_url,
        model=model_name,
        temperature=0.2,
        timeout=timeout_seconds,
        max_retries=0,
        stream_usage=True,
        extra_body=extra_body,
    )


def is_fallback_error(error: APIConnectionError | APIStatusError) -> bool:
    if isinstance(error, APIConnectionError):
        return True
    if error.status_code == 429 or 500 <= error.status_code < 600:
        return True

    detail = error.body if isinstance(error.body, dict) else {}
    nested = detail.get("error")
    if isinstance(nested, dict):
        detail = nested
    return error.status_code == 403 and detail.get("code") in (
        "insufficient_quota",
        "AllocationQuota.FreeTierOnly",
    )


def invoke_with_fallback(model_input, **kwargs):
    """完整调用一次模型，返回回答、实际服务商和模型名。"""
    primary = (LLM_PROVIDER, LLM_MODEL)
    fallback = (LLM_FALLBACK_PROVIDER, LLM_FALLBACK_MODEL)

    try:
        reply = create_chat_model(*primary).invoke(model_input, **kwargs)
    except (APIConnectionError, APIStatusError) as error:
        if not all(fallback) or fallback == primary or not is_fallback_error(error):
            raise

        reply = create_chat_model(*fallback).invoke(model_input, **kwargs)
        return reply, *fallback

    return reply, *primary




def invoke_chat(message: str) -> str:
    """完整调用一次模型，并返回回答文本。"""

    # 去除用户输入首尾空格，避免空内容被送到模型。
    user_message = message.strip()
    if not user_message:
        raise ValueError("消息不能为空")

    # invoke 会等待模型生成完整回答。
    response = create_chat_model().invoke(user_message)

    # 目前文本聊天返回字符串内容。
    return str(response.content)


def stream_chat(message: str) -> Iterator[str]:
    """流式调用模型，每次产生一段回答文本。"""

    # 去除首尾空格并验证消息。
    user_message = message.strip()
    if not user_message:
        raise ValueError("消息不能为空")

    # stream 会逐段返回模型输出，不必等待整段回答生成完。
    for chunk in create_chat_model().stream(user_message):
        content = chunk.content

        # 忽略空值或非文本输出，只向上层交付文本片段。
        if isinstance(content, str) and content:
            yield content
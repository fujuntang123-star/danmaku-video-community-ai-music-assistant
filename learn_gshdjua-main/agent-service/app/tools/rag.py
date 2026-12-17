import json
from urllib.error import HTTPError, URLError
from urllib.request import Request, urlopen

from langchain_core.tools import tool
from pydantic import BaseModel, ConfigDict, Field, PositiveInt
# 短暂服务故障后等待片刻再重试。
import time
from app.config import VECTOR_RAG_BASE_URL
from app.tools.circuit_breaker import tool_circuit_breaker

class SongSemanticSearchArgs(BaseModel):
    """校验 Agent 传给 RAG 语义检索接口的参数。"""

    # 只接受工具声明的参数。
    model_config = ConfigDict(extra="forbid")

    # 接受自然语言描述，例如“找一首轻快的歌曲”。
    query: str = Field(
        min_length=1,
        max_length=2000,
        description="歌曲搜索需求或音乐特征描述",
    )

    # 限制返回数量，避免给 Agent 过多检索结果。
    top_k: int = Field(
        default=3,
        ge=1,
        le=20,
        description="最多返回的相似歌曲数量",
    )


    excluded_audio_ids: list[PositiveInt] | None = Field(
        default=None, max_length=1600, description="需要排除的本地歌曲 ID"
    )


@tool("song_semantic_search", args_schema=SongSemanticSearchArgs)
def song_semantic_search(
        query: str,
        top_k: int = 3,
        excluded_audio_ids: list[int] | None = None,
) -> str:
    """根据自然语言描述，从本地歌库检索语义相近的歌曲。"""

    # 组成 RAG /search 接口需要的 JSON 请求体。
    payload = {
        "query": query,
        "top_k": top_k,
    }
    if excluded_audio_ids:
        payload["excluded_audio_ids"] = excluded_audio_ids

    # 使用 UTF-8 编码请求体，支持中文搜索内容。
    request = Request(
        url=f"{VECTOR_RAG_BASE_URL}/search",
        data=json.dumps(payload, ensure_ascii=False).encode("utf-8"),
        headers={
            "Content-Type": "application/json; charset=utf-8",
            "Accept": "application/json",
        },
        method="POST",
    )

    # 只在请求准备完成后申请调用资格，避免准备阶段异常占住探测名额。
    if not tool_circuit_breaker.allow("song_semantic_search"):
        raise RuntimeError("RAG 搜索服务暂时不可用，请稍后重试")

    # 语义检索是只读请求，网络或服务端暂时故障时最多重试一次。
    max_attempts = 2
    result = None

    for attempt in range(max_attempts):
        try:
            # 单次请求最多等待 30 秒。
            with urlopen(request, timeout=30) as response:
                result = json.loads(response.read().decode("utf-8"))

            # 成功解析响应后结束重试。
            break

        except HTTPError as error:
            # 只有限流、请求超时和服务端故障才可能通过重试恢复。
            is_temporary_failure = (
                error.code in (408, 429)
                or 500 <= error.code < 600
            )

            if not is_temporary_failure or attempt + 1 >= max_attempts:
                # 临时故障在重试耗尽后累计一次失败。
                if is_temporary_failure:
                    tool_circuit_breaker.record_failure(
                        "song_semantic_search"
                    )
                else:
                    # 参数等不可重试错误不代表 RAG 服务不可用。
                    tool_circuit_breaker.release_probe(
                        "song_semantic_search"
                    )

                raise RuntimeError(
                    f"RAG 搜索接口返回 HTTP {error.code}"
                ) from error

            # 稍等后发起最后一次尝试。
            time.sleep(0.2)

        except URLError as error:
            # 连接拒绝或网络超时可能是短暂故障。
            if attempt + 1 >= max_attempts:
                tool_circuit_breaker.record_failure(
                    "song_semantic_search"
                )
                raise RuntimeError(
                    "无法连接 RAG 服务，请确认 8091 端口服务正在运行"
                ) from error

            time.sleep(0.2)

        except (UnicodeDecodeError, json.JSONDecodeError) as error:
            # 响应无法解析时不能视为服务恢复，释放半开状态的探测名额。
            tool_circuit_breaker.release_probe("song_semantic_search")
            raise RuntimeError(
                "RAG 服务返回了无效的 JSON 响应"
            ) from error

    # 确认响应中包含预期的 items 数组。
    if not isinstance(result, dict) or not isinstance(result.get("items"), list):
        tool_circuit_breaker.release_probe("song_semantic_search")
        raise RuntimeError("RAG 服务响应缺少有效的 items 列表")

    # 有效响应说明 RAG 服务正常，清除此前累计的失败状态。
    tool_circuit_breaker.record_success("song_semantic_search")

    # 返回检索结果 JSON 文本，供后续 Agent 组织回答。
    return json.dumps(result, ensure_ascii=False)
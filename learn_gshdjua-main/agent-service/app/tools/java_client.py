import json
from urllib.error import HTTPError, URLError
from urllib.request import Request, urlopen
from uuid import uuid4
# 短暂失败后等待片刻再重试，避免立即重复请求。
import time
from app.config import AGENT_TOOL_API_KEY, MUSICHUB_TOOL_BASE_URL
from contextvars import ContextVar
from app.tools.circuit_breaker import tool_circuit_breaker


# 保存当前 Agent 工具调用所属的登录用户，不能作为模型可填写的工具参数。
current_user_id: ContextVar[int | None] = ContextVar(
    "current_user_id",
    default=None,
)


class JavaToolClient:
    """负责通过 HTTP 调用 MusicHub 的 Java 工具接口。"""

    def execute(self, tool: str, arguments: dict) -> dict:
        """发送工具请求，并返回 Java 接口中的 data 字段。"""

        if not AGENT_TOOL_API_KEY:
            raise RuntimeError("没有配置 AGENT_TOOL_API_KEY")
        # 为本次调用生成请求编号，方便 Java 和 Python 日志关联。
        request_id = uuid4().hex

        payload = {
            "protocolVersion": "1.0",
            "requestId": request_id,
            "traceId": request_id,
            # Java 工具服务用它确定当前用户，模型不能指定这个值。
            "userId": current_user_id.get(),
            "tool": tool,
            "arguments": arguments,
        }

        # 将请求编码为 UTF-8 JSON，支持中文查询词。
        request = Request(
            url=f"{MUSICHUB_TOOL_BASE_URL}/internal/agent/tools/execute",
            data=json.dumps(payload, ensure_ascii=False).encode("utf-8"),
            headers={
                "Content-Type": "application/json; charset=utf-8",
                "X-Agent-Tool-Key": AGENT_TOOL_API_KEY,
            },
            method="POST",
        )

        # 请求已准备好后再申请调用资格，避免准备请求时出错而占住探测名额。
        if not tool_circuit_breaker.allow(tool):
            raise RuntimeError("Java 工具服务暂时不可用，请稍后重试")
        # 这里只调用后端开放的只读工具，因此对短暂服务故障最多重试一次。
        max_attempts = 2
        result = None

        for attempt in range(max_attempts):
            try:
                with urlopen(request, timeout=5) as response:
                    result = json.loads(response.read().decode("utf-8"))

                # 只对 Java 明确标记为可重试的业务错误再请求一次。
                # HTTP 200 只代表 HTTP 请求成功，不代表工具执行成功。
                if isinstance(result, dict) and result.get("success") is not True:
                    error_detail = result.get("error")
                    is_retryable = (
                            isinstance(error_detail, dict)
                            and error_detail.get("retryable") is True
                    )

                    # 只有第一次尝试且错误可重试时，等待后进入下一轮。
                    # 其他情况跳出循环，由下方统一提取错误信息并抛出。
                    if is_retryable and attempt + 1 < max_attempts:
                        time.sleep(0.2)
                        continue

                # 成功响应、不可重试错误或最后一次尝试都会结束循环。
                break

            except HTTPError as error:
                # 认证失败和其他客户端错误属于配置或参数问题，重试无法解决。
                if error.code == 403:
                    # 认证错误不是服务故障，释放半开状态的探测名额。
                    tool_circuit_breaker.release_probe(tool)
                    raise RuntimeError(
                        "Java 工具接口认证失败，请核对共享密钥"
                    ) from error

                # 408、429 和 5xx 可能是暂时故障，允许进行一次重试。
                is_temporary_failure = (
                        error.code in (408, 429)
                        or 500 <= error.code < 600
                )

                if not is_temporary_failure or attempt + 1 >= max_attempts:
                    # 临时 HTTP 故障在重试用尽后计为一次工具调用失败。
                    if is_temporary_failure:
                        tool_circuit_breaker.record_failure(tool)
                    else:
                        # 参数或权限类 HTTP 错误不代表 Java 服务不可用。
                        tool_circuit_breaker.release_probe(tool)

                    raise RuntimeError(
                        f"Java 工具接口返回 HTTP {error.code}"
                    ) from error

                # 等待 200 毫秒后再发起最后一次尝试。
                time.sleep(0.2)

            except URLError as error:
                # 连接拒绝或超时可能是短暂故障，最多再试一次。
                if attempt + 1 >= max_attempts:
                    # 连接失败且重试次数耗尽，记为一次暂时性故障。
                    tool_circuit_breaker.record_failure(tool)
                    raise RuntimeError(
                        "无法连接 Java 工具服务，请确认 8082 服务正在运行"
                    ) from error

                time.sleep(0.2)
            except (json.JSONDecodeError, UnicodeDecodeError) as error:
                # 响应无法解码时不是有效的服务恢复信号，释放半开探测名额。
                tool_circuit_breaker.release_probe(tool)
                raise RuntimeError(
                    "Java 工具接口返回的数据格式无效"
                ) from error

        if not isinstance(result, dict):
            tool_circuit_breaker.release_probe(tool)
            raise RuntimeError("Java 工具接口返回的数据格式无效")

        if result.get("success") is not True:
            error_detail = result.get("error")

            # 失败响应必须包含错误对象；格式不符合协议时给出明确提示，
            # 避免对字符串等错误类型调用 get() 后产生新的 AttributeError。
            if not isinstance(error_detail, dict):
                tool_circuit_breaker.release_probe(tool)
                raise RuntimeError("Java 工具接口返回的错误数据格式无效")

            message = error_detail.get("message")

            # 错误消息缺失或为空时使用通用提示，避免把无效内容传给调用方。
            if not isinstance(message, str) or not message.strip():
                message = "Java 工具执行失败"

            # Java 明确标记为可重试的业务故障才累计失败次数。
            if error_detail.get("retryable") is True:
                tool_circuit_breaker.record_failure(tool)
            else:
                # 不可重试错误不是服务故障，释放可能占用的探测名额。
                tool_circuit_breaker.release_probe(tool)
            raise RuntimeError(message)

        data = result.get("data")
        if not isinstance(data, dict):
            tool_circuit_breaker.release_probe(tool)
            raise RuntimeError("Java 工具接口没有返回有效的 data")

        # 成功说明工具服务已恢复，清除该工具此前累计的失败状态。
        tool_circuit_breaker.record_success(tool)
        return data


# 供 Agent 工具模块复用的客户端实例。
java_tool_client = JavaToolClient()
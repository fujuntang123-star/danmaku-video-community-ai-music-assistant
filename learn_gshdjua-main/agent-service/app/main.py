import json
import logging
from collections.abc import Iterator
from decimal import Decimal
from threading import Event, Lock
from time import perf_counter
from typing import Literal
from urllib.error import HTTPError
from urllib.request import Request as UrlRequest, urlopen
from uuid import uuid4
import pymysql

from app.audit import (
    get_execution_audit,
    list_model_invocations,
    list_prompt_online_metrics,
    save_execution_audit,
)
# 导入 LangGraph 编译后的 Agent 工作流。
from openai import APIConnectionError, APIStatusError, APITimeoutError
from app.graph import ChatStreamCancelled, agent_graph, content_to_text, ensure_stream_active
from app.prompts import (
    get_active_prompt_cache_stats,
    get_evaluation_prompt_cache_stats,
    invalidate_active_prompt_cache,
    invalidate_evaluation_prompt_cache,
)
from app.providers import configured_chat_models, create_chat_model, get_provider_connection
from anyio import CancelScope, to_thread

from app.quota import (
    MODEL_PRICES,
    ChatQuotaExceeded,
    acquire_chat_quota,
    get_daily_quota_status,
    record_quota_event,
    release_chat_quota,
    set_user_quota,
)
import hmac
from fastapi import FastAPI, HTTPException, Request
from fastapi.exceptions import RequestValidationError
from fastapi.responses import JSONResponse, StreamingResponse
from fastapi import Depends, Header, Path, Query
from app.retrieval_cases import router as retrieval_cases_router
from pydantic import BaseModel, Field, StrictBool
from app.config import AGENT_CONTEXT_API_KEY, LLM_MODEL, LLM_PROVIDER, VECTOR_RAG_BASE_URL

from app.contracts import (
    ChatRequest,
    ChatResponse,
    StreamDeltaEvent,
    StreamDoneEvent,
    StreamErrorEvent,
    StreamStartEvent,
)
# 读取和保存当前登录用户明确表达的音乐偏好。
from app.memory import user_preference_memory
from app.cost_eval_jobs import get_cost_run_status, start_cost_run
from evaluation.cost_cases import (
    LastCostCaseError,
    add_cost_case,
    load_cost_cases,
    remove_cost_case,
    update_cost_case,
)
from app.regression_jobs import get_regression_run_status, start_regression_run
from app.regression_scheduler import regression_lifespan
from app.retrieval_reports import (
    acknowledge_regression_alert,
    get_retrieval_report,
    list_cost_reports,
    get_cost_report,
    list_regression_runs,
    list_retrieval_reports,
)
# 配置应用级日志，让 app.graph 中的 INFO 策略和工具记录输出到终端。
logging.basicConfig(
    level=logging.INFO,
    format="%(asctime)s %(levelname)s %(name)s - %(message)s",
)


# 记录模型调用异常，便于在运行 Agent 的终端里排查。
logger = logging.getLogger(__name__)

# 创建 FastAPI 应用；uvicorn 会通过 app.main:app 引用它。
app = FastAPI(
    title="Learn Music Agent",
    version="0.1.0",
    lifespan=regression_lifespan,
)


@app.exception_handler(RequestValidationError)
async def log_request_validation_error(
    request: Request,
    exception: RequestValidationError,
):
    """记录请求校验失败的字段位置，不记录用户提交的偏好内容。"""

    # 只记录错误位置、类型和说明，避免把用户输入内容写进日志。
    errors = [
        {
            "loc": error.get("loc"),
            "type": error.get("type"),
            "msg": error.get("msg"),
        }
        for error in exception.errors()
    ]

    logger.warning(
        "Agent 请求参数校验失败：method=%s path=%s query=%s errors=%s",
        request.method,
        request.url.path,
        request.url.query,
        errors,
    )

    return JSONResponse(
        status_code=422,
        content={"detail": errors},
    )
class PreferenceContentRequest(BaseModel):
    """Java 后端转发的偏好修改内容。"""

    # 偏好内容不能为空，长度不能超过数据库字段限制。
    content: str = Field(min_length=1, max_length=255)


def verify_context_key(supplied_key: str | None) -> None:
    """验证请求是否来自配置了共享密钥的 Java 后端。"""

    if (
        not AGENT_CONTEXT_API_KEY
        or not supplied_key
        or not hmac.compare_digest(
            AGENT_CONTEXT_API_KEY,
            supplied_key,
        )
    ):
        raise HTTPException(
            status_code=403,
            detail="内部 Agent 请求认证失败",
        )

def authorize_retrieval_cases(
    context_key: str | None = Header(default=None, alias="X-Agent-Context-Key"),
) -> None:
    verify_context_key(context_key)


app.include_router(retrieval_cases_router, dependencies=[Depends(authorize_retrieval_cases)])


@app.get("/internal/models")
def list_chat_models(
    context_key: str | None = Header(default=None, alias="X-Agent-Context-Key"),
):
    verify_context_key(context_key)
    items = configured_chat_models()
    for item in items:
        prices = MODEL_PRICES.get((item["provider"], item["model"]))
        if prices is not None:
            input_price, output_price = prices
            item["inputPricePerMillion"] = format(input_price, "f")
            item["outputPricePerMillion"] = format(output_price, "f")

    return {"items": items}

class ModelConnectionTestRequest(BaseModel):
    model_id: str = Field(alias="modelId", min_length=1, max_length=191)
    prompt_version: int | None = Field(
        default=None, alias="promptVersion", strict=True, ge=1, le=2_147_483_647
    )


@app.post("/internal/models/test")
def test_chat_model(
    payload: ModelConnectionTestRequest,
    context_key: str | None = Header(default=None, alias="X-Agent-Context-Key"),
):
    verify_context_key(context_key)
    selected = next(
        (item for item in configured_chat_models() if item["id"] == payload.model_id),
        None,
    )
    if selected is None:
        raise HTTPException(status_code=400, detail="当前模型不可测试")

    started_at = perf_counter()
    code = "ok"
    try:
        reply = create_chat_model(
            selected["provider"], selected["model"], timeout_seconds=5
        ).invoke("Reply only with OK.", max_tokens=16)
        if not content_to_text(reply.content).strip():
            code = "empty_response"
    except APITimeoutError:
        code = "timeout"
    except APIConnectionError:
        code = "connection_failed"
    except APIStatusError as error:
        code = f"http_{error.status_code}"

    return {
        "modelId": payload.model_id,
        "ok": code == "ok",
        "code": code,
        "latencyMs": round((perf_counter() - started_at) * 1000),
    }

@app.get("/internal/evaluation/regression-runs")
def read_regression_runs(
    limit: int = Query(default=10, ge=1, le=50),
    context_key: str | None = Header(default=None, alias="X-Agent-Context-Key"),
):
    """读取回归历史和当前运行状态。"""
    verify_context_key(context_key)
    status = get_regression_run_status()
    return {"items": list_regression_runs(limit), **status}

@app.put("/internal/evaluation/regression-runs/{run_name}/acknowledge")
def confirm_regression_alert(
    run_name: str,
    context_key: str | None = Header(default=None, alias="X-Agent-Context-Key"),
):
    verify_context_key(context_key)
    try:
        acknowledged_at = acknowledge_regression_alert(run_name)
    except (OSError, KeyError, TypeError, json.JSONDecodeError) as error:
        logger.exception("保存回归告警确认失败")
        raise HTTPException(503, "暂时无法保存告警确认") from error
    except ValueError as error:
        raise HTTPException(409, str(error)) from error

    if acknowledged_at is None:
        raise HTTPException(404, "回归记录不存在")
    return {"runName": run_name, "acknowledgedAt": acknowledged_at}


@app.post("/internal/evaluation/regression-runs", status_code=202)
def create_regression_run(
    context_key: str | None = Header(default=None, alias="X-Agent-Context-Key"),
):
    """接受启动请求，由子进程执行回归。"""
    verify_context_key(context_key)

    try:
        started = start_regression_run()
    except OSError as error:
        logger.exception("无法启动检索回归检查")
        raise HTTPException(status_code=503, detail="回归检查暂时无法启动") from error

    if not started:
        raise HTTPException(status_code=409, detail="已有回归检查正在运行")

    return {"accepted": True}

class CostRunRequest(BaseModel):
    model_id: str = Field(alias="modelId", min_length=1, max_length=191)
    prompt_version: int | None = Field(
        default=None, alias="promptVersion", strict=True, ge=1, le=2_147_483_647
    )

@app.get("/internal/evaluation/cost-runs")
def read_cost_run(
    context_key: str | None = Header(default=None, alias="X-Agent-Context-Key"),
):
    verify_context_key(context_key)
    return get_cost_run_status()


class CostSimulationRequest(CostRunRequest):
    expected_output_tokens: int = Field(
        alias="expectedOutputTokens", strict=True, ge=1, le=2_147_483_647
    )


@app.post("/internal/evaluation/cost-runs", status_code=202)
def create_cost_run(
    payload: CostRunRequest,
    context_key: str | None = Header(default=None, alias="X-Agent-Context-Key"),
):
    verify_context_key(context_key)
    return accept_cost_run(payload)


@app.post("/internal/evaluation/cost-runs/simulation", status_code=202)
def create_cost_simulation(
    payload: CostSimulationRequest,
    context_key: str | None = Header(default=None, alias="X-Agent-Context-Key"),
):
    verify_context_key(context_key)
    return accept_cost_run(payload, expected_output_tokens=payload.expected_output_tokens)


def accept_cost_run(
    payload: CostRunRequest, *, expected_output_tokens: int | None = None
) -> dict:
    model = resolve_chat_model(payload.model_id)
    if model not in MODEL_PRICES:
        raise HTTPException(status_code=400, detail="所选模型未配置估算单价")

    try:
        started = start_cost_run(
            payload.model_id, payload.prompt_version,
            expected_output_tokens=expected_output_tokens,
        )
    except OSError as error:
        logger.exception("无法启动成本评测")
        raise HTTPException(status_code=503, detail="成本评测暂时无法启动") from error

    if not started:
        raise HTTPException(status_code=409, detail="已有成本评测正在运行")

    return {
        "accepted": True,
        "modelId": payload.model_id,
        "mode": "simulation" if expected_output_tokens is not None else "real",
    }



@app.get("/internal/evaluation/cost-cases")
def read_cost_cases(
    context_key: str | None = Header(default=None, alias="X-Agent-Context-Key"),
):
    verify_context_key(context_key)
    try:
        items = load_cost_cases()
    except (OSError, ValueError) as error:
        logger.exception("无法读取成本评测题库")
        raise HTTPException(status_code=503, detail="成本评测题库暂不可用") from error

    return {"items": [{"id": item["id"], "question": item["question"]} for item in items]}

class CostCaseCreateRequest(BaseModel):
    question: str = Field(min_length=1, max_length=2000)


class CostCaseUpdateRequest(CostCaseCreateRequest):
    case_id: str = Field(alias="caseId", min_length=1)


@app.post("/internal/evaluation/cost-cases", status_code=201)
def create_cost_case(
    payload: CostCaseCreateRequest,
    context_key: str | None = Header(default=None, alias="X-Agent-Context-Key"),
):
    verify_context_key(context_key)
    return save_cost_case(payload.question)


@app.put("/internal/evaluation/cost-cases")
def edit_cost_case(
    payload: CostCaseUpdateRequest,
    context_key: str | None = Header(default=None, alias="X-Agent-Context-Key"),
):
    verify_context_key(context_key)
    return save_cost_case(payload.question, payload.case_id)


def save_cost_case(question: str, case_id: str | None = None) -> dict:
    question = question.strip()
    if not question:
        raise HTTPException(status_code=400, detail="请输入题目")

    try:
        case = add_cost_case(question) if case_id is None else update_cost_case(case_id, question)
    except (OSError, ValueError) as error:
        logger.exception("保存成本评测用例失败")
        raise HTTPException(status_code=503, detail="成本评测题库暂时无法保存") from error

    if case is None:
        raise HTTPException(status_code=404, detail="未找到该评测用例")
    return case



@app.delete("/internal/evaluation/cost-cases")
def delete_cost_case(
    case_id: str = Query(alias="caseId", min_length=1),
    context_key: str | None = Header(default=None, alias="X-Agent-Context-Key"),
):
    verify_context_key(context_key)
    try:
        case = remove_cost_case(case_id)
    except LastCostCaseError as error:
        raise HTTPException(status_code=409, detail=str(error)) from error
    except (OSError, ValueError) as error:
        logger.exception("删除成本评测用例失败")
        raise HTTPException(status_code=503, detail="成本评测题库暂时无法保存") from error

    if case is None:
        raise HTTPException(status_code=404, detail="未找到该评测用例")
    return case



@app.get("/internal/evaluation/cost-reports")
def read_cost_reports(
    limit: int = Query(default=10, ge=1, le=50),
    context_key: str | None = Header(default=None, alias="X-Agent-Context-Key"),
):
    verify_context_key(context_key)
    return {"items": list_cost_reports(limit)}

@app.get("/internal/evaluation/cost-reports/{report_name}")
def read_cost_report(
    report_name: str,
    context_key: str | None = Header(default=None, alias="X-Agent-Context-Key"),
):
    verify_context_key(context_key)
    try:
        report = get_cost_report(report_name)
    except (OSError, ValueError, KeyError, TypeError) as error:
        logger.exception("读取成本评测报告详情失败")
        raise HTTPException(
            status_code=503, detail="成本评测报告暂时无法读取"
        ) from error

    if report is None:
        raise HTTPException(status_code=404, detail="未找到成本评测报告")
    return report



@app.get("/internal/evaluation/reports")
def read_retrieval_reports(
    limit: int = Query(default=10, ge=1, le=50),
    context_key: str | None = Header(
        default=None,
        alias="X-Agent-Context-Key",
    ),
):
    """返回最近的检索评测报告摘要，供 Java 后端读取。"""
    # 复用 Agent 现有的服务间密钥校验，通过后才读取报告。
    verify_context_key(context_key)
    return {"items": list_retrieval_reports(limit)}


@app.get("/internal/evaluation/reports/{report_name}")
def read_retrieval_report(
    report_name: str,
    context_key: str | None = Header(default=None, alias="X-Agent-Context-Key"),
):
    """读取单份检索评测报告，供 Java 后端展示逐题结果。"""
    # 沿用报告列表接口的内部密钥校验，验证后才读取文件。
    verify_context_key(context_key)

    try:
        report = get_retrieval_report(report_name)
    except (OSError, ValueError, KeyError, TypeError) as error:
        logger.exception("读取检索评测报告详情失败")
        raise HTTPException(status_code=503, detail="评测报告暂时无法读取") from error

    if report is None:
        raise HTTPException(status_code=404, detail="未找到评测报告")

    return report


def estimate_invocation_cost(
    provider: str, model: str, input_tokens: int, output_tokens: int,
) -> Decimal | None:
    prices = MODEL_PRICES.get((provider, model))
    if prices is None:
        return None

    input_price, output_price = prices
    return (input_tokens * input_price + output_tokens * output_price) / 1_000_000


class CacheStats(BaseModel):
    hits: int
    misses: int
    hitRate: float
    entries: int
    maxEntries: int
    ttlSeconds: int
    coalescedRequests: int = 0


class RagCacheStats(CacheStats):
    embedding: CacheStats | None = None

@app.get("/internal/cache/rag")
def read_rag_cache_stats(
    context_key: str | None = Header(default=None, alias="X-Agent-Context-Key"),
):
    verify_context_key(context_key)
    try:
        with urlopen(f"{VECTOR_RAG_BASE_URL}/cache/stats", timeout=4) as response:
            rag_stats = RagCacheStats.model_validate(json.load(response))
    except (OSError, ValueError):
        rag_stats = None

    metrics = {
        "ragAvailable": rag_stats is not None,
        "evaluationPrompt": get_evaluation_prompt_cache_stats(),
        "activePrompt": get_active_prompt_cache_stats(),
    }
    if rag_stats is not None:
        metrics.update(rag_stats.model_dump())

    return {"items": [metrics]}

def request_rag_index(path: str, *, start: bool = False) -> dict:
    url = f"{VECTOR_RAG_BASE_URL}{path}"
    request = UrlRequest(
        url,
        data=b'{"reason":"manual-admin"}' if start else None,
        headers={"Content-Type": "application/json"} if start else {},
    )
    try:
        with urlopen(request, timeout=4) as response:
            result = json.load(response)
        if not isinstance(result, dict) or not isinstance(result.get("rebuild"), dict):
            raise ValueError("RAG 重建状态格式错误")
        return result
    except HTTPError as error:
        if error.code == 409:
            raise HTTPException(status_code=409, detail="索引重建正在运行") from error
        raise HTTPException(status_code=503, detail="RAG 索引服务暂不可用") from error
    except (OSError, ValueError) as error:
        raise HTTPException(status_code=503, detail="RAG 索引服务暂不可用") from error


@app.get("/internal/evaluation/index")
def read_rag_index(
    context_key: str | None = Header(default=None, alias="X-Agent-Context-Key"),
) -> dict:
    verify_context_key(context_key)
    return request_rag_index("/rebuild/status")


@app.post("/internal/evaluation/index/rebuild", status_code=202)
def start_rag_index_rebuild(
    context_key: str | None = Header(default=None, alias="X-Agent-Context-Key"),
) -> dict:
    verify_context_key(context_key)
    return request_rag_index("/rebuild/jobs", start=True)



@app.post("/internal/cache/prompts/active/invalidate", status_code=204)
def clear_active_prompt_cache(
    context_key: str | None = Header(default=None, alias="X-Agent-Context-Key"),
    evaluation: bool = False,
):
    verify_context_key(context_key)
    invalidate_active_prompt_cache()
    if evaluation:
        invalidate_evaluation_prompt_cache()

@app.get("/internal/audit/prompt-metrics")
def read_prompt_online_metrics(
    days: int = Query(default=7, ge=1, le=90),
    context_key: str | None = Header(default=None, alias="X-Agent-Context-Key"),
):
    verify_context_key(context_key)
    try:
        items = list_prompt_online_metrics(days)
    except pymysql.MySQLError as error:
        logger.exception("读取提示词线上指标失败")
        raise HTTPException(503, "暂时无法读取提示词线上指标") from error

    minimum_sample_size = 30
    for item in items:
        for field in (
            "requestCount", "errorCount", "modelCalls", "inputTokens",
            "outputTokens", "averageLatencyMs", "p95LatencyMs",
        ):
            item[field] = int(item[field])
        item["errorRate"] = item["errorCount"] / item["requestCount"]
        cost = estimate_invocation_cost(
            item["provider"], item["model"], item["inputTokens"], item["outputTokens"],
        )
        item["estimatedCost"] = format(cost, "f") if cost is not None else None
    return {"items": items, "days": days, "minimumSampleSize": minimum_sample_size}



@app.get("/internal/audit/model-invocations")
def read_model_invocations(
    limit: int = Query(default=20, ge=1, le=50),
    model_id: str | None = Query(default=None, alias="modelId", min_length=1, max_length=191),
        status: Literal["all", "success", "error", "budget", "cancelled", "stream_error"] = Query(default="all"),
        days: int = Query(default=0, ge=0, le=90),
        page: int = Query(default=1, ge=1, le=2_147_483_647),
        trace_id: str | None = Query(default=None, alias="traceId", max_length=191),
        fallback_only: bool = Query(default=False, alias="fallbackOnly"),
    context_key: str | None = Header(default=None, alias="X-Agent-Context-Key"),
):
    verify_context_key(context_key)
    provider = model = None
    if model_id is not None:
        provider, _, model = model_id.partition(":")
        if not provider or not model:
            raise HTTPException(status_code=400, detail="模型 ID 格式有误")
    try:
        report = list_model_invocations(
            limit,
            provider=provider,
            model=model,
            status=None if status == "all" else status,
            days=days,
            offset=(page - 1) * limit,
            trace_id=(trace_id or "").strip() or None,
            fallback_only=fallback_only,
        )
        total_cost = Decimal("0")
        for usage in report.pop("modelUsage"):
            if usage["callCount"] == 0:
                continue
            cost = estimate_invocation_cost(
                usage["provider"], usage["model"],
                usage["inputTokenCount"], usage["outputTokenCount"],
            )
            if cost is None:
                total_cost = None
                break
            total_cost += cost

        report["summary"]["estimatedCost"] = (
            format(total_cost, "f") if total_cost is not None else None
        )

        for item in report["items"]:
            cost = None
            if item["modelCalls"] > 0:
                cost = estimate_invocation_cost(
                    item["provider"], item["model"],
                    item["inputTokens"], item["outputTokens"],
                )
            item["estimatedCost"] = format(cost, "f") if cost is not None else None

        return report
    except (pymysql.MySQLError, ValueError) as error:
        logger.exception("查询最近模型调用失败")
        raise HTTPException(status_code=503, detail="模型调用记录暂时无法读取") from error



@app.get("/internal/audit/executions/{trace_id}")
def read_execution_audit(
    trace_id: str = Path(min_length=1, max_length=191),
    context_key: str | None = Header(
        default=None,
        alias="X-Agent-Context-Key",
    ),
):
    """供经过内部认证的后端查询单次 Agent 执行记录。"""

    # 复用现有服务间认证，校验通过后才查询数据库。
    verify_context_key(context_key)

    try:
        record = get_execution_audit(trace_id)
    except (pymysql.MySQLError, ValueError) as error:
        logger.exception("查询 Agent 审计失败，trace_id=%s", trace_id)
        raise HTTPException(
            status_code=503,
            detail="审计记录暂时无法读取",
        ) from error

    if record is None:
        raise HTTPException(status_code=404, detail="未找到该审计记录")

    return record
@app.get("/internal/usage/daily")
def read_daily_usage(
    user_id: int = Query(ge=1),
    context_key: str | None = Header(default=None, alias="X-Agent-Context-Key"),
):
    verify_context_key(context_key)
    try:
        return get_daily_quota_status(user_id)
    except (pymysql.MySQLError, ValueError) as error:
        logger.exception("读取每日用量失败，user_id=%s", user_id)
        raise HTTPException(
            status_code=503, detail="暂时无法读取今日 AI 用量"
        ) from error
class UserQuotaRequest(BaseModel):
    dailyCostLimit: Decimal | None = Field(default=None, ge=0, max_digits=18, decimal_places=8)
    requestsPerMinute: int | None = Field(default=None, strict=True, ge=1, le=600)
    concurrentStreams: int | None = Field(default=None, strict=True, ge=1, le=20)
    dailyTokenLimit: int | None = Field(default=None, strict=True, ge=0, le=100_000_000)


@app.put("/internal/usage/daily-limit/{user_id}", status_code=204)
def update_daily_cost_limit(
    payload: UserQuotaRequest,
    user_id: int = Path(ge=1, le=9223372036854775807),
    context_key: str | None = Header(default=None, alias="X-Agent-Context-Key"),
) -> None:
    verify_context_key(context_key)
    try:
        set_user_quota(user_id, payload.model_dump(exclude_unset=True))
    except pymysql.MySQLError as error:
        logger.exception("保存用户 AI 配额失败，user_id=%s", user_id)
        raise HTTPException(
            status_code=503, detail="暂时无法保存 AI 配额"
        ) from error

class MemorySettingsRequest(BaseModel):
    enabled: StrictBool


@app.get("/internal/memory/settings")
def read_memory_settings(
    user_id: int = Query(ge=1),
    context_key: str | None = Header(None, alias="X-Agent-Context-Key"),
):
    verify_context_key(context_key)
    try:
        return {"enabled": user_preference_memory.get_enabled(user_id)}
    except pymysql.MySQLError as error:
        logger.exception("读取音乐偏好设置失败")
        raise HTTPException(503, "暂时无法读取音乐偏好设置") from error


@app.put("/internal/memory/settings")
def update_memory_settings(
    payload: MemorySettingsRequest,
    user_id: int = Query(ge=1),
    context_key: str | None = Header(None, alias="X-Agent-Context-Key"),
):
    verify_context_key(context_key)
    try:
        user_preference_memory.set_enabled(user_id, payload.enabled)
        return {"enabled": payload.enabled}
    except pymysql.MySQLError as error:
        logger.exception("保存音乐偏好设置失败")
        raise HTTPException(503, "暂时无法保存音乐偏好设置") from error


@app.delete("/internal/memory/preferences")
def clear_user_preferences(
    user_id: int = Query(ge=1),
    context_key: str | None = Header(None, alias="X-Agent-Context-Key"),
):
    verify_context_key(context_key)
    try:
        return {"deletedCount": user_preference_memory.clear_preferences(user_id)}
    except pymysql.MySQLError as error:
        logger.exception("清空音乐偏好失败")
        raise HTTPException(503, "暂时无法清空音乐偏好") from error


@app.get("/internal/memory/preferences")
def list_user_preferences(
    user_id: int = Query(ge=1),
    context_key: str | None = Header(
        default=None,
        alias="X-Agent-Context-Key",
    ),
):
    """列出 Java 后端指定的当前用户偏好。"""

    verify_context_key(context_key)
    return {
        "items": user_preference_memory.list_preferences(user_id),
    }


@app.post("/internal/memory/preferences/{preference_id}")
def update_user_preference(
    preference_id: int,
    payload: PreferenceContentRequest,
    # 用户 ID 从 URL 查询参数读取，由 Java 后端依据登录态提供。
    user_id: int = Query(ge=1),
    context_key: str | None = Header(
        default=None,
        alias="X-Agent-Context-Key",
    ),
):
    """更新指定用户自己的音乐偏好。"""

    verify_context_key(context_key)

    if preference_id < 1:
        raise HTTPException(
            status_code=400,
            detail="偏好 ID 必须是正整数",
        )

    # 存储层同时按用户 ID 和偏好 ID 更新，避免跨用户修改。
    updated = user_preference_memory.update_preference(
        user_id,
        preference_id,
        payload.content,
    )
    return {"updated": updated}
@app.post("/internal/memory/preferences/{preference_id}/reactivate")
def reactivate_user_preference(
    preference_id: int = Path(ge=1),
    user_id: int = Query(ge=1),
    context_key: str | None = Header(None, alias="X-Agent-Context-Key"),
):
    verify_context_key(context_key)
    try:
        return {"reactivated": user_preference_memory.reactivate_preference(user_id, preference_id)}
    except pymysql.MySQLError as error:
        logger.exception("重新启用音乐偏好失败")
        raise HTTPException(503, "暂时无法重新启用音乐偏好") from error


@app.delete("/internal/memory/preferences/{preference_id}")
def delete_user_preference(
    preference_id: int,
    # 从 URL 的 ?user_id=... 参数读取用户 ID，并确保它是正整数。
    user_id: int = Query(ge=1),
    context_key: str | None = Header(
        default=None,
        alias="X-Agent-Context-Key",
    ),
):
    """删除指定用户自己的音乐偏好。"""

    verify_context_key(context_key)

    if preference_id < 1:
        raise HTTPException(
            status_code=400,
            detail="偏好 ID 必须是正整数",
        )

    # 同时传入用户 ID 和偏好 ID，确保只能删除该用户自己的记录。
    deleted = user_preference_memory.delete_preference(
        user_id,
        preference_id,
    )
    return {"deleted": deleted}
def encode_sse_event(event_name: str, event_data: dict) -> str:
    """把事件名称和数据转换为 SSE 文本。"""

    # 保留中文，并将数据编码成 JSON。
    json_data = json.dumps(event_data, ensure_ascii=False)

    # SSE 以空行结束一条事件。
    return f"event: {event_name}\ndata: {json_data}\n\n"


@app.get("/health")
def health():
    """返回当前模型的配置状态。"""
    api_key, base_url = get_provider_connection(LLM_PROVIDER) or ("", "")
    return {
        "status": "ready",
        "provider": LLM_PROVIDER,
        "model": LLM_MODEL,
        "configured": bool(api_key and base_url and LLM_MODEL),
        "baseUrl": base_url,
    }



def record_chat_audit(
    trace_id: str,
    started_at: float,
    state: dict | None = None,
    *,
    error_code: str = "",
    user_id: int | None = None,
    requested_model: tuple[str, str] = (LLM_PROVIDER, LLM_MODEL),
        first_token_ms: int | None = None,
        stream_event_count: int | None = None,
        stream_char_count: int | None = None,
) -> None:
    """保存聊天执行摘要，图提前失败时也能记录耗时和错误码。"""

    summary = (state or {}).get("execution_summary", {})

    # 图提前中断时可能没有最终摘要。用 summary_unavailable 标记这类记录。
    save_execution_audit(
        trace_id=trace_id,
        user_id=user_id,
        request_id=trace_id,
        provider=summary.get("provider", requested_model[0]),
        model=summary.get("model", requested_model[1]),
        requested_model_id=":".join(requested_model),
        fallback_reason=summary.get("fallback_reason"),
        selected_strategy=summary.get("selected_strategy", ""),
        strategy_reason=summary.get("strategy_reason", "summary_unavailable"),
        # 图提前失败、没有执行摘要时，用 none 表示版本未知。
        prompt_version=summary.get("prompt_version", "none"),
        tool_calls=summary.get("tool_calls", 0),
        tool_rounds=summary.get("tool_rounds", 0),
        tool_executions=summary.get("tool_executions", []),
        agent_steps=summary.get("agent_steps", []),
        model_calls=summary.get("model_calls", 0),
        input_tokens=summary.get("input_tokens", 0),
        output_tokens=summary.get("output_tokens", 0),
        total_tokens=summary.get("total_tokens", 0),
        usage_source=summary.get("usage_source"),
        stop_reason=summary.get("stop_reason", ""),
        latency_ms=round((perf_counter() - started_at) * 1000),
        first_token_ms=first_token_ms,
        stream_event_count=stream_event_count,
        stream_char_count=stream_char_count,
        error_code=error_code,
    )

@app.post("/chat", response_model=ChatResponse)
def chat(
    payload: ChatRequest,
    context_key: str | None = Header(default=None, alias="X-Agent-Context-Key"),
):
    if payload.user_id is not None:
        verify_context_key(context_key)
    return run_chat(payload, capture_preferences=True)


def resolve_chat_model(model_id: str) -> tuple[str, str]:
    if not model_id:
        return LLM_PROVIDER, LLM_MODEL

    for item in configured_chat_models():
        if item["id"] == model_id:
            return item["provider"], item["model"]

    raise HTTPException(
        status_code=400,
        detail="会话选中的模型已不可用，请改用系统默认模型",
    )


class ReplayChatRequest(ChatRequest):
    model_id: str = Field(default="", max_length=191)
    prompt_version: int | None = Field(default=None, ge=1)
    strategy: Literal["auto", "direct", "react"] = "auto"


class ChatExecutionResponse(ChatResponse):
    promptVersion: str | None = None
    strategy: str | None = None
    inputTokens: int = 0
    outputTokens: int = 0
    estimatedCost: Decimal | None = None

@app.post("/internal/chat/replay", response_model=ChatExecutionResponse)
def replay_chat(
    payload: ReplayChatRequest,
    context_key: str | None = Header(default=None, alias="X-Agent-Context-Key"),
):
    verify_context_key(context_key)
    return run_chat(
        payload,
        capture_preferences=False,
        replay_prompt_version=payload.prompt_version,
        replay_strategy=payload.strategy,
        primary_model=resolve_chat_model(payload.model_id),
    )


def run_chat(
    payload: ChatRequest,
    *,
    capture_preferences: bool,
    replay_prompt_version: int | None = None,
        replay_strategy: str = "auto",
    primary_model: tuple[str, str] = (LLM_PROVIDER, LLM_MODEL),
):
    """执行一次非流式聊天并记录审计。"""
    # 每轮请求生成一个追踪 ID，并用单调时钟计算耗时。
    trace_id = uuid4().hex
    started_at = perf_counter()
    try:
        # 按后端确认的用户 ID 读取偏好，不使用模型或请求消息中的身份。
        user_preferences, memory_revision = user_preference_memory.load_context(
            payload.user_id,
            payload.message,
            track_access=capture_preferences,
        )

        result = agent_graph.invoke({
            "replay_prompt_version": replay_prompt_version,
            "replay_strategy": replay_strategy,
            "primary_model": primary_model,
            "user_preferences": user_preferences,
            # 传入本轮问题。
            "message": payload.message.strip(),

            # 将 Pydantic 历史消息转换为普通字典，交给 LangGraph。
            "history": [
                item.model_dump()
                for item in payload.history
            ],

            # 初始化最终回答。
            "answer": "",
            # 将后端传来的用户身份放入 Agent 状态，供后续用户级工具使用。
            "user_id": payload.user_id
        })
        answer = result["answer"]
        if capture_preferences:
            user_preference_memory.capture(
                payload.user_id,
                payload.message.strip(),
                memory_revision,
            )

        summary = result.get("execution_summary", {})
        provider = summary.get("provider", primary_model[0])
        model = summary.get("model", primary_model[1])
        input_tokens = summary.get("input_tokens", 0)
        output_tokens = summary.get("output_tokens", 0)
        response = ChatExecutionResponse(
            promptVersion=summary.get("prompt_version"),
            strategy=summary.get("selected_strategy"),
            inputTokens=input_tokens,
            outputTokens=output_tokens,
            estimatedCost=estimate_invocation_cost(provider, model, input_tokens, output_tokens),
            traceId=trace_id,
            answer=answer,
            songs=result.get("songs", []),
            provider=summary.get("provider", primary_model[0]),
            model=summary.get("model", primary_model[1]),
        )
        record_chat_audit(trace_id, started_at, result, requested_model=primary_model)
        return response
    except ValueError as error:
        record_chat_audit(trace_id, started_at, error_code="VALUE_ERROR", requested_model=primary_model)
        # 空消息等用户输入问题返回 HTTP 400。
        raise HTTPException(
            status_code=400,
            detail=str(error),
        ) from error

    except RuntimeError as error:
        record_chat_audit(trace_id, started_at, error_code="RUNTIME_ERROR", requested_model=primary_model)
        # 服务商或 API Key 配置问题返回 HTTP 503。
        raise HTTPException(
            status_code=503,
            detail=str(error),
        ) from error

    except Exception as error:
        record_chat_audit(trace_id, started_at, error_code="UNEXPECTED_ERROR", requested_model=primary_model)
        # 详细异常留在服务端日志，不把内部信息返回给调用方。
        logger.exception("DeepSeek 普通聊天调用失败")

        raise HTTPException(
            status_code=502,
            detail=f"模型调用失败：{type(error).__name__}",
        ) from error


class StreamChatRequest(ChatRequest):
    model_id: str = Field(default="", max_length=191)
    conversation_summary: str = Field(default="", max_length=2000)

active_chat_streams: dict[str, tuple[int, Event]] = {}
active_chat_streams_lock = Lock()


@app.delete("/internal/chat/streams/{trace_id}", status_code=204)
def cancel_chat_stream(
    trace_id: str,
    user_id: int = Query(gt=0),
    context_key: str | None = Header(default=None, alias="X-Agent-Context-Key"),
):
    verify_context_key(context_key)
    with active_chat_streams_lock:
        stream = active_chat_streams.get(trace_id)
        if stream is None or stream[0] != user_id:
            raise HTTPException(status_code=404, detail="流式请求已结束或不存在")
        stream[1].set()



class ChatStreamingResponse(StreamingResponse):
    def __init__(self, events):
        super().__init__(
            events,
            media_type="text/event-stream",
            headers={"Cache-Control": "no-cache", "X-Accel-Buffering": "no"},
        )
        self.events = events

    async def __call__(self, scope, receive, send):
        try:
            await super().__call__(scope, receive, send)
        finally:
            with CancelScope(shield=True):
                await to_thread.run_sync(self.events.close)



@app.post("/chat/stream")
def chat_stream(
    payload: StreamChatRequest,
    context_key: str | None = Header(default=None, alias="X-Agent-Context-Key"),
):
    """使用会话模型，以 SSE 事件逐段返回回答。"""
    if payload.user_id is not None or payload.model_id or payload.conversation_summary:
        verify_context_key(context_key)

    primary_model = resolve_chat_model(payload.model_id)



    def generate_events() -> Iterator[str]:
        """依次生成 start、delta、done 或 error 事件。"""

        trace_id = uuid4().hex
        started_at = perf_counter()
        user_id = payload.user_id
        if user_id is not None:
            try:
                acquire_chat_quota(user_id)
            except ChatQuotaExceeded as error:
                record_quota_event(user_id, error)
                yield encode_sse_event("error", {
                    "traceId": trace_id,
                    "code": error.code,
                    "message": str(error),
                })
                return
            except (pymysql.MySQLError, ValueError):
                logger.exception("读取每日用量失败，user_id=%s", user_id)
                yield encode_sse_event("error", {
                    "traceId": trace_id,
                    "code": "DAILY_USAGE_UNAVAILABLE",
                    "message": "暂时无法检查今日 AI 额度，请稍后重试。",
                })
                return

        stop_event = Event()
        if user_id is not None:
            with active_chat_streams_lock:
                active_chat_streams[trace_id] = (user_id, stop_event)


        first_token_ms = None
        stream_event_count = 0
        stream_char_count = 0
        final_state = None
        stream_usage_snapshot = {}
        def record_failed_stream(code: str) -> None:
            summary = {
                key: stream_usage_snapshot[key]
                for key in ("prompt_version", "provider", "model", "fallback_reason")
                if key in stream_usage_snapshot
            }
            record_chat_audit(
                trace_id, started_at, {"execution_summary": summary}, error_code=code,
                user_id=user_id, requested_model=primary_model,
                first_token_ms=first_token_ms,
                stream_event_count=stream_event_count, stream_char_count=stream_char_count,
            )

        def record_cancelled_stream() -> None:
            summary = (final_state or {}).get("execution_summary", {}).copy()
            if "model_usage" in stream_usage_snapshot:
                previous = stream_usage_snapshot["model_usage"]
                if summary.get("model_calls", 0) <= previous["model_calls"]:
                    usage = stream_usage_snapshot["provider_usage"]
                    usage_source = "provider"
                    if usage is None:
                        input_tokens = (stream_usage_snapshot["input_units"] + 9) // 10
                        output_tokens = (stream_usage_snapshot["output_units"] + 9) // 10
                        usage = {
                            "input_tokens": input_tokens,
                            "output_tokens": output_tokens,
                            "total_tokens": input_tokens + output_tokens,
                        }
                        usage_source = "estimated"

                    summary.update(
                        provider=stream_usage_snapshot["provider"],
                        model=stream_usage_snapshot["model"],
                        fallback_reason=stream_usage_snapshot["fallback_reason"],
                        model_calls=previous["model_calls"],
                        input_tokens=previous["input_tokens"] + usage["input_tokens"],
                        output_tokens=previous["output_tokens"] + usage["output_tokens"],
                        total_tokens=previous["total_tokens"] + usage["total_tokens"],
                        usage_source=usage_source,
                    )

            record_chat_audit(
                trace_id,
                started_at,
                {"execution_summary": summary},
                error_code="CLIENT_CANCELLED",
                user_id=payload.user_id,
                requested_model=primary_model,
                first_token_ms=first_token_ms,
                stream_event_count=stream_event_count,
                stream_char_count=stream_char_count,
            )

        try:
            start_event = StreamStartEvent(
                traceId=trace_id,
                provider=primary_model[0],
                model=primary_model[1],
            )
            yield encode_sse_event("start", start_event.model_dump())
            # 流式请求同样按当前登录用户读取已有偏好。
            user_preferences, memory_revision = user_preference_memory.load_context(
                payload.user_id,
                payload.message,
                track_access=True,
            )
            initial_state = {
                "user_preferences": user_preferences,
                "conversation_summary": payload.conversation_summary,
                # 传入本轮问题。
                "message": payload.message.strip(),

                # 同样把历史消息传给 LangGraph。
                "history": [
                    item.model_dump()
                    for item in payload.history
                ],
                # 流式聊天也使用后端确认的用户身份。
                "primary_model": primary_model,
                "user_id": payload.user_id,
                "rollout_user_id": payload.user_id,
                "stop_event": stop_event,
                "stream_usage_snapshot": stream_usage_snapshot,
                # 初始化最终回答。
                "answer": "",
                "songs": []
            }

            # 保存图执行后返回的完整状态，供 done 事件使用。
            final_state = initial_state

            # 同时读取 custom 事件和 values 状态更新：
            # custom 携带逐段文本；values 携带节点执行后的完整状态。
            for stream_mode, stream_data in agent_graph.stream(
                    initial_state,
                    stream_mode=["custom", "values"],
            ):
                ensure_stream_active(initial_state)
                if stream_mode == "custom":
                    # custom 模式返回 generate_answer 节点写出的文本片段。
                    delta_event = StreamDeltaEvent(
                        content=stream_data["content"],
                    )
                    if first_token_ms is None and delta_event.content:
                        first_token_ms = int((perf_counter() - started_at) * 1000)
                    stream_event_count += 1
                    stream_char_count += len(delta_event.content)
                    yield encode_sse_event(
                        "delta",
                        delta_event.model_dump(),
                    )

                elif stream_mode == "values":
                    # values 模式返回图执行后的状态，包含完整回答。
                    final_state = stream_data

            with active_chat_streams_lock:
                ensure_stream_active(initial_state)
                active_chat_streams.pop(trace_id, None)
            # 只有 Agent 正常完成回答后，才保存本轮用户表达的偏好。
            user_preference_memory.capture(
                payload.user_id,
                payload.message.strip(),
                memory_revision,
            )
            summary = final_state.get("execution_summary", {})
            done_event = StreamDoneEvent(
                traceId=trace_id,
                answer=final_state["answer"],
                songs=final_state.get("songs", []),
                provider=summary.get("provider", primary_model[0]),
                model=summary.get("model", primary_model[1]),
            )
            done_sse = encode_sse_event("done", done_event.model_dump())
            record_chat_audit(
                trace_id, started_at, final_state,
                user_id=payload.user_id, requested_model=primary_model,
                first_token_ms=first_token_ms,
                stream_event_count=stream_event_count,
                stream_char_count=stream_char_count,
            )
            yield done_sse


        except ChatStreamCancelled:

            record_cancelled_stream()

            yield encode_sse_event("cancelled", {"traceId": trace_id})
        except RuntimeError as error:
            with active_chat_streams_lock:
                active_chat_streams.pop(trace_id, None)
            if stop_event.is_set():
                record_cancelled_stream()
                yield encode_sse_event("cancelled", {"traceId": trace_id})
                return
            record_failed_stream("RUNTIME_ERROR")
            # RuntimeError 包含代码明确生成的可读错误，例如模型未返回有效消息。

            logger.exception("DeepSeek 流式聊天调用失败")

            error_event = StreamErrorEvent(
                traceId=trace_id,
                message=str(error),
            )

            yield encode_sse_event("error", error_event.model_dump())


        except Exception as error:
            with active_chat_streams_lock:
                active_chat_streams.pop(trace_id, None)
            if stop_event.is_set():
                record_cancelled_stream()
                yield encode_sse_event("cancelled", {"traceId": trace_id})
                return
            record_failed_stream("UNEXPECTED_ERROR")
            # 其他异常仍只向前端返回类型，详细堆栈保留在服务端日志。

            logger.exception("DeepSeek 流式聊天调用失败")

            error_event = StreamErrorEvent(
                traceId=trace_id,
                message=f"模型调用失败：{type(error).__name__}",

            )

            yield encode_sse_event("error", error_event.model_dump())
        finally:
            with active_chat_streams_lock:
                active_chat_streams.pop(trace_id, None)
            if user_id is not None:
                release_chat_quota(user_id)

    return ChatStreamingResponse(generate_events())
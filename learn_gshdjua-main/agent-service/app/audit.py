import logging

import pymysql
import json
from app.config import (
    LLM_MODEL,
    LLM_PROVIDER,
    get_mysql_config,
)


logger = logging.getLogger(__name__)


def save_execution_audit(
    *,
    trace_id: str,
    request_id: str,
    selected_strategy: str,
    strategy_reason: str,
    tool_calls: int,
    tool_rounds: int,
    latency_ms: int,
        first_token_ms: int | None = None,
        stream_event_count: int | None = None,
        stream_char_count: int | None = None,
    model_calls: int = 0,
    input_tokens: int = 0,
    output_tokens: int = 0,
    total_tokens: int = 0,
    usage_source: str | None = None,
    tool_executions: list[dict] | None = None,
    stop_reason: str = "",
    error_code: str = "",
    prompt_version: str = "none",
    user_id: int | None = None,
    provider: str = LLM_PROVIDER,
    model: str = LLM_MODEL,
    agent_steps: list[dict] | None = None,
        requested_model_id: str | None = None,
        fallback_reason: str | None = None,
) -> None:
    """保存一次 Agent 请求的执行摘要。"""

    # 调用方传入稳定的错误码，例如模型调用失败时使用 MODEL_ERROR。
    # 审计表只保留执行元数据，避免保存用户问题、回答和工具参数。
    # 会话执行失败时优先记录 error。因预算跳过工具但成功生成回复时记录 budget。
    budget_exceeded = bool(stop_reason)
    if error_code == "CLIENT_CANCELLED":
        status = "cancelled"
    elif error_code:
        status = "error"
    elif budget_exceeded:
        status = "budget"
    else:
        status = "success"

    try:
        # 限制数据库读写等待时间，避免审计存储异常拖慢聊天。
        with pymysql.connect(
            **get_mysql_config(),
            read_timeout=2,
            write_timeout=2,
        ) as connection:
            with connection.cursor() as cursor:
                # 当前策略由 Agent 自动选择，调用预算使用现有默认配置。
                # 工具明细和执行步骤还未接入，先用空 JSON 数组占位。
                cursor.execute(
                    """
                                       INSERT INTO agent_execution_audit (
                        trace_id,
                        request_id,
                        provider,
                        model, requested_model_id, fallback_reason, requested_strategy,
                        selected_strategy, strategy_reason, cost_budget,
                        tool_calls, tool_rounds, tool_executions, agent_steps,
                        model_calls, input_tokens, output_tokens, total_tokens,
                        latency_ms, status, error_code, budget_exceeded, stop_reason,
                        prompt_version, user_id, first_token_ms, stream_event_count,
                        stream_char_count, usage_source
                                        )
                        VALUES (
                        %s, %s, %s, %s, %s, %s, 'auto',
                        %s, %s, 'default',
                        %s, %s, %s, %s,
                        %s, %s, %s, %s,
                                            %s, %s, %s, %s, %s,
                        %s, %s, %s, %s, %s, %s
                    )
                    """,
                    (
                        trace_id,
                        request_id,
                        provider,
                        model,
                        requested_model_id,
                        fallback_reason,
                        selected_strategy,
                        strategy_reason,
                        tool_calls,
                        tool_rounds,
                        # 将工具明细序列化为 JSON，再交给 MySQL 的 JSON 列。
                        json.dumps(tool_executions or []),
                        json.dumps(agent_steps or []),
                        model_calls,
                        input_tokens,
                        output_tokens,
                        total_tokens,
                        latency_ms,
                        status,
                        error_code,
                        budget_exceeded,
                        stop_reason,
                        prompt_version,
                        user_id,
                        first_token_ms,
                        stream_event_count,
                        stream_char_count,
                        usage_source,
                    ),
                )
            connection.commit()
    except (pymysql.MySQLError, ValueError):
        # 审计写入失败时记录追踪 ID，聊天接口仍可继续返回结果。
        logger.exception("保存 Agent 执行审计失败，trace_id=%s", trace_id)


def get_execution_audit(trace_id: str) -> dict | None:
    """按追踪 ID 查询一条 Agent 执行记录。"""

    with pymysql.connect(
        **get_mysql_config(),
        cursorclass=pymysql.cursors.DictCursor,
        read_timeout=2,
        write_timeout=2,
    ) as connection:
        with connection.cursor() as cursor:
            # trace_id 是主键。使用 SQL 参数绑定传入查询值。
            cursor.execute(
                """
                SELECT trace_id AS traceId, request_id AS requestId,
                       provider, model, prompt_version AS promptVersion,
                       selected_strategy AS selectedStrategy,
                       strategy_reason AS strategyReason,
                       tool_calls AS toolCalls, tool_rounds AS toolRounds,
                       tool_executions AS toolExecutions,
                       agent_steps AS agentSteps,
                       model_calls AS modelCalls, input_tokens AS inputTokens,
                       output_tokens AS outputTokens, total_tokens AS totalTokens,
                       latency_ms AS latencyMs, status, error_code AS errorCode,
                       budget_exceeded AS budgetExceeded,
                       stop_reason AS stopReason,
                       created_at AS createdAt
                FROM agent_execution_audit
                WHERE trace_id = %s
                """,
                (trace_id,),
            )
            record = cursor.fetchone()

    # MySQL 驱动返回的是 JSON 字符串，转成列表后调用方可直接读取。
    if record is not None:
        record["toolExecutions"] = json.loads(record["toolExecutions"])
        # MySQL 返回 0 或 1，接口统一返回 JSON 布尔值。
        record["budgetExceeded"] = bool(record["budgetExceeded"])
        agent_steps = record.get("agentSteps")
        if isinstance(agent_steps, str):
            agent_steps = json.loads(agent_steps)
        record["agentSteps"] = agent_steps or []
    return record
def list_model_invocations(
    limit: int,
    *,
    provider: str | None = None,
    model: str | None = None,
    status: str | None = None,
    days: int = 0,
    offset: int = 0,
    trace_id: str | None = None,
    fallback_only: bool = False,
) -> dict:
    stream_error_only = status == "stream_error"
    audit_status = "error" if stream_error_only else status
    conditions = """
                WHERE user_id IS NOT NULL
                    AND (
              model_calls > 0
              OR (status IN ('error', 'cancelled') AND stream_event_count IS NOT NULL)
          )
          AND (%s IS NULL OR (provider = %s AND model = %s))
                   AND (%s IS NULL OR status = %s)
          AND (%s = 0 OR stream_event_count IS NOT NULL)
          AND (%s IS NULL OR created_at >= %s)
                    AND (%s IS NULL OR trace_id = %s)
                              AND (%s = 0 OR requested_model_id <> CONCAT(provider, ':', model))
    """
    with pymysql.connect(
        **get_mysql_config(),
        cursorclass=pymysql.cursors.DictCursor,
        read_timeout=2,
        write_timeout=2,
    ) as connection:
        with connection.cursor() as cursor:
            cutoff = None
            if days:
                cursor.execute("SELECT DATE_SUB(NOW(), INTERVAL %s DAY) AS cutoff", (days,))
                cutoff = cursor.fetchone()["cutoff"]

            filters = (
                provider, provider, model, audit_status, audit_status, stream_error_only,
                cutoff, cutoff, trace_id, trace_id,
                fallback_only,
            )
            cursor.execute(
                """
                SELECT trace_id AS traceId, provider, model,
                                requested_model_id AS requestedModelId,
                                fallback_reason AS fallbackReason,
                       model_calls AS modelCalls, input_tokens AS inputTokens,
                       output_tokens AS outputTokens, latency_ms AS latencyMs,
                                              first_token_ms AS firstTokenMs,
                                           stream_event_count AS streamEventCount,
                       stream_char_count AS streamCharCount,
                                              CASE
                           WHEN stream_event_count IS NULL THEN NULL
                           WHEN status = 'cancelled' THEN 'cancelled'
                           WHEN status = 'error' THEN 'error'
                           ELSE 'completed'
                       END AS streamStatus,
                                              CASE
                           WHEN status IN ('cancelled', 'error')
                               THEN stream_char_count
                           ELSE NULL
                       END AS interruptedAtChars,
                                            COALESCE(
                           usage_source,
                           CASE
                               WHEN status = 'cancelled'
                                   AND input_tokens = 0 AND output_tokens = 0
                                   THEN 'unavailable'
                           END
                       ) AS usageSource,
                                              status, created_at AS createdAt,
                                            agent_steps AS agentSteps,
                                            tool_executions AS toolExecutions,
                       stop_reason AS stopReason
                FROM agent_execution_audit
                               """ + conditions + "ORDER BY created_at DESC, trace_id DESC LIMIT %s OFFSET %s",
                (*filters, limit, offset),
            )
            items = list(cursor.fetchall())

            cursor.execute(
                """
                SELECT provider, model, COUNT(*) AS recordCount,
                                       COUNT(CASE
                           WHEN requested_model_id <> CONCAT(provider, ':', model) THEN 1
                       END) AS fallbackCount,
                                              COUNT(CASE WHEN status = 'cancelled' THEN 1 END) AS cancelledCount,
                       COUNT(CASE WHEN usage_source = 'estimated' THEN 1 END) AS estimatedUsageCount,
                       SUM(model_calls) AS callCount,
                       SUM(input_tokens) AS inputTokenCount,
                                              SUM(output_tokens) AS outputTokenCount,
                       COALESCE(SUM(first_token_ms), 0) AS firstTokenTotalMs,
                       COUNT(first_token_ms) AS firstTokenSampleCount
                FROM agent_execution_audit
                """ + conditions + "GROUP BY provider, model",
                filters,
            )
            model_usage = cursor.fetchall()
    for item in items:
        steps = item["agentSteps"]
        if isinstance(steps, str):
            steps = json.loads(steps)
        if not isinstance(steps, list):
            steps = []

        item["agentSteps"] = [
            {field: step.get(field) for field in ("agent", "status", "durationMs")}
            for step in steps
            if isinstance(step, dict) and step.get("agent")
        ]
        tools = item["toolExecutions"]
        if isinstance(tools, str):
            tools = json.loads(tools)
        if not isinstance(tools, list):
            tools = []

        item["toolExecutions"] = [
            {
                field: tool.get(field)
                for field in ("tool", "round", "success", "durationMs", "errorCode")
            }
            for tool in tools
            if isinstance(tool, dict) and tool.get("tool")
        ]
    summary_fields = (
        "recordCount", "callCount", "inputTokenCount", "outputTokenCount", "fallbackCount",
        "cancelledCount", "estimatedUsageCount",
    )
    summary = {
        field: sum(int(row[field]) for row in model_usage)
        for field in summary_fields
    }
    first_token_total = sum(int(row["firstTokenTotalMs"]) for row in model_usage)
    first_token_count = sum(row["firstTokenSampleCount"] for row in model_usage)
    summary["averageFirstTokenMs"] = first_token_total / first_token_count if first_token_count else 0
    return {"items": items, "summary": summary, "modelUsage": model_usage}

def list_prompt_online_metrics(days: int) -> list[dict]:
    with pymysql.connect(
        **get_mysql_config(),
        cursorclass=pymysql.cursors.DictCursor,
        read_timeout=3,
        write_timeout=3,
    ) as connection:
        with connection.cursor() as cursor:
            cursor.execute(
                """
                WITH ranked AS (
                    SELECT prompt_version, provider, model, status, model_calls,
                           input_tokens, output_tokens, latency_ms,
                           ROW_NUMBER() OVER (
                               PARTITION BY prompt_version, provider, model ORDER BY latency_ms
                           ) AS latency_rank,
                           COUNT(*) OVER (
                               PARTITION BY prompt_version, provider, model
                           ) AS sample_count
                    FROM agent_execution_audit
                    WHERE user_id IS NOT NULL
                      AND stream_event_count IS NOT NULL
                      AND status IN ('success', 'budget', 'error')
                      AND created_at >= DATE_SUB(NOW(), INTERVAL %s DAY)
                )
                SELECT prompt_version AS promptVersion, provider, model,
                       COUNT(*) AS requestCount,
                       SUM(CASE WHEN status = 'error' THEN 1 ELSE 0 END) AS errorCount,
                       COALESCE(SUM(model_calls), 0) AS modelCalls,
                       COALESCE(SUM(input_tokens), 0) AS inputTokens,
                       COALESCE(SUM(output_tokens), 0) AS outputTokens,
                       ROUND(AVG(latency_ms)) AS averageLatencyMs,
                       MAX(CASE WHEN latency_rank = CEIL(sample_count * 0.95)
                                THEN latency_ms END) AS p95LatencyMs
                FROM ranked
                GROUP BY prompt_version, provider, model
                ORDER BY prompt_version, provider, model
                """,
                (days,),
            )
            return list(cursor.fetchall())


def get_daily_token_usage(user_id: int, *, include_blocked: bool = False) -> dict:
    """汇总账号的额度设置和当天各模型的 Token 用量。"""
    with pymysql.connect(
        **get_mysql_config(),
        cursorclass=pymysql.cursors.DictCursor,
        read_timeout=2,
        write_timeout=2,
    ) as connection:
        with connection.cursor() as cursor:
            cursor.execute(
                """
                SELECT CURRENT_DATE() AS usage_date,
                       q.daily_cost_limit, q.requests_per_minute,
                       q.concurrent_streams, q.daily_token_limit,
                       a.provider, a.model,
                       COUNT(a.trace_id) AS request_count,
                       COALESCE(SUM(a.input_tokens), 0) AS input_tokens,
                       COALESCE(SUM(a.output_tokens), 0) AS output_tokens
                FROM (SELECT %s AS user_id) AS u
                LEFT JOIN user_llm_quota AS q ON q.user_id = u.user_id
                LEFT JOIN agent_execution_audit AS a
                       ON a.user_id = u.user_id
                      AND a.created_at >= CURRENT_DATE()
                      AND a.created_at < CURRENT_DATE() + INTERVAL 1 DAY
                GROUP BY q.daily_cost_limit, q.requests_per_minute,
                         q.concurrent_streams, q.daily_token_limit, a.provider, a.model
                """,
                (user_id,),
            )
            rows = cursor.fetchall()
            blocked_count = 0
            if include_blocked:
                cursor.execute(
                    """
                    SELECT COUNT(*) AS blocked_count
                    FROM llm_quota_event
                    WHERE user_id = %s
                      AND created_at >= CURRENT_DATE()
                      AND created_at < CURRENT_DATE() + INTERVAL 1 DAY
                    """,
                    (user_id,),
                )
                blocked_count = cursor.fetchone()["blocked_count"]

    return {
        **rows[0],
        "request_count": sum(row["request_count"] for row in rows),
        "input_tokens": sum(row["input_tokens"] for row in rows),
        "output_tokens": sum(row["output_tokens"] for row in rows),
        "model_usage": [row for row in rows if row["request_count"] > 0],
        "blocked_count": blocked_count,
    }
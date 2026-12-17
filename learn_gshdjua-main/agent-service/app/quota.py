import logging
import os
from collections import Counter, deque
from decimal import Decimal, InvalidOperation
from threading import Lock
from time import monotonic
import pymysql

from app.audit import get_daily_token_usage
from app.config import (
    LLM_FALLBACK_MODEL,
    LLM_FALLBACK_PROVIDER,
    LLM_MODEL,
    LLM_PROVIDER,
    get_mysql_config,
)


def read_amount(name: str, default: str | None = None) -> Decimal:
    raw = os.getenv(name, default)
    if raw is None:
        raise ValueError(f"启用每日费用保护时必须配置 {name}")

    try:
        amount = Decimal(raw)
    except InvalidOperation:
        raise ValueError(f"{name} 必须是有效数字") from None

    if not amount.is_finite() or amount < 0:
        raise ValueError(f"{name} 必须是有限的非负数")

    return amount


DAILY_COST_LIMIT = read_amount("AGENT_DAILY_COST_LIMIT", "0")
MODEL_PRICES: dict[tuple[str, str], tuple[Decimal, Decimal]] = {}
if DAILY_COST_LIMIT > 0:
    MODEL_PRICES = {
        (LLM_PROVIDER, LLM_MODEL): (
            read_amount("AGENT_INPUT_PRICE_PER_MILLION"),
            read_amount("AGENT_OUTPUT_PRICE_PER_MILLION"),
        )
    }
    fallback = (LLM_FALLBACK_PROVIDER, LLM_FALLBACK_MODEL)
    if all(fallback) and fallback not in MODEL_PRICES:
        MODEL_PRICES[fallback] = (
            read_amount("AGENT_FALLBACK_INPUT_PRICE_PER_MILLION"),
            read_amount("AGENT_FALLBACK_OUTPUT_PRICE_PER_MILLION"),
        )

DEFAULT_REQUESTS_PER_MINUTE = 20
DEFAULT_CONCURRENT_STREAMS = 2
DEFAULT_DAILY_TOKEN_LIMIT = 100_000

logger = logging.getLogger(__name__)
quota_lock = Lock()
request_window: deque[tuple[float, int]] = deque()
request_counts: Counter[int] = Counter()
active_stream_counts: Counter[int] = Counter()


def resolve_limit(configured: int | None, default: int) -> int:
    return default if configured is None else int(configured)


def get_daily_quota_status(user_id: int, *, include_blocked: bool = True) -> dict:
    usage = get_daily_token_usage(user_id, include_blocked=include_blocked)
    configured_limit = usage["daily_cost_limit"]
    daily_limit = DAILY_COST_LIMIT
    if daily_limit > 0 and configured_limit is not None:
        daily_limit = configured_limit

    input_tokens = int(usage["input_tokens"])
    output_tokens = int(usage["output_tokens"])
    token_limit = resolve_limit(usage["daily_token_limit"], DEFAULT_DAILY_TOKEN_LIMIT)
    status = {
        "date": usage["usage_date"].isoformat(),
        "requestCount": int(usage["request_count"]),
        "inputTokens": input_tokens,
        "outputTokens": output_tokens,
        "enabled": daily_limit > 0,
        "usedCost": None,
        "dailyLimit": None,
        "configuredDailyLimit": (
            format(configured_limit, "f") if configured_limit is not None else None
        ),
        "remainingCost": None,
        "limitReached": False,
        "configuredRequestsPerMinute": usage["requests_per_minute"],
        "configuredConcurrentStreams": usage["concurrent_streams"],
        "configuredDailyTokenLimit": usage["daily_token_limit"],
        "requestsPerMinute": resolve_limit(
            usage["requests_per_minute"], DEFAULT_REQUESTS_PER_MINUTE
        ),
        "concurrentStreams": resolve_limit(
            usage["concurrent_streams"], DEFAULT_CONCURRENT_STREAMS
        ),
        "dailyTokenLimit": token_limit,
        "tokenLimitReached": token_limit > 0 and input_tokens + output_tokens >= token_limit,
        "blockedCount": int(usage["blocked_count"]),
    }
    if not status["enabled"]:
        return status

    cost = Decimal("0")
    for row in usage["model_usage"]:
        price = MODEL_PRICES.get((row["provider"], row["model"]))
        if price is not None:
            input_price, output_price = price
            cost += row["input_tokens"] * input_price + row["output_tokens"] * output_price
    cost /= 1_000_000
    status.update(
        usedCost=format(cost, "f"),
        dailyLimit=format(daily_limit, "f"),
        remainingCost=format(max(Decimal("0"), daily_limit - cost), "f"),
        limitReached=cost >= daily_limit,
    )
    return status


class ChatQuotaExceeded(Exception):
    def __init__(self, code: str, message: str, limit, current):
        super().__init__(message)
        self.code = code
        self.limit = limit
        self.current = current


def acquire_chat_quota(user_id: int) -> None:
    status = get_daily_quota_status(user_id, include_blocked=False)
    with quota_lock:
        now = monotonic()
        while request_window and request_window[0][0] <= now - 60:
            _, expired_user_id = request_window.popleft()
            request_counts[expired_user_id] -= 1
            if request_counts[expired_user_id] == 0:
                del request_counts[expired_user_id]

        request_count = request_counts[user_id]
        if request_count >= status["requestsPerMinute"]:
            raise ChatQuotaExceeded(
                "REQUEST_RATE_LIMIT", "请求过于频繁，请稍后再试。",
                status["requestsPerMinute"], request_count,
            )

        active_count = active_stream_counts[user_id]
        if active_count >= status["concurrentStreams"]:
            raise ChatQuotaExceeded(
                "CONCURRENT_STREAM_LIMIT", "正在生成的回答过多，请等待已有回答结束。",
                status["concurrentStreams"], active_count,
            )

        if status["tokenLimitReached"]:
            raise ChatQuotaExceeded(
                "DAILY_TOKEN_LIMIT", "今日 AI Token 额度已用完，请明天再试。",
                status["dailyTokenLimit"], status["inputTokens"] + status["outputTokens"],
            )

        if status["limitReached"]:
            raise ChatQuotaExceeded(
                "DAILY_COST_LIMIT_REACHED", "今日 AI 使用额度已用完，请明天再试。",
                status["dailyLimit"], status["usedCost"],
            )

        request_window.append((now, user_id))
        request_counts[user_id] += 1
        active_stream_counts[user_id] += 1


def release_chat_quota(user_id: int) -> None:
    with quota_lock:
        active_stream_counts[user_id] -= 1
        if active_stream_counts[user_id] == 0:
            del active_stream_counts[user_id]


def record_quota_event(user_id: int, error: ChatQuotaExceeded) -> None:
    try:
        with pymysql.connect(**get_mysql_config(), read_timeout=2, write_timeout=2) as connection:
            with connection.cursor() as cursor:
                cursor.execute(
                    """
                    INSERT INTO llm_quota_event (user_id, event_type, limit_value, current_value)
                    VALUES (%s, %s, %s, %s)
                    """,
                    (user_id, error.code, error.limit, error.current),
                )
            connection.commit()
    except pymysql.MySQLError:
        logger.exception("保存配额拦截事件失败，user_id=%s", user_id)


def set_user_quota(user_id: int, values: dict) -> None:
    fields = {
        "dailyCostLimit": "daily_cost_limit",
        "requestsPerMinute": "requests_per_minute",
        "concurrentStreams": "concurrent_streams",
        "dailyTokenLimit": "daily_token_limit",
    }
    columns = [column for field, column in fields.items() if field in values]
    if not columns:
        return

    settings = [values[field] for field in fields if field in values]
    placeholders = ", ".join(["%s"] * (len(columns) + 1))
    assignments = ", ".join(f"{column} = %s" for column in columns)
    with pymysql.connect(**get_mysql_config(), read_timeout=2, write_timeout=2) as connection:
        with connection.cursor() as cursor:
            cursor.execute(
                f"INSERT INTO user_llm_quota (user_id, {', '.join(columns)}) "
                f"VALUES ({placeholders}) ON DUPLICATE KEY UPDATE {assignments}",
                (user_id, *settings, *settings),
            )
        connection.commit()
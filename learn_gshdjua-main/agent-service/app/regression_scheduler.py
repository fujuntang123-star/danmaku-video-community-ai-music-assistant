import asyncio
import logging
import os
from contextlib import asynccontextmanager, suppress
from datetime import datetime, time, timedelta, timezone

from app.regression_jobs import start_regression_run

logger = logging.getLogger(__name__)
BEIJING = timezone(timedelta(hours=8))


def next_run_at(now: datetime, daily_time: time) -> datetime:
    target = now.replace(
        hour=daily_time.hour,
        minute=daily_time.minute,
        second=0,
        microsecond=0,
    )
    # 今天的执行时间已过，就等到明天同一时间。
    return target if target > now else target + timedelta(days=1)


async def run_daily_regression(daily_time: time) -> None:
    while True:
        now = datetime.now(BEIJING)
        target = next_run_at(now, daily_time)
        logger.info("下次定时回归检查（北京时间）：%s", target.strftime("%Y-%m-%d %H:%M"))
        await asyncio.sleep((target - now).total_seconds())

        try:
            # 和页面按钮调用同一个函数，共享任务锁和两份基线。
            if start_regression_run(trigger="scheduled"):
                logger.info("定时回归检查已启动")
            else:
                logger.info("已有回归检查正在运行，跳过本次定时检查")
        except OSError:
            # 例如基线文件缺失。记录原因后，继续等待下一次执行时间。
            logger.exception("定时回归检查启动失败")


@asynccontextmanager
async def regression_lifespan(_app):
    """在 Agent 启动时开启定时循环，关闭时取消等待。"""
    configured_time = os.getenv("REGRESSION_DAILY_TIME", "").strip()
    if not configured_time:
        yield
        return

    try:
        daily_time = datetime.strptime(configured_time, "%H:%M").time()
    except ValueError:
        logger.error("REGRESSION_DAILY_TIME 格式无效，请使用 HH:MM，例如 03:00")
        yield
        return

    task = asyncio.create_task(run_daily_regression(daily_time))
    try:
        yield
    finally:
        task.cancel()
        with suppress(asyncio.CancelledError):
            await task
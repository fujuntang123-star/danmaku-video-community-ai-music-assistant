import json
import logging
import re
from datetime import datetime, timezone
from pathlib import Path
from stat import S_ISREG

logger = logging.getLogger(__name__)

# 使用和评测脚本相同的目录，从其他目录启动 Agent 时也能找到报告。
REPORTS_DIR = Path(__file__).resolve().parents[1] / "evaluation" / "reports"
REPORT_NAME = re.compile(r"(rag|hybrid)-eval-(\d{8}-\d{6}-\d{6})\.json")
COST_REPORT_NAME = re.compile(r"cost-(?:eval|sim)-[0-9]{8}-[0-9]{6}-[0-9]{6}\.json")

def list_retrieval_reports(limit: int) -> list[dict]:
    """从最新到最旧读取向量检索和混合检索的评测摘要。"""
    candidates = []
    for path in REPORTS_DIR.glob("*-eval-*.json"):
        match = REPORT_NAME.fullmatch(path.name)
        if match and path.is_file() and not path.is_symlink():
            kind, timestamp = match.groups()
            candidates.append((timestamp, kind, path))

    # 文件名里的时间格式固定，可以直接按时间倒序排列两类报告。
    candidates.sort(reverse=True)
    items = []
    for _, kind, path in candidates:
        try:
            report = json.loads(path.read_text(encoding="utf-8-sig"))
            summary = report["summary"]
            metric_keys = ("hit_at_1", "hit_at_k") if kind == "rag" else ("passed_cases",)

            # 列表页只取汇总指标。逐题的查询词和歌曲结果保留在报告里。
            item = {
                "reportName": path.name,
                "kind": kind,
                "generatedAt": report["generated_at"],
                "topK": report["top_k"],
                "summary": {key: summary[key] for key in ("total_cases", *metric_keys)},
            }
        except (OSError, ValueError, KeyError, TypeError):
            # 一份报告正在写入或无法解析时，继续读取其他报告。
            logger.warning("暂时无法读取检索评测报告：%s", path.name)
            continue

        items.append(item)
        if len(items) == limit:
            break

    return items


def get_retrieval_report(report_name: str) -> dict | None:
    """按历史列表中的报告名读取逐题结果。"""
    match = REPORT_NAME.fullmatch(report_name)
    if match is None:
        return None

    # 只读取固定目录里的评测报告，和历史列表使用同一套文件名规则。
    path = REPORTS_DIR / report_name
    if path.is_symlink() or not path.is_file():
        return None

    try:
        report = json.loads(path.read_text(encoding="utf-8-sig"))
    except FileNotFoundError:
        # 报告可能在列表加载后被移走。
        return None

    cases = report["cases"]
    if not isinstance(cases, list) or any(not isinstance(case, dict) for case in cases):
        raise ValueError("评测报告缺少有效的用例列表")

    return {"reportName": path.name, "kind": match.group(1), "cases": cases}

REGRESSION_RUN_NAME = re.compile(r"regression-run-\d{8}-\d{6}-\d{6}\.json")


def regression_alert_status(run: dict) -> str | None:
    failures = {"error", "failed"}
    if run["status"] in failures:
        return run["status"]
    suite_statuses = {suite["status"] for suite in run["suites"].values()}
    return next((status for status in ("error", "failed") if status in suite_statuses), None)


def read_acknowledged_at(marker: Path) -> str | None:
    try:
        details = marker.stat(follow_symlinks=False)
    except FileNotFoundError:
        return None
    if not S_ISREG(details.st_mode):
        raise OSError("告警确认记录不是普通文件")
    return datetime.fromtimestamp(details.st_mtime, timezone.utc).isoformat()


def acknowledge_regression_alert(run_name: str) -> str | None:
    if REGRESSION_RUN_NAME.fullmatch(run_name) is None:
        return None
    path = REPORTS_DIR / run_name
    if path.is_symlink() or not path.is_file():
        return None
    run = json.loads(path.read_text(encoding="utf-8-sig"))
    if regression_alert_status(run) is None:
        raise ValueError("本次回归没有待确认的异常")

    marker = path.with_suffix(".ack")
    try:
        marker.touch(exist_ok=False)
    except FileExistsError:
        pass

    acknowledged_at = read_acknowledged_at(marker)
    if acknowledged_at is None:
        raise OSError("无法读取告警确认记录")
    return acknowledged_at


def list_regression_runs(limit: int) -> list[dict]:
    """读取最近的一键回归运行记录。"""
    # 文件名包含完成时间，按文件名倒序即可把最近的运行排在前面。
    paths = sorted(
        REPORTS_DIR.glob("regression-run-*.json"),
        key=lambda path: path.name,
        reverse=True,
    )
    items = []
    for path in paths:
        if not REGRESSION_RUN_NAME.fullmatch(path.name):
            continue
        if path.is_symlink() or not path.is_file():
            continue

        try:
            run = json.loads(path.read_text(encoding="utf-8-sig"))
            suites = run["suites"]

            # 保留每组的状态和两份报告名，供页面后续打开逐题结果。
            item = {
                                "runName": path.name,
                "alertStatus": regression_alert_status(run),
                "acknowledgedAt": read_acknowledged_at(path.with_suffix(".ack")),
                "trigger": run.get("trigger"),
                "generatedAt": run["generated_at"],
                "status": run["status"],
                "suites": {
                    kind: {
                        "status": suites[kind]["status"],
                        "baselineReport": suites[kind]["baseline_report"],
                        "currentReport": suites[kind]["current_report"],
                    }
                    for kind in ("rag", "hybrid")
                },
            }
        except (OSError, ValueError, KeyError, TypeError):
            # 某份文件还在写入或无法读取时，继续读取其他记录。
            logger.warning("暂时无法读取回归运行记录：%s", path.name)
            continue

        items.append(item)
        if len(items) == limit:
            break

    return items

def list_cost_reports(limit: int) -> list[dict]:
    """按生成时间倒序读取成本评测报告摘要。"""
    paths = sorted(
        REPORTS_DIR.glob("cost-*.json"),
        key=lambda path: path.name.split("-", 2)[-1],
        reverse=True,
    )
    summary_keys = (
        "case_count", "model_calls", "input_tokens", "output_tokens", "estimated_cost",
    )
    items = []

    for path in paths:
        if not COST_REPORT_NAME.fullmatch(path.name):
            continue
        if path.is_symlink() or not path.is_file():
            continue

        try:
            report = json.loads(path.read_text(encoding="utf-8-sig"))
            items.append({
                "reportName": path.name,
                "generatedAt": report["generated_at"],
                "provider": report["provider"],
                "model": report["model"],
                "mode": report.get("mode", "real"),
                "summary": {key: report["summary"][key] for key in summary_keys},
            })
        except (OSError, ValueError, KeyError, TypeError):
            logger.warning("暂时无法读取成本评测报告：%s", path.name)
            continue

        if len(items) == limit:
            break

    return items

def get_cost_report(report_name: str) -> dict | None:
    if not COST_REPORT_NAME.fullmatch(report_name):
        return None

    path = REPORTS_DIR / report_name
    if path.is_symlink() or not path.is_file():
        return None

    try:
        report = json.loads(path.read_text(encoding="utf-8-sig"))
    except FileNotFoundError:
        return None

    cases = report["cases"]
    if not isinstance(cases, list) or any(not isinstance(case, dict) for case in cases):
        raise ValueError("成本评测报告缺少有效的用例列表")

    return {
        "reportName": path.name,
        "generatedAt": report["generated_at"],
        "dataset": report["dataset"],
        "provider": report["provider"],
        "model": report["model"],
        "mode": report.get("mode", "real"),
        "inputTokensBasis": report.get("input_tokens_basis"),
        "expectedOutputTokens": report.get("expected_output_tokens"),
        "summary": report["summary"],
        "inputPricePerMillion": report["input_price_per_million"],
        "outputPricePerMillion": report["output_price_per_million"],
        "cases": cases,
    }
import os
import subprocess
import sys
from pathlib import Path
from threading import Lock

from app.retrieval_reports import REPORT_NAME, REPORTS_DIR

PROJECT_DIR = Path(__file__).resolve().parents[1]

def resolve_baseline(setting: str, kind: str, default_name: str) -> Path:
    name = os.getenv(setting, default_name).strip()
    match = REPORT_NAME.fullmatch(name)
    if match is None or match.group(1) != kind:
        raise OSError(f"{setting} 必须填写 {kind} 类型的报告文件名")

    path = REPORTS_DIR / name
    if path.is_symlink() or not path.is_file():
        raise FileNotFoundError(f"{setting} 对应的基线报告不可用：{name}")
    return path

_job_lock = Lock()
_job: subprocess.Popen | None = None


def start_regression_run(*, trigger: str = "manual") -> bool:
    """启动一键回归。已有任务在运行时返回 False。"""
    global _job

    # 检查和启动放在同一把锁里，防止同时收到两次启动请求。
    with _job_lock:
        if _job is not None and _job.poll() is None:
            return False

        rag_baseline = resolve_baseline(
            "REGRESSION_RAG_BASELINE", "rag", "rag-eval-20261129-191609-576310.json"
        )
        hybrid_baseline = resolve_baseline(
            "REGRESSION_HYBRID_BASELINE", "hybrid", "hybrid-eval-20261129-192805-435800.json"
        )

        # 使用 Agent 当前的 Python 环境执行已经跑通的一键脚本。
        _job = subprocess.Popen(
            [
                sys.executable,
                "-m", "evaluation.run_retrieval_regression",
                "--rag-baseline", str(rag_baseline),
                "--hybrid-baseline", str(hybrid_baseline),
                "--trigger", trigger,
            ],
            cwd=PROJECT_DIR,
            creationflags=subprocess.CREATE_NO_WINDOW if os.name == "nt" else 0,
        )
        return True


def get_regression_run_status() -> dict:
    """读取当前 Agent 发起的最近一次任务状态。"""
    with _job_lock:
        if _job is None:
            return {"running": False, "exitCode": None}

        # poll 立即返回。None 表示脚本还在运行。
        exit_code = _job.poll()
        return {"running": exit_code is None, "exitCode": exit_code}
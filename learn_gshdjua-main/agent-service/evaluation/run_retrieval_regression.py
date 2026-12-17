import argparse
import json
import os
import subprocess
import sys
from datetime import datetime
from pathlib import Path

from evaluation.compare_rag_reports import case_definitions, load_report
PROJECT_DIR = Path(__file__).resolve().parents[1]
REPORT_PREFIX = "报告已保存："


def run_suite(label, module, baseline):
    print(f"\n=== {label} ===", flush=True)

    # 运行现有评测脚本，用 UTF-8 读取它输出的中文和报告路径。
    evaluation = subprocess.run(
        [sys.executable, "-m", module],
        cwd=PROJECT_DIR,
        env={**os.environ, "PYTHONIOENCODING": "utf-8"},
        stdout=subprocess.PIPE,
        encoding="utf-8",
    )
    print(evaluation.stdout, end="", flush=True)

    # 直接使用本次运行打印的路径，避免误拿旧报告。
    report_line = next(
        (line for line in evaluation.stdout.splitlines() if line.startswith(REPORT_PREFIX)),
        None,
    )
    if report_line is None:
        print(f"{label}未生成报告，请检查本次运行的错误。")
        return 2, None

    current = PROJECT_DIR / report_line.removeprefix(REPORT_PREFIX).strip()
    if not current.is_file():
        print(f"{label}报告不存在：{current}")
        return 2, None
    try:
        before, before_cases = load_report(baseline)
        after, after_cases = load_report(current)
        is_hybrid = "passed_cases" in before["summary"]
        if is_hybrid != ("passed_cases" in after["summary"]):
            raise ValueError("基线检索类型不匹配")
        if (
            before["top_k"] != after["top_k"]
            or case_definitions(before_cases, is_hybrid) != case_definitions(after_cases, is_hybrid)
        ):
            print(f"{label}题库或 Top-K 与基线不同，本次报告已保留。")
            return 3, current.name
    except (OSError, ValueError, KeyError, TypeError) as error:
        print(f"{label}报告读取失败：{error}")
        return 2, current.name

    # 有失败用例的报告也参与比较，终端才能指出具体哪道题退步了。
    comparison = subprocess.run(
        [sys.executable, "-m", "evaluation.compare_rag_reports", str(baseline), str(current)],
        cwd=PROJECT_DIR,
    )

    # 比较脚本返回 2 时，通常是报告读取失败或两份报告使用了不同用例。
    if comparison.returncode not in (0, 1):
        return 2, current.name

    status = int(evaluation.returncode != 0 or comparison.returncode != 0)
    return status, current.name


def main():
    parser = argparse.ArgumentParser(description="运行向量和混合检索回归检查")
    parser.add_argument("--rag-baseline", type=Path, required=True, help="向量检索基线报告")
    parser.add_argument("--hybrid-baseline", type=Path, required=True, help="混合检索基线报告")
    parser.add_argument(
        "--trigger",
        choices=("manual", "scheduled", "cli"),
        default="cli",
        help="回归检查的触发方式",
    )
    args = parser.parse_args()

    for baseline in (args.rag_baseline, args.hybrid_baseline):
        if not baseline.is_file():
            parser.error(f"找不到基线报告：{baseline}")

    # 每组都返回状态和本次生成的报告名，后续可以打开对应的逐题结果。
    rag_status, rag_report = run_suite(
        "向量检索", "evaluation.run_rag_eval", args.rag_baseline.resolve()
    )
    hybrid_status, hybrid_report = run_suite(
        "混合检索", "evaluation.run_hybrid_eval", args.hybrid_baseline.resolve()
    )

    statuses = {rag_status, hybrid_status}
    status = next(code for code in (2, 3, 1, 0) if code in statuses)
    status_names = {0: "passed", 1: "failed", 2: "error", 3: "baseline_mismatch"}
    finished_at = datetime.now().astimezone()
    summary = {
        "generated_at": finished_at.isoformat(),
        "trigger": args.trigger,
        "status": status_names[status],
        "suites": {
            "rag": {
                "status": status_names[rag_status],
                "baseline_report": args.rag_baseline.name,
                "current_report": rag_report,
            },
            "hybrid": {
                "status": status_names[hybrid_status],
                "baseline_report": args.hybrid_baseline.name,
                "current_report": hybrid_report,
            },
        },
    }

    # 文件名带完成时间，每次运行都能留下一份独立的总报告。
    reports_dir = PROJECT_DIR / "evaluation" / "reports"
    reports_dir.mkdir(parents=True, exist_ok=True)
    summary_path = reports_dir / f"regression-run-{finished_at:%Y%m%d-%H%M%S-%f}.json"
    summary_path.write_text(
        json.dumps(summary, ensure_ascii=False, indent=2) + "\n",
        encoding="utf-8",
    )
    print(f"回归汇总已保存：{summary_path}")

    if status == 0:
        print("\n两组检索回归检查均通过。")
    return status


if __name__ == "__main__":
    raise SystemExit(main())
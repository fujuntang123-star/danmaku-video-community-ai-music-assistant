import argparse
import json
from pathlib import Path


def load_report(path):
    report = json.loads(path.read_text(encoding="utf-8-sig"))
    cases = {case["id"]: case for case in report["cases"]}
    if len(cases) != len(report["cases"]):
        raise ValueError(f"{path.name} 含有重复的用例 ID")
    return report, cases

def case_definitions(cases, is_hybrid):
    # 两次评测使用的查询和预期歌曲一致，结果才可以比较。
    if is_hybrid:
        return {
            case_id: (
                case["keyword_query"],
                case["semantic_query"],
                tuple(case["expected_audio_ids"]),
            )
            for case_id, case in cases.items()
        }

    return {
        case_id: (case["query"], case["expected_audio_id"])
        for case_id, case in cases.items()
    }


def rank_text(rank):
    return f"第 {rank} 名" if rank is not None else "未进入结果"

def compare_hybrid_reports(baseline_cases, current_cases):
    total = len(baseline_cases)
    before = sum(case["passed"] for case in baseline_cases.values())
    after = sum(case["passed"] for case in current_cases.values())
    print(f"混合检索通过数：{before}/{total} → {after}/{total}")

    outcome_labels = {
        (True, False): "新增失败",
        (False, True): "恢复通过",
        (False, False): "仍然失败",
    }
    regressions = 0
    for case_id, before_case in baseline_cases.items():
        after_case = current_cases[case_id]
        outcome = (before_case["passed"], after_case["passed"])
        label = outcome_labels.get(outcome)
        if label is None:
            continue

        # 即使总通过数相同，也要找出从通过变成失败的题目。
        regressions += outcome == (True, False)
        print(
            f"[{label}] {case_id} {after_case['semantic_query']} | "
            f"预期 {after_case['expected_audio_ids']} | "
            f"本次返回 {after_case['retrieved_audio_ids']} | "
            f"来源 {after_case['source_status']}"
        )

    if regressions:
        print(f"回归检查未通过：新增 {regressions} 道失败用例。")
        return 1

    print("回归检查通过。")
    return 0


def main():
    parser = argparse.ArgumentParser(description="比较两份 RAG 检索评测报告")
    parser.add_argument("baseline", type=Path, help="作为基线的报告")
    parser.add_argument("current", type=Path, help="本次运行的报告")
    args = parser.parse_args()

    try:
        baseline, baseline_cases = load_report(args.baseline)
        current, current_cases = load_report(args.current)
    except (OSError, ValueError, KeyError, TypeError) as error:
        parser.error(f"报告读取失败：{error}")

    # 混合检索报告记录通过数，向量检索报告记录 Hit@K。
    is_hybrid = "passed_cases" in baseline["summary"]
    if is_hybrid != ("passed_cases" in current["summary"]):
        parser.error("请选择同一种检索方式生成的两份报告")

    top_k = baseline["top_k"]
    same_cases = case_definitions(baseline_cases, is_hybrid) == case_definitions(current_cases, is_hybrid)
    if current["top_k"] != top_k or not same_cases:
        parser.error("两份报告需要使用相同的 Top-K 和用例")

    if is_hybrid:
        return compare_hybrid_reports(baseline_cases, current_cases)

    total = len(baseline_cases)
    for k, key in ((1, "hit_at_1"), (top_k, "hit_at_k")):
        before = baseline["summary"][key]
        after = current["summary"][key]
        print(f"Hit@{k}: {before}/{total} → {after}/{total}")

    regressions = 0
    for case_id, before_case in baseline_cases.items():
        after_case = current_cases[case_id]
        before_rank = before_case["expected_rank"]
        after_rank = after_case["expected_rank"]
        if before_rank == after_rank:
            continue

        # 预期歌曲未出现时，用 K + 1 参与比较，相当于排在返回结果之后。
        rank_worse = (after_rank or top_k + 1) > (before_rank or top_k + 1)
        regressions += rank_worse
        label = "下降" if rank_worse else "提升"
        print(
            f"[{label}] {case_id} {before_case['query']} | "
            f"{rank_text(before_rank)} → {rank_text(after_rank)} | "
            f"返回 ID {before_case['retrieved_audio_ids']} → {after_case['retrieved_audio_ids']}"
        )

    if regressions:
        print(f"检查未通过：{regressions} 道题的预期歌曲排名下降。")
        return 1

    print("检查通过：所有预期歌曲的排名持平或提升。")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
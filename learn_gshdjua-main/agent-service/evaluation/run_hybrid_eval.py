import json
from datetime import datetime
from pathlib import Path

from app.tools.hybrid import hybrid_song_search

CASES_PATH = Path(__file__).with_name("hybrid-cases.jsonl")
TOP_K = 3


def main():
    cases = [
        json.loads(line)
        for line in CASES_PATH.read_text(encoding="utf-8-sig").splitlines()
        if line.strip()
    ]
    if not cases:
        raise SystemExit("混合检索至少需要一条评测用例")

    case_results = []
    for case in cases:
        # 复用助手的工具，由它调用 Java 关键词检索和 RAG 语义检索。
        try:
            raw_result = hybrid_song_search.invoke({
                "keyword_query": case["keyword_query"],
                "semantic_query": case["semantic_query"],
                "top_k": TOP_K,
            })
        except RuntimeError as error:
            raise SystemExit(f"{case['id']} 混合检索无法执行：{error}") from None

        result = json.loads(raw_result)
        result_ids = [item["audioId"] for item in result["items"]]
        source_status = result["sourceStatus"]
        sources_ready = all(
            source_status.get(source) == "available" for source in ("keyword", "semantic")
        )
        expected_ids = case["expected_audio_ids"]

        # 两个来源都可用，且歌曲 ID 列表完全符合预期，这一题才通过。
        # 这样，服务故障时返回的空列表也不会被误判为第三题通过。
        passed = sources_ready and result_ids == expected_ids
        case_results.append({
            **case,
            "retrieved_audio_ids": result_ids,
            "source_status": source_status,
            "passed": passed,
        })
        status = "通过" if passed else "失败"
        print(
            f"[{status}] {case['id']} {case['semantic_query']} | "
            f"预期 {expected_ids} | 实际 {result_ids} | 来源 {source_status}"
        )

    passed_count = sum(case["passed"] for case in case_results)
    generated_at = datetime.now().astimezone()
    report = {
        "generated_at": generated_at.isoformat(),
        "dataset": CASES_PATH.name,
        "top_k": TOP_K,
        "summary": {"total_cases": len(cases), "passed_cases": passed_count},
        "cases": case_results,
    }

    # 和之前的评测共用 reports 目录，用 hybrid-eval 标识混合检索报告。
    report_dir = CASES_PATH.parent / "reports"
    report_dir.mkdir(exist_ok=True)
    report_path = report_dir / f"hybrid-eval-{generated_at:%Y%m%d-%H%M%S-%f}.json"
    report_path.write_text(
        json.dumps(report, ensure_ascii=False, indent=2) + "\n",
        encoding="utf-8",
    )
    print(f"混合检索：{passed_count}/{len(cases)} 通过")
    print(f"报告已保存：{report_path}")
    return 0 if passed_count == len(cases) else 1


if __name__ == "__main__":
    raise SystemExit(main())
import json
from pathlib import Path
from urllib.request import Request, urlopen
from datetime import datetime

SEARCH_URL = "http://127.0.0.1:8091/search"
CASES_PATH = Path(__file__).with_name("rag-cases.jsonl")
TOP_K = 3


def search_audio_ids(query):
    # 按 /search 接口的格式发送查询，保留返回的歌曲排名。
    body = json.dumps({"query": query, "top_k": TOP_K}, ensure_ascii=False)
    request = Request(
        SEARCH_URL,
        data=body.encode("utf-8"),
        headers={"Content-Type": "application/json; charset=utf-8"},
        method="POST",
    )
    # 第一次查询可能要加载向量模型，给冷启动留足时间。
    with urlopen(request, timeout=300) as response:
        result = json.load(response)
    return [item["audioId"] for item in result["items"][:TOP_K]]


def main():
    cases = [
        json.loads(line)
        for line in CASES_PATH.read_text(encoding="utf-8-sig").splitlines()
        if line.strip()
    ]
    if not cases:
        raise SystemExit("评测文件里至少需要一条用例")

    hit_at_1 = 0
    hit_at_k = 0
    case_results = []
    for case in cases:
        expected_id = case["expected_audio_id"]
        try:
            result_ids = search_audio_ids(case["query"])
        except OSError as error:
            raise SystemExit(f"{case['id']} 请求 RAG 失败：{error}") from None

        # 分别统计预期歌曲排第一和进入前三的题数。
        hit_at_1 += expected_id in result_ids[:1]
        hit_at_k += expected_id in result_ids
        # 列表下标从 0 开始，所以加 1 得到名次。未进入结果时保存为 null。
        expected_rank = result_ids.index(expected_id) + 1 if expected_id in result_ids else None
        case_results.append({
            **case,
            "retrieved_audio_ids": result_ids,
            "expected_rank": expected_rank,
        })
        print(
            f"{case['id']} {case['query']} | 预期 ID {expected_id} | "
            f"实际返回 {result_ids}"
        )

    total = len(cases)
    print(f"Hit@1: {hit_at_1}/{total} ({hit_at_1 / total:.0%})")
    print(f"Hit@{TOP_K}: {hit_at_k}/{total} ({hit_at_k / total:.0%})")
    # 所有用例都跑完后才写报告。用带微秒的时间命名，保留每次的结果。
    generated_at = datetime.now().astimezone()
    report = {
        "generated_at": generated_at.isoformat(),
        "dataset": CASES_PATH.name,
        "top_k": TOP_K,
        "summary": {
            "total_cases": total,
            "hit_at_1": hit_at_1,
            "hit_at_k": hit_at_k,
        },
        "cases": case_results,
    }

    report_dir = CASES_PATH.parent / "reports"
    report_dir.mkdir(exist_ok=True)
    report_path = report_dir / f"rag-eval-{generated_at:%Y%m%d-%H%M%S-%f}.json"
    report_path.write_text(
        json.dumps(report, ensure_ascii=False, indent=2) + "\n",
        encoding="utf-8",
    )
    print(f"报告已保存：{report_path}")

if __name__ == "__main__":
    main()
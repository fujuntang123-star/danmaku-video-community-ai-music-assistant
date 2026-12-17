import argparse
import json
from datetime import datetime
from decimal import Decimal

from urllib.request import Request, urlopen

import pymysql

from app.audit import get_execution_audit
from app.config import AGENT_CONTEXT_API_KEY
from app.prompts import load_music_answer_prompt, load_replay_prompt
from app.strategies import strategy_router
from evaluation.cost_cases import CASES_PATH, load_cost_cases
from evaluation.estimate_trace_cost import price_per_million



REPLAY_URL = "http://127.0.0.1:8101/internal/chat/replay"
MODELS_URL = "http://127.0.0.1:8101/internal/models"

def load_eval_model(model_id):
    request = Request(MODELS_URL, headers={"X-Agent-Context-Key": AGENT_CONTEXT_API_KEY})
    with urlopen(request, timeout=10) as response:
        models = json.load(response)["items"]

    if model_id:
        selected = next((item for item in models if item["id"] == model_id), None)
    else:
        selected = next((item for item in models if item["default"]), None)

    if selected is None:
        raise ValueError(f"Agent 模型目录中找不到 {model_id or '默认模型'}")
    return selected


def run_case(case, input_price, output_price, selected, prompt_version=None):
    payload = {"message": case["question"], "model_id": selected["id"]}
    if prompt_version is not None:
        payload["prompt_version"] = prompt_version

    request = Request(
        REPLAY_URL,
        data=json.dumps(payload, ensure_ascii=False).encode("utf-8"),
        headers={
            "Content-Type": "application/json",
            "X-Agent-Context-Key": AGENT_CONTEXT_API_KEY,
        },
        method="POST",
    )
    with urlopen(request, timeout=90) as response:
        trace_id = json.load(response)["traceId"]

    audit = get_execution_audit(trace_id)
    if audit is None or audit["status"] not in ("success", "budget"):
        raise ValueError(f"没有可用的执行审计记录，traceId={trace_id}")
    if (audit["provider"], audit["model"]) != (selected["provider"], selected["model"]):
        raise ValueError(f"实际执行模型与评测选择不同，traceId={trace_id}")
    if prompt_version is not None and audit["promptVersion"] != f"music_answer:v{prompt_version}":
        raise ValueError(
            f"预期使用 v{prompt_version}，实际为 {audit['promptVersion']}，traceId={trace_id}"
        )

    input_tokens = audit["inputTokens"]
    output_tokens = audit["outputTokens"]
    if audit["modelCalls"] > 0 and input_tokens + output_tokens == 0:
        raise ValueError(f"模型已调用，但没有收到 Token 用量，traceId={trace_id}")

    cost = (input_tokens * input_price + output_tokens * output_price) / 1_000_000
    return {
        **case,
        "traceId": trace_id,
        "promptVersion": audit["promptVersion"],
        "strategy": audit["selectedStrategy"],
        "status": audit["status"],
        "modelCalls": audit["modelCalls"],
        "inputTokens": input_tokens,
        "outputTokens": output_tokens,
        "estimatedCost": format(cost, "f"),
    }
def estimate_text_tokens(text: str) -> int:
    characters = [char for char in text if not char.isspace()]
    cjk = sum("\u2e80" <= char <= "\u9fff" for char in characters)
    other = len(characters) - cjk
    return cjk + (other + 3) // 4


def simulate_case(case, input_price, output_price, prompt, expected_output_tokens):
    prompt_version, template, _ = prompt
    question = case["question"]
    input_tokens = estimate_text_tokens(template) + estimate_text_tokens(question)
    cost = (input_tokens * input_price + expected_output_tokens * output_price) / 1_000_000
    return {
        **case,
        "traceId": None,
        "promptVersion": prompt_version,
        "strategy": strategy_router.select(question).selected,
        "status": "simulated",
        "modelCalls": 0,
        "inputTokens": input_tokens,
        "outputTokens": expected_output_tokens,
        "estimatedCost": format(cost, "f"),
    }



def main():
    parser = argparse.ArgumentParser(description="运行固定用例，用实际 Token 用量估算模型费用")
    parser.add_argument("--model-id", help="评测模型 ID，例如 qwen:qwen4-max")
    parser.add_argument("--input-price", type=price_per_million)
    parser.add_argument("--output-price", type=price_per_million)
    parser.add_argument("--prompt-version", type=int, help="本次评测使用的提示词版本号")
    parser.add_argument("--simulate", action="store_true", help="模拟费用，不调用模型")
    parser.add_argument("--expected-output-tokens", type=int, help="模拟时每题预计输出 Token 数")
    args = parser.parse_args()
    if args.expected_output_tokens is not None:
        if not args.simulate or args.expected_output_tokens < 1:
            parser.error("--expected-output-tokens 仅用于模拟评测，且必须为正整数")
    if args.prompt_version is not None and args.prompt_version < 1:
        parser.error("--prompt-version 必须大于等于 1")
    if not AGENT_CONTEXT_API_KEY:
        parser.error("缺少 AGENT_CONTEXT_API_KEY")

    if (args.input_price is None) != (args.output_price is None):
        parser.error("--input-price 和 --output-price 必须一起填写")

    try:
        selected = load_eval_model(args.model_id)
        if args.input_price is None:
            input_price = price_per_million(selected["inputPricePerMillion"])
            output_price = price_per_million(selected["outputPricePerMillion"])
        else:
            input_price, output_price = args.input_price, args.output_price
    except KeyError as error:
        if error.args[0] in ("inputPricePerMillion", "outputPricePerMillion"):
            parser.error("所选模型没有估算单价，请同时传入 --input-price 和 --output-price")
        parser.error("Agent 模型目录的响应缺少必要字段")
    except (OSError, ValueError, argparse.ArgumentTypeError) as error:
        parser.error(f"无法读取评测模型或单价：{error}")
    try:
        cases = load_cost_cases()
    except (OSError, ValueError) as error:
        raise SystemExit(f"无法读取成本评测题库：{error}") from None
    if not cases:
        raise SystemExit("成本评测至少需要一条用例")

    simulation_prompt = None
    expected_output_tokens = args.expected_output_tokens or 300
    if args.simulate:
        try:
            simulation_prompt = (
                load_music_answer_prompt() if args.prompt_version is None
                else load_replay_prompt(args.prompt_version)
            )
        except (ValueError, RuntimeError) as error:
            raise SystemExit(f"无法读取模拟评测提示词：{error}") from None

    token_label = "估算输入" if args.simulate else "输入"
    results = []
    for case in cases:
        try:
            if simulation_prompt is not None:
                row = simulate_case(
                    case, input_price, output_price, simulation_prompt, expected_output_tokens
                )
            else:
                row = run_case(
                    case, input_price, output_price, selected, args.prompt_version
                )
        except (OSError, ValueError, KeyError, pymysql.MySQLError) as error:
            raise SystemExit(f"{case['id']} 评测失败：{error}") from None

        results.append(row)
        print(
            f"{row['id']} {row['strategy']} {row['promptVersion']} | 模型调用 {row['modelCalls']} 次 | "
                        f"{token_label} {row['inputTokens']} / 输出 {row['outputTokens']} Token | "
            f"估算费用 {row['estimatedCost']}"
        )

    total_cost = sum((Decimal(row["estimatedCost"]) for row in results), Decimal("0"))
    generated_at = datetime.now().astimezone()
    report = {
        "generated_at": generated_at.isoformat(),
        "dataset": CASES_PATH.name,
        "provider": selected["provider"],
        "model": selected["model"],
        "input_price_per_million": format(input_price, "f"),
        "output_price_per_million": format(output_price, "f"),
        "summary": {
            "case_count": len(results),
            "model_calls": sum(row["modelCalls"] for row in results),
            "input_tokens": sum(row["inputTokens"] for row in results),
            "output_tokens": sum(row["outputTokens"] for row in results),
            "estimated_cost": format(total_cost, "f"),
        },
        "cases": results,
    }
    prefix = "cost-eval"
    if args.simulate:
        prefix = "cost-sim"
        report["mode"] = "simulation"
        report["input_tokens_basis"] = "prompt_and_question"
        report["expected_output_tokens"] = expected_output_tokens
    report_dir = CASES_PATH.parent / "reports"
    report_dir.mkdir(exist_ok=True)
    report_path = report_dir / f"{prefix}-{generated_at:%Y%m%d-%H%M%S-%f}.json"
    report_path.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(f"总估算费用：{total_cost:f}")
    print(f"报告已保存：{report_path}")


if __name__ == "__main__":
    main()
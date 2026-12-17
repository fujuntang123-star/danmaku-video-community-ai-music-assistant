import argparse

from app.audit import get_daily_token_usage
from app.config import LLM_MODEL, LLM_PROVIDER
from evaluation.estimate_trace_cost import price_per_million


def main():
    parser = argparse.ArgumentParser(description="估算用户当天在当前模型上的费用")
    parser.add_argument("user_id", type=int, help="用户 ID")
    parser.add_argument("--input-price", type=price_per_million, required=True)
    parser.add_argument("--output-price", type=price_per_million, required=True)
    args = parser.parse_args()
    if args.user_id < 1:
        parser.error("用户 ID 必须大于 0")

    usage = get_daily_token_usage(args.user_id)
    input_tokens = int(usage["input_tokens"])
    output_tokens = int(usage["output_tokens"])
    estimated_cost = (
        input_tokens * args.input_price + output_tokens * args.output_price
    ) / 1_000_000

    print(f"日期：{usage['usage_date']}，用户：{args.user_id}")
    print(f"模型：{LLM_PROVIDER} / {LLM_MODEL}")
    print(f"请求次数：{usage['request_count']}")
    print(f"输入 Token：{input_tokens}，输出 Token：{output_tokens}")
    print(f"当日估算费用：{estimated_cost:.8f}（与传入单价的币种一致）")


if __name__ == "__main__":
    main()
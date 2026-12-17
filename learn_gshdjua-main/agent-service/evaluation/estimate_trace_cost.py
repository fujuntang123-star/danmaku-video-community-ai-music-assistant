import argparse
from decimal import Decimal, InvalidOperation

from app.audit import get_execution_audit


def price_per_million(value: str) -> Decimal:
    try:
        price = Decimal(value)
    except InvalidOperation:
        raise argparse.ArgumentTypeError("单价必须是有效数字") from None

    if not price.is_finite() or price < 0:
        raise argparse.ArgumentTypeError("单价必须是有限的非负数")

    return price


def main():
    parser = argparse.ArgumentParser(description="按审计记录估算一次 Agent 请求的模型费用")
    parser.add_argument("trace_id", help="请求的追踪 ID")
    parser.add_argument("--input-price", type=price_per_million, required=True, help="每百万输入 Token 的价格")
    parser.add_argument("--output-price", type=price_per_million, required=True, help="每百万输出 Token 的价格")
    args = parser.parse_args()

    record = get_execution_audit(args.trace_id)
    if record is None:
        raise SystemExit("未找到对应的执行审计记录")

    input_tokens = record["inputTokens"]
    output_tokens = record["outputTokens"]
    if input_tokens == 0 and output_tokens == 0:
        raise SystemExit("这条记录没有可用于估价的 Token 用量")

    cost = (
        input_tokens * args.input_price + output_tokens * args.output_price
    ) / 1_000_000

    print(f"追踪 ID：{record['traceId']}")
    print(f"模型：{record['provider']} / {record['model']}")
    print(f"输入 Token：{input_tokens}，输出 Token：{output_tokens}")
    print(f"估算费用：{cost:.8f}（与输入单价的币种一致）")


if __name__ == "__main__":
    main()
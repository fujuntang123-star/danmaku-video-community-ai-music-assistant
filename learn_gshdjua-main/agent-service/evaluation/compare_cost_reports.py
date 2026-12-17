import argparse
import json
from decimal import Decimal, InvalidOperation
from pathlib import Path


PRICE_FIELDS = ("input_price_per_million", "output_price_per_million")
USAGE_FIELDS = (
    ("模型调用次数", "modelCalls"),
    ("输入 Token", "inputTokens"),
    ("输出 Token", "outputTokens"),
)


def read_amount(value):
    amount = Decimal(value)
    if not amount.is_finite() or amount < 0:
        raise ValueError("报告中的金额必须是有限的非负数")
    return amount


def load_report(path):
    report = json.loads(path.read_text(encoding="utf-8-sig"))
    rows = report["cases"]
    cases = {row["id"]: row for row in rows}
    if not cases or len(cases) != len(rows):
        raise ValueError("报告必须包含用例，且用例 ID 不能重复")

    for row in cases.values():
        row["estimatedCost"] = read_amount(row["estimatedCost"])
        for _, field in USAGE_FIELDS:
            if type(row[field]) is not int or row[field] < 0:
                raise ValueError(f"{row['id']} 的 {field} 必须是非负整数")

    return report, cases


def main():
    parser = argparse.ArgumentParser(description="对比两份批量成本评测报告")
    parser.add_argument("baseline", type=Path, help="基线报告")
    parser.add_argument("current", type=Path, help="本次报告")
    args = parser.parse_args()

    try:
        baseline, before_cases = load_report(args.baseline)
        current, after_cases = load_report(args.current)
        baseline_mode = baseline.get("mode", "real")
        current_mode = current.get("mode", "real")
        if baseline_mode != current_mode:
            raise ValueError("请选择评测方式相同的两份报告")
        if baseline_mode == "simulation" and any(
            baseline.get(key) != current.get(key)
            for key in ("input_tokens_basis", "expected_output_tokens")
        ):
            raise ValueError("模拟报告需要使用相同的输入估算方式和预计输出量")
        if (baseline["provider"], baseline["model"]) != (current["provider"], current["model"]):
            raise ValueError("两份报告需要使用同一服务商和模型")
        if any(read_amount(baseline[key]) != read_amount(current[key]) for key in PRICE_FIELDS):
            raise ValueError("两份报告需要使用相同的输入和输出单价")
        if {key: row["question"] for key, row in before_cases.items()} != {
            key: row["question"] for key, row in after_cases.items()
        }:
            raise ValueError("两份报告需要使用相同的用例 ID 和题目")
    except (OSError, ValueError, KeyError, TypeError, InvalidOperation) as error:
        parser.error(str(error))

    for case_id, before in before_cases.items():
        after = after_cases[case_id]
        old_cost, new_cost = before["estimatedCost"], after["estimatedCost"]

        print(f"{case_id} {before['question']}")
        print(
            f"  提示词 {before.get('promptVersion') or '未记录'}"
            f" → {after.get('promptVersion') or '未记录'} | "
            f"策略 {before.get('strategy')} → {after.get('strategy')} | "
            f"状态 {before.get('status')} → {after.get('status')}"
        )
        print(f"  估算费用 {old_cost:f} → {new_cost:f}（{new_cost - old_cost:+f}）")
        for label, field in USAGE_FIELDS:
            print(f"  {label} {before[field]} → {after[field]}（{after[field] - before[field]:+d}）")

    before_total = sum(row["estimatedCost"] for row in before_cases.values())
    after_total = sum(row["estimatedCost"] for row in after_cases.values())
    print(f"总估算费用：{before_total:f} → {after_total:f}（{after_total - before_total:+f}）")


if __name__ == "__main__":
    main()
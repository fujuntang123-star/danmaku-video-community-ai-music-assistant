import json
import re
from pathlib import Path
from tempfile import NamedTemporaryFile
from threading import Lock

CASES_PATH = Path(__file__).with_name("cost-cases.jsonl")


def load_cost_cases() -> list[dict]:
    cases = []
    seen_ids = set()

    with CASES_PATH.open(encoding="utf-8-sig") as source:
        for number, line in enumerate(source, start=1):
            if not line.strip():
                continue
            try:
                item = json.loads(line)
            except json.JSONDecodeError as error:
                raise ValueError(f"成本评测题库第 {number} 行的 JSON 格式有误") from error

            if not isinstance(item, dict):
                raise ValueError(f"成本评测题库第 {number} 行必须是一个 JSON 对象")

            case_id = item.get("id")
            question = item.get("question")
            if (not isinstance(case_id, str) or not case_id.strip()
                    or not isinstance(question, str) or not question.strip()
                    or len(question) > 2000):
                raise ValueError(f"成本评测题库第 {number} 行的题号或题目无效")
            if case_id in seen_ids:
                raise ValueError(f"成本评测题库第 {number} 行的题号重复")

            seen_ids.add(case_id)
            cases.append(item)

    return cases


_cost_cases_lock = Lock()


def add_cost_case(question: str) -> dict:
    with _cost_cases_lock:
        cases = load_cost_cases()
        numbers = (
            int(case["id"][1:]) for case in cases
            if re.fullmatch(r"C[0-9]{1,12}", case["id"])
        )
        case = {"id": f"C{max(numbers, default=0) + 1:03d}", "question": question}
        cases.append(case)

        _write_cost_cases(cases)
        return case

def update_cost_case(case_id: str, question: str) -> dict | None:
    with _cost_cases_lock:
        cases = load_cost_cases()
        for case in cases:
            if case["id"] == case_id:
                case["question"] = question
                _write_cost_cases(cases)
                return case

        return None
class LastCostCaseError(ValueError):
    pass


def remove_cost_case(case_id: str) -> dict | None:
    with _cost_cases_lock:
        cases = load_cost_cases()
        for index, case in enumerate(cases):
            if case["id"] == case_id:
                if len(cases) == 1:
                    raise LastCostCaseError("题库至少需要保留一道评测题")
                cases.pop(index)
                _write_cost_cases(cases)
                return case

        return None


def _write_cost_cases(cases: list[dict]) -> None:
    temporary = None
    try:
        with NamedTemporaryFile(
                mode="w", encoding="utf-8", newline="\n",
                dir=CASES_PATH.parent, suffix=".tmp", delete=False,
        ) as output:
            temporary = Path(output.name)
            for item in cases:
                output.write(json.dumps(item, ensure_ascii=False) + "\n")

        temporary.replace(CASES_PATH)
    finally:
        if temporary is not None:
            temporary.unlink(missing_ok=True)
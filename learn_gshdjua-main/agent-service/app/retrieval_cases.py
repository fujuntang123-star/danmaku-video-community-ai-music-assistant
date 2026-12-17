import json
import logging
from pathlib import Path
from tempfile import NamedTemporaryFile
from threading import Lock
from typing import Literal
from uuid import uuid4

from fastapi import APIRouter, HTTPException, Query
from pydantic import BaseModel, ConfigDict, Field, StrictInt

router = APIRouter(prefix="/internal/evaluation/retrieval-cases")
logger = logging.getLogger(__name__)
Kind = Literal["rag", "hybrid"]
case_dir = Path(__file__).resolve().parents[1] / "evaluation"
case_lock = Lock()


class CaseInput(BaseModel):
    model_config = ConfigDict(str_strip_whitespace=True, extra="forbid")
    query: str | None = Field(default=None, min_length=1, max_length=2000)
    keyword_query: str | None = Field(default=None, min_length=1, max_length=2000)
    semantic_query: str | None = Field(default=None, min_length=1, max_length=2000)
    expected_audio_ids: list[StrictInt] = Field(default_factory=list, max_length=3)

    def for_dataset(self, kind: Kind) -> dict:
        ids = self.expected_audio_ids
        if any(not 0 < item <= 2147483647 for item in ids) or len(set(ids)) != len(ids):
            raise HTTPException(400, "歌曲 ID 须为互不重复的正整数")
        if kind == "rag" and self.query and len(ids) == 1:
            return {"query": self.query, "expected_audio_id": ids[0]}
        if kind == "hybrid" and self.keyword_query and self.semantic_query:
            return {
                "keyword_query": self.keyword_query,
                "semantic_query": self.semantic_query,
                "expected_audio_ids": ids,
            }
        raise HTTPException(400, "向量题需要查询和一个歌曲 ID，混合题需要关键词和语义查询")


def load_cases(path: Path) -> list[dict]:
    rows = [
        json.loads(line)
        for line in path.read_text(encoding="utf-8-sig").splitlines()
        if line.strip()
    ]
    if any(not isinstance(row, dict) or not isinstance(row.get("id"), str) for row in rows):
        raise ValueError("题库记录缺少有效编号")
    if len({row["id"] for row in rows}) != len(rows):
        raise ValueError("题库存在重复编号")
    return rows


def write_cases(path: Path, rows: list[dict]) -> None:
    temporary = None
    try:
        with NamedTemporaryFile(
            mode="w", encoding="utf-8", newline="\n", dir=path.parent,
            suffix=".tmp", delete=False,
        ) as output:
            temporary = Path(output.name)
            for row in rows:
                output.write(json.dumps(row, ensure_ascii=False) + "\n")
        temporary.replace(path)
    finally:
        if temporary is not None:
            temporary.unlink(missing_ok=True)


@router.get("/{kind}")
def list_cases(kind: Kind) -> dict:
    try:
        with case_lock:
            return {"items": load_cases(case_dir / f"{kind}-cases.jsonl")}
    except (OSError, ValueError) as error:
        logger.exception("读取检索题库失败")
        raise HTTPException(503, "暂时无法读取检索题库") from error


def change_case(kind: Kind, case_id: str | None, fields: dict | None) -> dict:
    path = case_dir / f"{kind}-cases.jsonl"
    try:
        with case_lock:
            rows = load_cases(path)
            if case_id is None:
                prefix = "R" if kind == "rag" else "H"
                row = {"id": prefix + uuid4().hex[:12], **fields}
                rows.append(row)
            else:
                index = next((i for i, row in enumerate(rows) if row["id"] == case_id), None)
                if index is None:
                    raise HTTPException(404, "该用例已不存在")
                if fields is None:
                    if len(rows) == 1:
                        raise HTTPException(409, "题库至少保留一道用例")
                    row = rows.pop(index)
                else:
                    row = {"id": case_id, **fields}
                    rows[index] = row
            write_cases(path, rows)
            return row
    except (OSError, ValueError) as error:
        logger.exception("保存检索题库失败")
        raise HTTPException(503, "暂时无法保存检索题库") from error


@router.post("/{kind}", status_code=201)
def create_case(kind: Kind, payload: CaseInput) -> dict:
    return change_case(kind, None, payload.for_dataset(kind))


@router.put("/{kind}")
def update_case(kind: Kind, payload: CaseInput, case_id: str = Query(alias="caseId")) -> dict:
    return change_case(kind, case_id, payload.for_dataset(kind))


@router.delete("/{kind}")
def remove_case(kind: Kind, case_id: str = Query(alias="caseId")) -> dict:
    return change_case(kind, case_id, None)
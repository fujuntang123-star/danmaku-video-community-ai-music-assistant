import logging
from datetime import datetime, timezone
from threading import Lock
from typing import Annotated, Literal

from fastapi import BackgroundTasks, FastAPI, HTTPException, Query
from pydantic import BaseModel, Field, PositiveInt, StringConstraints
from app.engine import engine


logger = logging.getLogger(__name__)

app = FastAPI(
    title="Learn Music RAG",
    version="0.1.0",
)


class RebuildRequest(BaseModel):
    """请求重新读取歌曲并重建向量索引。"""

    reason: str = Field(default="manual", max_length=80)


class SearchRequest(BaseModel):
    """语义歌曲检索请求。"""

    query: str = Field(min_length=1, max_length=2000)
    top_k: int = Field(default=5, ge=1, le=20)
    excluded_audio_ids: list[PositiveInt] = Field(default_factory=list, max_length=1600)
class EmbedRequest(BaseModel):
    texts: list[Annotated[str, StringConstraints(
        strip_whitespace=True, min_length=1, max_length=2000
    )]] = Field(min_length=1, max_length=100)
    input_type: Literal["query", "passage"] = "passage"


@app.post("/embed")
def embed(payload: EmbedRequest) -> dict:
    try:
        return {
            "model": engine.health()["model"],
            "vectors": engine.embed_texts(payload.texts, payload.input_type),
        }
    except Exception as error:
        logger.exception("文本向量化失败")
        raise HTTPException(503, "文本向量化暂时不可用") from error


@app.get("/health")
def health() -> dict:
    """返回当前模型和索引状态。"""
    return engine.health()
@app.get("/cache/stats")
def cache_stats() -> dict:
    """返回语义查询缓存的汇总指标。"""

    return engine.cache_stats()

@app.get("/documents/preview")
def preview_documents(
    limit: int = Query(default=5, ge=1, le=50),
) -> dict:
    """预览歌曲文档，检查 MySQL 数据是否可读。"""
    try:
        documents = engine._fetch_documents()[:limit]
        return {
            "count": len(documents),
            "documents": documents,
        }
    except Exception as error:
        logger.exception("读取歌曲文档预览失败")
        raise HTTPException(
            status_code=503,
            detail="无法读取歌曲数据，请检查 MySQL 配置和 audio 表",
        ) from error


rebuild_lock = Lock()
rebuild_job = {
    "state": "idle",
    "reason": None,
    "requestedAt": None,
    "completedAt": None,
    "error": None,
}


def claim_rebuild(reason: str) -> dict:
    with rebuild_lock:
        if rebuild_job["state"] == "running":
            raise HTTPException(status_code=409, detail="索引重建正在运行")
        rebuild_job.update(
            state="running",
            reason=reason,
            requestedAt=datetime.now(timezone.utc).isoformat(),
            completedAt=None,
            error=None,
        )
        return rebuild_job.copy()


def run_rebuild(reason: str) -> dict | None:
    try:
        result = engine.rebuild()
    except Exception:
        logger.exception("重建歌曲向量索引失败")
        with rebuild_lock:
            rebuild_job.update(
                state="failed",
                completedAt=datetime.now(timezone.utc).isoformat(),
                error="索引构建失败，请检查模型和数据库连接",
            )
        return None

    with rebuild_lock:
        rebuild_job.update(
            state="completed",
            completedAt=datetime.now(timezone.utc).isoformat(),
        )
    return {**result, "reason": reason}


@app.get("/rebuild/status")
def read_rebuild_status() -> dict:
    with rebuild_lock:
        return {"index": engine.health(), "rebuild": rebuild_job.copy()}


@app.post("/rebuild/jobs", status_code=202)
def start_rebuild_job(payload: RebuildRequest, background_tasks: BackgroundTasks) -> dict:
    job = claim_rebuild(payload.reason)
    background_tasks.add_task(run_rebuild, payload.reason)
    return {"rebuild": job}


@app.post("/rebuild")
def rebuild_index(payload: RebuildRequest) -> dict:
    """供已有脚本同步重建索引。"""
    claim_rebuild(payload.reason)
    result = run_rebuild(payload.reason)
    if result is None:
        raise HTTPException(
            status_code=503, detail="索引构建失败，请检查模型和数据库连接"
        )
    return result


@app.post("/search")
def search(payload: SearchRequest) -> dict:
    """对用户问题执行语义检索。"""
    try:
        return {
                        "items": engine.search(payload.query, payload.top_k, payload.excluded_audio_ids),
        }
    except RuntimeError as error:
        raise HTTPException(status_code=409, detail=str(error)) from error
    except Exception as error:
        logger.exception("歌曲语义检索失败")
        raise HTTPException(
            status_code=503,
            detail="歌曲语义检索暂时不可用",
        ) from error
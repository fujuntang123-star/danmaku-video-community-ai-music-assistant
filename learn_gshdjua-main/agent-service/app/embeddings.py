import json
import logging
from math import exp, fsum, hypot, isfinite
from time import time
from urllib.request import Request, urlopen

from app.config import VECTOR_RAG_BASE_URL


logger = logging.getLogger(__name__)
MAX_RECALLED_PREFERENCES = 5
MIN_SIMILARITY = 0.45


def _embed(texts: list[str], input_type: str) -> tuple[str, list[list[float]]]:
    request = Request(
        f"{VECTOR_RAG_BASE_URL}/embed",
        data=json.dumps({"texts": texts, "input_type": input_type}).encode("utf-8"),
        headers={"Content-Type": "application/json"},
        method="POST",
    )
    with urlopen(request, timeout=8) as response:
        payload = json.load(response)

    if not isinstance(payload, dict):
        raise ValueError("Invalid embedding response")
    model = payload.get("model")
    vectors = payload.get("vectors")
    if not model or not isinstance(vectors, list) or len(vectors) != len(texts):
        raise ValueError("Invalid embedding response")
    for vector in vectors:
        if not isinstance(vector, list) or not vector or not all(
            type(value) in (int, float) and isfinite(value) for value in vector
        ):
            raise ValueError("Invalid embedding vector")
    return model, vectors


def _cached_vector(row: dict, model: str, dimensions: int) -> list[float] | None:
    if row.get("embedding_model") != model or not row.get("embedding"):
        return None

    try:
        vector = json.loads(row["embedding"])
        if isinstance(vector, list) and len(vector) == dimensions and all(
            type(value) in (int, float) and isfinite(value) for value in vector
        ):
            return vector
    except (TypeError, ValueError, OverflowError):
        pass
    return None


def _preference_vectors(
    rows: list[dict], model: str, dimensions: int, save_embeddings
) -> list[list[float]]:
    vectors: list[list[float] | None] = []
    missing = []
    for index, row in enumerate(rows):
        vector = _cached_vector(row, model, dimensions)
        vectors.append(vector)
        if vector is None:
            missing.append(index)

    if not missing:
        return [vector for vector in vectors if vector is not None]

    missing_rows = [rows[index] for index in missing]
    passage_model, generated = _embed(
        [row["content"] for row in missing_rows], "passage"
    )
    if passage_model != model or any(len(vector) != dimensions for vector in generated):
        raise ValueError("Incompatible embedding vectors")

    for index, vector in zip(missing, generated):
        vectors[index] = vector
    if save_embeddings is not None:
        save_embeddings(missing_rows, generated, model)

    return [vector for vector in vectors if vector is not None]


def select_preferences(
    query: str, rows: list[dict], *, save_embeddings=None
) -> list[dict]:
    """对已按最近更新时间排列的偏好做语义排序。"""
    query = query.strip()
    if not query or not rows:
        return rows[:MAX_RECALLED_PREFERENCES]

    try:
        query_model, (query_vector,) = _embed([query], "query")
        query_norm = hypot(*query_vector)
        if not query_norm:
            raise ValueError("Invalid query embedding")
        passage_vectors = _preference_vectors(
            rows, query_model, len(query_vector), save_embeddings
        )

        now = time()
        scored = []
        for row, vector in zip(rows, passage_vectors):
            norm = hypot(*vector)
            if norm:
                similarity = fsum(
                    (a / query_norm) * (b / norm) for a, b in zip(query_vector, vector)
                )
                if similarity >= MIN_SIMILARITY:
                    updated_at = row.get("updated_at_epoch")
                    age_days = max(0, (now - float(updated_at)) // 86400) if updated_at is not None else 0
                    freshness = exp(-age_days / 180.0)
                    score = (
                            similarity * 0.70
                            + float(row.get("importance", 0.80)) * 0.15
                            + float(row.get("confidence", 0.90)) * 0.10
                            + freshness * 0.05
                    )
                    scored.append((score, row))

        scored.sort(key=lambda item: item[0], reverse=True)
        return [row for _, row in scored[:MAX_RECALLED_PREFERENCES]]
    except (OSError, ValueError, OverflowError) as error:
        logger.warning("偏好语义召回暂时不可用，改用最近偏好 (%s)", type(error).__name__)
        return rows[:MAX_RECALLED_PREFERENCES]
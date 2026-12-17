import json
import re
from typing import Annotated
from unicodedata import category
from langchain_core.tools import InjectedToolArg, tool
from pydantic import BaseModel, ConfigDict, Field, PositiveInt

from app.tools.catalog import song_search
from app.tools.rag import song_semantic_search
# 记录检索来源故障类型，不记录用户查询内容。
import logging
# 当前模块的日志记录器，用于排查某一检索来源暂时不可用。
logger = logging.getLogger(__name__)

def normalize_metadata(value: object) -> str:
    if not isinstance(value, str):
        return ""
    return "".join(
        char for char in value.casefold()
        if not char.isspace() and category(char)[0] not in {"P", "S"}
    )


def metadata_field_score(question: str, core: str, value: object) -> float:
    field = normalize_metadata(value)
    if not field:
        return 0.0
    if field in question or (core and core in field):
        return 1.0
    if len(core) < 2:
        return 0.0

    bigram_coverage = sum(
        core[index:index + 2] in field for index in range(len(core) - 1)
    ) / (len(core) - 1)
    max_length = min(6, len(core))
    for length in range(max_length, 1, -1):
        if any(
            core[index:index + length] in field
            for index in range(len(core) - length + 1)
        ):
            return max(bigram_coverage, length / max_length)
    return bigram_coverage

RECOMMENDATION_CONFIDENCE_THRESHOLD = 0.30


def keyword_retrieval_quality(keyword: str, song: dict) -> float:
    if not keyword:
        return 0.0

    score = 0
    for field, full_weight, token_weight in (
        ("songName", 100, 12),
        ("singer", 70, 8),
        ("genre", 55, 10),
        ("source", 65, 12),
        ("introduction", 0, 5),
    ):
        value = normalize_metadata(song.get(field))
        if not value:
            continue
        if value in keyword:
            score += full_weight
        if keyword in value:
            score += token_weight
    return min(1.0, score / 100)


class HybridSearchArgs(BaseModel):
    """校验混合检索使用的查询词和返回数量。"""

    model_config = ConfigDict(extra="forbid")

    # 给 Java 关键词搜索使用的明确条件，例如歌名、歌手或音乐类型。
    keyword_query: str = Field(
        min_length=1,
        max_length=200,
        description="明确的歌曲名、歌手名或音乐类型关键词",
    )

    # 给 RAG 语义搜索使用的完整场景或听感描述。
    semantic_query: str = Field(
        min_length=1,
        max_length=2000,
        description="完整的场景、情绪或听感描述",
    )

    # 先融合并重排候选，再按 top_k 返回结果。
    top_k: int = Field(default=5, ge=1, le=20)

    # 由 Agent 从当前会话历史注入，不交给模型填写。
    excluded_audio_ids: Annotated[list[PositiveInt] | None, InjectedToolArg] = None
    required_genres: Annotated[list[str] | None, InjectedToolArg] = None
    required_source: Annotated[str | None, InjectedToolArg] = Field(default=None, max_length=200)


@tool("hybrid_song_search", args_schema=HybridSearchArgs)
def hybrid_song_search(
        keyword_query: str,
        semantic_query: str,
        top_k: int = 5,
        excluded_audio_ids: list[int] | None = None,
        required_genres: list[str] | None = None,
        required_source: str | None = None,
) -> str:

    # 分别保存两类检索结果，某一来源失败时仍可使用另一来源。
    keyword_items = []
    semantic_items = []
    source_status = {}
    candidate_limit = min(20, max(10, top_k * 3))
    required_source = (required_source or "").strip()
    source_key = required_source.casefold()
    keyword_query = required_source or keyword_query
    try:
        # 指定出处时，只查询歌曲的出处字段。
        keyword_result = json.loads(
            song_search.invoke({
                "query": keyword_query,
                "limit": candidate_limit,
                "source_only": bool(required_source),
            })
        )
        items = keyword_result.get("items")
        if not isinstance(items, list):
            raise ValueError("关键词搜索响应缺少 items 列表")

        keyword_items = items
        source_status["keyword"] = "available"
    except Exception as error:
        # 只记录异常类型，避免把查询内容写入日志。
        logger.warning(
            "Hybrid keyword retrieval unavailable: errorType=%s",
            type(error).__name__,
        )
        source_status["keyword"] = "unavailable"

    try:
        # 语义检索擅长匹配场景、情绪和模糊听感。
        semantic_result = json.loads(
            song_semantic_search.invoke({
                "query": semantic_query,
                 "top_k": candidate_limit,
            })
        )
        items = semantic_result.get("items")
        if not isinstance(items, list):
            raise ValueError("语义搜索响应缺少 items 列表")

        semantic_items = items
        source_status["semantic"] = "available"
    except Exception as error:
        # 保留关键词搜索结果，让另一种检索来源仍然可以提供候选。
        logger.warning(
            "Hybrid semantic retrieval unavailable: errorType=%s",
            type(error).__name__,
        )
        source_status["semantic"] = "unavailable"

    # 两类来源都失败时，交给 graph.py 的工具故障处理逻辑。
    if (
            source_status["keyword"] == "unavailable"
            and source_status["semantic"] == "unavailable"
    ):
        raise RuntimeError("关键词和语义检索均不可用")

    # 关键词检索代表用户明确提出的条件，因此关键词服务可用时，
    # 只把关键词结果作为候选集合，避免把曲风不符的语义结果混进来。
    # 只有关键词服务不可用时，才使用语义结果作为候选集合降级返回。
    candidate_items = (
        keyword_items
        if source_status["keyword"] == "available"
        else semantic_items
    )

    excluded_ids = set(excluded_audio_ids or ())
    required_tags = {genre.strip().casefold() for genre in (required_genres or ())}
    songs_by_id = {}
    fused_scores = {}

    # 先建立候选歌曲集合。关键词来源正常但没有匹配项时，
    # candidate_items 会为空，语义结果不会绕过明确条件进入卡片。
    for item in candidate_items:
        if not isinstance(item, dict):
            continue

        # Java 关键词搜索使用 id，RAG 语义搜索使用 audioId。
        raw_audio_id = item.get("audioId", item.get("id"))

        try:
            audio_id = int(raw_audio_id)
        except (TypeError, ValueError):
            continue

        if audio_id <= 0 or audio_id in excluded_ids or audio_id in songs_by_id:
            continue

        if source_key:
            source = item.get("source")
            if not isinstance(source, str) or source.strip().casefold() != source_key:
                continue

        if required_tags:
            raw_genre = item.get("genre")
            if not isinstance(raw_genre, str):
                continue
            actual_tags = {
                tag.strip().casefold()
                for tag in re.split(r"[,，;；/|、]+", raw_genre)
            }
            if not required_tags.issubset(actual_tags):
                continue

        song = dict(item)
        song["audioId"] = audio_id
        songs_by_id[audio_id] = song
        fused_scores[audio_id] = 0.0

    # 保存每首歌从各检索来源获得的加权 RRF 分数。
    matched_sources = {audio_id: {} for audio_id in songs_by_id}
    retrieval_quality = dict.fromkeys(songs_by_id, 0.0)
    normalized_keyword = normalize_metadata(keyword_query)
    # 只为候选范围内的歌曲累计检索分数。
    for items, source_name, source_weight in (
            (keyword_items, "keyword", 2.0),
            (semantic_items, "semantic", 3.0),
    ):
        if source_status[source_name] != "available":
            continue

        for rank, item in enumerate(items, start=1):
            if not isinstance(item, dict):
                continue

            raw_audio_id = item.get("audioId", item.get("id"))
            try:
                audio_id = int(raw_audio_id)
            except (TypeError, ValueError):
                continue

            if audio_id not in songs_by_id:
                continue
            if source_name not in matched_sources[audio_id]:
                contribution = source_weight / (60 + rank)
                matched_sources[audio_id][source_name] = contribution
                fused_scores[audio_id] += contribution
                if source_name == "keyword":
                    quality = keyword_retrieval_quality(normalized_keyword, item)
                else:
                    raw_score = item.get("score")
                    quality = (
                        max(0.0, min(raw_score, 1.0))
                        if type(raw_score) in (int, float)
                        else 0.0
                    )
                retrieval_quality[audio_id] = max(retrieval_quality[audio_id], quality)

    question = normalize_metadata(semantic_query)
    core = re.sub(
        r"推荐|歌曲|音乐|有哪些|有什么|帮我|一下|本地|歌库|这首|那首|类似|相似|"
        r"别的|其他|一首|几首|类型|出处|简介|背景|来自|哪部|是谁|谁唱|歌手|可以|能否|请|吗|呢",
        "",
        question,
    )
    max_fusion = max(fused_scores.values(), default=1.0)
    field_weights = {
        "songName": 0.15,
        "singer": 0.10,
        "genre": 0.20,
        "source": 0.25,
        "introduction": 0.30,
    }
    rerank_scores = {}
    low_confidence_count = 0
    for audio_id, song in songs_by_id.items():
        metadata_score = sum(
            weight * metadata_field_score(question, core, song.get(field))
            for field, weight in field_weights.items()
        )
        corroboration = len(matched_sources[audio_id]) / 3
        confidence = (
            0.45 * retrieval_quality[audio_id]
            + 0.40 * metadata_score
            + 0.15 * corroboration
        )
        if confidence < RECOMMENDATION_CONFIDENCE_THRESHOLD:
            low_confidence_count += 1
            continue

        song["confidenceScore"] = round(confidence, 6)
        rerank_score = (
                0.55 * fused_scores[audio_id] / max_fusion
                + 0.35 * metadata_score
                + 0.10 * corroboration
        )
        rerank_scores[audio_id] = rerank_score
        song["hybridScore"] = round(fused_scores[audio_id], 6)
        song["metadataScore"] = round(metadata_score, 6)
        song["rerankScore"] = round(rerank_score, 6)

    ranked_ids = sorted(
        rerank_scores,
        key=lambda audio_id: (-rerank_scores[audio_id], audio_id),
    )[:top_k]
    merged_items = []
    for index, audio_id in enumerate(ranked_ids, start=1):
        song = songs_by_id[audio_id]
        song["citationId"] = f"S{index}"
        song["retrievalSources"] = sorted(matched_sources[audio_id])
        song["fusionContributions"] = {
            source: round(contribution, 6)
            for source, contribution in matched_sources[audio_id].items()
        }
        merged_items.append(song)

    # 返回统一结构，方便 Agent 后续生成回答和提取歌曲卡片。
    return json.dumps(
        {
            "strategy": "hybrid",
            # 保留两种检索各自使用的条件，便于模型说明检索范围。
            "keywordQuery": keyword_query,
            "semanticQuery": semantic_query,
            "count": len(merged_items),
            "items": merged_items,
            # 告诉模型哪些检索来源成功，避免把部分结果说成完整结果。
                        "sourceStatus": source_status,
                        "requiredGenres": sorted(required_tags),
            "requiredSource": required_source,
            "confidenceThreshold": RECOMMENDATION_CONFIDENCE_THRESHOLD,
            "lowConfidenceCount": low_confidence_count,
        },
        ensure_ascii=False,
    )
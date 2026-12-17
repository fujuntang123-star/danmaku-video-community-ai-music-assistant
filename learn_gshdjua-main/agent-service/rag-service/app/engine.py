import json
import threading
from typing import Optional

import faiss
import numpy as np
import pymysql
from sentence_transformers import SentenceTransformer
from app.cache import SingleFlightTTLCache
from app.config import (
    DATA_DIR,
    EMBEDDING_CACHE_MAX_ENTRIES,
    EMBEDDING_CACHE_TTL_SECONDS,
    MODEL_NAME,
    SEARCH_CACHE_MAX_ENTRIES,
    SEARCH_CACHE_TTL_SECONDS,
    get_mysql_config,
)


class VectorRagEngine:
    """读取歌曲资料，建立本地向量索引并执行语义检索。"""

    def __init__(self) -> None:
        # 防止多个请求同时读写模型和向量索引，造成状态不一致。
        self._lock = threading.RLock()

        # 向量模型采用懒加载：第一次重建索引或搜索时才加载。
        self._model: Optional[SentenceTransformer] = None

        # FAISS 向量索引；启动时先设为空，加载已有索引或重建后再赋值。
        self._index = None

        # 保存与 FAISS 索引位置对应的歌曲元数据。
        self._documents: list[dict] = []
        self._index_generation = 0
        self._embedding_cache = SingleFlightTTLCache(
            EMBEDDING_CACHE_TTL_SECONDS, EMBEDDING_CACHE_MAX_ENTRIES
        )
        self._search_cache = SingleFlightTTLCache(
            SEARCH_CACHE_TTL_SECONDS, SEARCH_CACHE_MAX_ENTRIES
        )

        # FAISS 向量索引的本地文件路径。
        self._index_path = DATA_DIR / "music.faiss"

        # 与向量索引配套的歌曲元数据 JSON 文件路径。
        self._metadata_path = DATA_DIR / "music_metadata.json"

        # 尝试从本地恢复上次保存的索引和元数据。
        self._load_saved_index()

    def health(self) -> dict:
        """返回模型和本地索引状态。"""
        return {
            "status": "ready" if self._index is not None else "index_missing",
            "model": MODEL_NAME,
            "modelLoaded": self._model is not None,
            "indexReady": self._index is not None,
            "documentCount": len(self._documents),
        }

    def cache_stats(self) -> dict:
        return {
            **self._search_cache.stats(),
            "embedding": self._embedding_cache.stats(),
        }
    def _invalidate_search_cache(self) -> None:
        self._index_generation += 1
        self._search_cache.clear()

    def rebuild(self) -> dict:
        """从 audio 表读取歌曲，生成向量并保存 FAISS 索引。"""
        with self._lock:
            documents = self._fetch_documents()

            if not documents:
                # 清空当前内存中的索引和歌曲元数据。
                self._index = None
                self._documents = []

                # 歌曲库为空时，旧缓存中的搜索结果也必须清除，
                # 避免后续查询返回已经不在索引中的歌曲。
                self._invalidate_search_cache()

                # 删除磁盘上的旧索引，避免重启后恢复过期歌曲数据。
                for path in (self._index_path, self._metadata_path):
                    if path.exists():
                        path.unlink()

                # 没有歌曲时不加载向量模型，直接返回。
                return {
                    "documentCount": 0,
                    "model": MODEL_NAME,
                }

            # E5 文档向量需要 passage 前缀。
            passages = ["passage: " + item["text"] for item in documents]
            vectors = self._encode_cached(passages)

            # 内积配合归一化向量等价于余弦相似度。
            index = faiss.IndexFlatIP(vectors.shape[1])
            index.add(vectors)

            DATA_DIR.mkdir(parents=True, exist_ok=True)
            faiss.write_index(index, str(self._index_path))
            self._metadata_path.write_text(
                json.dumps(documents, ensure_ascii=False, indent=2),
                encoding="utf-8",
            )

            self._index = index
            self._documents = documents

            # 新索引已经替换旧索引，清除旧查询结果，
            # 让后续相同查询基于最新歌曲数据重新检索。
            self._invalidate_search_cache()

            return {
                "documentCount": len(documents),
                "model": MODEL_NAME,
            }

    def search(
            self,
            query: str,
            top_k: int,
            excluded_audio_ids: list[int] | None = None,
    ) -> list[dict]:
        normalized_query = query.strip()
        if not normalized_query:
            return []

        excluded_ids = set(excluded_audio_ids or ())
        candidate_count = top_k + len(excluded_ids)
        key = (self._index_generation, normalized_query.casefold(), candidate_count)
        results = self._search_cache.get_or_load(
            key, lambda: self._search_uncached(normalized_query, candidate_count)
        )
        return [
                   dict(item) for item in results if item["audioId"] not in excluded_ids
               ][:top_k]

    def _search_uncached(self, normalized_query: str, top_k: int) -> list[dict]:
        with self._lock:
            if self._index is None:
                raise RuntimeError("歌曲向量索引尚未建立，请先调用 /rebuild")

            vector = self._encode_cached(["query: " + normalized_query])
            scores, positions = self._index.search(
                vector,
                min(top_k, len(self._documents)),
            )

            results = []
            for score, position in zip(scores[0], positions[0]):
                if position < 0:
                    continue
                document = self._documents[int(position)]
                results.append({
                    **document,
                    "score": round(float(score), 6),
                })

            return results

    def _fetch_documents(self) -> list[dict]:
        """从 MySQL 读取歌曲元数据并组装向量文档。"""
        connection = pymysql.connect(
            **get_mysql_config(),
            cursorclass=pymysql.cursors.DictCursor,
        )
        try:
            with connection.cursor() as cursor:
                cursor.execute(
                    """
                    SELECT id, song_name, singer, genre, source, introduction
                    FROM audio
                    ORDER BY id
                    """
                )
                rows = cursor.fetchall()
        finally:
            connection.close()

        documents = []
        for row in rows:
            song_name = (row.get("song_name") or "").strip() or "未填写"
            singer = (row.get("singer") or "").strip() or "未填写"
            genre = (row.get("genre") or "").strip() or "其他"
            source = (row.get("source") or "").strip() or "未填写"
            introduction = (row.get("introduction") or "").strip() or "未填写"

            documents.append({
                "audioId": int(row["id"]),
                "songName": song_name,
                "singer": singer,
                "genre": genre,
                "source": source,
                "introduction": introduction,
                "text": (
                    f"歌名：{song_name}；歌手：{singer}；类型：{genre}；"
                    f"出处：{source}；简介：{introduction}"
                ),
            })
        return documents
    def embed_texts(self, texts: list[str], input_type: str) -> list[list[float]]:
        """复用 E5 模型和向量缓存。"""
        with self._lock:
            vectors = self._encode_cached([f"{input_type}: {text}" for text in texts])
        return vectors.tolist()

    def _encode_cached(self, prefixed_texts: list[str]) -> np.ndarray:
        """在调用方持有模型锁时，复用同一批 E5 输入的编码结果。"""
        key = tuple(prefixed_texts)

        def encode() -> np.ndarray:
            return self._get_model().encode(
                prefixed_texts,
                convert_to_numpy=True,
                normalize_embeddings=True,
                show_progress_bar=False,
            ).astype("float32")

        return self._embedding_cache.get_or_load(key, encode)

    def _get_model(self) -> SentenceTransformer:
        """按需加载模型，避免服务启动时立即占用内存。"""
        if self._model is None:
            self._model = SentenceTransformer(MODEL_NAME, device="cpu")
        return self._model

    def _load_saved_index(self) -> None:
        """服务重启后加载之前保存的索引和元数据。"""
        if not self._index_path.is_file() or not self._metadata_path.is_file():
            return

        try:
            documents = json.loads(
                self._metadata_path.read_text(encoding="utf-8")
            )
            index = faiss.read_index(str(self._index_path))

            # 防止索引和元数据文件不匹配。
            if isinstance(documents, list) and index.ntotal == len(documents):
                self._index = index
                self._documents = documents

                # 新索引对应新的歌曲数据，不能继续使用旧查询缓存。
                self._invalidate_search_cache()
        except Exception:
            self._index = None
            self._documents = []

            # 空歌库意味着旧搜索结果全部过期。
            self._invalidate_search_cache()


# 进程内共享一个模型和一份 FAISS 索引。
engine = VectorRagEngine()
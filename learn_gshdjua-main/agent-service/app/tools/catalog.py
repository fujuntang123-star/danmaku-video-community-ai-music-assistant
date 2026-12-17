import json
from typing import Literal
from langchain_core.tools import tool
from pydantic import BaseModel, ConfigDict, Field, model_validator
from app.tools.java_client import java_tool_client
class LibrarySearchArgs(BaseModel):
    """校验本地歌库查询参数。"""

    model_config = ConfigDict(extra="forbid")

    limit: int = Field(default=6, ge=1, le=20, description="最多展示的歌曲数量")
    genres: list[str] | None = Field(
        default=None, max_length=4, description="歌曲必须同时符合的曲风标签"
    )
    genre_summary: bool = Field(default=False, description="是否统计整个歌库的各曲风歌曲数")
    collection_count: int | None = Field(
        default=None, ge=0, le=2147483647, description="歌曲的全站收藏数必须等于该值"
    )


@tool("library_search", args_schema=LibrarySearchArgs)
def library_search(
        limit: int = 6,
        genres: list[str] | None = None,
        genre_summary: bool = False,
        collection_count: int | None = None,
) -> str:
    """查询歌库歌曲，可按曲风或收藏次数筛选，也可统计曲风分布。"""
    arguments = (
        {"genreSummary": True}
        if genre_summary
        else {"limit": limit, "genres": genres or []}
    )
    if collection_count is not None and not genre_summary:
        arguments["collectionCount"] = collection_count
    result = java_tool_client.execute(tool="library_search", arguments=arguments)
    return json.dumps(result, ensure_ascii=False)




class SongSearchArgs(BaseModel):
    """限制 Agent 传给歌曲搜索工具的参数。"""

    model_config = ConfigDict(extra="forbid")

    # 搜索词可以是歌名、歌手、类型、出处或简介关键词。
    query: str = Field(
        min_length=1,
        max_length=200,
        description="歌曲名、歌手、音乐类型、出处或简介关键词",
    )

    # 限制单次查询结果数量，避免返回过多歌曲数据。
    limit: int = Field(
        default=5,
        ge=1,
        le=20,
        description="最多返回的歌曲数量",
    )

    source_only: bool = Field(default=False, description="只匹配歌曲的出处字段")

    match_field: Literal["song_name", "singer"] | None = Field(
        default=None, description="指定只查歌名或歌手，与 source_only 互斥"
    )
class SongDetailArgs(BaseModel):
    """校验 Agent 查询单曲详情时使用的参数。"""

    model_config = ConfigDict(extra="forbid")

    # 可按歌曲 ID 查询；ID 必须是正整数。
    audio_id: int | None = Field(
        default=None,
        ge=1,
        description="明确的歌曲 ID",
    )

    # 也可按准确歌名查询。
    query: str | None = Field(
        default=None,
        max_length=200,
        description="准确的歌曲名称",
    )

    @model_validator(mode="after")
    def require_identifier(self):
        """要求调用方至少提供歌曲 ID 或歌名。"""
        if self.audio_id is None and not (self.query or "").strip():
            raise ValueError("audio_id 和 query 至少提供一个")
        return self


class SongRecommendArgs(BaseModel):
    """校验热门歌曲推荐工具的参数。"""

    model_config = ConfigDict(extra="forbid")

    # 限制一次最多返回 20 首歌曲。
    limit: int = Field(
        default=5,
        ge=1,
        le=20,
        description="最多返回的热门歌曲数量",
    )

class PersonalizedRecommendArgs(BaseModel):
    """校验个性化推荐工具的参数。"""

    model_config = ConfigDict(extra="forbid")

    limit: int = Field(
        default=5,
        ge=1,
        le=20,
        description="最多返回的个性化推荐歌曲数量",
    )
    genres: list[str] | None = Field(
        default=None, max_length=4, description="歌曲必须同时符合的曲风标签"
    )
    seed_song_name: str | None = Field(
        default=None, min_length=1, max_length=100, description="相似推荐所参考的准确歌名"
    )
    relaxed_anime: bool = Field(default=False, description="筛选适合轻松听的动漫歌曲候选")


@tool("recommend_songs", args_schema=PersonalizedRecommendArgs)
def recommend_songs(
        limit: int = 5,
        genres: list[str] | None = None,
        seed_song_name: str | None = None,
        relaxed_anime: bool = False,
) -> str:
    """推荐未收藏歌曲，支持相似歌曲和轻松动漫歌曲候选筛选。"""

    arguments = {"limit": limit, "genres": genres or []}
    if seed_song_name is not None:
        arguments["seedSongName"] = seed_song_name
    if relaxed_anime:
        arguments["relaxedAnime"] = True

    # 用户身份由工具客户端从 Agent 上下文附加。
    result = java_tool_client.execute(tool="recommend_songs", arguments=arguments)
    return json.dumps(result, ensure_ascii=False)


@tool("song_search", args_schema=SongSearchArgs)
def song_search(
        query: str,
        limit: int = 5,
        source_only: bool = False,
        match_field: Literal["song_name", "singer"] | None = None,
) -> str:
    """查询本地歌库。可按完整歌名、歌手或出处限定匹配字段。"""

    arguments = {"query": query, "limit": limit}
    if source_only:
        arguments["sourceOnly"] = True
    if match_field is not None:
        arguments["matchField"] = match_field

    result = java_tool_client.execute(tool="song_search", arguments=arguments)
    return json.dumps(result, ensure_ascii=False)


@tool("song_recommend", args_schema=SongRecommendArgs)
def song_recommend(limit: int = 5) -> str:
    """按照本地歌库收藏次数返回热门歌曲。"""

    # 调用 Java 工具接口，查询真实歌库中的热门歌曲。
    result = java_tool_client.execute(
        tool="song_recommend",
        arguments={
            "limit": limit,
        },
    )

    # 返回结构化 JSON，让模型根据真实数据组织回答。
    return json.dumps(result, ensure_ascii=False)
@tool("song_detail", args_schema=SongDetailArgs)
def song_detail(
    audio_id: int | None = None,
    query: str | None = None,
) -> str:
    """按歌曲 ID 或准确歌名查询本地歌库中的单曲详情。"""

    # Java 端会按 ID 或准确歌名查询，并返回 found 和 item。
    result = java_tool_client.execute(
        tool="song_detail",
        arguments={
            "audio_id": audio_id,
            "query": query,
        },
    )

    # 返回结构化结果，让 Agent 据此回答歌曲事实。
    return json.dumps(result, ensure_ascii=False)
class FavoriteSearchArgs(BaseModel):
    """校验查询当前登录用户收藏歌曲时可用的参数。"""

    model_config = ConfigDict(extra="forbid")

    # 可选的歌曲名称、歌手、类型或出处筛选词。
    query: str | None = Field(
        default=None,
        max_length=200,
        description="可选的歌名、歌手、类型或出处筛选词",
    )

    # 限制单次返回数量。
    limit: int = Field(
        default=10,
        ge=1,
        le=20,
        description="最多返回的收藏歌曲数量",
    )
    genres: list[str] | None = Field(
        default=None, max_length=4, description="收藏歌曲必须同时符合的曲风标签"
    )


class PlaylistSearchArgs(BaseModel):
    """校验查询当前用户歌单时可用的筛选参数。"""

    model_config = ConfigDict(extra="forbid")

    # 可选的歌单名称筛选词。
    query: str | None = Field(
        default=None,
        max_length=200,
        description="可选的歌单名称筛选词",
    )

    # 限制单次返回数量。
    limit: int = Field(
        default=5,
        ge=1,
        le=20,
        description="最多返回的歌单数量",
    )


@tool("favorite_search", args_schema=FavoriteSearchArgs)
def favorite_search(
        query: str | None = None,
        limit: int = 10,
        genres: list[str] | None = None,
) -> str:
    """查询当前登录用户的收藏歌曲，可按曲风筛选。"""

    arguments = {"query": query, "limit": limit}
    if genres:
        arguments["genres"] = genres
    result = java_tool_client.execute(tool="favorite_search", arguments=arguments)
    return json.dumps(result, ensure_ascii=False)


@tool("playlist_search", args_schema=PlaylistSearchArgs)
def playlist_search(query: str | None = None, limit: int = 5) -> str:
    """查询当前登录用户自己的歌单名称和歌曲数量。"""

    # userId 由工具客户端从 Agent 上下文附加，不进入模型参数。
    result = java_tool_client.execute(
        tool="playlist_search",
        arguments={
            "query": query,
            "limit": limit,
        },
    )

    # 把 Java 返回结果交给 Agent，根据真实歌单数据组织回答。
    return json.dumps(result, ensure_ascii=False)

import logging
from threading import Lock
import pymysql

from app.cache import SingleFlightTTLCache
from app.config import get_mysql_config


logger = logging.getLogger(__name__)



# 当前音乐回答 Prompt 的基线版本。
# 发布新的固定提示词时，给它分配新的版本号，便于对照运行记录。
MUSIC_ANSWER_PROMPT_VERSION = "music_answer:v1"

MUSIC_ANSWER_PROMPT = (
    # 按查询条件选择关键词检索、语义检索或混合检索。
    "你是音乐助手。用户用情绪、场景、节奏或自然语言提出推荐需求时，"
    "如果用户的请求同时包含明确歌曲、歌手或类型关键词，以及场景或听感描述，"
    "并且需要综合候选结果，必须调用 hybrid_song_search。"
    "只有明确关键词的查询继续使用 song_search；只有场景或听感描述的推荐继续使用 song_semantic_search。"

    # 关键词接口按实际字段匹配，保留歌名里的有效标点。
    "用户按明确歌名、歌手、类型或出处查找歌曲时，必须调用 song_search；"
    "song_search 的 query 只能填写一个最有区分度的实际关键词，例如歌手名“鹿晗”"
    "或完整歌名“我们的明天 (Live)”。不要把“请查询”等指令词、整句问话或"
    "包裹歌名的书名号、引号放入 query；保留歌名内部的括号和字符。"

    # 歌单写操作先核对歌曲，Java 后端负责生成待确认计划。
    "用户要求创建歌单或向歌单添加歌曲，并提到了明确歌名时，"
    "必须先调用 song_search 查询歌曲，不能因为没有写操作工具就直接拒绝。"
    "song_search 只负责核对歌曲并取得歌曲 ID；不能声称歌单已创建或歌曲已加入。"
    "查到歌曲后，说明后端会生成待确认计划，等待用户确认后才执行。"

    # 详情、歌单、热歌、收藏和个性化推荐分别使用对应工具。
    "用户询问某首明确歌曲的详细信息时，优先调用 song_detail；"
    "用户询问自己创建了哪些歌单，或查找自己的歌单时，"
    "必须调用 playlist_search；不能编造歌单名称或歌曲数量。"
    "用户要求热门、最受欢迎或收藏最多的歌曲时，必须调用 song_recommend。"
    "只能依据工具返回的歌曲数据回答；没有匹配结果时要说明本地未找到，"
    "用户询问自己收藏了哪些歌曲，或要在收藏中查找歌曲时，"
    "必须调用 favorite_search；不能查询或泄露其他用户的收藏。"
    "用户要求根据自己的收藏或听歌偏好推荐歌曲时，"
    "必须调用 recommend_songs；只推荐当前用户尚未收藏的歌曲。"

    # 以实际工具结果为准，并交代不可用的数据来源。
    "工具结果如果标明调用失败或暂不可用，必须如实告知用户，"
    "不能猜测或编造歌曲、收藏、歌单内容。"
    "不能编造歌曲或歌手信息。"
    "混合检索结果中的 sourceStatus 如果有来源标记为 unavailable，"
    "必须说明候选结果只来自可用来源，不要声称已完成完整的混合检索。"

    # 把明确关键词和听感描述拆给对应的检索器。
    "调用 hybrid_song_search 时，keyword_query 只放最明确的歌名、歌手或类型词，"
    "semantic_query 放完整的场景或听感要求。"
)



_active_prompt_cache = SingleFlightTTLCache(ttl_seconds=30, max_entries=2)
_active_prompt_lock = Lock()
_active_prompt_generation = 0


def get_active_prompt_cache_stats() -> dict:
    return _active_prompt_cache.stats()


def invalidate_active_prompt_cache() -> None:
    global _active_prompt_generation
    with _active_prompt_lock:
        _active_prompt_generation += 1
        _active_prompt_cache.clear()


Prompt = tuple[str, str, str]


def rollout_bucket(user_id: int) -> int:
    """沿用原项目的 Java 字符串哈希分桶。"""
    value = 0
    for char in f"music_answer:{user_id}":
        value = (31 * value + ord(char)) & 0xFFFFFFFF
    if value >= 0x80000000:
        value -= 0x100000000
    return value % 100


def load_music_answer_prompt(user_id: int | None = None) -> Prompt:
    """按账号选择灰度提示词或正式版。"""
    with _active_prompt_lock:
        generation = _active_prompt_generation
    try:
        baseline, candidate, percent = _active_prompt_cache.get_or_load(
            generation, _read_active_prompt
        )
        if user_id is not None and candidate is not None and rollout_bucket(user_id) < percent:
            return candidate
        return baseline
    except (pymysql.MySQLError, ValueError):
        logger.warning("读取已发布的音乐提示词失败，使用代码基线", exc_info=True)
        return MUSIC_ANSWER_PROMPT_VERSION, MUSIC_ANSWER_PROMPT, "code"


def _read_active_prompt() -> tuple[Prompt, Prompt | None, int]:
    with pymysql.connect(
        **get_mysql_config(),
        read_timeout=2,
        write_timeout=2,
    ) as connection:
        with connection.cursor() as cursor:
            cursor.execute(
                """
                SELECT base.version, base.template_text,
                       candidate.version, candidate.template_text, rollout.traffic_percent
                FROM prompt_version AS base
                LEFT JOIN prompt_rollout AS rollout ON rollout.name = base.name
                LEFT JOIN prompt_version AS candidate
                       ON candidate.name = base.name
                      AND candidate.version = rollout.candidate_version
                      AND candidate.status IN ('draft', 'inactive')
                WHERE base.active_name = %s
                """,
                ("music_answer",),
            )
            row = cursor.fetchone()

    if row is None:
        return (MUSIC_ANSWER_PROMPT_VERSION, MUSIC_ANSWER_PROMPT, "code"), None, 0
    if not row[1] or not row[1].strip():
        raise ValueError("未找到有效的已发布音乐提示词")
    version, text, candidate_version, candidate_text, percent = row
    baseline = (f"music_answer:v{version}", text, "database")
    candidate = None
    if candidate_version is not None and candidate_text and candidate_text.strip():
        candidate = (f"music_answer:v{candidate_version}", candidate_text, "database")
    return baseline, candidate, int(percent or 0)



_evaluation_prompt_cache = SingleFlightTTLCache(ttl_seconds=300, max_entries=100)
_evaluation_prompt_generation = 0


def invalidate_evaluation_prompt_cache() -> None:
    global _evaluation_prompt_generation
    with _active_prompt_lock:
        _evaluation_prompt_generation += 1
        _evaluation_prompt_cache.clear()


def get_evaluation_prompt_cache_stats() -> dict:
    return _evaluation_prompt_cache.stats()


def load_replay_prompt(version: int) -> tuple[str, str, str]:
    """按版本复用评测和重放所需的音乐提示词。"""
    with _active_prompt_lock:
        generation = _evaluation_prompt_generation
    return _evaluation_prompt_cache.get_or_load(
        (generation, version), lambda: _read_replay_prompt(version)
    )


def _read_replay_prompt(version: int) -> tuple[str, str, str]:
    """从数据库读取指定版本的音乐提示词。"""
    try:
        with pymysql.connect(
            **get_mysql_config(),
            read_timeout=2,
            write_timeout=2,
        ) as connection:
            with connection.cursor() as cursor:
                cursor.execute(
                    """
                    SELECT template_text
                    FROM prompt_version
                    WHERE name = %s AND version = %s AND status <> 'deleted'
                    """,
                    ("music_answer", version),
                )
                row = cursor.fetchone()
    except pymysql.MySQLError as error:
        logger.exception("读取重放提示词版本失败，version=%s", version)
        raise RuntimeError("暂时无法读取指定的提示词版本") from error

    if row is None or not row[0] or not row[0].strip():
        raise ValueError(f"音乐提示词 v{version} 不存在或正文为空")
    return f"music_answer:v{version}", row[0], "database"
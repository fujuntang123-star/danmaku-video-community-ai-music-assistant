import os
from pathlib import Path

from dotenv import load_dotenv


# 读取当前 rag-service 目录下的 .env。
SERVICE_DIR = Path(__file__).resolve().parent.parent
load_dotenv(SERVICE_DIR / ".env")


def get_mysql_config() -> dict:
    """读取连接音乐数据库所需的 MySQL 配置。"""

    return {
        "host": os.getenv("RAG_MYSQL_HOST", "127.0.0.1").strip(),
        "port": int(os.getenv("RAG_MYSQL_PORT", "3306")),
        "user": os.getenv("RAG_MYSQL_USERNAME", "").strip(),
        "password": os.getenv("RAG_MYSQL_PASSWORD", ""),
        "database": os.getenv("RAG_MYSQL_DATABASE", "springweb_demo").strip(),
        "charset": "utf8mb4",
        "connect_timeout": 5,
    }

# 使用适合中英文歌曲描述检索的 E5 embedding 模型。
MODEL_NAME = os.getenv(
    "RAG_MODEL_NAME",
    "intfloat/multilingual-e5-small",
).strip()

# FAISS 索引和歌曲元数据保存在 RAG 服务本地。
_data_dir_setting = Path(os.getenv("RAG_DATA_DIR", "./data"))
DATA_DIR = (
    _data_dir_setting
    if _data_dir_setting.is_absolute()
    else SERVICE_DIR / _data_dir_setting
)

# 相同语义查询结果缓存的有效时间，默认 60 秒，最短为 1 秒。
SEARCH_CACHE_TTL_SECONDS = max(
    1,
    int(os.getenv("RAG_SEARCH_CACHE_TTL_SECONDS", "60")),
)

# 进程内最多保存的不同语义查询结果数量，默认 256 条，最少保留 1 条。
SEARCH_CACHE_MAX_ENTRIES = max(
    1,
    int(os.getenv("RAG_SEARCH_CACHE_MAX_ENTRIES", "256")),
)

EMBEDDING_CACHE_TTL_SECONDS = max(
    1,
    int(os.getenv("RAG_EMBEDDING_CACHE_TTL_SECONDS", "600")),
)
EMBEDDING_CACHE_MAX_ENTRIES = max(
    1,
    int(os.getenv("RAG_EMBEDDING_CACHE_MAX_ENTRIES", "512")),
)
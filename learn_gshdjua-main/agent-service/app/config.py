import os
from pathlib import Path

from dotenv import load_dotenv


# app 文件夹的上一级就是 agent-service 目录。
# 因此无论从哪个工作目录启动，都能定位到同一个 .env。
SERVICE_DIR = Path(__file__).resolve().parent.parent
ENV_FILE = SERVICE_DIR / ".env"

# 从 agent-service/.env 读取配置。
load_dotenv(ENV_FILE)


# 当前默认使用 DeepSeek。
LLM_PROVIDER = os.getenv("LLM_PROVIDER", "deepseek").strip().lower()

# 当前使用的模型名称。
LLM_MODEL = os.getenv("LLM_MODEL", "deepseek-chat").strip()

# API Key 只供 Python 服务内部调用，不要返回给接口响应。
DEEPSEEK_API_KEY = os.getenv("DEEPSEEK_API_KEY", "").strip()

# DeepSeek 的 OpenAI 兼容接口地址。
DEEPSEEK_BASE_URL = os.getenv(
    "DEEPSEEK_BASE_URL",
    "https://api.deepseek.com/v1"
).strip().rstrip("/")

# RAG 和 Spring Boot 工具服务地址，后面接入时会使用。
VECTOR_RAG_BASE_URL = os.getenv(
    "VECTOR_RAG_BASE_URL",
    "http://127.0.0.1:8091"
).strip().rstrip("/")

MUSICHUB_TOOL_BASE_URL = os.getenv(
    "MUSICHUB_TOOL_BASE_URL",
    "http://127.0.0.1:8082"
).strip().rstrip("/")

# Python Agent 调用 Java 内部工具接口时使用的共享密钥。
AGENT_TOOL_API_KEY = os.getenv("AGENT_TOOL_API_KEY", "").strip()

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

def get_mysql_config() -> dict:
    """读取 Agent 记忆存储使用的 MySQL 连接配置。"""

    return {
        # Agent 和 RAG 连接同一个 MusicHub 数据库，默认地址为本机 MySQL。
        "host": os.getenv("AGENT_MYSQL_HOST", "127.0.0.1").strip(),
        "port": int(os.getenv("AGENT_MYSQL_PORT", "3306")),
        "user": os.getenv("AGENT_MYSQL_USERNAME", "").strip(),
        "password": os.getenv("AGENT_MYSQL_PASSWORD", ""),
        "database": os.getenv(
            "AGENT_MYSQL_DATABASE",
            "springweb_demo",
        ).strip(),
        "charset": "utf8mb4",
        "connect_timeout": 5,
    }
# 只允许已认证的 Java 后端调用 Agent 内部用户接口。
AGENT_CONTEXT_API_KEY = os.getenv(
    "AGENT_CONTEXT_API_KEY",
    "",
).strip()



QWEN_API_KEY = (
    os.getenv("QWEN_API_KEY", "").strip()
    or os.getenv("DASHSCOPE_API_KEY", "").strip()
)
QWEN_BASE_URL = os.getenv(
    "QWEN_BASE_URL",
    "https://dashscope.aliyuncs.com/compatible-mode/v1",
).strip().rstrip("/")
LLM_FALLBACK_PROVIDER = os.getenv("LLM_FALLBACK_PROVIDER", "").strip().lower()
LLM_FALLBACK_MODEL = os.getenv("LLM_FALLBACK_MODEL", "").strip()
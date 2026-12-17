# 弹幕视频社区与 AI 音乐助手平台

集视频投稿、番剧播放、社区互动与 AI 音乐推荐于一体的 Web 项目。视频模块支持弹幕、评论、收藏、关注和站内私信。音乐助手支持流式对话、歌库检索、歌曲播放、收藏和歌单管理。推荐结合关键词检索与 FAISS 向量检索，支持按曲风和出处筛选、续荐去重与偏好记忆。AI 管理模块提供提示词版本、调用审计及成本和检索评测。

## 目录

| 目录 | 主要职责 | 本地端口 |
| --- | --- | --- |
| [learn-blibli-vue-main](learn-blibli-vue-main/) | Vue 3、Vite、Element Plus、ArtPlayer | 5173 |
| [learn-web-spring-main](learn-web-spring-main/) | Spring Boot 视频社区后端、登录、私信、音乐助手会话 | 8080 |
| [learn_gshdjua-main](learn_gshdjua-main/) | Spring Boot 音乐目录、播放及 Agent 工具接口 | 8082 |
| [Agent](learn_gshdjua-main/agent-service/) | FastAPI、LangGraph 模型与工具编排 | 8101 |
| [RAG](learn_gshdjua-main/agent-service/rag-service/) | Sentence Transformers、FAISS 歌曲语义检索 | 8091 |

## 本地运行

需要 JDK 17 或 21、Maven、Node.js 22.12+、Python 3.10 或 3.11 环境、MySQL 和 Redis。

1. 准备视频库和音乐库。示例 JDBC 地址分别指向本机的 `blibliweb` 与 `springweb_demo`。仓库只保留项目自带的[建表脚本](learn-web-spring-main/src/main/resources/db/music_assistant_schema.sql)，该脚本只创建会话与消息表。视频、用户、音乐、AI 审计等其余表和演示数据需准备在本地数据库中。完整运行还需要本地有权使用的媒体文件。
2. 按两个 Java 工程的 `src/main/resources/application*.yml` 设置进程环境变量。视频库使用 `VIDEO_DB_URL`、`VIDEO_DB_USERNAME`、`VIDEO_DB_PASSWORD`，音乐库使用 `MUSICHUB_DB_URL`、`MUSICHUB_DB_USERNAME`、`MUSICHUB_DB_PASSWORD`，音乐文件根目录使用 `MUSIC_STORAGE_ROOT`。登录需设置至少 32 字节的随机 `JWT_SECRET`。邮件和七牛云上传分别通过 `SMTP_*`、`QINIU_*` 配置。
3. 将 Agent 和 RAG 目录内各自的 `.env.example` 复制为同目录的 `.env`，填入本机数据库配置与模型 API Key。两端的音乐数据库应与 8082 指向同一个歌库。按下表配置跨服务共享密钥。
4. 在各自目录中启动服务。RAG 首次启动后可以通过 AI 管理页重建索引，也可在本机向 `http://127.0.0.1:8091/rebuild` 发送 JSON 请求体 `{}`。

| 共享变量 | 使用位置 |
| --- | --- |
| `AGENT_TOOL_API_KEY` | 8082 的 Java 环境变量、Agent 的 `.env` |
| `AGENT_CONTEXT_API_KEY` | 8080、8082 的 Java 环境变量、Agent 的 `.env` |
| `AGENT_TASK_EXECUTION_API_KEY` | 8080、8082 的 Java 环境变量 |
| `PROMPT_ADMIN_API_KEY` | 8080、8082 的 Java 环境变量，启用提示词管理时配置 |

分别在两个 Java 工程根目录运行：

```powershell
mvn spring-boot:run
```

在 `learn_gshdjua-main/agent-service/rag-service` 中运行：

```powershell
python -m pip install -r requirements.txt
python -m uvicorn app.main:app --host 127.0.0.1 --port 8091
```

在 `learn_gshdjua-main/agent-service` 中运行：

```powershell
python -m pip install -r requirements.txt
python -m uvicorn app.main:app --host 127.0.0.1 --port 8101
```

在前端目录运行：

```powershell
npm ci
npm run dev
```

默认打开 `http://localhost:5173`。开发代理将业务接口转发到 8080 和 8082。本地日志、私有配置、用户数据、评测报告、索引及媒体文件均留在各自的运行环境。评测用例里的示例歌曲 ID 应与你的测试歌库对应。

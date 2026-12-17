import hashlib
import json
from functools import partial
from datetime import datetime, timezone
import logging
import re

import pymysql

from app.config import get_mysql_config
from app.embeddings import select_preferences

logger = logging.getLogger(__name__)



_TOPIC_ALIASES = {
    "摇滚乐": "摇滚", "rock": "摇滚", "rock音乐": "摇滚",
    "动漫音乐": "动漫歌曲", "二次元音乐": "动漫歌曲",
    "二次元歌曲": "动漫歌曲", "动画歌曲": "动漫歌曲",
    "动漫类型的歌曲": "动漫歌曲", "动漫类型歌曲": "动漫歌曲",
    "古典乐": "古典音乐", "classical": "古典音乐",
    "电子乐": "电子音乐", "electronic": "电子音乐",
    "爵士乐": "爵士", "jazz": "爵士",
    "嘻哈音乐": "嘻哈", "hiphop": "嘻哈", "hip-hop": "嘻哈",
}


def preference_topic_key(content: str) -> str:
    normalized = re.sub(r"[\s，,。！？!?；;：:]", "", content.lower())
    topic = _TOPIC_ALIASES.get(normalized, normalized)
    return hashlib.sha256(topic.encode("utf-8")).hexdigest()


class UserPreferenceMemory:
    """按登录用户保存和读取明确表达的音乐偏好。"""

    # 只提取用户明确表达的喜欢或回避偏好。
    _PREFERENCE_PATTERNS = (
        (
            "preference",
            re.compile(r"(?:我喜欢|我偏好|我爱听)([^。！？\n，,；;]{1,80})"),
        ),
        (
            "avoidance",
            re.compile(r"(?:我不喜欢|我不爱听|不要推荐|别推荐)([^。！？\n，,；;]{1,80})"),
        ),
    )
    _EXPIRING_PATTERNS = (
        (
            "preference",
            re.compile(
                r"(?:这周|本周|接下来(?:一|1)周|未来(?:一|1)周)(?:我)?"
                r"(?:想听|喜欢听|请(?:多)?推荐)([^。！？\n，,；;]{1,80})"
            ),
        ),
        (
            "avoidance",
            re.compile(
                r"(?:这周|本周|接下来(?:一|1)周|未来(?:一|1)周)(?:我)?"
                r"(?:不想听|不要推荐|别推荐)([^。！？\n，,；;]{1,80})"
            ),
        ),
    )
    _TEMPORARY_SIGNALS = ("今天", "现在", "这次", "此刻", "今晚", "暂时", "刚才")
    _REQUEST_TAIL_PATTERNS = (
        re.compile(
            r"(?:请(?:你)?|麻烦(?:你)?|你(?:能不能|能否|可不可以|可以|能)?"
            r"|能不能|能否|可不可以|可以|能|可|帮我|给我|我?想)"
            r"(?:不要|别|再|也|先|多|继续|就)*(?:帮我|给我)?"
            r"(?:再|多|继续)?(?:推荐|介绍|找|播放|来|列出|听)"
        ),
        re.compile(
            r"(?:再|多|继续)?(?:推荐|介绍|找|播放|来|列出)(?:给我)?(?:几|一|些)"
        ),
    )
    _UNCERTAIN_TOPIC = re.compile(r"什么|哪些|哪(?:一)?种|哪类|是否|是不是|还是")
    _QUESTION_ENDINGS = ("吗", "么", "嘛", "呢")
    _TOPIC_SEPARATORS = re.compile(r"\s*(?:、|以及|还有|和|与)\s*")

    # 避免将可能包含敏感个人信息的内容存为音乐偏好。
    _SENSITIVE_WORDS = (
        "密码",
        "口令",
        "密钥",
        "token",
        "手机号",
        "电话",
        "身份证",
        "邮箱",
        "住址",
        "地址",
        "银行卡",
        "信用卡",
        "护照",
        "验证码",
    )
    def get_enabled(self, user_id: int) -> bool:
        with pymysql.connect(**get_mysql_config()) as connection:
            with connection.cursor() as cursor:
                cursor.execute(
                    "SELECT enabled FROM agent_memory_setting WHERE user_id = %s",
                    (user_id,),
                )
                row = cursor.fetchone()
        return row is None or bool(row[0])

    def set_enabled(self, user_id: int, enabled: bool) -> None:
        with pymysql.connect(**get_mysql_config()) as connection:
            with connection.cursor() as cursor:
                cursor.execute(
                    """
                    INSERT INTO agent_memory_setting (user_id, enabled, revision)
                    VALUES (%s, %s, 1)
                    ON DUPLICATE KEY UPDATE
                        enabled = %s,
                        revision = revision + 1
                    """,
                    (user_id, enabled, enabled),
                )
            connection.commit()

    def clear_preferences(self, user_id: int) -> int:
        with pymysql.connect(**get_mysql_config()) as connection:
            with connection.cursor() as cursor:
                cursor.execute(
                    """
                    INSERT INTO agent_memory_setting (user_id, enabled, revision)
                    VALUES (%s, 1, 1)
                    ON DUPLICATE KEY UPDATE revision = revision + 1
                    """,
                    (user_id,),
                )
                cursor.execute(
                    "DELETE FROM agent_user_preference WHERE user_id = %s",
                    (user_id,),
                )
                deleted_count = cursor.rowcount
            connection.commit()
        return deleted_count

    def load_context(
            self, user_id: int | None, query: str = "", *, track_access: bool = False
    ) -> tuple[list[str], int | None]:
        if user_id is None or user_id < 1:
            return [], None

        try:
            with pymysql.connect(
                    **get_mysql_config(),
                    cursorclass=pymysql.cursors.DictCursor,
            ) as connection:
                with connection.cursor() as cursor:
                    cursor.execute(
                        """
                        SELECT COALESCE(s.enabled, 1) AS enabled,
                               COALESCE(s.revision, 0) AS revision,
                            p.id, p.memory_type, p.content, p.importance, p.confidence,
                            UNIX_TIMESTAMP(p.updated_at) AS updated_at_epoch,
                               p.embedding, p.embedding_model
                        FROM (SELECT %s AS user_id) AS u
                        LEFT JOIN agent_memory_setting AS s ON s.user_id = u.user_id
                        LEFT JOIN agent_user_preference AS p
                                                      ON p.user_id = u.user_id
                           AND COALESCE(s.enabled, 1) = 1
                                                      AND p.superseded_by IS NULL
                           AND (p.expires_at IS NULL OR p.expires_at > CURRENT_TIMESTAMP)
                        ORDER BY p.updated_at DESC, p.id DESC
                        LIMIT 100
                        """,
                        (user_id,),
                    )
                    rows = cursor.fetchall()

            if not rows[0]["enabled"]:
                return [], None

            candidates = [row for row in rows if row["content"] is not None]
            save_embeddings = (
                partial(self._save_preference_embeddings, user_id) if track_access else None
            )
            selected = select_preferences(query, candidates, save_embeddings=save_embeddings)
            revision = int(rows[0]["revision"])
            if track_access:
                self._record_preference_access(user_id, revision, selected)

            preferences = [
                ("喜欢听：" if row["memory_type"] == "preference" else "不想听：")
                + row["content"]
                for row in selected
            ]
            return preferences, revision
        except Exception:
            logger.exception("读取用户音乐偏好失败")
            return [], None
    def _save_preference_embeddings(
        self, user_id: int, rows: list[dict], vectors: list[list[float]], model: str
    ) -> None:
        params = [
            (json.dumps(vector), model, user_id, row["id"], row["content"])
            for row, vector in zip(rows, vectors)
        ]
        try:
            with pymysql.connect(**get_mysql_config()) as connection:
                with connection.cursor() as cursor:
                    cursor.executemany(
                        """
                        UPDATE agent_user_preference
                        SET embedding = %s, embedding_model = %s, updated_at = updated_at
                        WHERE user_id = %s AND id = %s
                          AND BINARY content = BINARY %s
                          AND superseded_by IS NULL
                          AND (expires_at IS NULL OR expires_at > CURRENT_TIMESTAMP)
                        """,
                        params,
                    )
                connection.commit()
        except pymysql.MySQLError:
            logger.exception("保存音乐偏好向量失败")

    def _record_preference_access(
        self, user_id: int, revision: int, selected: list[dict]
    ) -> None:
        if not selected:
            return

        preference_ids = [row["id"] for row in selected]
        placeholders = ", ".join(["%s"] * len(preference_ids))
        try:
            with pymysql.connect(**get_mysql_config()) as connection:
                with connection.cursor() as cursor:
                    self._lock_preference_writes(cursor, user_id)
                    cursor.execute(
                        """
                        SELECT enabled, revision FROM agent_memory_setting
                        WHERE user_id = %s FOR UPDATE
                        """,
                        (user_id,),
                    )
                    enabled, current_revision = cursor.fetchone()
                    if not enabled or current_revision != revision:
                        return

                    cursor.execute(
                        f"""
                        UPDATE agent_user_preference
                        SET access_count = access_count + 1,
                            last_accessed_at = CURRENT_TIMESTAMP,
                            updated_at = updated_at
                        WHERE user_id = %s AND id IN ({placeholders})
                          AND superseded_by IS NULL
                          AND (expires_at IS NULL OR expires_at > CURRENT_TIMESTAMP)
                        """,
                        (user_id, *preference_ids),
                    )
                connection.commit()
        except pymysql.MySQLError:
            logger.exception("记录音乐偏好召回次数失败")

    def list_preferences(self, user_id: int | None) -> list[dict]:
        """列出指定用户保存的音乐偏好。"""

        if user_id is None or user_id < 1:
            return []

        try:
            connection = pymysql.connect(
                **get_mysql_config(),
                cursorclass=pymysql.cursors.DictCursor,
            )
            try:
                with connection.cursor() as cursor:
                    cursor.execute(
                        """
                                                                    SELECT id, memory_type, content, created_at, updated_at, access_count,
                               UNIX_TIMESTAMP(last_accessed_at) AS last_accessed_epoch,
                               UNIX_TIMESTAMP(expires_at) AS expires_at_epoch,
                                                              CASE
                                    WHEN superseded_by IS NOT NULL THEN 'superseded'
                                    WHEN expires_at <= CURRENT_TIMESTAMP THEN 'expired'
                                    ELSE 'active'
                               END AS status
                        FROM agent_user_preference
                        WHERE user_id = %s
                        ORDER BY FIELD(status, 'active', 'expired', 'superseded'), updated_at DESC, id DESC
                        LIMIT 100
                        """,
                        (user_id,),
                    )
                    rows = cursor.fetchall()
            finally:
                connection.close()

            # 将数据库行转换为不含其他用户数据的接口结果。
            return [
                {
                    "id": int(row["id"]),
                    "memoryType": row["memory_type"],
                    "content": row["content"],
                    "status": row["status"],
                    "accessCount": int(row["access_count"]),
                    "lastAccessedAt": (
                        datetime.fromtimestamp(
                            int(row["last_accessed_epoch"]), timezone.utc
                        ).isoformat()
                        if row["last_accessed_epoch"] is not None
                        else None
                    ),
                    "expiresAt": (
                        datetime.fromtimestamp(int(row["expires_at_epoch"]), timezone.utc).isoformat()
                        if row["expires_at_epoch"] is not None
                        else None
                    ),
                    "createdAt": (
                        row["created_at"].isoformat()
                        if row["created_at"] is not None
                        else None
                    ),
                    "updatedAt": (
                        row["updated_at"].isoformat()
                        if row["updated_at"] is not None
                        else None
                    ),
                }
                for row in rows
            ]
        except Exception:
            # 偏好列表读取失败不影响普通聊天。
            logger.exception("读取用户音乐偏好列表失败")
            return []

    def update_preference(
            self, user_id: int | None, preference_id: int, content: str
    ) -> bool:
        if user_id is None or user_id < 1 or preference_id < 1 or not content:
            return False

        content = content.strip()
        if not content or len(content) > 255:
            return False
        if any(word in content.lower() for word in self._SENSITIVE_WORDS):
            return False

        normalized_content = re.sub(r"\s+", "", content).lower()
        memory_key = hashlib.sha256(normalized_content.encode("utf-8")).hexdigest()
        topic_key = preference_topic_key(content)

        try:
            with pymysql.connect(**get_mysql_config()) as connection:
                with connection.cursor() as cursor:
                    self._lock_preference_writes(cursor, user_id)
                    cursor.execute(
                        """
                        UPDATE agent_user_preference
                        SET content = %s, normalized_content = %s, memory_key = %s,
                                                      topic_key = %s, superseded_by = NULL, expires_at = NULL,
                            embedding = NULL, embedding_model = NULL,
                            updated_at = CURRENT_TIMESTAMP
                        WHERE id = %s AND user_id = %s
                        """,
                        (content, normalized_content[:255], memory_key, topic_key,
                         preference_id, user_id),
                    )
                    if cursor.rowcount != 1:
                        return False
                    self._supersede_topic(cursor, user_id, preference_id, topic_key)
                connection.commit()
            return True
        except pymysql.err.IntegrityError as error:
            if error.args[0] != 1062:
                logger.exception("更新用户音乐偏好失败")
            return False
        except Exception:
            logger.exception("更新用户音乐偏好失败")
            return False

    def delete_preference(
        self,
        user_id: int | None,
        preference_id: int,
    ) -> bool:
        """删除指定用户的一条音乐偏好。"""

        if user_id is None or user_id < 1 or preference_id < 1:
            return False

        try:
            connection = pymysql.connect(**get_mysql_config())
            try:
                with connection.cursor() as cursor:
                    cursor.execute(
                        """
                        DELETE FROM agent_user_preference
                        WHERE id = %s AND user_id = %s
                        """,
                        (preference_id, user_id),
                    )
                    deleted = cursor.rowcount == 1

                connection.commit()
                return deleted
            except Exception:
                connection.rollback()
                raise
            finally:
                connection.close()
        except Exception:
            # 删除失败时记录错误，不把数据库异常暴露给调用方。
            logger.exception("删除用户音乐偏好失败")
            return False

    def reactivate_preference(self, user_id: int, preference_id: int) -> bool:
        with pymysql.connect(**get_mysql_config()) as connection:
            with connection.cursor() as cursor:
                self._lock_preference_writes(cursor, user_id)
                cursor.execute(
                    """
                    SELECT topic_key FROM agent_user_preference
                    WHERE user_id = %s AND id = %s FOR UPDATE
                    """,
                    (user_id, preference_id),
                )
                row = cursor.fetchone()
                if row is None:
                    return False

                cursor.execute(
                    """
                    UPDATE agent_user_preference
                    SET expires_at = NULL, superseded_by = NULL, updated_at = CURRENT_TIMESTAMP
                    WHERE user_id = %s AND id = %s
                    """,
                    (user_id, preference_id),
                )
                self._supersede_topic(cursor, user_id, preference_id, row[0])
            connection.commit()
        return True

    @staticmethod
    def _lock_preference_writes(cursor, user_id: int) -> None:
        cursor.execute(
            """
            INSERT INTO agent_memory_setting (user_id)
            VALUES (%s)
            ON DUPLICATE KEY UPDATE revision = revision
            """,
            (user_id,),
        )

    @staticmethod
    def _supersede_topic(cursor, user_id: int, preference_id: int, topic_key: str) -> None:
        cursor.execute(
            """
            UPDATE agent_user_preference
            SET superseded_by = %s
            WHERE user_id = %s AND topic_key = %s AND id <> %s
              AND superseded_by IS NULL
              AND (expires_at IS NULL OR expires_at > CURRENT_TIMESTAMP)
            """,
            (preference_id, user_id, topic_key, preference_id),
        )

    def _extract_candidates(
            self, message: str, patterns: tuple
    ) -> list[tuple[str, str, str, str]]:
        candidates = []
        seen = set()

        for memory_type, pattern in patterns:
            for match in pattern.finditer(message):
                value = re.split(r"但|不过|然而", match.group(1), maxsplit=1)[0]
                value = value.strip(" ，,。！？!?；;")
                boundaries = [
                    tail.start()
                    for request_pattern in self._REQUEST_TAIL_PATTERNS
                    if (tail := request_pattern.search(value)) is not None
                ]
                if boundaries:
                    value = value[:min(boundaries)].strip(" ，,。！？!?；;的")

                if (
                        not value
                        or len(value) > 60
                        or self._UNCERTAIN_TOPIC.search(value)
                        or value.endswith(self._QUESTION_ENDINGS)
                ):
                    continue

                for part in self._TOPIC_SEPARATORS.split(value):
                    content = part.strip(" ，,。！？!?；;")
                    if not content:
                        continue

                    normalized_content = re.sub(r"\s+", "", content).lower()
                    key = (memory_type, normalized_content)
                    if key in seen:
                        continue
                    seen.add(key)
                    memory_key = hashlib.sha256(normalized_content.encode("utf-8")).hexdigest()
                    candidates.append((memory_type, content, normalized_content, memory_key))

        return candidates

    def capture(
            self, user_id: int | None, message: str, revision: int | None
    ) -> int:
        """从用户明确表达的句子中提取偏好并保存。"""

        if user_id is None or user_id < 1 or revision is None:
            return 0
        message = (message or "").strip()
        if not message or any(word in message.lower() for word in self._SENSITIVE_WORDS):
            return 0

        candidates = self._extract_candidates(message, self._EXPIRING_PATTERNS)
        expires_in_days = 7
        if not candidates and not any(signal in message for signal in self._TEMPORARY_SIGNALS):
            candidates = self._extract_candidates(message, self._PREFERENCE_PATTERNS)
            expires_in_days = None

        if not candidates:
            return 0

        try:
            connection = pymysql.connect(**get_mysql_config())
            try:
                with connection.cursor() as cursor:
                    self._lock_preference_writes(cursor, user_id)
                    cursor.execute(
                        """
                        SELECT enabled, revision
                        FROM agent_memory_setting
                        WHERE user_id = %s
                        FOR UPDATE
                        """,
                        (user_id,),
                    )
                    enabled, current_revision = cursor.fetchone()
                    if not enabled or current_revision != revision:
                        connection.rollback()
                        return 0

                    for (
                            memory_type,
                            content,
                            normalized_content,
                            memory_key,
                    ) in candidates:
                        topic_key = preference_topic_key(content)
                        cursor.execute(
                            """
                            INSERT INTO agent_user_preference (
                                user_id, memory_type, content, normalized_content,
                                memory_key, expires_at, topic_key
                            )
                            VALUES (%s, %s, %s, %s, %s,
                                    TIMESTAMPADD(DAY, %s, CURRENT_TIMESTAMP), %s)
                            ON DUPLICATE KEY UPDATE
                                                               id = LAST_INSERT_ID(id),
                                embedding = IF(BINARY content = BINARY VALUES(content), embedding, NULL),
                                embedding_model = IF(BINARY content = BINARY VALUES(content), embedding_model, NULL),
                                content = VALUES(content),
                                normalized_content = VALUES(normalized_content),
                                expires_at = VALUES(expires_at),
                                                                topic_key = VALUES(topic_key),
                                confidence = LEAST(1.00, confidence + 0.05),
                                superseded_by = NULL,
                                updated_at = CURRENT_TIMESTAMP
                            """,
                            (user_id, memory_type, content, normalized_content,
                             memory_key, expires_in_days, topic_key),
                        )
                        self._supersede_topic(cursor, user_id, cursor.lastrowid, topic_key)

                connection.commit()
            except Exception:
                connection.rollback()
                raise
            finally:
                connection.close()

            return len(candidates)
        except Exception:
            # 偏好写入失败不影响当前轮回答。
            logger.exception("保存用户音乐偏好失败")
            return 0


# Agent 进程内共享一个偏好记忆仓库实例。
user_preference_memory = UserPreferenceMemory()
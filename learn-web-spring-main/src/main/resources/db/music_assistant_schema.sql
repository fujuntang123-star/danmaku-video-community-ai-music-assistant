-- 音乐助手会话表。
CREATE TABLE IF NOT EXISTS music_assistant_conversation (
                                                            id BIGINT AUTO_INCREMENT PRIMARY KEY COMMENT '会话主键',
                                                            user_id INT UNSIGNED NOT NULL COMMENT '登录用户 ID',
                                                            title VARCHAR(100) NOT NULL DEFAULT '新对话' COMMENT '会话标题',
                                                            selected_model_id VARCHAR(191) NOT NULL DEFAULT '',
                                                            created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
                                                            updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
                                                                ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
                                                            KEY idx_music_assistant_conversation_user_updated (user_id, updated_at),
                                                            CONSTRAINT fk_music_assistant_conversation_user
                                                                FOREIGN KEY (user_id) REFERENCES user (id)
                                                                    ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- 音乐助手消息表。
CREATE TABLE IF NOT EXISTS music_assistant_message (
                                                       id BIGINT AUTO_INCREMENT PRIMARY KEY COMMENT '消息主键',
                                                       conversation_id BIGINT NOT NULL COMMENT '所属会话',
                                                       role VARCHAR(20) NOT NULL COMMENT '消息角色',
                                                       content MEDIUMTEXT NOT NULL COMMENT '消息内容',
                                                       created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
                                                       KEY idx_music_assistant_message_conversation_id (conversation_id, id),
                                                       CONSTRAINT fk_music_assistant_message_conversation
                                                           FOREIGN KEY (conversation_id)
                                                               REFERENCES music_assistant_conversation (id)
                                                               ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
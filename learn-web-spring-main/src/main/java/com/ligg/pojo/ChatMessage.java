package com.ligg.pojo;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 聊天消息，对应 chat_message 表。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ChatMessage {

    // 消息 ID
    private Long id;

    // 发送者账号，对应 from_user
    private String fromUser;

    // 接收者账号，对应 to_user
    private String toUser;

    // 消息正文
    private String content;

    // 发送时间
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime sendTime;

    // 是否已读，对应 is_read
    private Boolean isRead;

    // 数据库记录创建时间
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime createdAt;
}
package com.ligg.pojo.assistant;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * 表示 blibliweb.music_assistant_message 中的一条消息。
 *
 * 用于保存助手回复并接收数据库生成的消息 ID，
 * 后续待确认任务会通过该 ID 关联到助手回复。
 */
@Getter
@Setter
@NoArgsConstructor
public class MusicAssistantMessage {

    /** 消息主键，由数据库生成并回填。 */
    private Long id;

    /** 消息所属的会话 ID。 */
    private Long conversationId;

    /** 会话所属用户 ID，由后端认证信息提供。 */
    private Long userId;

    /** 消息角色，例如 assistant。 */
    private String role;

    /** 消息正文。 */
    private String content;

    /**
     * 歌曲引用的 JSON 字符串，对应数据库 song_refs 列。
     * 没有关联歌曲时保存空 JSON 数组字符串。
     */
    private String songRefs;
    /** Agent 为本次助手回复生成的追踪 ID，用于查询对应的执行审计。 */
    private String traceId;
    /** 消息创建时间，由数据库生成。 */
    private LocalDateTime createdAt;
}
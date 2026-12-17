package com.ligg.pojo.assistant;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * 表示一项需要用户确认后才执行的音乐助手任务。
 *
 * 该对象对应 blibliweb.agent_task_plan。
 * 歌曲 ID 列表由关联的 agent_task_plan_song 表单独保存。
 */
@Getter
@Setter
@NoArgsConstructor
public class AgentTaskPlan {

    /** 任务主键，由数据库生成。 */
    private Long id;

    /** 当前登录用户 ID，由后端认证信息取得。 */
    private Long userId;

    /** 创建任务的音乐助手会话 ID。 */
    private Long conversationId;

    /** 提出该任务的助手消息 ID。 */
    private Long assistantMessageId;

    /** 待执行的操作类型，例如创建歌单或收藏歌曲。 */
    private String actionType;

    /** 展示给用户确认的操作说明。 */
    private String title;

    /** 新建歌单名称，或现有目标歌单名称。 */
    private String playlistName;

    /** 目标歌单 ID，关联 springweb_demo 中的歌单。 */
    private Integer targetPlaylistId;

    /**
     * 一次性确认令牌。
     * 不要将它写入日志；执行接口需同时校验用户归属和令牌。
     */
    private String confirmationToken;

    /** 任务状态，例如 pending、succeeded、failed 或 cancelled。 */
    private String status;

    /** 用户确认任务的截止时间。 */
    private LocalDateTime expiresAt;

    /** 执行成功后生成或影响的歌单 ID。 */
    private Integer resultPlaylistId;

    /** 执行成功后的说明。 */
    private String resultMessage;

    /** 执行失败时保存的错误代码。 */
    private String errorCode;

    /** 可向用户展示的失败说明，不保存敏感堆栈信息。 */
    private String errorMessage;

    /** 任务已重试的次数。 */
    private Integer retryCount;

    /** 最近一次重试时间，没有重试时为 null。 */
    private LocalDateTime lastRetryAt;

    /** 任务创建时间。 */
    private LocalDateTime createdAt;

    /** 任务最近更新时间。 */
    private LocalDateTime updatedAt;

    /** 任务实际执行完成时间，未执行时为 null。 */
    private LocalDateTime executedAt;
}
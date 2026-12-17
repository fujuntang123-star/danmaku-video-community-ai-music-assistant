package com.ligg.mapper.assistant;
// 用于把有效的待确认任务原子地切换为执行中。
import org.apache.ibatis.annotations.Update;
import com.ligg.pojo.assistant.AgentTaskPlan;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
// 用正则从用户明确指定的歌单名称中提取名称。
import java.util.regex.Matcher;
import java.util.regex.Pattern;
/**
 * 访问 blibliweb 中的待确认任务计划。
 *
 * 所有读取都按 userId 限定，避免用户访问其他账号的任务。
 */
@Mapper
public interface AgentTaskPlanMapper {

    /**
     * 保存一条待确认任务，并把数据库生成的主键回填到 plan.id。
     * 本方法只保存计划，不执行歌单或收藏操作。
     */
    @Insert("""
        INSERT INTO agent_task_plan (
            user_id,
            conversation_id,
            assistant_message_id,
            action_type,
            title,
            playlist_name,
            target_playlist_id,
            confirmation_token,
            status,
            expires_at
        )
        VALUES (
            #{userId},
            #{conversationId},
            #{assistantMessageId},
            #{actionType},
            #{title},
            #{playlistName},
            #{targetPlaylistId},
            #{confirmationToken},
            #{status},
            #{expiresAt}
        )
        """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(AgentTaskPlan plan);

    /**
     * 查询指定用户在某条助手消息下创建的任务。
     * 用户 ID 条件用于阻止跨账号读取。
     */
    @Select("""
        SELECT
            id,
            user_id AS userId,
            conversation_id AS conversationId,
            assistant_message_id AS assistantMessageId,
            action_type AS actionType,
            title,
            playlist_name AS playlistName,
            target_playlist_id AS targetPlaylistId,
            confirmation_token AS confirmationToken,
            status,
            expires_at AS expiresAt,
            result_playlist_id AS resultPlaylistId,
            result_message AS resultMessage,
            error_code AS errorCode,
            error_message AS errorMessage,
            retry_count AS retryCount,
            last_retry_at AS lastRetryAt,
            created_at AS createdAt,
            updated_at AS updatedAt,
            executed_at AS executedAt
        FROM agent_task_plan
        WHERE assistant_message_id = #{messageId}
          AND user_id = #{userId}
        ORDER BY id DESC
        LIMIT 1
        """)
    AgentTaskPlan findByMessageAndUser(
            @Param("messageId") Long messageId,
            @Param("userId") Long userId
    );

    /**
     * 按任务 ID 与当前用户 ID 查询任务。
     * 确认或查看任务时必须使用此查询，不能只按任务 ID 查找。
     */
    @Select("""
        SELECT
            id,
            user_id AS userId,
            conversation_id AS conversationId,
            assistant_message_id AS assistantMessageId,
            action_type AS actionType,
            title,
            playlist_name AS playlistName,
            target_playlist_id AS targetPlaylistId,
            confirmation_token AS confirmationToken,
            status,
            expires_at AS expiresAt,
            result_playlist_id AS resultPlaylistId,
            result_message AS resultMessage,
            error_code AS errorCode,
            error_message AS errorMessage,
            retry_count AS retryCount,
            last_retry_at AS lastRetryAt,
            created_at AS createdAt,
            updated_at AS updatedAt,
            executed_at AS executedAt
        FROM agent_task_plan
        WHERE id = #{taskId}
          AND user_id = #{userId}
        """)
    AgentTaskPlan findOwned(
            @Param("taskId") Long taskId,
            @Param("userId") Long userId
    );

    /**
     * 保存一首待确认任务中的歌曲。
     *
     * taskId 来自主任务记录，audioId 是歌曲库中的歌曲 ID，
     * sortOrder 用于恢复任务计划里原有的歌曲顺序。
     * 此方法只保存待确认清单，不执行歌单或收藏操作。
     */
    @Insert("""
        INSERT INTO agent_task_plan_song (
            task_id,
            audio_id,
            sort_order
        )
        VALUES (
            #{taskId},
            #{audioId},
            #{sortOrder}
        )
        """)
    int insertSong(
            @Param("taskId") Long taskId,
            @Param("audioId") Integer audioId,
            @Param("sortOrder") Integer sortOrder
    );

    /**
     * 按计划顺序读取任务中的歌曲 ID。
     *
     * 调用方还需要用这些 ID 查询 springweb_demo 中的歌曲资料。
     * 当前用户权限应先通过主任务的 findOwned 校验。
     */
    @Select("""
        SELECT audio_id
        FROM agent_task_plan_song
        WHERE task_id = #{taskId}
        ORDER BY sort_order ASC, id ASC
        """)
    List<Integer> findSongIdsByTaskId(
            @Param("taskId") Long taskId
    );
    /**
     * 认领一条当前用户有效的待确认任务。
     *
     * 只有用户、确认令牌和有效期都匹配，并且任务仍为 pending 时，
     * 才能将其切换到 executing。数据库条件更新可以阻止重复确认。
     */
    @Update("""
    UPDATE agent_task_plan
    SET status = 'executing',
        updated_at = CURRENT_TIMESTAMP
    WHERE id = #{taskId}
      AND user_id = #{userId}
      AND confirmation_token = #{confirmationToken}
      AND status = 'pending'
      AND expires_at > CURRENT_TIMESTAMP
    """)
    int claimPendingPlan(
            @Param("taskId") Long taskId,
            @Param("userId") Long userId,
            @Param("confirmationToken") String confirmationToken
    );

    /**
     * 将正在执行的任务标记为成功，并保存新建的歌单 ID。
     *
     * 只允许更新当前用户仍处于 executing 状态的任务，
     * 避免任务状态已改变时覆盖其他请求写入的结果。
     */
    @Update("""
    UPDATE agent_task_plan
    SET status = 'succeeded',
        result_playlist_id = #{playlistId},
        result_message = #{resultMessage},
        confirmation_token = NULL,
        error_code = '',
        error_message = '',
        executed_at = CURRENT_TIMESTAMP,
        updated_at = CURRENT_TIMESTAMP
    WHERE id = #{taskId}
      AND user_id = #{userId}
      AND status = 'executing'
    """)
    int markSucceeded(
            @Param("taskId") Long taskId,
            @Param("userId") Long userId,
            @Param("playlistId") Integer playlistId,
            @Param("resultMessage") String resultMessage
    );

    /**
     * 将执行失败的任务记录为 failed，保存可供用户查看的简短错误信息。
     *
     * 仍保留任务歌曲清单，便于之后增加安全的重试或人工处理功能。
     */
    @Update("""
    UPDATE agent_task_plan
    SET status = 'failed',
        confirmation_token = NULL,
        error_code = #{errorCode},
        error_message = #{errorMessage},
        updated_at = CURRENT_TIMESTAMP
    WHERE id = #{taskId}
      AND user_id = #{userId}
      AND status = 'executing'
    """)
    int markFailed(
            @Param("taskId") Long taskId,
            @Param("userId") Long userId,
            @Param("errorCode") String errorCode,
            @Param("errorMessage") String errorMessage
    );


    @Update("""
    UPDATE agent_task_plan
    SET status = 'cancelled',
        confirmation_token = NULL,
        result_message = '已取消任务',
        updated_at = CURRENT_TIMESTAMP
    WHERE id = #{taskId}
      AND user_id = #{userId}
      AND status = 'pending'
      AND expires_at > CURRENT_TIMESTAMP
    """)
    int cancelPendingPlan(@Param("taskId") Long taskId, @Param("userId") Long userId);



    @Update("""
    UPDATE agent_task_plan
    SET status = 'pending',
        confirmation_token = #{token},
        expires_at = #{expiresAt},
        error_code = '',
        error_message = '',
        retry_count = retry_count + 1,
        last_retry_at = CURRENT_TIMESTAMP,
        updated_at = CURRENT_TIMESTAMP
    WHERE id = #{taskId}
      AND user_id = #{userId}
      AND status = 'failed'
      AND error_code = 'EXECUTION_CONNECTION_FAILED'
    """)
    int reopenFailedPlan(
            @Param("taskId") Long taskId,
            @Param("userId") Long userId,
            @Param("token") String token,
            @Param("expiresAt") LocalDateTime expiresAt
    );
    @Select("""
    SELECT t.id, t.conversationId, t.conversationTitle, t.title,
           t.status, t.message, t.retryable,
           DATE_FORMAT(t.updatedAt, '%Y-%m-%d %H:%i:%s') AS updatedAt
    FROM (
        SELECT p.id,
               p.conversation_id AS conversationId,
               c.title AS conversationTitle,
               p.title,
               CASE
                   WHEN p.status = 'pending' AND p.expires_at <= CURRENT_TIMESTAMP
                   THEN 'expired'
                   ELSE p.status
               END AS status,
               CASE WHEN p.status = 'failed' THEN p.error_message ELSE p.result_message END AS message,
             CASE
                 WHEN p.status = 'failed' AND p.error_code = 'EXECUTION_CONNECTION_FAILED'
                 THEN 1
                 ELSE 0
             END AS retryable,
               p.updated_at AS updatedAt
        FROM agent_task_plan p
        JOIN music_assistant_conversation c
          ON c.id = p.conversation_id AND c.user_id = p.user_id
        WHERE p.user_id = #{userId}
    ) t
    WHERE #{status,jdbcType=VARCHAR} IS NULL OR t.status = #{status,jdbcType=VARCHAR}
    ORDER BY t.updatedAt DESC, t.id DESC
    LIMIT 50
    """)
    List<Map<String, Object>> listRecentOwnedTasks(
            @Param("userId") Long userId,
            @Param("status") String status
    );
}
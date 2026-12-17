package com.ligg.mapper.assistant;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Delete;
import java.util.List;
import java.util.Map;
import org.apache.ibatis.annotations.Options;
import com.ligg.pojo.assistant.MusicAssistantMessage;
/**
 * 音乐助手消息的数据访问接口。
 */
@Mapper
public interface MusicAssistantMessageMapper {


    /**
     * 通过消息主键和当前用户查询助手回复的审计追踪 ID。
     * 归属校验放在同一条 SQL 中，避免查询其他账号的记录。
     */
    @Select("""
        SELECT message.trace_id
        FROM music_assistant_message AS message
        INNER JOIN music_assistant_conversation AS conversation
            ON conversation.id = message.conversation_id
        WHERE message.id = #{messageId}
          AND conversation.user_id = #{userId}
          AND message.role = 'assistant'
        """)
    String findAssistantTraceIdByUser(
            @Param("messageId") Long messageId,
            @Param("userId") Long userId
    );

    @Insert("""
        INSERT INTO prompt_answer_feedback (
            assistant_message_id, prompt_version, rating, reason, feedback_detail
        )
        SELECT message.id, #{promptVersion}, #{rating},
               #{reason,jdbcType=VARCHAR}, #{detail,jdbcType=VARCHAR}
        FROM music_assistant_message AS message
        INNER JOIN music_assistant_conversation AS conversation
            ON conversation.id = message.conversation_id
        WHERE message.id = #{messageId}
          AND conversation.user_id = #{userId}
          AND message.role = 'assistant'
          AND message.trace_id = #{traceId}
        ON DUPLICATE KEY UPDATE
            prompt_version = #{promptVersion},
            rating = #{rating},
            reason = #{reason,jdbcType=VARCHAR},
            feedback_detail = #{detail,jdbcType=VARCHAR}
        """)
    int saveAnswerFeedback(
            @Param("messageId") Long messageId,
            @Param("userId") Long userId,
            @Param("traceId") String traceId,
            @Param("promptVersion") String promptVersion,
            @Param("rating") String rating,
            @Param("reason") String reason,
            @Param("detail") String detail
    );

    @Delete("""
        DELETE feedback
        FROM prompt_answer_feedback AS feedback
        INNER JOIN music_assistant_message AS message
            ON message.id = feedback.assistant_message_id
        INNER JOIN music_assistant_conversation AS conversation
            ON conversation.id = message.conversation_id
        WHERE message.id = #{messageId}
          AND conversation.user_id = #{userId}
          AND message.role = 'assistant'
        """)
    int deleteAnswerFeedback(
            @Param("messageId") Long messageId,
            @Param("userId") Long userId
    );
    /**
     * 查询指定用户会话中的全部消息。
     * 通过会话表校验所有权，防止仅凭会话 ID 读取其他用户的消息。
     */
    @Select("""
        SELECT
            message.id,
            message.conversation_id AS conversationId,
            message.role,
            message.content,
            message.song_refs AS songRefs,
            message.trace_id AS traceId,
            message.created_at AS createdAt,
            feedback.rating AS feedbackRating,
            feedback.reason AS feedbackReason,
                        feedback.feedback_detail AS feedbackDetail,
                        plan.id AS taskPlanId,
                        plan.action_type AS taskPlanActionType,
                        plan.title AS taskPlanTitle,
                        plan.playlist_name AS taskPlanPlaylistName,
                        CASE
                            WHEN plan.status = 'pending' AND plan.expires_at <= CURRENT_TIMESTAMP
                            THEN 'expired'
                            ELSE plan.status
                        END AS taskPlanStatus,
                        CASE
                            WHEN plan.status = 'pending' AND plan.expires_at > CURRENT_TIMESTAMP
                            THEN plan.confirmation_token
                        END AS taskPlanConfirmationToken,
                        GREATEST(0, TIMESTAMPDIFF(MICROSECOND, CURRENT_TIMESTAMP(3), plan.expires_at) DIV 1000)
                            AS taskPlanConfirmationRemainingMs,
                        plan.result_playlist_id AS taskPlanResultPlaylistId,
                        plan.result_message AS taskPlanResultMessage,
                        plan.error_code AS taskPlanErrorCode,
                        plan.error_message AS taskPlanErrorMessage
        FROM music_assistant_message AS message
        INNER JOIN music_assistant_conversation AS conversation
            ON conversation.id = message.conversation_id
        LEFT JOIN prompt_answer_feedback AS feedback
            ON feedback.assistant_message_id = message.id
                LEFT JOIN agent_task_plan AS plan
                    ON message.role = 'assistant'
                   AND plan.id = (
                        SELECT MAX(candidate.id)
                        FROM agent_task_plan AS candidate
                        WHERE candidate.assistant_message_id = message.id
                          AND candidate.conversation_id = conversation.id
                          AND candidate.user_id = conversation.user_id
                     AND candidate.action_type IN (
                        'create_playlist', 'add_to_playlist', 'remove_from_playlist',
                        'rename_playlist', 'delete_playlist', 'favorite_songs', 'unfavorite_songs'
                    ))
        WHERE message.conversation_id = #{conversationId}
          AND conversation.user_id = #{userId}
        ORDER BY message.id ASC
        """)
    List<Map<String, Object>> findByConversationAndUser(
            @Param("conversationId") Long conversationId,
            @Param("userId") Long userId
    );

    /**
     * 仅当会话属于当前用户时保存用户消息。
     * 用户角色由后端固定为 user，避免请求参数伪造角色。
     */
    @Insert("""
        INSERT INTO music_assistant_message (
            conversation_id,
            role,
            content
        )
        SELECT
            #{conversationId},
            'user',
            #{content}
        FROM DUAL
        WHERE EXISTS (
            SELECT 1
            FROM music_assistant_conversation
            WHERE id = #{conversationId}
              AND user_id = #{userId}
        )
        """)
    int insertUserMessage(
            @Param("conversationId") Long conversationId,
            @Param("userId") Long userId,
            @Param("content") String content
    );

    /**
     * 仅当会话属于当前用户时，保存助手回复和关联歌曲。
     * 插入成功后，数据库生成的消息主键会回填到 message.id。
     */
    @Insert("""
        INSERT INTO music_assistant_message (
            conversation_id,
            role,
            content,
            song_refs,
            trace_id
        )
        SELECT
            #{conversationId},
            #{role},
            #{content},
            #{songRefs},
            #{traceId,jdbcType=VARCHAR}
        FROM DUAL
        WHERE EXISTS (
            SELECT 1
            FROM music_assistant_conversation
            WHERE id = #{conversationId}
              AND user_id = #{userId}
        )
        """)
    @Options(useGeneratedKeys = true, keyProperty = "id", keyColumn = "id")
    int insertAssistantMessage(MusicAssistantMessage message);


    @Select("""
        SELECT
            prompt_version AS promptVersion,
            COUNT(*) AS feedbackCount,
            COUNT(CASE WHEN rating = 'helpful' THEN 1 END) AS helpfulCount,
            COUNT(CASE WHEN rating = 'not_helpful' THEN 1 END) AS notHelpfulCount,
            -- 按提示词版本统计「没帮助」评价中选中的预设原因。
            COUNT(CASE WHEN rating = 'not_helpful' AND reason = 'inaccurate' THEN 1 END) AS inaccurateCount,
            COUNT(CASE WHEN rating = 'not_helpful' AND reason = 'misunderstood' THEN 1 END) AS misunderstoodCount,
            COUNT(CASE WHEN rating = 'not_helpful' AND reason = 'bad_recommendation' THEN 1 END) AS badRecommendationCount,
            COUNT(CASE WHEN rating = 'not_helpful' AND reason = 'too_long' THEN 1 END) AS tooLongCount,
            COUNT(CASE WHEN rating = 'not_helpful' AND reason = 'other' THEN 1 END) AS otherReasonCount,
            ROUND(COUNT(CASE WHEN rating = 'helpful' THEN 1 END) / COUNT(*), 4) AS helpfulRate
        FROM prompt_answer_feedback
        WHERE updated_at >= TIMESTAMPADD(DAY, -#{days}, CURRENT_TIMESTAMP)
        GROUP BY prompt_version
        ORDER BY feedbackCount DESC, prompt_version
        """)
    List<Map<String, Object>> summarizeFeedback(@Param("days") int days);
}

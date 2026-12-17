package com.ligg.mapper.assistant;

import org.apache.ibatis.annotations.*;

import java.util.List;
import java.util.Map;

/**
 * 音乐助手会话的数据访问接口。
 */
@Mapper
public interface MusicAssistantConversationMapper {

    /**
     * 只查询指定登录用户自己的会话。
     */
    @Select("""
            SELECT
                id,
                title,
                selected_model_id AS selectedModelId,
                created_at AS createdAt,
                updated_at AS updatedAt
            FROM music_assistant_conversation
            WHERE user_id = #{userId}
            ORDER BY updated_at DESC, id DESC
            """)
    List<Map<String, Object>> findByUserId(
            @Param("userId") Long userId
    );


    /**
     * 为当前登录用户创建一个新会话。
     * userId 由 Controller 从已验证的身份中提供。
     */
    @Insert("""
            INSERT INTO music_assistant_conversation (user_id, title)
            VALUES (#{userId}, #{title})
            """)
    @Options(
            useGeneratedKeys = true,
            keyProperty = "id",
            keyColumn = "id"
    )
    int insertConversation(Map<String, Object> conversation);


    /**
     * 首条用户消息到达时，用它命名会话。
     * 只修改当前用户仍使用默认标题的会话。
     */
    @Update("""
            UPDATE music_assistant_conversation
            SET title = LEFT(#{title}, 100)
            WHERE id = #{conversationId}
              AND user_id = #{userId}
              AND title = '新对话'
            """)
    int updateDefaultTitle(
            @Param("conversationId") Long conversationId,
            @Param("userId") Long userId,
            @Param("title") String title
    );
    /**
     * 只删除当前登录用户拥有的会话。
     * 数据库外键会级联删除该会话下的消息。
     */
    @Delete("""
            DELETE FROM music_assistant_conversation
            WHERE id = #{conversationId}
              AND user_id = #{userId}
            """)
    int deleteByIdAndUser(
            @Param("conversationId") Long conversationId,
            @Param("userId") Long userId
    );

    /**
     * 更新当前用户会话的最近活动时间。
     */
    @Update("""
            UPDATE music_assistant_conversation
            SET updated_at = CURRENT_TIMESTAMP
            WHERE id = #{conversationId}
              AND user_id = #{userId}
            """)
    int touchUpdatedAt(
            @Param("conversationId") Long conversationId,
            @Param("userId") Long userId
    );

    @Update("""
            UPDATE music_assistant_conversation
            SET selected_model_id = #{modelId}, updated_at = updated_at
            WHERE id = #{conversationId}
              AND user_id = #{userId}
            """)
    int updateSelectedModel(
            @Param("conversationId") Long conversationId,
            @Param("userId") Long userId,
            @Param("modelId") String modelId
    );

    @Select("""
            SELECT selected_model_id
            FROM music_assistant_conversation
            WHERE id = #{conversationId}
              AND user_id = #{userId}
            """)
    String findSelectedModel(
            @Param("conversationId") Long conversationId,
            @Param("userId") Long userId
    );
}
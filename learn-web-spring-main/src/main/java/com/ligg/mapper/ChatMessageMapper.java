package com.ligg.mapper;

import com.ligg.pojo.ChatMessage;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import java.util.List;
import org.apache.ibatis.annotations.Insert;
/**
 * 聊天消息数据库访问接口。
 */
@Mapper
public interface ChatMessageMapper {

    /**
     * 查询双方互相发送的消息。
     * 按发送时间升序排列，相同时间再按 ID 排序。
     */
    @Select("""
            SELECT
                id,
                from_user,
                to_user,
                content,
                send_time,
                is_read,
                created_at
            FROM chat_message
            WHERE (from_user = #{user1} AND to_user = #{user2})
               OR (from_user = #{user2} AND to_user = #{user1})
            ORDER BY send_time ASC, id ASC
            """)
    List<ChatMessage> getChatHistory(
            @Param("user1") String user1,
            @Param("user2") String user2
    );

    /**
     * 只更新指定发送者发给指定接收者的未读消息。
     * is_read：0 表示未读，1 表示已读。
     */
    @Update("""
        UPDATE chat_message
        SET is_read = 1
        WHERE from_user = #{fromUser}
          AND to_user = #{toUser}
          AND is_read = 0
        """)
    int markAsRead(
            @Param("fromUser") String fromUser,
            @Param("toUser") String toUser
    );

    /**
     * 统计这个账号收到的全部未读消息。
     * 没有限制发送者，所以统计所有聊天对象的未读消息。
     */
    @Select("""
        SELECT COUNT(*)
        FROM chat_message
        WHERE to_user = #{username}
          AND is_read = 0
        """)
    Integer getUnreadCount(@Param("username") String username);


    /**
     * 保存新消息。
     * 消息 ID 由数据库自增生成。
     */
    @Insert("""
        INSERT INTO chat_message (
            from_user,
            to_user,
            content,
            send_time,
            is_read,
            created_at
        )
        VALUES (
            #{fromUser},
            #{toUser},
            #{content},
            #{sendTime},
            #{isRead},
            #{createdAt}
        )
        """)
    int insert(ChatMessage message);
}
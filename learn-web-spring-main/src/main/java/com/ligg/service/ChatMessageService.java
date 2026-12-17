package com.ligg.service;

import com.ligg.pojo.ChatMessage;

import java.util.List;

/**
 * 聊天消息业务接口。
 */
public interface ChatMessageService {

    /**
     * 获取两个账号之间的双向聊天记录。
     */
    List<ChatMessage> getChatHistory(String user1, String user2);

    /**
     * 将发送者发给接收者的未读消息标记为已读。
     */
    void markAsRead(String fromUser, String toUser);

    /**
     * 查询指定账号收到的未读消息总数。
     */
    Integer getUnreadCount(String username);

    /**
     * 保存一条聊天消息。
     * 后续由 WebSocket 在接收到消息后调用。
     */
    void saveMessage(ChatMessage message);
}
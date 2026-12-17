package com.ligg.service.impl;

import com.ligg.mapper.ChatMessageMapper;
import com.ligg.pojo.ChatMessage;
import com.ligg.service.ChatMessageService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 聊天消息业务实现。
 */
@Service
public class ChatMessageServiceImpl implements ChatMessageService {

    @Autowired
    private ChatMessageMapper chatMessageMapper;

    /**
     * 沿用原项目：聊天记录直接查询数据库。
     */
    @Override
    public List<ChatMessage> getChatHistory(String user1, String user2) {
        return chatMessageMapper.getChatHistory(user1, user2);
    }


    /**
     * 将对方发给自己的消息标记为已读。
     */
    @Override
    public void markAsRead(String fromUser, String toUser) {
        // 没有未读记录时，更新行数为 0 也是正常结果
        // 重复进入同一个聊天，不应该因此报错
        chatMessageMapper.markAsRead(fromUser, toUser);
    }

    /**
     * 返回当前账号收到的未读消息总数。
     */
    @Override
    public Integer getUnreadCount(String username) {
        return chatMessageMapper.getUnreadCount(username);
    }


    /**
     * 保存聊天消息，并设置初始时间和阅读状态。
     */
    @Override
    public void saveMessage(ChatMessage message) {
        if (message == null) {
            throw new IllegalArgumentException("消息不能为空");
        }

        // 发送者由后续 WebSocket 的登录验证结果提供
        if (message.getFromUser() == null
                || message.getFromUser().isBlank()) {
            throw new IllegalArgumentException("消息发送者不能为空");
        }

        if (message.getToUser() == null
                || message.getToUser().isBlank()) {
            throw new IllegalArgumentException("消息接收者不能为空");
        }

        if (message.getFromUser().equals(message.getToUser())) {
            throw new IllegalArgumentException("不能给自己发送私信");
        }

        String content = message.getContent();

        if (content == null || content.isBlank()) {
            throw new IllegalArgumentException("消息内容不能为空");
        }

        content = content.trim();

        // 沿用原项目消息校验的 150 字符上限，允许中文和表情
        if (content.codePointCount(0, content.length()) > 150) {
            throw new IllegalArgumentException("消息内容不能超过150个字符");
        }

        message.setContent(content);

        // 使用服务器时间，避免前端传入的时间不准确
        LocalDateTime now = LocalDateTime.now();
        message.setSendTime(now);
        message.setCreatedAt(now);

        // 新消息保存时默认未读
        // 接收者进入聊天后，再由已读接口更新
        message.setIsRead(false);

        int rows = chatMessageMapper.insert(message);

        if (rows != 1) {
            throw new IllegalStateException("保存聊天消息失败");
        }
    }
}
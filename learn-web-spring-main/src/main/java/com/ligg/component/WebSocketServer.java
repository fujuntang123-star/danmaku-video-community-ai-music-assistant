package com.ligg.component;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ligg.mapper.user.UserMapper;
import com.ligg.pojo.ChatMessage;
import com.ligg.service.ChatMessageService;
import com.ligg.utils.JwtUtil;
import jakarta.websocket.*;
import jakarta.websocket.server.ServerEndpoint;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 实时私信端点。
 * 每条连接保存自己的账号、令牌和 Session。
 */
@Slf4j
@Component
@ServerEndpoint("/ws/chat")
public class WebSocketServer {

    // 按连接 ID 保存连接，同一账号可以有多个聊天窗口
    private static final Map<String, WebSocketServer> CLIENTS =
            new ConcurrentHashMap<>();

    private static final DateTimeFormatter TIME_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    // 沿用原项目的注入方式：
    // Spring 将业务对象提供给由 WebSocket 容器创建的端点实例
    private static ChatMessageService messageService;
    private static UserMapper userMapper;
    private static StringRedisTemplate redisTemplate;
    private static ObjectMapper objectMapper;

    @Autowired
    public void setDependencies(
            ChatMessageService service,
            UserMapper mapper,
            StringRedisTemplate redis,
            ObjectMapper json
    ) {
        messageService = service;
        userMapper = mapper;
        redisTemplate = redis;
        objectMapper = json;
    }

    // 以下字段属于当前这一条连接
    private Session session;
    private String username;
    private String token;

    /**
     * 建立连接时验证身份。
     * 用户名从经过验证的 token 中读取，不能相信 URL 中的用户名。
     */
    @OnOpen
    public void onOpen(Session session) {
        this.session = session;

        List<String> tokens =
                session.getRequestParameterMap().get("token");

        token = tokens == null || tokens.size() != 1
                ? null : tokens.get(0);

        username = authenticatedUsername();

        if (username == null) {
            closeUnauthorized();
            return;
        }

        CLIENTS.put(session.getId(), this);

        // 通知其他聊天页面更新此账号的在线状态
        broadcastStatus(username);
    }

    /**
     * 验证 Redis 登录记录和 JWT，返回可信的账号。
     */
    private String  authenticatedUsername() {
        if (token == null || token.isBlank()) {
            return null;
        }

        try {
            if (redisTemplate.opsForValue().get(token) == null) {
                return null;
            }

            Map<String, Object> claims = JwtUtil.parseToken(token);
            Object value = claims.get("username");

            return value instanceof String name && !name.isBlank()
                    ? name : null;
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 接收前端发送的 JSON 消息。
     */
    @OnMessage
    public void onMessage(String text) {
        // 长连接可能持续很久，每次发送时重新检查登录状态
        if (username == null
                || !username.equals(authenticatedUsername())) {
            closeUnauthorized();
            return;
        }

        ChatMessage message = new ChatMessage();

        try {
            JsonNode packet = objectMapper.readTree(text);

            if (packet == null
                    || !"chat".equals(packet.path("type").asText())) {
                sendError("消息类型不正确");
                return;
            }

            JsonNode data = packet.path("data");

            if (!data.path("to").isTextual()
                    || !data.path("content").isTextual()) {
                sendError("消息格式不正确");
                return;
            }

            String to = data.path("to").asText().trim();

            if (userMapper.findByUserChat(to).isEmpty()) {
                sendError("接收者不存在");
                return;
            }

            // 发送者来自当前连接验证后的身份
            message.setFromUser(username);
            message.setToUser(to);
            message.setContent(data.path("content").asText());

            // 复用上一步的方法：校验内容、设置时间和未读状态、入库
            messageService.saveMessage(message);
        } catch (IllegalArgumentException e) {
            sendError(e.getMessage());
            return;
        } catch (Exception e) {
            log.error("聊天消息保存失败", e);
            sendError("消息保存失败，请稍后重试");
            return;
        }

        // 只有数据库保存成功，才通知发送者刷新真实聊天记录
        send(Map.of(
                "type", "sent",
                "data", Map.of("to", message.getToUser())
        ));

        // 沿用前端已有的聊天消息格式
        Map<String, Object> response = Map.of(
                "type", "chat",
                "data", Map.of(
                        "from", message.getFromUser(),
                        "to", message.getToUser(),
                        "content", message.getContent(),
                        "time", message.getSendTime().format(TIME_FORMAT)
                )
        );

        // 推送到接收者当前打开的聊天连接
        // 接收者离线时，数据库中的消息仍然保留
        for (WebSocketServer client : CLIENTS.values()) {
            if (message.getToUser().equals(client.username)) {
                client.send(response);
            }
        }
    }

    /**
     * 连接关闭时清理记录，并更新在线状态。
     */
    @OnClose
    public void onClose() {
        CLIENTS.remove(session.getId(), this);

        if (username != null) {
            broadcastStatus(username);
        }
    }

    /**
     * 连接异常时关闭连接，由前端处理重连。
     */
    @OnError
    public void onError(Throwable error) {
        log.warn("聊天连接发生异常，账号：{}", username);

        try {
            if (session != null && session.isOpen()) {
                session.close();
            }
        } catch (IOException ignored) {
        }
    }

    /**
     * 是否至少存在一条打开的聊天连接。
     */
    public static boolean isUserOnline(String username) {
        return CLIENTS.values().stream().anyMatch(client ->
                username.equals(client.username)
                        && client.session.isOpen()
        );
    }

    /**
     * 广播账号的在线状态。
     */
    private static void broadcastStatus(String username) {
        Map<String, Object> packet = Map.of(
                "type", "status",
                "data", Map.of(
                        "username", username,
                        "online", isUserOnline(username)
                )
        );

        CLIENTS.values().forEach(client -> client.send(packet));
    }

    /**
     * 将处理失败原因返回给当前发送者。
     */
    private void sendError(String message) {
        send(Map.of(
                "type", "error",
                "data", Map.of("message", message)
        ));
    }

    /**
     * 将对象转为 JSON，发送到当前连接。
     */
    private void send(Object packet) {
        if (session == null || !session.isOpen()) {
            return;
        }

        try {
            String json = objectMapper.writeValueAsString(packet);

            session.getAsyncRemote().sendText(json, result -> {
                if (!result.isOK()) {
                    log.warn("消息实时推送失败，账号：{}", username);
                }
            });
        } catch (Exception e) {
            log.warn("消息实时推送失败，账号：{}", username);
        }
    }

    /**
     * 身份验证失败时，用 1008 关闭码通知前端。
     */
    private void closeUnauthorized() {
        try {
            session.close(new CloseReason(
                    CloseReason.CloseCodes.VIOLATED_POLICY,
                    "登录状态无效，请重新登录"
            ));
        } catch (IOException ignored) {
        }
    }
}
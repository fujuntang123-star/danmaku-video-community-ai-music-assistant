package com.ligg.controller;

import com.ligg.pojo.Result;
import com.ligg.pojo.user.User;
import com.ligg.service.User.UserService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import com.ligg.pojo.ChatMessage;
import com.ligg.service.ChatMessageService;
import com.ligg.utils.ThreadLocalUtil;
import org.springframework.web.bind.annotation.PostMapping;
import java.util.Map;
import java.util.List;
import com.ligg.component.WebSocketServer;
import java.util.HashMap;


/**
 * 私信相关接口。
 */
@RestController
@RequestMapping("/user")
public class ChatController {

    @Autowired
    private UserService userService;

    // 查询聊天消息
    @Autowired
    private ChatMessageService chatMessageService;
    /**
     * 根据账号查询聊天对象。
     * username 是用户账号，不是昵称。
     */
    @GetMapping("/chat")
    public Result<List<User>> userList(
            @RequestParam("username") String username
    ) {
        if (username.isBlank()) {
            return Result.error("请指定聊天对象");
        }

        String targetUsername = username.trim();

        // 沿用原项目：先判断聊天对象是否为自己
        String message = userService.findUsername(targetUsername);

        if (message != null) {
            return Result.error(message);
        }

        List<User> users = userService.findByUserChat(targetUsername);

        if (users.isEmpty()) {
            return Result.error("聊天对象不存在");
        }

        // 沿用原项目的数组结构，前端读取其中第一项
        return Result.success(users);
    }


    /**
     * 查询两个账号之间的双向聊天记录。
     * 当前登录用户必须属于这段会话。
     */
    @GetMapping("/history")
    public Result<List<ChatMessage>> getChatHistory(
            @RequestParam("user1") String user1,
            @RequestParam("user2") String user2
    ) {
        if (user1.isBlank() || user2.isBlank()) {
            return Result.error("请指定聊天双方账号");
        }

        String firstUsername = user1.trim();
        String secondUsername = user2.trim();

        // 使用登录信息判断查询权限，不能只相信前端参数
        Map<String, Object> claims = ThreadLocalUtil.get();

        if (claims == null || claims.get("username") == null) {
            return Result.error("请先登录");
        }

        String currentUsername = String.valueOf(claims.get("username"));

        // 不允许查询与自己无关的两个人之间的私信
        if (!currentUsername.equals(firstUsername)
                && !currentUsername.equals(secondUsername)) {
            return Result.error("无权查看该聊天记录");
        }

        List<ChatMessage> messages = chatMessageService.getChatHistory(
                firstUsername,
                secondUsername
        );

        return Result.success(messages);
    }


    /**
     * 将指定用户发给当前登录用户的消息标记为已读。
     * fromUser：对方账号。
     * toUser：当前登录账号。
     */
    @PostMapping("/mark-read")
    public Result<Void> markAsRead(
            @RequestParam("fromUser") String fromUser,
            @RequestParam("toUser") String toUser
    ) {
        if (fromUser.isBlank() || toUser.isBlank()) {
            return Result.error("请指定消息发送者和接收者");
        }

        Map<String, Object> claims = ThreadLocalUtil.get();

        if (claims == null || claims.get("username") == null) {
            return Result.error("请先登录");
        }

        String currentUsername = String.valueOf(claims.get("username"));

        // 只能将自己收到的消息标记已读，不能修改其他人的阅读状态
        if (!currentUsername.equals(toUser.trim())) {
            return Result.error("无权修改其他用户的消息状态");
        }

        chatMessageService.markAsRead(
                fromUser.trim(),
                currentUsername
        );

        return Result.success();
    }

    /**
     * 查询当前登录用户收到的未读消息总数。
     * username 参数沿用原项目，但必须与登录身份一致。
     */
    @GetMapping("/unread")
    public Result<Integer> getUnreadCount(
            @RequestParam("username") String username
    ) {
        if (username.isBlank()) {
            return Result.error("请指定用户账号");
        }

        Map<String, Object> claims = ThreadLocalUtil.get();

        if (claims == null || claims.get("username") == null) {
            return Result.error("请先登录");
        }

        String currentUsername = String.valueOf(claims.get("username"));

        if (!currentUsername.equals(username.trim())) {
            return Result.error("无权查询其他用户的未读数量");
        }

        return Result.success(
                chatMessageService.getUnreadCount(currentUsername)
        );
    }

    /**
     * 查询聊天对象是否存在打开的 WebSocket 连接。
     * 与前端现有的在线状态查询对应。
     */
    @GetMapping("/online-status")
    public Result<Map<String, Boolean>> getOnlineStatus(
            @RequestParam("usernames") List<String> usernames
    ) {
        Map<String, Boolean> statuses = new HashMap<>();

        for (String username : usernames) {
            statuses.put(
                    username,
                    WebSocketServer.isUserOnline(username)
            );
        }

        return Result.success(statuses);
    }
}
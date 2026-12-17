package com.ligg.controller.assistant;
import org.springframework.web.bind.annotation.RequestBody;
import com.ligg.mapper.assistant.MusicAssistantConversationMapper;
import com.ligg.pojo.Result;
import com.ligg.utils.ThreadLocalUtil;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.PostMapping;
import com.ligg.mapper.assistant.MusicAssistantMessageMapper;
import org.springframework.web.bind.annotation.PathVariable;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.DeleteMapping;
import com.ligg.pojo.assistant.AgentTaskPlan;
import com.ligg.service.assistant.AgentTaskPlanService;
import com.ligg.service.assistant.PlaylistExecutionClient;
/**
 * 音乐助手接口。
 * 当前用户身份从登录拦截器验证后的 JWT claims 中取得。
 */
@RestController
@RequestMapping("/assistant")
public class AssistantSessionController {

    @Autowired
    private MusicAssistantConversationMapper conversationMapper;

    // 查询消息时使用，并通过会话所属用户进行权限过滤。
    @Autowired
    private MusicAssistantMessageMapper messageMapper;
    // 执行用户已确认的 Agent 任务。
    @Autowired
    private AgentTaskPlanService taskPlanService;
    /**
     * 返回当前请求对应的可信身份，用于验证登录凭证传递链路。
     */
    @GetMapping("/session")
    public Result<Map<String, Object>> getCurrentSession() {
        Map<String, Object> claims = ThreadLocalUtil.get();

        if (claims == null
                || claims.get("id") == null
                || claims.get("username") == null) {
            return Result.error("请先登录");
        }

        return Result.success(Map.of(
                "userId", claims.get("id"),
                "username", claims.get("username")
        ));
    }

    /**
     * 列出当前登录用户自己的音乐助手会话。
     * userId 不来自请求参数，而是从已验证的登录身份中读取。
     */
    @GetMapping("/conversations")
    public Result<List<Map<String, Object>>> listConversations() {
        Map<String, Object> claims = ThreadLocalUtil.get();

        if (claims == null || claims.get("id") == null) {
            return Result.error("请先登录");
        }

        Long currentUserId = Long.valueOf(
                String.valueOf(claims.get("id"))
        );

        return Result.success(
                conversationMapper.findByUserId(currentUserId)
        );
    }

    /**
     * 创建一个新会话，归属当前登录用户。
     * 请求不接收 userId，避免客户端伪造会话所有者。
     */
    @PostMapping("/conversations")
    public Result<Map<String, Object>> createConversation() {
        Map<String, Object> claims = ThreadLocalUtil.get();

        // 用户 ID 必须来自登录拦截器验证后的身份。
        if (claims == null || claims.get("id") == null) {
            return Result.error("请先登录");
        }

        Map<String, Object> conversation = new HashMap<>();
        conversation.put(
                "userId",
                Long.valueOf(String.valueOf(claims.get("id")))
        );
        conversation.put("title", "新对话");

        // MyBatis 会把数据库生成的会话 ID 写回 conversation。
        int affectedRows = conversationMapper.insertConversation(conversation);

        if (affectedRows != 1 || conversation.get("id") == null) {
            return Result.error("创建会话失败");
        }

        return Result.success(Map.of(
                "id", conversation.get("id"),
                "title", conversation.get("title"),
                "selectedModelId", ""
        ));
    }

    /**
     * 查询当前登录用户指定会话中的消息。
     * conversationId 可以来自请求，但必须和当前用户身份一起校验。
     */
    @GetMapping("/conversations/{conversationId}/messages")
    public Result<List<Map<String, Object>>> listMessages(
            @PathVariable Long conversationId
    ) {
        Map<String, Object> claims = ThreadLocalUtil.get();

        // userId 只从登录拦截器验证过的身份中读取。
        if (claims == null || claims.get("id") == null) {
            return Result.error("请先登录");
        }

        Long currentUserId = Long.valueOf(
                String.valueOf(claims.get("id"))
        );

        // SQL 同时限制会话 ID 和所属用户，其他用户的消息不会返回。
        return Result.success(
                messageMapper.findByConversationAndUser(
                        conversationId,
                        currentUserId
                )
        );
    }


    /**
     * 保存当前登录用户发出的消息。
     * 请求正文只包含 content，不接受 userId 或 role。
     */
    @PostMapping("/conversations/{conversationId}/messages")
    public Result<Map<String, Object>> saveUserMessage(
            @PathVariable Long conversationId,
            @RequestBody Map<String, String> body
    ) {
        Map<String, Object> claims = ThreadLocalUtil.get();

        // 身份从已验证的登录 claims 取得。
        if (claims == null || claims.get("id") == null) {
            return Result.error("请先登录");
        }

        String content = body == null ? null : body.get("content");

        // 限制空消息和过长消息，避免无效数据写入。
        if (content == null || content.isBlank() || content.length() > 10000) {
            return Result.error("消息不能为空且不能超过 10000 个字符");
        }

        Long currentUserId = Long.valueOf(
                String.valueOf(claims.get("id"))
        );

        // Mapper 只会在会话属于当前用户时插入消息。
        int affectedRows = messageMapper.insertUserMessage(
                conversationId,
                currentUserId,
                content.trim()
        );

        if (affectedRows != 1) {
            // 不区分会话不存在和会话属于其他用户，避免泄露会话信息。
            return Result.error("会话不存在或无权访问");
        }

        return Result.success(Map.of("saved", true));
    }

    /**
     * 删除当前登录用户自己的会话。
     * userId 只从已验证的登录 claims 中取得。
     */
    @DeleteMapping("/conversations/{conversationId}")
    public Result<Map<String, Object>> deleteConversation(
            @PathVariable Long conversationId
    ) {
        Map<String, Object> claims = ThreadLocalUtil.get();

        if (claims == null || claims.get("id") == null) {
            return Result.error("请先登录");
        }

        Long currentUserId = Long.valueOf(
                String.valueOf(claims.get("id"))
        );

        int affectedRows = conversationMapper.deleteByIdAndUser(
                conversationId,
                currentUserId
        );

        if (affectedRows != 1) {
            return Result.error("会话不存在或无权访问");
        }

        return Result.success(Map.of("deleted", true));
    }

    /**
     * 确认并执行当前登录用户自己的歌单创建任务。
     *
     * 请求不接收 userId，避免客户端伪造任务所有者。
     * 确认令牌用于验证用户确实确认了对应的待执行计划。
     */
    @PostMapping("/tasks/{taskId}/confirm")
    public Result<Map<String, Object>> confirmPlaylistTask(
            @PathVariable Long taskId,
            @RequestBody Map<String, Object> body
    ) {
        // 当前用户身份来自已经验证过的登录凭证。
        Map<String, Object> claims = ThreadLocalUtil.get();
        if (claims == null || claims.get("id") == null) {
            return Result.error("请先登录");
        }

        Long currentUserId = Long.valueOf(
                String.valueOf(claims.get("id"))
        );

        // 请求只携带一次性确认令牌，不允许客户端指定用户 ID 或歌曲 ID。
        Object tokenValue = body == null
                ? null
                : body.get("confirmationToken");
        String confirmationToken = tokenValue == null
                ? null
                : String.valueOf(tokenValue);

        try {
            AgentTaskPlan plan = taskPlanService.confirmPlaylistTask(
                    taskId,
                    currentUserId,
                    confirmationToken
            );

            // 只返回执行结果所需字段，不把确认令牌回传给前端。
            Map<String, Object> response = new HashMap<>();
            response.put("taskId", plan.getId());
            response.put("status", plan.getStatus());
            response.put("playlistId", plan.getResultPlaylistId());
            response.put("message", plan.getResultMessage());

            return Result.success(response);
        } catch (PlaylistExecutionClient.ConnectionUnavailableException exception) {
            return Result.success(Map.of(
                    "status", "failed",
                    "retryable", true,
                    "message", exception.getMessage()
            ));
        } catch (IllegalArgumentException | IllegalStateException exception) {
            // 服务层会给出任务不存在、已过期或执行失败等业务提示。
            return Result.error(exception.getMessage());
        }
    }

    @GetMapping("/tasks")
    public Result<List<Map<String, Object>>> listRecentTasks(
            @RequestParam(name = "status", required = false) String status
    ) {
        Map<String, Object> claims = ThreadLocalUtil.get();
        if (claims == null || claims.get("id") == null) {
            return Result.error("请先登录");
        }

        if (status != null && !List.of(
                "pending", "executing", "succeeded", "failed", "cancelled", "expired"
        ).contains(status)) {
            return Result.error("任务状态无效");
        }

        Long userId = Long.valueOf(String.valueOf(claims.get("id")));
        return Result.success(taskPlanService.listRecentTasks(userId, status));
    }
    @PostMapping("/tasks/{taskId}/retry")
    public Result<Map<String, Object>> retryPendingTask(@PathVariable Long taskId) {
        Map<String, Object> claims = ThreadLocalUtil.get();
        if (claims == null || claims.get("id") == null) {
            return Result.error("请先登录");
        }

        Long currentUserId = Long.valueOf(String.valueOf(claims.get("id")));
        try {
            AgentTaskPlanService.ReopenedTask task = taskPlanService.reopenFailedTask(taskId, currentUserId);
            return Result.success(Map.of(
                    "status", "pending",
                    "confirmationToken", task.confirmationToken(),
                    "confirmationRemainingMs", task.remainingMs()
            ));
        } catch (IllegalStateException exception) {
            return Result.error(exception.getMessage());
        }
    }
    @PostMapping("/tasks/{taskId}/cancel")
    public Result<Map<String, Object>> cancelPendingTask(@PathVariable Long taskId) {
        Map<String, Object> claims = ThreadLocalUtil.get();
        if (claims == null || claims.get("id") == null) {
            return Result.error("请先登录");
        }

        Long currentUserId = Long.valueOf(String.valueOf(claims.get("id")));
        try {
            taskPlanService.cancelPendingTask(taskId, currentUserId);
            Map<String, Object> data = Map.of("status", "cancelled", "message", "已取消任务");
            return Result.success(data);
        } catch (IllegalArgumentException | IllegalStateException exception) {
            return Result.error(exception.getMessage());
        }
    }
}
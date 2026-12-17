package com.ligg.controller.assistant;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ligg.mapper.assistant.MusicAssistantMessageMapper;
import com.ligg.pojo.assistant.MusicAssistantMessage;
import com.ligg.utils.ThreadLocalUtil;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import com.ligg.mapper.assistant.MusicAssistantConversationMapper;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
// 用于复制 Agent 的 done 事件对象，再添加数据库生成的消息 ID。
import com.fasterxml.jackson.databind.node.ObjectNode;
// 待确认歌单任务的数据对象和创建服务。
import com.ligg.pojo.assistant.AgentTaskPlan;
import com.ligg.service.assistant.AgentTaskPlanService;
import com.ligg.service.assistant.AssistantModelCatalogService;
import org.springframework.web.client.RestClientException;
/**
 * 音乐助手聊天转发接口。
 * 当前用户身份由登录拦截器验证，不接受请求中的 userId。
 */
@RestController
@RequestMapping("/assistant/conversations")
public class AssistantChatController {
    // 记录 Agent 转发异常的堆栈，便于定位底层故障；不记录密钥或聊天正文。
    private static final Logger logger =
            LoggerFactory.getLogger(AssistantChatController.class);
    // 8082 负责将聊天请求转发给 Python Agent。
    @Value("${music.assistant.agent-base-url:http://127.0.0.1:8082}")
    private String agentBaseUrl;
    // 只负责保存待确认计划，不在聊天请求中直接创建歌单。
    private final AgentTaskPlanService taskPlanService;
    private final AssistantModelCatalogService modelCatalog;
    // 只用于认证 8080 到 8082 的内部请求。
    @Value("${AGENT_CONTEXT_API_KEY:}")
    private String agentContextApiKey;
    private final HttpClient httpClient = HttpClient.newBuilder()
            .version(HttpClient.Version.HTTP_1_1)
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    private final MusicAssistantConversationMapper conversationMapper;
    private final MusicAssistantMessageMapper messageMapper;
    private final ObjectMapper objectMapper;

    public AssistantChatController(
            MusicAssistantConversationMapper conversationMapper,
            MusicAssistantMessageMapper messageMapper,
            ObjectMapper objectMapper,
            AgentTaskPlanService taskPlanService,
            AssistantModelCatalogService modelCatalog
    ) {
        this.conversationMapper = conversationMapper;
        this.messageMapper = messageMapper;
        this.objectMapper = objectMapper;
        this.taskPlanService = taskPlanService;
        this.modelCatalog = modelCatalog;
    }
    /**
     * 认证当前用户、保存用户消息，并转发 Agent 的流式回答。
     */
    @PostMapping(
            value = "/{conversationId}/chat/stream",
            produces = MediaType.TEXT_EVENT_STREAM_VALUE
    )
    public SseEmitter chatStream(
            @PathVariable Long conversationId,
            @RequestBody Map<String, Object> body
    ) {
        Map<String, Object> claims = ThreadLocalUtil.get();

        if (claims == null || claims.get("id") == null) {
            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED,
                    "请先登录"
            );
        }

        Long currentUserId = Long.valueOf(
                String.valueOf(claims.get("id"))
        );

        Object messageValue = body == null ? null : body.get("message");
        String message = messageValue == null
                ? ""
                : String.valueOf(messageValue).trim();

        if (message.isBlank() || message.length() > 2000) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "消息不能为空且不能超过 2000 个字符"
            );
        }
        String selectedModelId = conversationMapper.findSelectedModel(conversationId, currentUserId);
        if (selectedModelId == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "会话不存在或无权访问");
        }
        String modelId = selectedModelId;
        if (selectedModelId.isEmpty()) {
            try {
                modelId = modelCatalog.resolveDefaultModelId();
            } catch (RestClientException | IllegalArgumentException error) {
                throw new ResponseStatusException(
                        HttpStatus.SERVICE_UNAVAILABLE, "暂时无法读取系统默认模型", error
                );
            }
        }
        String requestedModelId = modelId;
        // 对话历史从数据库读取，并由 SQL 限定为当前用户拥有的会话。
        List<Map<String, Object>> storedMessages =
                messageMapper.findByConversationAndUser(
                        conversationId,
                        currentUserId
                );

        List<Map<String, String>> history = new ArrayList<>();
        int start = Math.max(0, storedMessages.size() - 6);
        String conversationSummary = buildConversationSummary(storedMessages, start);

        for (int i = start; i < storedMessages.size(); i++) {
            Map<String, Object> stored = storedMessages.get(i);
            history.add(Map.of(
                    "role", String.valueOf(stored.get("role")),
                    "content", limitHistoryText(String.valueOf(stored.get("content")), 4000),
                    "songRefs", stored.get("songRefs") instanceof String refs ? refs : "[]"
            ));
        }
        // 只保存一次当前用户消息，并校验会话归属。
        if (messageMapper.insertUserMessage(
                conversationId,
                currentUserId,
                message
        ) != 1) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "会话不存在或无权访问"
            );
        }

        // 每次用户发送消息后更新会话最近活动时间。
        conversationMapper.touchUpdatedAt(
                conversationId,
                currentUserId
        );

        // 空会话的第一条用户消息用作会话标题。
        if (storedMessages.isEmpty()) {
            conversationMapper.updateDefaultTitle(
                    conversationId,
                    currentUserId,
                    message
            );
        }

        ChatStreamEmitter emitter = new ChatStreamEmitter(currentUserId);

        // 在线程切换前已读取并保存身份，不依赖异步线程中的 ThreadLocal。
        CompletableFuture.runAsync(() ->
                forwardToAgent(
                        conversationId,
                        currentUserId,
                        message,
                        history,
                        conversationSummary,
                        requestedModelId,
                        emitter
                )
        );

        return emitter;
    }
    @Value("${music.assistant.preference-agent-base-url:http://127.0.0.1:8101}")
    private String cancellationAgentBaseUrl;

    @DeleteMapping("/chat/streams/{traceId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void stopChatStream(@PathVariable String traceId) {
        Map<String, Object> claims = ThreadLocalUtil.get();
        if (claims == null || claims.get("id") == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "请先登录");
        }

        Long userId = Long.valueOf(String.valueOf(claims.get("id")));
        if (!traceId.matches("[0-9a-f]{32}")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "追踪 ID 格式不正确");
        }

        requestAgentCancellation(userId, traceId);
    }

    private void requestAgentCancellation(Long userId, String traceId) {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(cancellationAgentBaseUrl.replaceAll("/+$", "")
                        + "/internal/chat/streams/" + traceId + "?user_id=" + userId))
                .timeout(Duration.ofSeconds(5))
                .header("X-Agent-Context-Key", agentContextApiKey)
                .DELETE()
                .build();

        try {
            int status = httpClient.send(
                    request, HttpResponse.BodyHandlers.discarding()
            ).statusCode();

            if (status == 404) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "流式请求已结束或不存在");
            }
            if (status != 204) {
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Agent 未接受停止请求");
            }
        } catch (IOException error) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "暂时无法连接 AI 助手", error);
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "停止请求被中断", error);
        }
    }
    private static String buildConversationSummary(
            List<Map<String, Object>> messages, int recentStart
    ) {
        StringBuilder summary = new StringBuilder();
        for (int i = recentStart - 1; i >= 0 && summary.length() < 2000; i--) {
            Map<String, Object> message = messages.get(i);
            String text = String.valueOf(message.get("content"))
                    .replaceAll("(?U)\\s+", " ")
                    .strip();
            if (text.isEmpty()) {
                continue;
            }

            String label = "user".equals(message.get("role")) ? "用户：" : "助手：";
            if (summary.length() > 0) {
                summary.insert(0, "；");
            }
            summary.insert(0, label + limitHistoryText(text, 180));
        }

        int start = Math.max(0, summary.length() - 2000);
        if (start > 0 && Character.isLowSurrogate(summary.charAt(start))) {
            start++;
        }
        return summary.substring(start);
    }

    private static String limitHistoryText(String text, int maxChars) {
        int count = Math.min(maxChars, text.codePointCount(0, text.length()));
        return text.substring(0, text.offsetByCodePoints(0, count));
    }

    /**
     * 调用 8082 并转发 Agent 的 SSE 事件。
     */
    private void forwardToAgent(
            Long conversationId,
            Long userId,
            String message,
            List<Map<String, String>> history,
            String conversationSummary,
            String selectedModelId,
            ChatStreamEmitter emitter
    ) {
        try {
            Map<String, Object> payload = new HashMap<>();
            payload.put("message", message);
            payload.put("history", history);
            payload.put("conversationSummary", conversationSummary);

// userId 来自 8080 已验证的登录凭证，不读取前端提交的 userId。
            payload.put("userId", userId);
            payload.put("modelId", selectedModelId);
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(
                            agentBaseUrl.replaceAll("/+$", "")
                                    + "/ai/chat/stream"
                    ))
                    .timeout(Duration.ofMinutes(6))
                    .header("Content-Type", "application/json; charset=UTF-8")
                    .header("Accept", MediaType.TEXT_EVENT_STREAM_VALUE)
                    .header("X-Agent-Context-Key", agentContextApiKey)
                    .POST(HttpRequest.BodyPublishers.ofString(
                            objectMapper.writeValueAsString(payload),
                            StandardCharsets.UTF_8
                    ))
                    .build();

            HttpResponse<InputStream> response = httpClient.send(
                    request,
                    HttpResponse.BodyHandlers.ofInputStream()
            );

            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw new IllegalStateException(
                        "AI 服务返回 HTTP " + response.statusCode()
                );
            }

            try (InputStream input = response.body()) {
                // 将本轮用户原话传入事件处理链，后续任务计划判断要依据用户请求。
                forwardEvents(input, conversationId, userId, message, emitter);
            }

            emitter.complete();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            sendError(emitter, "聊天请求被中断");
        } catch (Exception e) {
            // 前端只返回通用提示；详细原因留在 8080 后端控制台。
            logger.error(
                    "音乐助手请求转发失败，agentBaseUrl={}",
                    agentBaseUrl,
                    e
            );
            sendError(emitter, "暂时无法连接 AI 助手，请稍后重试");
        }
    }

    /**
     * 转发 SSE 事件，并在 done 事件到达时保存完整 AI 回复。
     */
    private void forwardEvents(
            InputStream input,
            Long conversationId,
            Long userId,
            String userMessage,
            ChatStreamEmitter emitter
    ) throws Exception {
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(input, StandardCharsets.UTF_8)
        )) {
            String eventName = "message";
            StringBuilder eventData = new StringBuilder();
            StringBuilder streamedAnswer = new StringBuilder();
            String line;

            while ((line = reader.readLine()) != null) {
                if (line.startsWith("event:")) {
                    eventName = line.substring(6).trim();
                } else if (line.startsWith("data:")) {
                    if (eventData.length() > 0) {
                        eventData.append('\n');
                    }
                    eventData.append(line.substring(5).trim());
                } else if (line.isEmpty() && eventData.length() > 0) {
                    JsonNode data = objectMapper.readTree(eventData.toString());

                    // 把用户原话一并传递，使 done 事件处理能够判断本轮请求的操作意图。
                    if (forwardEvent(
                            eventName,
                            data,
                            streamedAnswer,
                            conversationId,
                            userId,
                            userMessage,
                            emitter
                    )) {
                        return;
                    }

                    eventName = "message";
                    eventData.setLength(0);
                }
            }
        }
    }

    /**
     * 保存完成的 AI 回复后，再把结束事件发送给浏览器。
     */
    private boolean forwardEvent(
            String eventName,
            JsonNode data,
            StringBuilder streamedAnswer,
            Long conversationId,
            Long userId,
            String userMessage,
            ChatStreamEmitter emitter
    ) throws Exception {
        // 默认转发 Agent 原始事件数据。
// 保存助手回复后，done 事件会改为转发包含 messageId 的副本。
        JsonNode responseData = data;
        if ("delta".equals(eventName)) {
            streamedAnswer.append(data.path("content").asText());
        }
        if ("cancelled".equals(eventName)) {
            String partialAnswer = streamedAnswer.toString();
            String stoppedAnswer = partialAnswer.isBlank()
                    ? "（已停止生成，尚未生成回答）"
                    : partialAnswer + "\n\n（已停止生成）";

            MusicAssistantMessage assistantMessage = new MusicAssistantMessage();
            assistantMessage.setConversationId(conversationId);
            assistantMessage.setUserId(userId);
            assistantMessage.setRole("assistant");
            assistantMessage.setContent(stoppedAnswer);
            assistantMessage.setSongRefs("[]");

            if (messageMapper.insertAssistantMessage(assistantMessage) != 1
                    || assistantMessage.getId() == null) {
                throw new IllegalStateException("保存已停止的回复失败");
            }

            conversationMapper.touchUpdatedAt(conversationId, userId);
            ObjectNode cancelledData = objectMapper.createObjectNode();
            cancelledData.put("messageId", assistantMessage.getId());
            cancelledData.put("answer", stoppedAnswer);
            responseData = cancelledData;
        }
        if ("done".equals(eventName)) {
            String answer = data.path("answer").asText(
                    streamedAnswer.toString()
            );

            JsonNode songs = data.path("songs");
            // 只接受 Agent 返回的歌曲数组；缺少时用空数组保存。
            System.out.println(
                    "[MusicAssistant] agentBaseUrl=" + agentBaseUrl
                            + ", done.songs=" + songs
            );
            String songRefsJson = songs.isArray()
                    ? objectMapper.writeValueAsString(songs)
                    : "[]";

            // 使用消息实体保存回复，并让 MyBatis 回填生成的消息 ID，
            // 后续待确认任务可以用这个 ID 关联到本条助手回复。
            MusicAssistantMessage assistantMessage = new MusicAssistantMessage();
            assistantMessage.setConversationId(conversationId);
            assistantMessage.setUserId(userId);
            assistantMessage.setRole("assistant");
            assistantMessage.setContent(answer);
            assistantMessage.setSongRefs(songRefsJson);
            // 使用 Agent 在 done 事件中返回的值，和审计表中的记录关联。
            // 兼容未返回追踪 ID 的 Agent，缺失时保存为数据库 NULL。
            String traceId = data.path("traceId").asText(null);
            assistantMessage.setTraceId(
                    traceId == null || traceId.isBlank() ? null : traceId
            );
            if (messageMapper.insertAssistantMessage(assistantMessage) != 1
                    || assistantMessage.getId() == null) {
                throw new IllegalStateException("保存 AI 回复失败");
            }

            // done 事件应当是 JSON 对象，复制一份后再添加字段，
// 避免修改 Jackson 解析得到的原始事件节点。
            if (!data.isObject()) {
                throw new IllegalStateException("Agent 的 done 事件格式不正确");
            }

            // 把数据库生成的助手消息 ID 回传给前端，
            // 后续展示和关联待确认任务时可以使用这个 ID。
            ObjectNode doneData = ((ObjectNode) data).deepCopy();
            doneData.put("messageId", assistantMessage.getId());
            responseData = doneData;
            // 从 Agent 返回的歌曲引用中提取 ID，作为待确认计划的歌曲清单。
            List<Integer> audioIds = new ArrayList<>();
            if (songs.isArray()) {
                for (JsonNode song : songs) {
                    int audioId = song.path("audioId").asInt(0);
                    if (audioId > 0) {
                        audioIds.add(audioId);
                    }
                }
            }

// 只有用户明确要求创建歌单且 Agent 返回歌曲时，服务才会创建 pending 计划。
// 保存计划失败时保留正常聊天回答，并在后端日志记录错误。
            AgentTaskPlan taskPlan = null;
            try {
                taskPlan = taskPlanService.createPlaylistPlanIfRequested(
                        userId,
                        conversationId,
                        assistantMessage.getId(),
                        userMessage,
                        data.path("answer").asText(""),
                        audioIds

                );
            } catch (RuntimeException exception) {
                logger.warn(
                        "创建待确认歌单计划失败，conversationId={}, assistantMessageId={}",
                        conversationId,
                        assistantMessage.getId(),
                        exception
                );
            }

// 将计划信息放进 done 事件，普通聊天则明确返回 null。
            if (taskPlan == null) {
                doneData.putNull("taskPlan");
            } else {
                ObjectNode taskPlanData = objectMapper.createObjectNode();
                taskPlanData.put("id", taskPlan.getId());
                taskPlanData.put("actionType", taskPlan.getActionType());
                taskPlanData.put("title", taskPlan.getTitle());
                taskPlanData.put("playlistName", taskPlan.getPlaylistName());
                taskPlanData.put("status", taskPlan.getStatus());
                taskPlanData.put("confirmationToken", taskPlan.getConfirmationToken());
                taskPlanData.put("expiresAt", taskPlan.getExpiresAt().toString());
                taskPlanData.put("confirmationRemainingMs",
                        AgentTaskPlanService.remainingConfirmationMillis(taskPlan.getExpiresAt()));
                doneData.set("taskPlan", taskPlanData);
            }

            responseData = doneData;
            // AI 回复完成后再次更新最近活动时间。
            conversationMapper.touchUpdatedAt(
                    conversationId,
                    userId
            );
        }

        return emitter.forward(eventName, responseData);
    }

    private final class ChatStreamEmitter extends SseEmitter {
        private final Long userId;
        private final CompletableFuture<String> traceId = new CompletableFuture<>();
        private final AtomicBoolean disconnected = new AtomicBoolean();
        private volatile boolean terminal;

        private ChatStreamEmitter(Long userId) {
            super(360_000L);
            this.userId = userId;
            onTimeout(this::cancelOnDisconnect);
            onError(error -> cancelOnDisconnect());
            onCompletion(this::cancelOnDisconnect);
        }

        private void cancelOnDisconnect() {
            if (terminal || !disconnected.compareAndSet(false, true)) {
                return;
            }

            traceId.thenAcceptAsync(id -> {
                try {
                    requestAgentCancellation(userId, id);
                } catch (ResponseStatusException error) {
                    if (!HttpStatus.NOT_FOUND.equals(error.getStatusCode())) {
                        logger.warn("连接断开后停止生成失败，traceId={}", id, error);
                    }
                }
            });
        }

        private boolean forward(String eventName, JsonNode data) {
            if ("start".equals(eventName)) {
                String id = data.path("traceId").asText();
                if (id.matches("[0-9a-f]{32}")) {
                    traceId.complete(id);
                }
            }

            terminal = "done".equals(eventName)
                    || "error".equals(eventName)
                    || "cancelled".equals(eventName);
            if (!disconnected.get()) {
                try {
                    send(SseEmitter.event().name(eventName).data(data, MediaType.APPLICATION_JSON));
                } catch (IOException | IllegalStateException error) {
                    cancelOnDisconnect();
                }
            }
            return terminal;
        }
    }
    private void sendError(SseEmitter emitter, String message) {
        try {
            emitter.send(
                    SseEmitter.event()
                            .name("error")
                            .data(Map.of(
                                    "code", "ASSISTANT_CHAT_FAILED",
                                    "message", message
                            ))
            );
            emitter.complete();
        } catch (Exception ignored) {
            emitter.completeWithError(ignored);
        }
    }
}

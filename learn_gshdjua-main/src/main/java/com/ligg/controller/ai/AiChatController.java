package com.ligg.controller.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ligg.pojo.ai.AiChatRequest;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Map;

import java.util.concurrent.CompletableFuture;

/**
 * AI 聊天接口。
 *
 * 浏览器请求当前 Spring Boot 后端，
 * 当前后端再把请求转发给 Python Agent 服务，
 * 并将 Agent 返回的 SSE 流式事件转发给浏览器。
 */
@RestController
@RequestMapping("/ai/chat")
public class AiChatController {

    /**
     * Python Agent 服务地址，例如 http://127.0.0.1:8100。
     * 该配置来自 application.yml 中的 ai.agent.base-url。
     */
    @Value("${ai.agent.base-url}")
    private String agentBaseUrl;

    @Value("${AGENT_CONTEXT_API_KEY:}")
    private String agentContextApiKey;

    /**
     * Spring 注入的 JSON 工具：
     * 用于生成发给 Agent 的 JSON 请求，以及解析 Agent 返回的 JSON 事件。
     */
    private final ObjectMapper objectMapper;

    /**
     * Java HTTP 客户端，用于调用 Python Agent 服务。
     * connectTimeout 限制建立连接的等待时间。
     */
    private final HttpClient httpClient = HttpClient.newBuilder()
            // 明确使用 HTTP/1.1，确保 JSON 请求体能正确发送给本地 Agent。
            .version(HttpClient.Version.HTTP_1_1)
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    /**
     * 构造方法注入 ObjectMapper。
     */
    public AiChatController(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    /**
     * 接收前端聊天请求，并以 SSE 流的形式返回回答。
     *
     * 请求地址：POST /ai/chat/stream
     * 请求示例：{"message":"请推荐一首适合学习时听的歌曲"}
     */
    @PostMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter chatStream(
            @Valid @RequestBody AiChatRequest payload,
            @RequestHeader(value = "X-Agent-Context-Key", required = false)
            String suppliedKey
    ) {
        if (agentContextApiKey.isBlank()
                || suppliedKey == null
                || !MessageDigest.isEqual(
                agentContextApiKey.getBytes(StandardCharsets.UTF_8),
                suppliedKey.getBytes(StandardCharsets.UTF_8)
        )) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "内部 Agent 请求认证失败"
            );
        }

        if (payload.getUserId() == null || payload.getUserId() <= 0) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "缺少有效的后端用户身份"
            );
        }
        // SSE 连接最长保持 6 分钟，避免模型生成期间连接过早关闭。
        SseEmitter emitter = new SseEmitter(360_000L);

        // Agent 请求可能需要较长时间，放到异步线程中处理，
        // 避免当前 HTTP 请求线程一直阻塞。
        CompletableFuture.runAsync(() -> forwardToAgent(payload, emitter));

        return emitter;
    }

    /**
     * 将请求发送给 Agent，并把 Agent 的 SSE 响应转发给浏览器。
     */
    private void forwardToAgent(AiChatRequest payload, SseEmitter emitter) {
        // 为本次调用生成唯一编号，供 Agent 记录请求和追踪调用。
        try {
            // 新 Agent 的 ChatRequest 只需要 message 字段。
            Map<String, Object> agentPayload = buildAgentPayload(payload);

            // 调用新 Agent 的 SSE 路径，而不是参考项目原来的 /v1/chat/stream。
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(
                            agentBaseUrl.replaceAll("/+$", "") + "/chat/stream"
                    ))
                    .timeout(Duration.ofMinutes(6))
                    .header("Content-Type", "application/json; charset=UTF-8")
                    .header("Accept", MediaType.TEXT_EVENT_STREAM_VALUE)
                    .header("Cache-Control", "no-cache")
                    .header("X-Agent-Context-Key", agentContextApiKey)
                    .POST(HttpRequest.BodyPublishers.ofString(
                            objectMapper.writeValueAsString(agentPayload),
                            StandardCharsets.UTF_8
                    ))
                    .build();

            // 使用 InputStream 接收响应，避免等整个回答生成完才返回。
            HttpResponse<InputStream> response = httpClient.send(
                    request,
                    HttpResponse.BodyHandlers.ofInputStream()
            );

            // Agent 返回非 2xx 状态码时，将错误作为 SSE error 事件传给前端。
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                String responseBody;

                try (InputStream body = response.body()) {
                    responseBody = new String(
                            body.readAllBytes(),
                            StandardCharsets.UTF_8
                    );
                }

                sendEvent(emitter, "error", Map.of(
                        "code", "AGENT_HTTP_" + response.statusCode(),
                        "message", responseBody.isBlank()
                                ? "Agent 服务请求失败"
                                : responseBody
                ));

                emitter.complete();
                return;
            }

            // 逐行读取 Agent 的 SSE 响应，并转发事件。
            try (InputStream body = response.body()) {
                forwardSseEvents(body, emitter);
            }

            // Agent 的 SSE 流处理完成，关闭浏览器连接。
            emitter.complete();

        } catch (InterruptedException e) {
            // 如果线程被中断，恢复中断标记并通知前端。
            Thread.currentThread().interrupt();
            completeWithError(emitter, "CHAT_INTERRUPTED", "聊天请求被中断");

        } catch (Exception e) {
            // 对前端返回通用错误，避免把内部异常细节暴露出去。
            completeWithError(
                    emitter,
                    "AGENT_UNAVAILABLE",
                    "暂时无法连接 AI 助手，请稍后重试"
            );
        }
    }

    /**
     * 将前端请求转换成 Agent 服务要求的 JSON 结构。
     */
    /**
     * 将前端请求转换为新 Agent 的 ChatRequest 格式。
     */
    private Map<String, Object> buildAgentPayload(AiChatRequest payload) {
        // 新 Agent 的请求模型只接收 message 字段。
        // 将当前问题和历史消息一起转发给 Python Agent。
        return Map.of(
                "message",
                payload.getMessage().trim(),
                "history",
                payload.getHistory() == null ? java.util.List.of() : payload.getHistory(),
                // 该 ID 已由 8080 认证，并由本接口的内部密钥校验保护。
                "user_id",
                payload.getUserId(),
                "model_id", payload.getModelId() == null ? "" : payload.getModelId(),
                "conversation_summary",
                payload.getConversationSummary() == null ? "" : payload.getConversationSummary()
        );
    }

    /**
     * 读取 Agent 返回的 SSE 数据。
     *
     * Agent 事件包括 start、delta、done 和 error。
     * delta 代表一段新生成的回答文字。
     */
    private void forwardSseEvents(
            InputStream inputStream,
            SseEmitter emitter
    ) throws Exception {
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(inputStream, StandardCharsets.UTF_8)
        )) {
            String eventName = "message";
            StringBuilder eventData = new StringBuilder();
            String line;

            while ((line = reader.readLine()) != null) {
                // SSE 用空行表示一条事件结束。
                if (line.isEmpty()) {
                    if (eventData.length() > 0) {
                        // Agent 的 data 内容是 JSON，解析后再交给 Spring 编码。
                        JsonNode data = objectMapper.readTree(eventData.toString());
                        sendEvent(emitter, eventName, data);

                        // done 和 error 都代表本次回答已经结束。
                        if ("done".equals(eventName) || "error".equals(eventName)) {
                            return;
                        }
                    }

                    // 准备读取下一条 SSE 事件。
                    eventName = "message";
                    eventData.setLength(0);
                    continue;
                }

                // 读取 SSE 事件名称，例如 event: delta。
                if (line.startsWith("event:")) {
                    eventName = line.substring(6).trim();

                    // 读取 SSE 数据；标准 SSE 允许一条事件有多行 data。
                } else if (line.startsWith("data:")) {
                    if (eventData.length() > 0) {
                        eventData.append('\n');
                    }
                    eventData.append(line.substring(5).trim());
                }
            }

            // 处理流结束前尚未由空行结束的最后一条事件。
            if (eventData.length() > 0) {
                JsonNode data = objectMapper.readTree(eventData.toString());
                sendEvent(emitter, eventName, data);
            }
        }
    }

    /**
     * 向浏览器发送一条 SSE 事件。
     */
    private void sendEvent(
            SseEmitter emitter,
            String eventName,
            Object data
    ) throws Exception {
        emitter.send(
                SseEmitter.event()
                        .name(eventName)
                        .data(data, MediaType.APPLICATION_JSON)
        );
    }

    /**
     * 发送错误事件并结束连接。
     */
    private void completeWithError(
            SseEmitter emitter,
            String code,
            String message
    ) {
        try {
            sendEvent(emitter, "error", Map.of(
                    "code", code,
                    "message", message
            ));
            emitter.complete();
        } catch (Exception ignored) {
            // 浏览器连接已经关闭时，发送错误事件可能失败；
            // 此时直接以异常结束 SSE 连接。
            emitter.completeWithError(ignored);
        }
    }
}

package com.ligg.controller.assistant;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ligg.mapper.assistant.MusicAssistantMessageMapper;
import com.ligg.pojo.Result;
import com.ligg.utils.ThreadLocalUtil;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;

@RestController
@RequestMapping("/assistant/messages")
public class AssistantMessageAuditController {

    // 和偏好管理接口一样，直接调用 Python Agent 的内部接口。
    @Value("${music.assistant.preference-agent-base-url:http://127.0.0.1:8101}")
    private String agentBaseUrl;

    @Value("${AGENT_CONTEXT_API_KEY:}")
    private String agentContextApiKey;

    private final MusicAssistantMessageMapper messageMapper;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient = HttpClient.newBuilder()
            .version(HttpClient.Version.HTTP_1_1)
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    public AssistantMessageAuditController(
            MusicAssistantMessageMapper messageMapper,
            ObjectMapper objectMapper
    ) {
        this.messageMapper = messageMapper;
        this.objectMapper = objectMapper;
    }

    @GetMapping("/{messageId}/audit")
    public Result<JsonNode> getAudit(@PathVariable("messageId") Long messageId) {
        // 只使用登录拦截器验证过的用户身份。
        Map<String, Object> claims = ThreadLocalUtil.get();
        if (claims == null || claims.get("id") == null) {
            return Result.error("请先登录");
        }
        Long userId = Long.valueOf(String.valueOf(claims.get("id")));

        // 从属于本人的助手消息取追踪 ID。Agent 当前生成 32 位小写十六进制 ID。
        String traceId = messageMapper.findAssistantTraceIdByUser(messageId, userId);
        return readAudit(traceId);
    }

    @PutMapping("/{messageId}/feedback")
    public Result<Map<String, Object>> saveFeedback(
            @PathVariable("messageId") Long messageId,
            @RequestBody FeedbackRequest request
    ) {
        // 用户身份来自登录拦截器。
        Map<String, Object> claims = ThreadLocalUtil.get();
        if (claims == null || claims.get("id") == null) {
            return Result.error("请先登录");
        }
        Long userId = Long.valueOf(String.valueOf(claims.get("id")));

        String rating = request.rating();
        if (!"helpful".equals(rating) && !"not_helpful".equals(rating)) {
            return Result.error("请选择有帮助或没帮助");
        }
        // 旧版页面只传 rating，仍然可以保存评价。
        String reason = null;
        String detail = null;

        if ("not_helpful".equals(rating) && request.reason() != null
                && !request.reason().isBlank()) {
            reason = request.reason().strip();
            switch (reason) {
                case "inaccurate", "misunderstood", "bad_recommendation", "too_long" -> {
                    // 预设原因只保存编码。
                }
                case "other" -> {
                    detail = request.detail() == null ? "" : request.detail().strip();
                    if (detail.isEmpty()) {
                        return Result.error("选择其他原因后，请填写具体问题");
                    }
                    if (detail.length() > 300) {
                        return Result.error("反馈说明最多 300 个字符");
                    }
                }
                default -> {
                    return Result.error("不支持的反馈原因");
                }
            }
        }
        // 先查本人消息的追踪 ID，再读取生成这条回复时的审计。
        String traceId = messageMapper.findAssistantTraceIdByUser(messageId, userId);
        Result<JsonNode> audit = readAudit(traceId);
        if (audit.getData() == null) {
            return Result.error(audit.getMessage());
        }

        // 发布或回滚后，历史回复的评价仍归到它当时使用的版本。
        String promptVersion = audit.getData().path("promptVersion").asText("");
        if (!promptVersion.matches("music_answer:v[1-9][0-9]*")) {
            return Result.error("这条回复没有可关联的提示词版本");
        }

        int changed = messageMapper.saveAnswerFeedback(
                messageId, userId, traceId, promptVersion, rating, reason, detail
        );

        // 重复提交相同评价时，MySQL 可能返回 0。消息仍属于本人时视为成功。
        if (changed == 0
                && !traceId.equals(messageMapper.findAssistantTraceIdByUser(messageId, userId))) {
            return Result.error("回复已变更，请刷新后再评价");
        }

        return Result.success(Map.of(
                "messageId", messageId,
                "promptVersion", promptVersion,
                "rating", rating
        ));
    }
    @DeleteMapping("/{messageId}/feedback")
    public Result<Void> deleteFeedback(@PathVariable("messageId") Long messageId) {
        Map<String, Object> claims = ThreadLocalUtil.get();
        if (claims == null || claims.get("id") == null) {
            return Result.error("请先登录");
        }
        Long userId = Long.valueOf(String.valueOf(claims.get("id")));

        // 先确认回复属于本人，删除语句也会再次校验归属。
        if (messageMapper.findAssistantTraceIdByUser(messageId, userId) == null) {
            return Result.error("没有可撤回评价的回复");
        }

        messageMapper.deleteAnswerFeedback(messageId, userId);
        return Result.success();
    }
    public record FeedbackRequest(String rating, String reason, String detail) {}

    private Result<JsonNode> readAudit(String traceId) {
        if (traceId == null || !traceId.matches("[0-9a-f]{32}")) {
            return Result.error("没有可查询的审计记录");
        }
        if (agentContextApiKey == null || agentContextApiKey.isBlank()) {
            return Result.error("审计服务暂不可用");
        }

        try {
            String url = agentBaseUrl.replaceAll("/+$", "")
                    + "/internal/audit/executions/" + traceId;
            HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofSeconds(8))
                    .header("Accept", "application/json")
                    .header("X-Agent-Context-Key", agentContextApiKey)
                    .GET()
                    .build();
            HttpResponse<String> response = httpClient.send(
                    request, HttpResponse.BodyHandlers.ofString()
            );

            if (response.statusCode() == 404) {
                return Result.error("没有可查询的审计记录");
            }
            if (response.statusCode() != 200) {
                return Result.error("审计服务暂不可用");
            }

            JsonNode record = objectMapper.readTree(response.body());
            if (record == null || !traceId.equals(record.path("traceId").asText())) {
                return Result.error("审计服务返回的数据无效");
            }
            return Result.success(record);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            return Result.error("审计查询已中断");
        } catch (IOException | IllegalArgumentException exception) {
            return Result.error("审计服务暂不可用");
        }
    }
}
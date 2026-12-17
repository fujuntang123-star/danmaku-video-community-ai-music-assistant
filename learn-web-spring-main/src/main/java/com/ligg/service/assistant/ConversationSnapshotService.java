package com.ligg.service.assistant;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ligg.mapper.assistant.ConversationSnapshotMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;
import java.util.List;
import java.net.URI;
import java.time.Duration;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
@Service
public class ConversationSnapshotService {

    private final ConversationSnapshotMapper mapper;
    private final ObjectMapper objectMapper;
    private final RestTemplate replayClient;

    @Value("${music.assistant.preference-agent-base-url:http://127.0.0.1:8101}")
    private String agentBaseUrl;

    @Value("${AGENT_CONTEXT_API_KEY:}")
    private String agentContextApiKey;
    public ConversationSnapshotService(
            ConversationSnapshotMapper mapper,
            ObjectMapper objectMapper,
            RestTemplateBuilder builder
    ) {
        this.mapper = mapper;
        this.objectMapper = objectMapper;
        this.replayClient = builder
                .setConnectTimeout(Duration.ofSeconds(3))
                .setReadTimeout(Duration.ofSeconds(65))
                .build();
    }

    public Map<String, Object> list() {
        return Map.of(
                "conversations", mapper.listConversations(),
                "snapshots", mapper.listSnapshots()
        );
    }

    @Transactional
    public Long create(long conversationId) {
        var source = mapper.findSource(conversationId);
        if (source == null) {
            return null;
        }

        var messages = mapper.findSourceMessages(conversationId);
        if (messages.isEmpty()) {
            throw new IllegalArgumentException("空会话无法创建快照");
        }

        String snapshotJson;
        try {
            var snapshotMessages = new ArrayList<Map<String, Object>>(messages.size());
            for (var message : messages) {
                var snapshotMessage = new HashMap<>(message);
                // MySQL 的 JSON 字段在 Map 中可能是字符串，导出时保留数组结构。
                if (message.get("songRefs") instanceof String songRefs) {
                    snapshotMessage.put("songRefs", objectMapper.readTree(songRefs));
                }
                snapshotMessages.add(snapshotMessage);
            }

            snapshotJson = objectMapper.writeValueAsString(Map.of(
                    "format", "musichub.conversation-snapshot.v1",
                    "conversationId", conversationId,
                    "title", source.get("title"),
                    "messages", snapshotMessages
            ));
        } catch (JsonProcessingException error) {
            throw new IllegalStateException("无法生成会话快照", error);
        }

        var row = new HashMap<String, Object>();
        row.put("conversationId", conversationId);
        row.put("userId", source.get("userId"));
        row.put("title", source.get("title"));
        row.put("messageCount", messages.size());
        row.put("snapshotJson", snapshotJson);
        row.put("checksum", checksum(snapshotJson));

        if (mapper.insertSnapshot(row) != 1 || !(row.get("id") instanceof Number id)) {
            throw new IllegalStateException("保存会话快照失败");
        }
        return id.longValue();
    }

    public String readSnapshotJson(long snapshotId) {
        var row = mapper.findSnapshotPayload(snapshotId);
        return row == null ? null : verifiedSnapshotJson(row);
    }

    private String verifiedSnapshotJson(Map<String, Object> row) {
        String snapshotJson = (String) row.get("snapshotJson");
        if (!checksum(snapshotJson).equals(row.get("checksum"))) {
            throw new IllegalStateException("会话快照完整性校验失败");
        }
        return snapshotJson;
    }
    public List<Map<String, Object>> listReplayRuns(long snapshotId) {
        return mapper.listReplayRuns(snapshotId);
    }
    public Map<String, Object> replay(long snapshotId, Integer promptVersion) {
        return replay(snapshotId, promptVersion, "", "auto");
    }

    private Map<String, Object> replay(long snapshotId, Integer promptVersion,
                                       String modelId, String strategy) {
        var row = mapper.findSnapshotPayload(snapshotId);
        if (row == null) {
            return null;
        }

        JsonNode messages;
        try {
            messages = objectMapper.readTree(verifiedSnapshotJson(row)).path("messages");
        } catch (JsonProcessingException error) {
            throw new IllegalStateException("快照消息读取失败", error);
        }

        int questionIndex = messages.size() - 1;
        while (questionIndex >= 0 && !"user".equals(messages.get(questionIndex).path("role").asText())) {
            questionIndex--;
        }
        if (questionIndex < 0 || questionIndex + 1 >= messages.size()
                || !"assistant".equals(messages.get(questionIndex + 1).path("role").asText())) {
            throw new IllegalArgumentException("快照的最后一条提问缺少助手回答");
        }

        String question = messages.get(questionIndex).path("content").asText("").strip();
        String originalAnswer = messages.get(questionIndex + 1).path("content").asText("");
        if (question.isBlank() || question.codePointCount(0, question.length()) > 2000
                || originalAnswer.isBlank()) {
            throw new IllegalArgumentException("最后一轮问答为空或提问超过 2000 个字符");
        }

        var history = new ArrayList<Map<String, String>>();
        for (int i = Math.max(0, questionIndex - 20); i < questionIndex; i++) {
            JsonNode item = messages.get(i);
            String role = item.path("role").asText();
            String content = item.path("content").asText("");
            if (("user".equals(role) || "assistant".equals(role)) && !content.isBlank()) {
                int length = Math.min(4000, content.codePointCount(0, content.length()));
                history.add(Map.of(
                        "role", role,
                        "content", content.substring(0, content.offsetByCodePoints(0, length))
                ));
            }
        }

        if (agentContextApiKey.isBlank()) {
            throw new IllegalStateException("Agent 内部密钥未配置");
        }

        var body = new HashMap<String, Object>();
        body.put("message", question);
        body.put("history", history);
        body.put("user_id", row.get("sourceUserId"));
        body.put("model_id", modelId);
        body.put("strategy", strategy);
        if (promptVersion != null) {
            body.put("prompt_version", promptVersion);
        }
        var headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("X-Agent-Context-Key", agentContextApiKey);

        JsonNode result;
        try {
            URI url = URI.create(agentBaseUrl.replaceAll("/+$", "") + "/internal/chat/replay");
            result = replayClient.postForObject(url, new HttpEntity<>(body, headers), JsonNode.class);
        } catch (RestClientException error) {
            throw new IllegalStateException("Agent 重放请求失败", error);
        }

        if (result == null || result.path("traceId").asText("").isBlank()
                || result.path("answer").asText("").isBlank()) {
            throw new IllegalStateException("Agent 未返回有效的重放结果");
        }
        String usedPromptVersion = result.path("promptVersion").asText(null);
        int saved = mapper.insertReplayRun(
                snapshotId,
                result.path("traceId").asText(),
                usedPromptVersion,
                result.path("answer").asText()
        );
        if (saved != 1) {
            throw new IllegalStateException("保存重放结果失败");
        }
        return Map.of("question", question, "originalAnswer", originalAnswer, "replay", result);
    }
    private static final Logger LOGGER = LoggerFactory.getLogger(ConversationSnapshotService.class);

    public record ExperimentRequest(String name, List<String> modelIds,
                                    List<Integer> promptVersions, List<String> strategies) {}

    @PostConstruct
    void markInterruptedExperiments() {
        mapper.interruptUnfinishedExperiments();
    }

    public long createExperiment(long snapshotId, ExperimentRequest request) {
        if (readSnapshotJson(snapshotId) == null) {
            throw new IllegalArgumentException("快照不存在");
        }
        List<String> models = distinct(request.modelIds());
        List<Integer> prompts = distinct(request.promptVersions());
        List<String> strategies = distinct(request.strategies());
        if (models.stream().anyMatch(id -> id.isBlank() || id.length() > 191)
                || prompts.stream().anyMatch(version -> version < 1)
                || strategies.stream().anyMatch(value -> !List.of("auto", "direct", "react").contains(value))) {
            throw new IllegalArgumentException("模型、Prompt 或策略的参数无效");
        }
        long total = (long) models.size() * prompts.size() * strategies.size();
        if (total < 2 || total > 12) {
            throw new IllegalArgumentException("请选择 2～12 个重放组合");
        }
        String name = request.name() == null ? "" : request.name().strip();
        if (name.length() > 100) {
            throw new IllegalArgumentException("实验名称不能超过 100 个字符");
        }

        Map<String, Object> row = new HashMap<>();
        row.put("snapshotId", snapshotId);
        row.put("name", name.isEmpty() ? "快照 #" + snapshotId + " 多版本对比" : name);
        row.put("totalRuns", total);
        if (mapper.insertExperiment(row) != 1 || !(row.get("id") instanceof Number id)) {
            throw new IllegalStateException("保存重放实验失败");
        }
        long experimentId = id.longValue();
        CompletableFuture.runAsync(() -> runExperiment(experimentId, snapshotId, models, prompts, strategies));
        return experimentId;
    }

    private static <T> List<T> distinct(List<T> values) {
        if (values == null || values.isEmpty() || values.size() > 12
                || values.stream().anyMatch(Objects::isNull)) {
            throw new IllegalArgumentException("请选择有效的模型、Prompt 和策略");
        }
        return values.stream().distinct().toList();
    }

    private void runExperiment(long id, long snapshotId, List<String> models,
                               List<Integer> prompts, List<String> strategies) {
        var runs = objectMapper.createArrayNode();
        int total = models.size() * prompts.size() * strategies.size();
        int failed = 0;
        try {
            for (String model : models) {
                for (Integer prompt : prompts) {
                    for (String strategy : strategies) {
                        var run = runs.addObject();
                        run.put("requestedModelId", model);
                        run.put("requestedPromptVersion", prompt);
                        run.put("requestedStrategy", strategy);
                        long started = System.nanoTime();
                        try {
                            var result = replay(snapshotId, prompt, model, strategy);
                            if (result == null) {
                                throw new IllegalStateException("快照不存在");
                            }
                            run.set("result", objectMapper.valueToTree(result));
                            run.put("status", "success");
                        } catch (IllegalArgumentException | IllegalStateException error) {
                            failed++;
                            run.put("status", "error");
                            run.put("error", error.getMessage());
                        }
                        run.put("latencyMs", (System.nanoTime() - started) / 1_000_000);
                        String status = runs.size() < total ? "running"
                                : failed == 0 ? "completed" : failed == total ? "failed" : "partial";
                        mapper.updateExperiment(id, status, runs.size(), runs.toString());
                    }
                }
            }
        } catch (RuntimeException error) {
            LOGGER.error("重放实验执行失败，id={}", id, error);
            mapper.updateExperiment(id, "interrupted", runs.size(), runs.toString());
        }
    }

    public List<Map<String, Object>> listExperiments(long snapshotId) {
        return mapper.listExperiments(snapshotId);
    }

    public Map<String, Object> readExperiment(long snapshotId, long id) {
        var row = mapper.findExperiment(snapshotId, id);
        if (row == null) {
            return null;
        }
        var experiment = new HashMap<>(row);
        try {
            experiment.put("runs", objectMapper.readTree((String) experiment.remove("runsJson")));
        } catch (JsonProcessingException error) {
            throw new IllegalStateException("读取实验记录失败", error);
        }
        return experiment;
    }

    private static String checksum(String value) {
        try {
            byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException error) {
            throw new IllegalStateException("无法计算会话快照校验值", error);
        }
    }
}
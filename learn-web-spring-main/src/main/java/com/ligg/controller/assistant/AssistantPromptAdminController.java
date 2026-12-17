package com.ligg.controller.assistant;

import com.fasterxml.jackson.databind.JsonNode;
import com.ligg.mapper.user.UserMapper;
import com.ligg.pojo.Result;
import com.ligg.pojo.user.User;
import com.ligg.utils.ThreadLocalUtil;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.LinkedHashMap;
import com.ligg.mapper.assistant.MusicAssistantMessageMapper;
import java.util.function.Supplier;
import com.ligg.service.assistant.ConversationSnapshotService;
import java.util.List;
import com.ligg.service.assistant.AssistantModelCatalogService;


@RestController
@RequestMapping("/assistant/admin")
public class AssistantPromptAdminController {
    private final AssistantModelCatalogService modelCatalog;
    private final UserMapper userMapper;
    private final RestTemplate restTemplate;
    private final MusicAssistantMessageMapper messageMapper;
    private final ConversationSnapshotService snapshotService;
    @Value("${music.assistant.agent-base-url:http://127.0.0.1:8082}")
    private String agentBaseUrl;

    @Value("${PROMPT_ADMIN_API_KEY:}")
    private String apiKey;
    // 检索报告保存在 Python Agent 一侧，复用现有的 8101 地址配置。
    @Value("${music.assistant.preference-agent-base-url:http://127.0.0.1:8101}")
    private String reportsAgentBaseUrl;

    @Value("${AGENT_CONTEXT_API_KEY:}")
    private String agentContextApiKey;
    public AssistantPromptAdminController(
            UserMapper userMapper,
            MusicAssistantMessageMapper messageMapper,
            ConversationSnapshotService snapshotService,
            RestTemplateBuilder builder,
            AssistantModelCatalogService modelCatalog
    ) {
        this.modelCatalog = modelCatalog;
        this.userMapper = userMapper;
        this.messageMapper = messageMapper;
        this.snapshotService = snapshotService;
        this.restTemplate = builder
                .setConnectTimeout(Duration.ofSeconds(3))
                .setReadTimeout(Duration.ofSeconds(10))
                .build();
    }

    @GetMapping("/conversation-snapshots")
    public ResponseEntity<Result<Map<String, Object>>> listConversationSnapshots() {
        return withAdmin(() -> ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(Result.success(snapshotService.list())));
    }

    @PostMapping("/conversation-snapshots")
    public ResponseEntity<Result<Long>> createConversationSnapshot(
            @RequestBody SnapshotRequest request
    ) {
        return withAdmin(() -> {
            Long conversationId = request.conversationId();
            if (conversationId == null || conversationId <= 0) {
                return ResponseEntity.badRequest()
                        .body(Result.error("请选择有效的会话"));
            }

            try {
                Long snapshotId = snapshotService.create(conversationId);
                if (snapshotId == null) {
                    return ResponseEntity.status(HttpStatus.NOT_FOUND)
                            .body(Result.error("会话不存在"));
                }
                return ResponseEntity.status(HttpStatus.CREATED)
                        .body(Result.success(snapshotId));
            } catch (IllegalArgumentException error) {
                return ResponseEntity.badRequest()
                        .body(Result.error(error.getMessage()));
            }
        });
    }

    @GetMapping("/conversation-snapshots/{snapshotId}/export")
    public ResponseEntity<Result<String>> exportConversationSnapshot(
            @PathVariable("snapshotId") long snapshotId
    ) {
        return withAdmin(() -> {
            String snapshotJson = snapshotService.readSnapshotJson(snapshotId);
            if (snapshotJson == null) {
                return ResponseEntity.status(HttpStatus.NOT_FOUND)
                        .body(Result.error("快照不存在"));
            }
            return ResponseEntity.ok()
                    .cacheControl(CacheControl.noStore())
                    .body(Result.success(snapshotJson));
        });
    }

    @PostMapping("/conversation-snapshots/{snapshotId}/replay")
    public ResponseEntity<Result<Map<String, Object>>> replayConversationSnapshot(
            @PathVariable("snapshotId") long snapshotId,
            @RequestParam(name = "promptVersion", required = false) Integer promptVersion
    ) {
        return withAdmin(() -> {
            if (promptVersion != null && promptVersion < 1) {
                return ResponseEntity.badRequest().body(Result.error("提示词版本必须大于等于 1"));
            }
            try {
                var comparison = snapshotService.replay(snapshotId, promptVersion);
                if (comparison == null) {
                    return ResponseEntity.status(HttpStatus.NOT_FOUND)
                            .body(Result.error("快照不存在"));
                }
                return ResponseEntity.ok()
                        .cacheControl(CacheControl.noStore())
                        .body(Result.success(comparison));
            } catch (IllegalArgumentException error) {
                return ResponseEntity.badRequest().body(Result.error(error.getMessage()));
            } catch (IllegalStateException error) {
                return ResponseEntity.internalServerError().body(Result.error(error.getMessage()));
            }
        });
    }
    @GetMapping("/conversation-snapshots/{snapshotId}/replays")
    public ResponseEntity<Result<List<Map<String, Object>>>> listSnapshotReplays(
            @PathVariable("snapshotId") long snapshotId
    ) {
        return withAdmin(() -> ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(Result.success(snapshotService.listReplayRuns(snapshotId))));
    }
    @PostMapping("/conversation-snapshots/{snapshotId}/experiments")
    public ResponseEntity<Result<Long>> createReplayExperiment(
            @PathVariable("snapshotId") long snapshotId,
            @RequestBody ConversationSnapshotService.ExperimentRequest request
    ) {
        return withAdmin(() -> {
            try {
                return ResponseEntity.accepted()
                        .body(Result.success(snapshotService.createExperiment(snapshotId, request)));
            } catch (IllegalArgumentException error) {
                return ResponseEntity.badRequest().body(Result.error(error.getMessage()));
            } catch (IllegalStateException error) {
                return ResponseEntity.internalServerError().body(Result.error(error.getMessage()));
            }
        });
    }

    @GetMapping("/conversation-snapshots/{snapshotId}/experiments")
    public ResponseEntity<Result<List<Map<String, Object>>>> listReplayExperiments(
            @PathVariable("snapshotId") long snapshotId
    ) {
        return withAdmin(() -> ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(Result.success(snapshotService.listExperiments(snapshotId))));
    }

    @GetMapping("/conversation-snapshots/{snapshotId}/experiments/{id}")
    public ResponseEntity<Result<Map<String, Object>>> readReplayExperiment(
            @PathVariable("snapshotId") long snapshotId, @PathVariable("id") long id
    ) {
        return withAdmin(() -> {
            var result = snapshotService.readExperiment(snapshotId, id);
            if (result == null) {
                return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Result.error("重放实验不存在"));
            }
            return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(Result.success(result));
        });
    }

    public record SnapshotRequest(Long conversationId) {}

    @GetMapping("/models")
    public ResponseEntity<Result<List<AssistantModelCatalogService.ModelOption>>> listModelSettings() {
        return withAdmin(() -> {
            try {
                return ResponseEntity.ok()
                        .cacheControl(CacheControl.noStore())
                        .body(Result.success(modelCatalog.list(true)));
            } catch (RestClientException | IllegalArgumentException error) {
                return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                        .body(Result.error("暂时无法读取模型目录"));
            }
        });
    }
    @PutMapping("/models/default")
    public ResponseEntity<Result<Map<String, String>>> updateDefaultModel(@RequestBody JsonNode request) {
        return withAdmin(() -> {
            JsonNode value = request.path("modelId");
            if (!value.isTextual() || value.asText().length() > 191) {
                return ResponseEntity.badRequest().body(Result.error("模型选项无效"));
            }

            String modelId = value.asText();
            try {
                if (!modelCatalog.saveDefaultModel(modelId)) {
                    return ResponseEntity.badRequest().body(Result.error("当前模型不在 Agent 配置中"));
                }
                return ResponseEntity.ok(Result.success(Map.of("modelId", modelId)));
            } catch (RestClientException | IllegalArgumentException error) {
                return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                        .body(Result.error("暂时无法读取 Agent 模型配置"));
            }
        });
    }
    @PutMapping("/models/settings")
    public ResponseEntity<Result<Void>> saveModelSettings(@RequestBody JsonNode request) {
        return withAdmin(() -> {
            JsonNode id = request.path("modelId");
            JsonNode name = request.path("displayName");
            JsonNode selectable = request.path("userSelectable");
            String displayName = name.asText().strip();

            if (!id.isTextual() || id.asText().isBlank() || id.asText().length() > 191
                    || !name.isTextual() || displayName.isEmpty() || displayName.length() > 80
                    || !selectable.isBoolean()) {
                return ResponseEntity.badRequest().body(Result.error("模型目录设置无效"));
            }
            try {
                if (!modelCatalog.saveSettings(id.asText(), displayName, selectable.asBoolean())) {
                    return ResponseEntity.badRequest().body(Result.error("当前模型不在 Agent 配置中"));
                }
                return ResponseEntity.ok(Result.success());
            } catch (RestClientException | IllegalArgumentException error) {
                return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                        .body(Result.error("暂时无法读取 Agent 模型配置"));
            }
        });
    }
    @PostMapping("/models/test")
    public ResponseEntity<Result<AssistantModelCatalogService.ConnectionCheck>> testModel(
            @RequestBody JsonNode request
    ) {
        return withAdmin(() -> {
            JsonNode modelId = request.path("modelId");
            if (!modelId.isTextual() || modelId.asText().isBlank()
                    || modelId.asText().length() > 191) {
                return ResponseEntity.badRequest().body(Result.error("请选择有效的模型"));
            }
            if (agentContextApiKey.isBlank()) {
                return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                        .body(Result.error("模型连接测试服务暂不可用"));
            }

            HttpHeaders headers = new HttpHeaders();
            headers.set("X-Agent-Context-Key", agentContextApiKey);
            headers.setContentType(MediaType.APPLICATION_JSON);

            try {
                URI url = URI.create(reportsAgentBaseUrl.replaceAll("/+$", "")
                        + "/internal/models/test");
                JsonNode data = restTemplate.exchange(
                        url, HttpMethod.POST,
                        new HttpEntity<>(Map.of("modelId", modelId.asText()), headers),
                        JsonNode.class
                ).getBody();

                String code = data == null ? "" : data.path("code").asText("");
                int latencyMs = data == null ? -1 : data.path("latencyMs").asInt(-1);
                if (data == null || !data.path("ok").isBoolean()
                        || code.isBlank() || code.length() > 32 || latencyMs < 0) {
                    return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                            .body(Result.error("模型连接测试返回格式无效"));
                }

                var check = modelCatalog.saveConnectionCheck(
                        modelId.asText(), data.path("ok").asBoolean(), code, latencyMs
                );
                return ResponseEntity.ok()
                        .cacheControl(CacheControl.noStore())
                        .body(Result.success(check));
            } catch (HttpClientErrorException.BadRequest error) {
                return ResponseEntity.badRequest().body(Result.error("当前模型不可测试"));
            } catch (RestClientException | IllegalArgumentException error) {
                return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                        .body(Result.error("模型连接测试服务调用失败"));
            }
        });
    }

    @GetMapping("/prompts")
    public ResponseEntity<Result<JsonNode>> listVersions() {
        return forward(HttpMethod.GET, "", null);
    }

    @PostMapping("/prompts/drafts")
    public ResponseEntity<Result<JsonNode>> createDraft(@RequestBody DraftRequest request) {
        return forward(HttpMethod.POST, "/drafts", request);
    }
    @PutMapping("/prompts/{version}")
    public ResponseEntity<Result<JsonNode>> updatePromptDraft(
            @PathVariable("version") int version, @RequestBody DraftRequest request
    ) {
        return forward(HttpMethod.PUT, "/" + version, request);
    }

    @DeleteMapping("/prompts/{version}")
    public ResponseEntity<Result<JsonNode>> deletePromptVersion(@PathVariable("version") int version) {
        return forward(HttpMethod.DELETE, "/" + version, null);
    }

    @PostMapping("/prompts/{version}/disable")
    public ResponseEntity<Result<JsonNode>> disablePromptVersion(@PathVariable("version") int version) {
        return forward(HttpMethod.POST, "/" + version + "/disable", null);
    }

    @PostMapping("/prompts/{version}/publish")
    public ResponseEntity<Result<JsonNode>> publish(@PathVariable("version") int version) {
        return forward(HttpMethod.POST, "/" + version + "/publish", null);
    }
    @PostMapping("/prompts/{version}/rollback")
    public ResponseEntity<Result<JsonNode>> rollback(@PathVariable("version") int version) {
        return forward(HttpMethod.POST, "/" + version + "/rollback", null);
    }

    @RequestMapping(value = "/prompts/rollout", method = {
            RequestMethod.GET, RequestMethod.POST, RequestMethod.PUT, RequestMethod.DELETE
    })
    public ResponseEntity<Result<JsonNode>> promptRollout(
            @RequestBody(required = false) JsonNode payload,
            HttpMethod method
    ) {
        return forward(method, "/rollout", payload);
    }

    @PostMapping("/prompts/rollout/promote")
    public ResponseEntity<Result<JsonNode>> promotePromptRollout() {
        return forward(HttpMethod.POST, "/rollout/promote", null);
    }
    @GetMapping("/prompts/metrics")
    public ResponseEntity<Result<JsonNode>> promptOnlineMetrics(
            @RequestParam(name = "days", defaultValue = "7") int days
    ) {
        int safeDays = Math.max(1, Math.min(days, 90));
        return readAgentItems("/internal/audit/prompt-metrics?days=" + safeDays, "提示词线上指标");
    }


    @GetMapping("/prompts/feedback-metrics")
    public ResponseEntity<Result<Map<String, Object>>> feedbackMetrics(
            @RequestParam(name = "days", defaultValue = "7") int days
    ) {
        return withAdmin(() -> {
            // 沿用原项目的天数范围和最低样本数。
            int safeDays = Math.max(1, Math.min(days, 90));
            Map<String, Object> summary = Map.of(
                    "days", safeDays,
                    "minimumSampleSize", 5,
                    "versions", messageMapper.summarizeFeedback(safeDays)
            );
            return ResponseEntity.ok(Result.success(summary));
        });
    }
    @GetMapping("/cost-runs")
    public ResponseEntity<Result<JsonNode>> costRunStatus() {
        return withAdmin(() -> forwardCostRun(HttpMethod.GET, null, null, null));
    }

    @PostMapping("/cost-runs")
    public ResponseEntity<Result<JsonNode>> startCostRun(@RequestBody JsonNode request) {
        return withAdmin(() -> submitCostRun(request, false));
    }

    @PostMapping("/cost-runs/simulation")
    public ResponseEntity<Result<JsonNode>> startCostSimulation(@RequestBody JsonNode request) {
        return withAdmin(() -> submitCostRun(request, true));
    }

    private ResponseEntity<Result<JsonNode>> submitCostRun(JsonNode request, boolean simulation) {
        JsonNode modelId = request == null ? null : request.path("modelId");
        if (modelId == null || !modelId.isTextual()
                || modelId.asText().isBlank() || modelId.asText().length() > 191) {
            return ResponseEntity.badRequest().body(Result.error("请选择有效的评测模型"));
        }

        JsonNode version = request.path("promptVersion");
        if (!version.isMissingNode() && !version.isNull() && !positiveCostRunInt(version)) {
            return ResponseEntity.badRequest().body(Result.error("提示词版本必须为正整数"));
        }

        JsonNode output = request.path("expectedOutputTokens");
        if (simulation && !positiveCostRunInt(output)) {
            return ResponseEntity.badRequest().body(Result.error("预计输出 Token 必须为正整数"));
        }

        Integer promptVersion = version.isIntegralNumber() ? version.intValue() : null;
        Integer expectedOutputTokens = simulation ? output.intValue() : null;
        return forwardCostRun(HttpMethod.POST, modelId.asText(), promptVersion, expectedOutputTokens);
    }

    private boolean positiveCostRunInt(JsonNode value) {
        return value.isIntegralNumber() && value.canConvertToInt() && value.intValue() > 0;
    }

    private ResponseEntity<Result<JsonNode>> forwardCostRun(
            HttpMethod method, String modelId, Integer promptVersion, Integer expectedOutputTokens
    ) {
        if (agentContextApiKey.isBlank()) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(Result.error("成本评测服务暂不可用"));
        }

        HttpHeaders headers = new HttpHeaders();
        headers.set("X-Agent-Context-Key", agentContextApiKey);
        HttpEntity<?> request = new HttpEntity<>(headers);
        if (method == HttpMethod.POST) {
            headers.setContentType(MediaType.APPLICATION_JSON);
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("modelId", modelId);
            if (promptVersion != null) {
                body.put("promptVersion", promptVersion);
            }
            if (expectedOutputTokens != null) {
                body.put("expectedOutputTokens", expectedOutputTokens);
            }
            request = new HttpEntity<>(body, headers);
        }

        try {
            URI url = URI.create(reportsAgentBaseUrl.replaceAll("/+$", "")
                    + "/internal/evaluation/cost-runs"
                    + (expectedOutputTokens == null ? "" : "/simulation"));
            ResponseEntity<JsonNode> response = restTemplate.exchange(
                    url, method, request, JsonNode.class
            );
            JsonNode result = response.getBody();

            if (result != null) {
                if (method == HttpMethod.POST
                        && HttpStatus.ACCEPTED.equals(response.getStatusCode())
                        && result.path("accepted").booleanValue()
                        && modelId.equals(result.path("modelId").textValue())) {
                    return ResponseEntity.accepted()
                            .cacheControl(CacheControl.noStore())
                            .body(Result.success(result));
                }
                if (method == HttpMethod.GET
                        && HttpStatus.OK.equals(response.getStatusCode())
                        && result.path("running").isBoolean()
                        && (result.path("exitCode").isNull() || result.path("exitCode").isIntegralNumber())
                        && (result.path("modelId").isNull() || result.path("modelId").isTextual())) {
                    return ResponseEntity.ok()
                            .cacheControl(CacheControl.noStore())
                            .body(Result.success(result));
                }
            }

            return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                    .body(Result.error("Agent 返回的成本评测结果格式有误"));
        } catch (HttpClientErrorException.BadRequest error) {
            return ResponseEntity.badRequest()
                    .body(Result.error("所选模型不可用或未配置估算单价"));
        } catch (HttpClientErrorException.Conflict error) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Result.error("已有成本评测正在运行"));
        } catch (HttpServerErrorException.ServiceUnavailable error) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(Result.error("成本评测服务暂不可用"));
        } catch (RestClientException | IllegalArgumentException error) {
            return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                    .body(Result.error("无法访问 Agent 的成本评测接口"));
        }
    }    @GetMapping("/cost-cases")
    public ResponseEntity<Result<JsonNode>> costCases() {
        return readEvaluationList("/cost-cases");
    }

    @PostMapping("/cost-cases")
    public ResponseEntity<Result<JsonNode>> createCostCase(@RequestBody JsonNode request) {
        return withAdmin(() -> {
            String question = request == null ? null : request.path("question").textValue();
            if (!validCostQuestion(question)) {
                return ResponseEntity.badRequest().body(Result.error("题目须为 1 到 2000 个字符"));
            }
            return sendCostCase(
                    HttpMethod.POST, Map.of("question", question), HttpStatus.CREATED
            );
        });
    }

    @PutMapping("/cost-cases")
    public ResponseEntity<Result<JsonNode>> editCostCase(@RequestBody JsonNode request) {
        return withAdmin(() -> {
            String caseId = request == null ? null : request.path("caseId").textValue();
            if (caseId == null || caseId.isBlank()) {
                return ResponseEntity.badRequest().body(Result.error("请选择有效的评测用例"));
            }
            String question = request.path("question").textValue();
            if (!validCostQuestion(question)) {
                return ResponseEntity.badRequest().body(Result.error("题目须为 1 到 2000 个字符"));
            }
            return sendCostCase(
                    HttpMethod.PUT, Map.of("caseId", caseId, "question", question), HttpStatus.OK
            );
        });
    }

    @DeleteMapping("/cost-cases")
    public ResponseEntity<Result<JsonNode>> deleteCostCase(@RequestParam("caseId") String caseId) {
        return withAdmin(() -> {
            if (caseId.isBlank()) {
                return ResponseEntity.badRequest().body(Result.error("请选择有效的评测用例"));
            }
            String query = "?caseId=" + URLEncoder.encode(caseId, StandardCharsets.UTF_8);
            return sendCostCase(HttpMethod.DELETE, null, HttpStatus.OK, query);
        });
    }


    private boolean validCostQuestion(String question) {
        return question != null && !question.isBlank()
                && question.codePointCount(0, question.length()) <= 2000;
    }

    private ResponseEntity<Result<JsonNode>> sendCostCase(
            HttpMethod method, Map<String, String> body, HttpStatus expectedStatus
    ) {
        return sendCostCase(method, body, expectedStatus, "");
    }

    private ResponseEntity<Result<JsonNode>> sendCostCase(
            HttpMethod method, Map<String, String> body, HttpStatus expectedStatus, String query
    ) {
        if (agentContextApiKey.isBlank()) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(Result.error("成本评测题库服务暂不可用"));
        }

        HttpHeaders headers = new HttpHeaders();
        headers.set("X-Agent-Context-Key", agentContextApiKey);
        headers.setContentType(MediaType.APPLICATION_JSON);
        try {
            URI url = URI.create(reportsAgentBaseUrl.replaceAll("/+$", "")
                    + "/internal/evaluation/cost-cases" + query);
            ResponseEntity<JsonNode> response = restTemplate.exchange(
                    url, method, new HttpEntity<>(body, headers), JsonNode.class
            );
            JsonNode item = response.getBody();
            if (expectedStatus.equals(response.getStatusCode())
                    && item != null && item.path("id").isTextual()
                    && item.path("question").isTextual()) {
                return ResponseEntity.status(expectedStatus).body(Result.success(item));
            }
            return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                    .body(Result.error("Agent 返回的用例格式有误"));
        } catch (HttpClientErrorException.Conflict error) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Result.error("题库至少需要保留一道评测题"));
        } catch (HttpClientErrorException.NotFound error) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Result.error("未找到该评测用例"));
        } catch (HttpClientErrorException.BadRequest | HttpClientErrorException.UnprocessableEntity error) {
            return ResponseEntity.badRequest().body(Result.error("题目须为 1 到 2000 个字符"));
        } catch (RestClientException | IllegalArgumentException error) {
            return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                    .body(Result.error("暂时无法保存成本评测用例"));
        }
    }


    @GetMapping("/cost-reports")
    public ResponseEntity<Result<JsonNode>> costReports(
            @RequestParam(name = "limit", defaultValue = "10") int limit
    ) {
        return readEvaluationList("/cost-reports", limit);
    }
    @RequestMapping(value = "/retrieval-cases/{kind}", method = {
            RequestMethod.GET, RequestMethod.POST, RequestMethod.PUT, RequestMethod.DELETE
    })
    public ResponseEntity<Result<JsonNode>> retrievalCases(
            @PathVariable("kind") String kind,
            @RequestParam(name = "caseId", required = false) String caseId,
            @RequestBody(required = false) JsonNode payload,
            HttpMethod method
    ) {
        return withAdmin(() -> {
            if (!"rag".equals(kind) && !"hybrid".equals(kind)) {
                return ResponseEntity.badRequest().body(Result.error("无效的检索类型"));
            }
            boolean editing = HttpMethod.PUT.equals(method) || HttpMethod.DELETE.equals(method);
            if (editing && (caseId == null || !caseId.matches("[RH][A-Za-z0-9]{1,32}"))) {
                return ResponseEntity.badRequest().body(Result.error("请选择有效的检索用例"));
            }
            if (agentContextApiKey.isBlank()) {
                return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                        .body(Result.error("检索评测题库暂不可用"));
            }

            String url = reportsAgentBaseUrl.replaceAll("/+$", "")
                    + "/internal/evaluation/retrieval-cases/" + kind
                    + (editing ? "?caseId=" + caseId : "");
            HttpHeaders headers = new HttpHeaders();
            headers.set("X-Agent-Context-Key", agentContextApiKey);
            headers.setContentType(MediaType.APPLICATION_JSON);
            try {
                var response = restTemplate.exchange(
                        URI.create(url), method, new HttpEntity<>(payload, headers), JsonNode.class
                );
                JsonNode body = response.getBody();
                if (body == null || (HttpMethod.GET.equals(method)
                        ? !body.path("items").isArray() : !body.path("id").isTextual())) {
                    return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                            .body(Result.error("Agent 返回的题库数据格式有误"));
                }
                return ResponseEntity.status(response.getStatusCode())
                        .cacheControl(CacheControl.noStore()).body(Result.success(body));
            } catch (HttpClientErrorException.NotFound error) {
                return ResponseEntity.status(HttpStatus.NOT_FOUND)
                        .body(Result.error("该用例已不存在"));
            } catch (HttpClientErrorException.Conflict error) {
                return ResponseEntity.status(HttpStatus.CONFLICT)
                        .body(Result.error("题库至少保留一道用例"));
            } catch (HttpClientErrorException.BadRequest | HttpClientErrorException.UnprocessableEntity error) {
                return ResponseEntity.badRequest()
                        .body(Result.error("请检查查询内容和预期歌曲 ID"));
            } catch (RestClientException error) {
                return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                        .body(Result.error("暂时无法访问检索评测题库"));
            }
        });
    }

    @GetMapping("/retrieval-reports")
    public ResponseEntity<Result<JsonNode>> retrievalReports(
            @RequestParam(name = "limit", defaultValue = "10") int limit
    ) {
        return readEvaluationList("/reports", limit);
    }

    @GetMapping("/retrieval-index")
    public ResponseEntity<Result<JsonNode>> readRetrievalIndex() {
        return withAdmin(() -> forwardRetrievalIndex(HttpMethod.GET, ""));
    }

    @PostMapping("/retrieval-index/rebuild")
    public ResponseEntity<Result<JsonNode>> rebuildRetrievalIndex() {
        return withAdmin(() -> forwardRetrievalIndex(HttpMethod.POST, "/rebuild"));
    }

    private ResponseEntity<Result<JsonNode>> forwardRetrievalIndex(HttpMethod method, String suffix) {
        if (agentContextApiKey.isBlank()) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(Result.error("索引管理服务暂不可用"));
        }

        String url = reportsAgentBaseUrl.replaceAll("/+$", "")
                + "/internal/evaluation/index" + suffix;
        HttpHeaders headers = new HttpHeaders();
        headers.set("X-Agent-Context-Key", agentContextApiKey);
        try {
            ResponseEntity<JsonNode> response = restTemplate.exchange(
                    URI.create(url), method, new HttpEntity<>(headers), JsonNode.class
            );
            JsonNode body = response.getBody();
            if (body != null && body.path("rebuild").isObject()) {
                return ResponseEntity.status(response.getStatusCode())
                        .cacheControl(CacheControl.noStore())
                        .body(Result.success(body));
            }
            return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                    .body(Result.error("Agent 返回的索引状态格式有误"));
        } catch (HttpClientErrorException.Conflict error) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Result.error("索引重建正在运行"));
        } catch (RestClientException error) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(Result.error("索引管理服务暂不可用，请检查 8101 和 8091"));
        }
    }

    @GetMapping("/regression-runs")
    public ResponseEntity<Result<JsonNode>> regressionRuns(
            @RequestParam(name = "limit", defaultValue = "10") int limit
    ) {
        return readEvaluationList("/regression-runs", limit);
    }
    @PutMapping("/regression-runs/{runName}/acknowledge")
    public ResponseEntity<Result<JsonNode>> acknowledgeRegressionAlert(
            @PathVariable("runName") String runName
    ) {
        return withAdmin(() -> {
            if (!runName.matches("regression-run-\\d{8}-\\d{6}-\\d{6}\\.json")) {
                return ResponseEntity.badRequest().body(Result.error("无效的回归记录编号"));
            }
            if (agentContextApiKey.isBlank()) {
                return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                        .body(Result.error("回归告警服务暂不可用"));
            }

            String url = reportsAgentBaseUrl.replaceAll("/+$", "")
                    + "/internal/evaluation/regression-runs/" + runName + "/acknowledge";
            HttpHeaders headers = new HttpHeaders();
            headers.set("X-Agent-Context-Key", agentContextApiKey);
            try {
                JsonNode result = restTemplate.exchange(
                        URI.create(url), HttpMethod.PUT,
                        new HttpEntity<>(headers), JsonNode.class
                ).getBody();
                if (result != null && runName.equals(result.path("runName").asText())
                        && result.path("acknowledgedAt").isTextual()) {
                    return ResponseEntity.ok(Result.success(result));
                }
                return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                        .body(Result.error("Agent 返回的告警确认信息有误"));
            } catch (HttpClientErrorException.NotFound error) {
                return ResponseEntity.status(HttpStatus.NOT_FOUND)
                        .body(Result.error("回归记录不存在"));
            } catch (HttpClientErrorException.Conflict error) {
                return ResponseEntity.status(HttpStatus.CONFLICT)
                        .body(Result.error("本次回归没有待确认的异常"));
            } catch (RestClientException error) {
                return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                        .body(Result.error("暂时无法确认回归告警"));
            }
        });
    }

    @PostMapping("/regression-runs")
    public ResponseEntity<Result<JsonNode>> startRegressionRun() {
        // 前端携带登录令牌，Java 先确认账号有管理员权限。
        return withAdmin(() -> {
            if (agentContextApiKey.isBlank()) {
                return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                        .body(Result.error("回归检查服务暂不可用"));
            }

            String url = reportsAgentBaseUrl.replaceAll("/+$", "")
                    + "/internal/evaluation/regression-runs";
            HttpHeaders headers = new HttpHeaders();
            headers.set("X-Agent-Context-Key", agentContextApiKey);

            try {
                // 基线由 Agent 选定，因此这里无需传请求体。
                ResponseEntity<JsonNode> response = restTemplate.exchange(
                        URI.create(url), HttpMethod.POST,
                        new HttpEntity<>(headers), JsonNode.class
                );
                JsonNode result = response.getBody();

                // 202 表示 Agent 已接受任务。执行结果由已有的 GET 接口返回。
                if (HttpStatus.ACCEPTED.equals(response.getStatusCode())
                        && result != null && result.path("accepted").booleanValue()) {
                    return ResponseEntity.accepted().body(Result.success(result));
                }

                return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                        .body(Result.error("Agent 返回的启动结果格式有误"));
            } catch (HttpClientErrorException.Conflict e) {
                return ResponseEntity.status(HttpStatus.CONFLICT)
                        .body(Result.error("已有回归检查正在运行"));
            } catch (HttpServerErrorException.ServiceUnavailable e) {
                return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                        .body(Result.error("回归检查暂时无法启动"));
            } catch (RestClientException e) {
                return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                        .body(Result.error("无法向 Agent 发起回归检查"));
            }
        });
    }

    private ResponseEntity<Result<JsonNode>> readEvaluationList(String path, int limit) {
        int safeLimit = Math.max(1, Math.min(limit, 50));
        return readEvaluationList(path + "?limit=" + safeLimit);
    }

    @GetMapping("/cache/rag")
    public ResponseEntity<Result<JsonNode>> ragCacheStats() {
        return readAgentItems("/internal/cache/rag", "向量检索缓存指标");
    }


    @GetMapping("/model-invocations")
    public ResponseEntity<Result<JsonNode>> modelInvocations(
            @RequestParam(name = "modelId", defaultValue = "") String modelId,
            @RequestParam(name = "status", defaultValue = "all") String status,
            @RequestParam(name = "days", defaultValue = "0") int days,
            @RequestParam(name = "page", defaultValue = "1") int page,
            @RequestParam(name = "traceId", defaultValue = "") String traceId,
            @RequestParam(name = "fallbackOnly", defaultValue = "false") boolean fallbackOnly
    ) {
        String path = "/internal/audit/model-invocations?status="
                + URLEncoder.encode(status, StandardCharsets.UTF_8)
                + "&days=" + days
                + "&page=" + page
                + "&fallbackOnly=" + fallbackOnly;
        if (!modelId.isEmpty()) {
            path += "&modelId=" + URLEncoder.encode(modelId, StandardCharsets.UTF_8);
        }
        if (!traceId.isEmpty()) {
            path += "&traceId=" + URLEncoder.encode(traceId, StandardCharsets.UTF_8);
        }
        return readAgentItems(path, "模型调用记录");
    }

    private ResponseEntity<Result<JsonNode>> readEvaluationList(String path) {
        return readAgentItems("/internal/evaluation" + path, "检索报告");
    }

    private ResponseEntity<Result<JsonNode>> readAgentItems(String path, String label) {
        return withAdmin(() -> {
            if (agentContextApiKey.isBlank()) {
                return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                        .body(Result.error(label + "服务暂不可用"));
            }

            String url = reportsAgentBaseUrl.replaceAll("/+$", "") + path;
            HttpHeaders headers = new HttpHeaders();
            headers.set("X-Agent-Context-Key", agentContextApiKey);

            try {
                JsonNode result = restTemplate.exchange(
                        URI.create(url), HttpMethod.GET,
                        new HttpEntity<>(headers), JsonNode.class
                ).getBody();

                if (result != null && result.path("items").isArray()) {
                    return ResponseEntity.ok(Result.success(result));
                }
            } catch (RestClientException e) {
                return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                        .body(Result.error("无法从 Agent 读取" + label));
            }

            return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                    .body(Result.error("Agent 返回的" + label + "格式有误"));
        });
    }


    @GetMapping("/cost-reports/{reportName}")
    public ResponseEntity<Result<JsonNode>> costReportDetail(
            @PathVariable("reportName") String reportName
    ) {
        return readEvaluationReportDetail("cost-reports", "cost-(?:eval|sim)", reportName);
    }

    @GetMapping("/retrieval-reports/{reportName}")
    public ResponseEntity<Result<JsonNode>> retrievalReportDetail(
            @PathVariable("reportName") String reportName
    ) {
        return readEvaluationReportDetail("reports", "(?:rag|hybrid)-eval", reportName);
    }

    private ResponseEntity<Result<JsonNode>> readEvaluationReportDetail(
            String path, String filePrefix, String reportName
    ) {
        return withAdmin(() -> {
            if (!reportName.matches(filePrefix + "-[0-9]{8}-[0-9]{6}-[0-9]{6}\\.json")) {
                return ResponseEntity.status(HttpStatus.NOT_FOUND)
                        .body(Result.error("未找到评测报告"));
            }

            if (agentContextApiKey.isBlank()) {
                return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                        .body(Result.error("评测报告服务暂不可用"));
            }

            String url = reportsAgentBaseUrl.replaceAll("/+$", "")
                    + "/internal/evaluation/" + path + "/" + reportName;
            HttpHeaders headers = new HttpHeaders();
            headers.set("X-Agent-Context-Key", agentContextApiKey);

            try {
                JsonNode report = restTemplate.exchange(
                        URI.create(url), HttpMethod.GET,
                        new HttpEntity<>(headers), JsonNode.class
                ).getBody();

                if (report != null && report.path("cases").isArray()) {
                    return ResponseEntity.ok(Result.success(report));
                }

                return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                        .body(Result.error("Agent 返回的报告详情格式有误"));
            } catch (HttpClientErrorException.NotFound e) {
                return ResponseEntity.status(HttpStatus.NOT_FOUND)
                        .body(Result.error("未找到评测报告"));
            } catch (RestClientException e) {
                return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                        .body(Result.error("无法从 Agent 读取报告详情"));
            }
        });
    }


    @GetMapping("/usage/quotas/{userId}")
    public ResponseEntity<Result<JsonNode>> readUserQuota(
            @PathVariable("userId") long userId
    ) {
        return withAdmin(() -> forwardQuota(userId, HttpMethod.GET, null));
    }

    @PutMapping("/usage/quotas/{userId}")
    public ResponseEntity<Result<JsonNode>> updateUserQuota(
            @PathVariable("userId") long userId,
            @RequestBody JsonNode payload
    ) {
        return withAdmin(() -> {
            JsonNode limit = payload.path("dailyCostLimit");
            if (!limit.isMissingNode() && !limit.isNull() && (!limit.isTextual()
                    || !limit.asText().matches("[0-9]{1,10}(\\.[0-9]{1,8})?"))) {
                return ResponseEntity.badRequest().body(Result.error(
                        "每日费用上限必须是非负金额，最多 8 位小数"
                ));
            }
            if (!validIntegerQuota(payload.path("requestsPerMinute"), 1, 600)
                    || !validIntegerQuota(payload.path("concurrentStreams"), 1, 20)
                    || !validIntegerQuota(payload.path("dailyTokenLimit"), 0, 100_000_000)) {
                return ResponseEntity.badRequest().body(Result.error(
                        "每分钟请求数须为 1～600，并发生成数须为 1～20，每日 Token 上限须为 0～100000000"
                ));
            }
            return forwardQuota(userId, HttpMethod.PUT, payload);
        });
    }

    private boolean validIntegerQuota(JsonNode value, int min, int max) {
        return value.isMissingNode() || value.isNull()
                || (value.isIntegralNumber() && value.canConvertToInt()
                && value.intValue() >= min && value.intValue() <= max);
    }

    private ResponseEntity<Result<JsonNode>> forwardQuota(
            long userId, HttpMethod method, Object payload
    ) {
        if (userId <= 0) {
            return ResponseEntity.badRequest().body(Result.error("用户 ID 必须大于 0"));
        }
        if (!userMapper.existsById(userId)) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Result.error("用户不存在"));
        }
        if (agentContextApiKey.isBlank()) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(Result.error("额度管理服务暂不可用"));
        }

        boolean writing = HttpMethod.PUT.equals(method);
        String path = writing ? "/daily-limit/" + userId : "/daily?user_id=" + userId;
        HttpHeaders headers = new HttpHeaders();
        headers.set("X-Agent-Context-Key", agentContextApiKey);
        if (writing) {
            headers.setContentType(MediaType.APPLICATION_JSON);
        }

        try {
            URI url = URI.create(reportsAgentBaseUrl.replaceAll("/+$", "")
                    + "/internal/usage" + path);
            ResponseEntity<JsonNode> response = restTemplate.exchange(
                    url, method, new HttpEntity<>(payload, headers), JsonNode.class
            );

            if (writing && HttpStatus.NO_CONTENT.equals(response.getStatusCode())) {
                return ResponseEntity.ok(Result.success());
            }
            JsonNode body = response.getBody();
            if (!writing && body != null && body.has("configuredDailyLimit")
                    && body.path("enabled").isBoolean()) {
                return ResponseEntity.ok()
                        .cacheControl(CacheControl.noStore())
                        .body(Result.success(body));
            }
        } catch (RestClientException | IllegalArgumentException error) {
            return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                    .body(Result.error("无法访问 Agent 的额度管理接口"));
        }
        return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                .body(Result.error("Agent 返回的额度管理结果无效"));
    }

    private ResponseEntity<Result<JsonNode>> forward(HttpMethod method, String path, Object body) {
        return withAdmin(() -> sendInternal(method, path, body));
    }

    private <T> ResponseEntity<Result<T>> withAdmin(
            Supplier<ResponseEntity<Result<T>>> action
    ) {
        // 用已经验证的登录身份查询用户表，确认当前账号仍有管理员权限。
        Map<String, Object> claims = ThreadLocalUtil.get();
        if (claims == null || claims.get("id") == null
                || !(claims.get("username") instanceof String username)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Result.error("请先登录"));
        }

        User user = userMapper.findByUserName(username);
        if (user == null || !String.valueOf(user.getId()).equals(claims.get("id").toString())
                || !"admin".equals(user.getRole())) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Result.error("只有管理员可以使用此管理接口"));
        }

        return action.get();
    }

    private ResponseEntity<Result<JsonNode>> sendInternal(HttpMethod method, String path, Object body) {
        if (apiKey.isBlank()) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(Result.error("提示词管理服务暂不可用"));
        }

        // 权限校验通过后，由 8080 自己加上内部密钥并转发到 8082。
        HttpHeaders headers = new HttpHeaders();
        headers.set("X-Prompt-Admin-Key", apiKey);
        if (body != null) {
            headers.setContentType(MediaType.APPLICATION_JSON);
        }

        try {
            String url = agentBaseUrl.replaceAll("/+$", "") + "/internal/prompt-versions" + path;
            // 列表查询用 GET，创建草稿和发布继续用 POST。
            ResponseEntity<JsonNode> response = restTemplate.exchange(
                    URI.create(url), method, new HttpEntity<>(body, headers), JsonNode.class
            );
            return ResponseEntity.status(response.getStatusCode())
                    .body(Result.success(response.getBody()));
        } catch (HttpClientErrorException.BadRequest e) {
            return ResponseEntity.badRequest()
                    .body(Result.error("提示词正文或版本状态不符合要求"));
        } catch (RestClientException e) {
            return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                    .body(Result.error("提示词管理服务调用失败"));
        }
    }

    public record DraftRequest(String templateText) {}
}

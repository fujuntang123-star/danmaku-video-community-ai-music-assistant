package com.ligg.controller.ai;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;
import java.time.Duration;
import com.ligg.service.ai.PromptVersionService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Map;

@RestController
@RequestMapping("/internal/prompt-versions")
public class InternalPromptVersionController {

    private static final Logger logger = LoggerFactory.getLogger(InternalPromptVersionController.class);
    private final PromptVersionService service;
    private final String apiKey;
    private final RestTemplate agentClient;

    @Value("${ai.agent.base-url}")
    private String agentBaseUrl;

    @Value("${AGENT_CONTEXT_API_KEY:}")
    private String agentContextApiKey;

    public InternalPromptVersionController(
            PromptVersionService service,
            @Value("${PROMPT_ADMIN_API_KEY:}") String apiKey,
            RestTemplateBuilder builder
    ) {
        this.service = service;
        this.apiKey = apiKey;
        this.agentClient = builder
                .setConnectTimeout(Duration.ofSeconds(2))
                .setReadTimeout(Duration.ofSeconds(2))
                .build();
    }

    @GetMapping
    public ResponseEntity<List<Map<String, Object>>> listVersions(
            @RequestHeader(value = "X-Prompt-Admin-Key", required = false) String key
    ) {
        // 复用创建草稿和发布接口的内部密钥校验。
        if (!isAuthorized(key)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }

        return ResponseEntity.ok(service.listVersions());
    }
    @PostMapping("/drafts")
    public ResponseEntity<Map<String, Object>> createDraft(
            @RequestHeader(value = "X-Prompt-Admin-Key", required = false) String key,
            @RequestBody DraftRequest request
    ) {
        if (!isAuthorized(key)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }

        try {
            int version = service.createDraft(request.templateText());
            return ResponseEntity.status(HttpStatus.CREATED)
                    .body(Map.of("version", version, "status", "draft"));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("message", e.getMessage()));
        }
    }

    @PostMapping("/{version}/publish")
    public ResponseEntity<Map<String, Object>> publish(
            @RequestHeader(value = "X-Prompt-Admin-Key", required = false) String key,
            @PathVariable("version") int version
    ) {
        if (!isAuthorized(key)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }

        try {
            service.publish(version);
            invalidateActivePromptCache();
            return ResponseEntity.ok(Map.of("version", version, "status", "published"));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("message", e.getMessage()));
        }
    }
    @PostMapping("/{version}/rollback")
    public ResponseEntity<Map<String, Object>> rollback(
            @RequestHeader(value = "X-Prompt-Admin-Key", required = false) String key,
            @PathVariable("version") int version
    ) {
        if (!isAuthorized(key)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }

        try {
            service.rollback(version);
            invalidateActivePromptCache();
            return ResponseEntity.ok(Map.of("version", version, "status", "published"));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("message", e.getMessage()));
        }
    }
    @RequestMapping(value = "/rollout", method = {
            RequestMethod.GET, RequestMethod.POST, RequestMethod.PUT, RequestMethod.DELETE
    })
    public ResponseEntity<Map<String, Object>> rollout(
            @RequestHeader(value = "X-Prompt-Admin-Key", required = false) String key,
            @RequestBody(required = false) RolloutRequest request,
            HttpMethod method
    ) {
        if (!isAuthorized(key)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }

        try {
            if (HttpMethod.GET.equals(method)) {
                return ResponseEntity.ok(service.readRollout());
            }
            Map<String, Object> result;
            if (HttpMethod.DELETE.equals(method)) {
                result = service.stopRollout();
            } else {
                if (request == null || request.trafficPercent() == null
                        || (HttpMethod.POST.equals(method) && request.candidateVersion() == null)) {
                    throw new IllegalArgumentException("请选择候选版本并填写灰度比例");
                }
                result = HttpMethod.POST.equals(method)
                        ? service.startRollout(request.candidateVersion(), request.trafficPercent())
                        : service.changeRolloutPercent(request.trafficPercent());
            }
            invalidateActivePromptCache();
            return ResponseEntity.ok(result);
        } catch (IllegalArgumentException error) {
            return ResponseEntity.badRequest().body(Map.of("message", error.getMessage()));
        }
    }

    @PostMapping("/rollout/promote")
    public ResponseEntity<Map<String, Object>> promoteRollout(
            @RequestHeader(value = "X-Prompt-Admin-Key", required = false) String key
    ) {
        if (!isAuthorized(key)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        try {
            var result = service.promoteRollout();
            invalidateActivePromptCache();
            return ResponseEntity.ok(result);
        } catch (IllegalArgumentException error) {
            return ResponseEntity.badRequest().body(Map.of("message", error.getMessage()));
        }
    }

    public record RolloutRequest(Integer candidateVersion, Integer trafficPercent) {}

    @PutMapping("/{version}")
    public ResponseEntity<Map<String, Object>> updateDraft(
            @RequestHeader(value = "X-Prompt-Admin-Key", required = false) String key,
            @PathVariable("version") int version, @RequestBody DraftRequest request
    ) {
        if (!isAuthorized(key)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        try {
            service.updateDraft(version, request.templateText());
            invalidatePromptCaches(true);
            return ResponseEntity.ok(Map.of("version", version, "status", "draft"));
        } catch (IllegalArgumentException error) {
            return ResponseEntity.badRequest().body(Map.of("message", error.getMessage()));
        }
    }

    @DeleteMapping("/{version}")
    public ResponseEntity<Map<String, Object>> deleteVersion(
            @RequestHeader(value = "X-Prompt-Admin-Key", required = false) String key,
            @PathVariable("version") int version
    ) {
        if (!isAuthorized(key)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        try {
            service.deleteVersion(version);
            invalidatePromptCaches(true);
            return ResponseEntity.ok(Map.of("version", version, "status", "deleted"));
        } catch (IllegalArgumentException error) {
            return ResponseEntity.badRequest().body(Map.of("message", error.getMessage()));
        }
    }

    @PostMapping("/{version}/disable")
    public ResponseEntity<Map<String, Object>> disableVersion(
            @RequestHeader(value = "X-Prompt-Admin-Key", required = false) String key,
            @PathVariable("version") int version
    ) {
        if (!isAuthorized(key)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        try {
            service.disable(version);
            invalidateActivePromptCache();
            return ResponseEntity.ok(Map.of("version", version, "status", "inactive"));
        } catch (IllegalArgumentException error) {
            return ResponseEntity.badRequest().body(Map.of("message", error.getMessage()));
        }
    }

    private void invalidateActivePromptCache() {
        invalidatePromptCaches(false);
    }

    private void invalidatePromptCaches(boolean includeEvaluation) {
        if (agentContextApiKey.isBlank()) {
            logger.warn("未配置 Agent 内部密钥，生产 Prompt 缓存将按有效期刷新");
            return;
        }

        HttpHeaders headers = new HttpHeaders();
        headers.set("X-Agent-Context-Key", agentContextApiKey);
        String url = agentBaseUrl.replaceAll("/+$", "")
                + "/internal/cache/prompts/active/invalidate"
                + (includeEvaluation ? "?evaluation=true" : "");
        try {
            agentClient.postForEntity(url, new HttpEntity<>(headers), Void.class);
        } catch (RestClientException error) {
            logger.warn("Prompt 版本已切换，通知 Agent 清理缓存失败", error);
        }
    }

    private boolean isAuthorized(String suppliedKey) {
        // 密钥只配置在两个 Java 服务上。未配置时也拒绝执行写操作。
        return !apiKey.isBlank() && suppliedKey != null
                && MessageDigest.isEqual(
                        apiKey.getBytes(StandardCharsets.UTF_8),
                        suppliedKey.getBytes(StandardCharsets.UTF_8)
                );
    }

    public record DraftRequest(String templateText) {}
}
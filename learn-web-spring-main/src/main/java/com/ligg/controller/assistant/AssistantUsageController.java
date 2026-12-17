package com.ligg.controller.assistant;

import com.fasterxml.jackson.databind.JsonNode;
import com.ligg.pojo.Result;
import com.ligg.utils.ThreadLocalUtil;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;

import java.net.URI;
import java.time.Duration;
import java.util.Map;

@RestController
@RequestMapping("/assistant/usage")
public class AssistantUsageController {

    private final RestTemplate restTemplate;

    @Value("${music.assistant.preference-agent-base-url:http://127.0.0.1:8101}")
    private String agentBaseUrl;

    @Value("${AGENT_CONTEXT_API_KEY:}")
    private String agentContextApiKey;

    public AssistantUsageController(RestTemplateBuilder builder) {
        this.restTemplate = builder
                .setConnectTimeout(Duration.ofSeconds(3))
                .setReadTimeout(Duration.ofSeconds(5))
                .build();
    }

    @GetMapping("/daily")
    public ResponseEntity<Result<JsonNode>> readDailyUsage() {
        Map<String, Object> claims = ThreadLocalUtil.get();
        if (claims == null || claims.get("id") == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Result.error("请先登录"));
        }

        long userId;
        try {
            userId = Long.parseLong(claims.get("id").toString());
        } catch (NumberFormatException error) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Result.error("登录用户身份无效"));
        }

        if (agentContextApiKey.isBlank()) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(Result.error("今日用量服务暂不可用"));
        }

        HttpHeaders headers = new HttpHeaders();
        headers.set("X-Agent-Context-Key", agentContextApiKey);

        try {
            URI url = URI.create(agentBaseUrl.replaceAll("/+$", "")
                    + "/internal/usage/daily?user_id=" + userId);
            JsonNode usage = restTemplate.exchange(
                    url, HttpMethod.GET, new HttpEntity<>(headers), JsonNode.class
            ).getBody();

            if (usage != null && usage.path("enabled").isBoolean()) {
                return ResponseEntity.ok()
                        .cacheControl(CacheControl.noStore())
                        .body(Result.success(usage));
            }
        } catch (RestClientException | IllegalArgumentException error) {
            return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                    .body(Result.error("无法读取今日 AI 用量"));
        }

        return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                .body(Result.error("Agent 返回的今日用量格式无效"));
    }
}
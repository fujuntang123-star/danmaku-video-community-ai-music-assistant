package com.ligg.service.assistant;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;

import java.net.URI;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
public class AssistantModelCatalogService {
    private final JdbcTemplate jdbc;
    private final RestTemplate restTemplate;

    @Value("${music.assistant.preference-agent-base-url:http://127.0.0.1:8101}")
    private String agentBaseUrl;

    @Value("${AGENT_CONTEXT_API_KEY:}")
    private String agentContextApiKey;

    public AssistantModelCatalogService(JdbcTemplate jdbc, RestTemplateBuilder builder) {
        this.jdbc = jdbc;
        this.restTemplate = builder
                .setConnectTimeout(Duration.ofSeconds(3))
                .setReadTimeout(Duration.ofSeconds(5))
                .build();
    }

    public List<ModelOption> list(boolean includeHidden) {
        JsonNode configured = readConfiguredModels();
        String override = resolveConfiguredOverride(configured, readDefaultOverride());
        Map<String, Settings> settings = new HashMap<>();
        jdbc.query("""
                SELECT model_id, display_name, user_selectable
                FROM music_assistant_model_settings
                """, row -> {
            settings.put(row.getString("model_id"),
                    new Settings(row.getString("display_name"), row.getBoolean("user_selectable")));
        });
        Map<String, ConnectionCheck> checks = includeHidden ? readConnectionChecks() : Map.of();
        List<ModelOption> options = new ArrayList<>();
        for (JsonNode item : configured) {
            String id = item.path("id").asText();
            String model = item.path("model").asText();
            Settings saved = settings.getOrDefault(id, new Settings(model, true));
            if (includeHidden || saved.userSelectable()) {
                options.add(new ModelOption(
                        id, item.path("provider").asText(), model,
                        saved.displayName(), saved.userSelectable(),
                        override.isEmpty() ? item.path("default").asBoolean() : id.equals(override),
                        checks.get(id),
                        includeHidden ? item.path("inputPricePerMillion").textValue() : null,
                        includeHidden ? item.path("outputPricePerMillion").textValue() : null
                ));
            }
        }
        return options;
    }

    public boolean saveSettings(String modelId, String displayName, boolean userSelectable) {
        for (JsonNode item : readConfiguredModels()) {
            if (modelId.equals(item.path("id").asText())) {
                jdbc.update("""
                        INSERT INTO music_assistant_model_settings
                            (model_id, display_name, user_selectable)
                        VALUES (?, ?, ?)
                        ON DUPLICATE KEY UPDATE display_name = ?, user_selectable = ?
                        """, modelId, displayName, userSelectable, displayName, userSelectable);
                return true;
            }
        }
        return false;
    }
    public String resolveDefaultModelId() {
        String saved = readDefaultOverride();
        return saved.isEmpty() ? "" : resolveConfiguredOverride(readConfiguredModels(), saved);
    }

    public boolean saveDefaultModel(String modelId) {
        if (modelId.isEmpty()) {
            jdbc.update("DELETE FROM music_assistant_model_default WHERE id = 1");
            return true;
        }
        if (resolveConfiguredOverride(readConfiguredModels(), modelId).isEmpty()) {
            return false;
        }
        jdbc.update("""
                INSERT INTO music_assistant_model_default (id, model_id)
                VALUES (1, ?)
                ON DUPLICATE KEY UPDATE model_id = ?
                """, modelId, modelId);
        return true;
    }

    private String readDefaultOverride() {
        return jdbc.queryForList("""
                SELECT model_id FROM music_assistant_model_default WHERE id = 1
                """, String.class).stream().findFirst().orElse("");
    }

    private String resolveConfiguredOverride(JsonNode configured, String modelId) {
        for (JsonNode item : configured) {
            if (modelId.equals(item.path("id").asText())) {
                return modelId;
            }
        }
        return "";
    }
    private Map<String, ConnectionCheck> readConnectionChecks() {
        Map<String, ConnectionCheck> checks = new HashMap<>();
        jdbc.query("""
            SELECT model_id, ok, result_code, latency_ms, checked_at_ms
            FROM music_assistant_model_check
            """, row -> {
            String modelId = row.getString("model_id");
            checks.put(modelId, new ConnectionCheck(
                    modelId, row.getBoolean("ok"), row.getString("result_code"),
                    row.getInt("latency_ms"), row.getLong("checked_at_ms")
            ));
        });
        return checks;
    }

    public ConnectionCheck saveConnectionCheck(String modelId, boolean ok, String code, int latencyMs) {
        long checkedAt = System.currentTimeMillis();
        jdbc.update("""
            INSERT INTO music_assistant_model_check
                (model_id, ok, result_code, latency_ms, checked_at_ms)
            VALUES (?, ?, ?, ?, ?)
            ON DUPLICATE KEY UPDATE
                ok = ?, result_code = ?, latency_ms = ?, checked_at_ms = ?
            """, modelId, ok, code, latencyMs, checkedAt, ok, code, latencyMs, checkedAt);
        return new ConnectionCheck(modelId, ok, code, latencyMs, checkedAt);
    }
    private JsonNode readConfiguredModels() {
        if (agentContextApiKey.isBlank()) {
            throw new RestClientException("Agent 内部密钥未配置");
        }

        HttpHeaders headers = new HttpHeaders();
        headers.set("X-Agent-Context-Key", agentContextApiKey);
        URI uri = URI.create(agentBaseUrl.replaceAll("/+$", "") + "/internal/models");
        JsonNode body = restTemplate.exchange(
                uri, HttpMethod.GET, new HttpEntity<>(headers), JsonNode.class
        ).getBody();

        if (body == null || !body.path("items").isArray()) {
            throw new RestClientException("Agent 模型列表格式无效");
        }
        return body.path("items");
    }

    private record Settings(String displayName, boolean userSelectable) {}

    public record ConnectionCheck(String modelId, boolean ok, String code, int latencyMs, long checkedAt) {}

    public record ModelOption(
            String id, String provider, String model, String displayName,
            boolean userSelectable, @JsonProperty("default") boolean defaultModel,
            @JsonInclude(JsonInclude.Include.NON_NULL) ConnectionCheck connectionCheck,
            @JsonInclude(JsonInclude.Include.NON_NULL) String inputPricePerMillion,
            @JsonInclude(JsonInclude.Include.NON_NULL) String outputPricePerMillion
    ) {}
}
package com.ligg.controller.assistant;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ligg.pojo.Result;
import com.ligg.utils.ThreadLocalUtil;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

import java.util.Map;

/**
 * 通过已验证的登录身份管理当前用户的音乐偏好。
 */
@RestController
@RequestMapping("/assistant/preferences")
public class MusicPreferenceController {

    /**
     * Python Agent 地址，默认使用本地 8101 服务。
     */
    @Value("${music.assistant.preference-agent-base-url:http://127.0.0.1:8101}")
    private String agentBaseUrl;

    /**
     * 8080 与 Agent 之间的内部共享密钥。
     */
    @Value("${AGENT_CONTEXT_API_KEY:}")
    private String agentContextApiKey;

    private final ObjectMapper objectMapper;

    private final HttpClient httpClient = HttpClient.newBuilder()
            // Agent 的 Uvicorn 服务使用 HTTP/1.1，显式指定协议版本。
            .version(HttpClient.Version.HTTP_1_1)
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    public MusicPreferenceController(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    /**
     * 查询当前登录用户保存的偏好。
     */
    @GetMapping
    public Result<JsonNode> listPreferences() {
        long userId = currentUserId();
        requireAgentKey();

        String url = agentBaseUrl.replaceAll("/+$", "")
                + "/internal/memory/preferences?user_id=" + userId;

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .timeout(Duration.ofSeconds(10))
                .header("Accept", "application/json")
                .header("X-Agent-Context-Key", agentContextApiKey)
                .GET()
                .build();

        try {
            HttpResponse<String> response = httpClient.send(
                    request,
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8)
            );

            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_GATEWAY,
                        "Agent 未能读取用户偏好"
                );
            }

            JsonNode body = objectMapper.readTree(response.body());
            JsonNode items = body.get("items");

            if (items == null || !items.isArray()) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_GATEWAY,
                        "Agent 返回的偏好数据格式无效"
                );
            }

            return Result.success(items);

        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY,
                    "读取用户偏好请求被中断"
            );
        } catch (IOException | IllegalArgumentException exception) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY,
                    "无法连接 Agent 读取用户偏好"
            );
        }
    }
    /**
     * 修改当前登录用户自己的偏好内容。
     */
    @PutMapping("/{preferenceId}")
    public Result<Map<String, Object>> updatePreference(
            @PathVariable Long preferenceId,
            @RequestBody Map<String, String> payload
    ) {
        // 用户 ID 只能从已验证的登录身份中取得。
        long userId = currentUserId();
        requireAgentKey();

        if (preferenceId == null || preferenceId < 1) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "偏好 ID 必须是正整数"
            );
        }

        String content = payload == null ? null : payload.get("content");
        if (content == null || content.isBlank() || content.length() > 255) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "偏好内容不能为空且不能超过 255 个字符"
            );
        }

        // 将登录用户 ID 放在查询参数中，偏好内容放在 PUT 请求体中。
        String url = agentBaseUrl.replaceAll("/+$", "")
                + "/internal/memory/preferences/" + preferenceId
                + "?user_id=" + userId;

        HttpRequest request;
        try {
            String requestBody = objectMapper.writeValueAsString(
                    Map.of("content", content.trim())
            );

            request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .timeout(Duration.ofSeconds(10))
                    .header("Accept", "application/json")
                    .header("Content-Type", "application/json; charset=UTF-8")
                    .header("X-Agent-Context-Key", agentContextApiKey)
                    .POST(HttpRequest.BodyPublishers.ofString(
                            requestBody,
                            StandardCharsets.UTF_8
                    ))
                    .build();
        } catch (IOException exception) {
            throw new ResponseStatusException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "无法创建偏好修改请求"
            );
        }

        try {
            HttpResponse<String> response = httpClient.send(
                    request,
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8)
            );

            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_GATEWAY,
                        "Agent 修改偏好失败，HTTP "
                                + response.statusCode()
                                + "，响应："
                                + response.body()
                );
            }

            JsonNode body = objectMapper.readTree(response.body());
            if (!body.path("updated").asBoolean(false)) {
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "偏好不存在、内容重复或无法更新"
                );
            }

            return Result.success(Map.of("updated", true));

        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY,
                    "修改用户偏好请求被中断"
            );
        } catch (IOException exception) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY,
                    "无法连接 Agent 修改用户偏好"
            );
        }
    }
    /**
     * 删除当前登录用户自己的指定偏好。
     */
    @DeleteMapping("/{preferenceId}")
    public Result<Map<String, Object>> deletePreference(
            @PathVariable Long preferenceId
    ) {
        long userId = currentUserId();
        requireAgentKey();

        if (preferenceId == null || preferenceId < 1) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "偏好 ID 必须是正整数"
            );
        }

        // 将当前登录用户 ID 作为 URL 查询参数传给 Agent。
        String url = agentBaseUrl.replaceAll("/+$", "")
                + "/internal/memory/preferences/" + preferenceId
                + "?user_id=" + userId;

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .timeout(Duration.ofSeconds(10))
                .header("Accept", "application/json")
                .header("X-Agent-Context-Key", agentContextApiKey)
                // DELETE 请求不再携带请求体，用户身份由服务端从登录态取得。
                .DELETE()
                .build();


        try {
            HttpResponse<String> response = httpClient.send(
                    request,
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8)
            );

            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_GATEWAY,
                        "Agent 未能删除用户偏好"
                );
            }

            JsonNode body = objectMapper.readTree(response.body());
            if (!body.path("deleted").asBoolean(false)) {
                throw new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "偏好不存在或无权删除"
                );
            }

            return Result.success(Map.of("deleted", true));

        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY,
                    "删除用户偏好请求被中断"
            );
        } catch (IOException exception) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY,
                    "无法连接 Agent 删除用户偏好"
            );
        }
    }
    @GetMapping("/settings")
    public Result<JsonNode> readMemorySettings() {
        return Result.success(sendMemoryRequest(
                "GET", "/internal/memory/settings", HttpRequest.BodyPublishers.noBody()
        ));
    }

    @PutMapping("/settings")
    public Result<JsonNode> updateMemorySettings(@RequestBody JsonNode payload) {
        JsonNode enabled = payload.path("enabled");
        if (!enabled.isBoolean()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "enabled 必须是布尔值");
        }
        return Result.success(sendMemoryRequest(
                "PUT",
                "/internal/memory/settings",
                HttpRequest.BodyPublishers.ofString(
                        "{\"enabled\":" + enabled.booleanValue() + "}", StandardCharsets.UTF_8
                )
        ));
    }

    @DeleteMapping
    public Result<JsonNode> clearPreferences() {
        return Result.success(sendMemoryRequest(
                "DELETE", "/internal/memory/preferences", HttpRequest.BodyPublishers.noBody()
        ));
    }

    @PostMapping("/{preferenceId}/reactivate")
    public Result<JsonNode> reactivatePreference(@PathVariable Long preferenceId) {
        if (preferenceId == null || preferenceId < 1) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "偏好 ID 必须是正整数");
        }
        JsonNode body = sendMemoryRequest(
                "POST", "/internal/memory/preferences/" + preferenceId + "/reactivate",
                HttpRequest.BodyPublishers.noBody()
        );
        if (!body.path("reactivated").asBoolean(false)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "偏好不存在或无权修改");
        }
        return Result.success(body);
    }

    private JsonNode sendMemoryRequest(
            String method, String path, HttpRequest.BodyPublisher requestBody
    ) {
        long userId = currentUserId();
        requireAgentKey();
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(agentBaseUrl.replaceAll("/+$", "") + path + "?user_id=" + userId))
                .timeout(Duration.ofSeconds(10))
                .header("Accept", "application/json")
                .header("Content-Type", "application/json; charset=UTF-8")
                .header("X-Agent-Context-Key", agentContextApiKey)
                .method(method, requestBody)
                .build();

        try {
            HttpResponse<String> response = httpClient.send(
                    request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8)
            );
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Agent 音乐偏好请求失败");
            }
            return objectMapper.readTree(response.body());
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "音乐偏好请求被中断", exception);
        } catch (IOException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "无法读取 Agent 响应", exception);
        }
    }

    /**
     * 只从登录拦截器保存的 claims 中取得用户 ID。
     */
    private long currentUserId() {
        Map<String, Object> claims = ThreadLocalUtil.get();

        if (claims == null || claims.get("id") == null) {
            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED,
                    "请先登录"
            );
        }

        try {
            long userId = Long.parseLong(String.valueOf(claims.get("id")));
            if (userId > 0) {
                return userId;
            }
        } catch (NumberFormatException ignored) {
            // 无效 claims 统一作为未认证身份处理。
        }

        throw new ResponseStatusException(
                HttpStatus.UNAUTHORIZED,
                "登录用户身份无效"
        );
    }

    /**
     * 未配置内部密钥时拒绝调用 Agent。
     */
    private void requireAgentKey() {
        if (agentContextApiKey == null || agentContextApiKey.isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "偏好服务未完成内部认证配置"
            );
        }
    }
}
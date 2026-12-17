package com.ligg.controller.assistant;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ligg.utils.ThreadLocalUtil;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 接收浏览器的播放事件，并以当前登录用户身份转发给音乐后端。
 */
@RestController
@RequestMapping("/assistant/playback")
public class MusicPlaybackController {

    /**
     * 8082 音乐后端地址。复用音乐助手已有的后端地址配置。
     */
    @Value("${music.assistant.agent-base-url:http://127.0.0.1:8082}")
    private String musicServiceBaseUrl;

    /**
     * 8080 与 8082 共享的内部密钥。
     * 浏览器请求不会接触或提交这个密钥。
     */
    @Value("${AGENT_CONTEXT_API_KEY:}")
    private String agentContextApiKey;

    private final ObjectMapper objectMapper;

    /**
     * 限制连接建立时间，避免 8082 不可用时请求无限等待。
     */
    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    public MusicPlaybackController(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    /**
     * 记录当前登录用户播放了指定歌曲。
     *
     * 浏览器请求：POST /assistant/playback/{audioId}
     * 请求体不包含 userId；用户 ID 只从登录拦截器保存的凭证信息读取。
     */
    @PostMapping("/{audioId}")
    public Map<String, Object> recordPlayback(
            @PathVariable Integer audioId
    ) {
        /*
         * ThreadLocalUtil 中的 claims 由登录认证流程写入。
         * 不使用浏览器传来的 userId，避免用户伪造身份记录到其他账号。
         */
        Map<String, Object> claims = ThreadLocalUtil.get();
        if (claims == null || claims.get("id") == null) {
            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED,
                    "请先登录"
            );
        }

        final long userId;
        try {
            userId = Long.parseLong(String.valueOf(claims.get("id")));
        } catch (NumberFormatException exception) {
            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED,
                    "登录用户身份无效"
            );
        }

        if (userId < 1 || audioId == null || audioId < 1) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "用户 ID 和歌曲 ID 必须是正整数"
            );
        }

        /*
         * 如果 8080 未配置内部密钥，不发起未认证的后端请求。
         */
        if (agentContextApiKey == null || agentContextApiKey.isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "播放记录服务未完成内部认证配置"
            );
        }

        /*
         * 只有这段后端到后端的请求包含 userId。
         * 8082 会用共享密钥验证调用方，然后按该用户 ID 写入播放记录。
         */
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("userId", userId);
        payload.put("audioId", audioId);

        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(
                            musicServiceBaseUrl.replaceAll("/+$", "")
                                    + "/internal/music/play-record"
                    ))
                    .timeout(Duration.ofSeconds(8))
                    .header(
                            "Content-Type",
                            "application/json; charset=UTF-8"
                    )
                    .header("X-Agent-Context-Key", agentContextApiKey)
                    .POST(HttpRequest.BodyPublishers.ofString(
                            objectMapper.writeValueAsString(payload),
                            StandardCharsets.UTF_8
                    ))
                    .build();

            HttpResponse<String> response = httpClient.send(
                    request,
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8)
            );

            if (response.statusCode() == 404) {
                throw new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "歌曲不存在"
                );
            }

            if (response.statusCode() < 200
                    || response.statusCode() >= 300) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_GATEWAY,
                        "音乐后端未能记录播放事件"
                );
            }

            return Map.of(
                    "recorded", true,
                    "audioId", audioId
            );

        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY,
                    "播放记录请求被中断"
            );
        } catch (IOException | IllegalArgumentException exception) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY,
                    "无法连接音乐后端记录播放事件"
            );
        }
    }
}
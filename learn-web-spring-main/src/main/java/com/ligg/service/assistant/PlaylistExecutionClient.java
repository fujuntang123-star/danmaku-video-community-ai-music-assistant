package com.ligg.service.assistant;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 供 8080 后端调用 8082 内部歌单执行接口的客户端。
 *
 * 本类只在服务端之间传递已确认任务的数据。
 * 执行密钥不能返回给浏览器，也不能写入日志。
 */
@Component
public class PlaylistExecutionClient {

    /** 8082 内部执行接口的基础地址。 */
    @Value("${music.assistant.execution-base-url:http://127.0.0.1:8082}")
    private String executionBaseUrl;

    /** 8080 与 8082 共享的专用歌单执行密钥。 */
    @Value("${playlist-execution.api-key:}")
    private String executionApiKey;

    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;

    public PlaylistExecutionClient(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;

        // 连接超时限制快速发现 8082 未启动或地址错误。
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .build();
    }

    /**
     * 请求 8082 创建歌单并加入歌曲。
     *
     * 调用方应先验证登录用户、任务确认令牌和任务有效期，
     * 并成功认领 pending 任务后再调用本方法。
     *
     * @return 8082 数据库生成的歌单 ID
     */
    public Integer createPlaylist(
            Long userId,
            String playlistName,
            List<Integer> audioIds
    ) {
        Map<String, Object> requestBody = new HashMap<>();
        requestBody.put("userId", userId);
        requestBody.put("playlistName", playlistName);
        requestBody.put("audioIds", audioIds);


        Map<String, Object> result = execute("/create", requestBody);
        if (!Boolean.TRUE.equals(result.get("created"))
                || !(result.get("playlistId") instanceof Integer playlistId)
                || playlistId < 1) {
            throw new IllegalStateException("歌单执行服务未返回有效的创建结果");
        }
        return playlistId;
    }

    public int addSongsToPlaylist(
            Long userId,
            Integer playlistId,
            List<Integer> audioIds
    ) {
        if (playlistId == null || playlistId < 1) {
            throw new IllegalArgumentException("目标歌单 ID 无效");
        }

        Map<String, Object> result = execute("/add-songs", Map.of(
                "userId", userId,
                "playlistId", playlistId,
                "audioIds", audioIds
        ));
        if (!playlistId.equals(result.get("playlistId"))
                || !(result.get("addedCount") instanceof Integer addedCount)
                || addedCount < 0 || addedCount > audioIds.size()) {
            throw new IllegalStateException("歌单执行服务未返回有效的加歌结果");
        }
        return addedCount;
    }
    public record AddTarget(int playlistId, int audioId) {}

    public AddTarget resolveAddTarget(Long userId, String playlistName, String songName) {
        Map<String, Object> result = execute("/resolve-add-target", Map.of(
                "userId", userId,
                "playlistName", playlistName,
                "songName", songName
        ));

        if (result.isEmpty()) {
            return null;
        }
        if (!(result.get("playlistId") instanceof Integer playlistId) || playlistId < 1
                || !(result.get("audioId") instanceof Integer audioId) || audioId < 1) {
            throw new IllegalStateException("歌单执行服务未返回有效的加歌目标");
        }
        return new AddTarget(playlistId, audioId);
    }
    public int removeSongsFromPlaylist(
            Long userId, Integer playlistId, List<Integer> audioIds
    ) {
        if (playlistId == null || playlistId < 1) {
            throw new IllegalArgumentException("目标歌单 ID 无效");
        }

        Map<String, Object> result = execute("/remove-songs", Map.of(
                "userId", userId,
                "playlistId", playlistId,
                "audioIds", audioIds
        ));
        if (!playlistId.equals(result.get("playlistId"))
                || !(result.get("removedCount") instanceof Integer removedCount)
                || removedCount < 0 || removedCount > audioIds.size()) {
            throw new IllegalStateException("歌单执行服务未返回有效的移除结果");
        }
        return removedCount;
    }

    public Integer resolveOwnedPlaylistId(Long userId, String playlistName) {
        Map<String, Object> result = execute("/resolve-playlist", Map.of(
                "userId", userId,
                "playlistName", playlistName
        ));
        if (result.isEmpty()) {
            return null;
        }
        if (!(result.get("playlistId") instanceof Integer playlistId) || playlistId < 1) {
            throw new IllegalStateException("歌单执行服务未返回有效的歌单 ID");
        }
        return playlistId;
    }

    public boolean renamePlaylist(Long userId, Integer playlistId, String playlistName) {
        if (playlistId == null || playlistId < 1) {
            throw new IllegalArgumentException("目标歌单 ID 无效");
        }
        Map<String, Object> result = execute("/rename", Map.of(
                "userId", userId,
                "playlistId", playlistId,
                "playlistName", playlistName
        ));
        if (!playlistId.equals(result.get("playlistId"))
                || !(result.get("renamed") instanceof Boolean renamed)) {
            throw new IllegalStateException("歌单执行服务未返回有效的重命名结果");
        }
        return renamed;
    }
    public void deletePlaylist(Long userId, Integer playlistId, String playlistName) {
        if (playlistId == null || playlistId < 1) {
            throw new IllegalArgumentException("目标歌单 ID 无效");
        }

        Map<String, Object> result = execute("/delete", Map.of(
                "userId", userId,
                "playlistId", playlistId,
                "playlistName", playlistName
        ));
        if (!playlistId.equals(result.get("playlistId"))
                || !Boolean.TRUE.equals(result.get("deleted"))) {
            throw new IllegalStateException("歌单执行服务未返回有效的删除结果");
        }
    }

    public Integer resolveSongId(String songName) {
        Map<String, Object> result = execute("/resolve-song", Map.of("songName", songName));
        if (result.isEmpty()) {
            return null;
        }
        if (!(result.get("audioId") instanceof Integer audioId) || audioId < 1) {
            throw new IllegalStateException("未返回有效的歌曲 ID");
        }
        return audioId;
    }

    public int updateFavorites(Long userId, List<Integer> audioIds, boolean favorite) {
        Map<String, Object> result = execute("/favorites", Map.of(
                "userId", userId, "audioIds", audioIds, "favorite", favorite
        ));
        if (!(result.get("changedCount") instanceof Integer changedCount)
                || changedCount < 0 || changedCount > audioIds.size()) {
            throw new IllegalStateException("未返回有效的收藏结果");
        }
        return changedCount;
    }
    public static class ConnectionUnavailableException extends IllegalStateException {
        public ConnectionUnavailableException(Exception cause) {
            super("暂时无法连接音乐服务，请在服务启动后重试", cause);
        }
    }
    private Map<String, Object> execute(String path, Map<String, Object> requestBody) {
        if (executionApiKey == null || executionApiKey.isBlank()) {
            throw new IllegalStateException("没有配置歌单执行接口密钥");
        }


        try {
            String jsonBody = objectMapper.writeValueAsString(requestBody);
            String baseUrl = executionBaseUrl.replaceAll("/+$", "");

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(
                            baseUrl + "/internal/playlist-execution" + path
                    ))
                    .timeout(Duration.ofSeconds(60))
                    .header(
                            "Content-Type",
                            "application/json; charset=UTF-8"
                    )
                    .header(
                            "X-Playlist-Execution-Key",
                            executionApiKey
                    )
                    .POST(HttpRequest.BodyPublishers.ofString(
                            jsonBody,
                            StandardCharsets.UTF_8
                    ))
                    .build();

            HttpResponse<String> response = httpClient.send(
                    request,
                    HttpResponse.BodyHandlers.ofString(
                            StandardCharsets.UTF_8
                    )
            );

            // 不把 8082 的响应正文直接返回给浏览器，避免泄露内部信息。
            if (response.statusCode() < 200
                    || response.statusCode() >= 300) {
                throw new IllegalStateException(
                        "歌单执行服务返回 HTTP "
                                + response.statusCode()
                );
            }

            return objectMapper.readValue(
                    response.body(),
                    new TypeReference<Map<String, Object>>() {}
            );
        } catch (java.net.ConnectException | java.net.http.HttpConnectTimeoutException exception) {
            throw new ConnectionUnavailableException(exception);
        } catch (InterruptedException exception) {
            // 保留线程中断标记，让上层能够正确处理取消或关闭。
            Thread.currentThread().interrupt();
            throw new IllegalStateException(
                    "调用歌单执行服务时请求被中断",
                    exception
            );
        } catch (Exception exception) {
            if (exception instanceof IllegalStateException stateException) {
                throw stateException;
            }

            throw new IllegalStateException(
                    "无法调用歌单执行服务",
                    exception
            );
        }
    }
}
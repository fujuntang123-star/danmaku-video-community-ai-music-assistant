package com.ligg.controller.music;

import com.ligg.service.music.PlaylistExecutionService;
import com.ligg.service.music.FavoriteExecutionService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 供已验证用户确认流程调用的内部歌单执行接口。
 *
 * 此接口的专用密钥只应配置在 8080 和 8082 后端环境中。
 * 不要把该密钥交给浏览器或 Python Agent。
 */
@RestController
@RequestMapping("/internal/playlist-execution")
public class PlaylistExecutionController {

    /** 执行歌单写操作所用的独立内部密钥。 */
    @Value("${playlist-execution.api-key:}")
    private String executionApiKey;

    private final PlaylistExecutionService playlistExecutionService;
    private final FavoriteExecutionService favoriteExecutionService;

    public PlaylistExecutionController(
            PlaylistExecutionService playlistExecutionService,
            FavoriteExecutionService favoriteExecutionService
    ) {
        this.playlistExecutionService = playlistExecutionService;
        this.favoriteExecutionService = favoriteExecutionService;
    }

    /**
     * 创建用户歌单并加入确认计划中的歌曲。
     *
     * userId 由调用此内部接口的 8080 后端从已验证登录身份中取得。
     */
    @PostMapping("/create")
    public Map<String, Object> createPlaylist(
            @RequestBody Map<String, Object> request,
            @RequestHeader(
                    value = "X-Playlist-Execution-Key",
                    required = false
            ) String suppliedKey
    ) {
        // 没配置密钥或请求密钥不匹配时拒绝执行数据库写操作。
        if (!isAuthorized(suppliedKey)) {
            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED,
                    "内部执行接口认证失败"
            );
        }

        Integer userId = positiveInteger(
                request.get("userId"),
                "用户 ID 必须是正整数"
        );

        Object rawName = request.get("playlistName");
        if (!(rawName instanceof String playlistName)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "缺少歌单名称"
            );
        }


        List<Integer> audioIds = parseAudioIds(request.get("audioIds"));

        Integer playlistId = playlistExecutionService.createPlaylist(
                userId,
                playlistName,
                audioIds
        );

        // 返回创建结果，供 8080 更新待确认任务状态和结果信息。
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("created", true);
        result.put("playlistId", playlistId);
        result.put("playlistName", playlistName.trim());
        result.put("songCount", audioIds.size());
        return result;
    }


    @PostMapping("/add-songs")
    public Map<String, Object> addSongs(
            @RequestBody Map<String, Object> request,
            @RequestHeader(value = "X-Playlist-Execution-Key", required = false)
            String suppliedKey
    ) {
        if (!isAuthorized(suppliedKey)) {
            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED, "内部执行接口认证失败"
            );
        }

        Integer userId = positiveInteger(request.get("userId"), "用户 ID 必须是正整数");
        Integer playlistId = positiveInteger(request.get("playlistId"), "歌单 ID 必须是正整数");
        List<Integer> audioIds = parseAudioIds(request.get("audioIds"));

        try {
            int addedCount = playlistExecutionService.addSongsToPlaylist(
                    userId, playlistId, audioIds
            );
            return Map.of("playlistId", playlistId, "addedCount", addedCount);
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, exception.getMessage());
        }
    }

    @PostMapping("/remove-songs")
    public Map<String, Object> removeSongs(
            @RequestBody Map<String, Object> request,
            @RequestHeader(value = "X-Playlist-Execution-Key", required = false)
            String suppliedKey
    ) {
        if (!isAuthorized(suppliedKey)) {
            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED, "内部执行接口认证失败"
            );
        }

        Integer userId = positiveInteger(request.get("userId"), "用户 ID 必须是正整数");
        Integer playlistId = positiveInteger(request.get("playlistId"), "歌单 ID 必须是正整数");
        List<Integer> audioIds = parseAudioIds(request.get("audioIds"));

        try {
            int removedCount = playlistExecutionService.removeSongsFromPlaylist(
                    userId, playlistId, audioIds
            );
            return Map.of("playlistId", playlistId, "removedCount", removedCount);
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, exception.getMessage());
        }
    }
    @PostMapping("/rename")
    public Map<String, Object> renamePlaylist(
            @RequestBody Map<String, Object> request,
            @RequestHeader(value = "X-Playlist-Execution-Key", required = false)
            String suppliedKey
    ) {
        if (!isAuthorized(suppliedKey)) {
            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED, "内部执行接口认证失败"
            );
        }

        Integer userId = positiveInteger(request.get("userId"), "用户 ID 必须是正整数");
        Integer playlistId = positiveInteger(request.get("playlistId"), "歌单 ID 必须是正整数");
        if (!(request.get("playlistName") instanceof String playlistName)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "缺少歌单名称");
        }

        try {
            boolean renamed = playlistExecutionService.renamePlaylist(userId, playlistId, playlistName);
            return Map.of("playlistId", playlistId, "renamed", renamed);
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, exception.getMessage());
        }
    }


    @PostMapping("/delete")
    public Map<String, Object> deletePlaylist(
            @RequestBody Map<String, Object> request,
            @RequestHeader(value = "X-Playlist-Execution-Key", required = false)
            String suppliedKey
    ) {
        if (!isAuthorized(suppliedKey)) {
            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED, "内部执行接口认证失败"
            );
        }

        Integer userId = positiveInteger(request.get("userId"), "用户 ID 必须是正整数");
        Integer playlistId = positiveInteger(request.get("playlistId"), "歌单 ID 必须是正整数");
        if (!(request.get("playlistName") instanceof String playlistName)
                || playlistName.isBlank() || playlistName.length() > 80) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "请提供有效的歌单名称"
            );
        }

        if (!playlistExecutionService.deletePlaylist(userId, playlistId, playlistName)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "歌单不存在、名称已变化或无权操作"
            );
        }

        return Map.of("playlistId", playlistId, "deleted", true);
    }

    @PostMapping("/resolve-playlist")
    public Map<String, Integer> resolvePlaylist(
            @RequestBody Map<String, Object> request,
            @RequestHeader(value = "X-Playlist-Execution-Key", required = false)
            String suppliedKey
    ) {
        if (!isAuthorized(suppliedKey)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "内部执行接口认证失败");
        }

        Integer userId = positiveInteger(request.get("userId"), "用户 ID 必须是正整数");
        if (!(request.get("playlistName") instanceof String playlistName)
                || playlistName.isBlank() || playlistName.length() > 80) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请提供有效的歌单名称");
        }

        Integer id = playlistExecutionService.resolveOwnedPlaylistId(userId, playlistName);
        return id == null ? Map.of() : Map.of("playlistId", id);
    }
    @PostMapping("/resolve-add-target")
    public Map<String, Integer> resolveAddTarget(
            @RequestBody Map<String, Object> request,
            @RequestHeader(value = "X-Playlist-Execution-Key", required = false)
            String suppliedKey
    ) {
        if (!isAuthorized(suppliedKey)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "内部执行接口认证失败");
        }

        Integer userId = positiveInteger(request.get("userId"), "用户 ID 必须是正整数");
        if (!(request.get("playlistName") instanceof String playlistName)
                || playlistName.isBlank() || playlistName.length() > 80
                || !(request.get("songName") instanceof String songName)
                || songName.isBlank() || songName.length() > 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请提供有效的歌单名和歌名");
        }

        return playlistExecutionService.resolveAddTarget(userId, playlistName, songName);
    }
    @PostMapping("/resolve-song")
    public Map<String, Integer> resolveSong(
            @RequestBody Map<String, Object> request,
            @RequestHeader(value = "X-Playlist-Execution-Key", required = false)
            String suppliedKey
    ) {
        if (!isAuthorized(suppliedKey)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "内部执行接口认证失败");
        }
        if (!(request.get("songName") instanceof String songName)
                || songName.isBlank() || songName.length() > 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请提供有效的歌名");
        }

        Integer audioId = favoriteExecutionService.resolveSongId(songName);
        return audioId == null ? Map.of() : Map.of("audioId", audioId);
    }
    @PostMapping("/favorites")
    public Map<String, Integer> updateFavorites(
            @RequestBody Map<String, Object> request,
            @RequestHeader(value = "X-Playlist-Execution-Key", required = false)
            String suppliedKey
    ) {
        if (!isAuthorized(suppliedKey)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "内部执行接口认证失败");
        }

        Integer userId = positiveInteger(request.get("userId"), "用户 ID 必须是正整数");
        List<Integer> audioIds = parseAudioIds(request.get("audioIds"));
        if (!(request.get("favorite") instanceof Boolean favorite)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "favorite 必须是真或假");
        }

        try {
            int changedCount = favoriteExecutionService.updateFavorites(userId, audioIds, favorite);
            return Map.of("changedCount", changedCount);
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, exception.getMessage());
        }
    }
    private List<Integer> parseAudioIds(Object rawAudioIds) {
        if (!(rawAudioIds instanceof List<?> values) || values.isEmpty()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "请提供有效的歌曲 ID 清单"
            );
        }

        List<Integer> audioIds = new ArrayList<>();
        for (Object value : values) {
            audioIds.add(positiveInteger(value, "歌曲 ID 必须是正整数"));
        }
        return audioIds;
    }
    /**
     * 使用恒定时间比较密钥，避免比较过程泄露密钥前缀信息。
     */
    private boolean isAuthorized(String suppliedKey) {
        if (executionApiKey == null
                || executionApiKey.isBlank()
                || suppliedKey == null) {
            return false;
        }

        return MessageDigest.isEqual(
                executionApiKey.getBytes(StandardCharsets.UTF_8),
                suppliedKey.getBytes(StandardCharsets.UTF_8)
        );
    }

    /**
     * 将 JSON 数值转换为正整数，其他格式统一返回 HTTP 400。
     */
    private Integer positiveInteger(Object value, String errorMessage) {
        if (!(value instanceof Number number)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    errorMessage
            );
        }

        double numericValue = number.doubleValue();
        int integerValue = number.intValue();

        if (numericValue != integerValue || integerValue < 1) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    errorMessage
            );
        }

        return integerValue;
    }
}
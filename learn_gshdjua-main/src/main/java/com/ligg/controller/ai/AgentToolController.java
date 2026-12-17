package com.ligg.controller.ai;

import com.ligg.mapper.music.AudioMapper;
import com.ligg.pojo.music.Audio;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
// 读取当前用户的歌单及歌曲数量。
import com.ligg.mapper.music.UserPlaylistMapper;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import com.ligg.service.music.PersonalizedRecommendationService;
/**
 * 提供给 Python Agent 调用的内部只读工具接口。
 */
@RestController
@RequestMapping("/internal/agent/tools")
public class AgentToolController {

    private static final Logger logger =
            LoggerFactory.getLogger(AgentToolController.class);

    private final AudioMapper audioMapper;

    /**
     * Agent 和 Java 服务之间共享的内部调用密钥。
     */
    @Value("${agent-tool.api-key:}")
    private String apiKey;

    private final UserPlaylistMapper userPlaylistMapper;
    private final PersonalizedRecommendationService recommendationService;

    public AgentToolController(
            AudioMapper audioMapper,
            UserPlaylistMapper userPlaylistMapper,
            PersonalizedRecommendationService recommendationService
    ) {
        this.audioMapper = audioMapper;
        this.userPlaylistMapper = userPlaylistMapper;
        this.recommendationService = recommendationService;
    }

    /**
     * 接收统一工具协议请求。
     *
     * 当前只开放 song_search，后续再逐个加入其他工具。
     */
    @PostMapping("/execute")
    public Map<String, Object> execute(
            @RequestBody Map<String, Object> request,
            @RequestHeader(
                    value = "X-Agent-Tool-Key",
                    required = false
            ) String suppliedKey
    ) {
        long started = System.nanoTime();

        String requestId = text(request.get("requestId"));
        String traceId = text(request.get("traceId"));
        String tool = text(request.get("tool"));

        // 未配置密钥或请求密钥不匹配时，拒绝调用内部工具。
        if (!isAuthorized(suppliedKey)) {
            return failure(
                    requestId, traceId, tool,
                    "FORBIDDEN", "工具服务认证失败", false, started
            );
        }

        // 暂时只接受当前使用的协议版本。
        if (!"1.0".equals(text(request.get("protocolVersion")))) {
            return failure(
                    requestId, traceId, tool,
                    "UNSUPPORTED_PROTOCOL", "不支持的工具协议版本",
                    false, started
            );
        }


        // 只允许已实现的只读歌曲、歌单和收藏查询工具。
        if (!"song_search".equals(tool)
                && !"library_search".equals(tool)
                && !"song_detail".equals(tool)
                && !"song_recommend".equals(tool)
                && !"playlist_search".equals(tool)
                && !"favorite_search".equals(tool)
                && !"recommend_songs".equals(tool)) {
            return failure(
                    requestId, traceId, tool,
                    "TOOL_NOT_FOUND", "未注册的工具", false, started
            );
        }

        try {
            Map<String, Object> arguments = asMap(request.get("arguments"));
            Object data;

            if ("song_search".equals(tool)) {
                // 搜索工具按关键词返回多条歌曲。
                String query = requiredText(arguments.get("query"), 200);
                int limit = boundedLimit(arguments.get("limit"));
                boolean sourceOnly = Boolean.TRUE.equals(arguments.get("sourceOnly"));
                String field = optionalText(arguments.get("matchField"), 20);
                if (!field.isEmpty() && (sourceOnly || !List.of("song_name", "singer").contains(field))) {
                    throw new IllegalArgumentException("歌曲匹配字段无效");
                }

                List<Audio> audios;
                if (!field.isEmpty()) {
                    audios = audioMapper.searchByEntity(query, limit, field);
                } else {
                    audios = sourceOnly
                            ? audioMapper.searchBySource(query, limit)
                            : audioMapper.search(query, limit);
                }

                List<Map<String, Object>> items = new ArrayList<>();
                for (Audio audio : audios) {
                    items.add(toSafeSongData(audio));
                }

                Map<String, Object> searchResult = new LinkedHashMap<>();
                searchResult.put("query", query);
                if (!field.isEmpty()) {
                    searchResult.put("matchField", field);
                }
                if (sourceOnly) {
                    searchResult.put("sourceOnly", true);
                }
                searchResult.put("count", items.size());
                searchResult.put("items", items);
                data = searchResult;
            } else if ("library_search".equals(tool)) {
                if (Boolean.TRUE.equals(arguments.get("genreSummary"))) {
                    return success(requestId, traceId, tool, summarizeLibraryGenres(), started);
                }

                List<String> genres = requiredGenres(arguments.get("genres"));
                int limit = boundedLimit(arguments.getOrDefault("limit", 6));
                Object rawCount = arguments.get("collectionCount");
                if (rawCount != null && (!(rawCount instanceof Integer count) || count < 0)) {
                    throw new IllegalArgumentException("收藏数应为 0 到 2147483647 之间的整数");
                }

                Integer collectionCount = (Integer) rawCount;
                List<Map<String, Object>> items =
                        audioMapper.findLibrarySongs(limit, genres, collectionCount);
                long total = items.isEmpty()
                        ? 0
                        : ((Number) items.get(0).get("totalCount")).longValue();
                items.forEach(item -> item.remove("totalCount"));

                Map<String, Object> libraryResult = new LinkedHashMap<>();
                libraryResult.put("genres", genres);
                libraryResult.put("totalCount", total);
                libraryResult.put("count", items.size());
                libraryResult.put("items", items);
                if (collectionCount != null) {
                    libraryResult.put("collectionCount", collectionCount);
                }
                data = libraryResult;
            } else if ("recommend_songs".equals(tool)) {
                // 用户身份由经过认证的 Agent 请求传入。
                Integer userId = requiredUserId(request.get("userId"));
                int limit = boundedLimit(arguments.get("limit"));
                List<String> genres = requiredGenres(arguments.get("genres"));
                if (Boolean.TRUE.equals(arguments.get("relaxedAnime"))) {
                    List<Map<String, Object>> items = recommendationService.recommendRelaxedAnime(userId, limit)
                            .stream()
                            .map(this::toSafeSongData)
                            .toList();
                    Map<String, Object> result = Map.of(
                            "strategy", "relaxed_anime",
                            "requestedCount", limit,
                            "count", items.size(),
                            "items", items
                    );
                    return success(requestId, traceId, tool, result, started);
                }

                String seedName = genres.isEmpty()
                        ? optionalText(arguments.get("seedSongName"), 100)
                        : "";

                Map<String, Object> recommendation = new LinkedHashMap<>();
                List<Audio> audios;
                if (seedName.isEmpty()) {
                    audios = recommendationService.recommend(userId, limit, genres);
                    recommendation.put("strategy", "personalized");
                } else {
                    List<Integer> ids = audioMapper.findExactSongIds(seedName);
                    Audio seed = ids.size() == 1 ? audioMapper.findDetailById(ids.get(0)) : null;

                    recommendation.put("strategy", "similar");
                    recommendation.put("seedSongName", seedName);
                    if (seed != null) {
                        recommendation.put("seedStatus", "FOUND");
                        audios = recommendationService.recommendSimilar(userId, limit, seed);
                    } else {
                        recommendation.put("seedStatus", ids.size() > 1 ? "AMBIGUOUS" : "NOT_FOUND");
                        audios = List.of();
                    }
                }

                List<Map<String, Object>> items = new ArrayList<>();
                for (Audio audio : audios) {
                    items.add(toSafeSongData(audio));
                }
                recommendation.put("requestedCount", limit);
                recommendation.put("genres", genres);
                recommendation.put("count", items.size());
                recommendation.put("items", items);
                if (seedName.isEmpty() && items.size() < limit) {
                    int excluded = audioMapper.countCollectedSongs(userId, genres);
                    recommendation.put("favoriteExcludedCount", excluded);
                    recommendation.put("shortfallReason",
                            excluded > 0 ? "FAVORITES_EXCLUDED" : "INSUFFICIENT_MATCHES");
                }
                data = recommendation;
            } else if ("song_recommend".equals(tool)) {
                // 复用数量校验：默认返回 5 首，允许范围为 1 到 20。
                int limit = boundedLimit(arguments.get("limit"));

                // 查询本地歌库，按收藏次数降序、上传时间降序排列。
                List<Audio> audios = audioMapper.findPopular(limit);

                List<Map<String, Object>> items = new ArrayList<>();

                for (Audio audio : audios) {
                    // 复用已有字段转换，避免返回音频和歌词存储路径。
                    Map<String, Object> item = toSafeSongData(audio);

                    // 返回排序依据，方便 Agent 根据真实数据说明推荐原因。
                    item.put(
                            "collectCount",
                            audio.getCollectCount() == null ? 0 : audio.getCollectCount()
                    );
                    items.add(item);
                }

                Map<String, Object> recommendation = new LinkedHashMap<>();
                recommendation.put("strategy", "popular");
                recommendation.put("count", items.size());
                recommendation.put("items", items);
                data = recommendation;

            } else if ("playlist_search".equals(tool)) {
                // userId 由已认证的 Agent 请求传入，不从模型 arguments 取。
                Integer userId = requiredUserId(request.get("userId"));

                // 歌单名称筛选词可省略，limit 默认 5，最多 20。
                String query = optionalText(arguments.get("query"), 200);
                int limit = boundedLimit(arguments.get("limit"));

                // Mapper 的 SQL 同时按 userId 限定数据，避免读取其他用户歌单。
                List<Map<String, Object>> items =
                        userPlaylistMapper.searchByUser(
                                userId,
                                query.isEmpty() ? null : query,
                                limit
                        );

                Map<String, Object> playlistResult = new LinkedHashMap<>();
                playlistResult.put("query", query);
                playlistResult.put("count", items.size());
                playlistResult.put("items", items);
                data = playlistResult;


            } else if ("favorite_search".equals(tool)) {
                // 用户身份来自已认证的 Agent 请求，不能从模型参数读取。
                Integer userId = requiredUserId(request.get("userId"));

                // 搜索词可省略；返回数量复用现有的 1 到 20 限制。
                String query = optionalText(arguments.get("query"), 200);
                int limit = boundedLimit(arguments.get("limit"));

                List<String> genres = requiredGenres(arguments.get("genres"));
                String keyword = query.isEmpty() ? null : query;
                Map<String, Object> favoriteResult = new LinkedHashMap<>();
                List<Map<String, Object>> items;
                if (genres.isEmpty()) {
                    items = audioMapper.findFavoritesByUser(userId, keyword, limit).stream()
                            .map(this::toSafeSongData)
                            .toList();
                } else {
                    items = audioMapper.findFavoritesByGenres(userId, keyword, limit, genres);
                    long total = items.isEmpty() ? 0 : ((Number) items.get(0).get("totalCount")).longValue();
                    items.forEach(item -> item.remove("totalCount"));
                    favoriteResult.put("genres", genres);
                    favoriteResult.put("totalCount", total);
                }

                favoriteResult.put("query", query);
                favoriteResult.put("count", items.size());
                favoriteResult.put("items", items);
                data = favoriteResult;
            }

            else {
                // 详情工具按 ID 或准确歌名查一首歌。
                Integer audioId = optionalPositiveInteger(arguments.get("audio_id"));
                String query = optionalText(arguments.get("query"), 200);

                if (audioId == null && query.isEmpty()) {
                    throw new IllegalArgumentException(
                            "audio_id 和 query 至少提供一个"
                    );
                }

                Audio audio = audioId != null
                        ? audioMapper.findDetailById(audioId)
                        : audioMapper.findDetailByName(query);

                Map<String, Object> detailResult = new LinkedHashMap<>();
                detailResult.put("found", audio != null);
                detailResult.put(
                        "item",
                        audio == null ? null : toSafeSongData(audio)
                );
                data = detailResult;
            }

            return success(requestId, traceId, tool, data, started);

        } catch (IllegalArgumentException exception) {
            return failure(
                    requestId, traceId, tool,
                    "INVALID_ARGUMENTS", exception.getMessage(),
                    false, started
            );

        } catch (Exception exception) {
            // 详细异常写入 Java 服务日志，不返回数据库内部信息。
            logger.error("Agent 的 song_search 工具执行失败", exception);

            return failure(
                    requestId, traceId, tool,
                    "TOOL_FAILED", "歌曲查询失败", true, started
            );
        }
    }

    /**
     * 校验请求头中的内部调用密钥。
     */
    private boolean isAuthorized(String suppliedKey) {
        if (apiKey == null || apiKey.isBlank() || suppliedKey == null) {
            return false;
        }

        return MessageDigest.isEqual(
                apiKey.getBytes(StandardCharsets.UTF_8),
                suppliedKey.getBytes(StandardCharsets.UTF_8)
        );
    }
    private Map<String, Object> summarizeLibraryGenres() {
        Map<String, Long> counts = new LinkedHashMap<>();
        for (String rawGenre : audioMapper.findLibraryGenres()) {
            String value = rawGenre == null ? "" : rawGenre;
            List<String> tags = Arrays.stream(value.split("[,，;；/|、]+"))
                    .map(String::strip)
                    .filter(tag -> !tag.isEmpty())
                    .distinct()
                    .toList();
            for (String tag : tags.isEmpty() ? List.of("其他") : tags) {
                counts.merge(tag, 1L, Long::sum);
            }
        }
        return Map.of("genreCounts", counts);
    }

    /**
     * 把歌曲实体转换成可提供给 Agent 的最小元数据。
     * 不返回音频文件、歌词文件等存储路径。
     */
    private Map<String, Object> toSafeSongData(Audio audio) {
        Map<String, Object> song = new LinkedHashMap<>();
        song.put("id", audio.getId());
        song.put("songName", audio.getSongName());
        song.put("singer", audio.getSinger());
        song.put("genre", audio.getGenre());
        song.put("source", audio.getSource());
        song.put("introduction", audio.getIntroduction());
        return song;
    }

    /**
     * 读取并校验 arguments 字段。
     */
    private Map<String, Object> asMap(Object value) {
        if (!(value instanceof Map<?, ?> rawMap)) {
            throw new IllegalArgumentException("arguments 格式不正确");
        }

        Map<String, Object> result = new LinkedHashMap<>();
        for (Map.Entry<?, ?> entry : rawMap.entrySet()) {
            if (entry.getKey() instanceof String key) {
                result.put(key, entry.getValue());
            }
        }
        return result;
    }

    /**
     * 读取必填文本参数，并检查长度。
     */
    private String requiredText(Object value, int maxLength) {
        String result = text(value).trim();

        if (result.isEmpty()) {
            throw new IllegalArgumentException("缺少必填查询词");
        }

        if (result.length() > maxLength) {
            throw new IllegalArgumentException("查询词过长");
        }

        return result;
    }

    /**
     * 读取可选文本参数，并限制最大长度。
     */
    private String optionalText(Object value, int maxLength) {
        String result = text(value).trim();

        if (result.length() > maxLength) {
            throw new IllegalArgumentException("查询词过长");
        }

        return result;
    }

    /**
     * 读取可选的正整数歌曲 ID。
     */
    private Integer optionalPositiveInteger(Object value) {
        if (value == null) {
            return null;
        }

        int audioId;
        try {
            audioId = Integer.parseInt(String.valueOf(value));
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("歌曲 ID 必须是正整数");
        }

        if (audioId < 1) {
            throw new IllegalArgumentException("歌曲 ID 必须是正整数");
        }

        return audioId;
    }


    /**
     * 读取并校验来自已认证 Agent 请求的用户 ID。
     */
    private Integer requiredUserId(Object value) {
        if (value == null) {
            throw new IllegalArgumentException("缺少登录用户上下文");
        }

        int userId;
        try {
            userId = Integer.parseInt(String.valueOf(value));
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("用户 ID 必须是正整数");
        }

        if (userId < 1) {
            throw new IllegalArgumentException("用户 ID 必须是正整数");
        }

        return userId;
    }

    private List<String> requiredGenres(Object value) {
        if (value == null) {
            return List.of();
        }
        if (!(value instanceof List<?> values) || values.size() > 4) {
            throw new IllegalArgumentException("genres 最多包含 4 个歌曲类型");
        }
        List<String> genres = new ArrayList<>();
        for (Object item : values) {
            if (!(item instanceof String genre)
                    || !genre.strip().matches("[\\p{IsHan}A-Za-z0-9& -]{1,24}")) {
                throw new IllegalArgumentException("歌曲类型格式无效");
            }
            genres.add(genre.strip().toLowerCase(java.util.Locale.ROOT));
        }
        return genres;
    }


    /**
     * 读取并限制返回数量，默认 5，范围为 1 到 20。
     */
    private int boundedLimit(Object value) {
        if (value == null) {
            return 5;
        }

        int limit;
        try {
            limit = Integer.parseInt(String.valueOf(value));
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("limit 必须是整数");
        }

        if (limit < 1 || limit > 20) {
            throw new IllegalArgumentException("limit 必须在 1 到 20 之间");
        }

        return limit;
    }

    /**
     * 将任意值转换为字符串；null 转成空字符串。
     */
    private String text(Object value) {
        return value == null ? "" : String.valueOf(value);
    }

    /**
     * 生成成功响应，维持 Python 工具客户端需要的协议结构。
     */
    private Map<String, Object> success(
            String requestId,
            String traceId,
            String tool,
            Object data,
            long started
    ) {
        Map<String, Object> result = base(requestId, traceId, tool, started);
        result.put("success", true);
        result.put("data", data);
        result.put("error", null);
        return result;
    }

    /**
     * 生成失败响应。
     */
    private Map<String, Object> failure(
            String requestId,
            String traceId,
            String tool,
            String code,
            String message,
            boolean retryable,
            long started
    ) {
        Map<String, Object> error = new LinkedHashMap<>();
        error.put("code", code);
        error.put("message", message);
        error.put("retryable", retryable);

        Map<String, Object> result = base(requestId, traceId, tool, started);
        result.put("success", false);
        result.put("data", null);
        result.put("error", error);
        return result;
    }

    /**
     * 组装工具响应的公共字段。
     */
    private Map<String, Object> base(
            String requestId,
            String traceId,
            String tool,
            long started
    ) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("protocolVersion", "1.0");
        result.put("requestId", requestId);
        result.put("traceId", traceId);
        result.put("tool", tool);
        result.put("readOnly", true);
        result.put(
                "durationMs",
                Math.round((System.nanoTime() - started) / 1_000_000.0)
        );
        return result;
    }
}
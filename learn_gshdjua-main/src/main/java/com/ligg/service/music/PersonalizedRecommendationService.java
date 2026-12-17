package com.ligg.service.music;

import com.ligg.mapper.music.AudioMapper;
import com.ligg.pojo.music.Audio;
import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 根据用户收藏类型和播放记录生成个性化歌曲候选。
 */
@Service
public class PersonalizedRecommendationService {

    private final AudioMapper audioMapper;

    public PersonalizedRecommendationService(AudioMapper audioMapper) {
        this.audioMapper = audioMapper;
    }

    /**
     * 返回符合用户偏好的歌曲；已收藏歌曲不会进入候选。
     */
    public List<Audio> recommend(Integer userId, int limit, List<String> genres) {
        if (userId == null || userId < 1) {
            throw new IllegalArgumentException("用户 ID 必须是正整数");
        }

        int safeLimit = Math.max(1, Math.min(limit, 20));
        Map<String, Integer> genreScores = loadGenreScores(userId);

        // 多取一些候选，排序后再截取用户要求的数量。
        List<Audio> candidates = audioMapper.findUncollectedCandidates(
                userId,
                safeLimit * 5,
                genres,
                null
        );

        candidates.sort(
                Comparator
                        .comparingInt(
                                (Audio audio) -> score(audio, genreScores)
                        )
                        .reversed()
                        .thenComparing(
                                Audio::getCollectCount,
                                Comparator.nullsLast(Comparator.reverseOrder())
                        )
                        .thenComparing(
                                Audio::getUploadTime,
                                Comparator.nullsLast(Comparator.reverseOrder())
                        )
        );

        return candidates.subList(0, Math.min(safeLimit, candidates.size()));
    }
    public List<Audio> recommendRelaxedAnime(Integer userId, int limit) {
        List<Audio> candidates = audioMapper.findUncollectedCandidates(
                userId, null, List.of("动漫"), null
        );

        // 听感线索相同时，沿用数据库按收藏数和上传时间给出的顺序。
        return candidates.stream()
                .filter(this::hasAnimeProvenance)
                .sorted(Comparator.comparing(this::hasRelaxedMoodClue).reversed())
                .limit(limit)
                .toList();
    }

    private boolean hasAnimeProvenance(Audio song) {
        String source = normalize(song.getSource());
        if (!source.isEmpty() && !source.equals("未填写") && !source.equals("未知")) {
            return true;
        }
        String introduction = normalize(song.getIntroduction());
        return List.of("动画《", "动漫《", "番剧《", "アニメ《").stream()
                .anyMatch(introduction::contains);
    }

    private boolean hasRelaxedMoodClue(Audio song) {
        String text = normalize(song.getGenre()) + " " + normalize(song.getIntroduction());
        return List.of("轻松", "轻快", "轻音乐", "纯音乐", "钢琴", "治愈", "舒缓", "欢快",
                        "日常", "明快", "放松", "温柔", "宁静").stream()
                .anyMatch(text::contains);
    }


    public List<Audio> recommendSimilar(Integer userId, int limit, Audio seed) {
        int safeLimit = Math.max(1, Math.min(limit, 20));

        // 先比较完整候选集，避免按热度截断后漏掉更相似的歌曲。
        List<Audio> candidates = audioMapper.findUncollectedCandidates(
                userId, null, List.of(), seed.getId()
        );
        Set<String> seedGenres = new HashSet<>();
        if (seed.getGenre() != null) {
            for (String genre : seed.getGenre().split("[,，;；/|、]+")) {
                String key = normalize(genre);
                if (!key.isEmpty()) {
                    seedGenres.add(key);
                }
            }
        }

        return candidates.stream()
                .sorted(Comparator
                        .comparingInt((Audio audio) -> similarityScore(seed, seedGenres, audio))
                        .reversed()
                        .thenComparing(
                                audio -> audio.getCollectCount() == null ? 0 : audio.getCollectCount(),
                                Comparator.reverseOrder()
                        )
                        .thenComparing(Audio::getUploadTime, Comparator.nullsLast(Comparator.reverseOrder())))
                .limit(safeLimit)
                .toList();
    }

    private int similarityScore(Audio seed, Set<String> seedGenres, Audio candidate) {
        int score = 0;
        if (candidate.getGenre() != null) {
            for (String genre : candidate.getGenre().split("[,，;；/|、]+")) {
                if (seedGenres.contains(normalize(genre))) {
                    score += 100;
                    break;
                }
            }
        }
        if (sameMetadata(seed.getSource(), candidate.getSource())) {
            score += 35;
        }
        if (sameMetadata(seed.getSinger(), candidate.getSinger())) {
            score += 20;
        }
        return score;
    }

    private boolean sameMetadata(String first, String second) {
        return first != null && second != null
                && !first.trim().isEmpty()
                && first.trim().equalsIgnoreCase(second.trim());
    }

    /**
     * 将同一类型的收藏权重和播放次数合并。
     */
    private Map<String, Integer> loadGenreScores(Integer userId) {
        Map<String, Integer> scores = new HashMap<>();

        for (Map<String, Object> signal :
                audioMapper.findUserPreferenceSignals(userId)) {
            String genre = String.valueOf(signal.getOrDefault("genre", ""));
            int weight = toInt(signal.get("preferenceScore"));

            // 一首收藏歌曲贡献 5 分；播放记录按播放次数贡献分数。
            for (String value : genre.split("[、,，/|]")) {
                String key = normalize(value);
                if (!key.isEmpty()) {
                    scores.merge(key, weight, Integer::sum);
                }
            }
        }

        return scores;
    }

    /**
     * 计算候选歌曲与用户偏好类型的匹配分数。
     */
    private int score(Audio audio, Map<String, Integer> genreScores) {
        if (audio.getGenre() == null) {
            return 0;
        }

        int total = 0;
        for (String value : audio.getGenre().split("[、,，/|]")) {
            total += genreScores.getOrDefault(normalize(value), 0);
        }
        return total;
    }

    private String normalize(String value) {
        return value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
    }

    private int toInt(Object value) {
        if (value instanceof Number number) {
            return number.intValue();
        }
        try {
            return Integer.parseInt(String.valueOf(value));
        } catch (NumberFormatException exception) {
            return 0;
        }
    }
}
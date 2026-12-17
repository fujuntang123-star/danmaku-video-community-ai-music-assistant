package com.ligg.service.music;

import com.ligg.mapper.music.AudioMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class FavoriteExecutionService {
    private final AudioMapper audioMapper;

    public FavoriteExecutionService(AudioMapper audioMapper) {
        this.audioMapper = audioMapper;
    }
    public Integer resolveSongId(String songName) {
        List<Integer> ids = audioMapper.findExactSongIds(songName);
        return ids.size() == 1 ? ids.get(0) : null;
    }
    @Transactional
    public int updateFavorites(Integer userId, List<Integer> audioIds, boolean favorite) {
        if (userId == null || userId < 1 || audioIds == null || audioIds.isEmpty()
                || audioIds.stream().anyMatch(id -> id == null || id < 1)) {
            throw new IllegalArgumentException("请提供有效的用户 ID 和歌曲 ID");
        }

        int changedCount = 0;
        for (Integer audioId : audioIds.stream().distinct().sorted().toList()) {
            if (audioMapper.lockAudioForFavorite(audioId) == null) {
                throw new IllegalArgumentException("歌曲不存在，ID=" + audioId);
            }

            boolean alreadyFavorite = audioMapper.findFavoriteForUpdate(userId, audioId) != null;
            if (alreadyFavorite == favorite) {
                continue;
            }

            int changed = favorite
                    ? audioMapper.insertFavorite(userId, audioId)
                    : audioMapper.deleteFavorite(userId, audioId);
            if (changed != 1) {
                throw new IllegalStateException("更新收藏关系失败");
            }

            audioMapper.adjustFavoriteCount(audioId, favorite ? 1 : -1);
            changedCount++;
        }
        return changedCount;
    }
}
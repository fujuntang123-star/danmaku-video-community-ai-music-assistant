package com.ligg.service.music;

import com.ligg.mapper.music.UserPlaylistMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

/**
 * 执行已经通过用户确认的歌单操作。
 *
 * 本服务只接收后端确认流程传入的数据。
 * 待确认任务应先由 8080 后端校验用户和确认令牌，
 * 再调用本服务执行真实的歌单写入。
 */
@Service
public class PlaylistExecutionService {

    private final UserPlaylistMapper userPlaylistMapper;

    public PlaylistExecutionService(UserPlaylistMapper userPlaylistMapper) {
        this.userPlaylistMapper = userPlaylistMapper;
    }

    /**
     * 创建歌单并批量加入歌曲。
     *
     * 整个过程使用一个事务。
     * 创建歌单成功后，如果任意一首歌曲加入失败，
     * 整个事务会回滚，避免留下不完整歌单。
     */
    @Transactional
    public Integer createPlaylist(
            Integer userId,
            String playlistName,
            List<Integer> audioIds
    ) {
        if (userId == null || userId < 1) {
            throw new IllegalArgumentException("用户 ID 无效");
        }

        String name = playlistName == null
                ? ""
                : playlistName.trim();

        if (name.isEmpty() || name.length() > 80) {
            throw new IllegalArgumentException(
                    "歌单名称不能为空且不能超过 80 个字符"
            );
        }

        if (audioIds == null || audioIds.isEmpty()) {
            throw new IllegalArgumentException("至少需要一首歌曲");
        }

        // 去除重复歌曲，同时保留用户确认时的原始顺序。
        LinkedHashSet<Integer> uniqueAudioIds =
                new LinkedHashSet<>();

        for (Integer audioId : audioIds) {
            if (audioId == null || audioId < 1) {
                throw new IllegalArgumentException(
                        "歌曲 ID 必须是正整数"
                );
            }

            uniqueAudioIds.add(audioId);
        }

        if (uniqueAudioIds.isEmpty()) {
            throw new IllegalArgumentException("歌曲清单不能为空");
        }

        // 使用 Map 接收数据库生成的歌单 ID。
        Map<String, Object> playlist = new HashMap<>();
        playlist.put("userId", userId);
        playlist.put("name", name);

        if (userPlaylistMapper.insertPlaylist(playlist) != 1) {
            throw new IllegalStateException("创建歌单失败");
        }

        Object rawPlaylistId = playlist.get("id");
        if (!(rawPlaylistId instanceof Number)) {
            throw new IllegalStateException(
                    "创建歌单成功，但没有获得歌单 ID"
            );
        }

        Integer playlistId =
                ((Number) rawPlaylistId).intValue();

        int sortOrder = 0;

        for (Integer audioId : uniqueAudioIds) {
            if (userPlaylistMapper.insertSong(
                    playlistId,
                    audioId,
                    sortOrder++
            ) != 1) {
                throw new IllegalStateException(
                        "歌曲加入歌单失败"
                );
            }
        }

        return playlistId;
    }


    @Transactional
    public int addSongsToPlaylist(
            Integer userId,
            Integer playlistId,
            List<Integer> audioIds
    ) {
        if (userId == null || userId < 1 || playlistId == null || playlistId < 1) {
            throw new IllegalArgumentException("用户或歌单 ID 无效");
        }
        if (audioIds == null || audioIds.isEmpty()
                || audioIds.stream().anyMatch(id -> id == null || id < 1)) {
            throw new IllegalArgumentException("请提供有效的歌曲 ID");
        }

        if (userPlaylistMapper.lockOwnedPlaylist(playlistId, userId) == null) {
            throw new IllegalArgumentException("歌单不存在或无权操作");
        }

        LinkedHashSet<Integer> newSongIds = new LinkedHashSet<>(audioIds);
        newSongIds.removeAll(userPlaylistMapper.findSongIds(playlistId));
        if (newSongIds.isEmpty()) {
            return 0;
        }

        int sortOrder = userPlaylistMapper.nextSongOrder(playlistId);
        for (Integer audioId : newSongIds) {
            if (userPlaylistMapper.insertSong(playlistId, audioId, sortOrder++) != 1) {
                throw new IllegalStateException("歌曲加入歌单失败");
            }
        }
        return newSongIds.size();
    }

    @Transactional
    public int removeSongsFromPlaylist(
            Integer userId, Integer playlistId, List<Integer> audioIds
    ) {
        if (userId == null || userId < 1 || playlistId == null || playlistId < 1) {
            throw new IllegalArgumentException("用户或歌单 ID 无效");
        }
        if (audioIds == null || audioIds.isEmpty()
                || audioIds.stream().anyMatch(id -> id == null || id < 1)) {
            throw new IllegalArgumentException("请提供有效的歌曲 ID");
        }

        if (userPlaylistMapper.lockOwnedPlaylist(playlistId, userId) == null) {
            throw new IllegalArgumentException("歌单不存在或无权操作");
        }

        return userPlaylistMapper.deleteSongs(playlistId, audioIds);
    }

    @Transactional
    public boolean renamePlaylist(Integer userId, Integer playlistId, String playlistName) {
        if (userId == null || userId < 1 || playlistId == null || playlistId < 1) {
            throw new IllegalArgumentException("用户或歌单 ID 无效");
        }

        String name = playlistName == null ? "" : playlistName.strip();
        if (name.isBlank() || name.length() > 80) {
            throw new IllegalArgumentException("歌单名称不能为空且不能超过 80 个字符");
        }

        if (userPlaylistMapper.lockOwnedPlaylist(playlistId, userId) == null) {
            throw new IllegalArgumentException("歌单不存在或无权操作");
        }

        return userPlaylistMapper.renameOwnedPlaylist(playlistId, userId, name) == 1;
    }
    @Transactional
    public boolean deletePlaylist(Integer userId, Integer playlistId, String expectedName) {
        if (userId == null || userId < 1 || playlistId == null || playlistId < 1) {
            throw new IllegalArgumentException("用户或歌单 ID 无效");
        }
        if (expectedName == null || expectedName.isBlank() || expectedName.length() > 80) {
            throw new IllegalArgumentException("请提供有效的歌单名称");
        }

        return userPlaylistMapper.deleteOwnedPlaylist(playlistId, userId, expectedName) == 1;
    }
    public Integer resolveOwnedPlaylistId(Integer userId, String playlistName) {
        List<Integer> ids = userPlaylistMapper.findOwnedPlaylistIdsByName(userId, playlistName);
        return ids.size() == 1 ? ids.get(0) : null;
    }
    public Map<String, Integer> resolveAddTarget(
            Integer userId, String playlistName, String songName
    ) {
        List<Map<String, Integer>> matches =
                userPlaylistMapper.findAddTargets(userId, playlistName, songName);
        return matches.size() == 1 ? matches.get(0) : Map.of();
    }
}
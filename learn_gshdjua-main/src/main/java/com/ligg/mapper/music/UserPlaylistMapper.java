package com.ligg.mapper.music;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
// 提供歌单和歌单歌曲的数据库写入映射。
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Options;
import java.util.List;
import java.util.Map;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Update;
/**
 * 用户歌单只读查询。
 */
@Mapper
public interface UserPlaylistMapper {

    /**
     * 只查询指定用户自己的歌单，可选按名称筛选。
     * userId 必须由调用方从已验证的后端身份取得。
     */
    @Select("""
            SELECT
                p.id,
                p.name,
                COUNT(ps.id) AS songCount
            FROM user_playlist p
            LEFT JOIN playlist_song ps
                ON ps.playlist_id = p.id
            WHERE p.user_id = #{userId}
              AND (
                  #{query} IS NULL
                  OR #{query} = ''
                  OR p.name LIKE CONCAT('%', #{query}, '%')
              )
            GROUP BY p.id, p.name, p.update_time
            ORDER BY p.update_time DESC, p.id DESC
            LIMIT #{limit}
            """)
    List<Map<String, Object>> searchByUser(
            @Param("userId") Integer userId,
            @Param("query") String query,
            @Param("limit") Integer limit
    );

    /**
     * 为指定用户创建歌单，并将数据库生成的主键回填到 playlist.id。
     *
     * 调用方应当先由 8080 后端验证用户确认了对应任务，
     * 再通过受保护的内部执行接口调用本方法。
     */
    @Insert("""
        INSERT INTO user_playlist (user_id, name)
        VALUES (#{userId}, #{name})
        """)
    @Options(
            useGeneratedKeys = true,
            keyProperty = "id",
            keyColumn = "id"
    )
    int insertPlaylist(Map<String, Object> playlist);

    /**
     * 将一首歌曲加入指定歌单。
     *
     * playlistId 必须是刚创建或已确认属于当前用户的歌单 ID，
     * 唯一键会阻止同一歌曲被重复加入同一歌单。
     */
    @Insert("""
        INSERT INTO playlist_song (
            playlist_id,
            audio_id,
            sort_order
        )
        VALUES (
            #{playlistId},
            #{audioId},
            #{sortOrder}
        )
        """)
    int insertSong(
            @Param("playlistId") Integer playlistId,
            @Param("audioId") Integer audioId,
            @Param("sortOrder") Integer sortOrder
    );
    @Select("""
        SELECT id
        FROM user_playlist
        WHERE id = #{playlistId} AND user_id = #{userId}
        FOR UPDATE
        """)
    Integer lockOwnedPlaylist(
            @Param("playlistId") Integer playlistId,
            @Param("userId") Integer userId
    );

    @Select("""
        SELECT audio_id
        FROM playlist_song
        WHERE playlist_id = #{playlistId}
        """)
    List<Integer> findSongIds(@Param("playlistId") Integer playlistId);

    @Select("""
        SELECT COALESCE(MAX(sort_order), -1) + 1
        FROM playlist_song
        WHERE playlist_id = #{playlistId}
        """)
    int nextSongOrder(@Param("playlistId") Integer playlistId);

    @Select("""
    SELECT p.id AS playlistId, a.id AS audioId
    FROM user_playlist p
    CROSS JOIN audio a
    WHERE p.user_id = #{userId}
      AND CAST(p.name AS BINARY) = CAST(#{playlistName} AS BINARY)
      AND CAST(a.song_name AS BINARY) = CAST(#{songName} AS BINARY)
    LIMIT 2
    """)
    List<Map<String, Integer>> findAddTargets(
            @Param("userId") Integer userId,
            @Param("playlistName") String playlistName,
            @Param("songName") String songName
    );

    @Delete("""
    <script>
    DELETE FROM playlist_song
    WHERE playlist_id = #{playlistId}
      AND audio_id IN
      <foreach collection="audioIds" item="audioId" open="(" separator="," close=")">
          #{audioId}
      </foreach>
    </script>
    """)
    int deleteSongs(
            @Param("playlistId") Integer playlistId,
            @Param("audioIds") List<Integer> audioIds
    );

    @Delete("""
    DELETE FROM user_playlist
    WHERE id = #{playlistId}
      AND user_id = #{userId}
      AND CAST(name AS BINARY) = CAST(#{expectedName} AS BINARY)
    """)
    int deleteOwnedPlaylist(
            @Param("playlistId") Integer playlistId,
            @Param("userId") Integer userId,
            @Param("expectedName") String expectedName
    );

    @Update("""
    UPDATE user_playlist
    SET name = #{playlistName}
    WHERE id = #{playlistId}
      AND user_id = #{userId}
      AND CAST(name AS BINARY) <> CAST(#{playlistName} AS BINARY)
    """)
    int renameOwnedPlaylist(
            @Param("playlistId") Integer playlistId,
            @Param("userId") Integer userId,
            @Param("playlistName") String playlistName
    );

    @Select("""
    SELECT id
    FROM user_playlist
    WHERE user_id = #{userId}
      AND CAST(name AS BINARY) = CAST(#{playlistName} AS BINARY)
    LIMIT 2
    """)
    List<Integer> findOwnedPlaylistIdsByName(
            @Param("userId") Integer userId,
            @Param("playlistName") String playlistName
    );
}
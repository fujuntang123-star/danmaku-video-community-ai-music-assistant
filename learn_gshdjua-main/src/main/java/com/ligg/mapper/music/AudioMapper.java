package com.ligg.mapper.music;

import com.ligg.pojo.music.Audio;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Update;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import java.util.List;
import java.util.Map;

/**
 * 歌曲数据库访问接口。
 */
@Mapper
public interface AudioMapper {

    /**
     * 根据歌曲名、歌手、类型、出处或简介查询歌曲。
     */
    @Select("""
            SELECT
                id,
                audio_name,
                save_path,
                song_name,
                singer,
                genre,
                source,
                introduction,
                lyric_path,
                collect_count,
                upload_time,
                cover_path
            FROM audio
            WHERE song_name LIKE CONCAT('%', #{query}, '%')
               OR singer LIKE CONCAT('%', #{query}, '%')
               OR genre LIKE CONCAT('%', #{query}, '%')
               OR source LIKE CONCAT('%', #{query}, '%')
               OR introduction LIKE CONCAT('%', #{query}, '%')
            ORDER BY collect_count DESC, upload_time DESC
            LIMIT #{limit}
            """)
    List<Audio> search(
            @Param("query") String query,
            @Param("limit") Integer limit
    );

    @Select("""
            SELECT id, song_name, singer, genre, source, introduction
            FROM audio
            WHERE LOCATE(
                CAST(LOWER(#{query}) AS BINARY),
                CAST(LOWER(TRIM(source)) AS BINARY)
            ) > 0
            ORDER BY
                (CAST(LOWER(TRIM(source)) AS BINARY) = CAST(LOWER(#{query}) AS BINARY)) DESC,
                upload_time DESC, id DESC
            LIMIT #{limit}
            """)
    List<Audio> searchBySource(
            @Param("query") String query,
            @Param("limit") Integer limit
    );

    /**
     * 按歌曲 ID 查询单曲元数据，不查询音频和歌词存储路径。
     */
    @Select("""
            SELECT id, song_name, singer, genre, source, introduction
            FROM audio
            WHERE id = #{audioId}
            """)
    Audio findDetailById(@Param("audioId") Integer audioId);

    /**
     * 根据歌曲 ID 查询数据库中保存的音频相对地址。
     *
     * 该地址只供后端播放接口使用。后端会把它解析到配置的
     * music.storage.root 目录下，并校验最终文件仍位于该目录内。
     * 不要把本方法的结果直接返回给浏览器，避免泄露服务器文件路径。
     *
     * @param audioId 数据库中的歌曲 ID
     * @return 数据库保存的相对地址；歌曲不存在时返回 null
     */
    @Select("""
            SELECT save_path
            FROM audio
            WHERE id = #{audioId}
            """)
    String findAudioPathById(@Param("audioId") Integer audioId);
    /**
     * 按准确歌名查询单曲元数据。
     * 重名时优先返回收藏较多、上传较新的记录。
     */
    @Select("""
            SELECT id, song_name, singer, genre, source, introduction
            FROM audio
            WHERE song_name = #{songName}
            ORDER BY collect_count DESC, upload_time DESC
            LIMIT 1
            """)
    Audio findDetailByName(@Param("songName") String songName);


    @Select("""
        <script>
        SELECT id, song_name, singer, genre, source, introduction
        FROM audio
        <choose>
            <when test="field == 'song_name'">
                WHERE CAST(LOWER(TRIM(song_name)) AS BINARY) = CAST(LOWER(#{query}) AS BINARY)
            </when>
            <when test="field == 'singer'">
                WHERE LOCATE(CAST(LOWER(#{query}) AS BINARY),
                             CAST(LOWER(TRIM(singer)) AS BINARY)) > 0
            </when>
            <otherwise>
                WHERE 1 = 0
            </otherwise>
        </choose>
        ORDER BY upload_time DESC, id DESC
        LIMIT #{limit}
        </script>
        """)
    List<Audio> searchByEntity(
            @Param("query") String query,
            @Param("limit") Integer limit,
            @Param("field") String field
    );
    /**
     * 按歌曲收藏次数和上传时间查询热门歌曲。
     * 只返回歌曲基础资料，不返回音频文件和歌词路径。
     */
    List<Audio> findPopular(
            @Param("limit") Integer limit
    );
    @Select("""
        <script>
        SELECT a.id, a.song_name AS songName, a.singer, a.genre,
               a.source, COUNT(*) OVER () AS totalCount
        FROM audio a
        <where>
                                """ + AudioMapper.REQUIRED_GENRES_SQL + """
                    <if test="collectionCount != null">
                        AND COALESCE(a.collect_count, 0) = #{collectionCount}
                    </if>
                </where>
        ORDER BY a.upload_time DESC, a.id DESC
        LIMIT #{limit}
        </script>
        """)
    List<Map<String, Object>> findLibrarySongs(
            @Param("limit") Integer limit,
            @Param("genres") List<String> genres,
            @Param("collectionCount") Integer collectionCount
    );
    @Select("SELECT genre FROM audio ORDER BY upload_time DESC, id DESC")
    List<String> findLibraryGenres();

    String FAVORITE_FILTER_SQL = """
        FROM user_collect uc
        JOIN audio a ON a.id = uc.audio_id
        WHERE uc.user_id = #{userId}
          AND (
              #{query} IS NULL
              OR #{query} = ''
              OR a.song_name LIKE CONCAT('%', #{query}, '%')
              OR a.singer LIKE CONCAT('%', #{query}, '%')
              OR a.genre LIKE CONCAT('%', #{query}, '%')
              OR a.source LIKE CONCAT('%', #{query}, '%')
          )
        """;

    /**
     * 查询当前用户收藏的歌曲，可按歌名、歌手、类型或出处筛选。
     */
    @Select("""
        SELECT a.id, a.song_name, a.singer, a.genre, a.source, a.introduction
        """ + FAVORITE_FILTER_SQL + """
        ORDER BY uc.id DESC
        LIMIT #{limit}
        """)
    List<Audio> findFavoritesByUser(
            @Param("userId") Integer userId,
            @Param("query") String query,
            @Param("limit") Integer limit
    );

    @Select("""
        <script>
        SELECT a.id, a.song_name AS songName, a.singer, a.genre,
               a.source, a.introduction, COUNT(*) OVER () AS totalCount
        """ + FAVORITE_FILTER_SQL + AudioMapper.REQUIRED_GENRES_SQL + """
        ORDER BY uc.id DESC
        LIMIT #{limit}
        </script>
        """)
    List<Map<String, Object>> findFavoritesByGenres(
            @Param("userId") Integer userId,
            @Param("query") String query,
            @Param("limit") Integer limit,
            @Param("genres") List<String> genres
    );

    /**
     * 读取用户的收藏类型和播放类型偏好信号。
     * 收藏每首计 5 分；播放记录按实际播放次数计分。
     */
    @Select("""
        SELECT
            a.genre AS genre,
            5 AS preferenceScore
        FROM user_collect uc
        JOIN audio a ON a.id = uc.audio_id
        WHERE uc.user_id = #{userId}

        UNION ALL

        SELECT
            a.genre AS genre,
            SUM(p.play_count) AS preferenceScore
        FROM user_audio_play p
        JOIN audio a ON a.id = p.audio_id
        WHERE p.user_id = #{userId}
        GROUP BY a.genre
        """)
    List<Map<String, Object>> findUserPreferenceSignals(
            @Param("userId") Integer userId
    );
    String REQUIRED_GENRES_SQL = """
        <foreach collection="genres" item="genre">
            AND LOWER(a.genre) REGEXP CONCAT(
                '(^|[,，;；/|、])[[:space:]]*', #{genre}, '[[:space:]]*($|[,，;；/|、])'
            )
        </foreach>
        """;

    @Select("""
        <script>
        SELECT COUNT(DISTINCT a.id)
        FROM user_collect uc
        JOIN audio a ON a.id = uc.audio_id
        WHERE uc.user_id = #{userId}
        """ + REQUIRED_GENRES_SQL + """
        </script>
        """)
    int countCollectedSongs(
            @Param("userId") Integer userId,
            @Param("genres") List<String> genres
    );
    @Select("""
        <script>
        SELECT
            a.id,
            a.song_name,
            a.singer,
            a.genre,
            a.source,
            a.introduction,
            a.collect_count,
            a.upload_time
        FROM audio a
        WHERE NOT EXISTS (
            SELECT 1
            FROM user_collect uc
            WHERE uc.user_id = #{userId}
              AND uc.audio_id = a.id
        )
                <if test="excludedAudioId != null">
            AND a.id != #{excludedAudioId}
        </if>
        """ + REQUIRED_GENRES_SQL + """
        ORDER BY COALESCE(a.collect_count, 0) DESC,
                 a.upload_time DESC
        <if test="limit != null">
            LIMIT #{limit}
        </if>
        </script>
        """)
    List<Audio> findUncollectedCandidates(
            @Param("userId") Integer userId,
            @Param("limit") Integer limit,
            @Param("genres") List<String> genres,
            @Param("excludedAudioId") Integer excludedAudioId
    );
    /**
     * 记录用户当天播放该歌曲一次；同一天重复播放时累加次数。
     * userId 必须来自已认证的后端身份。
     */
    @Insert("""
        INSERT INTO user_audio_play (
            user_id,
            audio_id,
            play_date,
            play_count
        )
        VALUES (
            #{userId},
            #{audioId},
            CURDATE(),
            1
        )
        ON DUPLICATE KEY UPDATE
            play_count = play_count + 1
        """)
    int recordPlay(
            @Param("userId") Integer userId,
            @Param("audioId") Integer audioId
    );
    @Select("""
    SELECT id FROM audio
    WHERE CAST(song_name AS BINARY) = CAST(#{songName} AS BINARY)
    LIMIT 2
    """)
    List<Integer> findExactSongIds(@Param("songName") String songName);
    @Select("SELECT id FROM audio WHERE id = #{audioId} FOR UPDATE")
    Integer lockAudioForFavorite(@Param("audioId") Integer audioId);

    @Select("""
    SELECT id FROM user_collect
    WHERE user_id = #{userId} AND audio_id = #{audioId}
    FOR UPDATE
    """)
    Integer findFavoriteForUpdate(
            @Param("userId") Integer userId, @Param("audioId") Integer audioId
    );

    @Insert("INSERT INTO user_collect (user_id, audio_id) VALUES (#{userId}, #{audioId})")
    int insertFavorite(@Param("userId") Integer userId, @Param("audioId") Integer audioId);

    @Delete("DELETE FROM user_collect WHERE user_id = #{userId} AND audio_id = #{audioId}")
    int deleteFavorite(@Param("userId") Integer userId, @Param("audioId") Integer audioId);

    @Update("""
    UPDATE audio
    SET collect_count = GREATEST(0, COALESCE(collect_count, 0) + #{delta})
    WHERE id = #{audioId}
    """)
    void adjustFavoriteCount(@Param("audioId") Integer audioId, @Param("delta") int delta);
}
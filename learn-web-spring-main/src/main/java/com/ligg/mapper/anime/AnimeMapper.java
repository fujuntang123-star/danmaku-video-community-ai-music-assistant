package com.ligg.mapper.anime;

import com.ligg.pojo.Anime;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import com.ligg.pojo.AnimeEpisode;
import java.util.List;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Update;
import org.apache.ibatis.annotations.Delete;

/**
 * 番剧数据库访问接口。
 */
@Mapper
public interface AnimeMapper {

    /**
     * 查询推荐番剧，按 ID 倒序排列。
     * 显式将数据库 id 映射为 Java 属性 animeId。
     */
    @Select("""
            SELECT
                id AS animeId,
                title,
                description,
                cover_image,
                release_date,
                status,
                recommend,
                updated_at
            FROM anime
            WHERE recommend = #{recommend}
            ORDER BY id DESC
            """)
    List<Anime> Carousel(@Param("recommend") Integer recommend);


    /**
     * 查询全部番剧，按 ID 倒序排列。
     * 显式将 id 映射为 animeId，供前端选择番剧和管理剧集使用。
     */
    @Select("""
        SELECT
            id AS animeId,
            title,
            description,
            cover_image,
            release_date,
            status,
            recommend,
            updated_at
        FROM anime
        ORDER BY id DESC
        """)
    List<Anime> list();

    /**
     * 保存番剧资料，具体 SQL 写在对应的 Mapper XML 中。
     */
    void publishAnime(Anime anime);


    /**
     * 查询一部番剧的基本资料。
     * 使用别名，将数据库字段对应到 Java 属性。
     */
    @Select("""
        SELECT
            id AS animeId,
            title,
            description,
            cover_image AS coverImage,
            release_date AS releaseDate,
            status
        FROM anime
        WHERE id = #{animeId}
        """)
    Anime findAnimeById(@Param("animeId") Long animeId);

    /**
     * 查询指定番剧的全部剧集。
     * 按集数排列，让前端依次展示第1集、第2集……
     */
    @Select("""
        SELECT
            id AS episodeId,
            anime_id AS animeId,
            title AS episodeTitle,
            image AS episodeImage,
            url AS episodeVideo,
            release_date AS airDate,
            duration,
            episode_number AS episodeNumber
        FROM anime_episode
        WHERE anime_id = #{animeId}
        ORDER BY episode_number, id
        """)
    List<AnimeEpisode> findEpisodeById(@Param("animeId") Long animeId);

    /**
     * 保存一集番剧。
     * 图片和视频文件已经上传，这里只保存它们的访问地址。
     */
    @Insert("""
        INSERT INTO anime_episode (
            anime_id,
            title,
            duration,
            episode_number,
            image,
            url,
            release_date
        )
        VALUES (
            #{animeId},
            #{episodeTitle},
            #{duration},
            #{episodeNumber},
            #{episodeImage},
            #{episodeVideo},
            #{airDate}
        )
        """)
    void publishEpisode(AnimeEpisode episode);


    /**
     * 更新番剧基本资料。
     * 更新字段与原项目保持一致。
     */
    @Update("""
        UPDATE anime
        SET
            title = #{title},
            cover_image = #{coverImage},
            status = #{status},
            description = #{description},
            release_date = #{releaseDate},
            updated_at = NOW()
        WHERE id = #{animeId}
        """)
    void update(Anime anime);

    /**
     * 根据主键删除一部番剧。
     *
     * @return 实际删除的番剧记录数
     */
    @Delete("DELETE FROM anime WHERE id = #{animeId}")
    int delete(@Param("animeId") Long animeId);


    /**
     * 检查文件地址是否仍被数据库中的其他内容引用。
     */
    @Select("""
    SELECT
        (SELECT COUNT(*) FROM `user` WHERE user_pic = #{url}) +
        (SELECT COUNT(*) FROM video
            WHERE cover = #{url} OR video_url = #{url}) +
        (SELECT COUNT(*) FROM anime WHERE cover_image = #{url}) +
        (SELECT COUNT(*) FROM anime_episode
            WHERE image = #{url} OR url = #{url}) +
        (SELECT COUNT(*) FROM article WHERE cover_img = #{url})
    """)
    int countFileReferences(@Param("url") String url);


    /**
     * 查询某番剧下指定剧集的旧资料。
     * 只取更新和清理旧文件需要的列。
     */
    @Select("""
    SELECT
        id AS episodeId,
        anime_id AS animeId,
        episode_number AS episodeNumber,
        image AS episodeImage,
        url AS episodeVideo
    FROM anime_episode
    WHERE id = #{episodeId}
      AND anime_id = #{animeId}
    """)
    AnimeEpisode findEpisodeForUpdate(
            @Param("animeId") Long animeId,
            @Param("episodeId") Long episodeId
    );

    /**
     * 检查同一番剧是否已有其他剧集占用了这个集数。
     */
    @Select("""
    SELECT COUNT(*)
    FROM anime_episode
    WHERE anime_id = #{animeId}
      AND episode_number = #{episodeNumber}
      AND id <> #{episodeId}
    """)
    int countEpisodeNumber(
            @Param("animeId") Long animeId,
            @Param("episodeId") Long episodeId,
            @Param("episodeNumber") Integer episodeNumber
    );

    /**
     * 更新剧集资料，但保留表单没有编辑的时长和上映日期。
     */
    @Update("""
    UPDATE anime_episode
    SET
        episode_number = #{episodeNumber},
        title = #{episodeTitle},
        image = #{episodeImage},
        url = #{episodeVideo},
        updated_at = NOW()
    WHERE id = #{episodeId}
      AND anime_id = #{animeId}
    """)
    int updateEpisode(AnimeEpisode episode);


    /**
     * 只删除属于指定番剧的剧集，避免编号匹配错误。
     */
    @Delete("""
    DELETE FROM anime_episode
    WHERE id = #{episodeId}
      AND anime_id = #{animeId}
    """)
    int deleteEpisode(
            @Param("animeId") Long animeId,
            @Param("episodeId") Long episodeId
    );
}
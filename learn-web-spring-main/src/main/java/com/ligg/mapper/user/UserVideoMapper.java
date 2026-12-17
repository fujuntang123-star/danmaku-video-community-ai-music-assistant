package com.ligg.mapper.user;

import com.ligg.pojo.Video;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Insert;
import java.util.List;
import org.apache.ibatis.annotations.Delete;
/**
 * 用户视频管理的数据库访问接口。
 */
@Mapper
public interface UserVideoMapper {

    /**
     * 查询当前用户发布的视频，按更新时间倒序排列。
     * 分页由 PageHelper 处理。
     *
     * 分类和状态参数沿用原项目，当前 SQL 尚未实现对应筛选。
     */
    @Select("""
            SELECT *
            FROM video
            WHERE user_id = #{userId}
            ORDER BY update_time DESC, id DESC
            """)
    List<Video> list(
            @Param("userId") Long userId,
            @Param("categoryId") Integer categoryId,
            @Param("state") String state
    );

    /**
     * 保存视频资料。
     * ID 由数据库生成，创建和更新时间使用数据库当前时间。
     */
    @Insert("""
        INSERT INTO video (
            title,
            cover,
            user_id,
            content,
            video_url,
            create_time,
            update_time
        )
        VALUES (
            #{title},
            #{cover},
            #{userId},
            #{content},
            #{videoUrl},
            NOW(),
            NOW()
        )
        """)
    void add(Video video);

    /**
     * 根据视频 ID 查询原始记录，用于检查发布者身份。
     */
    @Select("SELECT * FROM video WHERE id = #{id}")
    Video findById(Video video);

    /**
     * 更新视频资料。
     * 动态 SQL 写在 UserVideoMapper.xml 中。
     */
    void update(Video video);


    /**
     * 查询并锁定视频记录，同时保留删除后清理文件所需的地址。
     */
    @Select("""
        SELECT id, user_id, cover, video_url
        FROM video
        WHERE id = #{id}
        FOR UPDATE
        """)
    Video findByIdForUpdate(@Param("id") Long id);

    /**
     * 删除视频下的全部评论，包括回复。
     * 先删除这些记录，避免评论表外键阻止删除视频。
     */
    @Delete("DELETE FROM comments WHERE video_id = #{videoId}")
    int deleteCommentsByVideoId(@Param("videoId") Long videoId);

    /**
     * 删除视频下的全部弹幕。
     */
    @Delete("DELETE FROM barrage WHERE video_id = #{videoId}")
    int deleteBarrageByVideoId(@Param("videoId") Long videoId);

    /**
     * 删除当前用户的视频。
     * 返回受影响的行数，用于确认视频是否真正删除。
     */
    @Delete("""
        DELETE FROM video
        WHERE id = #{id}
          AND user_id = #{userId}
        """)
    int delete(
            @Param("id") Long id,
            @Param("userId") Long userId
    );
}
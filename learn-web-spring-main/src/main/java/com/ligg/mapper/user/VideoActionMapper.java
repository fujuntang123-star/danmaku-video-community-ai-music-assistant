package com.ligg.mapper.user;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import com.ligg.pojo.Video;
import java.util.List;
/**
 * 视频点赞、收藏等操作记录的数据库访问接口。
 * 对应数据库中的 video_action 表。
 */
@Mapper
public interface VideoActionMapper {

    /**
     * 查询当前用户是否对指定视频执行过某种操作。
     * 返回 0 表示没有记录，返回大于 0 表示已有记录。
     */
    @Select("""
        SELECT COUNT(*)
        FROM video_action
        WHERE video_id = #{videoId}
          AND user_id = #{userId}
          AND action_type = #{actionType}
        """)
    Long countUserAction(
            @Param("videoId") Long videoId,
            @Param("userId") Long userId,
            @Param("actionType") String actionType
    );

    /**
     * 统计指定视频的某种操作总数，例如点赞数。
     */
    @Select("""
        SELECT COUNT(*)
        FROM video_action
        WHERE video_id = #{videoId}
          AND action_type = #{actionType}
        """)
    Long countVideoAction(
            @Param("videoId") Long videoId,
            @Param("actionType") String actionType
    );

    /**
     * 查询指定用户收藏的视频，按收藏时间倒序排列。
     * userId 由后端从当前登录凭证中取得。
     */
    @Select("""
    SELECT v.*
    FROM video_action va
    INNER JOIN video v
        ON v.id = va.video_id
    WHERE va.user_id = #{userId}
      AND va.action_type = 'favorite'
    ORDER BY va.create_time DESC, va.video_id DESC
    """)
    List<Video> listFavoriteVideos(
            @Param("userId") Long userId
    );
    /**
     * 新增一条操作记录。
     * create_time 使用数据库表中定义的默认当前时间。
     */
    @Insert("""
        INSERT INTO video_action (
            video_id,
            user_id,
            action_type
        )
        VALUES (
            #{videoId},
            #{userId},
            #{actionType}
        )
        """)
    int addAction(
            @Param("videoId") Long videoId,
            @Param("userId") Long userId,
            @Param("actionType") String actionType
    );

    /**
     * 为视频投币；数据库唯一索引使重复投币不会新增第二条记录。
     */
    @Insert("""
        INSERT IGNORE INTO video_action (
            video_id,
            user_id,
            action_type
        )
        VALUES (
            #{videoId},
            #{userId},
            'coin'
        )
        """)
    int addCoinAction(
            @Param("videoId") Long videoId,
            @Param("userId") Long userId
    );

    /**
     * 删除当前用户对指定视频的某种操作记录。
     */
    @Delete("""
        DELETE FROM video_action
        WHERE video_id = #{videoId}
          AND user_id = #{userId}
          AND action_type = #{actionType}
        """)
    int deleteAction(
            @Param("videoId") Long videoId,
            @Param("userId") Long userId,
            @Param("actionType") String actionType
    );
}

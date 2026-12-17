package com.ligg.mapper;

import com.ligg.pojo.Comments;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Insert;
import java.util.List;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
/**
 * 评论数据库访问接口。
 */
@Mapper
public interface CommentsMapper {

    /**
     * 根据视频 ID 查询评论和评论者资料。
     * SQL 在 CommentsMapper.xml 中实现。
     */
    List<Comments> findCommentsByVideoId(Integer id);

    /**
     * 新增评论。
     * 评论 ID 由数据库自动生成，创建和更新时间使用数据库当前时间。
     */
    @Insert("""
        INSERT INTO comments (
            video_id,
            user_id,
            content,
            create_time,
            update_time,
            parent_id,
            status,
            like_count
        )
        VALUES (
            #{videoId},
            #{userId},
            #{content},
            NOW(),
            NOW(),
            #{parentId},
            #{status},
            #{likeCount}
        )
        """)
    void publish(Comments comments);


    /**
     * 根据评论 ID 查询原评论。
     * 用于校验回复目标以及所属视频。
     */
    @Select("""
        SELECT id, video_id, parent_id, status
        FROM comments
        WHERE id = #{id}
        """)
    Comments findById(@Param("id") Long id);
}
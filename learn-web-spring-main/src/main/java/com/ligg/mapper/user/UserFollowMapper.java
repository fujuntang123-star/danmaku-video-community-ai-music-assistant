package com.ligg.mapper.user;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;
import com.ligg.pojo.user.UserFollow;
import java.util.List;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Delete;
import com.ligg.pojo.user.UserFollowData;
/**
 * 用户关注关系的数据库访问接口。
 * 当前先添加用户信息接口需要的统计方法。
 */
@Mapper
public interface UserFollowMapper {

    /**
     * 统计该用户关注了多少人。
     * user_id 是发起关注的用户。
     */
    @Select("select count(id) from user_follow where user_id = #{id}")
    int followCount(Long id);

    /**
     * 统计该用户有多少粉丝。
     * follow_user_id 是被关注的用户。
     */
    @Select("select count(id) from user_follow where follow_user_id = #{id}")
    int fansCount(Long id);

    /**
     * 查询该用户关注了哪些用户。
     */
    @Select(
            "select id,user_id,follow_user_id,create_time "
                    + "from user_follow where user_id=#{id}"
    )
    List<UserFollow> followList(Long id);

    /**
     * 查询该用户发布的视频数量。
     */
    @Select("select count(id) from video where user_id=#{id}")
    int videoCount(Long id);

    /**
     * 查询两个用户之间的关注关系。
     * user_id 是发起关注的人，follow_user_id 是被关注的人。
     */
    @Select("""
        SELECT id, user_id, follow_user_id, create_time
        FROM user_follow
        WHERE user_id = #{userId}
          AND follow_user_id = #{id}
        """)
    List<UserFollow> list(
            @Param("userId") Long userId,
            @Param("id") Long id
    );


    /**
     * 新增关注记录。
     * userId 是关注者，id 是被关注者。
     */
    @Insert("""
        INSERT INTO user_follow (
            user_id, follow_user_id, create_time
        )
        VALUES (
            #{userId}, #{id}, NOW()
        )
        """)
    void userFollow(
            @Param("userId") Long userId,
            @Param("id") Long id
    );

    /**
     * 删除当前用户对指定用户的关注。
     * 必须同时限制双方 ID，避免删除其他用户的关注记录。
     */
    @Delete("""
        DELETE FROM user_follow
        WHERE user_id = #{userId}
          AND follow_user_id = #{id}
        """)
    void userUnFollow(
            @Param("userId") Long userId,
            @Param("id") Long id
    );

    /**
     * 判断目标用户是否存在。
     * 方法名沿用原项目，实际根据用户 ID 查询。
     */
    @Select("SELECT COUNT(id) FROM user WHERE id = #{id}")
    int findByUsername(@Param("id") Long id);


    /**
     * 查询指定用户的关注列表及被关注者资料。
     * SQL 在 UserFollowMapper.xml 中编写。
     */
    List<UserFollowData> getUserFollow(@Param("id") Long id);
}
package com.ligg.mapper;

import com.ligg.pojo.Video;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 视频数据库访问接口。
 */
@Mapper
public interface VideoMapper {

    /**
     * 根据发布者 ID 查询其视频。
     * 查询字段沿用原项目。
     */
    @Select(
            "select id,title,cover,content,video_url,create_time "
                    + "from video where user_id=#{userId}"
    )
    List<Video> findVideoByUserId(Long userId);

    /**
     * 查询单个视频，并关联查询发布者信息。
     * SQL 在 VideoMapper.xml 中实现。
     */
    Video findById(Long id);

    /**
     * 查询视频列表及发布者信息。
     * SQL 在 VideoMapper.xml 中实现。
     */
    List<Video> list();
}
package com.ligg.mapper;

import com.ligg.pojo.Barrage;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 弹幕数据库访问接口。
 */
@Mapper
public interface BarrageMapper {

    /**
     * 查询指定视频的弹幕。
     * 数据库 content 对应 Java 的 text。
     * time_point 保存的是秒数字符串，查询时转换为数值。
     */
    @Select("""
            SELECT
                id,
                video_id,
                user_id,
                content AS text,
                color,
                CAST(time_point AS DECIMAL(20, 6)) AS time,
                create_time
            FROM barrage
            WHERE video_id = #{videoId}
            ORDER BY CAST(time_point AS DECIMAL(20, 6)), id
            """)
    List<Barrage> getBarrage(@Param("videoId") Integer videoId);

    /**
     * 保存弹幕。
     * 左侧是实际数据库列名，参数使用 Java 对象的属性名。
     */
    @Insert("""
            INSERT INTO barrage (
                video_id,
                user_id,
                content,
                color,
                time_point,
                create_time
            )
            VALUES (
                #{videoId},
                #{userId},
                #{text},
                #{color},
                #{time},
                NOW()
            )
            """)
    void sendBarrage(Barrage barrage);
}
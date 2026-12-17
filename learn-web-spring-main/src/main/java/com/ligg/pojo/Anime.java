package com.ligg.pojo;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 番剧资料，对应 anime 表。
 * 字段沿用原项目。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class Anime {

    // 番剧 ID，对应数据库中的 id
    private Long animeId;

    // 番剧标题
    private String title;

    // 番剧简介
    private String description;

    // 封面地址，对应 cover_image
    private String coverImage;

    // 首播日期
    private LocalDate releaseDate;

    // ongoing：连载中，completed：已完结，hiatus：暂停
    private String status;

    // 推荐标记：1 表示推荐，轮播接口只查询推荐番剧
    private Integer recommend;

    // 最后更新时间
    private LocalDateTime updatedAt;
}
package com.ligg.dto;

import com.ligg.pojo.AnimeEpisode;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.util.List;

/**
 * 番剧详情响应。
 * 将番剧基本资料和剧集列表组合起来，一次返回给前端。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class AnimeDto {

    // 番剧编号
    private Long animeId;

    // 番剧标题
    private String title;

    // 番剧封面
    private String coverImage;

    // 番剧简介
    private String description;

    // 首播日期
    private LocalDate releaseDate;

    // 番剧状态
    private String status;

    // 该番剧的全部剧集
    private List<AnimeEpisode> episodes;
}
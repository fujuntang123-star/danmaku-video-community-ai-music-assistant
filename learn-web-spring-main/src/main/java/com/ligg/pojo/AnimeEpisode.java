package com.ligg.pojo;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Date;

/**
 * 番剧中的一集，对应 anime_episode 表。
 * 字段和类型沿用原项目。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class AnimeEpisode {

    // 剧集主键，对应数据库 id
    private Long episodeId;

    // 所属番剧，对应 anime_id
    private Long animeId;

    // 本集标题，对应 title
    private String episodeTitle;

    // 上映时间，对应 release_date
    private Date airDate;

    // 时长，前端按分钟展示
    private Integer duration;

    // 第几集，对应 episode_number
    private Integer episodeNumber;

    // 本集封面地址，对应 image
    private String episodeImage;

    // 本集播放地址，对应 url
    private String episodeVideo;
}
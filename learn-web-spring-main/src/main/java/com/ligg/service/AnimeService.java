package com.ligg.service;

import com.ligg.pojo.Anime;
import com.ligg.dto.AnimeDto;
import java.util.List;
import com.ligg.pojo.PageBean;

import com.ligg.pojo.AnimeEpisode;
import com.ligg.pojo.Result;
/**
 * 番剧业务接口。
 * 后续在这里继续增加番剧管理方法。
 */
public interface AnimeService {

    /**
     * 查询推荐番剧轮播列表。
     */
    List<Anime> Carousel();

    /**
     * 分页查询番剧列表。
     */
    PageBean<Anime> list(Integer pageNum, Integer pageSize);

    /**
     * 创建番剧。
     *
     * @return 失败时返回提示信息，成功时返回 null
     */
    String publishAnime(Anime anime);


    /**
     * 查询番剧基本资料及其剧集列表。
     */
    AnimeDto findEpisode(Long animeId);
    /**
     * 校验管理员权限和剧集资料，然后保存剧集。
     */
    Result<String> publishEpisode(AnimeEpisode episode);


    /**
     * 检查管理员权限并修改番剧资料。
     */
    Result<String> update(Long animeId, Anime anime);

    /**
     * 检查管理员权限并删除番剧。
     */
    Result<String> delete(Long animeId);

    /**
     * 校验管理员权限和剧集资料，然后更新指定剧集。
     */
    Result<String> updateEpisode(
            Long animeId,
            Long episodeId,
            AnimeEpisode episode
    );

    /**
     * 删除剧集并清理不再被引用的云文件。
     */
    Result<String> deleteEpisode(Long animeId, Long episodeId);
}
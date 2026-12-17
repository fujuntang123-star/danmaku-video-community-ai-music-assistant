package com.ligg.controller.anime;

import com.ligg.dto.AnimeDto;
import com.ligg.pojo.Result;
import com.ligg.service.AnimeService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;
import com.ligg.pojo.AnimeEpisode;

/**
 * 番剧详情与剧集接口。
 */
@RestController
@RequestMapping("/anime/episode")
public class AnimeEpisodeController {

    @Autowired
    private AnimeService animeService;

    /**
     * 根据番剧编号查询基本资料和全部剧集。
     */
    @GetMapping("/{animeId}")
    public Result<AnimeDto> findById(
            @PathVariable("animeId") Long animeId) {

        if (animeId <= 0) {
            return Result.error("番剧编号必须大于0");
        }

        AnimeDto detail = animeService.findEpisode(animeId);

        // 查询不到番剧时，明确返回业务提示
        if (detail == null) {
            return Result.error("番剧不存在");
        }

        return Result.success(detail);
    }


    /**
     * 为指定番剧添加一集。
     * 请求体中的视频和封面字段，保存的是上传接口返回的地址。
     */
    @PostMapping("/{animeId}")
    public Result<String> publishEpisode(
            @PathVariable("animeId") Long animeId,
            @RequestBody AnimeEpisode episode) {

        if (animeId <= 0) {
            return Result.error("番剧编号必须大于0");
        }

        // 以路径中的番剧编号为准，确定这集属于哪部番剧
        episode.setAnimeId(animeId);

        return animeService.publishEpisode(episode);
    }

    /**
     * 修改指定番剧中的一集。
     */
    @PutMapping("/{animeId}/{episodeId}")
    public Result<String> updateEpisode(
            @PathVariable("animeId") Long animeId,
            @PathVariable("episodeId") Long episodeId,
            @RequestBody AnimeEpisode episode) {

        if (animeId <= 0 || episodeId <= 0) {
            return Result.error("番剧编号和剧集编号必须大于0");
        }

        // 路径编号为准，避免请求体把这集关联到别的番剧
        episode.setAnimeId(animeId);
        episode.setEpisodeId(episodeId);

        return animeService.updateEpisode(animeId, episodeId, episode);
    }


    /**
     * 删除指定番剧中的一集。
     */
    @DeleteMapping("/{animeId}/{episodeId}")
    public Result<String> deleteEpisode(
            @PathVariable("animeId") Long animeId,
            @PathVariable("episodeId") Long episodeId) {

        if (animeId <= 0 || episodeId <= 0) {
            return Result.error("番剧编号和剧集编号必须大于0");
        }

        return animeService.deleteEpisode(animeId, episodeId);
    }
}
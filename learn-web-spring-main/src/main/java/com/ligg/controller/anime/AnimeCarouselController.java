package com.ligg.controller.anime;

import com.ligg.pojo.Anime;
import com.ligg.pojo.Result;
import com.ligg.service.AnimeService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 番剧推荐轮播接口。
 */
@RestController
public class AnimeCarouselController {

    @Autowired
    private AnimeService animeService;

    /**
     * 获取推荐番剧，供番剧页面顶部轮播使用。
     * 路径和方法名沿用原项目。
     */
    @GetMapping("/Carousel")
    public Result<List<Anime>> Carousel() {
        return Result.success(animeService.Carousel());
    }
}
package com.ligg.controller;

import com.ligg.pojo.Result;
import com.ligg.pojo.Video;
import com.ligg.service.VideoService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import java.util.List;


/**
 * 视频查询接口。
 */
@RestController
@RequestMapping("/video")
public class VideoController {

    @Autowired
    private VideoService videoService;

    /**
     * 根据视频 ID 获取详情。
     */
    @GetMapping("/videoInfo")
    public Result<Video> videoInfo(
            @RequestParam("id") Long id
    ) {
        if (id <= 0) {
            return Result.error("视频ID不正确");
        }

        Video video = videoService.findById(id);

        // 比原项目补充不存在时的明确提示
        if (video == null) {
            return Result.error("视频不存在或已被删除");
        }

        return Result.success(video);
    }

    /**
     * 获取首页及相关推荐使用的视频列表。
     */
    @GetMapping
    public Result<List<Video>> list() {
        List<Video> videos = videoService.list();

        return Result.success(videos);
    }
}
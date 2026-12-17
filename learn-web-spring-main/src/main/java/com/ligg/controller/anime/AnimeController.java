package com.ligg.controller.anime;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import com.ligg.pojo.Anime;
import com.ligg.pojo.PageBean;
import com.ligg.pojo.Result;
import com.ligg.service.AnimeService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;

import org.springframework.web.bind.annotation.DeleteMapping;

/**
 * 番剧管理接口。
 */
@RestController
@RequestMapping("/anime")
public class AnimeController {

    @Autowired
    private AnimeService animeService;

    /**
     * 分页获取数据库中的番剧。
     * 前端管理员页面使用这个接口展示管理列表。
     */
    @GetMapping
    public Result<PageBean<Anime>> list(
            @RequestParam(value = "pageNum", defaultValue = "1")
            Integer pageNum,

            @RequestParam(value = "pageSize", defaultValue = "12")
            Integer pageSize
    ) {
        if (pageNum < 1) {
            return Result.error("页码必须大于0");
        }

        if (pageSize < 1 || pageSize > 100) {
            return Result.error("每页条数必须在1到100之间");
        }

        return Result.success(
                animeService.list(pageNum, pageSize)
        );
    }

    /**
     * 创建番剧。
     * 请求体接收前端表单填写的番剧资料。
     */
    @PostMapping
    public Result<String> publishAnime(@RequestBody Anime anime) {
        // 沿用原项目约定：返回错误信息表示失败，返回 null 表示成功
        String errorMessage = animeService.publishAnime(anime);

        if (errorMessage != null) {
            return Result.error(errorMessage);
        }

        return Result.success();
    }

    /**
     * 修改指定番剧的基本资料。
     */
    @PutMapping("/{animeId}")
    public Result<String> update(
            @PathVariable("animeId") Long animeId,
            @RequestBody Anime anime) {

        if (animeId <= 0) {
            return Result.error("番剧编号必须大于0");
        }

        // 将路径中的编号和请求体中的资料交给业务层
        return animeService.update(animeId, anime);
    }

    /**
     * 删除指定番剧。
     */
    @DeleteMapping("/{animeId}")
    public Result<String> delete(
            @PathVariable("animeId") Long animeId) {

        if (animeId <= 0) {
            return Result.error("番剧编号必须大于0");
        }

        // 删除前的权限检查交给业务层处理
        return animeService.delete(animeId);
    }
}
package com.ligg.controller;
import com.ligg.pojo.Anime;
import com.ligg.pojo.PageBean;
import com.ligg.pojo.Result;
import com.ligg.pojo.Video;
import com.ligg.service.SearchService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import com.ligg.dto.SearchUserDto;

/**
 * 视频搜索接口。
 */
@RestController
@RequestMapping("/search")
public class SearchController {

    @Autowired
    private SearchService searchService;

    /**
     * 根据标题关键词分页搜索视频。
     * 搜索公开的视频，不要求用户登录。
     */
    @GetMapping
    public Result<PageBean<Video>> search(
            @RequestParam("keyword") String keyword,

            @RequestParam(value = "pageNum", defaultValue = "1")
            Integer pageNum,

            @RequestParam(value = "pageSize", defaultValue = "20")
            Integer pageSize
    ) {
        if (keyword.isBlank()) {
            return Result.error("请输入搜索关键词");
        }

        if (pageNum < 1) {
            return Result.error("页码必须大于0");
        }

        if (pageSize < 1 || pageSize > 100) {
            return Result.error("每页条数必须在1到100之间");
        }

        // 去掉关键词首尾空白，再执行业务查询
        PageBean<Video> page = searchService.search(
                keyword.trim(),
                pageNum,
                pageSize
        );

        return Result.success(page);
    }

    /**
     * 根据用户名或昵称分页搜索用户。
     * 用户公开资料搜索不要求登录。
     */
    @GetMapping("/user")
    public Result<PageBean<SearchUserDto>> searchUsers(
            @RequestParam("keyword") String keyword,
            @RequestParam(value = "pageNum", defaultValue = "1")
            Integer pageNum,

            @RequestParam(value = "pageSize", defaultValue = "20")
            Integer pageSize
    ) {
        if (keyword.isBlank()) {
            return Result.error("请输入搜索关键词");
        }

        if (pageNum < 1) {
            return Result.error("页码必须大于0");
        }

        if (pageSize < 1 || pageSize > 100) {
            return Result.error("每页条数必须在1到100之间");
        }

        PageBean<SearchUserDto> page = searchService.searchUsers(
                keyword.trim(),
                pageNum,
                pageSize
        );

        return Result.success(page);
    }


    /**
     * 根据番剧标题分页搜索番剧。
     * 番剧搜索不要求用户登录。
     */
    @GetMapping("/anime")
    public Result<PageBean<Anime>> searchAnime(
            @RequestParam("keyword") String keyword,

            @RequestParam(value = "pageNum", defaultValue = "1")
            Integer pageNum,

            @RequestParam(value = "pageSize", defaultValue = "20")
            Integer pageSize
    ) {
        if (keyword.isBlank()) {
            return Result.error("请输入搜索关键词");
        }

        if (pageNum < 1) {
            return Result.error("页码必须大于0");
        }

        if (pageSize < 1 || pageSize > 100) {
            return Result.error("每页条数必须在1到100之间");
        }

        PageBean<Anime> page = searchService.searchAnime(
                keyword.trim(),
                pageNum,
                pageSize
        );

        return Result.success(page);
    }
}
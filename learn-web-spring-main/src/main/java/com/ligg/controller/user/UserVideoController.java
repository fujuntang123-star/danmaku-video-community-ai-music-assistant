package com.ligg.controller.user;

import com.ligg.pojo.PageBean;
import com.ligg.pojo.Result;
import com.ligg.pojo.Video;
import com.ligg.service.User.UserVideoService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import com.ligg.service.User.VideoActionService;
import org.springframework.web.bind.annotation.PathVariable;
import java.util.List;
/**
 * 当前登录用户的视频管理接口。
 */
@RestController
@RequestMapping("/user/video")
public class UserVideoController {

    @Autowired
    private UserVideoService userVideoService;

    @Autowired
    private VideoActionService videoActionService;
    /**
     * 分页查询当前用户发布的视频。
     * 分类和状态参数保留原项目的接口形式。
     */
    @GetMapping
    public Result<PageBean<Video>> list(
            @RequestParam(value = "pageNum", defaultValue = "1")
            Integer pageNum,

            @RequestParam(value = "pageSize", defaultValue = "5")
            Integer pageSize,

            @RequestParam(value = "categoryId", required = false)
            Integer categoryId,

            @RequestParam(value = "state", required = false)
            String state
    ) {
        if (pageNum < 1) {
            return Result.error("页码必须大于0");
        }

        if (pageSize < 1 || pageSize > 100) {
            return Result.error("每页条数必须在1到100之间");
        }

        PageBean<Video> page = userVideoService.list(
                pageNum,
                pageSize,
                categoryId,
                state
        );

        return Result.success(page);
    }


    /**
     * 发布视频。
     * 接收上传完成后的文件地址及文字资料。
     */
    @PostMapping
    public Result<String> add(
            @RequestBody @Validated(Video.Add.class) Video video
    ) {
        userVideoService.add(video);

        return Result.success();
    }

    /**
     * 修改视频资料。
     * Update 分组会检查视频 ID，以及标题、封面等已有规则。
     */
    @PutMapping
    public Result<String> update(
            @RequestBody @Validated(Video.Update.class) Video video
    ) {
        if (video.getId() <= 0) {
            return Result.error("视频ID不正确");
        }

        // 必须检查所有权，不能只依靠前端隐藏编辑按钮
        if (!userVideoService.listByUserId(video)) {
            return Result.error("视频不存在或您没有权限编辑");
        }

        userVideoService.update(video);

        return Result.success();
    }

    /**
     * 删除当前用户发布的视频。
     * 前端通过 URL 查询参数传递视频 ID。
     */
    @DeleteMapping
    public Result<String> delete(@RequestParam("id") Long id) {
        if (id <= 0) {
            return Result.error("视频ID不正确");
        }

        String message = userVideoService.delete(id);

        // null 表示删除成功，否则返回具体失败原因
        if (message == null) {
            return Result.success();
        }

        return Result.error(message);
    }

    /**
     * 查询当前登录用户对指定视频的点赞或收藏状态。
     */
    @GetMapping("/{videoId}/doAction")
    public Result<Boolean> getActionStatus(
            @PathVariable("videoId") Long videoId,
            @RequestParam("action") String actionType
    ) {
        return videoActionService.getActionStatus(videoId, actionType);
    }

    /**
     * 切换当前登录用户对指定视频的点赞或收藏状态。
     */
    @PutMapping("/{videoId}/doAction")
    public Result<String> toggleAction(
            @PathVariable("videoId") Long videoId,
            @RequestParam("action") String actionType
    ) {
        return videoActionService.toggleAction(videoId, actionType);
    }

    /**
     * 为视频投一枚币；每个登录用户对同一视频限投一次。
     */
    @PostMapping("/{videoId}/coin")
    public Result<Boolean> coinVideo(
            @PathVariable("videoId") Long videoId
    ) {
        return videoActionService.coinVideo(videoId);
    }

    /**
     * 查询当前登录用户收藏的视频。
     */
    @GetMapping("/favorites")
    public Result<List<Video>> listFavorites() {
        return videoActionService.listFavoriteVideos();
    }

}

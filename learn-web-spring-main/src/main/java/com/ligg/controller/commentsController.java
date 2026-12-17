package com.ligg.controller;

import com.ligg.pojo.Comments;
import com.ligg.pojo.Result;
import com.ligg.service.CommentsService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import java.util.List;

/**
 * 评论接口。
 */
@RestController
@RequestMapping("/comments")
public class commentsController {

    @Autowired
    private CommentsService commentsService;

    /**
     * 获取指定视频的评论列表。
     * 请求参数 id 在这里表示视频 ID。
     */
    @GetMapping
    public Result<List<Comments>> findCommentsByVideoId(
            @RequestParam("id") Integer id
    ) {
        if (id <= 0) {
            return Result.error("视频ID不正确");
        }

        List<Comments> comments =
                commentsService.findCommentsByVideoId(id);

        return Result.success(comments);
    }

    /**
     * 发布评论。
     * 沿用原项目的请求格式：请求体中的 id 表示视频 ID。
     */
    @PostMapping("/publish")
    public Result<String> publish(@RequestBody Comments comments) {
        String message = commentsService.publish(
                comments.getId(),
                comments.getContent()
        );

        // 沿用原项目约定：返回 null 表示发布成功
        if (message == null) {
            return Result.success();
        }

        // 发布失败时，将具体原因返回给前端
        return Result.error(message);
    }


    /**
     * 回复一条评论。
     * videoId：所属视频 ID。
     * parentId：被回复的评论 ID。
     */
    @PostMapping("/reply")
    public Result<String> reply(@RequestBody Comments comments) {
        String message = commentsService.reply(
                comments.getVideoId(),
                comments.getParentId(),
                comments.getContent()
        );

        // 沿用已有评论接口的约定：null 表示操作成功
        if (message == null) {
            return Result.success();
        }

        return Result.error(message);
    }
}
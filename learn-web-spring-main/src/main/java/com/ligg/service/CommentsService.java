package com.ligg.service;

import com.ligg.pojo.Comments;

import java.util.List;

/**
 * 评论业务接口。
 */
public interface CommentsService {

    /**
     * 根据视频 ID 查询评论。
     */
    List<Comments> findCommentsByVideoId(Integer id);

    String publish(Integer id, String content);

    String reply(Integer videoId, Long parentId, String content);
}
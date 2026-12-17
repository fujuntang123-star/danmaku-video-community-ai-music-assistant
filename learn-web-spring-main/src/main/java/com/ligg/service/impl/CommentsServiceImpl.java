package com.ligg.service.impl;

import com.ligg.mapper.CommentsMapper;
import com.ligg.pojo.Comments;
import com.ligg.service.CommentsService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.List;
import com.ligg.utils.ThreadLocalUtil;

import java.nio.charset.StandardCharsets;
import java.util.Map;
/**
 * 评论业务实现。
 */
@Service
public class CommentsServiceImpl implements CommentsService {

    @Autowired
    private CommentsMapper commentsMapper;

    /**
     * 沿用原项目：评论列表直接查询数据库。
     */
    @Override
    public List<Comments> findCommentsByVideoId(Integer id) {
        return commentsMapper.findCommentsByVideoId(id);
    }

    /**
     * 保存当前登录用户发布的评论。
     */
    @Override
    public String publish(Integer id, String content) {
        // 登录拦截器已经验证身份，并将用户信息保存到当前线程
        Map<String, Object> claims = ThreadLocalUtil.get();

        if (claims == null || claims.get("id") == null) {
            return "请先登录后再发布评论";
        }

        if (id == null || id <= 0) {
            return "视频ID不正确";
        }

        if (content == null || content.isBlank()) {
            return "评论内容不能为空";
        }

        String trimmedContent = content.trim();

        // 原项目建表 SQL 使用 TINYTEXT，最多保存 255 字节
        // 中文和表情可能占多个字节，因此不能只按字符个数判断
        if (trimmedContent.getBytes(StandardCharsets.UTF_8).length > 255) {
            return "评论内容过长，请缩短后再发布";
        }

        Comments comment = new Comments();

        // 视频来自请求，作者身份必须来自登录信息
        comment.setVideoId(id);
        comment.setUserId(
                Integer.valueOf(String.valueOf(claims.get("id")))
        );
        comment.setContent(trimmedContent);

        // 当前发布的是一级评论，没有父评论
        comment.setParentId(null);

        // 新评论默认正常显示，点赞数为 0
        comment.setStatus(0);
        comment.setLikeCount(0);

        commentsMapper.publish(comment);

        // 沿用原项目：返回 null 表示成功
        return null;
    }

    /**
     * 回复一级评论。
     * 回复与普通评论共用 comments 表，通过 parentId 建立关联。
     */
    @Override
    public String reply(Integer videoId, Long parentId, String content) {
        // 回复作者必须来自经过验证的登录信息
        Map<String, Object> claims = ThreadLocalUtil.get();

        if (claims == null || claims.get("id") == null) {
            return "请先登录后再回复评论";
        }

        if (videoId == null || videoId <= 0) {
            return "视频ID不正确";
        }

        if (parentId == null || parentId <= 0) {
            return "被回复的评论ID不正确";
        }

        if (content == null || content.isBlank()) {
            return "回复内容不能为空";
        }

        String trimmedContent = content.trim();

        // 与普通评论一致，适配原表 TINYTEXT 的容量
        if (trimmedContent.getBytes(StandardCharsets.UTF_8).length > 255) {
            return "回复内容过长，请缩短后再发布";
        }

        // 查询被回复的原评论
        Comments parent = commentsMapper.findById(parentId);

        if (parent == null) {
            return "被回复的评论不存在";
        }

        // 原表中 0 表示正常；兼容历史记录中 status 为 null 的情况
        if (parent.getStatus() != null && parent.getStatus() != 0) {
            return "该评论已不可回复";
        }

        // 防止将其他视频的评论关联到当前视频
        if (!videoId.equals(parent.getVideoId())) {
            return "被回复的评论不属于当前视频";
        }

        // 当前实现截图中的“回复一级评论”
        // parentId 为 0 的历史数据也按一级评论处理
        if (parent.getParentId() != null && parent.getParentId() != 0L) {
            return "请通过原评论的回复入口进行回复";
        }

        Comments reply = new Comments();

        // 回复与原评论属于同一个视频
        reply.setVideoId(parent.getVideoId());

        // 使用当前登录用户作为回复作者
        reply.setUserId(
                Integer.valueOf(String.valueOf(claims.get("id")))
        );

        reply.setContent(trimmedContent);

        // 关键：记录本次回复对应的原评论
        reply.setParentId(parentId);

        // 新回复正常显示，初始点赞数为 0
        reply.setStatus(0);
        reply.setLikeCount(0);

        // 复用已有插入方法，创建和更新时间由 SQL 填写
        commentsMapper.publish(reply);

        return null;
    }
}
package com.ligg.pojo;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 评论数据对象。
 * 包含评论记录，以及关联查询得到的评论者资料。
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
public class Comments {

    // 评论自身的 ID
    private Integer id;

    // 评论所属的视频 ID
    private Integer videoId;

    // 发表评论的用户 ID
    private Integer userId;

    // 评论者头像，关联用户表查询得到
    private String userPic;

    // 评论者昵称，关联用户表查询得到
    private String nickname;

    // 评论内容
    private String content;

    // 创建时间
    private LocalDateTime createTime;

    // 更新时间
    private LocalDateTime updateTime;

    // 父评论 ID，后续回复功能使用
    private Long parentId;

    // 状态：原表约定 0 为正常，1 为已删除
    private Integer status;

    // 点赞数
    private Integer likeCount;
}
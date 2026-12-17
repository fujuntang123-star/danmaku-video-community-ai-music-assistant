package com.ligg.pojo.user;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;

/**
 * 关注列表中的一条数据。
 * 在关注关系基础上，增加被关注用户的昵称和头像。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class UserFollowData {

    // 关注记录 ID
    private Long id;

    // 发起关注的用户 ID
    private Long userId;

    // 被关注的用户 ID
    private Long followUserId;

    // 关注日期，类型沿用原项目
    private LocalDate createTime;

    // 被关注用户的昵称
    private String nickname;

    // 被关注用户的头像
    private String userPic;
}
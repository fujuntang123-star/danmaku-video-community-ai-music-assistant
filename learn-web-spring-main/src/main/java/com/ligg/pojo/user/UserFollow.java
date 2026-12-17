package com.ligg.pojo.user;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;

/**
 * 用户关注关系。
 * 对应原项目的 user_follow 表。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class UserFollow {

    // 关注记录的主键
    private Long id;

    // 发起关注的用户 ID
    private Long userId;

    // 被关注的用户 ID
    private Long followUserId;

    // 关注日期，类型沿用原项目
    private LocalDate createTime;
}
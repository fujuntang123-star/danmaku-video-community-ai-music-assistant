package com.ligg.dto;

import com.ligg.pojo.Video;
import com.ligg.pojo.user.UserFollow;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 用户信息传输对象。
 * 组合用户资料、统计数量和列表数据，供接口返回。
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
public class UserDto {

    // 用户 ID
    private Long id;

    // 用户名
    private String username;

    // 昵称
    private String nickname;

    // 性别
    private Integer sex;

    // 个人简介
    private String introduction;

    // 邮箱
    private String email;

    // 头像地址
    private String userPic;

    // 用户角色
    private String role;

    // 关注人数
    private int followCount;

    // 粉丝人数
    private int fansCount;

    // 发布的视频数量
    private int videoCount;

    // 关注列表，字段名保留原项目的大写开头
    private List<UserFollow> Follows;

    // 视频列表，字段名保留原项目的大写开头
    private List<Video> Videos;
}
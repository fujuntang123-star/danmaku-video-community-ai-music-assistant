package com.ligg.pojo;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.groups.Default;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import jakarta.validation.constraints.NotBlank;
import java.time.LocalDateTime;

/**
 * 视频数据对象。
 * 包含视频自身信息，以及查询时关联得到的发布者信息。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class Video {

    // 修改视频时必须提供视频 ID
    @NotNull(groups = Video.Update.class)
    private Long id;

    // 视频标题：沿用原项目，2～20 个非空白字符
    @NotEmpty
    @Pattern(regexp = "^\\S{2,20}$")
    private String title;

    // 视频封面地址
    @NotEmpty
    private String cover;

    // 当前视频的点赞数，由 video_action 表中的 like 记录统计
    private Long likesCount;

    // 当前视频的收藏数，由 video_action 表中的 favorite 记录统计
    private Long favoriteCount;

    // 当前视频的投币数，由 video_action 表中的 coin 记录统计
    private Long coinCount;
    // 发布视频的用户 ID
    private Long userId;

    // 发布者昵称
    private String nickname;

    // 发布者头像地址
    private String userPic;

    // 发布者用户名
    private String username;

    // 发布者个人简介
    private String introduction;

    // 视频介绍
    @NotEmpty
    private String content;

    // 新增和编辑时，都必须保留有效的非空视频地址
    @NotBlank(
            message = "请先上传视频文件",
            groups = {Video.Add.class, Video.Update.class}
    )
    private String videoUrl;

    // 创建时间
    private LocalDateTime createTime;

    // 更新时间
    private LocalDateTime updateTime;

    // 更新视频时使用的校验分组
    public interface Update extends Default {

    }

    // 新增视频时使用的校验分组
    public interface Add extends Default {

    }
}

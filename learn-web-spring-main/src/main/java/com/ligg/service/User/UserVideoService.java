package com.ligg.service.User;

import com.ligg.pojo.PageBean;
import com.ligg.pojo.Video;

/**
 * 用户视频管理业务接口。
 */
public interface UserVideoService {

    /**
     * 分页查询当前登录用户发布的视频。
     */
    PageBean<Video> list(
            Integer pageNum,
            Integer pageSize,
            Integer categoryId,
            String state
    );


    /**
     * 保存当前登录用户发布的视频资料。
     */
    void add(Video video);

    /**
     * 判断指定视频是否属于当前登录用户。
     * 方法名沿用原项目。
     */
    Boolean listByUserId(Video video);

    /**
     * 修改当前用户的视频资料。
     */
    void update(Video video);

    /**
     * 删除视频及关联评论、弹幕。
     *
     * @return null 表示成功，否则返回失败原因
     */
    String delete(Long id);
}
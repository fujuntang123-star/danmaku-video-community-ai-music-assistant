package com.ligg.service.User;

import com.ligg.pojo.Result;
import com.ligg.pojo.Video;
import java.util.List;
/**
 * 视频点赞、收藏等操作的业务接口。
 */
public interface VideoActionService {

    Result<Boolean> getActionStatus(Long videoId, String actionType);

    /**
     * 切换当前登录用户对指定视频的操作状态。
     * 已有记录时取消操作，没有记录时新增操作。
     */
    Result<String> toggleAction(Long videoId, String actionType);

    Result<Boolean> coinVideo(Long videoId);

    // 查询当前登录用户收藏的视频。
    Result<List<Video>> listFavoriteVideos();
}

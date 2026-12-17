package com.ligg.service.impl.user;

import com.ligg.mapper.VideoMapper;
import com.ligg.mapper.user.VideoActionMapper;
import com.ligg.pojo.Result;
import com.ligg.service.User.VideoActionService;
import com.ligg.utils.ThreadLocalUtil;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import com.ligg.pojo.Video;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 视频点赞、收藏和投币操作的业务实现。
 */
@Service
public class VideoActionServiceImpl implements VideoActionService {

    // 当前前端实际调用的操作类型
    private static final Set<String> SUPPORTED_ACTIONS =
            Set.of("like", "favorite", "coin");

    @Autowired
    private VideoActionMapper videoActionMapper;

    @Autowired
    private VideoMapper videoMapper;

    /**
     * 查询当前登录用户对指定视频的操作状态。
     */
    @Override
    public Result<Boolean> getActionStatus(
            Long videoId,
            String actionType
    ) {
        Long userId = getCurrentUserId();

        if (userId == null) {
            return Result.error("请先登录");
        }

        String error = validateAction(videoId, actionType);
        if (error != null) {
            return Result.error(error);
        }

        // 有操作记录表示已点赞或已收藏
        boolean active =
                videoActionMapper.countUserAction(
                        videoId,
                        userId,
                        actionType
                ) > 0;

        return Result.success(active);
    }

    /**
     * 切换当前登录用户对指定视频的操作状态。
     */
    @Override
    public Result<String> toggleAction(
            Long videoId,
            String actionType
    ) {
        Long userId = getCurrentUserId();

        if (userId == null) {
            return Result.error("请先登录");
        }

        String error = validateAction(videoId, actionType);
        if (error != null) {
            return Result.error(error);
        }

        if ("coin".equals(actionType)) {
            return Result.error("投币不可取消，请调用投币接口");
        }

        Long existingCount =
                videoActionMapper.countUserAction(
                        videoId,
                        userId,
                        actionType
                );

        String actionName = getActionName(actionType);

        if (existingCount > 0) {
            // 已有记录时删除，表示取消点赞或收藏
            int affectedRows =
                    videoActionMapper.deleteAction(
                            videoId,
                            userId,
                            actionType
                    );

            if (affectedRows != 1) {
                return Result.error("操作状态更新失败，请刷新后重试");
            }

            return Result.success("已取消" + actionName);
        }

        // 没有记录时新增，create_time 使用数据库默认值
        int affectedRows =
                videoActionMapper.addAction(
                        videoId,
                        userId,
                        actionType
                );

        if (affectedRows != 1) {
            return Result.error("操作失败，请稍后重试");
        }

        return Result.success(actionName + "成功");
    }

    /**
     * 为视频投一枚币；每个用户对同一视频只能投一次。
     * 返回 true 表示本次新投币，false 表示之前已经投过。
     */
    @Override
    public Result<Boolean> coinVideo(Long videoId) {
        Long userId = getCurrentUserId();

        if (userId == null) {
            return Result.error("请先登录");
        }

        String error = validateAction(videoId, "coin");
        if (error != null) {
            return Result.error(error);
        }

        boolean added = videoActionMapper.addCoinAction(videoId, userId) == 1;
        return Result.success(added);
    }

    /**
     * 校验视频编号、操作类型，并确认视频存在。
     */
    private String validateAction(Long videoId, String actionType) {
        if (videoId == null || videoId <= 0) {
            return "视频ID不正确";
        }

        if (actionType == null
                || !SUPPORTED_ACTIONS.contains(actionType)) {
            return "不支持的操作类型";
        }

        if (videoMapper.findById(videoId) == null) {
            return "视频不存在";
        }

        return null;
    }

    /**
     * 从登录拦截器保存的信息中取得当前用户 ID。
     */
    private Long getCurrentUserId() {
        Map<String, Object> claims = ThreadLocalUtil.get();

        if (claims == null || claims.get("id") == null) {
            return null;
        }

        try {
            return Long.valueOf(String.valueOf(claims.get("id")));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * 将数据库中的操作类型转换为界面提示文字。
     */
    private String getActionName(String actionType) {
        return switch (actionType) {
            case "like" -> "点赞";
            case "favorite" -> "收藏";
            case "coin" -> "投币";
            default -> "操作";
        };
    }

    /**
     * 查询当前登录用户收藏的视频。
     */
    @Override
    public Result<List<Video>> listFavoriteVideos() {
        Long userId = getCurrentUserId();

        if (userId == null) {
            return Result.error("请先登录");
        }

        return Result.success(
                videoActionMapper.listFavoriteVideos(userId)
        );
    }
}

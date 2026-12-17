package com.ligg.service.impl.user;

import com.ligg.mapper.user.UserFollowMapper;
import com.ligg.pojo.Result;
import com.ligg.pojo.user.UserFollow;
import com.ligg.pojo.user.UserFollowData;
import com.ligg.service.User.UserFollowService;
import com.ligg.utils.ThreadLocalUtil;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

/**
 * 用户关注业务实现。
 */
@Service
public class UserFollowServiceImpl implements UserFollowService {

    @Autowired
    private UserFollowMapper userFollowMapper;

    /**
     * 使用登录身份和目标用户 ID，查询双方之间的关注关系。
     */
    @Override
    public List<UserFollow> list(Long id) {
        // /user/** 已配置登录拦截，进入这里前会验证身份
        Map<String, Object> claims = ThreadLocalUtil.get();

        // 从登录信息中获取当前用户 ID，兼容不同整数类型
        Long userId = Long.valueOf(String.valueOf(claims.get("id")));

        return userFollowMapper.list(userId, id);
    }

    /**
     * 沿用原项目的业务流程：
     * 校验目标用户、检查关注关系，再新增或删除记录。
     */
    @Override
    public Result<String> follow(Long id, Boolean isFollow) {
        if (id == null || id <= 0) {
            return Result.error("用户ID不正确");
        }

        if (isFollow == null) {
            return Result.error("请选择关注或取消关注");
        }

        // 当前登录用户的身份来自拦截器，不能由前端指定
        Map<String, Object> claims = ThreadLocalUtil.get();
        Long userId = Long.valueOf(String.valueOf(claims.get("id")));

        // 比较两个 Long 的数值，不能关注自己
        if (userId.equals(id)) {
            return Result.error("不能关注自己");
        }

        if (isFollow) {
            // 已有关注记录时，不再重复插入
            if (!userFollowMapper.list(userId, id).isEmpty()) {
                return Result.error("已关注");
            }

            // 确认目标用户存在
            if (userFollowMapper.findByUsername(id) == 0) {
                return Result.error("关注的用户不存在");
            }

            // 新增：当前用户 → 目标用户
            userFollowMapper.userFollow(userId, id);
        } else {
            // 仅删除当前用户对该目标用户的关注记录
            userFollowMapper.userUnFollow(userId, id);
        }

        return Result.success();
    }

    /**
     * 查询当前用户关注了哪些人。
     */
    @Override
    public List<UserFollowData> followList() {
        // 登录拦截器已经将身份信息放入当前线程
        Map<String, Object> claims = ThreadLocalUtil.get();

        Long userId = Long.valueOf(String.valueOf(claims.get("id")));

        // 联表查询关注记录以及被关注者的昵称、头像
        return userFollowMapper.getUserFollow(userId);
    }
}
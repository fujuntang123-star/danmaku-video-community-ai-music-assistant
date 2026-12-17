package com.ligg.service.User;

import com.ligg.pojo.Result;
import com.ligg.pojo.user.UserFollow;
import com.ligg.pojo.user.UserFollowData;

import java.util.List;

/**
 * 用户关注业务接口。
 */
public interface UserFollowService {

    /**
     * 查询当前登录用户是否关注了指定用户。
     * 沿用原项目返回列表的形式：没有关注时返回空列表。
     */
    List<UserFollow> list(Long id);

    Result<String> follow(Long id, Boolean isFollow);

    List<UserFollowData> followList();
}
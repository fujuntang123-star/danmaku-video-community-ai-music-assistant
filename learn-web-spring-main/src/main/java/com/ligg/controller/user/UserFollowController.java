package com.ligg.controller.user;

import com.ligg.pojo.Result;
import com.ligg.pojo.user.UserFollow;
import com.ligg.service.User.UserFollowService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestParam;
import java.util.List;
import com.ligg.pojo.user.UserFollowData;
/**
 * 用户关注接口。
 */
@RestController
@RequestMapping("/user/follow")
public class UserFollowController {

    @Autowired
    private UserFollowService userFollowService;

    /**
     * 查询当前登录用户与指定 UP 主之间的关注记录。
     * id 表示被查询的 UP 主 ID。
     */
    @GetMapping("/{id}")
    public Result<List<UserFollow>> list(@PathVariable("id") Long id) {
        if (id <= 0) {
            return Result.error("用户ID不正确");
        }

        return Result.success(userFollowService.list(id));
    }

    /**
     * 关注或取消关注指定用户。
     * isFollow 通过 URL 查询参数传递，不从请求体读取。
     */
    @PutMapping("/{id}")
    public Result<String> follow(
            @PathVariable("id") Long id,
            @RequestParam("isFollow") Boolean isFollow
    ) {
        return userFollowService.follow(id, isFollow);
    }

    /**
     * 获取当前登录用户关注的用户列表。
     * 当前用户身份由后端读取，不需要前端传用户 ID。
     */
    @GetMapping("/list")
    public Result<List<UserFollowData>> followList() {
        return Result.success(userFollowService.followList());
    }
}
package com.ligg.controller.user;

import com.ligg.pojo.Result;
import com.ligg.service.User.UserService;
import jakarta.validation.constraints.Pattern;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import com.ligg.dto.UserDto;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import com.ligg.pojo.user.User;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Max;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import com.ligg.utils.ThreadLocalUtil;
import java.util.Map;
/**
 * 用户接口入口。
 * 接收请求参数，再调用业务层完成具体操作。
 */
@Validated
@RestController
@RequestMapping("/user")
public class UserController {

    // 注入用户业务接口对应的实现对象
    @Autowired
    private UserService userService;

    /**
     * 登录接口：POST /user/login。
     * account 支持用户名或邮箱，password 接收明文密码。
     */
    @PostMapping("/login")
    public Result<String> login(
            @RequestParam("account") String account,

            // 密码校验表达式先沿用原项目
            @RequestParam("password")
            @Pattern(regexp = "[a-z A-Z0-9]{6,15}")
            String password
    ) {
        // 将登录处理交给业务层，并返回处理结果
        return userService.login(account, password);
    }
    /**
     * 获取当前登录用户的信息。
     * 当前用户身份由登录拦截器校验并保存。
     */
    @GetMapping("/userInfo")
    public Result<UserDto> userInfo() {
        // 调用业务层查询当前用户信息
        UserDto userDto = userService.findByUsername();

        // 将查询结果放入统一响应的 data 字段
        return Result.success(userDto);
    }

    /**
     * 退出当前登录。
     * 请求会先经过登录拦截器，校验通过后才执行本方法。
     */
    @DeleteMapping("/logout")
    public Result<String> logout(
            @RequestHeader("Authorization") String token
    ) {
        // 撤销本次请求携带的登录令牌
        userService.deleteToken(token);

        return Result.success();
    }

    /**
     * 注册用户，成功后返回登录令牌。
     */
    @PostMapping("/register")
    public Result<String> register(
            @Validated(User.Add.class) User user,
            HttpSession session
    ) {
        // 使用与获取验证码时相同的会话 ID
        String error = userService.register(user, session.getId());

        if (error != null) {
            return Result.error(error);
        }

        // 注册方法会将生成的正式账号写回 user 对象
        User registeredUser = userService.findUseInfo(user);

        // 注册成功后自动登录：生成令牌并保存到 Redis
        String token = userService.userToken(
                registeredUser.getUsername()
        );

        return Result.success(token);
    }

    /**
     * 通过邮箱验证码重置密码。
     * 用户忘记原密码时使用，不要求先登录。
     */
    @PostMapping("/resetPassword")
    public Result<String> resetPassword(
            @RequestParam("email")
            @NotBlank
            @Email
            String email,

            // 密码规则沿用原项目及当前登录接口
            @RequestParam("password")
            @Pattern(regexp = "[a-z A-Z0-9]{6,15}")
            String password,

            // 验证码必须是六位数字
            @RequestParam("code")
            @Min(value = 100000, message = "验证码长度必须是6位")
            @Max(value = 999999, message = "验证码长度必须是6位")
            Integer code,

            HttpSession session
    ) {
        // 使用当前会话查找之前发送的重置密码验证码
        String error = userService.updatePasswordWhereEmail(
                email,
                password,
                code,
                session.getId()
        );

        if (error != null) {
            return Result.error(error);
        }

        // 重置成功后，用户再使用新密码登录
        return Result.success();
    }

    /**
     * 保存当前登录用户的个人资料。
     */
    @PutMapping("/updateUser")
    public Result<String> update(
            @RequestBody @Validated(User.Update.class) User user
    ) {
        String error = userService.update(user);

        if (error != null) {
            return Result.error(error);
        }

        return Result.success();
    }

    /**
     * 获取用户主页数据。
     * 传入 username 时查询指定用户，不传时查询当前登录用户。
     */
    @GetMapping("/homeList")
    public Result<UserDto> userInfoList(
            @RequestParam(value = "username", required = false)
            String username
    ) {
        // 没有指定用户名时，使用当前登录身份
        if (username == null || username.isBlank()) {
            Map<String, Object> claims = ThreadLocalUtil.get();
            username = (String) claims.get("username");
        }

        UserDto userDto = userService.getUserHomeList(username);

        if (userDto == null) {
            return Result.error("用户不存在");
        }

        return Result.success(userDto);
    }
}
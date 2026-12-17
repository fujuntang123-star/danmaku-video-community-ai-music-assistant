package com.ligg.controller;

import com.ligg.pojo.Result;
import com.ligg.service.User.UserService;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 邮箱验证码接口。
 * 注册与重置密码共用验证码发送业务。
 */
@Validated
@RestController
@RequestMapping("/email")
public class EmailController {

    @Autowired
    private UserService userService;

    /**
     * 发送注册验证码：POST /email。
     */
    @PostMapping
    public Result<String> sendEmail(
            @RequestParam("email")
            @NotBlank
            @Email
            String email,
            HttpSession session
    ) {
        // false 表示注册场景：邮箱应当尚未注册
        String error = userService.sendValidateCode(
                email,
                session.getId(),
                false
        );

        // 原项目约定：返回 null 表示发送成功
        if (error == null) {
            return Result.success();
        }

        return Result.error(error);
    }

    /**
     * 发送重置密码验证码：POST /email/forget。
     */
    @PostMapping("/forget")
    public Result<String> forget(
            @RequestParam("email")
            @NotBlank
            @Email
            String email,
            HttpSession session
    ) {
        // true 表示重置密码场景：邮箱必须已经注册
        String error = userService.sendValidateCode(
                email,
                session.getId(),
                true
        );

        if (error == null) {
            return Result.success();
        }

        return Result.error(error);
    }
}
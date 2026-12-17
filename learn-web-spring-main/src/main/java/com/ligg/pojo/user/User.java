package com.ligg.pojo.user;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.ligg.anno.Sex;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.groups.Default;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 用户实体。
 * 保存用户信息，并声明原项目使用的参数校验规则。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class User {
    // 用户主键 ID
    private Long id;

    // 登录用户名
    private String username;

    // JSON 处理时忽略密码字段，避免把密码返回给前端
    @JsonIgnore
    // 沿用原项目：2～13 个非空白字符
    @Pattern(regexp = "^\\S{2,13}$")
    private String password;

    // 更新用户信息时，昵称不能为 null 或空字符串
    @NotEmpty(groups = User.Update.class)
    // 沿用原项目的实际校验规则：2～13 个非空白字符
    @Pattern(regexp = "^\\S{2,13}$")
    private String nickname;

    // 更新时使用上一轮写好的性别校验规则
    @Sex(groups = User.Update.class)
    private Integer sex;

    // 用户角色，类型沿用原项目
    private String role;

    // 校验邮箱格式
    @Email
    private String email;

    // 验证码的数值范围，对应六位数字
    @Min(value = 100000, message = "验证码长度必须是6位")
    @Max(value = 999999, message = "验证码长度必须是6位")
    private Integer code;

    // 用户头像地址，对应数据库中的 user_pic
    private String userPic;

    // 个人简介：沿用原项目，5～100 个非空白字符
    @Pattern(regexp = "^\\S{5,100}$")
    private String introduction;

    // 创建时间，指定 JSON 中的时间格式
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime createTime;

    // 更新时间，指定 JSON 中的时间格式
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime updateTime;

    /**
     * 更新用户信息时使用的校验分组。
     * 继承 Default，使默认分组中的校验规则也参与执行。
     */
    public interface Update extends Default {

    }

    /**
     * 新增用户时使用的校验分组。
     * 同样包含默认分组中的校验规则。
     */
    public interface Add extends Default {

    }
}
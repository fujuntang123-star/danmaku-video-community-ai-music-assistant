package com.ligg.service.User;

import com.ligg.dto.UserDto;
import com.ligg.pojo.user.User;
import com.ligg.pojo.Result;
import jakarta.validation.constraints.*;
import java.util.List;
/**
 * 用户业务接口。
 * 声明用户模块对外提供的业务方法。
 */
public interface UserService {

    /**
     * 根据传入用户对象中的用户名，查询用户信息。
     *
     * @param user 包含 username 的用户对象
     * @return 查询到的用户；未查到时返回 null
     */
    User findUseInfo(User user);

    /**
     * 根据用户名生成登录令牌，并保存到 Redis。
     *
     * @param username 已存在用户的用户名
     * @return 生成的 JWT 字符串
     */
    String userToken(String username);

    /**
     * 登录校验。
     *
     * @param account  用户名或邮箱
     * @param password 用户输入的明文密码
     * @return 成功时携带登录令牌，失败时携带提示信息
     */
    Result<String> login(String account, String password);

    UserDto findByUsername();

    /**
     * 删除当前登录令牌对应的 Redis 记录。
     *
     * @param token 本次请求使用的登录令牌
     */
    void deleteToken(String token);

    String sendValidateCode(@NotBlank @Email String email, String id, boolean b);

    String register(User user, String id);

    String updatePasswordWhereEmail(@NotBlank @Email String email, @Pattern(regexp = "[a-z A-Z0-9]{6,15}") String password, @Min(value = 100000, message = "验证码长度必须是6位") @Max(value = 999999, message = "验证码长度必须是6位") Integer code, String id);

    String update(User user);

    UserDto getUserHomeList(String username);


    /**
     * 判断目标账号是否是当前登录账号。
     *
     * @return null 表示可以继续，否则返回失败原因
     */
    String findUsername(String username);

    /**
     * 根据账号查询聊天对象的公开资料。
     */
    List<User> findByUserChat(String username);
}
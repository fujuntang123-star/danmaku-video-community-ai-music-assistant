package com.ligg.service.impl.user;
import com.ligg.mapper.VideoMapper;
import com.ligg.dto.UserDto;
import com.ligg.mapper.user.UserMapper;
import com.ligg.pojo.Result;
import com.ligg.pojo.user.User;
import com.ligg.service.User.UserService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import com.ligg.utils.JwtUtil;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import com.ligg.utils.Md5Util;
import com.ligg.service.FileUploadService;

import java.util.*;
import java.time.LocalDateTime;
import java.util.concurrent.TimeUnit;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ligg.dto.UserDto;
import com.ligg.mapper.user.UserFollowMapper;
import com.ligg.utils.ThreadLocalUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.MailSender;
import org.springframework.mail.SimpleMailMessage;

import java.security.SecureRandom;

/**
 * 用户业务接口的实现类。
 * 通过 UserMapper 完成需要的数据库访问。
 */
@Slf4j
@Service
public class UserServiceImpl implements UserService {


    // 查询用户主页中的视频列表
    @Autowired
    private VideoMapper videoMapper;

    // 注入 MyBatis 创建的 UserMapper 对象
    @Autowired
    private UserMapper userMapper;

    // 复用文件业务，处理旧头像清理
    @Autowired
    private FileUploadService fileUploadService;

    // 注入 Spring Boot 自动配置的 Redis 字符串操作工具
    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    // 查询当前用户的关注数和粉丝数
    @Autowired
    private UserFollowMapper userFollowMapper;

    // 在 Java 对象和 JSON 字符串之间进行转换
    @Autowired
    private ObjectMapper objectMapper;

    // 使用前面配置的 SMTP 服务发送邮件
    @Autowired
    private MailSender mailSender;

    // 从 application-dev.yml 读取发件邮箱
    @Value("${spring.mail.username}")
    private String from;

    // 用于生成六位数字验证码
    private final SecureRandom codeRandom = new SecureRandom();

    /**
     * 实现用户信息查询。
     * 方法签名和查询逻辑沿用原项目。
     */
    @Override
    public User findUseInfo(User user) {
        // 从传入对象中取出用户名，再交给 Mapper 查询
        return userMapper.findByUserName(user.getUsername());
    }

    /**
     * 生成登录令牌，并记录到 Redis。
     * 在注册成功或登录校验通过后调用。
     */
    @Override
    public String userToken(String username) {
        // 查询用户，取得需要写入令牌的身份信息
        User user = userMapper.findByUserName(username);

        // 沿用原项目：令牌业务数据包含用户 ID 和用户名
        Map<String, Object> claims = new HashMap<>();
        claims.put("id", user.getId());
        claims.put("username", username);

        // 使用上一轮编写的工具生成 JWT
        String token = JwtUtil.genToken(claims);

        // 获取 Redis 字符串键值操作对象
        ValueOperations<String, String> operations =
                stringRedisTemplate.opsForValue();

        // 沿用原项目：以 token 同时作为键和值，有效期为 3 小时
        operations.set(token, token, 3, TimeUnit.HOURS);

        // 返回令牌，后续由登录接口交给前端
        return token;
    }

    /**
     * 登录处理。
     * 按原项目依次完成账号查询、密码校验和令牌生成。
     */
    @Override
    public Result<String> login(String account, String password) {
        // 创建查询条件，区分邮箱登录和用户名登录
        User condition = new User();

        if (account.contains("@")) {
            // 输入包含 @，按邮箱查询
            condition.setEmail(account);
        } else {
            // 其他情况按用户名查询
            condition.setUsername(account);
        }

        // 使用前面写好的 Mapper 查询用户
        User user = userMapper.findByUserNameOrEmail(condition);

        // 没有匹配的用户，返回原项目中的提示
        if (user == null) {
            return Result.error("用户不存在,请先注册");
        }

        // 计算输入密码的摘要，与数据库中的摘要比较
        String passwordDigest = Md5Util.getMD5String(password);

        if (!passwordDigest.equals(user.getPassword())) {
            return Result.error("密码错误");
        }

        // 密码校验通过，生成 JWT 并保存到 Redis
        String token = userToken(user.getUsername());

        // 将登录令牌放进响应的 data 字段，交给前端
        return Result.success(token);
    }

    /**
     * 获取当前登录用户的信息。
     * 沿用原项目：先查询 Redis，缓存未命中时再查询 MySQL。
     */
    @Override
    public UserDto findByUsername() {
        // 读取登录拦截器保存的身份数据
        Map<String, Object> claims = ThreadLocalUtil.get();
        String username = (String) claims.get("username");

        // 用户资料缓存与登录令牌使用不同的 Redis 键
        String cacheKey = "user:" + username;
        String userJson = stringRedisTemplate.opsForValue()
                .get(cacheKey);

        // 缓存存在时，将 JSON 还原成 UserDto 并返回
        if (userJson != null) {
            try {
                return objectMapper.readValue(
                        userJson,
                        UserDto.class
                );
            } catch (Exception e) {
                // 转换失败时记录日志，继续查询数据库
                log.error("无法从 Redis 反序列化用户信息", e);
            }
        }

        // 缓存未命中或转换失败，查询数据库
        User user = userMapper.findByUserName(username);

        // 按原项目的这个接口，组装基本资料
        UserDto userDto = new UserDto();
        userDto.setId(user.getId());
        userDto.setRole(user.getRole());
        userDto.setUsername(user.getUsername());
        userDto.setNickname(user.getNickname());
        userDto.setUserPic(user.getUserPic());
        // 补齐资料编辑页面需要重新显示的字段
        userDto.setSex(user.getSex());
        userDto.setIntroduction(user.getIntroduction());
        userDto.setEmail(user.getEmail());

        // 查询并填充关注数和粉丝数
        userDto.setFollowCount(
                userFollowMapper.followCount(user.getId())
        );
        userDto.setFansCount(
                userFollowMapper.fansCount(user.getId())
        );

        // 将响应对象转换为 JSON，缓存一小时
        try {
            stringRedisTemplate.opsForValue().set(
                    cacheKey,
                    objectMapper.writeValueAsString(userDto),
                    1,
                    TimeUnit.HOURS
            );
        } catch (Exception e) {
            // 缓存写入失败时，仍然返回已经查到的结果
            log.error("无法将用户信息写入 Redis", e);
        }

        return userDto;
    }

    /**
     * 撤销当前令牌。
     * 使用与登录保存时相同的 Redis 键。
     */
    @Override
    public void deleteToken(String token) {
        // 登录时以 token 作为键，这里直接删除同一个键
        stringRedisTemplate.delete(token);
    }

    /**
     * 检查邮箱、发送验证码，并保存到 Redis。
     */
    @Override
    public String sendValidateCode(
            String email,
            String sessionId,
            boolean hasUsername
    ) {
        // 防止其他调用方传入空邮箱
        if (email == null || email.isBlank()) {
            return "邮箱不能为空";
        }

        // 沿用原项目的键格式，区分会话、邮箱和业务场景
        String key = "email" + sessionId
                + ":" + email
                + ":" + hasUsername;

        // 验证码保存三分钟；剩余时间超过两分钟，说明尚未满一分钟, 查询还有多久过期
        Long remainingSeconds = stringRedisTemplate.getExpire(
                key,
                TimeUnit.SECONDS
        );

        if (remainingSeconds != null && remainingSeconds > 120) {
            return "邮件发送频繁，请一分钟后重新发送";
        }

        // 查询邮箱是否已经对应一个用户
        User user = userMapper.findByUSerEmail(email);

        // 重置密码时，邮箱必须已经注册
        if (hasUsername && user == null) {
            return "用户邮箱不存在";
        }

        // 注册时，邮箱不能已经被注册
        if (!hasUsername && user != null) {
            return "邮箱已被注册";
        }

        // 生成 100000～999999 范围内的六位数字
        int code = codeRandom.nextInt(900000) + 100000;

        // 组织邮件的发件人、收件人、主题和正文
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(email);
        message.setSubject("用户注册");
        message.setText("验证码：" + code);

        try {
            // 通过 SMTP 发送邮件
            mailSender.send(message);
        } catch (MailException e) {
            // 记录实际错误，方便排查 SMTP 配置和连接问题
            log.error("验证码邮件发送失败", e);
            return "验证码获取失败，请检查邮箱或邮件服务配置";
        }

        // 发送成功后保存验证码，有效期三分钟
        stringRedisTemplate.opsForValue().set(
                key,
                String.valueOf(code),
                3,
                TimeUnit.MINUTES
        );

        // 沿用原项目约定：null 表示成功
        return null;
    }

    /**
     * 校验注册条件、创建用户，并清除已使用的验证码。
     */
    @Override
    public String register(User user, String sessionId) {
        // 补充必要参数检查，避免缺少参数时继续处理
        if (user.getEmail() == null || user.getEmail().isBlank()) {
            return "邮箱不能为空";
        }

        if (user.getPassword() == null
                || user.getPassword().isBlank()) {
            return "密码不能为空";
        }

        if (user.getCode() == null) {
            return "请输入验证码";
        }

        // 沿用原项目：检查提交的用户名
        User existingUser =
                userMapper.findByUserName(user.getUsername());

        if (existingUser != null) {
            return "用户名已存在";
        }

        // 提交注册时再检查一次邮箱是否已被使用
        if (userMapper.findByUSerEmail(user.getEmail()) != null) {
            return "邮箱已被注册";
        }

        // 与发送注册验证码时的 Redis 键格式保持一致
        String key = "email" + sessionId
                + ":" + user.getEmail()
                + ":false";

        // 读取验证码，不存在可能是未获取或已经过期
        String savedCode =
                stringRedisTemplate.opsForValue().get(key);

        if (savedCode == null) {
            return "验证码已过期或未获取，请重新获取";
        }

        // Redis 中保存的是字符串，统一类型后比较
        if (!savedCode.equals(String.valueOf(user.getCode()))) {
            return "验证码错误";
        }

        // 沿用当前项目的密码摘要格式
        user.setPassword(
                Md5Util.getMD5String(user.getPassword())
        );

        // 沿用原项目：生成默认昵称
        user.setNickname(
                "昵称_" + UUID.randomUUID().toString().substring(0, 6)
        );

        // 沿用原项目账号格式：245 + 六位随机数字
        // 复用已有的随机数生成器
        String username = "245"
                + (codeRandom.nextInt(900000) + 100000);

        // 若账号已经存在，则重新生成
        while (userMapper.findByUserName(username) != null) {
            username = "245"
                    + (codeRandom.nextInt(900000) + 100000);
        }

        // 将正式账号写回传入对象，Controller 后续会使用它
        user.setUsername(username);

        // 保存用户信息
        userMapper.add(user);

        // 入库成功后删除已使用的验证码
        stringRedisTemplate.delete(key);

        // 沿用原项目：null 表示注册成功
        return null;
    }

    /**
     * 通过邮箱验证码重置密码。
     * 沿用原项目流程，补充用户不存在时的判断。
     */
    @Override
    public String updatePasswordWhereEmail(
            String email,
            String password,
            Integer code,
            String sessionId
    ) {
        // true 表示重置密码场景，与 /email/forget 保存时一致
        String key = "email" + sessionId
                + ":" + email
                + ":true";

        // 查询之前保存的验证码
        String savedCode =
                stringRedisTemplate.opsForValue().get(key);

        if (savedCode == null) {
            return "验证码已过期或未获取，请重新获取";
        }

        // 将输入验证码转换成字符串后比较
        if (!savedCode.equals(String.valueOf(code))) {
            return "验证码错误";
        }

        // 再次确认邮箱对应的用户仍然存在
        User user = userMapper.findByUSerEmail(email);

        if (user == null) {
            return "用户邮箱不存在";
        }

        // 计算新密码的摘要，保持与当前登录校验格式一致
        String newPasswordDigest =
                Md5Util.getMD5String(password);

        // 沿用原项目：新密码不能与原密码一致
        if (newPasswordDigest.equals(user.getPassword())) {
            return "新密码不能与原始密码一致";
        }

        // 把新的密码摘要更新到数据库
        userMapper.updatePasswordWhereEmail(
                newPasswordDigest,
                email
        );

        // 修改成功后，清除已使用的验证码
        stringRedisTemplate.delete(key);

        return null;
    }

    /**
     * 保存当前登录用户的资料，并清理旧缓存。
     */
    @Override
    public String update(User user) {
        // 读取登录拦截器保存的身份信息
        Map<String, Object> claims = ThreadLocalUtil.get();

        if (claims == null
                || claims.get("id") == null
                || claims.get("username") == null) {
            throw new IllegalStateException("当前登录身份信息不完整");
        }

        // 原项目 SQL 中 nickname 列为 varchar(10)
        // 在这里拦截过长昵称，避免保存时发生数据库错误
        if (user.getNickname() != null
                && user.getNickname().length() > 10) {
            return "昵称不能超过10个字符";
        }

        String username = (String) claims.get("username");

        // 确认当前账号仍然存在
        User currentUser = userMapper.findByUserName(username);

        if (currentUser == null) {
            return "当前用户不存在";
        }

        // 采用登录身份中的 ID，不能相信前端提交的 ID
        // 转为字符串再解析，兼容 JWT 解析出的不同数字类型
        Long userId = Long.valueOf(
                String.valueOf(claims.get("id"))
        );

        user.setId(userId);
        user.setUsername(username);

        // 更新时间由服务器生成，不使用前端提交的时间
        user.setUpdateTime(LocalDateTime.now());

        // SQL 只更新允许修改的资料字段
        userMapper.update(user);

        // 清除当前用户资料缓存，下次查询重新读取数据库
        stringRedisTemplate.delete("user:" + username);

        // 原项目还使用这个键缓存个人主页资料
        stringRedisTemplate.delete("userInfo:" + username);

        // currentUser 是更新前查询的对象，仍然保存着旧头像地址
        String oldAvatar = currentUser.getUserPic();
        String newAvatar = user.getUserPic();

        // 未提交头像字段时不清理；地址变化后才考虑删除旧图
        if (newAvatar != null
                && oldAvatar != null
                && !oldAvatar.isBlank()
                && !Objects.equals(oldAvatar, newAvatar)) {
            try {
                // 此时数据库已经保存新地址
                // 再检查是否有其他用户仍然使用旧地址
                int references = userMapper.countByUserPic(oldAvatar);

                if (references == 0) {
                    fileUploadService.deleteImage(oldAvatar);
                }
            } catch (Exception e) {
                // 资料已经保存成功
                // 旧图清理失败只记录日志，不将保存操作报告为失败
                log.warn("用户 {} 的旧头像清理失败", username, e);
            }
        }
        return null;
    }

    /**
     * 查询用户主页。
     * 沿用原项目：先读缓存，未命中再查询数据库并缓存一小时。
     */
    @Override
    public UserDto getUserHomeList(String username) {
        String cacheKey = "userInfo:" + username;

        // 先读取用户主页缓存
        String cachedJson =
                stringRedisTemplate.opsForValue().get(cacheKey);

        if (cachedJson != null) {
            try {
                return objectMapper.readValue(
                        cachedJson,
                        UserDto.class
                );
            } catch (Exception e) {
                // 缓存内容无法转换时，继续查数据库
                log.warn("用户主页缓存读取失败，改查数据库", e);
            }
        }

        // 查询指定用户名对应的用户资料
        User user = userMapper.getUserInfo(username);

        if (user == null) {
            return null;
        }

        // 组装用户基本资料
        UserDto userDto = new UserDto();
        userDto.setId(user.getId());
        userDto.setUsername(user.getUsername());
        userDto.setNickname(user.getNickname());
        userDto.setSex(user.getSex());
        userDto.setEmail(user.getEmail());
        userDto.setIntroduction(user.getIntroduction());
        userDto.setUserPic(user.getUserPic());

        // 组装关注数、粉丝数和投稿数
        userDto.setFollowCount(
                userFollowMapper.followCount(user.getId())
        );
        userDto.setFansCount(
                userFollowMapper.fansCount(user.getId())
        );
        userDto.setVideoCount(
                userFollowMapper.videoCount(user.getId())
        );

        // 填充视频列表，没有视频时返回空列表
        userDto.setVideos(
                videoMapper.findVideoByUserId(user.getId())
        );

        // 填充关注列表，没有关注记录时返回空列表
        userDto.setFollows(
                userFollowMapper.followList(user.getId())
        );

        // 将组合好的主页数据缓存一小时
        try {
            stringRedisTemplate.opsForValue().set(
                    cacheKey,
                    objectMapper.writeValueAsString(userDto),
                    1,
                    TimeUnit.HOURS
            );
        } catch (Exception e) {
            // 缓存写入失败，不影响返回已经查询到的资料
            log.warn("用户主页缓存写入失败", e);
        }

        return userDto;
    }

    /**
     * 判断是否给自己发送私信。
     * 方法名沿用原项目。
     */
    @Override
    public String findUsername(String username) {
        Map<String, Object> claims = ThreadLocalUtil.get();

        // /user/** 已配置登录保护，这里也保留身份检查
        if (claims == null || claims.get("username") == null) {
            return "请先登录";
        }

        String currentUsername = String.valueOf(claims.get("username"));

        if (currentUsername.equals(username)) {
            return "不可以给自己发私信";
        }

        return null;
    }

    /**
     * 查询聊天对象的昵称、头像等公开资料。
     */
    @Override
    public List<User> findByUserChat(String username) {
        return userMapper.findByUserChat(username);
    }

}
package com.ligg.utils;

import com.auth0.jwt.JWT;
import com.auth0.jwt.algorithms.Algorithm;

import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.Map;

/**
 * JWT 登录令牌工具。
 * 保留原项目的生成、校验方法及令牌数据结构。
 */
public class JwtUtil {

    // 从当前 Java 进程的环境变量中读取签名密钥
    private static final String KEY = System.getenv("JWT_SECRET");

    static {
        // 给缺少配置的情况提供明确提示
        if (KEY == null || KEY.isBlank()) {
            throw new IllegalStateException(
                    "请在运行配置的环境变量中设置 JWT_SECRET"
            );
        }

        // 本实现要求密钥至少包含 32 个 UTF-8 字节
        if (KEY.getBytes(StandardCharsets.UTF_8).length < 32) {
            throw new IllegalStateException(
                    "JWT_SECRET 长度不足，请使用生成的随机密钥"
            );
        }
    }

    /**
     * 接收用户身份信息，生成带签名的登录令牌。
     *
     * @param claims 业务数据，例如用户 ID、用户名
     * @return JWT 字符串
     */
    public static String genToken(Map<String, Object> claims) {
        return JWT.create()
                // 沿用原项目：业务数据统一放在 claims 字段中
                .withClaim("claims", claims)

                // 沿用原项目：令牌有效期为 3 小时
                .withExpiresAt(
                        new Date(System.currentTimeMillis()
                                + 1000L * 60 * 60 * 3)
                )

                // 使用 HMAC256 算法和配置的密钥签名
                .sign(Algorithm.HMAC256(KEY));
    }

    /**
     * 校验令牌，成功后取出其中的业务数据。
     *
     * @param token 前端提交的 JWT 字符串
     * @return 令牌中 claims 字段保存的业务数据
     */
    public static Map<String, Object> parseToken(String token) {
        return JWT.require(Algorithm.HMAC256(KEY))
                .build()

                // 校验签名及令牌中声明的过期时间等条件
                .verify(token)

                // 校验成功后，读取原项目约定的 claims 字段
                .getClaim("claims")
                .asMap();
    }
}
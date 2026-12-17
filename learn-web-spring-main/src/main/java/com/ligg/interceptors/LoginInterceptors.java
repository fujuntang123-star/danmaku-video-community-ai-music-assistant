package com.ligg.interceptors;

import com.ligg.utils.JwtUtil;
import com.ligg.utils.ThreadLocalUtil;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import java.util.Map;

/**
 * 登录拦截器。
 * 检查 Redis 登录记录和 JWT，校验通过后保存当前用户信息。
 */
@Component
public class LoginInterceptors implements HandlerInterceptor {

    // 用于查询 Redis 中保存的登录令牌
    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    /**
     * 在 Controller 执行之前进行登录校验。
     */
    @Override
    public boolean preHandle(
            HttpServletRequest request,
            HttpServletResponse response,
            Object handler
    ) {
        // 沿用项目协议：Authorization 中直接存放原始 token
        String token = request.getHeader("Authorization");

        // 没有提供令牌，直接拒绝访问
        if (token == null || token.isBlank()) {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            return false;
        }

        try {
            // 检查服务器是否仍认可这个令牌
            String redisToken =
                    stringRedisTemplate.opsForValue().get(token);

            // 记录不存在，说明令牌已过期、被删除或未登记
            if (redisToken == null) {
                response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                return false;
            }

            // 校验 JWT 签名和有效期，成功后取得用户身份数据
            Map<String, Object> claims = JwtUtil.parseToken(token);

            // 将用户信息保存在当前线程，供后续业务读取
            ThreadLocalUtil.set(claims);

            // 校验通过，继续处理请求
            return true;
        } catch (Exception e) {
            // 沿用原项目：校验过程中发生异常时返回 HTTP 401
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            return false;
        }
    }

    /**
     * 请求处理完成后，清除当前线程中的用户信息。
     */
    @Override
    public void afterCompletion(
            HttpServletRequest request,
            HttpServletResponse response,
            Object handler,
            Exception ex
    ) {
        ThreadLocalUtil.remove();
    }
}
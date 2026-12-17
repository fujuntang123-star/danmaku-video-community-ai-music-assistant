package com.ligg.config;

import com.ligg.interceptors.LoginInterceptors;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.Arrays;
import java.util.List;

/**
 * Web 配置。
 * 注册登录拦截器，并指定拦截和放行的路径。
 */
@Configuration
public class WebConfig implements WebMvcConfigurer {

    // 注入前面创建的登录拦截器
    @Autowired
    private LoginInterceptors loginInterceptors;

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(loginInterceptors)
                // 沿用原项目的执行顺序设置
                .order(1)

                // 这些路径不执行登录校验
                .excludePathPatterns(getExcludePaths())

                // 沿用原项目的登录拦截范围
                .addPathPatterns(
                        "/user/**",
                        "/file/**",
                        "/uploadVideo",
                        "/upload",
                        "/comments/publish",
                        "/comments/reply",
                        "/category/**",
                        "/anime/**",
                        "/assistant/**" // 音乐助手接口也必须先通过现有登录拦截器
                );
    }

    /**
     * 集中保存原项目配置的放行路径。
     * 路径配置不会自动创建对应的业务接口。
     */
    private List<String> getExcludePaths() {
        return Arrays.asList(
                "/user",
                "/user/login",
                "/user/register",
                "/user/resetPassword",
                "/email",
                "/video/**",
                "/user/barrage/get"
        );
    }
}
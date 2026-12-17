package com.ligg;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * 后端应用的启动入口。
 * 后续的 controller、service 等代码放在 com.ligg 的子包中。
 */
@SpringBootApplication
public class VideoWebApplication {

    public static void main(String[] args) {
        // 启动 Spring Boot 应用，创建 Spring 容器并启动内嵌 Web 服务
        SpringApplication.run(VideoWebApplication.class, args);
    }
}
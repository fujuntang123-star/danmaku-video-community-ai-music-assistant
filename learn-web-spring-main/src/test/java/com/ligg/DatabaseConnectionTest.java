package com.ligg;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * 数据库连接测试。
 * 通过实际执行 SQL，验证数据源配置是否有效。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
public class DatabaseConnectionTest {

    // 注入 Spring 根据数据源配置创建的 JDBC 操作工具
    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void shouldConnectToDatabase() {
        // 执行一条返回常量的 SQL，验证是否能够访问数据库
        Integer result = jdbcTemplate.queryForObject(
                "SELECT 1",
                Integer.class
        );

        // 判断查询结果是否符合预期；不符合时测试会失败
        assertEquals(Integer.valueOf(1), result);

        // 查询当前连接使用的数据库，方便核对数据库名称
        String databaseName = jdbcTemplate.queryForObject(
                "SELECT DATABASE()",
                String.class
        );

        System.out.println("数据库连接验证成功，SELECT 1 返回：" + result);
        System.out.println("当前连接的数据库：" + databaseName);
    }
}
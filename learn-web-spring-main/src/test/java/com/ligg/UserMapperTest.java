package com.ligg;

import com.ligg.mapper.user.UserMapper;
import com.ligg.pojo.user.User;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * 验证用户查询 SQL 和查询结果的对象映射。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
public class UserMapperTest {

    // 注入 MyBatis 创建的 UserMapper 代理对象
    @Autowired
    private UserMapper userMapper;

    @Test
    void shouldFindUserByUsername() {
        String username = System.getenv("VIDEO_TEST_USERNAME");
        org.junit.jupiter.api.Assumptions.assumeTrue(
                username != null && !username.isBlank(),
                "Set VIDEO_TEST_USERNAME to a user in the local test database."
        );

        // 调用 Mapper，实际执行数据库查询
        User user = userMapper.findByUserName(username);

        // 确认查到了记录，再检查返回的用户名
        assertNotNull(user, "没有查到用户，请核对测试用户名");
        assertEquals(username, user.getUsername());

    }
}
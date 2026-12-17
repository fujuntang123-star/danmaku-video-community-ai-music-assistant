package com.ligg.mapper.user;

import com.ligg.pojo.user.User;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;
import java.util.List;
/**
 * 用户数据库访问接口。
 * 由 MyBatis 根据方法上的 SQL 完成数据库操作。
 */
@Mapper
public interface UserMapper {

    /**
     * 根据用户名查询用户。
     *
     * @param username 要查询的用户名
     * @return 查询到的用户；没有匹配记录时返回 null
     */
    @Select("select * from user where username=#{username}")
    User findByUserName(String username);
    @Select("SELECT EXISTS(SELECT 1 FROM user WHERE id = #{userId})")
    boolean existsById(@Param("userId") long userId);
    /**
     * 根据用户名或邮箱查询用户。
     * 调用方将登录账号放入 user 的 username 或 email 属性。
     *
     * @param user 包含用户名或邮箱查询条件的对象
     * @return 查询到的用户；没有匹配记录时返回 null
     */
    @Select("select * from user where email=#{email} or username=#{username}")
    User findByUserNameOrEmail(User user);

    /**
     * 根据邮箱查询用户，判断该邮箱是否已经注册。
     */
    @Select("select * from user where email=#{email}")
    User findByUSerEmail(String email);

    /**
     * 保存新用户。
     * 仅写入指定字段，其余字段使用数据库默认值。
     */
    @Insert(
            "insert into user"
                    + "(username,password,nickname,email,create_time,update_time)"
                    + " values "
                    + "(#{username},#{password},#{nickname},#{email},now(),now())"
    )
    void add(User user);

    /**
     * 根据邮箱更新密码摘要，同时更新修改时间。
     */
    @Update(
            "update user "
                    + "set password=#{password},update_time=now() "
                    + "where email=#{email}"
    )
    void updatePasswordWhereEmail(
            @Param("password") String password,
            @Param("email") String email
    );

    /**
     * 更新用户资料。
     * 具体 SQL 写在 UserMapper.xml 中。
     */
    void update(User user);

    /**
     * 查询还有多少用户使用这个头像地址。
     * 用于避免删除仍被其他用户引用的图片。
     */
    @Select("select count(*) from user where user_pic=#{userPic}")
    int countByUserPic(@Param("userPic") String userPic);


    /**
     * 查询主页需要的用户资料，不查询密码。
     */
    @Select(
            "select id,username,nickname,sex,email,user_pic,introduction "
                    + "from user where username=#{username}"
    )
    User getUserInfo(String username);

    /**
     * 根据账号查询聊天对象资料。
     * 只查询聊天页面需要的字段，不查询密码和邮箱。
     */
    @Select("""
        SELECT id, username, nickname, user_pic
        FROM user
        WHERE username = #{username}
        """)
    List<User> findByUserChat(@Param("username") String username);
}
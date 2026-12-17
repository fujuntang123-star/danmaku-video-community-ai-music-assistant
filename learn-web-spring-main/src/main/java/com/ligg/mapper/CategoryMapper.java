package com.ligg.mapper;

import com.ligg.pojo.Category;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 分类数据库访问接口。
 */
@Mapper
public interface CategoryMapper {

    /**
     * 查询指定用户创建的分类。
     */
    @Select("""
        SELECT
            id,
            category_name AS categoryName,
            category_alias AS categoryAlias,
            create_user AS createUser,
            create_time AS createTime,
            update_time AS updateTime
        FROM category
        WHERE create_user = #{userId}
        ORDER BY id
        """)
    List<Category> list(@Param("userId") Integer userId);

    /**
     * 保存分类，创建者和时间由业务层、数据库时间函数提供。
     */
    @Insert("""
    INSERT INTO category (
        category_name,
        category_alias,
        create_user,
        create_time,
        update_time
    )
    VALUES (
        #{categoryName},
        #{categoryAlias},
        #{createUser},
        NOW(),
        NOW()
    )
    """)
    void add(Category category);

    /**
     * 检查当前用户是否已创建同名分类。
     */
    @Select("""
    SELECT
        id,
        category_name AS categoryName,
        category_alias AS categoryAlias,
        create_user AS createUser,
        create_time AS createTime,
        update_time AS updateTime
    FROM category
    WHERE create_user = #{createUser}
      AND category_name = #{categoryName}
    """)
    Category findByUserCreate(Category category);

}
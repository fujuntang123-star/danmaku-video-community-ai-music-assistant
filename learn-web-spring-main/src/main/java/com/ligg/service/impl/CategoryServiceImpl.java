package com.ligg.service.impl;

import com.ligg.mapper.CategoryMapper;
import com.ligg.pojo.Category;
import com.ligg.service.CategoryService;
import com.ligg.utils.ThreadLocalUtil;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

/**
 * 分类业务实现。
 */
@Service
public class CategoryServiceImpl implements CategoryService {

    @Autowired
    private CategoryMapper categoryMapper;

    /**
     * 根据登录令牌中的用户编号查询分类。
     */
    @Override
    public List<Category> list() {
        Map<String, Object> claims = ThreadLocalUtil.get();

        if (claims == null || claims.get("id") == null) {
            throw new IllegalStateException("登录状态无效，请重新登录");
        }

        Integer userId = Integer.valueOf(
                String.valueOf(claims.get("id"))
        );

        return categoryMapper.list(userId);
    }


    /**
     * 新增分类时使用当前登录用户作为创建者。
     */
    @Override
    public void add(Category category) {
        Map<String, Object> claims = ThreadLocalUtil.get();

        if (claims == null || claims.get("id") == null) {
            throw new IllegalStateException("登录状态无效，请重新登录");
        }

        Integer userId = Integer.valueOf(
                String.valueOf(claims.get("id"))
        );

        // 不信任请求体传来的创建者编号
        category.setCreateUser(userId);
        categoryMapper.add(category);
    }

    /**
     * 检查当前登录用户是否已有同名分类。
     */
    @Override
    public Category findByCategoryUser(Category category) {
        Map<String, Object> claims = ThreadLocalUtil.get();

        if (claims == null || claims.get("id") == null) {
            throw new IllegalStateException("登录状态无效，请重新登录");
        }

        Integer userId = Integer.valueOf(
                String.valueOf(claims.get("id"))
        );

        category.setCreateUser(userId);
        return categoryMapper.findByUserCreate(category);
    }
}
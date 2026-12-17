package com.ligg.service;

import com.ligg.pojo.Category;

import java.util.List;

/**
 * 分类业务接口。
 */
public interface CategoryService {

    /**
     * 查询当前登录用户创建的分类。
     */
    List<Category> list();

    /**
     * 新增当前用户的分类。
     */
    void add(Category category);

    /**
     * 查询当前用户的同名分类。
     */
    Category findByCategoryUser(Category category);
}
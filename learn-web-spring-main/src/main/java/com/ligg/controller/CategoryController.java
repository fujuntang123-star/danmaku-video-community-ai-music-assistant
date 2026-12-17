package com.ligg.controller;

import com.ligg.pojo.Category;
import com.ligg.pojo.Result;
import com.ligg.service.CategoryService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 分类接口。
 */
@RestController
@RequestMapping("/category")
public class CategoryController {

    @Autowired
    private CategoryService categoryService;

    /**
     * 查询当前用户的全部分类。
     */
    @GetMapping
    public Result<List<Category>> list() {
        return Result.success(categoryService.list());
    }

    /**
     * 创建分类；同一用户下名称不能重复。
     */
    @PostMapping
    public Result<String> add(
            @RequestBody @Validated(Category.Add.class) Category category) {

        Category existing = categoryService.findByCategoryUser(category);

        if (existing != null) {
            return Result.error("名称重复");
        }

        categoryService.add(category);
        return Result.success();
    }
}
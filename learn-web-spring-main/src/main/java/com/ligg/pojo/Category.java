package com.ligg.pojo;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.groups.Default;
import java.time.LocalDateTime;

/**
 * 分类资料，对应 category 表。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class Category {


    // 分类主键
    private Integer id;

    // 分类名称
    @NotEmpty(groups = Add.class)
    private String categoryName;

    // 分类别名
    @NotEmpty(groups = Add.class)
    private String categoryAlias;

    // 创建分类的用户编号
    private Integer createUser;

    // 创建时间
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime createTime;

    // 最后更新时间
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime updateTime;

    /**
     * 新增分类时使用的校验分组。
     */
    public interface Add extends Default {
    }
}
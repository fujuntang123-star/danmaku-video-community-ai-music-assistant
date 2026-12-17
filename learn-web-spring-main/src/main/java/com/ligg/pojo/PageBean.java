package com.ligg.pojo;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 分页查询结果，结构沿用原项目。
 *
 * @param <T> 每条数据的类型
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class PageBean<T> {

    // 满足查询条件的总记录数，不只是当前页的数量
    private Long total;

    // 当前这一页的数据
    private List<T> items;
}
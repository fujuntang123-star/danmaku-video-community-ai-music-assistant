package com.ligg.pojo;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 统一响应结果。
 * T 表示本次响应中 data 字段的数据类型。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class Result<T> {

    // 业务状态码：沿用原项目，200 表示成功，401 表示失败
    private Integer code;

    // 提示信息，例如“操作成功”或具体的失败原因
    private String message;

    // 响应数据，具体类型由泛型 T 决定
    private T data;

    /**
     * 返回成功结果，并携带响应数据。
     * E 是这个静态方法自己的泛型参数。
     */
    public static <E> Result<E> success(E data) {
        return new Result<>(200, "操作成功", data);
    }

    /**
     * 返回成功结果，不携带响应数据。
     * 例如某些保存操作成功后，只需要告诉前端操作结果。
     */
    public static <T> Result<T> success() {
        return new Result<>(200, "操作成功", null);
    }

    /**
     * 返回失败结果，提示信息由调用方传入。
     * 业务状态码 401 沿用原项目的实际代码。
     */
    public static <T> Result<T> error(String message) {
        return new Result<>(401, message, null);
    }
}
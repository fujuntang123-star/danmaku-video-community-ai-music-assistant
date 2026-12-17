package com.ligg.exception;

import com.ligg.pojo.Result;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.validation.BindException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * 全局异常处理。
 * 将 Controller 请求处理中的异常转换为统一响应。
 */
@Slf4j
@RestControllerAdvice
public class GlobalException {

    /**
     * 处理对象参数绑定或校验失败。
     * 例如注册表单，以及后续修改资料时的字段校验。
     */
    @ExceptionHandler(BindException.class)
    public Result<String> handleBindException(BindException e) {
        // 读取一个字段错误，避免把整段异常信息返回给前端
        FieldError fieldError = e.getBindingResult().getFieldError();

        if (fieldError != null) {
            return Result.error(
                    fieldError.getField() + "："
                            + fieldError.getDefaultMessage()
            );
        }

        return Result.error("提交的数据不符合要求");
    }

    /**
     * 处理方法参数校验失败。
     * 例如登录密码上的 @Pattern、邮箱上的 @Email。
     */
    @ExceptionHandler(ConstraintViolationException.class)
    public Result<String> handleConstraintViolation(
            ConstraintViolationException e
    ) {
        // 取一个校验错误的提示信息返回
        for (ConstraintViolation<?> violation
                : e.getConstraintViolations()) {
            return Result.error(violation.getMessage());
        }

        return Result.error("请求参数不符合要求");
    }

    /**
     * 处理其他尚未单独分类的异常。
     */
    @ExceptionHandler(Exception.class)
    public Result<String> handleException(Exception e) {
        // 完整异常留在后端日志中，供开发时排查
        log.error("请求处理失败", e);

        // 前端显示统一提示，避免直接展示数据库等内部错误
        return Result.error("操作失败，请查看后端日志");
    }
}
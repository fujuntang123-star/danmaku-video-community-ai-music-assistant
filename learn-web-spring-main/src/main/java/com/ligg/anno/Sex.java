package com.ligg.anno;

import com.ligg.validation.SexValidation;
import jakarta.validation.Constraint;
import jakarta.validation.Payload;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 自定义性别校验注解。
 * 具体的判断逻辑交给 SexValidation 执行。
 */
// 生成 Javadoc 文档时，展示使用在字段上的 @Sex 注解
// 它负责文档展示，不负责执行校验
@Documented

// 限制 @Sex 的使用位置：只能标在字段上
// 例如可以写在 private Integer sex; 上面
@Target(ElementType.FIELD)

// 让 @Sex 注解信息保留到程序运行时
// 这样校验框架在运行时才能读取这个注解
@Retention(RetentionPolicy.RUNTIME)

// 将 @Sex 声明为一个参数校验约束，并关联具体的校验器
// 触发校验时，由 SexValidation 的 isValid() 方法判断字段值是否合法
@Constraint(validatedBy = SexValidation.class)
public @interface Sex {

    // 校验不通过时使用的默认提示信息
    String message() default "不允许的性别范围";

    // 指定该规则在哪些校验分组中执行
    Class<?>[] groups() default {};

    // 校验规则的附加元数据，本项目暂时使用默认空数组
    Class<? extends Payload>[] payload() default {};
}
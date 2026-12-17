package com.ligg.validation;

import com.ligg.anno.Sex;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

/**
 * @Sex 注解对应的校验器。
 * 沿用原项目的规则：允许 null，非空时只接受 0、1、2。
 */
public class SexValidation implements ConstraintValidator<Sex, Integer> {

    /**
     * @param value   被校验的字段值
     * @param context 校验上下文，可用于定制校验提示等
     * @return true 表示通过，false 表示不通过
     */
    @Override
    public boolean isValid(
            Integer value,
            ConstraintValidatorContext context
    ) {
        // 原项目允许该字段为空，这里保持一致
        if (value == null) {
            return true;
        }

        // 非空时，只允许原项目约定的三个值
        return value == 0 || value == 1 || value == 2;
    }
}
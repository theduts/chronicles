package com.chronicles.validation;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

@Documented
@Constraint(validatedBy = MaxJsonSizeValidator.class)
@Target({ElementType.FIELD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
public @interface MaxJsonSize {

    int bytes();

    String message() default "Os dados adicionais não podem exceder 64 KB";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}

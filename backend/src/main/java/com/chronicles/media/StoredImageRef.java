package com.chronicles.media;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

@Documented
@Constraint(validatedBy = StoredImageRefFormatValidator.class)
@Target({ElementType.FIELD, ElementType.PARAMETER})
@Retention(RetentionPolicy.RUNTIME)
public @interface StoredImageRef {

    String message() default "Imagem inválida. Envie o arquivo ou importe o link pelo app.";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}

package com.chronicles.validation;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

import java.util.Optional;

public class ValidUsernameValidator implements ConstraintValidator<ValidUsername, String> {

    @Override
    public boolean isValid(String value, ConstraintValidatorContext context) {
        // Deixa @NotBlank tratar nulos/vazios para evitar mensagens duplicadas
        if (value == null || value.isBlank()) {
            return true;
        }
        Optional<String> error = UsernamePolicy.validate(value);
        if (error.isEmpty()) {
            return true;
        }
        context.disableDefaultConstraintViolation();
        context.buildConstraintViolationWithTemplate(error.get()).addConstraintViolation();
        return false;
    }
}

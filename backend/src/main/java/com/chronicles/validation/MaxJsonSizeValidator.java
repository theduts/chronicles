package com.chronicles.validation;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

public class MaxJsonSizeValidator implements ConstraintValidator<MaxJsonSize, Object> {

    private static final ObjectMapper OBJECT_MAPPER = JsonMapper.builder().findAndAddModules().build();

    private int bytes;

    @Override
    public void initialize(MaxJsonSize constraintAnnotation) {
        this.bytes = constraintAnnotation.bytes();
    }

    @Override
    public boolean isValid(Object value, ConstraintValidatorContext context) {
        if (value == null) {
            return true;
        }
        try {
            return OBJECT_MAPPER.writeValueAsBytes(value).length <= bytes;
        } catch (Exception e) {
            return false;
        }
    }
}

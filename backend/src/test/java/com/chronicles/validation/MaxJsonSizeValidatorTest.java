package com.chronicles.validation;

import jakarta.validation.Payload;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.annotation.Annotation;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class MaxJsonSizeValidatorTest {

    private MaxJsonSize createAnnotation(int bytes) {
        return new MaxJsonSize() {
            @Override
            public Class<? extends Annotation> annotationType() {
                return MaxJsonSize.class;
            }

            @Override
            public int bytes() {
                return bytes;
            }

            @Override
            public String message() {
                return "Tamanho excedido";
            }

            @Override
            public Class<?>[] groups() {
                return new Class<?>[0];
            }

            @Override
            public Class<? extends Payload>[] payload() {
                return new Class[0];
            }
        };
    }

    @Test
    @DisplayName("null value is considered valid")
    void nullIsValid() {
        MaxJsonSizeValidator validator = new MaxJsonSizeValidator();
        validator.initialize(createAnnotation(100));
        assertThat(validator.isValid(null, null)).isTrue();
    }

    @Test
    @DisplayName("exact bytes boundary test: length L valid with bytes=L, invalid with bytes=L-1")
    void exactBytesBoundary() throws Exception {
        Map<String, String> data = Map.of("key", "value");
        com.fasterxml.jackson.databind.ObjectMapper mapper = com.fasterxml.jackson.databind.json.JsonMapper.builder().findAndAddModules().build();
        byte[] bytes = mapper.writeValueAsBytes(data);
        int exactLength = bytes.length;

        MaxJsonSizeValidator validatorExact = new MaxJsonSizeValidator();
        validatorExact.initialize(createAnnotation(exactLength));
        assertThat(validatorExact.isValid(data, null)).isTrue();

        MaxJsonSizeValidator validatorBelow = new MaxJsonSizeValidator();
        validatorBelow.initialize(createAnnotation(exactLength - 1));
        assertThat(validatorBelow.isValid(data, null)).isFalse();

        MaxJsonSizeValidator validatorAbove = new MaxJsonSizeValidator();
        validatorAbove.initialize(createAnnotation(exactLength + 1));
        assertThat(validatorAbove.isValid(data, null)).isTrue();
    }
}

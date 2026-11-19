package com.chronicles.media;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

public class StoredImageRefFormatValidator implements ConstraintValidator<StoredImageRef, String> {

    @Override
    public boolean isValid(String value, ConstraintValidatorContext context) {
        if (value == null || value.isBlank()) {
            return true;
        }
        return MediaAssetService.STORAGE_KEY_PATTERN.matcher(value.trim()).matches();
    }
}

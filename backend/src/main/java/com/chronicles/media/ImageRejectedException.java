package com.chronicles.media;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

public class ImageRejectedException extends ResponseStatusException {
    public ImageRejectedException(String reason) {
        super(HttpStatus.BAD_REQUEST, reason);
    }
}

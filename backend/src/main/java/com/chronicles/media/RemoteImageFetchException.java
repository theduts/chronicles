package com.chronicles.media;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

public class RemoteImageFetchException extends ResponseStatusException {

    public RemoteImageFetchException(String reason) {
        super(HttpStatus.BAD_REQUEST, reason);
    }
}

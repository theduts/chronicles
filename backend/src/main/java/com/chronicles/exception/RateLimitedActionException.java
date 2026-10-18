package com.chronicles.exception;

import lombok.Getter;

/** 429 parametrizável: mensagem e tempo de espera vêm de quem lança (convites e /join). */
@Getter
public class RateLimitedActionException extends RuntimeException {

    private final String detail;
    private final long retryAfterSeconds;

    public RateLimitedActionException(String detail, long retryAfterSeconds) {
        super(detail);
        this.detail = detail;
        this.retryAfterSeconds = retryAfterSeconds;
    }
}

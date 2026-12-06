package com.chronicles.exception;

import lombok.Getter;

/** 429 parametrizável: mensagem e tempo de espera vêm de quem lança (convites e /join). */
@Getter
public class RateLimitedActionException extends RuntimeException {

    private final String detail;
    private final long retryAfterSeconds;
    private final String code;

    public RateLimitedActionException(String detail, long retryAfterSeconds) {
        this(detail, retryAfterSeconds, null);
    }

    public RateLimitedActionException(String detail, long retryAfterSeconds, String code) {
        super(detail);
        this.detail = detail;
        this.retryAfterSeconds = retryAfterSeconds;
        this.code = code;
    }
}

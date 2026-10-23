package com.chronicles.exception;

import lombok.Getter;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/**
 * ResponseStatusException com um código estável de máquina, devolvido no campo {@code code} do ProblemDetail.
 * O cliente decide o comportamento por ele, nunca pelo texto da mensagem (IN-04).
 */
@Getter
public class CodedResponseStatusException extends ResponseStatusException {

    /** 409: a campanha já tem o máximo de jogadores. */
    public static final String CAMPAIGN_FULL = "CAMPAIGN_FULL";

    private final String code;

    public CodedResponseStatusException(HttpStatus status, String reason, String code) {
        super(status, reason);
        this.code = code;
    }
}

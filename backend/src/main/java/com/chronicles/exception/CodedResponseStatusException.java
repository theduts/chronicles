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

    /** 400: a chave de imagem é inválida, já está em uso, expirada ou fora de escopo (NW-02). */
    public static final String IMAGE_REJECTED = "IMAGE_REJECTED";

    private final String code;

    public CodedResponseStatusException(HttpStatus status, String reason, String code) {
        super(status, reason);
        this.code = code;
    }
}

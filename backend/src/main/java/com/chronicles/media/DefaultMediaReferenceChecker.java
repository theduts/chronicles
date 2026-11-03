package com.chronicles.media;

import org.springframework.stereotype.Component;

/**
 * Implementação padrão de segurança para a Fase 11 (D-07).
 * Trata toda chave como referenciada para impedir que o job semanal expurgue
 * imagens legítimas antes da migração de referências da Fase 12.
 */
@Component
public class DefaultMediaReferenceChecker implements MediaReferenceChecker {

    @Override
    public boolean isReferenced(String storageKey) {
        return true;
    }
}

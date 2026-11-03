package com.chronicles.media;

/**
 * Ponto de extensão para verificar se uma chave de mídia está referenciada em alguma entidade do sistema.
 * Na Fase 11, a implementação padrão considera tudo como referenciado (D-07).
 * A verificação real é introduzida na Fase 12.
 */
public interface MediaReferenceChecker {

    boolean isReferenced(String storageKey);
}

package com.chronicles.media;

/**
 * Ponto de extensão para verificar se uma chave de mídia está referenciada em alguma entidade do sistema.
 * A implementação oficial {@link EntityMediaReferenceChecker} consulta as tabelas de entidades via {@link ImageReferenceRegistry}.
 */
public interface MediaReferenceChecker {

    boolean isReferenced(String storageKey);
}

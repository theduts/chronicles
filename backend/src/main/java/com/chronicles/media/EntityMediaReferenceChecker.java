package com.chronicles.media;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Verificador real de referências de mídia em entidades do sistema (D-14).
 * Consulta o {@link ImageReferenceRegistry} para determinar se uma chave de armazenamento
 * está em uso em alguma das cinco colunas oficiais de imagem.
 * <p>
 * Não possui blocos try/catch: erros de banco propagam como exceção, garantindo
 * que os jobs de limpeza e reconciliação tratem falhas como "referenciado" e nunca apaguem
 * imagens por engano.
 */
@Component
@RequiredArgsConstructor
public class EntityMediaReferenceChecker implements MediaReferenceChecker {

    private final ImageReferenceRegistry imageReferenceRegistry;

    @Override
    @Transactional(readOnly = true)
    public boolean isReferenced(String storageKey) {
        return imageReferenceRegistry.isReferenced(storageKey);
    }
}

package com.chronicles.media;

import com.chronicles.domain.MediaUploadAttempt;
import com.chronicles.exception.RateLimitedActionException;
import com.chronicles.repository.MediaUploadAttemptRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/**
 * Limite de 30 envios de imagem por hora por usuário (FR-IMG-05, D-08, D-10).
 * Toda tentativa conta, inclusive requisições recusadas por validação de arquivo,
 * SSRF, tamanho, formato ou cotas de espaço (D-09).
 * Janela deslizante estrita de 1 hora: com 30 linhas após (agora - 1h), a próxima
 * é recusada sem gravar nova linha.
 */
@Service
@RequiredArgsConstructor
public class MediaUploadRateLimitService {

    public static final int MAX_UPLOADS_PER_HOUR = 30;
    public static final Duration WINDOW = Duration.ofHours(1);
    public static final String LIMIT_DETAIL = "Você atingiu o limite de 30 envios de imagem por hora. Tente novamente mais tarde.";

    private final MediaUploadAttemptRepository mediaUploadAttemptRepository;
    private final Clock clock;

    /**
     * Executa a checagem sob trava advisory do usuário e grava a tentativa em transação curta própria.
     * Como o orquestrador MediaUploadService não é transacional, esta transação commita a tentativa
     * imediatamente, garantindo que falhas posteriores não revertam o registro (D-08, D-09).
     */
    @Transactional
    public void checkAndRecord(UUID userId) {
        mediaUploadAttemptRepository.lockUser("media-upload-attempts:" + userId);

        Instant now = clock.instant();
        Instant cutoff = now.minus(WINDOW);

        if (mediaUploadAttemptRepository.countByUserIdAndCreatedAtAfter(userId, cutoff) >= MAX_UPLOADS_PER_HOUR) {
            long retryAfter = mediaUploadAttemptRepository.findFirstByUserIdAndCreatedAtAfterOrderByCreatedAtAsc(userId, cutoff)
                    .map(oldest -> secondsCeil(Duration.between(now, oldest.getCreatedAt().plus(WINDOW))))
                    .orElse(1L);
            throw new RateLimitedActionException(LIMIT_DETAIL, Math.max(1, retryAfter));
        }

        mediaUploadAttemptRepository.save(MediaUploadAttempt.builder()
                .userId(userId)
                .createdAt(now)
                .build());
    }

    private static long secondsCeil(Duration duration) {
        long seconds = duration.getSeconds();
        return duration.getNano() > 0 ? seconds + 1 : seconds;
    }
}

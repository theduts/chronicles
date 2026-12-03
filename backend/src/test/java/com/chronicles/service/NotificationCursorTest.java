package com.chronicles.service;

import com.chronicles.domain.Notification;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class NotificationCursorTest {

    @Test
    @DisplayName("encode seguido de decode preserva read, createdAt com precisão de micros e id")
    void encodeAndDecodePreservesFields() {
        Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
        UUID id = UUID.randomUUID();

        NotificationCursor cursor = new NotificationCursor(false, now, id);
        String encoded = cursor.encode();
        assertThat(encoded).isNotEmpty();

        NotificationCursor decoded = NotificationCursor.decode(encoded);
        assertThat(decoded.read()).isFalse();
        assertThat(decoded.createdAt()).isEqualTo(now);
        assertThat(decoded.id()).isEqualTo(id);

        Notification notification = Notification.builder()
                .id(id)
                .read(true)
                .createdAt(now)
                .build();
        NotificationCursor fromNotif = NotificationCursor.from(notification);
        assertThat(fromNotif.read()).isTrue();
        assertThat(fromNotif.createdAt()).isEqualTo(now);
        assertThat(fromNotif.id()).isEqualTo(id);
    }

    @Test
    @DisplayName("decode com entradas inválidas lança ResponseStatusException 400 com razão 'Cursor inválido.'")
    void decodeInvalidInputsThrowsBadRequest() {
        // 1. Caracteres inválidos Base64
        assertThatThrownBy(() -> NotificationCursor.decode("%%%"))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> {
                    ResponseStatusException rse = (ResponseStatusException) ex;
                    assertThat(rse.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(rse.getReason()).isEqualTo("Cursor inválido.");
                });

        // 2. Base64 válido com apenas 2 campos
        String twoFields = Base64.getUrlEncoder().withoutPadding().encodeToString("true|123456".getBytes(StandardCharsets.UTF_8));
        assertThatThrownBy(() -> NotificationCursor.decode(twoFields))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> assertThat(((ResponseStatusException) ex).getReason()).isEqualTo("Cursor inválido."));

        // 3. UUID inválido
        String badUuid = Base64.getUrlEncoder().withoutPadding().encodeToString("false|123456789|not-a-uuid".getBytes(StandardCharsets.UTF_8));
        assertThatThrownBy(() -> NotificationCursor.decode(badUuid))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> assertThat(((ResponseStatusException) ex).getReason()).isEqualTo("Cursor inválido."));

        // 4. Timestamp não-numérico
        String badTimestamp = Base64.getUrlEncoder().withoutPadding().encodeToString(("true|abc|" + UUID.randomUUID()).getBytes(StandardCharsets.UTF_8));
        assertThatThrownBy(() -> NotificationCursor.decode(badTimestamp))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> assertThat(((ResponseStatusException) ex).getReason()).isEqualTo("Cursor inválido."));

        // 5. String nula ou em branco
        assertThatThrownBy(() -> NotificationCursor.decode(null))
                .isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() -> NotificationCursor.decode("   "))
                .isInstanceOf(ResponseStatusException.class);
    }

    @Test
    @DisplayName("WR-07: timestamps fora dos limites aceitos pelo PostgreSQL retornam 400 e limites exatos são válidos")
    void decodeOutOfRangeTimestampsThrowsBadRequest() {
        UUID id = UUID.randomUUID();

        // Limites exatos são válidos
        String epochMin = Base64.getUrlEncoder().withoutPadding()
                .encodeToString(("false|0|" + id).getBytes(StandardCharsets.UTF_8));
        assertThat(NotificationCursor.decode(epochMin).createdAt()).isEqualTo(Instant.EPOCH);

        String epochMax = Base64.getUrlEncoder().withoutPadding()
                .encodeToString(("true|" + NotificationCursor.MAX_EPOCH_MICROS + "|" + id).getBytes(StandardCharsets.UTF_8));
        assertThat(NotificationCursor.decode(epochMax).createdAt())
                .isEqualTo(Instant.parse("9999-12-31T23:59:59.999999Z"));

        // Valores fora dos limites lançam 400 "Cursor inválido."
        long[] invalidMicros = {
                -1L,
                -900_000_000_000_000_000L,
                Long.MIN_VALUE,
                NotificationCursor.MAX_EPOCH_MICROS + 1L,
                Long.MAX_VALUE
        };
        for (long micros : invalidMicros) {
            String encoded = Base64.getUrlEncoder().withoutPadding()
                    .encodeToString(("false|" + micros + "|" + id).getBytes(StandardCharsets.UTF_8));
            assertThatThrownBy(() -> NotificationCursor.decode(encoded))
                    .isInstanceOf(ResponseStatusException.class)
                    .satisfies(ex -> {
                        ResponseStatusException rse = (ResponseStatusException) ex;
                        assertThat(rse.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
                        assertThat(rse.getReason()).isEqualTo("Cursor inválido.");
                    });
        }
    }
}

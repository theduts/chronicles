package com.chronicles.service;

import com.chronicles.domain.Notification;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.UUID;

public record NotificationCursor(boolean read, Instant createdAt, UUID id) {

    static final long MAX_EPOCH_MICROS = 253_402_300_799_999_999L; // 9999-12-31T23:59:59.999999Z

    public String encode() {
        long epochMicros = ChronoUnit.MICROS.between(Instant.EPOCH, createdAt);
        String raw = read + "|" + epochMicros + "|" + id;
        return Base64.getUrlEncoder().withoutPadding().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
    }

    public static NotificationCursor decode(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Cursor inválido.");
        }
        try {
            byte[] bytes = Base64.getUrlDecoder().decode(raw);
            String decoded = new String(bytes, StandardCharsets.UTF_8);
            String[] parts = decoded.split("\\|", -1);
            if (parts.length != 3) {
                throw new IllegalArgumentException("Número incorreto de campos no cursor");
            }
            if (!"true".equals(parts[0]) && !"false".equals(parts[0])) {
                throw new IllegalArgumentException("Flag read inválida");
            }
            boolean read = Boolean.parseBoolean(parts[0]);
            long epochMicros = Long.parseLong(parts[1]);
            if (epochMicros < 0 || epochMicros > MAX_EPOCH_MICROS) {
                throw new IllegalArgumentException("Timestamp fora dos limites");
            }
            Instant createdAt = Instant.EPOCH.plus(epochMicros, ChronoUnit.MICROS);
            UUID id = UUID.fromString(parts[2]);
            return new NotificationCursor(read, createdAt, id);
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Cursor inválido.");
        }
    }

    public static NotificationCursor from(Notification n) {
        return new NotificationCursor(n.isRead(), n.getCreatedAt(), n.getId());
    }
}

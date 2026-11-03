package com.chronicles.domain;

import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;
import java.util.UUID;

/**
 * Registro de tentativa de envio de imagem (upload multipart ou importação por URL).
 * Cada linha conta para o limite compartilhado de 30 envios por hora por usuário (FR-IMG-05, D-08, D-10).
 */
@Entity
@Table(name = "media_upload_attempts")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class MediaUploadAttempt {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;
}

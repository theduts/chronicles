package com.chronicles.domain;

import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;
import java.util.UUID;

/** Contador de códigos de convite inválidos no /join, uma linha por usuário (D-17, D-18). */
@Entity
@Table(name = "join_attempts")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class JoinAttempt {

    @Id
    @Column(name = "user_id")
    private UUID userId;

    @Column(name = "attempt_count", nullable = false)
    private int attemptCount;

    @Column(name = "blocked_until")
    private Instant blockedUntil;

    // Definidos pelo serviço a partir do Clock (sem timestamp do Hibernate) para o tempo ser controlável (D-19)
    @Column(name = "first_attempt_at", nullable = false)
    private Instant firstAttemptAt;

    @Column(name = "last_attempt_at", nullable = false)
    private Instant lastAttemptAt;
}

package com.chronicles.domain;

import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;
import java.util.UUID;

/** Contador de tentativas falhas no DELETE /api/users/me, uma linha por usuário. */
@Entity
@Table(name = "account_deletion_attempts")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AccountDeletionAttempt {

    @Id
    @Column(name = "user_id")
    private UUID userId;

    @Column(name = "attempt_count", nullable = false)
    private int attemptCount;

    @Column(name = "blocked_until")
    private Instant blockedUntil;

    @Column(name = "first_attempt_at", nullable = false)
    private Instant firstAttemptAt;

    @Column(name = "last_attempt_at", nullable = false)
    private Instant lastAttemptAt;
}

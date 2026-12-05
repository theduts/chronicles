package com.chronicles.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "credential_change_attempts")
@IdClass(CredentialChangeAttemptId.class)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CredentialChangeAttempt {

    public static final String KIND_PASSWORD_CHECK = "PASSWORD_CHECK";
    public static final String KIND_EMAIL_CHANGE = "EMAIL_CHANGE";
    public static final String KIND_USERNAME_CHANGE = "USERNAME_CHANGE";

    @Id
    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Id
    @Column(name = "kind", nullable = false, length = 32)
    private String kind;

    @Column(name = "attempt_count", nullable = false)
    @Builder.Default
    private int attemptCount = 0;

    @Column(name = "blocked_until")
    private Instant blockedUntil;

    @Column(name = "first_attempt_at", nullable = false)
    private Instant firstAttemptAt;

    @Column(name = "last_attempt_at", nullable = false)
    private Instant lastAttemptAt;
}

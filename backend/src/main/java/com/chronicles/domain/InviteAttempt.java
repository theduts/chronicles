package com.chronicles.domain;

import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;
import java.util.UUID;

/** Uma tentativa de convidar (D-21): cada linha conta para o limite de 10 convites por hora do Mestre. */
@Entity
@Table(name = "invite_attempts")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class InviteAttempt {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    // Definido pelo servico a partir do Clock (sem timestamp do Hibernate) para o tempo ser controlavel
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;
}

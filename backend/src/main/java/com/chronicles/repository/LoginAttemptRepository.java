package com.chronicles.repository;

import com.chronicles.domain.LoginAttempt;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface LoginAttemptRepository extends JpaRepository<LoginAttempt, UUID> {

    Optional<LoginAttempt> findByIpAddressAndIdentifier(String ipAddress, String identifier);

    /**
     * Registra uma falha de forma atômica (upsert) e devolve o novo {@code attempt_count}.
     * Evita o read-modify-write, que perdia incrementos em requisições paralelas e violava
     * {@code uq_login_attempts_ip_identifier} quando duas primeiras falhas chegavam juntas.
     *
     * <p>Janela de contagem: o contador só é zerado (voltando a 1) quando <b>não há bloqueio ativo</b> e a última
     * tentativa ({@code last_attempt_at}) é mais antiga que {@code windowStart}. Zerar pelo {@code first_attempt_at}
     * derrubaria os níveis progressivos de quem ataca devagar e sem parar.
     */
    @org.springframework.data.jpa.repository.Query(value = """
            INSERT INTO login_attempts (id, ip_address, identifier, attempt_count, first_attempt_at, last_attempt_at)
            VALUES (gen_random_uuid(), :ipAddress, :identifier, 1, :now, :now)
            ON CONFLICT (ip_address, identifier)
            DO UPDATE SET
                attempt_count = CASE
                    WHEN (login_attempts.blocked_until IS NULL OR login_attempts.blocked_until <= :now)
                         AND login_attempts.last_attempt_at < :windowStart
                    THEN 1 ELSE login_attempts.attempt_count + 1 END,
                first_attempt_at = CASE
                    WHEN (login_attempts.blocked_until IS NULL OR login_attempts.blocked_until <= :now)
                         AND login_attempts.last_attempt_at < :windowStart
                    THEN EXCLUDED.first_attempt_at ELSE login_attempts.first_attempt_at END,
                blocked_until = CASE
                    WHEN (login_attempts.blocked_until IS NULL OR login_attempts.blocked_until <= :now)
                         AND login_attempts.last_attempt_at < :windowStart
                    THEN NULL ELSE login_attempts.blocked_until END,
                last_attempt_at = EXCLUDED.last_attempt_at
            RETURNING attempt_count
            """, nativeQuery = true)
    int incrementFailure(@org.springframework.data.repository.query.Param("ipAddress") String ipAddress,
                         @org.springframework.data.repository.query.Param("identifier") String identifier,
                         @org.springframework.data.repository.query.Param("now") Instant now,
                         @org.springframework.data.repository.query.Param("windowStart") Instant windowStart);

    /**
     * Variante de janela fixa para as camadas agregadas (por IP, por conta e de cadastro), que significam
     * "N tentativas em X minutos": o contador recomeça quando a janela aberta pela <b>primeira</b> tentativa
     * ({@code first_attempt_at}) passou e não há bloqueio ativo. Com a regra de {@link #incrementFailure}, um IP
     * com tráfego contínuo (ex.: CGNAT) nunca zeraria e acabaria bloqueado por erros acumulados ao longo de dias.
     */
    @org.springframework.data.jpa.repository.Query(value = """
            INSERT INTO login_attempts (id, ip_address, identifier, attempt_count, first_attempt_at, last_attempt_at)
            VALUES (gen_random_uuid(), :ipAddress, :identifier, 1, :now, :now)
            ON CONFLICT (ip_address, identifier)
            DO UPDATE SET
                attempt_count = CASE
                    WHEN (login_attempts.blocked_until IS NULL OR login_attempts.blocked_until <= :now)
                         AND login_attempts.first_attempt_at < :windowStart
                    THEN 1 ELSE login_attempts.attempt_count + 1 END,
                first_attempt_at = CASE
                    WHEN (login_attempts.blocked_until IS NULL OR login_attempts.blocked_until <= :now)
                         AND login_attempts.first_attempt_at < :windowStart
                    THEN EXCLUDED.first_attempt_at ELSE login_attempts.first_attempt_at END,
                blocked_until = CASE
                    WHEN (login_attempts.blocked_until IS NULL OR login_attempts.blocked_until <= :now)
                         AND login_attempts.first_attempt_at < :windowStart
                    THEN NULL ELSE login_attempts.blocked_until END,
                last_attempt_at = EXCLUDED.last_attempt_at
            RETURNING attempt_count
            """, nativeQuery = true)
    int incrementFailureFixedWindow(@org.springframework.data.repository.query.Param("ipAddress") String ipAddress,
                                    @org.springframework.data.repository.query.Param("identifier") String identifier,
                                    @org.springframework.data.repository.query.Param("now") Instant now,
                                    @org.springframework.data.repository.query.Param("windowStart") Instant windowStart);

    /**
     * Aplica o bloqueio sem nunca encurtar um bloqueio maior já gravado por uma requisição concorrente.
     */
    @Modifying
    @org.springframework.data.jpa.repository.Query(value = """
            UPDATE login_attempts
            SET blocked_until = GREATEST(COALESCE(blocked_until, :blockedUntil), :blockedUntil)
            WHERE ip_address = :ipAddress AND identifier = :identifier
            """, nativeQuery = true)
    int extendBlock(@org.springframework.data.repository.query.Param("ipAddress") String ipAddress,
                    @org.springframework.data.repository.query.Param("identifier") String identifier,
                    @org.springframework.data.repository.query.Param("blockedUntil") Instant blockedUntil);

    @Modifying
    @Transactional
    long deleteByLastAttemptAtBefore(Instant cutoff);

    @Modifying(flushAutomatically = true)
    @org.springframework.data.jpa.repository.Query("DELETE FROM LoginAttempt l WHERE LOWER(l.identifier) IN :identifiers")
    int deleteByIdentifierInIgnoreCase(@org.springframework.data.repository.query.Param("identifiers") java.util.Collection<String> identifiers);
}

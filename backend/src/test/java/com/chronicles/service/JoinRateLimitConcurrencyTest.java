package com.chronicles.service;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Sem @Transactional de propósito: as duas threads precisam de transações independentes no banco real.
 * Cobre a corrida entre a reserva da tentativa (cria a linha e trava) e o recordSuccess (apaga a linha),
 * que já virou 500 por violação da chave primária (WR-02 da primeira revisão).
 */
@SpringBootTest
class JoinRateLimitConcurrencyTest {

    private static final int ROUNDS = 40;

    @Autowired
    private JoinRateLimitService joinRateLimitService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private final List<UUID> userIds = new ArrayList<>();

    @AfterEach
    void tearDown() {
        for (UUID id : userIds) {
            jdbcTemplate.update("DELETE FROM join_attempts WHERE user_id = ?", id);
        }
    }

    private void seedRow(UUID userId, int count) {
        jdbcTemplate.update(
                "INSERT INTO join_attempts (user_id, attempt_count, first_attempt_at, last_attempt_at) "
                        + "VALUES (?, ?, now(), now())", userId, count);
    }

    @Test
    @DisplayName("reserveAttempt racing recordSuccess never fails and ends in a consistent state")
    void shouldSurviveReserveRacingSuccess() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            for (int round = 0; round < ROUNDS; round++) {
                UUID userId = UUID.randomUUID();
                userIds.add(userId);
                // rounds pares começam sem linha (a reserva cria e trava), ímpares com a linha já existente
                if (round % 2 == 1) {
                    seedRow(userId, 1);
                }
                CyclicBarrier barrier = new CyclicBarrier(2);

                Callable<Integer> reserve = () -> {
                    barrier.await(5, TimeUnit.SECONDS);
                    return joinRateLimitService.reserveAttempt(userId);
                };
                Callable<Integer> success = () -> {
                    barrier.await(5, TimeUnit.SECONDS);
                    joinRateLimitService.recordSuccess(userId);
                    return 0;
                };
                Future<Integer> reserved = pool.submit(reserve);
                Future<Integer> succeeded = pool.submit(success);

                // get() relança qualquer exceção da thread: uma violação de PK ou linha sumida falharia aqui
                int count = reserved.get(15, TimeUnit.SECONDS);
                succeeded.get(15, TimeUnit.SECONDS);

                // a reserva ou veio antes do delete (e foi apagada) ou depois (e a linha ficou com a tentativa dela)
                Integer stored = jdbcTemplate.query(
                        "SELECT attempt_count FROM join_attempts WHERE user_id = ?",
                        rs -> rs.next() ? rs.getInt(1) : null, userId);
                if (stored != null) {
                    assertThat(stored).isEqualTo(count);
                }
                assertThat(count).isBetween(1, 2);
            }
        } finally {
            pool.shutdownNow();
        }
    }
}

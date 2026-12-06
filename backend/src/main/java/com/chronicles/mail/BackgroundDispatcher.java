package com.chronicles.mail;

import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * Executa o fluxo de recuperação de senha depois que a resposta HTTP já foi enviada. Assim o tempo de resposta
 * é o mesmo exista a conta ou não (o SMTP leva segundos), sem revelar quais e-mails têm cadastro.
 *
 * <p>Pool pequeno e fila limitada de propósito: sob inundação de pedidos o excedente é descartado com log, em vez
 * de acumular memória ou estourar o limite diário do provedor de e-mail. Com {@code chronicles.mail.async=false}
 * (testes) a tarefa roda na própria thread de quem chamou.
 *
 * <p>Não é um bean {@code Executor} de propósito: isso desligaria o {@code applicationTaskExecutor} do Spring Boot.
 */
@Slf4j
@Component
public class BackgroundDispatcher {

    private static final int POOL_SIZE = 2;
    private static final int QUEUE_CAPACITY = 50;

    private final ThreadPoolExecutor executor;

    public BackgroundDispatcher(@Value("${chronicles.mail.async:true}") boolean async) {
        this.executor = async ? newExecutor() : null;
    }

    public void dispatch(Runnable task) {
        if (executor == null) {
            task.run();
            return;
        }
        try {
            executor.execute(task);
        } catch (RejectedExecutionException ex) {
            log.warn("[PasswordReset] fila de envio cheia: tarefa descartada");
        }
    }

    @PreDestroy
    void shutdown() {
        if (executor == null) {
            return;
        }
        executor.shutdown();
        try {
            if (!executor.awaitTermination(10, TimeUnit.SECONDS)) {
                executor.shutdownNow();
            }
        } catch (InterruptedException ex) {
            executor.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }

    private static ThreadPoolExecutor newExecutor() {
        return new ThreadPoolExecutor(
                POOL_SIZE, POOL_SIZE, 30, TimeUnit.SECONDS,
                new ArrayBlockingQueue<>(QUEUE_CAPACITY),
                runnable -> {
                    Thread thread = new Thread(runnable, "password-reset-mail");
                    thread.setDaemon(true);
                    return thread;
                },
                new ThreadPoolExecutor.AbortPolicy());
    }
}

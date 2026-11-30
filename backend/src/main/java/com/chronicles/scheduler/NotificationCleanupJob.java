package com.chronicles.scheduler;

import com.chronicles.repository.NotificationRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

@Slf4j
@Component
@RequiredArgsConstructor
public class NotificationCleanupJob {

    public static final Duration READ_RETENTION = Duration.ofDays(7);
    public static final Duration UNREAD_RETENTION = Duration.ofDays(60);

    private final NotificationRepository notificationRepository;
    private final Clock clock;

    @Scheduled(cron = "0 0 3 * * *")
    @Transactional
    public void cleanup() {
        Instant now = clock.instant();

        int read = notificationRepository.deleteReadBefore(now.minus(READ_RETENTION));
        int unread = notificationRepository.deleteUnreadCreatedBefore(now.minus(UNREAD_RETENTION));

        log.info("Limpeza de notificações concluída: {} lidas e {} não lidas removidas", read, unread);
    }
}

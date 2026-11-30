package com.chronicles.scheduler;

import com.chronicles.domain.Notification;
import com.chronicles.domain.NotificationType;
import com.chronicles.domain.Role;
import com.chronicles.domain.User;
import com.chronicles.repository.NotificationRepository;
import com.chronicles.repository.UserRepository;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.transaction.annotation.Transactional;

import java.lang.reflect.Method;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

@SpringBootTest
@Transactional
class NotificationCleanupJobTest {

    @Autowired
    private NotificationRepository notificationRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private EntityManager entityManager;

    @Test
    @DisplayName("cleanup passes 7d (readAt) and 60d (createdAt) cutoffs to repository")
    void shouldPassCorrectCutoffsToRepository() {
        NotificationRepository mockRepo = mock(NotificationRepository.class);
        Instant now = Instant.parse("2026-10-15T12:00:00Z");
        NotificationCleanupJob unit = new NotificationCleanupJob(mockRepo, Clock.fixed(now, ZoneOffset.UTC));

        unit.cleanup();

        ArgumentCaptor<Instant> readCaptor = ArgumentCaptor.forClass(Instant.class);
        ArgumentCaptor<Instant> unreadCaptor = ArgumentCaptor.forClass(Instant.class);

        verify(mockRepo).deleteReadBefore(readCaptor.capture());
        verify(mockRepo).deleteUnreadCreatedBefore(unreadCaptor.capture());

        assertThat(readCaptor.getValue()).isEqualTo(now.minus(Duration.ofDays(7)));
        assertThat(unreadCaptor.getValue()).isEqualTo(now.minus(Duration.ofDays(60)));
    }

    @Test
    @DisplayName("cleanup has @Scheduled with cron '0 0 3 * * *'")
    void shouldHaveExpectedCronAnnotation() throws NoSuchMethodException {
        Method method = NotificationCleanupJob.class.getMethod("cleanup");
        Scheduled scheduled = method.getAnnotation(Scheduled.class);
        assertThat(scheduled).isNotNull();
        assertThat(scheduled.cron()).isEqualTo("0 0 3 * * *");
    }

    private User newUser() {
        String unique = UUID.randomUUID().toString().substring(0, 8);
        return userRepository.save(User.builder()
                .username("clean_u_" + unique)
                .email("clean_" + unique + "@chronicles.com")
                .passwordHash("hashed")
                .role(Role.ROLE_USER)
                .isActive(true)
                .build());
    }

    @Test
    @DisplayName("cleanup deletes rows exceeding retention boundaries, preserves valid rows and is idempotent")
    void shouldDeleteOnlyExpiredNotificationsAndBeIdempotent() {
        User user = newUser();
        Instant t = Instant.parse("2026-10-15T12:00:00Z");
        Clock fixedClock = Clock.fixed(t, ZoneOffset.UTC);
        NotificationCleanupJob job = new NotificationCleanupJob(notificationRepository, fixedClock);

        // 1. Read row with readAt = T - 7d - 1m -> DELETE
        Notification expiredRead = notificationRepository.save(Notification.builder()
                .recipientUserId(user.getId())
                .type(NotificationType.PLAYER_JOINED)
                .read(true)
                .createdAt(t.minus(Duration.ofDays(10)))
                .readAt(t.minus(Duration.ofDays(7)).minus(Duration.ofMinutes(1)))
                .build());

        // 2. Read row with readAt = T - 7d + 1m -> KEEP
        Notification freshRead = notificationRepository.save(Notification.builder()
                .recipientUserId(user.getId())
                .type(NotificationType.PLAYER_JOINED)
                .read(true)
                .createdAt(t.minus(Duration.ofDays(8)))
                .readAt(t.minus(Duration.ofDays(7)).plus(Duration.ofMinutes(1)))
                .build());

        // 3. Unread row with createdAt = T - 60d - 1m -> DELETE
        Notification expiredUnread = notificationRepository.save(Notification.builder()
                .recipientUserId(user.getId())
                .type(NotificationType.PLAYER_JOINED)
                .read(false)
                .createdAt(t.minus(Duration.ofDays(60)).minus(Duration.ofMinutes(1)))
                .build());

        // 4. Unread row with createdAt = T - 60d + 1m -> KEEP
        Notification freshUnread = notificationRepository.save(Notification.builder()
                .recipientUserId(user.getId())
                .type(NotificationType.PLAYER_JOINED)
                .read(false)
                .createdAt(t.minus(Duration.ofDays(60)).plus(Duration.ofMinutes(1)))
                .build());

        // 5. Read row with createdAt = T - 90d but readAt = T - 1d -> KEEP (retention is based on readAt)
        Notification oldCreatedRecentRead = notificationRepository.save(Notification.builder()
                .recipientUserId(user.getId())
                .type(NotificationType.PLAYER_JOINED)
                .read(true)
                .createdAt(t.minus(Duration.ofDays(90)))
                .readAt(t.minus(Duration.ofDays(1)))
                .build());

        entityManager.flush();
        entityManager.clear();

        job.cleanup();

        entityManager.flush();
        entityManager.clear();

        assertThat(notificationRepository.findById(expiredRead.getId())).isEmpty();
        assertThat(notificationRepository.findById(freshRead.getId())).isPresent();
        assertThat(notificationRepository.findById(expiredUnread.getId())).isEmpty();
        assertThat(notificationRepository.findById(freshUnread.getId())).isPresent();
        assertThat(notificationRepository.findById(oldCreatedRecentRead.getId())).isPresent();

        // Idempotency: second run deletes 0 rows and kept rows are intact
        long countBefore = notificationRepository.count();
        job.cleanup();
        entityManager.flush();
        entityManager.clear();

        assertThat(notificationRepository.count()).isEqualTo(countBefore);
        assertThat(notificationRepository.findById(freshRead.getId())).isPresent();
        assertThat(notificationRepository.findById(freshUnread.getId())).isPresent();
        assertThat(notificationRepository.findById(oldCreatedRecentRead.getId())).isPresent();
    }
}

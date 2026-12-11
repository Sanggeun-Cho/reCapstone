package com.back.notification.application;

import com.back.notification.NotificationProperties;
import com.back.notification.domain.NotificationType;
import jakarta.persistence.EntityManager;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 메일 서버 호출은 트랜잭션 밖에서 하고, 결과는 짧은 트랜잭션에서 반영한다.
 * 외부 호출 동안 DB 커넥션을 쥐지 않기 위해 클래스 수준 트랜잭션을 두지 않는다 (선례 EmbeddingWorkerImpl).
 * <p>
 * 보내기 직전에 다시 확인한다: 받는 사람이 메일을 받을 수 있는지, 대상 그룹·스페이스가 삭제되지 않았는지,
 * 서명 차례가 아직 그 사람인지. 아니면 할 일을 지우고 보내지 않는다 (정책 11.3 제5항).
 * 실패하면 종류({@code SEND_FAILED})만 남기고 대기 시간을 두 배로 늘려 다시 시도한다. 오류 본문과 주소는 저장하지 않는다.
 */
@Slf4j
@Service
@Transactional(propagation = Propagation.NOT_SUPPORTED)
public class NotificationMailWorkerImpl implements NotificationMailWorker {

    static final String SEND_FAILED = "SEND_FAILED";

    private final EntityManager em;
    private final TransactionTemplate tx;
    private final Clock clock;
    private final NotificationProperties properties;
    private final NotificationRecipients recipients;
    private final NotificationMailRenderer renderer;
    private final JavaMailSender mailSender;

    public NotificationMailWorkerImpl(EntityManager em, PlatformTransactionManager transactionManager, Clock clock,
            NotificationProperties properties, NotificationRecipients recipients, NotificationMailRenderer renderer,
            JavaMailSender mailSender) {
        this.em = em;
        this.tx = new TransactionTemplate(transactionManager);
        this.clock = clock;
        this.properties = properties;
        this.recipients = recipients;
        this.renderer = renderer;
        this.mailSender = mailSender;
    }

    @Override
    public Optional<Long> claim() {
        Timestamp now = Timestamp.from(clock.instant());
        List<?> claimed = tx.execute(status -> em.createNativeQuery("""
                        UPDATE notification_mail SET status = 'RUNNING', attempts = attempts + 1, updated_at = :now
                        WHERE id = (SELECT id FROM notification_mail
                                    WHERE status = 'PENDING' AND next_attempt_at <= :now
                                    ORDER BY next_attempt_at, id
                                    LIMIT 1 FOR UPDATE SKIP LOCKED)
                        RETURNING id""")
                .setParameter("now", now)
                .getResultList());
        return claimed == null || claimed.isEmpty() ? Optional.empty()
                : Optional.of(((Number) claimed.getFirst()).longValue());
    }

    @Override
    public int drain() {
        releaseStale();
        int processed = 0;
        for (Optional<Long> job = claim(); job.isPresent(); job = claim()) {
            process(job.get());
            processed++;
        }
        return processed;
    }

    /**
     * {@code mail-running-timeout}보다 오래 RUNNING인 할 일은 처리 중에 멈춘 것으로 본다(서버 종료 등).
     * 시도가 상한보다 적으면 다시 대기로, 상한이면 FAILED로 마감한다.
     */
    private void releaseStale() {
        Instant now = clock.instant();
        tx.executeWithoutResult(status -> em.createNativeQuery("""
                        UPDATE notification_mail
                        SET status = CASE WHEN attempts >= :max THEN 'FAILED' ELSE 'PENDING' END,
                            next_attempt_at = :now, updated_at = :now
                        WHERE status = 'RUNNING' AND updated_at <= :staleBefore""")
                .setParameter("max", properties.mailMaxAttempts())
                .setParameter("now", Timestamp.from(now))
                .setParameter("staleBefore", Timestamp.from(now.minus(properties.mailRunningTimeout())))
                .executeUpdate());
    }

    private void process(long jobId) {
        // 확인과 발송을 같은 try에 둔다: 어느 쪽에서 예상하지 못한 예외가 나도 할 일을 RUNNING에 두지 않고 재시도 규칙을 따른다
        try {
            SimpleMailMessage mail = tx.execute(status -> prepare(jobId));
            if (mail != null) {
                mailSender.send(mail);
            }
            tx.executeWithoutResult(status -> deleteJobIfRunning(jobId));
        } catch (MailException e) {
            // 발송 오류 메시지에는 받는 사람 주소가 들어갈 수 있어 종류만 남긴다 (NTF-32d)
            log.warn("Notification mail job {} failed: {}", jobId, e.getClass().getName());
            retryLater(jobId);
        } catch (RuntimeException e) {
            // 예상하지 못한 오류(버그·DB 오류)는 원인을 찾을 수 있게 스택을 남긴다
            log.error("Notification mail job {} failed unexpectedly", jobId, e);
            retryLater(jobId);
        }
    }

    /** 보내기 직전 확인. 보낼 메일, 보내지 않을 거면 null */
    private @Nullable SimpleMailMessage prepare(long jobId) {
        List<?> rows = em.createNativeQuery("""
                        SELECT n.type, n.recipient_id, u.email,
                               g.name, g.deleted_at IS NULL, g.owner_id,
                               s.name, s.deleted_at IS NULL,
                               h.id, h.status, h.expires_at, h.assignor_id, h.receiver_id
                        FROM notification_mail m
                                 JOIN notification n ON n.id = m.notification_id
                                 JOIN users u ON u.id = n.recipient_id
                                 LEFT JOIN groups g ON g.id = n.group_id
                                 LEFT JOIN space s ON s.id = n.space_id
                                 LEFT JOIN handover h ON h.id = n.handover_id
                        WHERE m.id = :id AND m.status = 'RUNNING'""")
                .setParameter("id", jobId)
                .getResultList();
        if (rows.isEmpty()) {
            return null;
        }
        Object[] row = (Object[]) rows.getFirst();
        NotificationType type = NotificationType.valueOf((String) row[0]);
        long recipientId = ((Number) row[1]).longValue();
        boolean liveTarget = Boolean.TRUE.equals(row[4]) && Boolean.TRUE.equals(row[7]) && row[8] != null;
        if (!type.mailed() || !liveTarget || !recipients.canMail(recipientId)) {
            return null;
        }
        Instant expiresAt = toInstant(row[10]);
        Long signer = currentSigner((String) row[9], expiresAt, toLong(row[11]), toLong(row[12]), toLong(row[5]));
        if (!Long.valueOf(recipientId).equals(signer)) {
            // 서명·거부·만료·긴급 재지정·OWNER 양도로 차례가 지나갔다
            return null;
        }
        return renderer.render(new NotificationMailRenderer.Content(type, (String) row[2],
                ((Number) row[8]).longValue(), (String) row[3], (String) row[6], expiresAt));
    }

    /** 지금 서명할 사람. 진행 중이 아니면 null. 관리자 차례면 지금의 OWNER (정책 5.3 제6항) */
    private @Nullable Long currentSigner(String status, Instant expiresAt, Long assignorId, Long receiverId,
            Long ownerId) {
        if (!clock.instant().isBefore(expiresAt)) {
            return null;
        }
        return switch (status) {
            case "ASSIGNOR_TURN" -> assignorId;
            case "RECEIVER_TURN" -> receiverId;
            case "ADMIN_TURN" -> ownerId;
            default -> null;
        };
    }

    /** 할 일이 아직 이 처리기의 것(RUNNING)일 때만 지운다 */
    private void deleteJobIfRunning(long jobId) {
        em.createNativeQuery("DELETE FROM notification_mail WHERE id = :id AND status = 'RUNNING'")
                .setParameter("id", jobId)
                .executeUpdate();
    }

    /** 실패할 때마다 대기 시간을 두 배로 늘리고, {@code mail-max-attempts}번 실패하면 FAILED로 둔다 */
    private void retryLater(long jobId) {
        tx.executeWithoutResult(status -> {
            List<?> rows = em.createNativeQuery(
                            "SELECT attempts FROM notification_mail WHERE id = :id AND status = 'RUNNING' FOR UPDATE")
                    .setParameter("id", jobId)
                    .getResultList();
            if (rows.isEmpty()) {
                return;
            }
            int attempts = ((Number) rows.getFirst()).intValue();
            Instant now = clock.instant();
            boolean exhausted = attempts >= properties.mailMaxAttempts();
            Duration wait = properties.mailRetryBackoff().multipliedBy(1L << Math.min(Math.max(attempts - 1, 0), 20));
            em.createNativeQuery("""
                            UPDATE notification_mail SET status = :status, last_error_code = :code,
                                                         next_attempt_at = :next, updated_at = :now
                            WHERE id = :id""")
                    .setParameter("status", exhausted ? "FAILED" : "PENDING")
                    .setParameter("code", SEND_FAILED)
                    .setParameter("next", Timestamp.from(exhausted ? now : now.plus(wait)))
                    .setParameter("now", Timestamp.from(now))
                    .setParameter("id", jobId)
                    .executeUpdate();
        });
    }

    private static @Nullable Long toLong(@Nullable Object value) {
        return value == null ? null : ((Number) value).longValue();
    }

    private static Instant toInstant(Object value) {
        return switch (value) {
            case Instant instant -> instant;
            case Timestamp timestamp -> timestamp.toInstant();
            case OffsetDateTime offset -> offset.toInstant();
            default -> throw new IllegalStateException("Unexpected timestamp type: " + value.getClass());
        };
    }
}

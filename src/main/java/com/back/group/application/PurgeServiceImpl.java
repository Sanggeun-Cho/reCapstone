package com.back.group.application;

import com.back.chat.application.ChatPurge;
import com.back.file.application.StorageDeletionService;
import com.back.group.GroupProperties;
import com.back.group.api.GroupDto;
import com.back.operator.application.OperationLogPurge;
import com.back.notification.application.NotificationPurge;
import jakarta.persistence.EntityManager;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 영구 삭제는 여러 테이블에 걸친 일괄 삭제라 네이티브 SQL로 한다. 추가 전용 이력 테이블의 DELETE는
 * 이 트랜잭션에서만 허용된다 ({@code app.purge}, V3 트리거 함수).
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class PurgeServiceImpl implements PurgeService {

    private final EntityManager em;
    private final GroupProperties properties;
    private final Clock clock;
    private final StorageDeletionService storageDeletionService;
    private final ChatPurge chatPurge;
    private final OperationLogPurge operationLogPurge;
    private final NotificationPurge notificationPurge;

    @Override
    @Transactional
    public Result purgeExpired() {
        Instant cutoff = clock.instant().minus(properties.retention());
        em.createNativeQuery("SELECT set_config('app.purge', 'on', true)").getSingleResult();

        // 대상 행을 그룹 → 스페이스 순으로 잠근다(6.7 잠금 순서). 운영자 복구가 그 행을 쥐고 있으면 커밋을 기다린 뒤
        // PostgreSQL이 조건(deleted_at <= cutoff)을 새 값으로 다시 확인하므로, 기한 직전에 복구된 행은 지우지 않는다 (이슈 #44)
        List<Long> groupIds = ids("SELECT id FROM groups WHERE deleted_at <= :cutoff ORDER BY id FOR UPDATE", cutoff);
        // 그룹을 지우면 그 그룹의 스페이스도 함께 지운다. 따로 삭제된 스페이스는 자기 보관 기간을 따른다 (정책 2.6 제3항)
        List<Long> spaceIds = groupIds.isEmpty()
                ? ids("SELECT id FROM space WHERE deleted_at <= :cutoff ORDER BY id FOR UPDATE", cutoff)
                : ids("""
                        SELECT id FROM space WHERE deleted_at <= :cutoff OR group_id IN (:groupIds)
                        ORDER BY id FOR UPDATE
                        """, cutoff, groupIds);

        if (!spaceIds.isEmpty()) {
            // 챗봇 데이터는 space_id 일반 FK라 파일·문서·스페이스 행보다 먼저 지운다 (정책 6.2 제3항, 6.3 제3항)
            chatPurge.deleteSpaces(spaceIds);
            // 알림은 스페이스·인계를 일반 FK로 가리키므로 인계·스페이스 행보다 먼저 지운다 (정책 11.2)
            notificationPurge.deleteForSpaces(spaceIds);
            // 인수인계서의 첨부·제외 행은 문서와 파일 행을 따라 함께 지워진다 (V5, ON DELETE CASCADE)
            delete("DELETE FROM handover_document WHERE space_id IN (:ids)", spaceIds);
            // 인계 기록은 고정 문서가 가리키므로 문서 다음에 지운다. 스냅샷도 함께 사라진다 (정책 2.6, 5.6 제3항)
            delete("DELETE FROM handover WHERE space_id IN (:ids)", spaceIds);
            // 파일 객체는 스페이스 키 접두어로 삭제 대기열에 넣고 커밋 후에 지운다 (DESIGN_REVIEW.md 6.8)
            delete("DELETE FROM drive_item WHERE space_id IN (:ids)", spaceIds);
            storageDeletionService.enqueueSpaces(spaceIds);
            delete("DELETE FROM space_deletion_request WHERE space_id IN (:ids)", spaceIds);
            delete("DELETE FROM assignment_change WHERE space_id IN (:ids)", spaceIds);
            delete("DELETE FROM space WHERE id IN (:ids)", spaceIds);
        }
        if (!groupIds.isEmpty()) {
            // 그룹·초대를 가리키는 알림을 초대·그룹 행보다 먼저 지운다
            notificationPurge.deleteForGroups(groupIds);
            delete("DELETE FROM invitation WHERE group_id IN (:ids)", groupIds);
            delete("DELETE FROM group_member_history WHERE group_id IN (:ids)", groupIds);
            delete("DELETE FROM group_member WHERE group_id IN (:ids)", groupIds);
            delete("DELETE FROM groups WHERE id IN (:ids)", groupIds);
        }
        // 리셋된 지 90일이 지난 챗봇 대화 기록 (정책 6.3 제3항, 7.9)
        int chatHistory = chatPurge.deleteExpiredHistory(clock.instant());
        if (chatHistory > 0) {
            log.info("Purged reset chat history: {}", chatHistory);
        }
        // 보관 기간(1년)이 지난 운영 기록. 대상의 영구 삭제와 관계없이 기간으로만 지운다 (정책 10.4 제3항·제4항)
        int operationLogs = operationLogPurge.deleteExpired(clock.instant());
        if (operationLogs > 0) {
            log.info("Purged expired operation logs: {}", operationLogs);
        }

        // 만든 지 90일이 된 알림 (정책 11.2 제3항)
        int notifications = notificationPurge.deleteExpired(clock.instant());
        if (notifications > 0) {
            log.info("Purged expired notifications: {}", notifications);
        }
        int anonymized = anonymizeWithdrawnUsers();

        Result result = new Result(groupIds.size(), spaceIds.size(), anonymized);
        log.info("Purged archived data: {}", result);
        return result;
    }

    /**
     * 기록이 남은 그룹이 모두 영구 삭제된 탈퇴자의 이름과 이메일을 지운다 (정책 7.9).
     * 기록은 멤버 이력, 담당자 변경 이력, 그룹 생성·OWNER 지위, 올린 파일·휴지통으로 옮긴 기록, 인계 기록(당사자·서명자·취소자)이다.
     */
    private int anonymizeWithdrawnUsers() {
        return em.createNativeQuery("""
                        UPDATE users u
                        SET name = :name, email = 'withdrawn-' || u.id || '@invalid', work_phone = NULL
                        WHERE u.deleted_at IS NOT NULL
                          AND u.email NOT LIKE 'withdrawn-%@invalid'
                          AND NOT EXISTS (SELECT 1 FROM group_member_history h WHERE u.id IN (h.user_id, h.actor_id))
                          AND NOT EXISTS (SELECT 1 FROM assignment_change c
                                          WHERE u.id IN (c.from_user_id, c.to_user_id, c.actor_id))
                          AND NOT EXISTS (SELECT 1 FROM groups g WHERE u.id IN (g.owner_id, g.created_by))
                          AND NOT EXISTS (SELECT 1 FROM drive_item i WHERE u.id IN (i.uploader_id, i.trashed_by))
                          AND NOT EXISTS (SELECT 1 FROM handover o
                                          WHERE u.id IN (o.assignor_id, o.receiver_id, o.admin_signer_id, o.canceled_by))
                        """)
                .setParameter("name", GroupDto.WITHDRAWN_USER_NAME)
                .executeUpdate();
    }

    private List<Long> ids(String sql, Instant cutoff) {
        return ids(em.createNativeQuery(sql).setParameter("cutoff", cutoff));
    }

    private List<Long> ids(String sql, Instant cutoff, List<Long> groupIds) {
        return ids(em.createNativeQuery(sql).setParameter("cutoff", cutoff).setParameter("groupIds", groupIds));
    }

    @SuppressWarnings("unchecked")
    private static List<Long> ids(jakarta.persistence.Query query) {
        return ((List<Number>) query.getResultList()).stream()
                .map(Number::longValue)
                .toList();
    }

    private void delete(String sql, List<Long> ids) {
        em.createNativeQuery(sql).setParameter("ids", ids).executeUpdate();
    }
}

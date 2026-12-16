package com.back.group.application;

import com.back.common.error.BusinessException;
import com.back.common.error.ErrorCode;
import com.back.group.GroupProperties;
import com.back.group.domain.Group;
import com.back.group.domain.GroupMemberRepository;
import com.back.group.domain.GroupRepository;
import com.back.group.event.GroupEvents;
import com.back.user.domain.UserRepository;
import java.time.Clock;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 운영자의 보관 그룹 복구 (정책 10.6 제2항, 2.6). 운영자 판정·재확인·운영 기록은 호출자가 같은 트랜잭션에서 한다.
 * 그룹 행의 {@code deleted_at}만 지운다. 함께 숨었던 스페이스는 행을 바꾸지 않았으므로 저절로 돌아오고,
 * 따로 삭제한 스페이스와 그룹 삭제 때 무효가 된 초대·삭제 요청은 돌아오지 않는다.
 */
@Component
@RequiredArgsConstructor
public class GroupRestoration {

    private final GroupRepository groupRepository;
    private final GroupMemberRepository memberRepository;
    private final UserRepository userRepository;
    private final GroupProperties properties;
    private final Clock clock;
    private final ApplicationEventPublisher eventPublisher;

    /**
     * 409 검사 순서: {@code NOT_ARCHIVED} → {@code RESTORE_PERIOD_ENDED} → {@code RESTORE_OWNER_WITHDRAWN}.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void restore(long operatorId, long groupId) {
        // 영구 삭제 작업과 같은 행을 잠근다. 작업이 먼저 지웠으면 404다
        Group group = groupRepository.findAnyForUpdate(groupId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        if (!group.isDeleted()) {
            throw new BusinessException(ErrorCode.NOT_ARCHIVED);
        }
        Instant now = clock.instant();
        if (!isWithinRetention(group.getDeletedAt(), now, properties)) {
            throw new BusinessException(ErrorCode.RESTORE_PERIOD_ENDED);
        }
        // 탈퇴는 보관 그룹의 OWNER 행을 바꾸지 않으므로 users 행으로 판정한다. 그룹을 잠근 뒤 FOR SHARE로 읽어
        // 진행 중인 탈퇴의 커밋을 기다린다. 탈퇴는 자기가 OWNER인 보관 그룹을 잠그지 않아 교착이 없다 (정책 2.6 제5항)
        if (userRepository.isWithdrawnForShare(group.getOwnerId())) {
            throw new BusinessException(ErrorCode.RESTORE_OWNER_WITHDRAWN);
        }
        group.restore();
        eventPublisher.publishEvent(new GroupEvents.Restored(groupId, operatorId, memberRepository.findUserIds(groupId)));
    }

    /**
     * 보관 기간 안인지: {@code deletedAt > now − 보관 기간}. 영구 삭제 작업({@code deleted_at <= cutoff})과 같은 기준이다.
     */
    public static boolean isWithinRetention(Instant deletedAt, Instant now, GroupProperties properties) {
        return deletedAt.isAfter(now.minus(properties.retention()));
    }
}

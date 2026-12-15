package com.back.group.application;

import com.back.group.domain.Group;
import com.back.group.domain.GroupMemberHistory;
import com.back.group.domain.GroupMemberRepository;
import com.back.group.domain.GroupRepository;
import com.back.group.event.GroupEvents;
import com.back.user.application.UserEvents;
import java.time.Clock;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * 탈퇴하면 소속된 모든 그룹에서 빠지고 멤버 이력에 LEFT로 남는다 (정책 7.8 제2항). 탈퇴와 같은 트랜잭션에서 처리한다.
 * <p>
 * 삭제되어 보관 중인 그룹에서도 빠지고 그 그룹 스페이스의 담당이 비워진다. 그래야 운영자가 그룹을 복구해도
 * 탈퇴자가 멤버나 담당자로 다시 나오지 않는다 (정책 2.6 제4항).
 * 단, 보관 중인 그룹의 OWNER인 경우는 OWNER 복합 FK 때문에 그 그룹의 멤버 행을 그대로 둔다.
 * 그 그룹은 복구하지 않으므로(정책 2.6 제5항) 남은 행은 영구 삭제 때 함께 지워진다.
 * <p>
 * 알림 정리(NotificationWithdrawalListener)보다 먼저 돈다. 이탈 중 생긴 탈퇴자의 취소 알림까지 지우기 위해서다.
 */
@Component
@RequiredArgsConstructor
public class GroupWithdrawalListener {

    private final GroupRepository groupRepository;
    private final GroupMemberRepository memberRepository;
    private final GroupMembership membership;
    private final ApplicationEventPublisher eventPublisher;
    private final Clock clock;

    @EventListener
    @Order(0)
    public void on(UserEvents.Withdrawn event) {
        long userId = event.userId();
        Instant now = clock.instant();
        for (long groupId : memberRepository.findActiveGroupIds(userId)) {
            Group group = groupRepository.findForUpdate(groupId).orElseThrow();
            membership.depart(group, userId, GroupMemberHistory.Type.LEFT, userId, now);
            // 탈퇴로 떠나도 OWNER에게 알린다. 이름은 읽을 때 "(탈퇴)"가 붙는다 (정책 11.1, 7.8 제3항)
            eventPublisher.publishEvent(new GroupEvents.MemberLeft(groupId, userId, group.getOwnerId()));
        }
        for (long groupId : memberRepository.lockArchivedGroupIdsAsNonOwner(userId)) {
            membership.departArchived(groupId, userId, now);
        }
    }
}

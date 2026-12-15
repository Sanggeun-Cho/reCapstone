package com.back.group.application;

import com.back.common.error.BusinessException;
import com.back.common.error.ErrorCode;
import com.back.group.GroupProperties;
import com.back.group.api.GroupDto;
import com.back.group.api.InvitationDto;
import com.back.group.application.GroupAccessPolicy.Action;
import com.back.group.domain.Group;
import com.back.group.domain.GroupMemberRepository;
import com.back.group.domain.GroupRepository;
import com.back.group.domain.Invitation;
import com.back.group.domain.InvitationRepository;
import com.back.group.event.GroupEvents;
import com.back.group.mail.InvitationMail;
import com.back.user.domain.User;
import com.back.user.domain.UserRepository;
import java.time.Clock;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class InvitationServiceImpl implements InvitationService {

    private final InvitationRepository invitationRepository;
    private final GroupRepository groupRepository;
    private final GroupMemberRepository memberRepository;
    private final UserRepository userRepository;
    private final GroupAccessPolicy accessPolicy;
    private final GroupMembership membership;
    private final ApplicationEventPublisher eventPublisher;
    private final GroupProperties properties;
    private final Clock clock;

    @Override
    @Transactional
    public InvitationDto.Res invite(long userId, long groupId, InvitationDto.CreateReq req) {
        // 그룹 행을 잠가 같은 이메일을 동시에 초대해도 대기 중인 초대가 1건만 남게 한다
        Group group = accessPolicy.checkAndLock(userId, groupId, Action.MANAGE);
        String email = User.normalizeEmail(req.email());
        var invitee = userRepository.findByEmail(email);
        if (invitee.isPresent() && memberRepository.isMember(groupId, invitee.get().getId())) {
            throw new BusinessException(ErrorCode.ALREADY_GROUP_MEMBER);
        }

        Instant now = clock.instant();
        invitationRepository.findByGroupIdAndEmailAndStatus(groupId, email, Invitation.Status.PENDING)
                .ifPresent(previous -> {
                    previous.replace(now);
                    // 부분 유니크 인덱스가 새 초대와 충돌하지 않도록 먼저 반영한다
                    invitationRepository.flush();
                });
        Invitation invitation = invitationRepository.save(
                new Invitation(groupId, email, userId, now.plus(properties.invitationTtl())));

        eventPublisher.publishEvent(new InvitationMail(email, group.getName(), invitee.isPresent()));
        // 초대받은 이메일로 가입한 이용자에게는 앱 안 알림도 만든다(활성 이용자만, 정책 11.1)
        eventPublisher.publishEvent(new GroupEvents.Invited(invitation.getId(), groupId,
                invitee.map(User::getId).orElse(null), userId));
        return InvitationDto.Res.from(invitation);
    }

    @Override
    @Transactional
    public void cancel(long userId, long groupId, long invitationId) {
        accessPolicy.checkAndLock(userId, groupId, Action.MANAGE);
        Invitation invitation = invitationRepository.findById(invitationId)
                .filter(found -> found.getGroupId() == groupId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        Instant now = clock.instant();
        requirePending(invitation, now);
        invitation.cancel(now);
        eventPublisher.publishEvent(new GroupEvents.InvitationCancelled(invitationId, groupId,
                userRepository.findByEmail(invitation.getEmail()).map(User::getId).orElse(null), userId));
    }

    @Override
    @Transactional
    public GroupDto.Res accept(long userId, long invitationId) {
        // 그룹이 삭제되었으면(보관 중) 초대도 무효다 (정책 2.5 제4항)
        Group group = groupRepository.findForUpdate(findMyGroupId(userId, invitationId))
                .orElseThrow(() -> new BusinessException(ErrorCode.INVITATION_NOT_PENDING));
        Invitation invitation = lockedInvitation(invitationId);
        Instant now = clock.instant();
        requirePending(invitation, now);
        if (memberRepository.isMember(group.getId(), userId)) {
            throw new BusinessException(ErrorCode.ALREADY_GROUP_MEMBER);
        }
        invitation.accept(now);
        membership.join(group.getId(), userId, userId, now);
        eventPublisher.publishEvent(new GroupEvents.InvitationAccepted(invitationId, group.getId(), userId,
                group.getOwnerId()));
        return GroupDto.Res.from(group);
    }

    @Override
    @Transactional
    public void decline(long userId, long invitationId) {
        // 수락처럼 그룹 행을 잠가 OWNER 양도·그룹 삭제·초대 취소와 엇갈리지 않게 한다. 알림은 잠근 그룹의 OWNER가 받는다
        Group group = groupRepository.findForUpdate(findMyGroupId(userId, invitationId))
                .orElseThrow(() -> new BusinessException(ErrorCode.INVITATION_NOT_PENDING));
        Invitation invitation = lockedInvitation(invitationId);
        Instant now = clock.instant();
        requirePending(invitation, now);
        invitation.decline(now);
        eventPublisher.publishEvent(new GroupEvents.InvitationDeclined(invitationId, group.getId(), userId,
                group.getOwnerId()));
    }

    /**
     * 초대받은 이메일로 로그인한 사람만 응답할 수 있다. 남의 초대는 있는지도 알려 주지 않는다 (404).
     * 그룹 행을 잠그기 전이라 초대 엔티티는 읽지 않고 그룹 id만 읽는다. 엔티티를 먼저 읽으면 잠금을 기다리는 동안
     * 커밋된 취소·재초대를 보지 못한 채 낡은 상태로 판정한다 (PR #45 리뷰, NTF-13b).
     */
    private long findMyGroupId(long userId, long invitationId) {
        String email = userRepository.findById(userId)
                .orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHENTICATED))
                .getEmail();
        return invitationRepository.findGroupIdOfInvitee(invitationId, email)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    }

    /** 그룹 행을 잠근 뒤 초대를 처음 읽는다. 초대 상태를 바꾸는 쓰기는 모두 같은 그룹 행을 잠근다 */
    private Invitation lockedInvitation(long invitationId) {
        return invitationRepository.findById(invitationId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    }

    private static void requirePending(Invitation invitation, Instant now) {
        if (!invitation.isPending(now)) {
            throw new BusinessException(ErrorCode.INVITATION_NOT_PENDING);
        }
    }
}

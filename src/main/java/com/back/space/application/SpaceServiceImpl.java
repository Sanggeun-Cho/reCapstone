package com.back.space.application;

import com.back.chat.application.ChatHistoryResetter;
import com.back.common.error.BusinessException;
import com.back.common.error.ErrorCode;
import com.back.common.text.NameRules;
import com.back.group.api.GroupDto;
import com.back.group.application.GroupAccessPolicy;
import com.back.group.domain.Group;
import com.back.group.domain.GroupMemberRepository;
import com.back.group.domain.GroupRepository;
import com.back.handover.application.HandoverCancellation;
import com.back.handover.application.HandoverDocumentFreezer;
import com.back.handover.application.HandoverStatus;
import com.back.handover.domain.FrozenReason;
import com.back.space.api.SpaceDto;
import com.back.space.application.SpaceAccessPolicy.Action;
import com.back.space.application.SpaceAccessPolicy.Target;
import com.back.space.domain.AssignmentChange;
import com.back.space.domain.AssignmentChangeRepository;
import com.back.space.domain.Space;
import com.back.space.domain.SpaceDeletionRequestRepository;
import com.back.space.domain.SpaceRepository;
import com.back.space.event.SpaceEvents;
import com.back.user.domain.UserRepository;
import java.time.Clock;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class SpaceServiceImpl implements SpaceService {

    /** 운영자의 담당자 변경 이력에 남기는 사유. 운영자가 적은 사유는 운영 기록에만 둔다 (정책 10.7 제8항) */
    static final String OPERATOR_REASON = "운영자 조치";

    private final SpaceRepository spaceRepository;
    private final GroupRepository groupRepository;
    private final AssignmentChangeRepository changeRepository;
    private final SpaceDeletionRequestRepository deletionRequestRepository;
    private final GroupMemberRepository memberRepository;
    private final UserRepository userRepository;
    private final GroupAccessPolicy groupAccessPolicy;
    private final SpaceAccessPolicy accessPolicy;
    private final HandoverStatus handoverStatus;
    private final HandoverCancellation handoverCancellation;
    private final HandoverDocumentFreezer documentFreezer;
    private final Clock clock;
    private final ChatHistoryResetter chatHistoryResetter;
    private final ApplicationEventPublisher eventPublisher;

    @Override
    @Transactional
    public SpaceDto.Res create(long userId, long groupId, SpaceDto.NameReq req) {
        // 그룹 삭제와 엇갈려 삭제된 그룹에 스페이스가 생기지 않도록 그룹 행을 잠근다
        groupAccessPolicy.checkAndLock(userId, groupId, GroupAccessPolicy.Action.MANAGE);
        Space space = spaceRepository.save(new Space(groupId, NameRules.trim(req.name())));
        return toRes(space);
    }

    @Override
    public SpaceDto.DetailRes detail(long userId, long spaceId) {
        Target target = accessPolicy.checkAndGet(userId, spaceId, Action.READ);
        Space space = target.space();
        Group group = target.group();
        return new SpaceDto.DetailRes(space.getId(), space.getName(), GroupDto.Res.from(group),
                userRef(space.getAssigneeId()));
    }

    @Override
    @Transactional
    public SpaceDto.Res rename(long userId, long spaceId, SpaceDto.NameReq req) {
        Space space = accessPolicy.checkAndLock(userId, spaceId, Action.MANAGE).space();
        requireNoHandover(spaceId);
        space.rename(NameRules.trim(req.name()));
        return toRes(space);
    }

    @Override
    @Transactional
    public SpaceDto.Res assign(long userId, long spaceId, SpaceDto.AssigneeReq req) {
        Space space = accessPolicy.checkAndLock(userId, spaceId, Action.MANAGE).space();
        requireNoHandover(spaceId);
        if (space.hasAssignee()) {
            throw new BusinessException(ErrorCode.ASSIGNEE_ALREADY_SET);
        }
        fillVacancy(space, userId, req.userId(), null);
        return toRes(space);
    }

    @Override
    @Transactional
    public SpaceDto.Res forceReassign(long userId, long spaceId, SpaceDto.ForcedReassignmentReq req) {
        Space space = accessPolicy.checkAndLock(userId, spaceId, Action.MANAGE).space();
        reassignForcibly(space, userId, req.userId(), req.reason().strip());
        return toRes(space);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public SpaceDto.Res changeAssigneeByOperator(long operatorId, long spaceId, @Nullable Long userId) {
        // OWNER의 쓰기와 같은 순서(그룹 → 스페이스)로 잠근다. 보관 중인 그룹·스페이스는 찾지 못해 404다
        long groupId = spaceRepository.findGroupId(spaceId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        Group group = groupRepository.findForUpdate(groupId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        Space space = spaceRepository.findForUpdate(spaceId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        Long previous = space.getAssigneeId();
        if (previous == null) {
            if (userId == null) {
                throw new BusinessException(ErrorCode.INVALID_INPUT, "담당자가 없는 스페이스입니다. 지정할 사람을 고르세요.");
            }
            fillVacancy(space, operatorId, userId, OPERATOR_REASON);
        } else {
            reassignForcibly(space, operatorId, userId, OPERATOR_REASON);
        }
        eventPublisher.publishEvent(new SpaceEvents.AssigneeChangedByOperator(spaceId, groupId, group.getOwnerId(),
                previous, userId, operatorId));
        return toRes(space);
    }

    /**
     * 담당자가 없는 스페이스의 지정: 긴급 재지정으로 비운 적이 있으면 공석 충원, 아니면 최초 지정 (정책 3.2).
     * OWNER의 지정과 운영자의 지정이 함께 쓴다.
     */
    private void fillVacancy(Space space, long actorId, long to, @Nullable String reason) {
        requireMember(space.getGroupId(), to);
        AssignmentChange.Type type = changeRepository.existsBySpaceIdAndType(space.getId(), AssignmentChange.Type.FORCED)
                ? AssignmentChange.Type.REFILL
                : AssignmentChange.Type.INITIAL;
        changeAssignee(space, type, to, actorId, reason);
        eventPublisher.publishEvent(
                new SpaceEvents.AssigneeChanged(space.getId(), space.getGroupId(), null, to, actorId));
    }

    /**
     * 담당자가 있는 스페이스의 긴급 재지정 (정책 3.3). OWNER와 운영자(정책 10.7 제5항)가 함께 쓴다. 행위자만 다르다.
     */
    private void reassignForcibly(Space space, long actorId, @Nullable Long to, String reason) {
        if (!space.hasAssignee()) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "담당자가 없는 스페이스입니다. 담당자 지정을 하세요.");
        }
        if (to != null) {
            if (space.isAssignee(to)) {
                throw new BusinessException(ErrorCode.INVALID_INPUT, "이미 그 사람이 담당자입니다.");
            }
            requireMember(space.getGroupId(), to);
        }
        long spaceId = space.getId();
        long previous = space.getAssigneeId();
        // 진행 중인 인계는 긴급 재지정으로 취소한다. 기한이 지난 인계는 기한 만료로 정리한다 (정책 5.4 제2항)
        // 그 취소는 이전·새 담당자에게 알리지 않는다. 각자 해제·지정 알림을 받는다 (정책 11.1 제2항)
        handoverCancellation.cancelForForcedReassignment(spaceId, actorId, previous, to);
        // 이전 담당자가 작성하던 인수인계서는 "인계 없이 종료"로 고정한다. 재지정과 같은 트랜잭션이다 (정책 3.3 제6항, 9.5)
        documentFreezer.freeze(spaceId, FrozenReason.FORCED_REASSIGNMENT, null);
        changeAssignee(space, AssignmentChange.Type.FORCED, to, actorId, reason);
        // 이전 담당자의 챗봇 대화 기록을 리셋한다 (정책 6.3 제2항)
        chatHistoryResetter.reset(spaceId, previous, clock.instant());
        eventPublisher.publishEvent(new SpaceEvents.AssigneeChanged(spaceId, space.getGroupId(), previous, to, actorId));
    }

    private void changeAssignee(Space space, AssignmentChange.Type type, Long to, long actorId, String reason) {
        Instant now = clock.instant();
        changeRepository.save(space.changeAssignee(type, to, actorId, reason, now));
        // 동의할 사람이 바뀌었으므로 대기 중인 삭제 요청은 무효가 된다 (정책 3.4 제6항)
        deletionRequestRepository.invalidatePendingOfSpace(space.getId(), now);
    }

    private void requireNoHandover(long spaceId) {
        if (handoverStatus.isInProgress(spaceId)) {
            throw new BusinessException(ErrorCode.HANDOVER_IN_PROGRESS);
        }
    }

    private void requireMember(long groupId, long userId) {
        if (!memberRepository.isMember(groupId, userId)) {
            throw new BusinessException(ErrorCode.NOT_GROUP_MEMBER);
        }
    }

    private SpaceDto.Res toRes(Space space) {
        return new SpaceDto.Res(space.getId(), space.getName(), userRef(space.getAssigneeId()));
    }

    private GroupDto.UserRef userRef(Long userId) {
        if (userId == null) {
            return null;
        }
        return userRepository.findById(userId)
                .map(user -> new GroupDto.UserRef(user.getId(), user.getName()))
                .orElse(null);
    }
}

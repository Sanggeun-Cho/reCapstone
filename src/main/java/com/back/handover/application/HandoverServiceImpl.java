package com.back.handover.application;

import com.back.chat.application.ChatHistoryResetter;
import static com.back.handover.domain.HandoverRepository.SIGNING;

import com.back.auth.application.ReauthService;
import com.back.common.error.BusinessException;
import com.back.common.error.ErrorCode;
import com.back.common.error.ProblemProperties;
import com.back.file.domain.DriveItemRepository;
import com.back.group.domain.GroupMemberRepository;
import com.back.handover.HandoverProperties;
import com.back.handover.api.HandoverDocumentDto;
import com.back.handover.api.HandoverDto;
import com.back.handover.domain.FrozenReason;
import com.back.handover.domain.Handover;
import com.back.handover.domain.HandoverDocumentRepository;
import com.back.handover.domain.HandoverRepository;
import com.back.handover.event.HandoverEvents;
import com.back.space.application.SpaceAccessPolicy;
import com.back.space.application.SpaceAccessPolicy.Action;
import com.back.space.application.SpaceAccessPolicy.Target;
import com.back.space.domain.AssignmentChange;
import com.back.space.domain.AssignmentChangeRepository;
import com.back.space.domain.Space;
import com.back.space.domain.SpaceDeletionRequestRepository;
import com.back.user.domain.User;
import com.back.user.domain.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 인계 절차 (정책 제5장). 잠금 순서는 그룹 → 스페이스 → 인계 행이다 (DESIGN_REVIEW.md 6.7, 6.12).
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class HandoverServiceImpl implements HandoverService {

    private static final String SELF_RECEIVER = "본인 스스로에게 인계할 수 없습니다.";

    private final HandoverRepository handoverRepository;
    private final HandoverDocumentRepository documentRepository;
    private final HandoverReadinessService readinessService;
    private final DocumentSnapshotFactory snapshotFactory;
    private final HandoverDocumentFreezer documentFreezer;
    private final DocumentContentCodec codec;
    private final HandoverExpirer expirer;
    private final HandoverDetails details;
    private final SpaceAccessPolicy accessPolicy;
    private final AssignmentChangeRepository changeRepository;
    private final SpaceDeletionRequestRepository deletionRequestRepository;
    private final GroupMemberRepository memberRepository;
    private final DriveItemRepository driveItemRepository;
    private final UserRepository userRepository;
    private final ReauthService reauthService;
    private final HandoverProperties properties;
    private final Clock clock;
    private final ChatHistoryResetter chatHistoryResetter;
    private final ApplicationEventPublisher eventPublisher;

    /** 검사 순서: 권한 → 인수자 → 진행 중 인계 → 휴지통 → 시작 전 확인 (이슈 #18 확정 3) */
    @Override
    @Transactional
    public HandoverDto.DetailRes start(long userId, long spaceId, HandoverDto.StartReq req) {
        // 담당자만 시작한다. 볼 수 없으면 404, 볼 수 있지만 담당자가 아니면 403 (정책 5.1 제1항)
        Target target = accessPolicy.checkAndLock(userId, spaceId, Action.WRITE);
        long groupId = target.group().getId();
        long receiverId = receiverOf(userId, groupId, req.receiverEmail());

        // 만료됐지만 정리되지 않은 인계는 먼저 "기한 만료"로 정리해야 새 인계가 유니크 인덱스에 걸리지 않는다 (EXP-05)
        expirer.expireOverdueOf(spaceId);
        Instant now = clock.instant();
        if (handoverRepository.findOngoingId(spaceId, now, SIGNING).isPresent()) {
            throw new BusinessException(ErrorCode.HANDOVER_IN_PROGRESS);
        }
        if (driveItemRepository.existsBySpaceIdAndTrashedAtIsNotNull(spaceId)) {
            throw new BusinessException(ErrorCode.TRASH_NOT_EMPTY);
        }
        HandoverDocumentDto.ReadinessRes readiness = readinessService.evaluate(spaceId);
        if (!readiness.ready()) {
            throw new BusinessException(ErrorCode.HANDOVER_NOT_READY, ErrorCode.HANDOVER_NOT_READY.getMessage(),
                    Map.of(ProblemProperties.READINESS, readiness));
        }

        // 시작 시점의 작성 중 문서를 스냅샷으로 남긴다 (정책 5.2 제3항). 시작 전 확인을 통과했으면 문서가 있다
        long documentId = documentRepository.findDraft(spaceId).orElseThrow().getId();
        String snapshot = codec.write(snapshotFactory.create(documentId));
        Handover handover = handoverRepository.save(Handover.start(spaceId, groupId, userId, receiverId, snapshot,
                now, properties.expiry()));
        // 스페이스가 잠기므로 대기 중인 삭제 요청은 무효가 된다 (정책 3.4 제6항)
        deletionRequestRepository.invalidatePendingOfSpace(spaceId, now);
        long ownerId = target.group().getOwnerId();
        eventPublisher.publishEvent(new HandoverEvents.Started(handover.getId(), spaceId, groupId, userId, receiverId,
                ownerId));
        return details.of(handover, ownerId);
    }

    /** 검사 순서: 권한 → 끝남 → 기한 → 차례 → 본인 재확인 (이슈 #18 확정 8) */
    @Override
    @Transactional
    public HandoverDto.DetailRes sign(long userId, long handoverId, HandoverDto.SignReq req) {
        Target target = lockSpace(userId, handoverId);
        Handover handover = lockHandover(handoverId);
        long ownerId = target.group().getOwnerId();
        Instant now = clock.instant();
        handover.requireTurn(userId, ownerId, now);
        reauthService.verify(userId, req.reauth());

        handover.sign(userId, ownerId, now);
        if (handover.isCompleted()) {
            complete(handover, target.space(), userId, now);
            eventPublisher.publishEvent(new HandoverEvents.Completed(handoverId, handover.getSpaceId(),
                    handover.getGroupId(), handover.getAssignorId(), handover.getReceiverId(), userId));
        } else {
            // 다음 서명자에게 차례를 알린다. 관리자 차례면 지금의 OWNER다 (정책 5.3 제6항)
            eventPublisher.publishEvent(new HandoverEvents.TurnArrived(handoverId, handover.getSpaceId(),
                    handover.getGroupId(), handover.currentSignerId(ownerId, now), userId));
        }
        return details.of(handover, ownerId);
    }

    /** 거부는 본인 재확인을 하지 않는다 (정책 5.4 제1항, 7.5) */
    @Override
    @Transactional
    public HandoverDto.DetailRes reject(long userId, long handoverId, HandoverDto.RejectReq req) {
        Target target = lockSpace(userId, handoverId);
        Handover handover = lockHandover(handoverId);
        long ownerId = target.group().getOwnerId();
        handover.reject(userId, ownerId, req.reason().strip(), clock.instant());
        eventPublisher.publishEvent(HandoverEvents.Cancelled.of(handover, ownerId, userId, Set.of()));
        return details.of(handover, ownerId);
    }

    /** 가입하지 않은 이메일도 그룹 밖 사용자와 같은 응답이다. 응답으로 가입 여부를 알 수 없게 한다 (이슈 #18 확정 2) */
    private long receiverOf(long userId, long groupId, String email) {
        User receiver = userRepository.findByEmail(User.normalizeEmail(email)).orElse(null);
        if (receiver != null && receiver.getId() == userId) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, SELF_RECEIVER);
        }
        if (receiver == null || !memberRepository.isMember(groupId, receiver.getId())) {
            throw new BusinessException(ErrorCode.NOT_GROUP_MEMBER);
        }
        return receiver.getId();
    }

    /** 인계 행으로 스페이스를 찾아 그룹 → 스페이스 순서로 잠근다. 스페이스를 볼 수 없으면 404 (정책 4.3 제5항) */
    private Target lockSpace(long userId, long handoverId) {
        long spaceId = handoverRepository.findSpaceId(handoverId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        return accessPolicy.checkAndLock(userId, spaceId, Action.READ);
    }

    private Handover lockHandover(long handoverId) {
        return handoverRepository.findForUpdate(handoverId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    }

    /**
     * 관리자 서명의 완료 처리. 같은 트랜잭션에서 ① 담당자를 인수자로 바꾸고 이력(HANDOVER, 실행자 = 관리자 서명자)을 남기고
     * ② 인계자의 인수인계서를 "인계 완료"로 고정한다. 인계 행은 이미 완료 상태다(잠금 해제). 하나라도 실패하면 전부 되돌린다.
     * 인수자의 새 문서는 미리 만들지 않는다 (정책 5.3 제4항, 9.5).
     */
    private void complete(Handover handover, Space space, long adminSignerId, Instant now) {
        changeRepository.save(space.changeAssignee(AssignmentChange.Type.HANDOVER, handover.getReceiverId(),
                adminSignerId, null, now));
        documentFreezer.freeze(space.getId(), FrozenReason.HANDOVER_COMPLETED, handover.getId());
        // 이전 담당자의 챗봇 대화 기록을 리셋한다. 같은 트랜잭션이라 완료가 롤백되면 리셋도 롤백된다 (정책 6.3 제2항)
        chatHistoryResetter.reset(space.getId(), handover.getAssignorId(), now);
    }
}

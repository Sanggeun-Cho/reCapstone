package com.back.operator.application;

import com.back.auth.application.ReauthService;
import com.back.auth.application.TwoFactorService;
import com.back.auth.mail.AuthMail;
import com.back.common.error.BusinessException;
import com.back.common.error.ErrorCode;
import com.back.group.application.GroupRestoration;
import com.back.handover.application.HandoverCancellation;
import com.back.operator.api.OperatorDto;
import com.back.operator.domain.OperationAction;
import com.back.operator.domain.OperationTarget;
import com.back.space.api.SpaceDto;
import com.back.space.application.SpaceRestoration;
import com.back.space.application.SpaceService;
import com.back.user.application.UserEvents;
import com.back.user.domain.User;
import com.back.user.domain.UserRepository;
import java.time.Clock;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 운영자의 변경 작업 (정책 10.7, 10.8). 모든 작업이 같은 순서를 따른다:
 * 운영자 판정({@link OperatorGuard}) → 본인 재확인 → 대상 잠금·존재(404) → 상태 규칙(409) → 변경 → 운영 기록 → 커밋 뒤 이벤트.
 * 재확인이 대상 확인보다 먼저라 재확인 없이 대상의 존재를 떠볼 수 없다. 실제 변경은 각 기능 패키지의 메서드가 하고,
 * 운영 기록이 실패하면 변경과 알림(같은 트랜잭션의 행)이 함께 롤백된다. 세션 종료와 메일은 커밋 뒤에 한다.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class OperatorActionServiceImpl implements OperatorActionService {

    private final OperatorGuard operatorGuard;
    private final ReauthService reauthService;
    private final OperationRecorder recorder;
    private final GroupRestoration groupRestoration;
    private final SpaceRestoration spaceRestoration;
    private final HandoverCancellation handoverCancellation;
    private final SpaceService spaceService;
    private final TwoFactorService twoFactorService;
    private final UserRepository userRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final Clock clock;

    @Override
    @Transactional
    public void restoreGroup(long operatorId, long groupId, OperatorDto.ActionReq req) {
        authorize(operatorId, req.reauth());
        groupRestoration.restore(operatorId, groupId);
        recorder.record(operatorId, OperationAction.GROUP_RESTORED, OperationTarget.group(groupId), req.reason());
    }

    @Override
    @Transactional
    public void restoreSpace(long operatorId, long spaceId, OperatorDto.ActionReq req) {
        authorize(operatorId, req.reauth());
        spaceRestoration.restore(operatorId, spaceId);
        recorder.record(operatorId, OperationAction.SPACE_RESTORED, OperationTarget.space(spaceId), req.reason());
    }

    @Override
    @Transactional
    public void cancelHandover(long operatorId, long handoverId, OperatorDto.ActionReq req) {
        authorize(operatorId, req.reauth());
        handoverCancellation.cancelByOperator(handoverId, operatorId);
        recorder.record(operatorId, OperationAction.HANDOVER_CANCELLED, OperationTarget.handover(handoverId),
                req.reason());
    }

    @Override
    @Transactional
    public SpaceDto.Res changeAssignee(long operatorId, long spaceId, OperatorDto.AssigneeReq req) {
        authorize(operatorId, req.reauth());
        SpaceDto.Res res = spaceService.changeAssigneeByOperator(operatorId, spaceId, req.userId());
        recorder.record(operatorId, OperationAction.ASSIGNEE_CHANGED, OperationTarget.space(spaceId), req.reason());
        return res;
    }

    @Override
    @Transactional
    public void resetTwoFactor(long operatorId, long userId, OperatorDto.ActionReq req) {
        authorize(operatorId, req.reauth());
        User target = lockTarget(userId);
        if (target.getId() == operatorId) {
            throw new BusinessException(ErrorCode.OPERATOR_SELF_TARGET);
        }
        if (!target.isTwoFactorEnabled()) {
            throw new BusinessException(ErrorCode.TWO_FACTOR_NOT_ENABLED);
        }
        twoFactorService.resetByOperator(target);
        recorder.record(operatorId, OperationAction.TWO_FACTOR_RESET, OperationTarget.user(userId), req.reason());
        // 커밋 뒤 보안 안내 메일이 세션 종료보다 먼저 나간다(리스너 @Order). 알림 메일 설정·정지와 관계없이 보낸다
        eventPublisher.publishEvent(new AuthMail.TwoFactorResetNotice(target.getEmail()));
        eventPublisher.publishEvent(new UserEvents.TwoFactorReset(userId));
    }

    @Override
    @Transactional
    public void suspend(long operatorId, long userId, OperatorDto.ActionReq req) {
        authorize(operatorId, req.reauth());
        User target = lockTarget(userId);
        if (target.getId() == operatorId) {
            throw new BusinessException(ErrorCode.OPERATOR_SELF_TARGET);
        }
        if (!target.isActive()) {
            throw new BusinessException(ErrorCode.ACCOUNT_NOT_ACTIVE);
        }
        if (target.isSuspended()) {
            throw new BusinessException(ErrorCode.ALREADY_SUSPENDED);
        }
        target.suspend(clock.instant());
        recorder.record(operatorId, OperationAction.USER_SUSPENDED, OperationTarget.user(userId), req.reason());
        // 담당 스페이스의 OWNER 알림은 같은 트랜잭션에서, 세션 종료는 커밋 뒤에 한다
        eventPublisher.publishEvent(new UserEvents.Suspended(userId, operatorId));
    }

    @Override
    @Transactional
    public void unsuspend(long operatorId, long userId, OperatorDto.ActionReq req) {
        authorize(operatorId, req.reauth());
        User target = lockTarget(userId);
        if (!target.isSuspended()) {
            throw new BusinessException(ErrorCode.NOT_SUSPENDED);
        }
        target.unsuspend();
        // 해제는 알리지 않는다 (이슈 #44 "정지 알림")
        recorder.record(operatorId, OperationAction.USER_UNSUSPENDED, OperationTarget.user(userId), req.reason());
    }

    /** 운영자 판정 → 본인 재확인. 재확인 요청이 없으면 400 {@code REAUTH_FAILED}(실패 횟수 미포함) */
    private void authorize(long operatorId, OperatorDto.ReauthCode reauth) {
        operatorGuard.check(operatorId);
        reauthService.verify(operatorId, null, reauth == null ? null : reauth.code());
    }

    /**
     * 회원 대상 작업(정지·해제·2단계 인증 초기화)은 users 행을 삭제 여부와 관계없이 잠가 탈퇴·다른 운영 작업과 직렬화한다.
     * 탈퇴한 계정은 404다.
     */
    private User lockTarget(long userId) {
        return userRepository.findAnyForUpdate(userId)
                .filter(user -> !user.isDeleted())
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    }
}

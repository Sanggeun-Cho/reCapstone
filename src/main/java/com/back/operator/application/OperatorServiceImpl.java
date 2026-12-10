package com.back.operator.application;

import com.back.auth.AuthProperties;
import com.back.auth.application.ReauthService;
import com.back.auth.mail.AuthMail;
import com.back.auth.support.Hashing;
import com.back.auth.support.OneTimeTokenStore;
import com.back.common.error.BusinessException;
import com.back.common.error.ErrorCode;
import com.back.operator.api.OperatorDto;
import com.back.operator.domain.OperationAction;
import com.back.operator.domain.OperationTarget;
import com.back.user.domain.User;
import com.back.user.domain.UserRepository;
import java.time.Clock;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class OperatorServiceImpl implements OperatorService {

    private final OperatorGuard operatorGuard;
    private final ReauthService reauthService;
    private final OperationRecorder recorder;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final OneTimeTokenStore tokenStore;
    private final ApplicationEventPublisher eventPublisher;
    private final AuthProperties authProperties;
    private final Clock clock;

    @Override
    @Transactional
    public OperatorDto.AddRes add(long operatorId, OperatorDto.AddReq req) {
        operatorGuard.check(operatorId);
        reauthService.verify(operatorId, null, req.reauth() == null ? null : req.reauth().code());

        Instant now = clock.instant();
        clearEmail(req.email(), now);
        // 비밀번호는 설정 링크로 정한다. 그 전에는 누구도 알 수 없는 값을 넣어 로그인할 수 없게 한다
        User operator = userRepository.saveAndFlush(User.pendingOperator(
                req.email(), passwordEncoder.encode(Hashing.randomUrlToken()), req.name()));
        recorder.record(operatorId, OperationAction.OPERATOR_ADDED, OperationTarget.user(operator.getId()), req.reason());

        // 롤백되지 않는 일(Redis 토큰, 메일)은 운영 기록까지 성공한 뒤에 한다. 메일은 커밋 뒤에 보낸다
        String token = tokenStore.issue(OneTimeTokenStore.Purpose.OPERATOR_SETUP, operator.getId(),
                authProperties.emailVerificationTtl());
        eventPublisher.publishEvent(new AuthMail.OperatorSetup(operator.getEmail(), token));
        return OperatorDto.AddRes.from(operator);
    }

    /**
     * 이메일을 쓰는 계정을 확인한다 (정책 10.3 제1항·제3항·제4항).
     * 활성 계정이나 기한 안의 인증 대기 이용자이면 거부하고, 기한이 지난 대기 계정과 비밀번호를 정하기 전의 운영자 계정은 치운다.
     */
    private void clearEmail(String email, Instant now) {
        userRepository.findByEmail(email).ifPresent(existing -> {
            if (existing.isActive()) {
                throw new BusinessException(ErrorCode.OPERATOR_EMAIL_IN_USE);
            }
            if (existing.isPendingExpired(now, authProperties.emailVerificationTtl())) {
                existing.discardExpiredPending(now);
            } else if (existing.isOperator()) {
                existing.discardPendingOperator(now);
            } else {
                throw new BusinessException(ErrorCode.OPERATOR_EMAIL_IN_USE);
            }
            // 부분 유니크 인덱스가 새 행과 충돌하지 않도록 soft delete를 먼저 반영한다
            userRepository.flush();
        });
    }

}

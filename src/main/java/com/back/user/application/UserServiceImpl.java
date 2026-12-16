package com.back.user.application;

import com.back.auth.AuthProperties;
import com.back.auth.application.EmailVerificationService;
import com.back.auth.application.LoginAttemptService;
import com.back.auth.application.ReauthService;
import com.back.common.error.BusinessException;
import com.back.common.error.ErrorCode;
import com.back.user.api.UserDto;
import com.back.user.domain.User;
import com.back.user.domain.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class UserServiceImpl implements UserService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final EmailVerificationService emailVerificationService;
    private final ReauthService reauthService;
    private final LoginAttemptService loginAttempts;
    private final List<WithdrawalGuard> withdrawalGuards;
    private final ApplicationEventPublisher eventPublisher;
    private final AuthProperties properties;
    private final Clock clock;

    @Override
    @Transactional
    public UserDto.SignupRes signup(UserDto.SignupReq req) {
        String email = User.normalizeEmail(req.email());
        Instant now = clock.instant();
        userRepository.findByEmail(email).ifPresent(existing -> {
            if (existing.isActive()) {
                throw new BusinessException(ErrorCode.EMAIL_DUPLICATED);
            }
            if (!existing.isPendingExpired(now, properties.emailVerificationTtl())) {
                throw new BusinessException(ErrorCode.EMAIL_PENDING_VERIFICATION);
            }
            existing.discardExpiredPending(now);
            // 부분 유니크 인덱스가 새 행과 충돌하지 않도록 soft delete를 먼저 반영한다.
            userRepository.flush();
        });

        User user = userRepository.save(User.pending(
                email, passwordEncoder.encode(req.password()), req.name().strip(), blankToNull(req.workPhone())));
        emailVerificationService.send(user.getId(), user.getEmail());
        return UserDto.SignupRes.from(user);
    }

    @Override
    public UserDto.DetailRes getMe(long userId) {
        return UserDto.DetailRes.from(getUser(userId));
    }

    @Override
    @Transactional
    public UserDto.DetailRes updateMe(long userId, UserDto.UpdateReq req) {
        User user = getUser(userId);
        user.updateProfile(req.name().strip(), blankToNull(req.workPhone()));
        return UserDto.DetailRes.from(user);
    }

    @Override
    @Transactional
    public void changeNotificationSettings(long userId, UserDto.NotificationSettingsReq req) {
        getUser(userId).changeNotificationMail(req.mailEnabled());
    }

    @Override
    @Transactional
    public void changePassword(long userId, UserDto.ChangePasswordReq req, String currentSessionId) {
        loginAttempts.assertNotLocked(userId);
        User user = getUser(userId);
        if (!passwordEncoder.matches(req.currentPassword(), user.getPasswordHash())) {
            throw loginAttempts.recordFailure(userId, ErrorCode.CURRENT_PASSWORD_MISMATCH);
        }
        loginAttempts.reset(userId);
        user.changePasswordHash(passwordEncoder.encode(req.newPassword()));
        eventPublisher.publishEvent(new UserEvents.PasswordChanged(userId, currentSessionId));
    }

    @Override
    @Transactional
    public void withdraw(long userId, String password, String code) {
        // users 행을 먼저 잠가 운영자의 그룹 복구(OWNER 행 FOR SHARE)와 직렬화한다. 복구가 먼저면 커밋을 기다린 뒤
        // 아래 탈퇴 조건 검사가 복구된 그룹을 보고, 탈퇴가 먼저면 복구가 탈퇴를 보고 거부한다 (정책 2.6 제5항, 7.8 제1항)
        User locked = userRepository.findAnyForUpdate(userId)
                .filter(user -> !user.isDeleted())
                .orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHENTICATED));
        // 운영자 계정은 탈퇴할 수 없다 (정책 10.1 제5항). 재확인보다 먼저 거부해 실패 횟수를 늘리지 않는다
        if (locked.isOperator()) {
            throw new BusinessException(ErrorCode.OPERATOR_NOT_ALLOWED);
        }
        reauthService.verify(userId, password, code);
        withdrawalGuards.forEach(guard -> guard.check(userId));
        locked.withdraw(clock.instant());
        eventPublisher.publishEvent(new UserEvents.Withdrawn(userId));
    }

    private User getUser(long userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHENTICATED));
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }
}

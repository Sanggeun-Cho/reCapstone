package com.back.auth.application;

import com.back.auth.AuthProperties;
import com.back.auth.support.OneTimeTokenStore;
import com.back.auth.support.OneTimeTokenStore.Purpose;
import com.back.common.error.BusinessException;
import com.back.common.error.ErrorCode;
import com.back.user.domain.User;
import com.back.user.domain.UserRepository;
import java.time.Clock;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class OperatorSetupServiceImpl implements OperatorSetupService {

    private final OneTimeTokenStore tokenStore;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final LoginAttemptService loginAttempts;
    private final AuthProperties properties;
    private final Clock clock;

    @Override
    @Transactional
    public void setup(String token, String newPassword) {
        Instant now = clock.instant();
        User operator = tokenStore.consume(Purpose.OPERATOR_SETUP, token)
                .flatMap(userRepository::findById)
                .filter(user -> user.isOperator() && !user.isActive())
                .filter(user -> !user.isPendingExpired(now, properties.emailVerificationTtl()))
                .orElseThrow(() -> new BusinessException(ErrorCode.INVALID_TOKEN));
        operator.changePasswordHash(passwordEncoder.encode(newPassword));
        operator.verifyEmail(now);
        loginAttempts.reset(operator.getId());
    }
}

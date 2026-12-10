package com.back.operator.application;

import com.back.auth.AuthProperties;
import com.back.operator.api.OperatorDto;
import com.back.operator.domain.OperationAction;
import com.back.operator.domain.OperationTarget;
import com.back.user.api.UserDto;
import com.back.user.domain.User;
import com.back.user.domain.UserRepository;
import com.back.user.domain.UserRole;
import com.back.user.domain.UserStatus;
import jakarta.persistence.EntityManager;
import jakarta.validation.Validator;
import java.time.Clock;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 오류는 어느 환경변수가 어떤 규칙에 걸렸는지 알리고, 비밀번호 값과 이메일 값은 로그와 예외 메시지에 넣지 않는다 (정책 10.1 제2항).
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class OperatorBootstrapServiceImpl implements OperatorBootstrapService {

    static final String EMAIL_KEY = "OPERATOR_BOOTSTRAP_EMAIL";
    static final String PASSWORD_KEY = "OPERATOR_BOOTSTRAP_PASSWORD";
    static final String NAME_KEY = "OPERATOR_BOOTSTRAP_NAME";
    static final String DEFAULT_NAME = "운영자";
    static final String REASON = "첫 실행 시 서버 설정으로 생성";
    static final int EMAIL_MAX = 254;
    static final int NAME_MAX = 50;

    /** 여러 서버가 동시에 시작해도 운영자를 하나만 만든다 */
    private static final long LOCK_KEY = 0x0B0075_7A11L;

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final OperationRecorder recorder;
    private final Validator validator;
    private final AuthProperties authProperties;
    private final EntityManager em;
    private final Clock clock;

    @Override
    @Transactional
    public void bootstrap(Settings settings) {
        boolean hasEmail = settings.email() != null && !settings.email().isBlank();
        boolean hasPassword = settings.password() != null && !settings.password().isEmpty();
        if (!hasEmail && !hasPassword) {
            return;
        }
        em.createNativeQuery("SELECT pg_advisory_xact_lock(:key)").setParameter("key", LOCK_KEY).getSingleResult();
        if (userRepository.existsByRoleAndStatus(UserRole.OPERATOR, UserStatus.ACTIVE)) {
            return;
        }
        if (!hasEmail || !hasPassword) {
            log.warn("첫 운영자를 만들지 않았습니다. {}가 비어 있습니다. 이메일과 비밀번호를 모두 지정해야 만듭니다.",
                    hasEmail ? PASSWORD_KEY : EMAIL_KEY);
            return;
        }

        String email = User.normalizeEmail(settings.email());
        String name = settings.name() == null || settings.name().isBlank() ? DEFAULT_NAME : settings.name().strip();
        validate(email, settings.password(), name);

        Instant now = clock.instant();
        userRepository.findByEmail(email).ifPresent(existing -> {
            if (existing.isActive() || !existing.isPendingExpired(now, authProperties.emailVerificationTtl())) {
                throw fail(EMAIL_KEY + "은(는) 이미 쓰는 이메일입니다. 다른 계정이 쓰지 않는 이메일로 바꿔 주세요.");
            }
            existing.discardExpiredPending(now);
            userRepository.flush();
        });

        User operator = userRepository.saveAndFlush(
                User.bootstrapOperator(email, passwordEncoder.encode(settings.password()), name, now));
        recorder.record(operator.getId(), OperationAction.OPERATOR_BOOTSTRAPPED, OperationTarget.user(operator.getId()),
                REASON);
        log.info("첫 운영자 계정을 만들었습니다. id={}", operator.getId());
    }

    private void validate(String email, String password, String name) {
        if (email.length() > EMAIL_MAX) {
            throw fail(EMAIL_KEY + " 길이는 " + EMAIL_MAX + "자 이하여야 합니다.");
        }
        if (!validator.validateValue(OperatorDto.AddReq.class, "email", email).isEmpty()) {
            throw fail(EMAIL_KEY + " 형식이 올바르지 않습니다. 이메일 주소를 지정해 주세요.");
        }
        if (password.length() < UserDto.PASSWORD_MIN || password.length() > UserDto.PASSWORD_MAX) {
            throw fail(PASSWORD_KEY + " 길이는 " + UserDto.PASSWORD_MIN + "~" + UserDto.PASSWORD_MAX + "자여야 합니다.");
        }
        if (name.length() > NAME_MAX) {
            throw fail(NAME_KEY + " 길이는 " + NAME_MAX + "자 이하여야 합니다.");
        }
    }


    private static IllegalStateException fail(String reason) {
        String message = "첫 운영자 계정을 만들 수 없어 서버를 시작하지 않습니다. " + reason;
        log.error(message);
        return new IllegalStateException(message);
    }
}

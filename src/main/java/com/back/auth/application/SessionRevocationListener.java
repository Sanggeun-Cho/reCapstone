package com.back.auth.application;

import com.back.user.application.UserEvents;
import lombok.RequiredArgsConstructor;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * 계정 변경이 커밋된 뒤에 세션을 종료한다. 트랜잭션이 롤백되면 세션은 그대로 둔다.
 * 커밋 뒤 작업 중 마지막에 돈다({@link #ORDER}). 세션 종료(Redis)가 실패해도 그보다 앞선 보안 안내 메일은 이미 나간다.
 */
@Component
@RequiredArgsConstructor
public class SessionRevocationListener {

    /** 커밋 뒤 리스너 순서. 인증 메일({@code AuthMailSender})보다 뒤 */
    public static final int ORDER = 100;

    private final SessionService sessionService;

    @Order(ORDER)
    @TransactionalEventListener(fallbackExecution = true)
    public void on(UserEvents.Suspended event) {
        sessionService.revokeAll(event.userId());
    }

    @Order(ORDER)
    @TransactionalEventListener(fallbackExecution = true)
    public void on(UserEvents.TwoFactorReset event) {
        sessionService.revokeAll(event.userId());
    }

    @TransactionalEventListener(fallbackExecution = true)
    public void on(UserEvents.Withdrawn event) {
        sessionService.revokeAll(event.userId());
    }

    @TransactionalEventListener(fallbackExecution = true)
    public void on(UserEvents.PasswordChanged event) {
        if (event.keepSessionId() == null) {
            sessionService.revokeAll(event.userId());
        } else {
            sessionService.revokeOthers(event.userId(), event.keepSessionId());
        }
    }
}

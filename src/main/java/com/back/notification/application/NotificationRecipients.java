package com.back.notification.application;

import com.back.user.domain.User;
import com.back.user.domain.UserRepository;
import com.back.user.domain.UserRole;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 누가 알림과 알림 메일을 받을 수 있는가를 한 곳에서 정한다 (이슈 #39 "받는 사람").
 * 활성 이용자만 받는다. 탈퇴·인증 대기 계정과 운영자 계정에는 만들지 않는다 (정책 11.1 제4항). S8-b는 정지 상태(앱 안 알림은 쌓고 메일은 보내지 않음)를 여기에만 더한다.
 */
@Component
@RequiredArgsConstructor
public class NotificationRecipients {

    private final UserRepository userRepository;

    /** 앱 안 알림을 만들 수 있다 */
    public boolean canNotify(long userId) {
        return userRepository.findById(userId).filter(NotificationRecipients::active).isPresent();
    }

    /**
     * 알림 메일을 보낼 수 있다: 받을 수 있고 메일 설정이 켜져 있으며 정지되지 않았다 (정책 11.3 제2항·제5항, 10.7 제6항).
     * 메일 할 일을 만들 때와 보내기 직전에 모두 이 판정을 쓴다.
     */
    public boolean canMail(long userId) {
        return userRepository.findById(userId)
                .filter(NotificationRecipients::active)
                .filter(user -> !user.isSuspended())
                .filter(User::isNotificationMailEnabled)
                .isPresent();
    }

    private static boolean active(User user) {
        // 이용자 역할만 받는다(허용 목록). 역할이 늘어도 새 역할이 저절로 알림을 받지 않게 한다
        return user.isActive() && !user.isDeleted() && user.getRole() == UserRole.USER;
    }
}

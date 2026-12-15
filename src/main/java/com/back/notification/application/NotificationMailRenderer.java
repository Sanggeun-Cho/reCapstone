package com.back.notification.application;

import com.back.auth.AuthProperties;
import com.back.notification.domain.NotificationType;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.stereotype.Component;

/**
 * 알림 메일의 제목과 본문 (정책 11.3). 남은 시간은 제목에 고정하지 않고 본문에 기한으로 쓴다.
 * 본문 끝에는 수신을 끄는 방법을 눈에 거슬리지 않게 적는다 (E-10).
 */
@Component
@RequiredArgsConstructor
public class NotificationMailRenderer {

    private final NotificationMessages messages;
    private final AuthProperties authProperties;

    /** 메일을 만들 재료 */
    public record Content(NotificationType type, String to, long handoverId, String groupName, String spaceName,
            Instant deadline) {
    }

    public SimpleMailMessage render(Content content) {
        String deadline = messages.deadline(content.deadline());
        boolean turn = content.type() == NotificationType.SIGNATURE_TURN;
        String subject = turn ? "[인계점] 서명할 차례입니다: " : "[인계점] 인계 기한이 다가옵니다: ";
        String message = turn ? messages.signatureTurn(content.spaceName(), deadline)
                : messages.expiring(content.spaceName(), deadline);
        String frontend = authProperties.frontendUrl();

        SimpleMailMessage mail = new SimpleMailMessage();
        mail.setFrom(authProperties.mailFrom());
        mail.setTo(content.to());
        mail.setSubject(subject + content.spaceName());
        mail.setText("""
                %s

                그룹: %s
                스페이스: %s
                기한: %s

                인계 화면: %s/handovers/%d


                —
                알림 메일을 받고 싶지 않으면 인계점 프로필의 알림 설정에서 끌 수 있습니다: %s/profile
                """.formatted(message, content.groupName(), content.spaceName(), deadline, frontend,
                content.handoverId(), frontend));
        return mail;
    }
}

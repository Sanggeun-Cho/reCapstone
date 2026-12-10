package com.back.notification;

import static org.awaitility.Awaitility.await;

import com.back.support.NotificationTestSupport;
import java.time.Duration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;

/**
 * 메일 처리기 깨우기 (NTF-36). 처리기를 켜고 폴링 간격을 길게 두어, 커밋 뒤 깨우기만으로 보내는지 본다.
 * 설정이 달라 애플리케이션 컨텍스트를 하나 더 띄운다.
 */
@TestPropertySource(properties = {
        "app.notification.mail-worker-enabled=true",
        "app.notification.mail-poll-interval=PT1H"
})
class NotificationMailTriggerTest extends NotificationTestSupport {

    @Test
    @DisplayName("NTF-36: 메일 할 일이 커밋되면 처리기가 깨어나 폴링 간격을 기다리지 않고 보낸다")
    void wakesAfterCommit() throws Exception {
        long id = startByBob();
        greenMail.purgeEmailFromAllMailboxes();

        signOk(BOB, id);

        // 할 일 정리까지 끝난 뒤 테스트를 마쳐야 정리(TRUNCATE)와 겹치지 않는다
        await().atMost(Duration.ofSeconds(10)).until(() -> mailsTo(CAROL).size() == 1 && allMailJobs() == 0);
    }
}

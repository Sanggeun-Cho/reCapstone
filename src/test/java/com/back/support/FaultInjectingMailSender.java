package com.back.support;

import jakarta.mail.internet.MimeMessage;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSenderImpl;

/**
 * GreenMail로 보내면서 장애를 넣을 수 있는 메일 발송기 (NTF-32d, 33, 34a).
 * 서비스의 모든 메일(인증·초대·알림)이 이 빈을 거친다. 장애를 넣지 않으면 그대로 보낸다.
 */
public class FaultInjectingMailSender extends JavaMailSenderImpl {

    private final AtomicInteger remainingFailures = new AtomicInteger();
    private volatile Supplier<? extends RuntimeException> failure;

    /** 다음 {@code times}번의 발송을 {@code failure}로 실패시킨다. {@link Integer#MAX_VALUE}면 계속 실패 */
    public void failTimes(int times, Supplier<? extends RuntimeException> failure) {
        this.failure = failure;
        remainingFailures.set(times);
    }

    public void reset() {
        remainingFailures.set(0);
        failure = null;
    }

    @Override
    protected void doSend(MimeMessage[] mimeMessages, Object[] originalMessages) throws MailException {
        Supplier<? extends RuntimeException> current = failure;
        int left = remainingFailures.getAndUpdate(n -> n > 0 && n != Integer.MAX_VALUE ? n - 1 : n);
        if (left > 0 && current != null) {
            throw current.get();
        }
        super.doSend(mimeMessages, originalMessages);
    }
}

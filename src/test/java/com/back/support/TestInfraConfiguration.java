package com.back.support;

import com.back.file.storage.S3FileStorage;
import com.back.handover.application.HandoverStatusImpl;
import com.icegreen.greenmail.util.GreenMail;
import com.icegreen.greenmail.util.ServerSetupTest;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.DynamicPropertyRegistrar;

/**
 * 모든 통합 테스트가 공유하는 테스트 전용 빈: 움직이는 시계, 메일 수신 서버(GreenMail), 탈퇴 차단 스위치, 인계 상태 대역, SQL 카운터, 커밋 후 이벤트 기록기, 언어 모델 대역.
 * 같은 구성을 공유해야 애플리케이션 컨텍스트와 컨테이너를 한 번만 띄운다.
 */
@TestConfiguration(proxyBeanMethods = false)
public class TestInfraConfiguration {

    /** 컨텍스트가 하나뿐이라 한 인스턴스를 데이터소스 감싸기와 주입에 함께 쓴다. */
    private static final QueryCounter QUERY_COUNTER = new QueryCounter();

    @Bean
    static QueryCounter queryCounter() {
        return QUERY_COUNTER;
    }

    /** 데이터소스를 감싸 실행된 SQL 수를 센다. 빈 후처리기라 다른 빈보다 먼저 만들어지도록 static으로 둔다. */
    @Bean
    static BeanPostProcessor queryCountingDataSource() {
        return QUERY_COUNTER.dataSourceWrapper();
    }

    @Bean
    @Primary
    MutableClock mutableClock() {
        return new MutableClock();
    }

    @Bean(destroyMethod = "stop")
    GreenMail greenMail() {
        GreenMail greenMail = new GreenMail(ServerSetupTest.SMTP.dynamicPort());
        greenMail.start();
        return greenMail;
    }

    @Bean
    DynamicPropertyRegistrar mailProperties(GreenMail greenMail) {
        return registry -> {
            registry.add("spring.mail.host", () -> "127.0.0.1");
            registry.add("spring.mail.port", () -> greenMail.getSmtp().getPort());
        };
    }

    /** GreenMail로 보내는 발송기. 장애를 넣을 수 있다 (NTF-32d, 33, 34a). 자동 구성의 발송기 대신 쓰인다. */
    @Bean
    @Primary
    FaultInjectingMailSender faultInjectingMailSender(GreenMail greenMail) {
        FaultInjectingMailSender sender = new FaultInjectingMailSender();
        sender.setHost("127.0.0.1");
        sender.setPort(greenMail.getSmtp().getPort());
        sender.setDefaultEncoding("UTF-8");
        return sender;
    }

    @Bean
    ToggleableWithdrawalGuard toggleableWithdrawalGuard() {
        return new ToggleableWithdrawalGuard();
    }

    /** 실제 저장소(RustFS)에 넘기면서 장애를 넣을 수 있는 대역. 서비스에는 이 빈이 주입된다. */
    @Bean
    @Primary
    FaultInjectingFileStorage faultInjectingFileStorage(S3FileStorage fileStorage) {
        return new FaultInjectingFileStorage(fileStorage);
    }

    /** 커밋된 인수인계서 이벤트를 기록한다 (EVT-01, EVT-02). */
    @Bean
    AfterCommitEvents afterCommitEvents() {
        return new AfterCommitEvents();
    }

    /** 채팅 모델 대역. 받은 프롬프트를 기록한다 (정책 6.4: 자동 테스트는 외부 모델을 부르지 않는다). */
    @Bean
    @Primary
    FakeChatModel fakeChatModel() {
        return new FakeChatModel();
    }

    /** 결정적 임베딩 대역 */
    @Bean
    @Primary
    FakeEmbeddingModel fakeEmbeddingModel() {
        return new FakeEmbeddingModel();
    }

    /** 진행 중인 인계를 흉내 낼 수 있게 실제 구현({@code HandoverStatusImpl})을 감싼다. 서비스에는 이 빈이 주입된다. */
    @Bean
    @Primary
    FakeHandoverStatus fakeHandoverStatus(HandoverStatusImpl real) {
        return new FakeHandoverStatus(real);
    }
}

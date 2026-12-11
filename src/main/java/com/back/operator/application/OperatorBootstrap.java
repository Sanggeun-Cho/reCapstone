package com.back.operator.application;

import com.back.operator.OperatorProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * 서버가 시작할 때 첫 운영자를 만든다 (정책 10.1 제2항). 설정이 규칙에 어긋나면 예외로 기동을 멈춘다.
 */
@Component
@RequiredArgsConstructor
public class OperatorBootstrap implements ApplicationRunner {

    private final OperatorBootstrapService bootstrapService;
    private final OperatorProperties properties;

    @Override
    public void run(ApplicationArguments args) {
        OperatorProperties.Bootstrap settings = properties.bootstrap();
        bootstrapService.bootstrap(
                new OperatorBootstrapService.Settings(settings.email(), settings.password(), settings.name()));
    }
}

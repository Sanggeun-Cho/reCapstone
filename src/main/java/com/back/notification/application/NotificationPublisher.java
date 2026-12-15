package com.back.notification.application;

/**
 * 알림 발행 지점 (DESIGN_REVIEW.md 6.17). 업무 트랜잭션 안에서만 부를 수 있다.
 * 받는 사람이 알림을 받을 수 없거나(탈퇴, 인증 대기, 운영자) 행위자 본인이면 아무것도 만들지 않는다.
 * 메일 종류이고 메일을 받을 수 있으면 메일 할 일도 같은 트랜잭션에 쓰고, 커밋 뒤 메일 처리기를 깨운다.
 * S8-b의 운영자 조치 알림도 이 인터페이스를 부른다.
 */
public interface NotificationPublisher {

    void publish(NotificationCommand command);
}

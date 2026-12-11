package com.back.notification.application;

import java.util.Optional;

/** 알림 메일 처리기 (아웃박스, DESIGN_REVIEW.md 6.17). 메모리 상태 없이 메일 할 일 테이블만 보고 일한다. */
public interface NotificationMailWorker {

    /** 기한이 된 대기 할 일 하나를 RUNNING으로 가져온다 (FOR UPDATE SKIP LOCKED). 할 일 id */
    Optional<Long> claim();

    /** 기한이 된 할 일을 모두 처리한다. 처리한 할 일 수 */
    int drain();
}

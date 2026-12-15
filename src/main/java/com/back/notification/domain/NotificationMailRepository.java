package com.back.notification.domain;

import org.springframework.data.jpa.repository.JpaRepository;

/** 메일 할 일을 만든다. 가져가기·재시도·삭제는 처리기가 네이티브 SQL로 한다 */
public interface NotificationMailRepository extends JpaRepository<NotificationMail, Long> {
}

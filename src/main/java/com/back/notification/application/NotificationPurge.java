package com.back.notification.application;

import java.time.Instant;
import java.util.Collection;

/** 알림 정리 (정책 11.2 제3항, 2.6). 영구 삭제 트랜잭션 안에서 부른다. 메일 할 일은 FK로 함께 지워진다. */
public interface NotificationPurge {

    /** 만든 지 보관 기간({@code app.notification.retention})이 된 알림을 지운다. 지운 수 */
    int deleteExpired(Instant now);

    /** 영구 삭제되는 그룹을 가리키는 알림. 초대 행보다 먼저 지운다 */
    void deleteForGroups(Collection<Long> groupIds);

    /** 영구 삭제되는 스페이스(와 그 인계)를 가리키는 알림. 인계 행보다 먼저 지운다 */
    void deleteForSpaces(Collection<Long> spaceIds);
}

package com.back.handover.application;

import org.springframework.stereotype.Component;

/**
 * 기한이 지났지만 아직 정리되지 않은 인계를 "기한 만료"로 정리한다 (정책 5.5 제3항). 종료 시각은 기한이다.
 * 정리할 행이 없으면 아무것도 하지 않는다(멱등). 부르는 쪽의 잠금 순서(그룹 → 스페이스 → 인계 행)를 지킨다.
 */
@Component
public class HandoverExpirer {

    /** 스페이스의 만료된 인계를 정리한다. 다시 시작, 긴급 재지정이 부른다 */
    public void expireOverdueOf(long spaceId) {
        throw new UnsupportedOperationException("S5 구현 전");
    }

    /** 그룹에서 이 사용자가 인수자인 만료된 인계를 정리한다. 그룹 이탈·멤버 제거·탈퇴가 멤버 행을 지우기 전에 부른다 */
    public void expireOverdueForReceiver(long groupId, long userId) {
        throw new UnsupportedOperationException("S5 구현 전");
    }

    /** 인계 한 건을 정리한다. 만료 작업이 건마다 자기 트랜잭션에서 부른다. 바꿨으면 true */
    public boolean expire(long handoverId) {
        throw new UnsupportedOperationException("S5 구현 전");
    }
}

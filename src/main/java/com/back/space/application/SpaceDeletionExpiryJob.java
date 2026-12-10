package com.back.space.application;

import org.springframework.stereotype.Component;

/** 스페이스 삭제 요청 만료 작업 (정책 3.4 제4항, 11.1). 기한이 지난 대기 요청을 만료로 바꾸고 양쪽에 알린다. */
@Component
public class SpaceDeletionExpiryJob {

    /** 만료시킨 요청 수 */
    public int run() {
        throw new UnsupportedOperationException("S7-b 구현 전");
    }
}

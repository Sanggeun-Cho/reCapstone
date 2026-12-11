package com.back.operator.application;

import java.time.Instant;

/**
 * 보관 기간(1년, 정책 10.4 제3항)이 지난 운영 기록을 지운다. 영구 삭제 작업({@code PurgeServiceImpl})이 같은 트랜잭션
 * ({@code app.purge = 'on'})에서 부른다. 운영 기록은 대상의 영구 삭제와 관계없이 기간으로만 지운다 (10.4 제4항).
 */
public interface OperationLogPurge {

    /** 지운 행 수 */
    int deleteExpired(Instant now);
}

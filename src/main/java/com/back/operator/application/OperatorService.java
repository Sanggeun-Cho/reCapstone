package com.back.operator.application;

import com.back.operator.api.OperatorDto;

/**
 * 운영자 기능 (정책 10.3).
 */
public interface OperatorService {

    /** 운영자 계정을 추가하고 비밀번호 설정 링크를 보낸다. 운영 기록을 남긴다. */
    OperatorDto.AddRes add(long operatorId, OperatorDto.AddReq req);
}

package com.back.operator.application;

import com.back.operator.api.OperatorDto;
import com.back.space.api.SpaceDto;

/**
 * 운영자의 변경 작업 (정책 10.6, 10.7). 모든 작업은 {@link OperatorGuard} → 본인 재확인 → 대상 잠금·존재 → 상태 규칙 → 변경 →
 * 운영 기록 → 이벤트 순서로 처리한다 (이슈 #44 "검사 순서").
 */
public interface OperatorActionService {

    /** C1 보관 중인 그룹 복구 (10.6 제2항) */
    void restoreGroup(long operatorId, long groupId, OperatorDto.ActionReq req);

    /** C2 보관 중인 스페이스 복구 (10.6 제3항) */
    void restoreSpace(long operatorId, long spaceId, OperatorDto.ActionReq req);

    /** C3 진행 중인 인계 취소 (10.6 제4항) */
    void cancelHandover(long operatorId, long handoverId, OperatorDto.ActionReq req);

    /** C4 스페이스 담당자 지정·비우기 (10.6 제5항) */
    SpaceDto.Res changeAssignee(long operatorId, long spaceId, OperatorDto.AssigneeReq req);

    /** C5 2단계 인증 초기화 (10.6 제6항) */
    void resetTwoFactor(long operatorId, long userId, OperatorDto.ActionReq req);

    /** C6 회원 정지 (10.7) */
    void suspend(long operatorId, long userId, OperatorDto.ActionReq req);

    /** C7 회원 정지 해제 (10.7) */
    void unsuspend(long operatorId, long userId, OperatorDto.ActionReq req);
}

package com.back.space.application;

import com.back.space.api.SpaceDto;
import org.jspecify.annotations.Nullable;

/**
 * 스페이스와 담당자 (정책 제3장). 목록·이력 조회는 {@link SpaceQueryService}가 맡는다.
 */
public interface SpaceService {

    SpaceDto.Res create(long userId, long groupId, SpaceDto.NameReq req);

    SpaceDto.DetailRes detail(long userId, long spaceId);

    SpaceDto.Res rename(long userId, long spaceId, SpaceDto.NameReq req);

    /** 담당자가 없는 스페이스에 지정한다. 긴급 재지정으로 비운 적이 있으면 공석 충원(REFILL), 아니면 최초 지정(INITIAL). */
    SpaceDto.Res assign(long userId, long spaceId, SpaceDto.AssigneeReq req);

    /** 긴급 재지정 (정책 3.3). 진행 중인 인계가 있어도 실행하며, 그 인계의 취소는 S5에서 붙인다. */
    SpaceDto.Res forceReassign(long userId, long spaceId, SpaceDto.ForcedReassignmentReq req);

    /**
     * 운영자의 담당자 지정·비우기 (정책 10.7 제5항). 담당자가 있으면 긴급 재지정, 없으면 최초 지정·공석 충원과 같다.
     * 변경 이력의 실행자는 운영자이고 사유는 "운영자 조치"다. 운영자 판정·재확인·운영 기록은 호출자가 같은 트랜잭션에서 한다.
     *
     * @param userId 새 담당자. null이면 비운다
     */
    SpaceDto.Res changeAssigneeByOperator(long operatorId, long spaceId, @Nullable Long userId);
}

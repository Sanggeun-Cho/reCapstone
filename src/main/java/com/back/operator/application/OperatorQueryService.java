package com.back.operator.application;

import com.back.common.api.PageDto;
import com.back.group.api.GroupDto;
import com.back.handover.api.HandoverDto;
import com.back.operator.api.OperatorDto;
import com.back.space.api.SpaceDto;
import com.back.user.domain.UserRole;
import org.jspecify.annotations.Nullable;

/**
 * 운영 조회 (정책 10.5). 모든 메서드가 먼저 {@link OperatorGuard}로 운영자를 확인한다. 조회는 운영 기록에 남기지 않는다.
 */
public interface OperatorQueryService {

    int MAX_PAGE_SIZE = 100;

    /** 회원 목록. 탈퇴·치워진 계정은 빼고 인증 대기 계정은 넣는다 */
    PageDto.PageRes<OperatorDto.UserRow> users(long operatorId, @Nullable String q, @Nullable UserRole role,
            int page, int size);

    /** 회원 상세. 탈퇴 계정도 보이고, 치워진 인증 대기 계정은 없는 것으로 본다 */
    OperatorDto.UserDetailRes user(long operatorId, long userId);

    PageDto.PageRes<OperatorDto.GroupRow> groups(long operatorId, @Nullable String q, OperatorDto.GroupState state,
            int page, int size);

    OperatorDto.GroupDetailRes group(long operatorId, long groupId);

    PageDto.PageRes<GroupDto.HistoryRes> memberHistory(long operatorId, long groupId, int page, int size);

    OperatorDto.SpaceDetailRes space(long operatorId, long spaceId);

    PageDto.PageRes<SpaceDto.AssignmentChangeRes> assignmentChanges(long operatorId, long spaceId, int page,
            int size);

    PageDto.PageRes<OperatorDto.HandoverRow> handovers(long operatorId, OperatorDto.HandoverState state, int page,
            int size);

    PageDto.PageRes<HandoverDto.SummaryRes> spaceHandovers(long operatorId, long spaceId, int page, int size);

    HandoverDto.DetailRes handover(long operatorId, long handoverId);

    /** 지워진 대화 기록. 지워진 때부터 90일 안의 것만 */
    PageDto.PageRes<OperatorDto.ChatArchiveRes> chatArchives(long operatorId, long spaceId, @Nullable Long userId,
            int page, int size);

    /** 운영 기록. 보관 기간이 지난 행은 빼고 최근 순 */
    PageDto.PageRes<OperatorDto.OperationLogRes> operationLogs(long operatorId, OperatorDto.LogFilter filter,
            int page, int size);
}

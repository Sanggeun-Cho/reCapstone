package com.back.operator.application;

import com.back.common.api.PageDto;
import com.back.group.api.GroupDto;
import com.back.handover.api.HandoverDto;
import com.back.operator.api.OperatorDto;
import com.back.space.api.SpaceDto;
import com.back.user.domain.UserRole;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class OperatorQueryServiceImpl implements OperatorQueryService {

    private static UnsupportedOperationException notYet() {
        return new UnsupportedOperationException("S8-b1 구현 전");
    }

    @Override
    public PageDto.PageRes<OperatorDto.UserRow> users(long operatorId, @Nullable String q, @Nullable UserRole role,
            int page, int size) {
        throw notYet();
    }

    @Override
    public OperatorDto.UserDetailRes user(long operatorId, long userId) {
        throw notYet();
    }

    @Override
    public PageDto.PageRes<OperatorDto.GroupRow> groups(long operatorId, @Nullable String q,
            OperatorDto.GroupState state, int page, int size) {
        throw notYet();
    }

    @Override
    public OperatorDto.GroupDetailRes group(long operatorId, long groupId) {
        throw notYet();
    }

    @Override
    public PageDto.PageRes<GroupDto.HistoryRes> memberHistory(long operatorId, long groupId, int page, int size) {
        throw notYet();
    }

    @Override
    public OperatorDto.SpaceDetailRes space(long operatorId, long spaceId) {
        throw notYet();
    }

    @Override
    public PageDto.PageRes<SpaceDto.AssignmentChangeRes> assignmentChanges(long operatorId, long spaceId, int page,
            int size) {
        throw notYet();
    }

    @Override
    public PageDto.PageRes<OperatorDto.HandoverRow> handovers(long operatorId, OperatorDto.HandoverState state,
            int page, int size) {
        throw notYet();
    }

    @Override
    public PageDto.PageRes<HandoverDto.SummaryRes> spaceHandovers(long operatorId, long spaceId, int page,
            int size) {
        throw notYet();
    }

    @Override
    public HandoverDto.DetailRes handover(long operatorId, long handoverId) {
        throw notYet();
    }

    @Override
    public PageDto.PageRes<OperatorDto.ChatArchiveRes> chatArchives(long operatorId, long spaceId,
            @Nullable Long userId, int page, int size) {
        throw notYet();
    }

    @Override
    public PageDto.PageRes<OperatorDto.OperationLogRes> operationLogs(long operatorId, OperatorDto.LogFilter filter,
            int page, int size) {
        throw notYet();
    }
}

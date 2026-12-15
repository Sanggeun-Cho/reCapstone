package com.back.group.application;

import com.back.common.api.CursorToken;
import com.back.common.api.PageDto;
import com.back.common.error.BusinessException;
import com.back.common.error.ErrorCode;
import com.back.group.api.GroupDto;
import com.back.group.application.GroupAccessPolicy.Action;
import com.back.group.query.GroupQueryMapper;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class GroupQueryServiceImpl implements GroupQueryService {

    private final GroupQueryMapper mapper;
    private final GroupAccessPolicy accessPolicy;

    @Override
    public PageDto.TokenCursorRes<GroupDto.SummaryRes> myGroups(long userId, GroupDto.MyGroupSort sort,
            @Nullable CursorToken after, int size) {
        List<GroupDto.SummaryRes> fetched = mapper.findMyGroups(userId, sort.name(),
                        after == null ? null : after.id(), after == null ? null : after.name(), size + 1).stream()
                .map(row -> new GroupDto.SummaryRes(row.id(), row.name(), row.owner()))
                .toList();
        return PageDto.TokenCursorRes.of(fetched, size, last -> CursorToken.of(sort, last.id(), last.name(), null));
    }

    @Override
    public GroupDto.DetailRes detail(long userId, long groupId) {
        accessPolicy.checkAndGet(userId, groupId, Action.VIEW);
        GroupQueryMapper.DetailRow row = mapper.findDetail(groupId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        return new GroupDto.DetailRes(row.id(), row.name(), new GroupDto.UserRef(row.ownerId(), row.ownerName()),
                row.memberCount());
    }

    @Override
    public List<GroupDto.MemberRes> members(long userId, long groupId) {
        accessPolicy.checkAndGet(userId, groupId, Action.VIEW);
        return mapper.findMembers(groupId).stream()
                .map(row -> new GroupDto.MemberRes(row.userId(), row.name(), row.email(), row.workPhone(),
                        row.owner(), row.joinedAt()))
                .toList();
    }

    @Override
    public List<GroupDto.HistoryRes> history(long userId, long groupId) {
        accessPolicy.checkAndGet(userId, groupId, Action.MANAGE);
        return mapper.findHistory(groupId).stream()
                .map(row -> new GroupDto.HistoryRes(
                        new GroupDto.RecordedUserRef(row.userId(), row.userName(), row.userWithdrawn()), row.type(),
                        new GroupDto.RecordedUserRef(row.actorId(), row.actorName(), row.actorWithdrawn()),
                        row.occurredAt()))
                .toList();
    }
}

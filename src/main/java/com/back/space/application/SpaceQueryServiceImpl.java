package com.back.space.application;

import com.back.common.api.PageDto;
import com.back.group.api.GroupDto;
import com.back.group.application.GroupAccessPolicy;
import com.back.space.api.SpaceDto;
import com.back.space.application.SpaceAccessPolicy.Action;
import com.back.space.query.SpaceQueryMapper;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class SpaceQueryServiceImpl implements SpaceQueryService {

    private final SpaceQueryMapper mapper;
    private final GroupAccessPolicy groupAccessPolicy;
    private final SpaceAccessPolicy accessPolicy;
    private final Clock clock;

    @Override
    public PageDto.PageRes<SpaceDto.SummaryRes> groupSpaces(long userId, long groupId, int page, int size) {
        groupAccessPolicy.checkAndGet(userId, groupId, GroupAccessPolicy.Action.MANAGE);
        long total = mapper.countGroupSpaces(groupId);
        long offset = (long) (page - 1) * size;
        List<SpaceDto.SummaryRes> content = mapper.findGroupSpaces(groupId, offset, size, clock.instant()).stream()
                .map(row -> new SpaceDto.SummaryRes(row.id(), row.name(),
                        row.assigneeId() == null ? null : new GroupDto.UserRef(row.assigneeId(), row.assigneeName()),
                        row.ongoingHandoverId(),
                        row.deletionPending()))
                .toList();
        return PageDto.PageRes.of(content, page, size, total);
    }

    @Override
    public PageDto.PageRes<SpaceDto.MySpaceRes> myDashboardSpaces(long userId, int page) {
        int size = DASHBOARD_PAGE_SIZE;
        Instant now = clock.instant();
        long total = mapper.countMySpaces(userId, now);
        long offset = (long) (page - 1) * size;
        List<SpaceDto.MySpaceRes> content = mapper.findMySpaces(userId, null, offset, size, now).stream()
                .map(SpaceQueryServiceImpl::mySpace)
                .toList();
        return PageDto.PageRes.of(content, page, size, total);
    }

    @Override
    public PageDto.CursorRes<SpaceDto.MySpaceRes> mySpaces(long userId, Long cursor, int size) {
        List<SpaceDto.MySpaceRes> fetched = mapper.findMySpaces(userId, cursor, null, size + 1, clock.instant())
                .stream()
                .map(SpaceQueryServiceImpl::mySpace)
                .toList();
        return PageDto.CursorRes.of(fetched, size, SpaceDto.MySpaceRes::id);
    }

    private static SpaceDto.MySpaceRes mySpace(SpaceQueryMapper.MySpaceRow row) {
        return new SpaceDto.MySpaceRes(row.id(), row.name(), new GroupDto.Res(row.groupId(), row.groupName()),
                row.assigneeId() == null ? null : new GroupDto.UserRef(row.assigneeId(), row.assigneeName()),
                row.assignee() ? SpaceDto.MyRole.ASSIGNEE : SpaceDto.MyRole.RECEIVER,
                row.handoverId() == null ? null
                        : new SpaceDto.OngoingHandoverRes(row.handoverId(), row.handoverStatus(),
                                row.handoverExpiresAt()));
    }

    @Override
    public List<SpaceDto.AssignmentChangeRes> assignmentChanges(long userId, long spaceId) {
        accessPolicy.checkAndGet(userId, spaceId, Action.VIEW_HISTORY);
        return mapper.findAssignmentChanges(spaceId).stream()
                .map(row -> new SpaceDto.AssignmentChangeRes(row.id(), row.type(),
                        ref(row.fromUserId(), row.fromUserName(), row.fromUserWithdrawn()),
                        ref(row.toUserId(), row.toUserName(), row.toUserWithdrawn()),
                        ref(row.actorId(), row.actorName(), row.actorWithdrawn()), row.reason(), row.occurredAt()))
                .toList();
    }

    private static GroupDto.RecordedUserRef ref(Long id, String name, boolean withdrawn) {
        return id == null ? null : new GroupDto.RecordedUserRef(id, name, withdrawn);
    }
}

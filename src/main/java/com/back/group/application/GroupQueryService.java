package com.back.group.application;

import com.back.common.api.CursorToken;
import com.back.common.api.PageDto;
import com.back.group.api.GroupDto;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * 그룹 목록·화면 조회 (MyBatis).
 */
public interface GroupQueryService {

    int MAX_PAGE_SIZE = 100;

    /** 내 그룹. {@code after}(같은 정렬의 커서)가 있으면 그 다음부터. */
    PageDto.TokenCursorRes<GroupDto.SummaryRes> myGroups(long userId, GroupDto.MyGroupSort sort,
            @Nullable CursorToken after, int size);

    GroupDto.DetailRes detail(long userId, long groupId);

    List<GroupDto.MemberRes> members(long userId, long groupId);

    /** 멤버 이력은 증빙이므로 OWNER만 본다. */
    List<GroupDto.HistoryRes> history(long userId, long groupId);
}

package com.back.space.application;

import com.back.common.api.PageDto;
import com.back.space.api.SpaceDto;
import java.util.List;

/**
 * 스페이스 목록·이력 조회 (MyBatis).
 */
public interface SpaceQueryService {

    int MAX_PAGE_SIZE = 100;

    /** 대시보드 내 스페이스의 페이지 크기 (TEST_SPEC SPC-04) */
    int DASHBOARD_PAGE_SIZE = 7;

    /** 그룹의 스페이스 목록. OWNER만 본다 (정책 4.3 제2항). {@code page}는 1부터 센다. */
    PageDto.PageRes<SpaceDto.SummaryRes> groupSpaces(long userId, long groupId, int page, int size);

    /** 대시보드 내 스페이스. 페이지당 {@value #DASHBOARD_PAGE_SIZE}개, 스페이스 id 내림차순. {@code page}는 1부터 센다. */
    PageDto.PageRes<SpaceDto.MySpaceRes> myDashboardSpaces(long userId, int page);

    /** 프로필 내 스페이스. 스페이스 id 내림차순, {@code cursor}보다 작은 id부터. */
    PageDto.CursorRes<SpaceDto.MySpaceRes> mySpaces(long userId, Long cursor, int size);

    /** 담당자 변경 이력. OWNER와 현재 담당자가 본다. */
    List<SpaceDto.AssignmentChangeRes> assignmentChanges(long userId, long spaceId);
}

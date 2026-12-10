package com.back.handover.application;

import com.back.common.api.PageDto;
import com.back.common.error.BusinessException;
import com.back.common.error.ErrorCode;
import com.back.group.api.GroupDto;
import com.back.handover.api.HandoverDto;
import com.back.handover.domain.Handover;
import com.back.handover.domain.HandoverRepository;
import com.back.handover.query.HandoverQueryMapper;
import com.back.space.api.SpaceDto;
import com.back.space.application.SpaceAccessPolicy;
import com.back.space.application.SpaceAccessPolicy.Action;
import com.back.space.application.SpaceAccessPolicy.Target;
import java.time.Clock;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 인계 기록 조회 (정책 5.6). 그 스페이스를 볼 수 있는 사람(OWNER, 담당자, 진행 중인 인계의 인수자)이 본다.
 * 이전 담당자와 취소된 인계의 인수자는 스페이스를 볼 수 없으므로 404다. 권한 검사를 조회보다 먼저 한다.
 * 내 서명 차례는 요청한 본인 것만 읽으므로 스페이스 권한 검사 없이 SQL 조건(당사자·지금 OWNER)으로 범위를 정한다.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class HandoverQueryServiceImpl implements HandoverQueryService {

    private final HandoverQueryMapper mapper;
    private final HandoverRepository handoverRepository;
    private final HandoverDetails details;
    private final SpaceAccessPolicy accessPolicy;
    private final Clock clock;

    @Override
    public PageDto.PageRes<HandoverDto.SummaryRes> list(long userId, long spaceId, int page, int size) {
        accessPolicy.checkAndGet(userId, spaceId, Action.READ);
        long total = mapper.countBySpace(spaceId);
        long offset = (long) (page - 1) * size;
        List<HandoverDto.SummaryRes> content = mapper.findBySpace(spaceId, offset, size, clock.instant()).stream()
                .map(row -> new HandoverDto.SummaryRes(row.id(), row.status(),
                        new HandoverDto.UserRes(row.assignorId(), row.assignorName(), row.assignorWithdrawn()),
                        new HandoverDto.UserRes(row.receiverId(), row.receiverName(), row.receiverWithdrawn()),
                        row.startedAt(), row.expiresAt(), row.endedAt(), row.cancelReason()))
                .toList();
        return PageDto.PageRes.of(content, page, size, total);
    }

    @Override
    public PageDto.CursorRes<HandoverDto.SignatureTurnRes> signatureTurns(long userId,
            HandoverDto.SignatureTurnSort sort, Long cursor, int size) {
        List<HandoverDto.SignatureTurnRes> fetched = mapper.findSignatureTurns(userId, sort.name(), cursor, size + 1,
                        clock.instant()).stream()
                .map(row -> new HandoverDto.SignatureTurnRes(row.id(), row.status(),
                        new SpaceDto.Ref(row.spaceId(), row.spaceName()),
                        new GroupDto.Res(row.groupId(), row.groupName()),
                        new HandoverDto.UserRes(row.assignorId(), row.assignorName(), row.assignorWithdrawn()),
                        new HandoverDto.UserRes(row.receiverId(), row.receiverName(), row.receiverWithdrawn()),
                        row.startedAt(), row.expiresAt()))
                .toList();
        return PageDto.CursorRes.of(fetched, size, HandoverDto.SignatureTurnRes::handoverId);
    }

    @Override
    public HandoverDto.DetailRes detail(long userId, long handoverId) {
        long spaceId = handoverRepository.findSpaceId(handoverId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        Target target = accessPolicy.checkAndGet(userId, spaceId, Action.READ);
        Handover handover = handoverRepository.findById(handoverId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        return details.of(handover, target.group().getOwnerId());
    }
}

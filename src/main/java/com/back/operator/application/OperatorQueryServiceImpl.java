package com.back.operator.application;

import com.back.chat.api.ChatDto;
import com.back.chat.application.ChatPurge;
import com.back.chat.application.ChatQueries;
import com.back.chat.application.ChatQueries.StoredSource;
import com.back.common.api.PageDto;
import com.back.common.error.BusinessException;
import com.back.common.error.ErrorCode;
import com.back.group.GroupProperties;
import com.back.group.api.GroupDto;
import com.back.handover.api.HandoverDto;
import com.back.handover.application.HandoverDetails;
import com.back.handover.domain.Handover;
import com.back.handover.domain.HandoverRepository;
import com.back.operator.OperatorProperties;
import com.back.operator.api.OperatorDto;
import com.back.operator.query.OperatorQueryMapper;
import com.back.space.api.SpaceDto;
import com.back.user.domain.UserRole;
import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 운영 조회 (정책 10.6). 모든 메서드가 {@link OperatorGuard}로 운영자를 먼저 확인하고, 대상이 없으면 404다.
 * SQL은 {@link OperatorQueryMapper} 한 곳에 두며 목록은 개수 1 + 목록 1, 상세는 머리 1 + 하위 목록마다 1의 고정 개수로 읽는다.
 * 한 요청 안의 쿼리는 같은 {@code now}를 쓴다. 조회는 운영 기록에 남기지 않는다.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class OperatorQueryServiceImpl implements OperatorQueryService {

    private static final Instant MIN_TIME = Instant.parse("0001-01-01T00:00:00Z");
    private static final Instant MAX_TIME = Instant.parse("9999-12-31T23:59:59Z");

    private final OperatorGuard guard;
    private final OperatorQueryMapper mapper;
    private final OperatorProperties operatorProperties;
    private final GroupProperties groupProperties;
    private final HandoverRepository handoverRepository;
    private final HandoverDetails handoverDetails;
    private final ChatQueries chatQueries;
    private final Clock clock;

    // --- 회원 ---

    @Override
    public PageDto.PageRes<OperatorDto.UserRow> users(long operatorId, @Nullable String q, @Nullable UserRole role,
            int page, int size) {
        guard.check(operatorId);
        String pattern = likePattern(q);
        long total = mapper.countUsers(pattern, role);
        return PageDto.PageRes.of(mapper.findUsers(pattern, role, offset(page, size), size), page, size, total);
    }

    @Override
    public OperatorDto.UserDetailRes user(long operatorId, long userId) {
        guard.check(operatorId);
        OperatorQueryMapper.UserDetailRow row = found(mapper.findUser(userId));
        return new OperatorDto.UserDetailRes(row.id(), row.email(), row.name(), row.workPhone(), row.role(),
                row.status(), row.twoFactorEnabled(), row.suspended(), row.suspendedAt(), row.createdAt(), row.withdrawnAt(),
                mapper.findUserGroups(userId), mapper.findAssignedSpaces(userId));
    }

    // --- 그룹 ---

    @Override
    public PageDto.PageRes<OperatorDto.GroupRow> groups(long operatorId, @Nullable String q,
            OperatorDto.GroupState state, int page, int size) {
        guard.check(operatorId);
        String pattern = likePattern(q);
        long total = mapper.countGroups(pattern, state);
        List<OperatorDto.GroupRow> content = mapper.findGroups(pattern, state, offset(page, size), size).stream()
                .map(row -> new OperatorDto.GroupRow(row.id(), row.name(),
                        new GroupDto.RecordedUserRef(row.ownerId(), row.ownerName(), row.ownerWithdrawn()),
                        row.memberCount(), row.spaceCount(), row.createdAt(), row.deletedAt()))
                .toList();
        return PageDto.PageRes.of(content, page, size, total);
    }

    @Override
    public OperatorDto.GroupDetailRes group(long operatorId, long groupId) {
        guard.check(operatorId);
        Instant now = clock.instant();
        OperatorQueryMapper.GroupHeadRow head = found(mapper.findGroup(groupId));
        List<OperatorDto.GroupSpaceRow> spaces = mapper.findGroupSpaces(groupId, now).stream()
                .map(row -> new OperatorDto.GroupSpaceRow(row.id(), row.name(),
                        recorded(row.assigneeId(), row.assigneeName(), row.assigneeWithdrawn()), row.deletedAt(),
                        ongoing(row.handoverId(), row.handoverStatus(), row.handoverExpiresAt())))
                .toList();
        return new OperatorDto.GroupDetailRes(head.id(), head.name(),
                new GroupDto.RecordedUserRef(head.ownerId(), head.ownerName(), head.ownerWithdrawn()),
                recorded(head.creatorId(), head.creatorName(), head.creatorWithdrawn()), head.createdAt(),
                head.deletedAt(), restoreDeadline(head.deletedAt()),
                head.deletedAt() != null && head.ownerWithdrawn(), mapper.findGroupMembers(groupId), spaces);
    }

    @Override
    public PageDto.PageRes<GroupDto.HistoryRes> memberHistory(long operatorId, long groupId, int page, int size) {
        guard.check(operatorId);
        requireFound(mapper.existsGroup(groupId));
        long total = mapper.countMemberHistory(groupId);
        List<GroupDto.HistoryRes> content = mapper.findMemberHistory(groupId, offset(page, size), size).stream()
                .map(row -> new GroupDto.HistoryRes(
                        new GroupDto.RecordedUserRef(row.userId(), row.userName(), row.userWithdrawn()), row.type(),
                        new GroupDto.RecordedUserRef(row.actorId(), row.actorName(), row.actorWithdrawn()),
                        row.occurredAt()))
                .toList();
        return PageDto.PageRes.of(content, page, size, total);
    }

    // --- 스페이스 ---

    @Override
    public OperatorDto.SpaceDetailRes space(long operatorId, long spaceId) {
        guard.check(operatorId);
        OperatorQueryMapper.SpaceHeadRow row = found(mapper.findSpace(spaceId, clock.instant()));
        return new OperatorDto.SpaceDetailRes(row.id(), row.name(),
                new OperatorDto.SpaceGroupRef(row.groupId(), row.groupName(), row.groupDeletedAt()),
                recorded(row.assigneeId(), row.assigneeName(), row.assigneeWithdrawn()), row.createdAt(),
                row.deletedAt(), restoreDeadline(row.deletedAt()),
                ongoing(row.handoverId(), row.handoverStatus(), row.handoverExpiresAt()));
    }

    @Override
    public PageDto.PageRes<SpaceDto.AssignmentChangeRes> assignmentChanges(long operatorId, long spaceId, int page,
            int size) {
        guard.check(operatorId);
        requireFound(mapper.existsSpace(spaceId));
        long total = mapper.countAssignmentChanges(spaceId);
        List<SpaceDto.AssignmentChangeRes> content = mapper.findAssignmentChanges(spaceId, offset(page, size), size)
                .stream()
                .map(row -> new SpaceDto.AssignmentChangeRes(row.id(), row.type(),
                        recorded(row.fromUserId(), row.fromUserName(), row.fromUserWithdrawn()),
                        recorded(row.toUserId(), row.toUserName(), row.toUserWithdrawn()),
                        new GroupDto.RecordedUserRef(row.actorId(), row.actorName(), row.actorWithdrawn()),
                        row.reason(), row.occurredAt()))
                .toList();
        return PageDto.PageRes.of(content, page, size, total);
    }

    // --- 인계 ---

    @Override
    public PageDto.PageRes<OperatorDto.HandoverRow> handovers(long operatorId, OperatorDto.HandoverState state,
            int page, int size) {
        guard.check(operatorId);
        Instant now = clock.instant();
        long total = mapper.countHandovers(state, now);
        List<OperatorDto.HandoverRow> content = mapper.findHandovers(state, now, offset(page, size), size).stream()
                .map(row -> new OperatorDto.HandoverRow(row.id(), row.status(), row.cancelReason(),
                        new OperatorDto.NamedRef(row.groupId(), row.groupName()),
                        new OperatorDto.NamedRef(row.spaceId(), row.spaceName()), row.archived(),
                        new GroupDto.RecordedUserRef(row.assignorId(), row.assignorName(), row.assignorWithdrawn()),
                        new GroupDto.RecordedUserRef(row.receiverId(), row.receiverName(), row.receiverWithdrawn()),
                        row.startedAt(), row.expiresAt(), row.endedAt()))
                .toList();
        return PageDto.PageRes.of(content, page, size, total);
    }

    @Override
    public PageDto.PageRes<HandoverDto.SummaryRes> spaceHandovers(long operatorId, long spaceId, int page,
            int size) {
        guard.check(operatorId);
        requireFound(mapper.existsSpace(spaceId));
        long total = mapper.countSpaceHandovers(spaceId);
        List<HandoverDto.SummaryRes> content = mapper
                .findSpaceHandovers(spaceId, clock.instant(), offset(page, size), size).stream()
                .map(row -> new HandoverDto.SummaryRes(row.id(), row.status(),
                        new HandoverDto.UserRes(row.assignorId(), row.assignorName(), row.assignorWithdrawn()),
                        new HandoverDto.UserRes(row.receiverId(), row.receiverName(), row.receiverWithdrawn()),
                        row.startedAt(), row.expiresAt(), row.endedAt(), row.cancelReason()))
                .toList();
        return PageDto.PageRes.of(content, page, size, total);
    }

    @Override
    public HandoverDto.DetailRes handover(long operatorId, long handoverId) {
        guard.check(operatorId);
        Handover handover = handoverRepository.findById(handoverId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        // 그룹 엔티티는 보관 중이면 읽히지 않으므로 지금의 OWNER를 SQL로 읽는다
        Long ownerId = found(mapper.findOwnerIdOfGroup(handover.getGroupId()));
        return handoverDetails.of(handover, ownerId);
    }

    // --- 지워진 대화 기록 ---

    @Override
    public PageDto.PageRes<OperatorDto.ChatArchiveRes> chatArchives(long operatorId, long spaceId,
            @Nullable Long userId, int page, int size) {
        guard.check(operatorId);
        requireFound(mapper.existsSpace(spaceId));
        Instant cutoff = clock.instant().minus(ChatPurge.RESET_HISTORY_RETENTION);
        long total = mapper.countChatArchives(spaceId, userId, cutoff);
        List<OperatorQueryMapper.ChatArchiveRow> rows = mapper.findChatArchives(spaceId, userId, cutoff,
                offset(page, size), size);

        // 한 페이지의 출처를 모아 이름을 한 번에 푼다
        Map<Long, @Nullable List<StoredSource>> stored = new HashMap<>();
        Set<Long> itemIds = new HashSet<>();
        Set<Long> documentIds = new HashSet<>();
        for (OperatorQueryMapper.ChatArchiveRow row : rows) {
            List<StoredSource> sources = chatQueries.fromJson(row.sources());
            stored.put(row.id(), sources);
            if (sources != null) {
                for (StoredSource source : sources) {
                    if (source.type() == ChatDto.SourceType.FILE) {
                        itemIds.add(source.itemId());
                    } else {
                        documentIds.add(source.documentId());
                    }
                }
            }
        }
        Map<Long, @Nullable String> itemNames = names(itemIds.isEmpty() ? List.of()
                : mapper.findItemNames(spaceId, itemIds));
        Map<Long, @Nullable String> documentTitles = names(documentIds.isEmpty() ? List.of()
                : mapper.findDocumentTitles(spaceId, documentIds));

        List<OperatorDto.ChatArchiveRes> content = rows.stream()
                .map(row -> new OperatorDto.ChatArchiveRes(row.id(),
                        new GroupDto.RecordedUserRef(row.userId(), row.userName(), row.userWithdrawn()),
                        row.question(), row.answer(), archivedSources(stored.get(row.id()), itemNames, documentTitles),
                        row.askedAt(), row.resetAt()))
                .toList();
        return PageDto.PageRes.of(content, page, size, total);
    }

    private static @Nullable List<OperatorDto.ArchivedSourceRes> archivedSources(
            @Nullable List<StoredSource> sources, Map<Long, @Nullable String> itemNames,
            Map<Long, @Nullable String> documentTitles) {
        if (sources == null) {
            return null;
        }
        return sources.stream()
                .map(source -> source.type() == ChatDto.SourceType.FILE
                        ? new OperatorDto.ArchivedSourceRes(source.type(), source.itemId(),
                                itemNames.get(source.itemId()), null, null, null)
                        : new OperatorDto.ArchivedSourceRes(source.type(), null, null, source.documentId(),
                                documentTitles.get(source.documentId()), source.moduleId()))
                .toList();
    }

    private static Map<Long, @Nullable String> names(List<OperatorQueryMapper.NameRow> rows) {
        Map<Long, @Nullable String> names = new HashMap<>();
        rows.forEach(row -> names.put(row.id(), row.name()));
        return names;
    }

    // --- 운영 기록 ---

    @Override
    public PageDto.PageRes<OperatorDto.OperationLogRes> operationLogs(long operatorId,
            OperatorDto.LogFilter filter, int page, int size) {
        guard.check(operatorId);
        if ((filter.targetId() != null && filter.targetType() == null)
                || (filter.from() != null && filter.to() != null && filter.from().isAfter(filter.to()))
                || outOfRange(filter.from()) || outOfRange(filter.to())) {
            throw new BusinessException(ErrorCode.INVALID_INPUT);
        }
        // 보관 기간이 지난 행은 정리 작업 전이어도 보이지 않는다 (정책 10.4)
        Instant cutoff = clock.instant().minus(operatorProperties.logRetention());
        long total = mapper.countOperationLogs(filter, cutoff);
        List<OperatorDto.OperationLogRes> content = mapper
                .findOperationLogs(filter, cutoff, offset(page, size), size).stream()
                .map(row -> new OperatorDto.OperationLogRes(row.id(),
                        new GroupDto.RecordedUserRef(row.operatorId(), row.operatorName(), row.operatorWithdrawn()),
                        row.action(), row.targetType(), row.targetId(), row.reason(), row.occurredAt()))
                .toList();
        return PageDto.PageRes.of(content, page, size, total);
    }

    // --- 공통 ---

    /** DB 시각 열이 받을 수 없는 범위(연도 1~9999 밖)는 쿼리 전에 입력 오류로 막는다 */
    private static boolean outOfRange(@Nullable Instant time) {
        return time != null && (time.isBefore(MIN_TIME) || time.isAfter(MAX_TIME));
    }

    private static long offset(int page, int size) {
        return (long) (page - 1) * size;
    }

    /** 검색어를 소문자 부분 일치 패턴으로 바꾼다. {@code %}·{@code _}·{@code \}는 글자 그대로 찾는다. 비면 조건 없음 */
    private static @Nullable String likePattern(@Nullable String q) {
        if (q == null || q.isBlank()) {
            return null;
        }
        if (q.indexOf('\0') >= 0) {
            // NUL은 PostgreSQL 문자열에 넣을 수 없다. 500이 아니라 입력 오류로 돌려준다
            throw new BusinessException(ErrorCode.INVALID_INPUT);
        }
        String escaped = q.strip().toLowerCase(Locale.ROOT)
                .replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        return "%" + escaped + "%";
    }

    private @Nullable Instant restoreDeadline(@Nullable Instant deletedAt) {
        return deletedAt == null ? null : deletedAt.plus(groupProperties.retention());
    }

    private static GroupDto.@Nullable RecordedUserRef recorded(@Nullable Long id, @Nullable String name,
            boolean withdrawn) {
        return id == null ? null : new GroupDto.RecordedUserRef(id, name, withdrawn);
    }

    private static OperatorDto.@Nullable OngoingHandoverRef ongoing(@Nullable Long id,
            Handover.@Nullable Status status, @Nullable Instant expiresAt) {
        return id == null ? null : new OperatorDto.OngoingHandoverRef(id, status, expiresAt);
    }

    private static <T> T found(@Nullable T value) {
        if (value == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND);
        }
        return value;
    }

    private static void requireFound(boolean exists) {
        if (!exists) {
            throw new BusinessException(ErrorCode.NOT_FOUND);
        }
    }
}

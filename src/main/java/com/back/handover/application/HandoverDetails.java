package com.back.handover.application;

import com.back.handover.api.HandoverDto;
import com.back.handover.domain.DocumentSnapshot;
import com.back.handover.domain.Handover;
import com.back.handover.domain.HandoverRepository;
import com.back.handover.domain.HandoverRepository.Person;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 인계 상세 응답을 만든다. 쓰기(시작·서명·거부)와 조회가 함께 쓴다.
 * 쓰기 응답은 쓰기 트랜잭션 안에서 권한을 다시 묻지 않고 만든다. 거부한 인수자처럼 쓰기 뒤에는 볼 수 없게 되는 사람도 결과를 받아야 하기 때문이다.
 * 기한이 지났지만 정리되지 않은 인계는 취소(기한 만료)로 보여 준다.
 */
@Component
@RequiredArgsConstructor
public class HandoverDetails {

    private final HandoverRepository handoverRepository;
    private final DocumentContentCodec codec;
    private final Clock clock;

    /** @param ownerId 지금의 OWNER. 관리자 차례의 서명자다 */
    public HandoverDto.DetailRes of(Handover handover, long ownerId) {
        Instant now = clock.instant();
        Long currentSignerId = handover.currentSignerId(ownerId, now);

        Set<Long> userIds = new LinkedHashSet<>(List.of(handover.getAssignorId(), handover.getReceiverId()));
        addIfPresent(userIds, currentSignerId);
        addIfPresent(userIds, handover.getAdminSignerId());
        addIfPresent(userIds, handover.getCanceledBy());
        // 운영자(운영자 취소, 운영자의 담당자 변경으로 인한 긴급 재지정)는 이름을 보이지 않고 취소자를 비운다 (정책 10.6 제8항)
        Map<Long, HandoverDto.UserRes> users = handoverRepository.findPeople(userIds).stream()
                .filter(person -> !Boolean.TRUE.equals(person.getOperator()))
                .collect(Collectors.toMap(Person::getId,
                        person -> new HandoverDto.UserRes(person.getId(), person.getName(), person.getWithdrawn()),
                        (a, b) -> a));
        Function<Long, HandoverDto.UserRes> user = id -> id == null ? null : users.get(id);

        List<HandoverDto.SignatureRes> signatures = new ArrayList<>();
        if (handover.getAssignorSignedAt() != null) {
            signatures.add(new HandoverDto.SignatureRes(Handover.Step.ASSIGNOR, user.apply(handover.getAssignorId()),
                    handover.getAssignorSignedAt()));
        }
        if (handover.getReceiverSignedAt() != null) {
            signatures.add(new HandoverDto.SignatureRes(Handover.Step.RECEIVER, user.apply(handover.getReceiverId()),
                    handover.getReceiverSignedAt()));
        }
        if (handover.getAdminSignedAt() != null) {
            signatures.add(new HandoverDto.SignatureRes(Handover.Step.ADMIN, user.apply(handover.getAdminSignerId()),
                    handover.getAdminSignedAt()));
        }

        Handover.CancelReason cancelReason = handover.effectiveCancelReason(now);
        Instant endedAt = handover.effectiveEndedAt(now);
        HandoverDto.CancellationRes cancellation = cancelReason == null ? null
                : new HandoverDto.CancellationRes(cancelReason, user.apply(handover.getCanceledBy()),
                        handover.getRejectionReason(), endedAt);

        return new HandoverDto.DetailRes(handover.getId(), handover.getSpaceId(), handover.effectiveStatus(now),
                user.apply(handover.getAssignorId()), user.apply(handover.getReceiverId()),
                user.apply(currentSignerId), handover.getStartedAt(), handover.getExpiresAt(), endedAt, signatures,
                cancellation, codec.read(handover.getSnapshot(), DocumentSnapshot.class));
    }

    private static void addIfPresent(Set<Long> ids, Long id) {
        if (id != null) {
            ids.add(id);
        }
    }
}

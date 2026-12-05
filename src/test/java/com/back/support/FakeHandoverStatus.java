package com.back.support;

import com.back.handover.application.HandoverStatus;
import com.back.handover.application.HandoverStatusImpl;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * "진행 중인 인계"를 흉내 내는 테스트 대역. 등록한 흉내가 없으면 실제 구현({@link HandoverStatusImpl})에 묻는다.
 * S3·S4가 대역으로 확인한 잠금 테스트는 그대로 두고, S5 테스트는 실제 인계로 확인한다.
 */
public class FakeHandoverStatus implements HandoverStatus {

    private record Ongoing(long handoverId, long groupId, long giverId, long receiverId) {

        /** 인계자나 인수자인지. 같은 사람을 둘 다로 등록해도 동작한다. */
        boolean involves(long userId) {
            return giverId == userId || receiverId == userId;
        }
    }

    private final Map<Long, Ongoing> bySpace = new ConcurrentHashMap<>();
    private final HandoverStatus real;

    public FakeHandoverStatus(HandoverStatusImpl real) {
        this.real = real;
    }

    /** 스페이스에서 인계가 진행 중인 것으로 만든다. */
    public void start(long spaceId, long groupId, long giverId, long receiverId) {
        bySpace.put(spaceId, new Ongoing(900_000 + spaceId, groupId, giverId, receiverId));
    }

    public void reset() {
        bySpace.clear();
    }

    @Override
    public Optional<Long> ongoingHandoverId(long spaceId) {
        return Optional.ofNullable(bySpace.get(spaceId)).map(Ongoing::handoverId)
                .or(() -> real.ongoingHandoverId(spaceId));
    }

    @Override
    public boolean anyInProgressInGroup(long groupId) {
        return bySpace.values().stream().anyMatch(ongoing -> ongoing.groupId() == groupId)
                || real.anyInProgressInGroup(groupId);
    }

    @Override
    public boolean isReceiver(long spaceId, long userId) {
        Ongoing ongoing = bySpace.get(spaceId);
        return ongoing != null && ongoing.receiverId() == userId || real.isReceiver(spaceId, userId);
    }

    @Override
    public boolean isPartyInGroup(long groupId, long userId) {
        return bySpace.values().stream().anyMatch(ongoing -> ongoing.groupId() == groupId && ongoing.involves(userId))
                || real.isPartyInGroup(groupId, userId);
    }

    @Override
    public boolean isPartyAnywhere(long userId) {
        return bySpace.values().stream().anyMatch(ongoing -> ongoing.involves(userId)) || real.isPartyAnywhere(userId);
    }
}

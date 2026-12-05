package com.back.group.application;

import com.back.common.error.BusinessException;
import com.back.common.error.ErrorCode;
import com.back.common.error.ProblemProperties;
import com.back.group.domain.GroupRepository;
import com.back.handover.application.HandoverStatus;
import com.back.space.domain.SpaceRepository;
import com.back.user.application.WithdrawalGuard;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 그룹 OWNER, 스페이스 담당자, 진행 중인 인계의 당사자는 탈퇴할 수 없다 (정책 7.8 제1항).
 * 보관 중인 그룹·스페이스의 지위는 막지 않는다.
 */
@Component
@RequiredArgsConstructor
public class GroupWithdrawalGuard implements WithdrawalGuard {

    /** 탈퇴를 막는 이유. 선언 순서가 {@code detail} 문구의 우선순위다. */
    public enum Reason {
        OWNER("OWNER인 그룹이 있습니다. 먼저 다른 멤버에게 양도하세요."),
        ASSIGNEE("담당 중인 스페이스가 있습니다. 먼저 인계하거나 긴급 재지정으로 담당에서 벗어나세요."),
        HANDOVER_PARTY("진행 중인 인계가 있습니다. 인계가 완료되거나 취소된 뒤 탈퇴하세요.");

        private final String detail;

        Reason(String detail) {
            this.detail = detail;
        }
    }

    private final GroupRepository groupRepository;
    private final SpaceRepository spaceRepository;
    private final HandoverStatus handoverStatus;

    @Override
    public void check(long userId) {
        List<Reason> reasons = new ArrayList<>();
        if (groupRepository.existsByOwnerId(userId)) {
            reasons.add(Reason.OWNER);
        }
        if (spaceRepository.existsActiveAssignment(userId)) {
            reasons.add(Reason.ASSIGNEE);
        }
        if (handoverStatus.isPartyAnywhere(userId)) {
            reasons.add(Reason.HANDOVER_PARTY);
        }
        if (!reasons.isEmpty()) {
            throw new BusinessException(ErrorCode.WITHDRAWAL_BLOCKED, reasons.getFirst().detail,
                    Map.of(ProblemProperties.REASONS, reasons));
        }
    }
}

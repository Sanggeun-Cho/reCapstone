package com.back.operator.application;

import com.back.operator.api.OperatorDto;
import com.back.space.api.SpaceDto;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Red 단계 뼈대. Green에서 구현한다 (이슈 #44). */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class OperatorActionServiceImpl implements OperatorActionService {

    @Override
    @Transactional
    public void restoreGroup(long operatorId, long groupId, OperatorDto.ActionReq req) {
        throw new UnsupportedOperationException("not implemented");
    }

    @Override
    @Transactional
    public void restoreSpace(long operatorId, long spaceId, OperatorDto.ActionReq req) {
        throw new UnsupportedOperationException("not implemented");
    }

    @Override
    @Transactional
    public void cancelHandover(long operatorId, long handoverId, OperatorDto.ActionReq req) {
        throw new UnsupportedOperationException("not implemented");
    }

    @Override
    @Transactional
    public SpaceDto.Res changeAssignee(long operatorId, long spaceId, OperatorDto.AssigneeReq req) {
        throw new UnsupportedOperationException("not implemented");
    }

    @Override
    @Transactional
    public void resetTwoFactor(long operatorId, long userId, OperatorDto.ActionReq req) {
        throw new UnsupportedOperationException("not implemented");
    }

    @Override
    @Transactional
    public void suspend(long operatorId, long userId, OperatorDto.ActionReq req) {
        throw new UnsupportedOperationException("not implemented");
    }

    @Override
    @Transactional
    public void unsuspend(long operatorId, long userId, OperatorDto.ActionReq req) {
        throw new UnsupportedOperationException("not implemented");
    }
}

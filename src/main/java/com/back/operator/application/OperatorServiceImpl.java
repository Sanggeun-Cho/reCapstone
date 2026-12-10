package com.back.operator.application;

import com.back.operator.api.OperatorDto;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class OperatorServiceImpl implements OperatorService {

    @Override
    @Transactional
    public OperatorDto.AddRes add(long operatorId, OperatorDto.AddReq req) {
        throw new UnsupportedOperationException("S8-a 구현 전");
    }
}

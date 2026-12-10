package com.back.operator.application;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class OperatorBootstrapServiceImpl implements OperatorBootstrapService {

    @Override
    @Transactional
    public void bootstrap(Settings settings) {
        throw new UnsupportedOperationException("S8-a 구현 전");
    }
}

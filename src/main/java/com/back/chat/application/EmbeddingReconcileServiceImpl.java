package com.back.chat.application;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class EmbeddingReconcileServiceImpl implements EmbeddingReconcileService {

    @Override
    @Transactional
    public void reconcile() {
        throw new UnsupportedOperationException("S6 구현 전");
    }
}

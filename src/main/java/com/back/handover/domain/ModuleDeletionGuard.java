package com.back.handover.domain;

import java.util.UUID;

/** 내용이 있는 모듈이 사라질 때 확인을 받는다 (정책 9.2 제8항). */
public final class ModuleDeletionGuard {

    private ModuleDeletionGuard() {
    }

    public static UnconfirmedModule describe(DocumentModule module) {
        throw new UnsupportedOperationException("S4 구현 전");
    }

    public record UnconfirmedModule(UUID id, ModuleType type, String title, int contentLength, String preview) {
    }
}

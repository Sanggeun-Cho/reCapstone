package com.back.handover.domain;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** 점검 목록 판정 (정책 9.4 제2항, 별표 2). */
public final class ChecklistRules {

    private ChecklistRules() {
    }

    /**
     * @param attachmentCounts 모듈 id별 휴지통에 있지 않은 첨부 수
     */
    public static List<ChecklistWarning> evaluate(List<DocumentModule> modules, Map<UUID, Integer> attachmentCounts) {
        throw new UnsupportedOperationException("S4 구현 전");
    }

    public record ChecklistWarning(int no, String code, String message) {
    }
}

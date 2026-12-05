package com.back.handover.domain;

import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * 내용이 있는 모듈이 사라질 때 확인을 받는다 (정책 9.2 제8항). 저장, 불러오기, 초기화가 함께 쓴다.
 * 빈 모듈(첨부만 있는 모듈 포함)은 확인 없이 사라질 수 있다.
 */
public final class ModuleDeletionGuard {

    static final int PREVIEW_LENGTH = 100;

    private ModuleDeletionGuard() {
    }

    /**
     * 사라지는 모듈 중 내용이 있는데 확인 목록에 없는 모듈. 비어 있으면 진행해도 된다.
     * 확인 목록에 사라지지 않는 모듈이나 없는 id가 있어도 무시한다.
     */
    public static List<UnconfirmedModule> unconfirmed(Collection<DocumentModule> removed, Set<UUID> confirmed) {
        return removed.stream()
                .filter(ModuleValues::hasContent)
                .filter(module -> !confirmed.contains(module.id()))
                .map(ModuleDeletionGuard::describe)
                .toList();
    }

    /** {@code contentLength}는 임베딩 텍스트의 글자 수, {@code preview}는 그 앞 100자다. */
    public static UnconfirmedModule describe(DocumentModule module) {
        String text = ModuleTextRenderer.render(module);
        int length = text.codePointCount(0, text.length());
        String preview = length <= PREVIEW_LENGTH ? text : text.substring(0, text.offsetByCodePoints(0, PREVIEW_LENGTH));
        String title = ModuleValues.text(module.data(), ModuleCatalog.spec(module.type()).titleField().key());
        return new UnconfirmedModule(module.id(), module.type(), title, length, preview);
    }

    public record UnconfirmedModule(UUID id, ModuleType type, String title, int contentLength, String preview) {
    }
}

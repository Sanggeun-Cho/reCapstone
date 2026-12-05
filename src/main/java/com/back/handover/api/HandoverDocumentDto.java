package com.back.handover.api;

import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.UUID;
import tools.jackson.databind.JsonNode;

/** 인수인계서 요청·응답 (정책 제9장). */
public final class HandoverDocumentDto {

    private HandoverDocumentDto() {
    }

    /** BLANK: 빈 문서(기본 모듈 7개), IMPORT: 고정 문서 불러오기 */
    public enum Source {
        BLANK, IMPORT
    }

    public record CreateReq(@NotNull Source source, Long sourceDocumentId) {
    }

    public record ImportReq(@NotNull Long version, @NotNull Source source, Long sourceDocumentId,
            List<UUID> confirmDeletedModuleIds) {
    }

    public record SaveReq(@NotNull Long version, String title, List<ModuleReq> modules, List<ExclusionReq> exclusions,
            List<UUID> confirmDeletedModuleIds) {
    }

    public record ModuleReq(String id, String type, JsonNode data, List<Long> attachments) {
    }

    public record ExclusionReq(Long itemId, String reason) {
    }
}

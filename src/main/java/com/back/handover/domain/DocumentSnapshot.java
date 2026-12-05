package com.back.handover.domain;

import com.back.file.domain.DriveItem;
import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import tools.jackson.databind.JsonNode;

/** 인수인계서 스냅샷 (고정 문서와 인계 기록 공통). 파일은 정보만 담는다 (정책 5.2 제3항, 9.5 제2항). */
public record DocumentSnapshot(int schemaVersion, String title, Instant capturedAt, List<Module> modules,
        List<Exclusion> exclusions) {

    public record Module(UUID id, ModuleType type,
            @Schema(description = "모든 항목 키 → 값. 빈 항목은 null", type = "object") JsonNode data,
            List<Attachment> attachments) {
    }

    /** 파일이면 {@code size}·{@code contentType}, 폴더면 하위 파일 {@code files}가 있다. 없는 쪽은 응답에서 뺀다. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Attachment(long itemId, DriveItem.Type kind, String name, String path, Long size,
            String contentType, List<FileInfo> files) {
    }

    public record FileInfo(long itemId, String name, String path, long size, String contentType) {
    }

    public record Exclusion(long itemId, String name, String path, long size, String reason, UserInfo markedBy,
            Instant markedAt) {
    }

    public record UserInfo(long id, String name) {
    }
}

package com.back.handover.api;

import com.back.file.domain.DriveItem;
import com.back.handover.domain.DocumentSnapshot;
import com.back.handover.domain.DocumentStatus;
import com.back.handover.domain.FieldType;
import com.back.handover.domain.FrozenReason;
import com.back.handover.domain.ModuleType;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import tools.jackson.databind.JsonNode;

/** 인수인계서 요청·응답 (정책 제9장). */
public final class HandoverDocumentDto {

    private HandoverDocumentDto() {
    }

    // --- 요청 ---

    /** BLANK: 빈 문서(기본 모듈 7개), IMPORT: 고정 문서 불러오기 */
    @Schema(description = "BLANK: 빈 문서(기본 모듈 7개), IMPORT: 고정 문서 불러오기")
    public enum Source {
        BLANK, IMPORT
    }

    @Schema(description = "IMPORT이면 sourceDocumentId(그 스페이스의 고정 문서)가 필요하고, BLANK이면 없어야 한다")
    public record CreateReq(@NotNull Source source, Long sourceDocumentId) {
    }

    @Schema(description = "작성 중 문서의 내용을 불러온 내용이나 빈 문서로 바꾼다. 제목은 유지한다")
    public record ImportReq(
            @Schema(description = "지금 문서의 version") @NotNull Long version,
            @NotNull Source source,
            Long sourceDocumentId,
            @Schema(description = "사라져도 된다고 확인한 내용 있는 모듈 id") List<UUID> confirmDeletedModuleIds) {
    }

    @Schema(description = "작성 중 문서 저장. 첨부·제외는 본문과 같게 맞춘다")
    public record SaveReq(
            @Schema(description = "지금 문서의 version") @NotNull Long version,
            @Schema(description = "1~100자") String title,
            List<ModuleReq> modules,
            List<ExclusionReq> exclusions,
            @Schema(description = "사라져도 된다고 확인한 내용 있는 모듈 id") List<UUID> confirmDeletedModuleIds) {
    }

    @Schema(description = "모듈 하나. data의 항목은 GET /api/v1/handover-documents/module-types를 따른다")
    public record ModuleReq(
            @Schema(description = "모듈 id (UUID). 새 모듈은 화면이 만든다") String id,
            @Schema(implementation = ModuleType.class) String type,
            @Schema(description = "항목 키 → 값", type = "object") JsonNode data,
            @Schema(description = "첨부할 파일·폴더 id. 순서대로 저장한다") List<Long> attachments) {
    }

    public record ExclusionReq(Long itemId, @Schema(description = "1~500자") String reason) {
    }

    // --- 모듈 정보 ---

    public record ModuleTypesRes(List<ModuleTypeRes> modules, List<ChecklistItemRes> checklist) {
    }

    public record ModuleTypeRes(ModuleType type, String label, String description,
            @Schema(description = "한 문서에 여러 개 넣을 수 있는지") boolean repeatable,
            @Schema(description = "지울 수 있는지 (업무 개요만 못 지운다)") boolean deletable,
            @Schema(description = "빈 문서에 처음부터 들어 있는지") boolean defaultModule,
            @Schema(description = "모듈 상단에 항상 보여 줄 안내") String notice,
            List<FieldRes> fields) {
    }

    public record FieldRes(String key, String label, FieldType type,
            @Schema(description = "인계를 시작할 때 비어 있으면 안 되는 항목") boolean required,
            @Schema(description = "모듈을 대표하는 제목 항목") boolean title,
            @Schema(description = "최대 글자 수") Integer maxLength,
            BigDecimal min, BigDecimal max,
            @Schema(description = "소수 자릿수 (0이면 정수)") Integer scale,
            String unit,
            @Schema(description = "글 형식 (email)") String format,
            List<OptionRes> options, String hint, String example) {
    }

    public record OptionRes(String code, String label) {
    }

    @Schema(description = "점검 목록 (별표 2). 경고이며 인계 시작을 막지 않는다")
    public record ChecklistItemRes(int no, String code, String message) {
    }

    // --- 문서 ---

    public record ListRes(@Schema(description = "작성 중 문서. 없으면 null") CurrentSummaryRes current,
            @Schema(description = "고정 문서, 최신순") List<FrozenSummaryRes> frozen) {
    }

    public record CurrentSummaryRes(long id, String title, Instant updatedAt) {
    }

    public record FrozenSummaryRes(long id, String title, PersonRes author, Instant frozenAt,
            @Schema(description = "HANDOVER_COMPLETED: 인계 완료, FORCED_REASSIGNMENT: 인계 없이 종료") FrozenReason frozenReason) {
    }

    public record PersonRes(String name, boolean withdrawn) {
    }

    @Schema(description = "작성 중 문서")
    public record CurrentRes(long id, String title, long version, int schemaVersion, DocumentStatus status,
            Instant updatedAt, List<ModuleRes> modules, List<ExclusionRes> exclusions) {
    }

    public record ModuleRes(UUID id, ModuleType type,
            @Schema(description = "모든 항목 키 → 값. 빈 항목은 null", type = "object") JsonNode data,
            List<AttachmentRes> attachments) {
    }

    public record AttachmentRes(long itemId, DriveItem.Type kind, String name,
            @Schema(description = "최상위부터의 경로 (예: /정산/a.pdf)") String path,
            @Schema(description = "휴지통에 있는지. 휴지통 항목은 시작 전 확인과 스냅샷에서 빠진다") boolean trashed) {
    }

    public record ExclusionRes(long itemId, String name, String path, boolean trashed, String reason,
            PersonRes markedBy, Instant markedAt) {
    }

    @Schema(description = "고정 문서. 고정 시점의 내용과 파일 정보")
    public record FrozenRes(long id, String title, DocumentStatus status, Instant frozenAt,
            FrozenReason frozenReason, PersonRes author, DocumentSnapshot snapshot) {
    }

    // --- 시작 전 확인 ---

    public record ReadinessRes(@Schema(description = "인계를 시작할 수 있는지") boolean ready, BlockingRes blocking,
            List<ChecklistItemRes> warnings) {
    }

    @Schema(description = "인계 시작을 막는 항목 (정책 9.4 제1항)")
    public record BlockingRes(boolean documentMissing,
            @Schema(description = "필수 항목이 빈 곳. 빈 모듈의 필수 항목도 나온다") List<MissingFieldRes> missingRequired,
            @Schema(description = "아무 항목도 적지 않은 모듈 id (첨부만 있어도 빈 모듈)") List<UUID> emptyModules,
            @Schema(description = "첨부도 제외 표시도 없는 파일") List<UnexplainedFileRes> unexplainedFiles) {
    }

    public record MissingFieldRes(UUID moduleId, ModuleType type, String field) {
    }

    public record UnexplainedFileRes(long itemId, String name, String path) {
    }

    // --- 오류 속성 ---

    @Schema(description = "형식에 맞지 않는 항목 (INVALID_HANDOVER_DOCUMENT)")
    public record ViolationRes(@Schema(description = "예: modules[1].data.name") String path, String reason,
            @Schema(description = "사용자에게 보여 줄 문구") String message) {
    }

    @Schema(description = "확인 없이 사라지게 되는 내용 있는 모듈 (MODULE_DELETE_UNCONFIRMED)")
    public record UnconfirmedModuleRes(UUID id, ModuleType type, String title,
            @Schema(description = "임베딩 텍스트 기준 글자 수") int contentLength,
            @Schema(description = "임베딩 텍스트의 앞 100자") String preview) {
    }
}

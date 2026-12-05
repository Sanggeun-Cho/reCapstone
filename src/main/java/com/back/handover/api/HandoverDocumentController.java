package com.back.handover.api;

import com.back.common.error.ErrorCode;
import com.back.common.openapi.ApiErrors;
import com.back.common.openapi.ApiTags;
import com.back.common.security.AuthUser;
import com.back.handover.application.HandoverDocumentQueryService;
import com.back.handover.application.HandoverDocumentService;
import com.back.handover.application.HandoverReadinessService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * 인수인계서 (정책 제9장). 문서는 OWNER와 담당자가 보고, 담당자만 쓴다. 인계가 진행되는 동안에는 쓸 수 없다.
 * 쓰기 요청은 저장한 뒤의 작성 중 문서를 돌려준다.
 */
@Tag(name = ApiTags.HANDOVER_DOCUMENT)
@RestController
@RequiredArgsConstructor
public class HandoverDocumentController {

    private static final String SPACE_DOCS = "/api/v1/spaces/{spaceId}/handover-documents";

    private final HandoverDocumentService documentService;
    private final HandoverDocumentQueryService queryService;
    private final HandoverReadinessService readinessService;

    @Operation(summary = "모듈 정보", description = "호출: 로그인한 누구나 · 모듈 10종의 항목·선택지·안내와 점검 목록 정의 · 정책 9.2, 별표 1·2")
    @GetMapping("/api/v1/handover-documents/module-types")
    public HandoverDocumentDto.ModuleTypesRes moduleTypes() {
        return queryService.moduleTypes();
    }

    @Operation(summary = "문서 목록", description = "호출: OWNER, 담당자 · 작성 중 문서와 고정 문서(최신순) · 정책 9.1, 9.5")
    @GetMapping(SPACE_DOCS)
    public HandoverDocumentDto.ListRes list(@AuthenticationPrincipal AuthUser user, @PathVariable long spaceId) {
        return queryService.list(user.userId(), spaceId);
    }

    @Operation(summary = "문서 만들기",
            description = "호출: 담당자만 · 빈 문서(BLANK)나 고정 문서를 불러와(IMPORT) 작성 중 문서를 만든다. 스페이스에 작성 중 문서는 하나다 · 정책 9.1")
    @ApiErrors({ErrorCode.HANDOVER_IN_PROGRESS, ErrorCode.HANDOVER_DOCUMENT_ALREADY_EXISTS,
            ErrorCode.HANDOVER_DOCUMENT_NOT_FOUND})
    @PostMapping(SPACE_DOCS)
    @ResponseStatus(HttpStatus.CREATED)
    public HandoverDocumentDto.CurrentRes create(@AuthenticationPrincipal AuthUser user, @PathVariable long spaceId,
            @Valid @RequestBody HandoverDocumentDto.CreateReq req) {
        documentService.create(user.userId(), spaceId, req);
        return queryService.current(user.userId(), spaceId);
    }

    @Operation(summary = "작성 중 문서", description = "호출: OWNER, 담당자 · 정책 9.1")
    @ApiErrors({ErrorCode.HANDOVER_DOCUMENT_NOT_CREATED})
    @GetMapping(SPACE_DOCS + "/current")
    public HandoverDocumentDto.CurrentRes current(@AuthenticationPrincipal AuthUser user, @PathVariable long spaceId) {
        return queryService.current(user.userId(), spaceId);
    }

    @Operation(summary = "저장",
            description = "호출: 담당자만 · 문서 전체를 덮어쓴다. 받은 version이 현재와 다르면 409 · 내용 있는 모듈을 지울 때는 confirmDeletedModuleIds로 확인한다 · 정책 9.2, 9.3")
    @ApiErrors({ErrorCode.HANDOVER_IN_PROGRESS, ErrorCode.HANDOVER_DOCUMENT_NOT_CREATED,
            ErrorCode.HANDOVER_DOCUMENT_VERSION_CONFLICT, ErrorCode.INVALID_HANDOVER_DOCUMENT,
            ErrorCode.HANDOVER_DOCUMENT_TOO_LARGE, ErrorCode.MODULE_DELETE_UNCONFIRMED, ErrorCode.ITEM_NOT_FOUND,
            ErrorCode.ITEM_IN_TRASH})
    @PutMapping(SPACE_DOCS + "/current")
    public HandoverDocumentDto.CurrentRes save(@AuthenticationPrincipal AuthUser user, @PathVariable long spaceId,
            @Valid @RequestBody HandoverDocumentDto.SaveReq req) {
        documentService.save(user.userId(), spaceId, req);
        return queryService.current(user.userId(), spaceId);
    }

    @Operation(summary = "불러오기·초기화",
            description = "호출: 담당자만 · 작성 중 문서의 내용을 고정 문서(IMPORT)나 빈 문서(BLANK)로 바꾼다. 첨부는 휴지통에 있지 않은 것만 옮기고 제외 표시는 지운다 · 정책 9.1")
    @ApiErrors({ErrorCode.HANDOVER_IN_PROGRESS, ErrorCode.HANDOVER_DOCUMENT_NOT_CREATED,
            ErrorCode.HANDOVER_DOCUMENT_VERSION_CONFLICT, ErrorCode.HANDOVER_DOCUMENT_NOT_FOUND,
            ErrorCode.MODULE_DELETE_UNCONFIRMED})
    @PostMapping(SPACE_DOCS + "/current/import")
    public HandoverDocumentDto.CurrentRes importContent(@AuthenticationPrincipal AuthUser user,
            @PathVariable long spaceId, @Valid @RequestBody HandoverDocumentDto.ImportReq req) {
        documentService.importContent(user.userId(), spaceId, req);
        return queryService.current(user.userId(), spaceId);
    }

    @Operation(summary = "시작 전 확인",
            description = "호출: OWNER, 담당자 · 인계 시작을 막는 항목(blocking)과 점검 목록 경고(warnings). 문서가 없어도 200이다 · 정책 9.4")
    @GetMapping(SPACE_DOCS + "/current/readiness")
    public HandoverDocumentDto.ReadinessRes readiness(@AuthenticationPrincipal AuthUser user,
            @PathVariable long spaceId) {
        return readinessService.readiness(user.userId(), spaceId);
    }

    @Operation(summary = "문서 하나",
            description = "호출: OWNER, 담당자 · 작성 중 문서면 작성 중 문서 응답, 고정 문서면 고정 시점의 스냅샷을 준다. 문서를 볼 수 없으면 404 · 정책 9.5")
    @ApiResponse(responseCode = "200", content = @Content(schema = @Schema(oneOf = {
            HandoverDocumentDto.CurrentRes.class, HandoverDocumentDto.FrozenRes.class})))
    @ApiErrors({ErrorCode.HANDOVER_DOCUMENT_NOT_FOUND})
    @GetMapping(SPACE_DOCS + "/{documentId}")
    public Object detail(@AuthenticationPrincipal AuthUser user, @PathVariable long spaceId,
            @PathVariable long documentId) {
        return queryService.detail(user.userId(), spaceId, documentId);
    }
}

package com.back.file.api;

import com.back.common.error.ErrorCode;
import com.back.common.openapi.ApiErrors;
import com.back.common.openapi.ApiTags;
import com.back.common.security.AuthUser;
import com.back.file.application.FileQueryService;
import com.back.file.application.TrashService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * 스페이스의 휴지통 (정책 8.5). 담당자만 쓰고, 인계가 진행되는 동안에는 조회까지 409다.
 */
@Tag(name = ApiTags.TRASH)
@RestController
@RequestMapping("/api/v1/spaces/{spaceId}/trash")
@RequiredArgsConstructor
public class TrashController {

    private final TrashService trashService;
    private final FileQueryService fileQueryService;

    @Operation(summary = "휴지통 목록", description = "호출: 담당자만 · 인계 중에는 쓸 수 없다 · 정책 8.5")
    @ApiErrors({ErrorCode.HANDOVER_IN_PROGRESS})
    @GetMapping
    public List<FileDto.TrashItemRes> list(@AuthenticationPrincipal AuthUser user, @PathVariable long spaceId) {
        return fileQueryService.trash(user.userId(), spaceId);
    }

    @Operation(summary = "복구", description = "호출: 담당자만 · 원래 폴더로 돌아가고, 돌아갈 수 없으면 최상위로 간다. 이름이 겹치면 번호를 붙인다 · 정책 8.5")
    @ApiErrors({ErrorCode.HANDOVER_IN_PROGRESS, ErrorCode.NAME_CONFLICT})
    @PostMapping("/{itemId}/restore")
    public FileDto.RestoreRes restore(@AuthenticationPrincipal AuthUser user, @PathVariable long spaceId,
            @PathVariable long itemId) {
        return trashService.restore(user.userId(), spaceId, itemId);
    }

    @Operation(summary = "영구 삭제", description = "호출: 담당자만 · 정책 8.5")
    @ApiErrors({ErrorCode.HANDOVER_IN_PROGRESS})
    @DeleteMapping("/{itemId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void purge(@AuthenticationPrincipal AuthUser user, @PathVariable long spaceId, @PathVariable long itemId) {
        trashService.purge(user.userId(), spaceId, itemId);
    }

    @Operation(summary = "휴지통 비우기", description = "호출: 담당자만 · 정책 8.5")
    @ApiErrors({ErrorCode.HANDOVER_IN_PROGRESS})
    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void empty(@AuthenticationPrincipal AuthUser user, @PathVariable long spaceId) {
        trashService.empty(user.userId(), spaceId);
    }
}

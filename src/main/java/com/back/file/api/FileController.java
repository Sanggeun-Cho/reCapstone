package com.back.file.api;

import com.back.common.error.ErrorCode;
import com.back.common.openapi.ApiErrors;
import com.back.common.openapi.ApiTags;
import com.back.common.security.AuthUser;
import com.back.file.application.FileQueryService;
import com.back.file.application.FileService;
import com.back.file.application.UploadService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * 스페이스의 파일과 폴더 (정책 제8장). 읽기는 관리자·담당자·인수자, 쓰기는 담당자만 한다 (정책 4.2).
 */
@Tag(name = ApiTags.FILE)
@RestController
@RequestMapping("/api/v1/spaces/{spaceId}")
@RequiredArgsConstructor
public class FileController {

    private final FileService fileService;
    private final FileQueryService fileQueryService;
    private final UploadService uploadService;

    /** 폴더 내용. 폴더 먼저, 이름순. 페이징하지 않는다. {@code folderId}를 생략하면 최상위 */
    @Operation(summary = "폴더 내용", description = "호출: OWNER, 담당자, 인수자 · folderId가 없으면 최상위 · 정책 4.2, 8.1")
    @GetMapping("/items")
    public List<FileDto.ItemRes> list(@AuthenticationPrincipal AuthUser user, @PathVariable long spaceId,
            @RequestParam(required = false) Long folderId) {
        return fileQueryService.list(user.userId(), spaceId, folderId);
    }

    @Operation(summary = "항목 상세", description = "호출: OWNER, 담당자, 인수자 · 상위 폴더 경로를 함께 준다 · 정책 4.2")
    @GetMapping("/items/{itemId}")
    public FileDto.DetailRes detail(@AuthenticationPrincipal AuthUser user, @PathVariable long spaceId,
            @PathVariable long itemId) {
        return fileQueryService.detail(user.userId(), spaceId, itemId);
    }

    /**
     * 파일 업로드 (multipart {@code files}). 파일마다 따로 처리해 성공한 파일만 저장한다. 같은 이름은 {@code onConflict}를 따른다.
     */
    @Operation(summary = "파일 올리기", description = "호출: 담당자만 · 1개당 200MB, 한 번에 20개, 합계 500MB. 일부만 실패하면 성공한 파일만 저장하고 실패 목록을 준다. 모두 실패하면 저장소 오류가 하나라도 있을 때 503, 없으면 첫 실패의 오류로 답한다 · 인계 중에는 올릴 수 없다 · 정책 8.2, 8.4")
    @ApiErrors({ErrorCode.HANDOVER_IN_PROGRESS, ErrorCode.TOO_MANY_FILES, ErrorCode.FILE_TOO_LARGE, ErrorCode.INVALID_ITEM_NAME, ErrorCode.INVALID_MOVE_TARGET, ErrorCode.NAME_CONFLICT, ErrorCode.STORAGE_UNAVAILABLE})
    @PostMapping(path = "/files", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public FileDto.UploadRes upload(@AuthenticationPrincipal AuthUser user, @PathVariable long spaceId,
            @RequestPart("files") List<MultipartFile> files,
            @RequestParam(required = false) Long folderId,
            @RequestParam(required = false) FileDto.OnConflict onConflict) {
        return uploadService.upload(user.userId(), spaceId, folderId, onConflict, files);
    }

    @Operation(summary = "폴더 만들기", description = "호출: 담당자만 · 10단계까지 · 정책 8.3")
    @ApiErrors({ErrorCode.HANDOVER_IN_PROGRESS, ErrorCode.INVALID_ITEM_NAME, ErrorCode.NAME_CONFLICT, ErrorCode.FOLDER_DEPTH_EXCEEDED, ErrorCode.INVALID_MOVE_TARGET})
    @PostMapping("/folders")
    @ResponseStatus(HttpStatus.CREATED)
    public FileDto.ItemRes createFolder(@AuthenticationPrincipal AuthUser user, @PathVariable long spaceId,
            @Valid @RequestBody FileDto.FolderReq req) {
        long id = fileService.createFolder(user.userId(), spaceId, req);
        return fileQueryService.written(user.userId(), spaceId, id);
    }

    @Operation(summary = "이름 바꾸기", description = "호출: 담당자만 · 정책 8.3")
    @ApiErrors({ErrorCode.HANDOVER_IN_PROGRESS, ErrorCode.INVALID_ITEM_NAME, ErrorCode.NAME_CONFLICT})
    @PatchMapping("/items/{itemId}")
    public FileDto.ItemRes rename(@AuthenticationPrincipal AuthUser user, @PathVariable long spaceId,
            @PathVariable long itemId, @Valid @RequestBody FileDto.RenameReq req) {
        fileService.rename(user.userId(), spaceId, itemId, req);
        return fileQueryService.written(user.userId(), spaceId, itemId);
    }

    @Operation(summary = "옮기기", description = "호출: 담당자만 · 같은 스페이스 안에서만 옮긴다. 폴더를 자기 자신이나 하위 폴더로 옮길 수 없다 · 정책 8.1, 8.3")
    @ApiErrors({ErrorCode.HANDOVER_IN_PROGRESS, ErrorCode.INVALID_MOVE_TARGET, ErrorCode.FOLDER_DEPTH_EXCEEDED, ErrorCode.NAME_CONFLICT})
    @PostMapping("/items/{itemId}/move")
    public FileDto.ItemRes move(@AuthenticationPrincipal AuthUser user, @PathVariable long spaceId,
            @PathVariable long itemId, @Valid @RequestBody FileDto.MoveReq req) {
        fileService.move(user.userId(), spaceId, itemId, req);
        return fileQueryService.written(user.userId(), spaceId, itemId);
    }

    /** 휴지통으로 옮긴다. 폴더면 하위 항목도 함께 옮기고 옮긴 개수를 돌려준다 */
    @Operation(summary = "휴지통으로 옮기기", description = "호출: 담당자만 · 폴더는 하위 항목과 함께 옮긴다 · 정책 8.5")
    @ApiErrors({ErrorCode.HANDOVER_IN_PROGRESS})
    @DeleteMapping("/items/{itemId}")
    public FileDto.TrashedRes trash(@AuthenticationPrincipal AuthUser user, @PathVariable long spaceId,
            @PathVariable long itemId) {
        return fileService.trash(user.userId(), spaceId, itemId);
    }

    /** 5분 동안 유효한 내려받기 주소. 바로 열기({@code INLINE})는 PDF·이미지만 */
    @Operation(summary = "내려받기·열람 주소 발급", description = "호출: OWNER, 담당자, 인수자 · 5분 동안 유효한 주소. 바로 열기는 PDF와 이미지만 · 정책 8.1, 8.6")
    @ApiErrors({ErrorCode.INLINE_NOT_ALLOWED, ErrorCode.STORAGE_UNAVAILABLE})
    @PostMapping("/files/{itemId}/download-url")
    public FileDto.DownloadUrlRes downloadUrl(@AuthenticationPrincipal AuthUser user, @PathVariable long spaceId,
            @PathVariable long itemId, @RequestBody(required = false) FileDto.DownloadUrlReq req) {
        return fileService.downloadUrl(user.userId(), spaceId, itemId, req);
    }
}

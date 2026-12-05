package com.back.chat.api;

import com.back.chat.application.ChatModelException;
import com.back.chat.application.ChatQueryService;
import com.back.chat.application.ChatService;
import com.back.common.api.PageDto;
import com.back.common.error.ErrorCode;
import com.back.common.error.GlobalExceptionHandler;
import com.back.common.openapi.ApiErrors;
import com.back.common.openapi.ApiTags;
import com.back.common.security.AuthUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * 챗봇 (정책 제6장). 담당자만 질문하고, 대화 기록과 자료 반영 상태는 본인 것만 본다.
 */
@Tag(name = ApiTags.CHAT)
@RestController
@RequiredArgsConstructor
public class ChatController {

    private final ChatService chatService;
    private final ChatQueryService queryService;

    @Operation(summary = "질문",
            description = "호출: 담당자만(인계 중에도) · 스페이스 자료(휴지통 밖 파일, 작성 중 문서와 가장 최근 고정 문서)만 근거로 "
                    + "답하고, 본인의 최근 대화 5개를 맥락으로 쓴다 · 모델 호출이 실패하면 기록을 남기지 않는다 · "
                    + "답변 속 외부 이미지·링크를 자동으로 불러오지 말 것 · 정책 6.1, 6.5")
    @ApiErrors({ErrorCode.CHAT_MODEL_UNAVAILABLE, ErrorCode.CHAT_MODEL_TIMEOUT, ErrorCode.CHAT_RATE_LIMITED})
    @PostMapping("/api/v1/spaces/{spaceId}/chat/messages")
    @ResponseStatus(HttpStatus.CREATED)
    public ChatDto.MessageRes ask(@AuthenticationPrincipal AuthUser user, @PathVariable long spaceId,
            @Valid @RequestBody ChatDto.AskReq req) {
        return chatService.ask(user.userId(), spaceId, req);
    }

    @Operation(summary = "대화 기록",
            description = "호출: 담당자만 · 본인 기록만, 담당자가 바뀌어 지워진 기록은 빠진다 · 최신부터 거슬러 올라가는 커서이고 "
                    + "한 페이지 안에서는 오래된 것부터 · 정책 6.3")
    @GetMapping("/api/v1/spaces/{spaceId}/chat/messages")
    public PageDto.CursorRes<ChatDto.MessageRes> messages(@AuthenticationPrincipal AuthUser user,
            @PathVariable long spaceId, @RequestParam(required = false) Long cursor,
            @RequestParam(defaultValue = "20") @Min(1) @Max(ChatQueryService.MAX_PAGE_SIZE) int size) {
        return queryService.history(user.userId(), spaceId, cursor, size);
    }

    @Operation(summary = "자료 반영 상태",
            description = "호출: 담당자만 · 파일의 상태별 개수, 실패·미지원 파일 목록, 작성 중 문서와 가장 최근 고정 문서의 상태 · "
                    + "정책 6.2 제2항")
    @GetMapping("/api/v1/spaces/{spaceId}/chat/knowledge")
    public ChatDto.KnowledgeRes knowledge(@AuthenticationPrincipal AuthUser user, @PathVariable long spaceId) {
        return queryService.knowledge(user.userId(), spaceId);
    }

    /**
     * 모델 오류를 응답으로 바꾼다 (정책 6.5). 상위가 알려 준 다시 시도할 시각은 {@code Retry-After}로 그대로 전달한다.
     */
    /** 기다릴 시간을 알 때의 429 문구. 모를 때는 {@link ErrorCode#CHAT_RATE_LIMITED}의 문구를 쓴다 */
    private static final String RATE_LIMITED_WITH_SECONDS = "질문이 많아 잠시 기다려야 합니다. 약 %d초 뒤 다시 질문해 주세요.";

    @ExceptionHandler(ChatModelException.class)
    public ResponseEntity<ProblemDetail> handleModel(ChatModelException e) {
        ErrorCode code = switch (e.kind()) {
            case UNAVAILABLE -> ErrorCode.CHAT_MODEL_UNAVAILABLE;
            case TIMEOUT -> ErrorCode.CHAT_MODEL_TIMEOUT;
            case RATE_LIMITED -> ErrorCode.CHAT_RATE_LIMITED;
        };
        String detail = code.getMessage();
        HttpHeaders headers = new HttpHeaders();
        if (e.kind() == ChatModelException.Kind.RATE_LIMITED && e.retryAfter() != null) {
            long seconds = e.retryAfter().toSeconds();
            headers.set(HttpHeaders.RETRY_AFTER, String.valueOf(seconds));
            detail = RATE_LIMITED_WITH_SECONDS.formatted(seconds);
        }
        ProblemDetail body = ProblemDetail.forStatusAndDetail(code.getStatus(), detail);
        body.setProperty(GlobalExceptionHandler.CODE, code.name());
        return ResponseEntity.status(code.getStatus()).headers(headers).body(body);
    }
}

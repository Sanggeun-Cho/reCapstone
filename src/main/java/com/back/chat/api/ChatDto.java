package com.back.chat.api;

import com.back.group.api.GroupDto.RecordedUserRef;
import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import java.time.Instant;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** 챗봇 요청·응답 (정책 제6장) */
public final class ChatDto {

    private ChatDto() {
    }

    public record AskReq(
            @Schema(description = "질문. 공백만 있으면 안 되고, 2000자까지 (app.chat.question-max)")
            @NotBlank String question) {
    }

    public record MessageRes(
            long id,
            String question,
            @Schema(description = "모델이 만든 답변 원문. 화면은 답변 속 외부 이미지·링크를 자동으로 불러오지 말 것 "
                    + "(마크다운 이미지는 그리지 않거나 사용자가 눌렀을 때만 연다)")
            String answer,
            @Schema(description = "답변의 근거로 쓴 자료. 서버가 검색 결과로 만들고 검색 순위 순서다. 같은 파일·같은 모듈은 한 번만 "
                    + "넣는다. 조회할 때의 이름·경로를 쓰고, 그 뒤 휴지통으로 갔거나 지워진 자료는 빠진다. 읽을 수 없는 과거 기록은 null")
            @Nullable List<SourceRes> sources,
            Instant createdAt) {
    }

    @Schema(description = "FILE: 파일, DOCUMENT: 인수인계서 모듈")
    public enum SourceType {
        FILE, DOCUMENT
    }

    @Schema(description = "DRAFT: 작성 중 문서, FROZEN: 고정 문서 (정책 9.5)")
    public enum DocumentState {
        DRAFT, FROZEN
    }

    @Schema(description = "출처 하나. 파일이면 itemId·name·path·page, 문서면 documentId·moduleId·moduleTitle·state·frozenAt·author")
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record SourceRes(
            SourceType type,
            @Nullable Long itemId,
            @Nullable String name,
            @Nullable String path,
            @Schema(description = "쪽 번호. 알 수 없으면 없음") @Nullable Integer page,
            @Nullable Long documentId,
            @Nullable String moduleId,
            @Nullable String moduleTitle,
            @Nullable DocumentState state,
            @Schema(description = "고정 문서의 고정 시각") @Nullable Instant frozenAt,
            @Schema(description = "문서 작성자. 고정 문서면 이전 담당자") @Nullable RecordedUserRef author) {

        public static SourceRes file(long itemId, String name, String path, @Nullable Integer page) {
            return new SourceRes(SourceType.FILE, itemId, name, path, page, null, null, null, null, null, null);
        }

        public static SourceRes module(long documentId, String moduleId, String moduleTitle, DocumentState state,
                @Nullable Instant frozenAt, RecordedUserRef author) {
            return new SourceRes(SourceType.DOCUMENT, null, null, null, null, documentId, moduleId, moduleTitle,
                    state, frozenAt, author);
        }
    }

    @Schema(description = "PENDING: 대기(처리 중 포함), DONE: 완료, FAILED: 실패, UNSUPPORTED: 지원하지 않는 형식 (정책 6.2 제2항)")
    public enum KnowledgeStatus {
        PENDING, DONE, FAILED, UNSUPPORTED
    }

    public record KnowledgeRes(FileCounts files, List<ProblemRes> problems, List<DocumentStatusRes> documents) {
    }

    @Schema(description = "휴지통 밖 파일의 반영 상태별 개수")
    public record FileCounts(long done, long pending, long failed, long unsupported) {
    }

    @Schema(description = "반영에 실패했거나 지원하지 않는 파일")
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record ProblemRes(
            long itemId,
            String name,
            String path,
            KnowledgeStatus status,
            @Schema(description = "실패 종류: TEXT_EXTRACTION_FAILED, STORAGE_READ_FAILED, EMBEDDING_FAILED, EMPTY_TEXT. "
                    + "지원하지 않는 형식이면 없음. 화면은 이 값으로 분기한다") @Nullable String errorCode,
            @Schema(description = "사용자에게 보여 줄 안내") String message) {
    }

    @Schema(description = "참고 범위 문서(작성 중 문서, 가장 최근 고정 문서)의 반영 상태")
    public record DocumentStatusRes(long documentId, DocumentState state, KnowledgeStatus status) {
    }
}

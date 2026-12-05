package com.back.chat.application;

import com.back.chat.api.ChatDto.KnowledgeStatus;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/** 자료 반영 상태의 사용자 문구. 실패 종류({@code last_error_code})마다 하나 (이슈 #22 "임베딩 실패 종류") */
final class KnowledgeMessages {

    static final String UNSUPPORTED = "챗봇이 읽을 수 없는 형식입니다.";

    private static final Map<String, String> FAILURES = Map.of(
            "TEXT_EXTRACTION_FAILED", "파일에서 글자를 읽지 못했습니다. 파일이 손상되지 않았는지 확인한 뒤 다시 올려 주세요.",
            "STORAGE_READ_FAILED", "파일을 불러오지 못했습니다. 다시 올려 주세요.",
            "EMBEDDING_FAILED", "여러 번 시도했지만 챗봇에 반영하지 못했습니다. 잠시 뒤 파일을 다시 올려 주세요.",
            "EMPTY_TEXT", "글자가 없는 파일입니다(스캔한 PDF 등). 글자를 읽을 수 있는 형식으로 올려 주세요.");

    private KnowledgeMessages() {
    }

    static String of(KnowledgeStatus status, @Nullable String errorCode) {
        if (status == KnowledgeStatus.UNSUPPORTED) {
            return UNSUPPORTED;
        }
        return FAILURES.getOrDefault(errorCode, FAILURES.get("EMBEDDING_FAILED"));
    }
}

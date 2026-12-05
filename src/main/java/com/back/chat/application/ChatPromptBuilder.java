package com.back.chat.application;

import java.time.Instant;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * 프롬프트를 만든다 (정책 6.1 제3항·제6항, 9.6 제2항). 자료는 구분자로 감싸 데이터로만 넘기고,
 * 자료 안에 구분자와 같은 문자열이 있으면 이스케이프한다. 출처 표시는 서버가 붙인다.
 */
@Component
public class ChatPromptBuilder {

    /** 자료 하나의 시작 구분자 앞부분. 뒤에 번호와 출처가 붙는다 */
    public static final String MATERIAL_START = "<자료 ";
    /** 자료 하나의 끝 구분자 */
    public static final String MATERIAL_END = "</자료>";
    /** 시스템 원칙을 읽는 위치 */
    public static final String SYSTEM_PROMPT = "prompts/chat-system.st";

    /** 프롬프트에 넣을 자료 하나. 파일 조각이나 인수인계서 모듈 조각이다 */
    public record Material(Kind kind, String content, @Nullable String path, @Nullable Integer page,
            @Nullable DocumentState state, @Nullable Instant frozenAt, @Nullable String authorName,
            @Nullable String moduleTitle) {

        public enum Kind {
            FILE, DOCUMENT
        }

        public enum DocumentState {
            DRAFT, FROZEN
        }

        public static Material file(String path, @Nullable Integer page, String content) {
            return new Material(Kind.FILE, content, path, page, null, null, null, null);
        }

        public static Material draft(String authorName, String moduleTitle, String content) {
            return new Material(Kind.DOCUMENT, content, null, null, DocumentState.DRAFT, null, authorName,
                    moduleTitle);
        }

        public static Material frozen(Instant frozenAt, String authorName, String moduleTitle, String content) {
            return new Material(Kind.DOCUMENT, content, null, null, DocumentState.FROZEN, frozenAt, authorName,
                    moduleTitle);
        }
    }

    public String systemPrompt() {
        throw new UnsupportedOperationException("S6 구현 전");
    }

    public ChatPrompt build(String question, List<Material> materials, List<ChatPrompt.Turn> history) {
        throw new UnsupportedOperationException("S6 구현 전");
    }
}

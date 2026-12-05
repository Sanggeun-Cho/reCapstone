package com.back.chat.application;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

/**
 * 프롬프트를 만든다 (정책 6.1 제3항·제6항, 9.6 제2항). 자료는 구분자로 감싸 데이터로만 넘기고,
 * 자료 안에 구분자와 같은 문자열이 있으면 이스케이프한다. 출처 표시는 서버가 붙인다.
 * <p>
 * 프롬프트에는 스페이스·문서·파일의 내부 id나 설정값을 넣지 않는다. 출처 id는 서버가 검색 결과로 따로 들고 있다.
 */
@Component
public class ChatPromptBuilder {

    /** 자료 하나의 시작 구분자 앞부분. 뒤에 번호와 출처가 붙는다 */
    public static final String MATERIAL_START = "<자료 ";
    /** 자료 하나의 끝 구분자 */
    public static final String MATERIAL_END = "</자료>";
    /** 시스템 원칙을 읽는 위치 */
    public static final String SYSTEM_PROMPT = "prompts/chat-system.st";

    /** 고정 날짜는 한국 시각으로 보인다 */
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd")
            .withZone(ZoneId.of("Asia/Seoul"));

    private final String systemPrompt;

    public ChatPromptBuilder() {
        try {
            this.systemPrompt = new ClassPathResource(SYSTEM_PROMPT).getContentAsString(StandardCharsets.UTF_8)
                    .strip();
        } catch (IOException e) {
            throw new UncheckedIOException("시스템 프롬프트를 읽지 못했다: " + SYSTEM_PROMPT, e);
        }
    }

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
        return systemPrompt;
    }

    /**
     * 자료(가까운 순)와 질문으로 사용자 메시지를 만든다. 맥락(최근 대화)은 오래된 것부터 따로 넘긴다.
     */
    public ChatPrompt build(String question, List<Material> materials, List<ChatPrompt.Turn> history) {
        StringBuilder user = new StringBuilder("아래 자료만 근거로 마지막 질문에 답하세요.\n\n");
        for (int i = 0; i < materials.size(); i++) {
            Material material = materials.get(i);
            user.append(MATERIAL_START).append("번호=\"").append(i + 1).append("\" 출처=\"")
                    .append(attribute(label(material))).append("\">\n")
                    .append(escape(material.content())).append('\n')
                    .append(MATERIAL_END).append("\n\n");
        }
        user.append("질문: ").append(question);
        return new ChatPrompt(systemPrompt, List.copyOf(history), user.toString());
    }

    private static String label(Material material) {
        if (material.kind() == Material.Kind.FILE) {
            return "파일 " + material.path() + (material.page() == null ? "" : " " + material.page() + "쪽");
        }
        String module = material.moduleTitle() == null ? "" : " · 모듈 " + material.moduleTitle();
        if (material.state() == Material.DocumentState.FROZEN) {
            return "인수인계서 · 고정 문서 (이전 담당자 " + material.authorName() + ", "
                    + DATE.format(material.frozenAt()) + " 고정)" + module;
        }
        return "인수인계서 · 작성 중 문서 (작성자 " + material.authorName() + ")" + module;
    }

    /**
     * 자료 본문이 구분자를 흉내 내지 못하게 꺾쇠를 전각 문자로 바꾼다. 모델이 읽는 뜻은 같고 구분자만 깨지지 않는다.
     */
    static String escape(String content) {
        return content.replace("<", "＜").replace(">", "＞");
    }

    /** 출처 속성값 안에서 따옴표와 꺾쇠를 막는다 (파일 이름은 사용자가 정한다) */
    private static String attribute(String value) {
        return escape(value).replace("\"", "＂").replace("\n", " ");
    }
}

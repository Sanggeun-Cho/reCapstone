package com.back.chat.application;

import java.util.List;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.stereotype.Component;

/**
 * 언어 모델 호출의 유일한 통로 (정책 6.4). OpenAI 호환 API(로컬 Ollama {@code /v1}, 공유 LLM API)를 Spring AI의
 * {@link ChatModel}·{@link EmbeddingModel}로 부르고, 상위 오류를 {@link ChatModelException}으로 바꾼다.
 * 모델에게 도구를 주지 않는다.
 */
@Component
public class OpenAiCompatibleClient {

    private final ChatModel chatModel;
    private final EmbeddingModel embeddingModel;

    public OpenAiCompatibleClient(ChatModel chatModel, EmbeddingModel embeddingModel) {
        this.chatModel = chatModel;
        this.embeddingModel = embeddingModel;
    }

    /** 답변을 만든다. 실패하면 {@link ChatModelException} */
    public String answer(ChatPrompt prompt) {
        throw new UnsupportedOperationException("S6 구현 전");
    }

    /** 여러 텍스트를 한 번의 요청으로 임베딩한다. 결과는 입력 순서다. 실패하면 {@link ChatModelException} */
    public List<float[]> embed(List<String> texts) {
        throw new UnsupportedOperationException("S6 구현 전");
    }
}

package com.back.chat.application;

import com.openai.errors.OpenAIIoException;
import com.openai.errors.OpenAIServiceException;
import java.io.InterruptedIOException;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/**
 * 언어 모델 호출의 유일한 통로 (정책 6.4). OpenAI 호환 API(로컬 Ollama {@code /v1}, 공유 LLM API)를 Spring AI의
 * {@link ChatModel}·{@link EmbeddingModel}로 부르고, 상위 오류를 {@link ChatModelException}으로 바꾼다.
 * 모델에게 도구를 주지 않는다. 재시도는 하지 않는다(설정 {@code max-retries: 0}): 질문은 사용자가 다시 하고,
 * 자료 반영은 처리기가 백오프로 다시 한다.
 */
@Slf4j
@Component
public class OpenAiCompatibleClient {

    private final ChatModel chatModel;
    private final EmbeddingModel embeddingModel;
    private final @Nullable ChatOptions requestOptions;

    public OpenAiCompatibleClient(ChatModel chatModel, EmbeddingModel embeddingModel, Environment environment) {
        this.chatModel = chatModel;
        this.embeddingModel = embeddingModel;
        this.requestOptions = requestOptions(chatModel, environment);
    }

    /**
     * 요청마다 넣을 옵션. Spring AI는 요청 옵션의 timeout(기본 60초)을 요청별 제한으로 쓰므로, 설정한
     * {@code spring.ai.openai.timeout}을 기본 옵션에 덮어써 넘긴다. 모델 이름 등 나머지 기본 옵션은 그대로 둔다
     */
    private static @Nullable ChatOptions requestOptions(ChatModel chatModel, Environment environment) {
        if (!(chatModel.getDefaultOptions() instanceof OpenAiChatOptions defaults)) {
            return null;
        }
        Duration timeout = Binder.get(environment).bind("spring.ai.openai.timeout", Duration.class).orElse(null);
        return timeout == null ? defaults : defaults.mutate().timeout(timeout).build();
    }

    /** 답변을 만든다. 실패하면 {@link ChatModelException} */
    public String answer(ChatPrompt prompt) {
        List<Message> messages = new ArrayList<>();
        messages.add(new SystemMessage(prompt.system()));
        for (ChatPrompt.Turn turn : prompt.history()) {
            messages.add(new UserMessage(turn.question()));
            messages.add(new AssistantMessage(turn.answer()));
        }
        messages.add(new UserMessage(prompt.user()));
        ChatResponse response = call(() -> chatModel.call(requestOptions == null ? new Prompt(messages)
                : new Prompt(messages, requestOptions)));
        String text = response == null || response.getResult() == null ? null
                : response.getResult().getOutput().getText();
        if (text == null || text.isBlank()) {
            log.warn("Language model returned an empty answer");
            throw ChatModelException.unavailable();
        }
        return text;
    }

    /** 여러 텍스트를 한 번의 요청으로 임베딩한다. 결과는 입력 순서다. 실패하면 {@link ChatModelException} */
    public List<float[]> embed(List<String> texts) {
        if (texts.isEmpty()) {
            return List.of();
        }
        List<float[]> vectors = call(() -> embeddingModel.embed(texts));
        if (vectors.size() != texts.size()) {
            log.warn("Embedding count mismatch: requested={}, received={}", texts.size(), vectors.size());
            throw ChatModelException.unavailable();
        }
        return vectors;
    }

    private static <T> T call(Supplier<T> request) {
        try {
            return request.get();
        } catch (ChatModelException e) {
            throw e;
        } catch (RuntimeException e) {
            throw translate(e);
        }
    }

    /**
     * 상위 오류를 종류로만 바꾼다. 오류 본문(키나 내부 정보가 들어 있을 수 있다)은 메시지와 로그에 담지 않는다.
     */
    static ChatModelException translate(RuntimeException e) {
        OpenAIServiceException service = find(e, OpenAIServiceException.class);
        if (service != null) {
            int status = service.statusCode();
            log.warn("Language model API error: status={}", status);
            if (status == 429) {
                return new ChatModelException(ChatModelException.Kind.RATE_LIMITED,
                        retryAfter(service.headers().values("Retry-After")), null);
            }
            if (status == 408 || status == 504) {
                return new ChatModelException(ChatModelException.Kind.TIMEOUT, null, null);
            }
            return new ChatModelException(ChatModelException.Kind.UNAVAILABLE, null, null);
        }
        if (isTimeout(e)) {
            log.warn("Language model call timed out");
            return new ChatModelException(ChatModelException.Kind.TIMEOUT, null, null);
        }
        log.warn("Language model call failed: {}", e.getClass().getName());
        return new ChatModelException(ChatModelException.Kind.UNAVAILABLE, null, null);
    }

    private static boolean isTimeout(Throwable e) {
        for (Throwable cause = e; cause != null; cause = cause.getCause()) {
            if (cause instanceof InterruptedIOException || cause instanceof HttpTimeoutException
                    || cause instanceof TimeoutException) {
                return true;
            }
            if (cause instanceof OpenAIIoException && cause.getCause() == null
                    && String.valueOf(cause.getMessage()).toLowerCase().contains("timeout")) {
                return true;
            }
        }
        return false;
    }

    /** 초 단위 {@code Retry-After}만 읽는다. 날짜 형식이나 잘못된 값은 모르는 것으로 둔다 */
    private static @Nullable Duration retryAfter(List<String> values) {
        if (values.isEmpty()) {
            return null;
        }
        try {
            long seconds = Long.parseLong(values.getFirst().strip());
            return seconds >= 0 ? Duration.ofSeconds(seconds) : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static <T extends Throwable> @Nullable T find(Throwable e, Class<T> type) {
        for (Throwable cause = e; cause != null; cause = cause.getCause()) {
            if (type.isInstance(cause)) {
                return type.cast(cause);
            }
        }
        return null;
    }
}

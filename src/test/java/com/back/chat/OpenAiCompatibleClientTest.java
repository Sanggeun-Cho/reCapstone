package com.back.chat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.back.chat.application.ChatModelException;
import com.back.chat.application.ChatPrompt;
import com.back.chat.application.OpenAiCompatibleClient;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.model.openai.autoconfigure.OpenAiChatAutoConfiguration;
import org.springframework.ai.model.openai.autoconfigure.OpenAiEmbeddingAutoConfiguration;
import org.springframework.ai.model.tool.autoconfigure.ToolCallingAutoConfiguration;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * OpenAI 호환 클라이언트 (정책 6.4, 6.5). 목 HTTP 서버(OpenAI 형식)에 Spring AI 자동 구성 그대로 연결해 요청 형식과
 * 오류 변환을 확인한다. 실제 언어 모델이나 Ollama는 부르지 않는다.
 */
class OpenAiCompatibleClientTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String API_KEY = "test-key";

    private HttpServer server;
    private final List<Recorded> requests = new CopyOnWriteArrayList<>();
    private volatile Mode mode = Mode.OK;

    private enum Mode {
        OK, SLOW, RATE_LIMITED, SERVER_ERROR
    }

    private record Recorded(String method, String path, String authorization, JsonNode body) {
    }

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.setExecutor(Executors.newCachedThreadPool());
        server.createContext("/", this::handle);
        server.start();
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    @Test
    @DisplayName("LLM-01: 질문은 /v1/chat/completions, 임베딩은 /v1/embeddings로 Authorization: Bearer 헤더와 설정한 모델 이름을 보낸다")
    void requestShape() {
        runner(Duration.ofSeconds(10)).run(context -> {
            OpenAiCompatibleClient client = context.getBean(OpenAiCompatibleClient.class);

            String answer = client.answer(new ChatPrompt("시스템 원칙",
                    List.of(new ChatPrompt.Turn("지난 질문", "지난 답변")), "자료와 질문"));
            List<float[]> vectors = client.embed(List.of("첫째", "둘째"));

            assertThat(answer).isEqualTo("모의 답변");
            assertThat(vectors).hasSize(2);
            assertThat(vectors.getFirst()).containsExactly(0.1f, 0.2f, 0.3f);

            Recorded chat = requests.stream().filter(r -> r.path().endsWith("/chat/completions")).findFirst()
                    .orElseThrow();
            assertThat(chat.method()).isEqualTo("POST");
            assertThat(chat.path()).isEqualTo("/v1/chat/completions");
            assertThat(chat.authorization()).isEqualTo("Bearer " + API_KEY);
            assertThat(chat.body().get("model").asString()).isEqualTo("test-chat");
            assertThat(texts(chat.body().get("messages"), "role"))
                    .containsExactly("system", "user", "assistant", "user");
            assertThat(chat.body().has("tools")).as("모델에게 도구를 주지 않는다").isFalse();

            Recorded embedding = requests.stream().filter(r -> r.path().endsWith("/embeddings")).findFirst()
                    .orElseThrow();
            assertThat(embedding.path()).isEqualTo("/v1/embeddings");
            assertThat(embedding.authorization()).isEqualTo("Bearer " + API_KEY);
            assertThat(embedding.body().get("model").asString()).isEqualTo("test-embed");
            assertThat(texts(embedding.body().get("input"), null))
                    .as("여러 텍스트를 한 요청으로").containsExactly("첫째", "둘째");
        });
    }

    @Test
    @DisplayName("LLM-02: 목 서버가 timeout보다 늦게 응답하면 504(CHAT_MODEL_TIMEOUT)로 바뀐다")
    void timeout() {
        mode = Mode.SLOW;
        runner(Duration.ofSeconds(1)).run(context -> {
            OpenAiCompatibleClient client = context.getBean(OpenAiCompatibleClient.class);

            assertThatThrownBy(() -> client.answer(new ChatPrompt("시스템", List.of(), "질문")))
                    .isInstanceOfSatisfying(ChatModelException.class, e -> {
                        assertThat(e.kind()).isEqualTo(ChatModelException.Kind.TIMEOUT);
                        assertThat(e.kind().status()).isEqualTo(504);
                    });
        });
    }

    @Test
    @DisplayName("LLM-03: 목 서버가 429와 Retry-After: 30을 주면 429(CHAT_RATE_LIMITED)와 30초로 바뀐다. 다시 시도하지 않는다")
    void rateLimited() {
        mode = Mode.RATE_LIMITED;
        runner(Duration.ofSeconds(10)).run(context -> {
            OpenAiCompatibleClient client = context.getBean(OpenAiCompatibleClient.class);

            assertThatThrownBy(() -> client.answer(new ChatPrompt("시스템", List.of(), "질문")))
                    .isInstanceOfSatisfying(ChatModelException.class, e -> {
                        assertThat(e.kind()).isEqualTo(ChatModelException.Kind.RATE_LIMITED);
                        assertThat(e.kind().status()).isEqualTo(429);
                        assertThat(e.retryAfter()).isEqualTo(Duration.ofSeconds(30));
                    });
            assertThat(requests).as("우리 쪽 재시도 없음").hasSize(1);
        });
    }

    @Test
    @DisplayName("LLM-03(추가): 목 서버 5xx와 연결 실패는 503(CHAT_MODEL_UNAVAILABLE)으로 바뀌고, 오류 본문은 메시지에 담지 않는다")
    void unavailable() {
        mode = Mode.SERVER_ERROR;
        runner(Duration.ofSeconds(10)).run(context -> {
            OpenAiCompatibleClient client = context.getBean(OpenAiCompatibleClient.class);

            assertThatThrownBy(() -> client.answer(new ChatPrompt("시스템", List.of(), "질문")))
                    .isInstanceOfSatisfying(ChatModelException.class, e -> {
                        assertThat(e.kind()).isEqualTo(ChatModelException.Kind.UNAVAILABLE);
                        assertThat(e.getMessage()).doesNotContain("upstream-secret-body");
                    });
            assertThatThrownBy(() -> client.embed(List.of("텍스트")))
                    .isInstanceOfSatisfying(ChatModelException.class,
                            e -> assertThat(e.kind()).isEqualTo(ChatModelException.Kind.UNAVAILABLE));
        });

        server.stop(0);
        runner(Duration.ofSeconds(5)).run(context -> assertThatThrownBy(
                () -> context.getBean(OpenAiCompatibleClient.class).answer(new ChatPrompt("시스템", List.of(), "질문")))
                .isInstanceOfSatisfying(ChatModelException.class,
                        e -> assertThat(e.kind()).isEqualTo(ChatModelException.Kind.UNAVAILABLE)));
    }

    /** 운영과 같은 자동 구성에 목 서버 주소와 테스트 값을 넣는다. 재시도는 운영 설정처럼 끈다 */
    private ApplicationContextRunner runner(Duration timeout) {
        return new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(ToolCallingAutoConfiguration.class,
                        OpenAiChatAutoConfiguration.class, OpenAiEmbeddingAutoConfiguration.class))
                .withBean(OpenAiCompatibleClient.class)
                .withPropertyValues(
                        "spring.ai.openai.base-url=http://127.0.0.1:" + server.getAddress().getPort() + "/v1",
                        "spring.ai.openai.api-key=" + API_KEY,
                        "spring.ai.openai.timeout=" + timeout.toMillis() + "ms",
                        "spring.ai.openai.max-retries=0",
                        "spring.ai.openai.embedding.timeout=" + timeout.toMillis() + "ms",
                        "spring.ai.openai.embedding.max-retries=0",
                        "spring.ai.openai.chat.options.model=test-chat",
                        "spring.ai.openai.embedding.options.model=test-embed",
                        "spring.ai.openai.embedding.options.encoding-format=float");
    }

    private void handle(HttpExchange exchange) throws IOException {
        byte[] body = exchange.getRequestBody().readAllBytes();
        String path = exchange.getRequestURI().getPath();
        requests.add(new Recorded(exchange.getRequestMethod(), path,
                exchange.getRequestHeaders().getFirst("Authorization"),
                body.length == 0 ? JSON.createObjectNode() : JSON.readTree(body)));
        try {
            switch (mode) {
                case SLOW -> {
                    sleep(Duration.ofSeconds(3));
                    respond(exchange, 200, completion());
                }
                case RATE_LIMITED -> {
                    exchange.getResponseHeaders().add("Retry-After", "30");
                    respond(exchange, 429, "{\"error\":{\"message\":\"rate limited\",\"type\":\"rate_limit\"}}");
                }
                case SERVER_ERROR -> respond(exchange, 500,
                        "{\"error\":{\"message\":\"upstream-secret-body\",\"type\":\"server_error\"}}");
                default -> respond(exchange, 200, path.endsWith("/embeddings")
                        ? embeddings(JSON.readTree(body).get("input").size()) : completion());
            }
        } finally {
            exchange.close();
        }
    }

    /** 배열 원소(또는 원소의 {@code field})의 문자열 */
    private static List<String> texts(JsonNode array, String field) {
        List<String> texts = new java.util.ArrayList<>();
        for (JsonNode element : array) {
            texts.add(field == null ? element.asString() : element.get(field).asString());
        }
        return texts;
    }

    private static String completion() {
        return """
                {"id":"chatcmpl-1","object":"chat.completion","created":1700000000,"model":"test-chat",
                 "choices":[{"index":0,"message":{"role":"assistant","content":"모의 답변"},"finish_reason":"stop"}],
                 "usage":{"prompt_tokens":1,"completion_tokens":1,"total_tokens":2}}""";
    }

    private static String embeddings(int count) {
        StringBuilder data = new StringBuilder();
        for (int i = 0; i < count; i++) {
            if (i > 0) {
                data.append(',');
            }
            data.append("{\"object\":\"embedding\",\"index\":").append(i).append(",\"embedding\":[0.1,0.2,0.3]}");
        }
        return "{\"object\":\"list\",\"data\":[" + data + "],\"model\":\"test-embed\","
                + "\"usage\":{\"prompt_tokens\":1,\"total_tokens\":1}}";
    }

    private static void respond(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
    }

    private static void sleep(Duration duration) {
        try {
            Thread.sleep(duration);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}

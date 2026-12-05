package com.back.support;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Pattern;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.Embedding;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.ai.embedding.EmbeddingResponse;

/**
 * 임베딩 모델 대역. 같은 텍스트에 같은 벡터를 주는 결정적 임베딩이다: 단어마다 차원 하나를 정해 세고 정규화하므로,
 * 단어가 겹칠수록 코사인 거리가 가깝다. 단어와 차원의 대응은 테스트마다 {@link #reset()}으로 비우며, 한 테스트 안에서
 * 서로 다른 단어 1024개까지는 차원이 겹치지 않는다. 외부 모델을 부르지 않는다.
 * <p>
 * 요청 수를 세고, 실패를 넣거나 호출 직전에 끼어들 수 있다.
 */
public class FakeEmbeddingModel implements EmbeddingModel {

    public static final int DIMENSIONS = 1024;
    private static final Pattern WORD = Pattern.compile("[^\\p{L}\\p{N}]+");

    private final Map<String, Integer> dimensionOfWord = new HashMap<>();
    private final List<List<String>> requests = new CopyOnWriteArrayList<>();
    private volatile int failuresLeft;
    private volatile RuntimeException failure;
    private volatile Runnable beforeNextCall;

    @Override
    public EmbeddingResponse call(EmbeddingRequest request) {
        List<String> texts = request.getInstructions();
        requests.add(List.copyOf(texts));
        Runnable hook = beforeNextCall;
        if (hook != null) {
            beforeNextCall = null;
            hook.run();
        }
        if (failure != null && failuresLeft != 0) {
            if (failuresLeft > 0) {
                failuresLeft--;
            }
            throw failure;
        }
        List<Embedding> embeddings = new ArrayList<>();
        for (int i = 0; i < texts.size(); i++) {
            embeddings.add(new Embedding(vectorOf(texts.get(i)), i));
        }
        return new EmbeddingResponse(embeddings);
    }

    @Override
    public float[] embed(Document document) {
        return vectorOf(document.getText());
    }

    @Override
    public int dimensions() {
        return DIMENSIONS;
    }

    /** 이 대역이 그 텍스트에 줄 벡터. 요청 수에 세지 않는다 */
    public synchronized float[] vectorOf(String text) {
        float[] vector = new float[DIMENSIONS];
        for (String word : WORD.split(text == null ? "" : text.toLowerCase(Locale.ROOT))) {
            if (!word.isEmpty()) {
                int dimension = dimensionOfWord.computeIfAbsent(word, w -> dimensionOfWord.size() % DIMENSIONS);
                vector[dimension] += 1;
            }
        }
        double norm = 0;
        for (float v : vector) {
            norm += v * v;
        }
        if (norm == 0) {
            // 단어가 없는 텍스트도 거리를 잴 수 있게 마지막 차원에 둔다
            vector[DIMENSIONS - 1] = 1;
            return vector;
        }
        float scale = (float) (1 / Math.sqrt(norm));
        for (int i = 0; i < vector.length; i++) {
            vector[i] *= scale;
        }
        return vector;
    }

    /** pgvector 리터럴. 예: {@code [0.5,0.5,0,...]} */
    public String literalOf(String text) {
        float[] vector = vectorOf(text);
        StringBuilder literal = new StringBuilder("[");
        for (int i = 0; i < vector.length; i++) {
            if (i > 0) {
                literal.append(',');
            }
            literal.append(vector[i]);
        }
        return literal.append(']').toString();
    }

    /** 다음 {@code times}번의 호출이 이 예외로 실패한다 */
    public void failTimes(int times, RuntimeException failure) {
        this.failuresLeft = times;
        this.failure = failure;
    }

    /** 모든 호출이 이 예외로 실패한다 */
    public void failAlways(RuntimeException failure) {
        this.failuresLeft = -1;
        this.failure = failure;
    }

    /** 다음 호출이 결과를 만들기 직전에 한 번 실행한다 (처리 중 끼어들기) */
    public void beforeNextCall(Runnable hook) {
        this.beforeNextCall = hook;
    }

    public synchronized void reset() {
        dimensionOfWord.clear();
        requests.clear();
        failuresLeft = 0;
        failure = null;
        beforeNextCall = null;
    }

    /** 임베딩 요청 수 (질문 임베딩 포함) */
    public int calls() {
        return requests.size();
    }

    /** 요청마다 보낸 텍스트 */
    public List<List<String>> requests() {
        return List.copyOf(requests);
    }

    public void clearCalls() {
        requests.clear();
    }
}

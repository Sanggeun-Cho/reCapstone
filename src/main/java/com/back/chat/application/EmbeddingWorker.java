package com.back.chat.application;

import java.util.Optional;

/**
 * 자료 반영 처리기 (정책 6.2 제1항). 아웃박스({@code embedding_job})의 PENDING 행을 집어 반영한다.
 * 커밋 뒤에 바로 깨우고, {@code app.embedding.poll-interval}마다 폴링한다.
 */
public interface EmbeddingWorker {

    /**
     * 기한이 된 PENDING 행 하나를 RUNNING으로 집는다. 다른 처리기가 잠근 행은 건너뛴다({@code SKIP LOCKED}).
     *
     * @return 집은 할 일 id. 없으면 비어 있다
     */
    Optional<Long> claim();

    /** 기한이 된 PENDING 행을 더 없을 때까지 집어 처리한다. 처리한 행 수 */
    int drain();
}

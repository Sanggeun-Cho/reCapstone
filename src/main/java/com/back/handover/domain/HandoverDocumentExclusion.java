package com.back.handover.domain;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import java.io.Serializable;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.springframework.data.domain.Persistable;

/**
 * 파일의 제외 표시 (정책 9.3 제3항). 표시한 사람과 시각은 {@code markedBy}·{@code markedAt}이 담는다.
 * 문서를 저장할 때 본문과 같게 다시 쓰는 연결 행이라 감사 필드와 {@code deleted_at}을 두지 않는다 (AGENTS.md 엔티티 예외).
 */
@Getter
@Entity
@Table(name = "handover_document_exclusion")
@IdClass(HandoverDocumentExclusion.Key.class)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class HandoverDocumentExclusion implements Persistable<HandoverDocumentExclusion.Key> {

    public static final int REASON_MAX = 500;

    @Id
    private Long documentId;

    @Id
    private Long itemId;

    private String reason;

    private Long markedBy;

    private Instant markedAt;

    @Transient
    private boolean persisted;

    public HandoverDocumentExclusion(long documentId, long itemId, String reason, long markedBy, Instant markedAt) {
        this.documentId = documentId;
        this.itemId = itemId;
        this.reason = reason;
        this.markedBy = markedBy;
        this.markedAt = markedAt;
    }

    @Override
    public Key getId() {
        return new Key(documentId, itemId);
    }

    /** 키를 직접 정하므로 저장할 때 SELECT 없이 INSERT하도록 새 행임을 알린다. */
    @Override
    public boolean isNew() {
        return !persisted;
    }

    @PostLoad
    @PostPersist
    void markPersisted() {
        persisted = true;
    }

    public record Key(Long documentId, Long itemId) implements Serializable {
    }
}

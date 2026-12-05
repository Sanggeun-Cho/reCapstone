package com.back.handover.domain;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import java.io.Serializable;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.springframework.data.domain.Persistable;

/**
 * 모듈에 첨부한 파일·폴더 (정책 9.3 제1항). 문서를 저장할 때 본문과 같게 다시 쓰는 연결 행이라
 * 감사 필드와 {@code deleted_at}을 두지 않는다 (AGENTS.md 엔티티 예외). {@code position}은 모듈 안에서 첨부한 순서다.
 */
@Getter
@Entity
@Table(name = "handover_document_attachment")
@IdClass(HandoverDocumentAttachment.Key.class)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class HandoverDocumentAttachment implements Persistable<HandoverDocumentAttachment.Key> {

    @Id
    private Long documentId;

    @Id
    private UUID moduleId;

    @Id
    private Long itemId;

    private int position;

    @Transient
    private boolean persisted;

    public HandoverDocumentAttachment(long documentId, UUID moduleId, long itemId, int position) {
        this.documentId = documentId;
        this.moduleId = moduleId;
        this.itemId = itemId;
        this.position = position;
    }

    @Override
    public Key getId() {
        return new Key(documentId, moduleId, itemId);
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

    public record Key(Long documentId, UUID moduleId, Long itemId) implements Serializable {
    }
}

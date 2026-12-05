package com.back.handover.domain;

import com.back.common.entity.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.ColumnTransformer;
import org.hibernate.annotations.SQLRestriction;

/**
 * 인수인계서 (정책 제9장). 작성 중(DRAFT)인 문서는 스페이스마다 하나이고, 담당자가 바뀌면 고정(FROZEN)된다.
 * <p>
 * 모듈 내용({@code content})과 스냅샷({@code snapshot})은 jsonb 문자열로 둔다. 첨부와 제외 표시는 연결 테이블에 있다.
 * {@code version}은 저장할 때마다 1씩 올린다. 쓰기는 스페이스 행을 잠근 뒤에 하므로 따로 잠금 열을 두지 않는다.
 */
@Getter
@Entity
@Table(name = "handover_document")
@SQLRestriction(BaseEntity.NOT_DELETED)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class HandoverDocument extends BaseEntity {

    /** 모듈 형식의 현재 버전 (정책 9.5 제4항) */
    public static final int SCHEMA_VERSION = 1;

    public static final int TITLE_MAX = 100;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long spaceId;

    @Column(nullable = false)
    private Long authorId;

    @Column(nullable = false)
    private String title;

    @ColumnTransformer(write = "?::jsonb")
    @Column(nullable = false, columnDefinition = "jsonb")
    private String content;

    private int schemaVersion;

    private long version;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private DocumentStatus status;

    @ColumnTransformer(write = "?::jsonb")
    @Column(columnDefinition = "jsonb")
    private String snapshot;

    private Instant frozenAt;

    @Enumerated(EnumType.STRING)
    private FrozenReason frozenReason;

    private Long handoverId;

    /** 처음 만드는 작성 중 문서. 제목은 "{스페이스 이름} 인수인계서"다 (정책 9.1 제5항). */
    public static HandoverDocument draft(long spaceId, long authorId, String spaceName, String content) {
        HandoverDocument document = new HandoverDocument();
        document.spaceId = spaceId;
        document.authorId = authorId;
        document.title = spaceName + " 인수인계서";
        document.content = content;
        document.schemaVersion = SCHEMA_VERSION;
        document.status = DocumentStatus.DRAFT;
        return document;
    }

    public boolean isDraft() {
        return status == DocumentStatus.DRAFT;
    }

    public boolean isAt(long version) {
        return this.version == version;
    }

    /** 저장: 제목과 모듈 내용을 바꾼다. */
    public void save(String title, String content) {
        this.title = title;
        replaceContent(content);
    }

    /** 불러오기·초기화: 모듈 내용만 바꾸고 제목은 둔다 (정책 9.1 제3항). */
    public void replaceContent(String content) {
        requireDraft();
        this.content = content;
        this.version++;
    }

    public void freeze(String snapshot, FrozenReason reason, Long handoverId, Instant at) {
        requireDraft();
        this.status = DocumentStatus.FROZEN;
        this.snapshot = snapshot;
        this.frozenReason = reason;
        this.handoverId = handoverId;
        this.frozenAt = at;
    }

    private void requireDraft() {
        if (!isDraft()) {
            throw new IllegalStateException("고정 문서는 바꿀 수 없다: " + id);
        }
    }
}

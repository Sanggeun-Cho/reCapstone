package com.back.chat.domain;

import com.back.common.entity.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.ColumnTransformer;
import org.hibernate.annotations.SQLRestriction;

/**
 * 챗봇 대화 기록 한 건: 질문과 답변, 서버가 만든 출처 (정책 6.1 제4항, 6.3). (스페이스, 사용자)마다 본인만 본다.
 * 담당자가 바뀌면 {@code deleted_at}에 리셋 시각을 넣어 화면과 맥락에서 빼고, 90일 뒤 영구 삭제 작업이 지운다.
 * 모델 호출이 성공했을 때만 남긴다.
 */
@Getter
@Entity
@Table(name = "chat_message")
@SQLRestriction(BaseEntity.NOT_DELETED)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ChatMessage extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long spaceId;

    @Column(nullable = false)
    private Long userId;

    @Column(nullable = false)
    private String question;

    @Column(nullable = false)
    private String answer;

    /** 출처 목록 JSON. 검색 메타데이터(자료 종류와 id)만 담고, 이름·경로는 조회할 때 붙인다 */
    @ColumnTransformer(write = "?::jsonb")
    @Column(columnDefinition = "jsonb")
    private String sources;

    public static ChatMessage of(long spaceId, long userId, String question, String answer, String sources) {
        ChatMessage message = new ChatMessage();
        message.spaceId = spaceId;
        message.userId = userId;
        message.question = question;
        message.answer = answer;
        message.sources = sources;
        return message;
    }
}

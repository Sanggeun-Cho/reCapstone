package com.back.chat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.back.auth.api.AuthDto;
import com.back.chat.application.ChatPurge;
import com.back.chat.query.ChatQueryMapper;
import com.back.file.application.StorageDeletionService;
import com.back.group.GroupProperties;
import com.back.group.api.GroupDto;
import com.back.group.application.PurgeServiceImpl;
import com.back.operator.application.OperationLogPurge;
import com.back.notification.application.NotificationPurge;
import com.back.space.api.SpaceDto;
import com.back.space.application.SpaceDeletionService;
import com.back.support.ChatTestSupport;
import com.back.support.DocumentJson;
import jakarta.persistence.EntityManager;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * 스페이스·그룹 영구 삭제 때 챗봇 데이터 정리 (정책 6.2 제3항, 6.3 제3항, 2.6). 청크·할 일·대화 기록 테이블은
 * {@code space_id} 일반 FK를 가지므로 영구 삭제 작업이 파일·문서·스페이스 행보다 먼저 지워야 한다.
 */
class ChatPurgeTest extends ChatTestSupport {

    private static final Duration RETENTION = Duration.ofDays(30);
    private static final AuthDto.ReauthReq REAUTH_REQ = new AuthDto.ReauthReq(PASSWORD, null);

    @Autowired
    SpaceDeletionService deletionService;

    @Autowired
    EntityManager em;

    @Autowired
    GroupProperties groupProperties;

    @Autowired
    StorageDeletionService storageDeletionService;

    @Autowired
    OperationLogPurge operationLogPurge;

    @Autowired
    ChatQueryMapper chatQueryMapper;

    @Autowired
    NotificationPurge notificationPurge;

    @Test
    @DisplayName("PRG-01: 삭제 후 30일 지난 스페이스의 청크·할 일·기록(리셋된 것 포함)은 0행, 다른 스페이스 행은 그대로")
    void purgeSpace() throws Exception {
        long other = otherSpaceOfBob();
        chatData(s);
        long otherFile = uploadOne(other, null, "other.txt", "다른 스페이스 자료".getBytes());
        drain();
        insertMessage(other, bob, "다른 질문", "다른 답변");
        archiveSpace(s);
        clock.advance(RETENTION);

        purgeService.purgeExpired();

        assertNoChatRows(s);
        assertThat(chunksOfItem(otherFile)).isPositive();
        assertThat(jobsOfSpace(other)).isOne();
        assertThat(messagesOfSpace(other)).isOne();
    }

    @Test
    @DisplayName("PRG-02: 그룹을 영구 삭제하면 그룹의 모든 스페이스에 대해 청크·할 일·기록이 0행")
    void purgeGroup() throws Exception {
        long other = otherSpaceOfBob();
        chatData(s);
        uploadOne(other, null, "other.txt", "다른 스페이스 자료".getBytes());
        drain();
        insertMessage(other, bob, "다른 질문", "다른 답변");
        as(alice, () -> {
            groupService.delete(alice, g, new GroupDto.DeleteReq("G", REAUTH_REQ));
            return null;
        });
        clock.advance(RETENTION);

        purgeService.purgeExpired();

        assertNoChatRows(s);
        assertNoChatRows(other);
        assertThat(count("SELECT count(*) FROM space WHERE group_id = ?", g)).isZero();
    }

    @Test
    @DisplayName("PRG-03: 정리 순서에서 knowledge_chunk 삭제를 뺀 대역이면 영구 삭제 작업이 FK 위반으로 실패한다 (잊으면 드러남)")
    void forgettingChunksFails() throws Exception {
        chatData(s);
        archiveSpace(s);
        clock.advance(RETENTION);
        ChatPurge withoutChunks = new ChatPurge() {
            @Override
            public void deleteSpaces(List<Long> spaceIds) {
                for (long spaceId : spaceIds) {
                    jdbcTemplate.update("DELETE FROM embedding_job WHERE space_id = ?", spaceId);
                    jdbcTemplate.update("DELETE FROM chat_message WHERE space_id = ?", spaceId);
                }
            }

            @Override
            public int deleteExpiredHistory(Instant now) {
                return 0;
            }
        };
        PurgeServiceImpl purge = new PurgeServiceImpl(em, groupProperties, clock, storageDeletionService,
                withoutChunks, operationLogPurge, notificationPurge);

        assertThatThrownBy(() -> transactionTemplate.executeWithoutResult(status -> purge.purgeExpired()))
                .rootCause().hasMessageContaining("knowledge_chunk");

        assertThat(count("SELECT count(*) FROM space WHERE id = ?", s)).isOne();
    }

    @Test
    @DisplayName("PRG-04: 보관 중(30일 안)인 스페이스의 청크는 다른 스페이스의 질문에도, 검색 쿼리를 직접 실행해도 걸리지 않는다")
    void archivedSpaceNotSearchable() throws Exception {
        long other = otherSpaceOfBob();
        uploadAndEmbed("archived.txt", "열쇠 보관중표식");
        uploadOne(other, null, "other.txt", "열쇠 다른자료".getBytes());
        drain();
        archiveSpace(s);

        askOk(BOB, other, "열쇠");
        assertThat(chatModel.lastAll()).contains("다른자료").doesNotContain("보관중표식");
        assertThat(chatQueryMapper.search(s, embeddingModel.literalOf("열쇠"), 8)).isEmpty();
    }

    /** S에 파일 청크, 문서 청크, 할 일, 대화 기록(살아 있는 것과 리셋된 것)을 만든다 */
    private void chatData(long spaceId) throws Exception {
        uploadAndEmbed("guide.txt", "정산 안내");
        DocumentJson doc = draftWithNote("메모", "메모 내용");
        drain();
        assertThat(chunksOfDocument(draftId(spaceId))).isPositive();
        assertThat(doc.size()).isPositive();
        insertMessage(spaceId, bob, "질문", "답변");
        insertMessage(spaceId, bob, "리셋된 질문", "답변", clock.instant(), clock.instant());
        assertThat(chunksOfSpace(spaceId)).isPositive();
        assertThat(jobsOfSpace(spaceId)).isPositive();
    }

    private void archiveSpace(long spaceId) {
        as(alice, () -> deletionService.request(alice, spaceId, new SpaceDto.DeletionReq(REAUTH_REQ)));
        as(bob, () -> {
            deletionService.approve(bob, spaceId, new SpaceDto.DeletionReq(REAUTH_REQ));
            return null;
        });
    }

    private void assertNoChatRows(long spaceId) {
        assertThat(chunksOfSpace(spaceId)).isZero();
        assertThat(jobsOfSpace(spaceId)).isZero();
        assertThat(messagesOfSpace(spaceId)).isZero();
    }
}

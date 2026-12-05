package com.back.chat;

import static org.assertj.core.api.Assertions.assertThat;

import com.back.chat.application.ChatPromptBuilder;
import com.back.support.ChatTestSupport;
import com.back.support.DocumentJson;
import com.back.support.FakeChatModel;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * 질문과 답변 (정책 6.1). 검색 범위(스페이스 격리, 휴지통 제외, 작성 중·최근 고정 문서만)와 상위 k개, 유사도 하한 없음.
 * 스텁이 받은 프롬프트로 무엇이 자료로 넘어갔는지 확인한다.
 */
class ChatServiceTest extends ChatTestSupport {

    @Autowired
    ChatPromptBuilder promptBuilder;

    @Test
    @DisplayName("CHAT-01: 반영된 파일과 작성 중 문서가 있을 때 질문하면 201, 응답 필드, 기록 1행, 프롬프트에 시스템 원칙·자료·질문")
    void askAnswersWithMaterials() throws Exception {
        uploadAndEmbed("guide.txt", "정산 보고는 매월 5일에 재무팀으로 보낸다.");
        draftWithNote("정산 메모", "정산 보고서는 팀장 결재 뒤에 보낸다.");
        drain();

        String body = askOk("정산 보고는 언제 해?");

        assertThat(read(body, "$.id") instanceof Number).isTrue();
        assertThat((String) read(body, "$.question")).isEqualTo("정산 보고는 언제 해?");
        assertThat((String) read(body, "$.answer")).isEqualTo(FakeChatModel.DEFAULT_ANSWER);
        assertThat((List<?>) read(body, "$.sources")).isNotEmpty();
        assertThat((String) read(body, "$.createdAt")).isNotBlank();
        assertThat(messagesOf(s, bob)).isOne();
        assertThat(chatModel.calls()).isOne();
        assertThat(chatModel.lastSystem().strip()).isEqualTo(promptBuilder.systemPrompt().strip());
        assertThat(chatModel.lastUser()).contains("매월 5일에 재무팀", "팀장 결재", "정산 보고는 언제 해?");
    }

    @Test
    @DisplayName("CHAT-03: 다른 스페이스에 같은 단어가 든 파일이 있어도 S에서 질문하면 자료와 출처에 없다")
    void otherSpaceIsolated() throws Exception {
        long other = otherSpaceOfBob();
        long mine = uploadOne(s, null, "mine.txt", "정산 일정 에스원".getBytes());
        long theirs = uploadOne(other, null, "theirs.txt", "정산 일정 에스투".getBytes());
        drain();
        assertThat(chunksOfItem(theirs)).isPositive();

        String body = askOk("정산 일정");

        assertThat(chatModel.lastAll()).contains("에스원").doesNotContain("에스투");
        List<Number> itemIds = read(body, "$.sources[?(@.type == 'FILE')].itemId");
        assertThat(itemIds.stream().map(Number::longValue).toList()).contains(mine).doesNotContain(theirs);
    }

    @Test
    @DisplayName("CHAT-05: 인계가 진행 중이어도 담당자는 질문할 수 있다 (201, 잠금과 관계없음)")
    void askDuringHandover() throws Exception {
        startByBob();
        drain();

        askOk("인계 중에 물어봐도 돼?");

        assertThat(messagesOf(s, bob)).isOne();
    }

    @Test
    @DisplayName("CHAT-06: 반영된 자료가 하나도 없으면 모델을 부르지 않고 정해진 안내와 빈 출처로 201")
    void noMaterialNoModelCall() throws Exception {
        String body = askOk("아무 자료도 없는데?");

        assertThat(chatModel.calls()).isZero();
        assertThat((String) read(body, "$.answer")).contains("자료가 아직 없습니다");
        assertThat((List<?>) read(body, "$.sources")).isEmpty();
        assertThat(messagesOf(s, bob)).isOne();
    }

    @Test
    @DisplayName("CHAT-07: 질문과 단어가 전혀 겹치지 않는 자료 3개도 모두 자료로 넘어간다 (유사도 하한 없음)")
    void noSimilarityFloor() throws Exception {
        String[] contents = {"사과 바나나 포도", "기차 버스 택시", "연필 지우개 공책"};
        for (int i = 0; i < contents.length; i++) {
            long item = uploadOne(s, null, "f" + i + ".txt", contents[i].getBytes());
            jdbcTemplate.update("DELETE FROM embedding_job WHERE drive_item_id = ?", item);
            insertDoneJobOfItem(s, item);
            insertFileChunk(s, item, 0, contents[i]);
        }

        askOk("우주 망원경 관측");

        assertThat(chatModel.lastUser()).contains(contents);
    }

    @Test
    @DisplayName("CHAT-08: 청크 20개 중 자료로 넘어간 것은 정확히 8개(top-k)이고 거리 순이다")
    void topKInDistanceOrder() throws Exception {
        long item = uploadOne(s, null, "many.txt", "여러 조각".getBytes());
        insertDoneJobOfItem(s, item);
        // 조각 i = "열쇠" + 표식 + 채움 단어 i개 → 질문 "열쇠"와의 거리가 i가 클수록 멀다
        for (int i = 19; i >= 0; i--) {
            StringBuilder content = new StringBuilder("열쇠 " + marker(i));
            for (int j = 0; j < i; j++) {
                content.append(" 채움").append(i).append('x').append(j);
            }
            insertFileChunk(s, item, i, content.toString());
        }

        askOk("열쇠");

        String user = chatModel.lastUser();
        List<Integer> positions = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            int at = user.indexOf(marker(i));
            if (i < 8) {
                assertThat(at).as("가까운 조각 %d", i).isPositive();
                positions.add(at);
            } else {
                assertThat(at).as("먼 조각 %d", i).isEqualTo(-1);
            }
        }
        assertThat(positions).as("거리 순").isSorted();
    }

    @Test
    @DisplayName("CHAT-09: 휴지통에 있는 파일(휴지통으로 간 폴더 안 파일 포함)의 청크는 가장 가까워도 자료와 출처에서 빠진다")
    void trashedExcluded() throws Exception {
        long folderD = folder(null, "D");
        long trashed = uploadOne(s, null, "trashed.txt", "열쇠 열쇠 휴지통표식".getBytes());
        long inTrashedFolder = uploadOne(s, folderD, "inner.txt", "열쇠 열쇠 폴더표식".getBytes());
        long live = uploadOne(s, null, "live.txt", "열쇠 살아있는표식 기타 단어".getBytes());
        drain();
        trash(trashed);
        trash(folderD);

        String body = askOk("열쇠");

        assertThat(chatModel.lastAll()).contains("살아있는표식").doesNotContain("휴지통표식", "폴더표식");
        List<Number> itemIds = read(body, "$.sources[?(@.type == 'FILE')].itemId");
        assertThat(itemIds.stream().map(Number::longValue).toList())
                .contains(live).doesNotContain(trashed, inTrashedFolder);
    }

    @Test
    @DisplayName("CHAT-10: 최근이 아닌 고정 문서의 청크가 남아 있어도(정리 전) 자료에서 빠진다")
    void olderFrozenExcluded() throws Exception {
        DocumentJson older = draftWithNote("옛날 메모", "열쇠 옛날고정표식");
        long olderId = freezeCompleted(s);
        DocumentJson latest = draftWithNote("최근 메모", "열쇠 최근고정표식");
        long latestId = freezeCompleted(s);
        String olderModule = older.id(older.size() - 1);
        String latestModule = latest.id(latest.size() - 1);
        insertDocumentChunk(s, olderId, olderModule, 0, "[자유 기록] 옛날 메모\n내용: 열쇠 옛날고정표식");
        insertDocumentChunk(s, latestId, latestModule, 0, "[자유 기록] 최근 메모\n내용: 열쇠 최근고정표식");

        String body = askOk("열쇠");

        assertThat(chatModel.lastAll()).contains("최근고정표식").doesNotContain("옛날고정표식");
        List<Number> documentIds = read(body, "$.sources[?(@.type == 'DOCUMENT')].documentId");
        assertThat(documentIds.stream().map(Number::longValue).toList()).doesNotContain(olderId);
    }

    private static String marker(int i) {
        return String.format("표식%02d", i);
    }
}

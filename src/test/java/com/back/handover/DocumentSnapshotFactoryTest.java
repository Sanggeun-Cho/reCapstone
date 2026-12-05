package com.back.handover;

import static org.assertj.core.api.Assertions.assertThat;

import com.back.handover.application.DocumentSnapshotFactory;
import com.back.support.HandoverDocumentTestSupport;
import com.jayway.jsonpath.JsonPath;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.json.JsonMapper;

/**
 * 스냅샷 생성 (이슈 #16 "스냅샷 형식"). 작성 중 문서: 정기 업무(modules[1])에 f1과 폴더 F 첨부, memo.txt 제외.
 */
class DocumentSnapshotFactoryTest extends HandoverDocumentTestSupport {

    @Autowired
    private DocumentSnapshotFactory snapshotFactory;

    @Autowired
    private JsonMapper jsonMapper;

    private long memo;
    private long documentId;

    @BeforeEach
    void setUpDocument() throws Exception {
        driveFixture();
        memo = uploadOne(null, "memo.txt", "memo");
        saveOk(blankDocument().title("정산 인수인계서").set(1, "name", "월 매출 정산 보고")
                .attach(1, f1).attach(1, folderF).exclude(memo, "개인 메모"));
        documentId = draftId(s);
    }

    private String snapshot() {
        return jsonMapper.writeValueAsString(as(bob, () -> snapshotFactory.create(documentId)));
    }

    @Test
    @DisplayName("SNAP-01: 스냅샷은 이슈의 스냅샷 형식과 같다. schemaVersion, capturedAt(시계 기준), 경로는 최상위부터")
    void format() {
        String json = snapshot();

        assertThat(JsonPath.<Integer>read(json, "$.schemaVersion")).isEqualTo(1);
        assertThat(JsonPath.<String>read(json, "$.title")).isEqualTo("정산 인수인계서");
        assertThat(Instant.parse(JsonPath.read(json, "$.capturedAt"))).isEqualTo(clock.instant());
        assertThat(JsonPath.<List<String>>read(json, "$.modules[*].type")).hasSize(7);
        assertThat(JsonPath.<String>read(json, "$.modules[1].data.name")).isEqualTo("월 매출 정산 보고");

        Map<String, Object> file = JsonPath.read(json, "$.modules[1].attachments[0]");
        assertThat(file).containsEntry("kind", "FILE").containsEntry("name", "f1.txt").containsEntry("path", "/f1.txt")
                .containsEntry("size", 3).containsEntry("contentType", item(f1).getContentType());
        assertThat(((Number) file.get("itemId")).longValue()).isEqualTo(f1);

        Map<String, Object> folder = JsonPath.read(json, "$.modules[1].attachments[1]");
        assertThat(folder).containsEntry("kind", "FOLDER").containsEntry("name", "F").containsEntry("path", "/F");
        assertThat(JsonPath.<List<String>>read(folder, "$.files[*].path"))
                .containsExactly("/F/f2.txt", "/F/sub/f3.txt");
        assertThat(JsonPath.<List<Integer>>read(folder, "$.files[*].size")).containsExactly(3, 5);

        Map<String, Object> exclusion = JsonPath.read(json, "$.exclusions[0]");
        assertThat(exclusion).containsEntry("name", "memo.txt").containsEntry("path", "/memo.txt")
                .containsEntry("size", 4).containsEntry("reason", "개인 메모");
        assertThat(JsonPath.<String>read(exclusion, "$.markedBy.name")).isEqualTo("밥");
        assertThat(((Number) JsonPath.read(exclusion, "$.markedBy.id")).longValue()).isEqualTo(bob);
        assertThat(Instant.parse(JsonPath.read(exclusion, "$.markedAt"))).isEqualTo(clock.instant());
    }

    @Test
    @DisplayName("SNAP-02: 같은 문서로 두 번 만들면 내용이 같다 (모듈·첨부 순서 고정)")
    void deterministic() {
        assertThat(snapshot()).isEqualTo(snapshot());
    }
}

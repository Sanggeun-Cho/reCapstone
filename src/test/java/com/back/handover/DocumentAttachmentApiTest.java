package com.back.handover;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.back.support.DocumentJson;
import com.back.support.HandoverDocumentTestSupport;
import com.jayway.jsonpath.JsonPath;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 첨부 (정책 9.3 제1항·제2항·제5항). m1은 modules[1], m2는 modules[2]다. */
class DocumentAttachmentApiTest extends HandoverDocumentTestSupport {

    private DocumentJson doc;

    @BeforeEach
    void setUpDocument() throws Exception {
        driveFixture();
        doc = blankDocument();
    }

    @Test
    @DisplayName("ATT-01: f1을 m1, m2에 첨부하면 둘 다 저장되고 조회에 이름·경로·kind=FILE이 나온다")
    void attachToTwoModules() throws Exception {
        saveOk(doc.attach(1, f1).attach(2, f1));

        String body = currentBody(BOB, s);
        for (int module : List.of(1, 2)) {
            String attachment = "$.modules[" + module + "].attachments[0]";
            assertThat(JsonPath.<Integer>read(body, attachment + ".itemId").longValue()).isEqualTo(f1);
            assertThat(JsonPath.<String>read(body, attachment + ".name")).isEqualTo("f1.txt");
            assertThat(JsonPath.<String>read(body, attachment + ".path")).isEqualTo("/f1.txt");
            assertThat(JsonPath.<String>read(body, attachment + ".kind")).isEqualTo("FILE");
            assertThat(JsonPath.<Boolean>read(body, attachment + ".trashed")).isFalse();
        }
    }

    @Test
    @DisplayName("ATT-02: 폴더 F를 m1에 첨부하면 f2, f3(하위 포함)은 누락이 아니다")
    void folderCoversDescendants() throws Exception {
        saveOk(doc.attach(1, folderF));

        assertThat(unexplained(s)).containsExactly(f1);
    }

    @Test
    @DisplayName("ATT-03: F를 첨부한 뒤 F에 올린 f4도 누락이 아니다")
    void laterUploadIsCovered() throws Exception {
        saveOk(doc.attach(1, folderF));

        long f4 = uploadOne(folderF, "f4.txt", "four");

        assertThat(unexplained(s)).doesNotContain(f4).containsExactly(f1);
    }

    @Test
    @DisplayName("ATT-04: F를 첨부한 뒤 f2를 최상위로 옮기면 f2는 누락이다")
    void movedOutIsUnexplained() throws Exception {
        saveOk(doc.attach(1, folderF));

        move(f2, null);

        assertThat(unexplained(s)).containsExactlyInAnyOrder(f1, f2);
    }

    @Test
    @DisplayName("ATT-05: F/sub만 첨부하면 f3만 누락이 아니고 f2는 누락이다")
    void subfolderOnly() throws Exception {
        saveOk(doc.attach(1, folderSub));

        assertThat(unexplained(s)).containsExactlyInAnyOrder(f1, f2);
    }

    @Test
    @DisplayName("ATT-06: 다른 스페이스의 항목이나 없는 id를 첨부하면 404 ITEM_NOT_FOUND, 변화 없음")
    void foreignItem() throws Exception {
        long other = otherSpaceOfBob();
        long foreign = uploadOne(other, null, "x.txt", "x".getBytes());

        for (long itemId : List.of(foreign, 999_999L)) {
            save(BOB, s, doc.copy().attach(1, itemId)).andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("ITEM_NOT_FOUND"));
        }
        assertThat(currentDocument().json()).isEqualTo(doc.json());
    }

    @Test
    @DisplayName("ATT-07: 연결되지 않은 휴지통 항목 f1을 첨부하면 400 ITEM_IN_TRASH")
    void trashedItem() throws Exception {
        trash(f1);

        save(BOB, s, doc.attach(1, f1)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ITEM_IN_TRASH"));
    }

    @Test
    @DisplayName("ATT-08: 첨부한 f1을 휴지통에 넣으면 trashed=true, 같은 본문을 다시 저장해도 200(연결 유지), 복구하면 trashed=false")
    void attachedThenTrashed() throws Exception {
        saveOk(doc.attach(1, f1));

        trash(f1);
        assertThat(JsonPath.<Boolean>read(currentBody(BOB, s), "$.modules[1].attachments[0].trashed")).isTrue();

        DocumentJson resaved = saveOk(currentDocument());
        assertThat(resaved.json()).contains(String.valueOf(f1));
        assertThat(attachmentRows(draftId(s))).isEqualTo(1);

        restore(f1);
        assertThat(JsonPath.<Boolean>read(currentBody(BOB, s), "$.modules[1].attachments[0].trashed")).isFalse();
    }

    @Test
    @DisplayName("ATT-09: 첨부한 f1을 영구 삭제하면 연결 행이 사라지고 조회에도 없다. 문서 version은 그대로")
    void purgedItemDropsAttachment() throws Exception {
        long version = saveOk(doc.attach(1, f1)).version();

        trash(f1);
        purge(f1);

        String body = currentBody(BOB, s);
        assertThat(attachmentRows(draftId(s))).isZero();
        assertThat(JsonPath.<List<Object>>read(body, "$.modules[1].attachments")).isEmpty();
        assertThat(JsonPath.<Integer>read(body, "$.version").longValue()).isEqualTo(version);
    }

    @Test
    @DisplayName("ATT-10: 같은 모듈에 f1을 두 번 보내면 한 번만 저장된다")
    void duplicateAttachment() throws Exception {
        DocumentJson saved = saveOk(doc.attach(1, f1).attach(1, f1));

        assertThat(attachmentRows(draftId(s))).isEqualTo(1);
        assertThat(JsonPath.<List<Object>>read(currentBody(BOB, s), "$.modules[1].attachments")).hasSize(1);
        assertThat(saved.json()).isEqualTo(currentDocument().json());
    }

    @Test
    @DisplayName("ATT-11: 첨부한 f1을 REPLACE로 덮어써도 첨부가 유지된다(같은 id)")
    void replacedFileStaysAttached() throws Exception {
        saveOk(doc.attach(1, f1));

        upload(BOB, s, List.of(file("f1.txt", "new content")), "onConflict=REPLACE").andExpect(status().isCreated());

        String body = currentBody(BOB, s);
        assertThat(JsonPath.<Integer>read(body, "$.modules[1].attachments[0].itemId").longValue()).isEqualTo(f1);
        assertThat(JsonPath.<Boolean>read(body, "$.modules[1].attachments[0].trashed")).isFalse();
    }
}

package com.back.handover;

import static org.assertj.core.api.Assertions.assertThat;

import com.back.handover.api.HandoverDocumentDto;
import com.back.handover.application.HandoverDocumentService;
import com.back.handover.event.HandoverDocumentChanged;
import com.back.handover.event.HandoverDocumentFrozen;
import com.back.support.AfterCommitEvents;
import com.back.support.DocumentJson;
import com.back.support.HandoverDocumentTestSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** 커밋 후 이벤트 (S6 임베딩이 구독한다). */
class HandoverDocumentEventTest extends HandoverDocumentTestSupport {

    @Autowired
    private AfterCommitEvents afterCommit;

    @Autowired
    private HandoverDocumentService documentService;

    @BeforeEach
    void resetEvents() {
        afterCommit.reset();
    }

    @Test
    @DisplayName("EVT-01: 생성·저장·불러오기가 커밋되면 HandoverDocumentChanged가 1회씩, 롤백되면 0회")
    void changed() throws Exception {
        DocumentJson doc = blankDocument();
        assertThat(afterCommit.of(HandoverDocumentChanged.class)).hasSize(1);

        doc = saveOk(doc.set(0, "summary", "개요"));
        assertThat(afterCommit.of(HandoverDocumentChanged.class)).hasSize(2);

        post(importUrl(s), BOB, "{\"version\":" + doc.version() + ",\"source\":\"BLANK\",\"confirmDeletedModuleIds\":[\""
                + doc.id(0) + "\"]}").andReturn();
        assertThat(afterCommit.of(HandoverDocumentChanged.class)).hasSize(3)
                .allSatisfy(event -> assertThat(event.spaceId()).isEqualTo(s));

        DocumentJson latest = currentDocument().set(0, "summary", "롤백될 저장");
        HandoverDocumentDto.SaveReq req = DocumentJson.JSON.readValue(latest.json(), HandoverDocumentDto.SaveReq.class);
        as(bob, () -> transactionTemplate.execute(status -> {
            documentService.save(bob, s, req);
            status.setRollbackOnly();
            return null;
        }));
        assertThat(afterCommit.of(HandoverDocumentChanged.class)).hasSize(3);
    }

    @Test
    @DisplayName("EVT-02: 고정이 커밋되면 HandoverDocumentFrozen이 1회")
    void frozen() throws Exception {
        blankDocument();
        long documentId = draftId(s);

        forceReassign(s, carol);

        assertThat(afterCommit.of(HandoverDocumentFrozen.class)).singleElement()
                .isEqualTo(new HandoverDocumentFrozen(s, documentId));
    }
}

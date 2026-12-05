package com.back.handover;

import static org.assertj.core.api.Assertions.assertThat;

import com.back.support.DocumentJson;
import com.back.support.HandoverDocumentTestSupport;
import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;

/** 동시 저장과 동시 생성. */
class HandoverDocumentConcurrencyTest extends HandoverDocumentTestSupport {

    private final ExecutorService executor = Executors.newFixedThreadPool(2);

    @AfterEach
    void stopExecutor() {
        executor.shutdownNow();
    }

    private Future<MockHttpServletResponse> async(CyclicBarrier start, ThrowingCall call) {
        return executor.submit(() -> {
            start.await(10, TimeUnit.SECONDS);
            return call.run();
        });
    }

    @FunctionalInterface
    private interface ThrowingCall {
        MockHttpServletResponse run() throws Exception;
    }

    @Test
    @DisplayName("CONC-01: 같은 version으로 두 저장이 동시에 오면 하나는 200, 하나는 409. 첨부·제외가 섞이지 않는다")
    void concurrentSaves() throws Exception {
        driveFixture();
        DocumentJson doc = blankDocument();
        DocumentJson first = doc.copy().title("A").attach(1, f1).exclude(f2, "A의 제외");
        DocumentJson second = doc.copy().title("B").attach(1, f3).exclude(f1, "B의 제외");
        session(BOB);
        CyclicBarrier start = new CyclicBarrier(2);

        Future<MockHttpServletResponse> a = async(start, () -> save(BOB, s, first).andReturn().getResponse());
        Future<MockHttpServletResponse> b = async(start, () -> save(BOB, s, second).andReturn().getResponse());

        assertThat(List.of(a.get(30, TimeUnit.SECONDS).getStatus(), b.get(30, TimeUnit.SECONDS).getStatus()))
                .containsExactlyInAnyOrder(200, 409);
        String body = currentBody(BOB, s);
        List<Number> attached = JsonPath.read(body, "$.modules[1].attachments[*].itemId");
        List<Number> excluded = JsonPath.read(body, "$.exclusions[*].itemId");
        if (JsonPath.<String>read(body, "$.title").equals("A")) {
            assertThat(attached).extracting(Number::longValue).containsExactly(f1);
            assertThat(excluded).extracting(Number::longValue).containsExactly(f2);
        } else {
            assertThat(attached).extracting(Number::longValue).containsExactly(f3);
            assertThat(excluded).extracting(Number::longValue).containsExactly(f1);
        }
    }

    @Test
    @DisplayName("CONC-02: 두 생성이 동시에 오면 하나는 201, 하나는 409이고 작성 중 문서는 1건이다")
    void concurrentCreates() throws Exception {
        session(BOB);
        CyclicBarrier start = new CyclicBarrier(2);

        Future<MockHttpServletResponse> a = async(start, () -> createBlank(BOB, s).andReturn().getResponse());
        Future<MockHttpServletResponse> b = async(start, () -> createBlank(BOB, s).andReturn().getResponse());

        assertThat(List.of(a.get(30, TimeUnit.SECONDS).getStatus(), b.get(30, TimeUnit.SECONDS).getStatus()))
                .containsExactlyInAnyOrder(201, 409);
        assertThat(count("SELECT count(*) FROM handover_document WHERE space_id = ? AND status = 'DRAFT'", s))
                .isEqualTo(1);
    }
}

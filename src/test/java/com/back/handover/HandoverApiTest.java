package com.back.handover;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.back.support.HandoverTestSupport;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 인계 시작 API의 입력과 권한 (정책 5.1, 4.3 제5항). */
class HandoverApiTest extends HandoverTestSupport {

    @Test
    @DisplayName("HO-03: 인수자로 bob 자신의 이메일이면 400 INVALID_INPUT \"본인 스스로에게 인계할 수 없습니다.\"")
    void selfReceiver() throws Exception {
        readyDocument();

        start(BOB, s, BOB).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.detail").value("본인 스스로에게 인계할 수 없습니다."));
        assertThat(handoverRows(s)).isZero();
    }

    @Test
    @DisplayName("HO-04 / HO-04a: G 멤버가 아닌 mallory와 가입하지 않은 이메일은 같은 400 NOT_GROUP_MEMBER 응답 본문 (가입 여부가 드러나지 않음)")
    void receiverNotMember() throws Exception {
        readyDocument();

        String outsider = start(BOB, s, MALLORY).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("NOT_GROUP_MEMBER"))
                .andReturn().getResponse().getContentAsString();
        String unknown = start(BOB, s, "nobody@example.com").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("NOT_GROUP_MEMBER"))
                .andReturn().getResponse().getContentAsString();

        assertThat(withoutInstance(unknown)).isEqualTo(withoutInstance(outsider));
        assertThat(handoverRows(s)).isZero();
    }

    @Test
    @DisplayName("HO-04b: receiverEmail 없음 / 빈 값 / 이메일 형식 아님은 400 INVALID_INPUT")
    void invalidEmail() throws Exception {
        readyDocument();

        start(BOB, s, null).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        start(BOB, s, "").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        start(BOB, s, "not-an-email").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        assertThat(handoverRows(s)).isZero();
    }

    @Test
    @DisplayName("HO-08a: alice(OWNER, 담당자 아님)가 시작하면 403 ACCESS_DENIED")
    void ownerCannotStart() throws Exception {
        readyDocument();

        start(ALICE, s, CAROL).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
    }

    @Test
    @DisplayName("HO-08b: dave / mallory / carol(인계 전이라 S를 볼 수 없음)이 시작하면 404, 비로그인은 401")
    void cannotSeeSpace() throws Exception {
        readyDocument();

        start(DAVE, s, CAROL).andExpect(status().isNotFound());
        start(MALLORY, s, CAROL).andExpect(status().isNotFound());
        start(CAROL, s, DAVE).andExpect(status().isNotFound());
        start(ANON, s, CAROL).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("HO-08c: 담당자가 없는 스페이스에서 alice가 시작하면 403")
    void noAssignee() throws Exception {
        start(ALICE, s2, CAROL).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
    }

    /** 요청마다 다른 값(instance, requestId)을 빼고 비교한다. */
    private static String withoutInstance(String body) {
        return body.replaceAll("\"instance\":\"[^\"]*\"", "").replaceAll("\"requestId\":\"[^\"]*\"", "");
    }
}

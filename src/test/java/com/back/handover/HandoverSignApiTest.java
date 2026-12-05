package com.back.handover;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.back.support.HandoverTestSupport;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 서명 API의 권한, 본인 재확인, 상세 형식 (정책 5.3, 7.5, 4.3 제5항). */
class HandoverSignApiTest extends HandoverTestSupport {

    @Test
    @DisplayName("HO-14: mallory / dave가 서명하면 404, 비로그인은 401")
    void outsidersCannotSign() throws Exception {
        long id = startByBob();

        sign(MALLORY, id).andExpect(status().isNotFound());
        sign(DAVE, id).andExpect(status().isNotFound());
        sign(ANON, id).andExpect(status().isUnauthorized());
        assertThat(stateOf(id)).isEqualTo("ASSIGNOR_TURN");
    }

    @Test
    @DisplayName("HO-18: 진행 중 인계를 alice / bob / carol이 조회하면 200, 상세 형식. dave / mallory는 404 (권한 검사가 조회보다 먼저)")
    void detail() throws Exception {
        long id = startByBob();
        signOk(BOB, id);

        for (String email : new String[] {ALICE, BOB, CAROL}) {
            get(handoverUrl(id), email).andExpect(status().isOk())
                    .andExpect(jsonPath("$.id").value(id))
                    .andExpect(jsonPath("$.spaceId").value(s))
                    .andExpect(jsonPath("$.status").value("RECEIVER_TURN"))
                    .andExpect(jsonPath("$.assignor.id").value(bob))
                    .andExpect(jsonPath("$.assignor.name").value("밥"))
                    .andExpect(jsonPath("$.receiver.id").value(carol))
                    .andExpect(jsonPath("$.receiver.name").value("캐럴"))
                    .andExpect(jsonPath("$.currentSigner.id").value(carol))
                    .andExpect(jsonPath("$.startedAt").exists())
                    .andExpect(jsonPath("$.expiresAt").exists())
                    .andExpect(jsonPath("$.endedAt").doesNotExist())
                    .andExpect(jsonPath("$.signatures.length()").value(1))
                    .andExpect(jsonPath("$.signatures[0].step").value("ASSIGNOR"))
                    .andExpect(jsonPath("$.signatures[0].signer.id").value(bob))
                    .andExpect(jsonPath("$.signatures[0].signedAt").exists())
                    .andExpect(jsonPath("$.cancellation").doesNotExist())
                    .andExpect(jsonPath("$.snapshot.schemaVersion").value(1))
                    .andExpect(jsonPath("$.snapshot.modules").isArray());
        }
        get(handoverUrl(id), DAVE).andExpect(status().isNotFound());
        get(handoverUrl(id), MALLORY).andExpect(status().isNotFound());
        get(handoverUrl(id), ANON).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("HO-19a: bob이 2단계 인증을 켰으면 TOTP 없이·틀린 값으로 서명하면 400 REAUTH_FAILED(상태 변화 없음), 올바른 TOTP면 성공")
    void signWithTotp() throws Exception {
        long id = startByBob();
        TwoFactor twoFactor = enableTwoFactor(session(BOB));

        post(signatures(id), BOB, body(REAUTH)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("REAUTH_FAILED"));
        post(signatures(id), BOB, body("\"reauth\":{\"code\":\"000000\"}")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("REAUTH_FAILED"));
        assertThat(stateOf(id)).isEqualTo("ASSIGNOR_TURN");

        post(signatures(id), BOB, body("\"reauth\":{\"code\":\"" + nextCode(twoFactor.secret()) + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RECEIVER_TURN"));
    }

    @Test
    @DisplayName("HO-19b: RECEIVER_TURN에서 2단계 인증을 끈 carol은 비밀번호 없이 서명하면 400 REAUTH_FAILED, 비밀번호로 서명하면 성공")
    void signWithPassword() throws Exception {
        long id = startByBob();
        signOk(BOB, id);

        post(signatures(id), CAROL, body("\"reauth\":{}")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("REAUTH_FAILED"));
        post(signatures(id), CAROL, "{}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("REAUTH_FAILED"));
        assertThat(stateOf(id)).isEqualTo("RECEIVER_TURN");

        sign(CAROL, id).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("ADMIN_TURN"));
    }

    @Test
    @DisplayName("HO-27c: ADMIN_TURN에서 양도로 OWNER가 dave가 되면 상세의 currentSigner는 dave")
    void currentSignerIsCurrentOwner() throws Exception {
        long id = toAdminTurn();

        post("/api/v1/groups/" + g + "/owner-transfer", ALICE, body("\"userId\":" + dave + "," + REAUTH))
                .andExpect(status().isOk());

        get(handoverUrl(id), DAVE).andExpect(status().isOk())
                .andExpect(jsonPath("$.currentSigner.id").value(dave))
                .andExpect(jsonPath("$.currentSigner.name").value("데이브"));
    }
}

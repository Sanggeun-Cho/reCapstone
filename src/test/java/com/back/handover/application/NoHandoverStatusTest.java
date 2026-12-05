package com.back.handover.application;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class NoHandoverStatusTest {

    private final NoHandoverStatus handoverStatus = new NoHandoverStatus();

    @Test
    @DisplayName("USER-05 (WD-05): 인계 절차가 생기기 전에는 누구도 진행 중인 인계의 당사자가 아니다")
    void nobodyIsParty() {
        assertThat(handoverStatus.isPartyAnywhere(1L)).isFalse();
    }
}

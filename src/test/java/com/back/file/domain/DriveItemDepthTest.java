package com.back.file.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * FILE-44: 폴더 깊이 제한 규칙 (정책 8.3 제4항). 폴더 생성, 이동, 복구가 같은 규칙을 쓴다.
 * {@code depth}는 폴더가 놓일 깊이(최상위 1), {@code height}는 그 폴더 아래 가장 깊은 폴더가 몇 단계 아래인지(하위 없으면 0).
 */
class DriveItemDepthTest {

    @Test
    @DisplayName("FILE-44: 깊이 + 높이가 10 이하면 들어간다 (경계값 10 / 11)")
    void boundary() {
        assertThat(DriveItem.fitsDepthLimit(10, 0)).isTrue();
        assertThat(DriveItem.fitsDepthLimit(11, 0)).isFalse();
    }

    @Test
    @DisplayName("FILE-44b: 하위 폴더가 있으면 높이만큼 더 센다 (9+1은 들어가고 9+2는 넘친다)")
    void withHeight() {
        assertThat(DriveItem.fitsDepthLimit(9, 1)).isTrue();
        assertThat(DriveItem.fitsDepthLimit(9, 2)).isFalse();
        assertThat(DriveItem.fitsDepthLimit(1, 9)).isTrue();
        assertThat(DriveItem.fitsDepthLimit(1, 10)).isFalse();
    }
}

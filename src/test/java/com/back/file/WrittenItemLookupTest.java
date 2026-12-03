package com.back.file;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.back.common.error.BusinessException;
import com.back.common.error.ErrorCode;
import com.back.file.application.FileQueryService;
import com.back.support.FileTestSupport;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * FILE-42d: 쓰기 응답용 항목 조회({@code written})는 요청한 스페이스의 항목만 돌려준다.
 * 쓰기 응답은 항목 id만으로 다시 읽으므로, 스페이스를 조건에 넣지 않으면 다른 스페이스의 항목이 나갈 수 있다.
 */
class WrittenItemLookupTest extends FileTestSupport {

    @Autowired
    FileQueryService fileQueryService;

    @Test
    @DisplayName("FILE-42d: 같은 스페이스의 항목은 돌려준다")
    void sameSpace() {
        long folder = folder(null, "P");

        assertThat(fileQueryService.written(bob, s, folder).name()).isEqualTo("P");
    }

    @Test
    @DisplayName("FILE-42d: 다른 스페이스의 항목 id는 404로 거부한다")
    void otherSpace() {
        assign(alice, s2, bob);
        long other = as(bob, () -> fileService.createFolder(bob, s2,
                new com.back.file.api.FileDto.FolderReq(null, "Other")));

        assertThatThrownBy(() -> fileQueryService.written(bob, s, other))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.NOT_FOUND));
    }
}

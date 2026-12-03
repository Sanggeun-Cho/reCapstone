package com.back.file;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.back.file.api.FileDto;
import com.back.support.FileTestSupport;
import com.back.support.QueryCounter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * FILE-42: 쓰기 API의 응답을 만들 때 다시 조회하는 양. 폴더 생성·이름 변경·이동은 쓰기를 끝낸 뒤 응답용 항목을 읽는다.
 * 이때는 권한 확인(2회)과 항목 조회(1회)만 하고, 방금 쓰기에서 확인한 휴지통 여부(재귀 쿼리)와 쓰지 않는 상위 경로 쿼리는 다시 돌리지 않는다.
 * <p>
 * 측정: 같은 쓰기를 서비스로 직접 호출했을 때의 SQL 수와 API로 호출했을 때의 SQL 수의 차이가 응답 조립(와 요청 처리 공통)에 든 SQL이다.
 */
class WriteResponseQueryCountApiTest extends FileTestSupport {

    /** 응답 조립에 허용하는 SQL 수: 권한 확인(스페이스·그룹 조회 2회) + 항목 조회 1회. 지금은 6회(권한 2 + 항목 확인 2 + 재귀 확인 + 경로) */
    private static final int ALLOWED_EXTRA = 3;

    @Autowired
    QueryCounter queryCounter;

    private int viaService(Runnable write) {
        queryCounter.reset();
        write.run();
        return queryCounter.count();
    }

    private int viaApi(Measured request) throws Exception {
        queryCounter.reset();
        request.run();
        return queryCounter.count();
    }

    @FunctionalInterface
    private interface Measured {
        void run() throws Exception;
    }

    @Test
    @DisplayName("FILE-42: 폴더 생성 API의 응답 조립은 서비스 호출보다 SQL을 3회 넘게 더 쓰지 않는다")
    void createFolder() throws Exception {
        long parent = folder(null, "P");
        get(items(s), BOB).andExpect(status().isOk()); // 로그인 등 초기화를 측정에서 뺀다

        int service = viaService(() -> as(bob, () -> fileService.createFolder(bob, s, new FileDto.FolderReq(parent, "S"))));
        int api = viaApi(() -> post("/api/v1/spaces/" + s + "/folders", BOB,
                body("\"parentId\":" + parent + ",\"name\":\"A\"")).andExpect(status().isCreated()));

        assertThat(api - service).as("서비스 %d회, API %d회", service, api).isLessThanOrEqualTo(ALLOWED_EXTRA);
    }

    @Test
    @DisplayName("FILE-42b: 이름 변경 API의 응답 조립은 서비스 호출보다 SQL을 3회 넘게 더 쓰지 않는다")
    void rename() throws Exception {
        long deep = folderChain(null, 5, "d");
        long other = folder(null, "O");
        get(items(s), BOB).andExpect(status().isOk());

        int service = viaService(() -> as(bob, () -> fileService.rename(bob, s, other, new FileDto.RenameReq("O2"))));
        int api = viaApi(() -> patch("/api/v1/spaces/" + s + "/items/" + deep, BOB, body("\"name\":\"renamed\""))
                .andExpect(status().isOk()));

        assertThat(api - service).as("서비스 %d회, API %d회", service, api).isLessThanOrEqualTo(ALLOWED_EXTRA);
    }

    @Test
    @DisplayName("FILE-42c: 이동 API의 응답 조립은 서비스 호출보다 SQL을 3회 넘게 더 쓰지 않는다")
    void move() throws Exception {
        long target = folder(null, "T");
        long a = uploadOne(null, "a.txt", "x");
        long b = uploadOne(null, "b.txt", "y");
        get(items(s), BOB).andExpect(status().isOk());

        int service = viaService(() -> as(bob, () -> fileService.move(bob, s, a, new FileDto.MoveReq(target))));
        int api = viaApi(() -> post("/api/v1/spaces/" + s + "/items/" + b + "/move", BOB,
                body("\"targetFolderId\":" + target)).andExpect(status().isOk()));

        assertThat(api - service).as("서비스 %d회, API %d회", service, api).isLessThanOrEqualTo(ALLOWED_EXTRA);
    }
}

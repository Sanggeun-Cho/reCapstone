package com.back.file;

import static org.assertj.core.api.Assertions.assertThat;

import com.back.support.FileTestSupport;
import com.jayway.jsonpath.JsonPath;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

/**
 * 크기 제한을 실제 서블릿 컨테이너와 HTTP multipart로 검증한다 (MockMvc는 서블릿 한도를 거치지 않는다).
 * 500MB를 보낼 수 없으므로 정책값과 서블릿 한도를 같은 비율로 줄인다.
 * 운영 값: 정책 파일 200MB·요청 500MB, 서블릿 파일 210MB·요청 510MB (application.yaml).
 * 여기서는 정책 파일 200KB·요청 500KB, 서블릿 파일 210KB·요청 510KB.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "app.storage.max-file-size=200KB",
        "app.storage.max-request-size=500KB",
        "spring.servlet.multipart.max-file-size=210KB",
        "spring.servlet.multipart.max-request-size=510KB"
})
class UploadLimitHttpTest extends FileTestSupport {

    private static final int KB = 1024;
    private static final HttpClient CLIENT = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();
    private static final String BOUNDARY = "----limit-test-boundary";

    @LocalServerPort
    int port;

    @Test
    @DisplayName("NFR-01d: 파일 합계가 정확히 요청 한도이면 201 (multipart 경계·헤더는 세지 않는다)")
    void exactlyAtRequestLimit() throws Exception {
        HttpResponse<String> response = send(BOB, s, 200 * KB, 200 * KB, 100 * KB);

        assertThat(response.statusCode()).isEqualTo(201);
        assertThat(itemRepository.count()).isEqualTo(3);
    }

    @Test
    @DisplayName("NFR-01e: 파일 합계가 한도 +1바이트이면 413 FILE_TOO_LARGE, 저장 없음")
    void oneByteOverRequestLimit() throws Exception {
        HttpResponse<String> response = send(BOB, s, 200 * KB, 200 * KB, 100 * KB + 1);

        assertTooLarge(response);
        assertThat(itemRepository.count()).isZero();
        assertThat(objectCount(s)).isZero();
    }

    @Test
    @DisplayName("NFR-01f: 파일 1개가 한도 +1바이트이면 413 FILE_TOO_LARGE, 정확히 한도이면 201")
    void fileLimit() throws Exception {
        assertTooLarge(send(BOB, s, 200 * KB + 1));
        assertThat(itemRepository.count()).isZero();

        assertThat(send(BOB, s, 200 * KB).statusCode()).isEqualTo(201);
    }

    @Test
    @DisplayName("NFR-01g: 볼 수 없는 스페이스는 한도를 넘는 파일(서블릿 여유분 이내)도 404 (정책 4.3 제5항)")
    void permissionBeforeLimit() throws Exception {
        assertThat(send(MALLORY, s, 205 * KB).statusCode()).isEqualTo(404);
        assertThat(send(DAVE, s, 200 * KB + 1).statusCode()).isEqualTo(404);
        assertThat(itemRepository.count()).isZero();
    }

    @Test
    @DisplayName("NFR-01h: 서블릿 한도를 넘는 파일(215KB)은 담당자도 볼 수 없는 사용자도 413 FILE_TOO_LARGE, 저장 없음")
    void overServletLimit() throws Exception {
        assertTooLarge(send(BOB, s, 215 * KB));
        assertTooLarge(send(MALLORY, s, 215 * KB));
        assertThat(itemRepository.count()).isZero();
        assertThat(objectCount(s)).isZero();
    }

    private void assertTooLarge(HttpResponse<String> response) {
        assertThat(response.statusCode()).as(response.body()).isEqualTo(413);
        assertThat((String) JsonPath.read(response.body(), "$.code")).isEqualTo("FILE_TOO_LARGE");
        // 서블릿 단계에서 걸려도 프레임워크 기본 문구가 아니라 정책 문구가 나간다 (GlobalExceptionHandler의 명시 처리)
        assertThat((String) JsonPath.read(response.body(), "$.detail"))
                .isEqualTo("파일은 1개당 200MB, 한 번에 모두 합해 500MB까지 올릴 수 있습니다.");
    }

    /** 운영과 같은 쿠키 방식으로 CSRF 토큰을 발급받는다. */
    private String csrfToken(String sessionValue) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1/auth/csrf"))
                .header("User-Agent", CHROME_WINDOWS)
                .header("Cookie", "SESSION=" + sessionValue)
                .build();
        HttpResponse<String> response = CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
        return response.headers().allValues("Set-Cookie").stream()
                .filter(c -> c.startsWith("XSRF-TOKEN="))
                .map(c -> c.substring("XSRF-TOKEN=".length(), c.indexOf(';')))
                .findFirst().orElseThrow();
    }

    /** 크기마다 0으로 채운 파일 한 개씩을 multipart로 올린다. */
    private HttpResponse<String> send(String email, long spaceId, int... sizes) throws Exception {
        String sessionValue = session(email).getValue();
        // 로그인(MockMvc의 csrf())이 토큰 저장소를 테스트용으로 바꾸므로, 로그인 뒤에 실제 쿠키 저장소로 되돌린다
        useRealCsrfRepository();
        String csrf = csrfToken(sessionValue);
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        for (int i = 0; i < sizes.length; i++) {
            body.writeBytes(("--" + BOUNDARY + "\r\nContent-Disposition: form-data; name=\"files\"; filename=\"f" + i
                    + ".bin\"\r\nContent-Type: application/octet-stream\r\n\r\n").getBytes(StandardCharsets.UTF_8));
            body.writeBytes(new byte[sizes[i]]);
            body.writeBytes("\r\n".getBytes(StandardCharsets.UTF_8));
        }
        body.writeBytes(("--" + BOUNDARY + "--\r\n").getBytes(StandardCharsets.UTF_8));

        HttpRequest request = HttpRequest.newBuilder(
                        URI.create("http://localhost:" + port + "/api/v1/spaces/" + spaceId + "/files"))
                .header("Content-Type", "multipart/form-data; boundary=" + BOUNDARY)
                .header("User-Agent", CHROME_WINDOWS)
                .header("X-XSRF-TOKEN", csrf)
                .header("Cookie", List.of("SESSION=" + sessionValue, "XSRF-TOKEN=" + csrf).stream()
                        .reduce((a, b) -> a + "; " + b).orElseThrow())
                .POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray()))
                .build();
        return CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
    }
}

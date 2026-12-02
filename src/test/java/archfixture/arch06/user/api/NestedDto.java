package archfixture.arch06.user.api;

/** ARCH-06: 중첩 클래스 Req는 위반, 허용 목록의 Kind와 record Res는 통과 */
public final class NestedDto {

    private NestedDto() {
    }

    public static class Req {
    }

    public enum Kind {
        A
    }

    public record Res(String value) {
    }
}

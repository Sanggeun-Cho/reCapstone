package archfixture.arch08.user.api;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** ARCH-08 위반: 클래스 경로 없이 메서드 경로가 /api/v2 */
@RestController
public class MethodOnlyController {
    @GetMapping("/api/v2/users")
    public String list() {
        return "";
    }
}

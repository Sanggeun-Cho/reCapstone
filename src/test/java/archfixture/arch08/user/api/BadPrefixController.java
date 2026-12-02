package archfixture.arch08.user.api;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** ARCH-08 위반: 클래스 경로가 /api/v1이 아니다 */
@RestController
@RequestMapping("/users")
public class BadPrefixController {
}

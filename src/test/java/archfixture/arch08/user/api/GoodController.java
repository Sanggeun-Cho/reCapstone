package archfixture.arch08.user.api;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** ARCH-08 통과 */
@RestController
@RequestMapping("/api/v1/users")
public class GoodController {
    @GetMapping("/me")
    public String me() {
        return "";
    }
}

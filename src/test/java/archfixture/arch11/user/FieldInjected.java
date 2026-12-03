package archfixture.arch11.user;

import org.springframework.beans.factory.annotation.Autowired;

/** ARCH-11 위반: 필드 주입 */
public class FieldInjected {
    @Autowired
    private Object dependency;
}

package archfixture.arch07.user.domain;

import jakarta.persistence.Entity;

/** ARCH-07 위반: @SuperBuilder가 만드는 중첩 클래스 모양 */
@Entity
public class SuperBuilderEntity {
    static final class SuperBuilderEntityBuilderImpl {
    }
}

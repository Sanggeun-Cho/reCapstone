package archfixture.arch09.user.domain;

import jakarta.persistence.Entity;
import jakarta.persistence.OneToMany;
import java.util.List;

/** ARCH-09 통과: 허용 목록의 쌍(컬렉션은 타입 인자로 판정) */
@Entity
public class Parent {
    @OneToMany
    private List<Child> children;
}

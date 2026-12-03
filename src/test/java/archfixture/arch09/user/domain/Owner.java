package archfixture.arch09.user.domain;

import jakarta.persistence.Entity;
import jakarta.persistence.ManyToOne;

/** ARCH-09 위반: 허용 목록에 없는 연관관계 */
@Entity
public class Owner {
    @ManyToOne
    private Target target;
}

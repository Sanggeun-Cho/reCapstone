package archfixture.arch07.user.domain;

import jakarta.persistence.Entity;

/** ARCH-07 통과: 의도를 드러내는 메서드로 바꾼다 */
@Entity
public class CleanEntity {
    private String name;

    public void rename(String name) {
        this.name = name;
    }
}

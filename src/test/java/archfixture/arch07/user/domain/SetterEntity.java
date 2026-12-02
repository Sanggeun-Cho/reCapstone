package archfixture.arch07.user.domain;

import jakarta.persistence.Entity;

/** ARCH-07 위반: public setter */
@Entity
public class SetterEntity {
    private String name;

    public void setName(String name) {
        this.name = name;
    }
}

package archfixture.arch10.user.domain;

import archfixture.arch10.user.api.UserView;

/** ARCH-10 위반: domain이 api에 의존 */
public class LeakyEntity {
    UserView view() {
        return new UserView("x");
    }
}

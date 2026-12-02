package archfixture.arch03.user.api;

import archfixture.arch03.user.query.UserQueryMapper;

/** ARCH-03 위반: application 밖에서 query를 쓴다 */
public class UserQueryController {
    String read(UserQueryMapper mapper) {
        return mapper.find();
    }
}

package archfixture.arch03.user.application;

import archfixture.arch03.user.query.UserQueryMapper;

/** ARCH-03 위반: 이름에 Query가 없다 */
public class UserWriter {
    String read(UserQueryMapper mapper) {
        return mapper.find();
    }
}

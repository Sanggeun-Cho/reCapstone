package archfixture.arch03.user.application;

import archfixture.arch03.user.query.UserQueryMapper;
import org.springframework.transaction.annotation.Transactional;

/** ARCH-03 위반: query를 쓰면서 쓰기 트랜잭션 메서드가 있다 */
public class UserQueryWriter {
    @Transactional
    public String write(UserQueryMapper mapper) {
        return mapper.find();
    }
}

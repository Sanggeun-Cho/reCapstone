package archfixture.arch03.user.application;

import archfixture.arch03.user.query.UserQueryMapper;
import org.springframework.transaction.annotation.Transactional;

/** ARCH-03 위반: query를 쓰면서 클래스 수준 쓰기 트랜잭션이 있다 */
@Transactional
public class UserQueryClassTx {
    String read(UserQueryMapper mapper) {
        return mapper.find();
    }
}

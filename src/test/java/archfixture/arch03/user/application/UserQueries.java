package archfixture.arch03.user.application;

import archfixture.arch03.user.query.UserQueryMapper;
import org.springframework.transaction.annotation.Transactional;

/** ARCH-03 통과: 이름에 Queries, 읽기 전용 */
public class UserQueries {
    @Transactional(readOnly = true)
    public String read(UserQueryMapper mapper) {
        return mapper.find();
    }
}

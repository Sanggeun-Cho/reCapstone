package archfixture.arch04.user.application;

import org.springframework.stereotype.Service;

/** ARCH-04 위반: 이름과 다른 인터페이스 */
@Service
public class MismatchServiceImpl implements OtherService {
}

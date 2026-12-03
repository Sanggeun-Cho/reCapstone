package archfixture.arch05.user.application;

import org.springframework.transaction.annotation.Transactional;

/** ARCH-05 위반: 클래스 수준 트랜잭션이 readOnly가 아니다 */
@Transactional
public class WriteTxServiceImpl {
}

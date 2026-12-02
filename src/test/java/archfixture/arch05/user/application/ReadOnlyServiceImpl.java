package archfixture.arch05.user.application;

import org.springframework.transaction.annotation.Transactional;

/** ARCH-05 통과 */
@Transactional(readOnly = true)
public class ReadOnlyServiceImpl {
}

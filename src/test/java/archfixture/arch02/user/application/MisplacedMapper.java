package archfixture.arch02.user.application;

import org.apache.ibatis.annotations.Mapper;

/** ARCH-02 위반: query 밖의 매퍼 */
@Mapper
public interface MisplacedMapper {
}

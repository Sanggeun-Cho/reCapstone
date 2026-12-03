package archfixture.arch03.user.query;

import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface UserQueryMapper {
    String find();
}

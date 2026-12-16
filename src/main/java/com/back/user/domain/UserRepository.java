package com.back.user.domain;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface UserRepository extends JpaRepository<User, Long> {

    Optional<User> findByEmail(String email);

    boolean existsByRoleAndStatus(UserRole role, UserStatus status);

    /**
     * 운영자의 회원 대상 작업(정지·해제·2단계 인증 초기화)에서 행을 삭제 여부와 관계없이 잠가 탈퇴와 직렬화한다.
     * 네이티브 쿼리라 {@code @SQLRestriction}이 붙지 않는다. 탈퇴한 행인지는 호출자가 {@link User#isDeleted()}로 본다.
     */
    @Query(value = "SELECT * FROM users WHERE id = :id FOR UPDATE", nativeQuery = true)
    Optional<User> findAnyForUpdate(long id);

    /**
     * 보관 그룹 복구에서 OWNER가 탈퇴했는지 본다. 진행 중인 탈퇴가 있으면 그 커밋을 기다린다 (이슈 #44 "OWNER 탈퇴 판정").
     */
    @Query(value = "SELECT deleted_at IS NOT NULL FROM users WHERE id = :id FOR SHARE", nativeQuery = true)
    boolean isWithdrawnForShare(long id);
}

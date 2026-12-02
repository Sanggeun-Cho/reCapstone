package com.back.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 운영 코드가 AGENTS.md 코드 규약을 지키는지 본다 (#24, ARCH-01~11). 규칙 본문은 {@link ArchitectureRules}에 있다.
 *
 * <p>허용 목록에 넣을 때는 이유를 적는다. 규약을 바꾸면 이 파일도 같은 PR에서 고친다(AGENTS.md "브랜치와 PR").
 */
class ArchitectureTest {

    private static final JavaClasses CLASSES = new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages("com.back");

    private static final ArchitectureRules RULES = new ArchitectureRules("com.back");

    /** ARCH-01: 기준 패키지 바로 아래에 둘 수 있는 클래스 */
    static final Set<String> ROOT_ALLOWED = Set.of(
            "com.back.BackApplication" // Spring Boot 진입점. 하위 패키지 전체를 스캔하려고 루트에 둔다
    );

    /** ARCH-05: 클래스 수준 @Transactional(readOnly = true)가 없어도 되는 서비스 → 이유 */
    static final Map<String, String> TX_READ_ONLY_EXEMPT = Map.of(
            "com.back.file.application.UploadServiceImpl",
            "NOT_SUPPORTED: 저장소 전송 동안 DB 커넥션과 스페이스 잠금을 쥐지 않는다 (DESIGN_REVIEW.md 6.8)",
            "com.back.file.application.StorageCleanupServiceImpl",
            "NOT_SUPPORTED: 저장소 목록 순회와 객체 삭제가 외부 호출이다 (#21, DESIGN_REVIEW.md 6.8)",
            "com.back.auth.application.LoginAttemptServiceImpl",
            "DB 접근 없음: 실패 횟수와 잠금을 Redis에만 둔다",
            "com.back.auth.application.SessionServiceImpl",
            "DB 접근 없음: 세션을 Spring Session(Redis)으로만 다룬다"
    );

    /** ARCH-06: record가 아니어도 되는 DTO 중첩 타입 → 이유 */
    static final Map<String, String> DTO_NESTED_EXEMPT = Map.of(
            "com.back.file.api.FileDto$OnConflict",
            "결정 대기(#24 PR): 요청 파라미터용 enum. 규칙에 enum을 허용할지, DTO 밖으로 옮길지 정한다",
            "com.back.file.api.FileDto$Disposition",
            "결정 대기(#24 PR): 요청 파라미터용 enum. 규칙에 enum을 허용할지, DTO 밖으로 옮길지 정한다"
    );

    /** ARCH-09: 허용하는 JPA 연관관계 "소유 엔티티 -> 대상 엔티티" → 같은 애그리거트라는 이유. 지금은 연관관계가 없다 */
    static final Map<String, String> ASSOCIATION_ALLOWED = Map.of();

    @Test
    @DisplayName("ARCH-01: 클래스는 기능 패키지(auth, user, group, space, file, handover, chat, common) 안에 있다")
    void packagesByFeature() {
        RULES.arch01PackagesByFeature(ROOT_ALLOWED).check(CLASSES);
    }

    @Test
    @DisplayName("ARCH-02: MyBatis 매퍼는 query 패키지에만 있다")
    void mapperInQuery() {
        RULES.arch02MapperInQuery().check(CLASSES);
    }

    @Test
    @DisplayName("ARCH-03: query를 쓰는 클래스는 application 패키지의 조회 전용 클래스(이름에 Query, 쓰기 트랜잭션 없음)다")
    void onlyQueryReadersUseMappers() {
        RULES.arch03OnlyQueryReadersUseMappers().check(CLASSES);
    }

    @Test
    @DisplayName("ARCH-04: @Service 클래스는 같은 패키지의 인터페이스를 구현한다 (XxxServiceImpl implements XxxService)")
    void serviceImplementsInterface() {
        RULES.arch04ServiceImplementsInterface().check(CLASSES);
    }

    @Test
    @DisplayName("ARCH-05: *ServiceImpl에는 클래스 수준 @Transactional(readOnly = true)가 있다")
    void serviceReadOnlyByDefault() {
        RULES.arch05ServiceReadOnlyByDefault(TX_READ_ONLY_EXEMPT).check(CLASSES);
    }

    @Test
    @DisplayName("ARCH-06: *Dto는 final이고 생성자가 private이며, 중첩 타입은 record다")
    void dtoShape() {
        RULES.arch06DtoShape(DTO_NESTED_EXEMPT).check(CLASSES);
    }

    @Test
    @DisplayName("ARCH-07: 엔티티에 public setter가 없고 @SuperBuilder·@Setter·@Data를 쓰지 않는다")
    void entityNoSetterNoSuperBuilder() {
        RULES.arch07EntityNoSetterNoSuperBuilder().check(CLASSES);
    }

    @Test
    @DisplayName("ARCH-08: 컨트롤러 매핑 경로는 /api/v1로 시작한다")
    void controllerPathPrefix() {
        RULES.arch08ControllerPathPrefix().check(CLASSES);
    }

    @Test
    @DisplayName("ARCH-09: JPA 연관관계는 허용 목록의 애그리거트 내부 쌍에만 있다")
    void associationsOnlyInsideAggregates() {
        RULES.arch09AssociationsOnlyInsideAggregates(ASSOCIATION_ALLOWED).check(CLASSES);
    }

    @Test
    @DisplayName("ARCH-10: domain 패키지는 api와 application에 의존하지 않는다")
    void domainIndependent() {
        RULES.arch10DomainIndependent().check(CLASSES);
    }

    @Test
    @DisplayName("ARCH-11: 운영 코드에서 System.out·printStackTrace와 필드 주입을 쓰지 않는다")
    void noStandardStreamsNoFieldInjection() {
        RULES.arch11NoStandardStreams().check(CLASSES);
        RULES.arch11NoFieldInjection().check(CLASSES);
    }

    @Test
    @DisplayName("허용 목록의 클래스는 모두 실제로 있다 (지워진 클래스가 목록에 남지 않는다)")
    void exemptionsPointToExistingClasses() {
        Stream.of(ROOT_ALLOWED.stream(), TX_READ_ONLY_EXEMPT.keySet().stream(), DTO_NESTED_EXEMPT.keySet().stream(),
                        ASSOCIATION_ALLOWED.keySet().stream().flatMap(pair -> Stream.of(pair.split(" -> "))))
                .flatMap(s -> s)
                .forEach(name -> assertThat(CLASSES.contain(name))
                        .as("허용 목록의 %s 가 운영 코드에 없다. 목록에서 지운다", name)
                        .isTrue());
    }
}

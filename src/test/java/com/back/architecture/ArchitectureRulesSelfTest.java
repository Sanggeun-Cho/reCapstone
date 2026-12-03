package com.back.architecture;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.lang.ArchRule;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import org.assertj.core.api.AbstractThrowableAssert;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * ArchUnit 규칙이 실제로 위반을 잡는지 본다 (#24, CI-02). 규칙이 아무것도 잡지 못하면 {@link ArchitectureTest}는 늘 통과하므로, 규칙마다
 * 위반 예시({@code archfixture.archNN})에 적용해 실패와 클래스 이름을 확인한다. 같은 패키지의 지키는 예시와 허용 목록은 메시지에 나오지 않아야 한다.
 */
class ArchitectureRulesSelfTest {

    @Test
    @DisplayName("CI-02: ARCH-01은 기능 패키지 밖의 클래스를 잡고, 루트 허용 목록은 통과시킨다")
    void arch01() {
        assertViolations("arch01", r -> r.arch01PackagesByFeature(Set.of("archfixture.arch01.RootApp")),
                List.of("archfixture.arch01.misc.Stray"),
                List.of("InFeature", "RootApp"));
    }

    @Test
    @DisplayName("CI-02: ARCH-02는 query 밖의 매퍼를 잡는다")
    void arch02() {
        assertViolations("arch02", ArchitectureRules::arch02MapperInQuery,
                List.of("archfixture.arch02.user.application.MisplacedMapper"),
                List.of("archfixture.arch02.user.query.UserQueryMapper"));
    }

    @Test
    @DisplayName("CI-02: ARCH-03은 Query 없는 이름, 쓰기 트랜잭션, application 밖에서의 query 사용을 잡는다")
    void arch03() {
        assertViolations("arch03", ArchitectureRules::arch03OnlyQueryReadersUseMappers,
                List.of("archfixture.arch03.user.application.UserWriter 는 query를 쓰지만 이름에 Query가 없다",
                        "archfixture.arch03.user.application.UserQueryWriter.write 는 query를 쓰는 클래스의 쓰기 트랜잭션 메서드다",
                        "archfixture.arch03.user.application.UserQueryClassTx 는 query를 쓰는 클래스인데 클래스 수준 쓰기 트랜잭션이 있다",
                        "archfixture.arch03.user.api.UserQueryController 는 query를 쓰지만 application 패키지 밖에 있다"),
                List.of("UserQueries"));
    }

    @Test
    @DisplayName("CI-02: ARCH-04는 인터페이스가 없거나 이름이 맞지 않는 서비스 구현을 잡는다")
    void arch04() {
        assertViolations("arch04", ArchitectureRules::arch04ServiceImplementsInterface,
                List.of("archfixture.arch04.user.application.LonelyServiceImpl",
                        "archfixture.arch04.user.application.MismatchServiceImpl"),
                List.of("GoodServiceImpl"));
    }

    @Test
    @DisplayName("CI-02: ARCH-05는 클래스 수준 readOnly 트랜잭션이 없는 서비스를 잡고, 허용 목록은 통과시킨다")
    void arch05() {
        assertViolations("arch05",
                r -> r.arch05ServiceReadOnlyByDefault(Map.of("archfixture.arch05.user.application.ExemptServiceImpl", "예시")),
                List.of("archfixture.arch05.user.application.NoTxServiceImpl",
                        "archfixture.arch05.user.application.WriteTxServiceImpl"),
                List.of("ExemptServiceImpl", "ReadOnlyServiceImpl"));
    }

    @Test
    @DisplayName("CI-02: ARCH-06은 final이 아니거나 public 생성자가 있는 DTO와 record·enum이 아닌 중첩 타입을 잡는다")
    void arch06() {
        assertViolations("arch06",
                r -> r.arch06DtoShape(Map.of("archfixture.arch06.user.api.NestedDto$Legacy", "예시")),
                List.of("archfixture.arch06.user.api.OpenDto 가 final이 아니다",
                        "archfixture.arch06.user.api.OpenDto 의 생성자가 private이 아니다",
                        "archfixture.arch06.user.api.NestedDto$Req 가 record나 enum이 아닌 중첩 타입이다"),
                List.of("NestedDto$Kind", "NestedDto$Res", "NestedDto$Legacy"));
    }

    @Test
    @DisplayName("CI-02: ARCH-07은 엔티티의 public setter와 @SuperBuilder를 잡는다")
    void arch07() {
        assertViolations("arch07", ArchitectureRules::arch07EntityNoSetterNoSuperBuilder,
                List.of("archfixture.arch07.user.domain.SetterEntity.setName",
                        "archfixture.arch07.user.domain.SuperBuilderEntity 가 @SuperBuilder를 쓴다"),
                List.of("CleanEntity"));
    }

    @Test
    @DisplayName("CI-02: ARCH-08은 클래스 경로와 메서드 경로가 /api/v1로 시작하지 않는 컨트롤러를 잡는다")
    void arch08() {
        assertViolations("arch08", ArchitectureRules::arch08ControllerPathPrefix,
                List.of("archfixture.arch08.user.api.BadPrefixController 의 경로 /users",
                        "archfixture.arch08.user.api.MethodOnlyController.list 의 경로 '/api/v2/users'"),
                List.of("GoodController"));
    }

    @Test
    @DisplayName("CI-02: ARCH-09는 허용 목록에 없는 연관관계를 잡고, 컬렉션의 타입 인자로 허용 쌍을 판정한다")
    void arch09() {
        assertViolations("arch09",
                r -> r.arch09AssociationsOnlyInsideAggregates(
                        Map.of("archfixture.arch09.user.domain.Parent -> archfixture.arch09.user.domain.Child", "예시")),
                List.of("archfixture.arch09.user.domain.Owner -> archfixture.arch09.user.domain.Target"),
                List.of("Parent"));
    }

    @Test
    @DisplayName("CI-02: ARCH-10은 api에 의존하는 domain 클래스를 잡는다")
    void arch10() {
        assertViolations("arch10", ArchitectureRules::arch10DomainIndependent,
                List.of("archfixture.arch10.user.domain.LeakyEntity"),
                List.of());
    }

    @Test
    @DisplayName("CI-02: ARCH-11은 System.out·printStackTrace와 필드 주입을 잡는다")
    void arch11() {
        assertViolations("arch11", ArchitectureRules::arch11NoStandardStreams,
                List.of("archfixture.arch11.user.Noisy.run()", "printStackTrace"),
                List.of("FieldInjected"));
        assertViolations("arch11", ArchitectureRules::arch11NoFieldInjection,
                List.of("archfixture.arch11.user.FieldInjected.dependency"),
                List.of("Noisy"));
    }

    private static void assertViolations(String fixture, Function<ArchitectureRules, ArchRule> ruleOf,
            List<String> expected, List<String> notExpected) {
        String base = "archfixture." + fixture;
        JavaClasses classes = new ClassFileImporter().importPackages(base);
        ArchRule rule = ruleOf.apply(new ArchitectureRules(base));

        AbstractThrowableAssert<?, ? extends Throwable> failure =
                assertThatThrownBy(() -> rule.check(classes)).isInstanceOf(AssertionError.class);
        expected.forEach(failure::hasMessageContaining);
        notExpected.forEach(name -> failure.hasMessageNotContaining(name));
    }
}

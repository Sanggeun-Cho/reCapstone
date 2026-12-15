package com.back.architecture;

import static com.tngtech.archunit.core.domain.properties.CanBeAnnotated.Predicates.annotatedWith;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaField;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.core.domain.JavaModifier;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import com.tngtech.archunit.library.GeneralCodingRules;
import jakarta.persistence.Entity;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MappedSuperclass;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OneToOne;
import java.lang.annotation.Annotation;
import java.lang.reflect.Method;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.apache.ibatis.annotations.Mapper;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.stereotype.Controller;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * AGENTS.md 코드 규약을 ArchUnit 규칙으로 옮긴 것 (#24, ARCH-01~11).
 *
 * <p>기준 패키지와 허용 목록을 인자로 받는다. 운영 코드는 {@code com.back}으로 검사하고({@link ArchitectureTest}), 규칙이 실제로
 * 위반을 잡는지는 테스트 소스의 위반 예시 패키지로 검사한다({@link ArchitectureRulesSelfTest}).
 */
final class ArchitectureRules {

    /** AGENTS.md "패키지는 기능별로 나눈다" */
    static final List<String> FEATURES = List.of("auth", "user", "group", "space", "file", "handover", "chat", "operator", "notification", "common");

    private static final List<Class<? extends Annotation>> ASSOCIATIONS =
            List.of(ManyToOne.class, OneToMany.class, OneToOne.class, ManyToMany.class);

    private final String base;

    ArchitectureRules(String base) {
        this.base = base;
    }

    /** ARCH-01: 기능 패키지 밖에 클래스가 없다. {@code rootAllowed}는 기준 패키지 바로 아래에 둘 수 있는 클래스 */
    ArchRule arch01PackagesByFeature(Set<String> rootAllowed) {
        return classes().that().resideInAPackage(base + "..")
                .should(new ArchCondition<JavaClass>("기능 패키지 " + FEATURES + " 안에 있다") {
                    @Override
                    public void check(JavaClass c, ConditionEvents events) {
                        String pkg = c.getPackageName();
                        boolean inFeature = FEATURES.stream()
                                .anyMatch(f -> pkg.equals(base + "." + f) || pkg.startsWith(base + "." + f + "."));
                        boolean allowedRoot = pkg.equals(base) && rootAllowed.contains(outermost(c).getName());
                        if (!inFeature && !allowedRoot) {
                            events.add(SimpleConditionEvent.violated(c, c.getName() + " 가 기능 패키지 밖에 있다"));
                        }
                    }
                })
                .because("AGENTS.md 코드 규약: 패키지는 기능별로 나눈다");
    }

    /** ARCH-02: MyBatis 매퍼는 query 패키지에만 있다 */
    ArchRule arch02MapperInQuery() {
        return classes().that().resideInAPackage(base + "..").and().areAnnotatedWith(Mapper.class)
                .should().resideInAPackage("..query..")
                .because("AGENTS.md 데이터 접근: 매퍼는 각 기능 패키지의 query 하위 패키지에만 둔다");
    }

    /**
     * ARCH-03: query 패키지를 쓰는 클래스는 ① 쓰기 트랜잭션 메서드가 없고 ② 이름에 Query가 들어가며 ③ application 패키지에 있다.
     */
    ArchRule arch03OnlyQueryReadersUseMappers() {
        DescribedPredicate<JavaClass> usesQuery = new DescribedPredicate<>("query 패키지를 쓴다") {
            @Override
            public boolean test(JavaClass c) {
                return !inPackage(c.getPackageName(), "query") && c.getDirectDependenciesFromSelf().stream()
                        .anyMatch(d -> inPackage(d.getTargetClass().getPackageName(), "query"));
            }
        };
        return classes().that().resideInAPackage(base + "..").and(usesQuery)
                .should(new ArchCondition<JavaClass>("조회 전용 클래스다 (이름에 Query·Queries, application 패키지, 쓰기 트랜잭션 없음)") {
                    @Override
                    public void check(JavaClass c, ConditionEvents events) {
                        if (!outermost(c).getSimpleName().matches(".*Quer(y|ies).*")) {
                            events.add(SimpleConditionEvent.violated(c, c.getName() + " 는 query를 쓰지만 이름에 Query가 없다"));
                        }
                        if (!inPackage(c.getPackageName(), "application")) {
                            events.add(SimpleConditionEvent.violated(c, c.getName() + " 는 query를 쓰지만 application 패키지 밖에 있다"));
                        }
                        c.tryGetAnnotationOfType(Transactional.class)
                                .filter(tx -> !tx.readOnly())
                                .ifPresent(tx -> events.add(SimpleConditionEvent.violated(c,
                                        c.getName() + " 는 query를 쓰는 클래스인데 클래스 수준 쓰기 트랜잭션이 있다")));
                        for (JavaMethod m : c.getMethods()) {
                            m.tryGetAnnotationOfType(Transactional.class)
                                    .filter(tx -> !tx.readOnly())
                                    .ifPresent(tx -> events.add(SimpleConditionEvent.violated(c,
                                            c.getName() + "." + m.getName() + " 는 query를 쓰는 클래스의 쓰기 트랜잭션 메서드다")));
                        }
                    }
                })
                .because("AGENTS.md 데이터 접근: MyBatis는 조회 전용이고 쓰기 서비스는 MyBatis를 쓰지 않는다");
    }

    /** ARCH-04: @Service 클래스는 같은 패키지의 인터페이스를 구현한다 (XxxServiceImpl implements XxxService) */
    ArchRule arch04ServiceImplementsInterface() {
        return classes().that().resideInAPackage(base + "..").and().areAnnotatedWith(Service.class)
                .should(new ArchCondition<JavaClass>("같은 패키지의 인터페이스 Xxx를 구현하는 XxxImpl이다") {
                    @Override
                    public void check(JavaClass c, ConditionEvents events) {
                        String name = c.getSimpleName();
                        boolean ok = name.endsWith("Impl") && c.getRawInterfaces().stream().anyMatch(i ->
                                i.getPackageName().equals(c.getPackageName())
                                        && i.getSimpleName().equals(name.substring(0, name.length() - "Impl".length())));
                        if (!ok) {
                            events.add(SimpleConditionEvent.violated(c,
                                    c.getName() + " 가 같은 패키지의 인터페이스를 구현하는 XxxImpl 형태가 아니다"));
                        }
                    }
                })
                .because("AGENTS.md: 서비스는 구현체가 하나여도 인터페이스와 구현 클래스로 나눈다");
    }

    /** ARCH-05: *ServiceImpl에는 클래스 수준 @Transactional(readOnly = true)가 있다. {@code allowed}: 클래스 이름 → 이유 */
    ArchRule arch05ServiceReadOnlyByDefault(Map<String, String> allowed) {
        return classes().that().resideInAPackage(base + "..").and().haveSimpleNameEndingWith("ServiceImpl")
                .should(new ArchCondition<JavaClass>("클래스 수준 @Transactional(readOnly = true)가 있다") {
                    @Override
                    public void check(JavaClass c, ConditionEvents events) {
                        if (allowed.containsKey(c.getName())) {
                            return;
                        }
                        boolean ok = c.tryGetAnnotationOfType(Transactional.class).map(Transactional::readOnly).orElse(false);
                        if (!ok) {
                            events.add(SimpleConditionEvent.violated(c,
                                    c.getName() + " 에 클래스 수준 @Transactional(readOnly = true)가 없다"));
                        }
                    }
                })
                .because("AGENTS.md 트랜잭션: 서비스 클래스에 @Transactional(readOnly = true)를 기본으로 둔다");
    }

    /** ARCH-06: *Dto는 final, private 생성자, 중첩 타입은 record다. {@code allowedNested}: 중첩 타입 이름 → 이유 */
    ArchRule arch06DtoShape(Map<String, String> allowedNested) {
        return classes().that().resideInAPackage(base + "..")
                .and(new DescribedPredicate<>("*Dto 클래스이거나 그 중첩 타입이다") {
                    @Override
                    public boolean test(JavaClass c) {
                        return outermost(c).getSimpleName().endsWith("Dto") && (c.isTopLevelClass() || c.isMemberClass());
                    }
                })
                .should(new ArchCondition<JavaClass>("final·private 생성자 클래스이고, 중첩 타입은 record나 enum이다") {
                    @Override
                    public void check(JavaClass c, ConditionEvents events) {
                        if (c.isTopLevelClass()) {
                            if (!c.getModifiers().contains(JavaModifier.FINAL)) {
                                events.add(SimpleConditionEvent.violated(c, c.getName() + " 가 final이 아니다"));
                            }
                            c.getConstructors().stream()
                                    .filter(ctor -> !ctor.getModifiers().contains(JavaModifier.PRIVATE))
                                    .forEach(ctor -> events.add(SimpleConditionEvent.violated(c,
                                            c.getName() + " 의 생성자가 private이 아니다")));
                        } else if (!c.reflect().isRecord() && !c.isEnum() && !allowedNested.containsKey(c.getName())) {
                            events.add(SimpleConditionEvent.violated(c, c.getName() + " 가 record나 enum이 아닌 중첩 타입이다"));
                        }
                    }
                })
                .because("AGENTS.md DTO: XxxDto(final, private 생성자) 안에 요청·응답을 중첩 record로 두고, 요청 값의 선택지는 중첩 enum으로 둘 수 있다");
    }

    /**
     * ARCH-07: 엔티티에 public setter가 없고 @SuperBuilder를 쓰지 않는다.
     *
     * <p>Lombok 애너테이션은 바이트코드에 남지 않으므로 만들어진 코드로 판정한다. {@code @Setter}·{@code @Data}는 public setter로,
     * {@code @SuperBuilder}는 중첩 클래스 {@code XxxBuilderImpl}로 드러난다.
     */
    ArchRule arch07EntityNoSetterNoSuperBuilder() {
        return classes().that().resideInAPackage(base + "..")
                .and(annotatedWith(Entity.class).or(annotatedWith(MappedSuperclass.class)))
                .should(new ArchCondition<JavaClass>("public setter와 @SuperBuilder가 없다") {
                    @Override
                    public void check(JavaClass c, ConditionEvents events) {
                        c.getMethods().stream()
                                .filter(m -> m.getModifiers().contains(JavaModifier.PUBLIC))
                                .filter(m -> m.getName().matches("set[A-Z].*") && m.getRawParameterTypes().size() == 1)
                                .forEach(m -> events.add(SimpleConditionEvent.violated(c,
                                        c.getName() + "." + m.getName() + " 는 엔티티의 public setter다")));
                        Arrays.stream(c.reflect().getDeclaredClasses())
                                .filter(n -> n.getSimpleName().endsWith("BuilderImpl"))
                                .forEach(n -> events.add(SimpleConditionEvent.violated(c,
                                        c.getName() + " 가 @SuperBuilder를 쓴다 (" + n.getSimpleName() + ")")));
                    }
                })
                .because("AGENTS.md DTO의 'setter와 @SuperBuilder 상속은 쓰지 않는다'를 엔티티까지 적용한다 (#24 ARCH-07)");
    }

    /** ARCH-08: 컨트롤러 매핑 경로는 /api/v1로 시작한다 */
    ArchRule arch08ControllerPathPrefix() {
        return classes().that().resideInAPackage(base + "..")
                .and(annotatedWith(RestController.class).or(annotatedWith(Controller.class)))
                .should(new ArchCondition<JavaClass>("매핑 경로가 /api/v1로 시작한다") {
                    @Override
                    public void check(JavaClass c, ConditionEvents events) {
                        RequestMapping classMapping = AnnotatedElementUtils.findMergedAnnotation(c.reflect(), RequestMapping.class);
                        String[] classPaths = classMapping == null ? new String[0] : classMapping.path();
                        if (classPaths.length > 0) {
                            for (String p : classPaths) {
                                if (!startsWithApiV1(p)) {
                                    events.add(SimpleConditionEvent.violated(c, c.getName() + " 의 경로 " + p + " 가 /api/v1로 시작하지 않는다"));
                                }
                            }
                            return;
                        }
                        for (Method m : c.reflect().getDeclaredMethods()) {
                            RequestMapping mm = AnnotatedElementUtils.findMergedAnnotation(m, RequestMapping.class);
                            if (mm == null) {
                                continue;
                            }
                            String[] paths = mm.path().length == 0 ? new String[] {""} : mm.path();
                            for (String p : paths) {
                                if (!startsWithApiV1(p)) {
                                    events.add(SimpleConditionEvent.violated(c,
                                            c.getName() + "." + m.getName() + " 의 경로 '" + p + "' 가 /api/v1로 시작하지 않는다"));
                                }
                            }
                        }
                    }
                })
                .because("AGENTS.md API 규약: 경로는 /api/v1과 리소스형 URL을 쓴다");
    }

    /** ARCH-09: JPA 연관관계는 허용 목록의 "소유 엔티티 -> 대상 엔티티" 쌍에만 있다. {@code allowedPairs}: "A -> B"(전체 이름) → 이유 */
    ArchRule arch09AssociationsOnlyInsideAggregates(Map<String, String> allowedPairs) {
        return classes().that().resideInAPackage(base + "..").and().areAnnotatedWith(Entity.class)
                .should(new ArchCondition<JavaClass>("허용 목록에 없는 JPA 연관관계가 없다") {
                    @Override
                    public void check(JavaClass c, ConditionEvents events) {
                        for (JavaField f : c.getFields()) {
                            boolean association = ASSOCIATIONS.stream().anyMatch(f::isAnnotatedWith);
                            if (!association) {
                                continue;
                            }
                            String pair = c.getName() + " -> " + targetEntity(f).getName();
                            if (!allowedPairs.containsKey(pair)) {
                                events.add(SimpleConditionEvent.violated(c,
                                        "허용 목록에 없는 연관관계 " + pair + " (필드 " + f.getName() + ")"));
                            }
                        }
                    }
                })
                .because("AGENTS.md 엔티티: JPA 연관관계는 애그리거트 내부에만 쓰고, 애그리거트 사이는 ID로 참조한다");
    }

    /** ARCH-10: domain은 api와 application에 의존하지 않는다 */
    ArchRule arch10DomainIndependent() {
        return noClasses().that().resideInAPackage(base + ".*.domain..")
                .should().dependOnClassesThat().resideInAnyPackage(base + ".*.api..", base + ".*.application..")
                .because("도메인은 바깥 계층(api, application)을 몰라야 한다");
    }

    /** ARCH-11: System.out·err와 printStackTrace를 쓰지 않는다 */
    ArchRule arch11NoStandardStreams() {
        return GeneralCodingRules.NO_CLASSES_SHOULD_ACCESS_STANDARD_STREAMS
                .because("로그는 로거로 남긴다 (요청 ID와 마스킹이 붙는다)");
    }

    /** ARCH-11: 필드 주입(@Autowired, @Value, @Inject, @Resource 필드)을 쓰지 않는다 */
    ArchRule arch11NoFieldInjection() {
        return GeneralCodingRules.NO_CLASSES_SHOULD_USE_FIELD_INJECTION
                .because("생성자 주입으로 의존성을 드러낸다");
    }

    private static JavaClass outermost(JavaClass c) {
        JavaClass cur = c;
        while (cur.getEnclosingClass().isPresent()) {
            cur = cur.getEnclosingClass().get();
        }
        return cur;
    }

    private static boolean inPackage(String pkg, String segment) {
        return Arrays.asList(pkg.split("\\.")).contains(segment);
    }

    private static boolean startsWithApiV1(String path) {
        return path.equals("/api/v1") || path.startsWith("/api/v1/");
    }

    /** 연관관계 필드의 대상 엔티티. 컬렉션이면 타입 인자를 쓴다 */
    private static Class<?> targetEntity(JavaField f) {
        Type type = f.reflect().getGenericType();
        if (type instanceof ParameterizedType pt && pt.getActualTypeArguments().length > 0
                && pt.getActualTypeArguments()[pt.getActualTypeArguments().length - 1] instanceof Class<?> arg) {
            return arg;
        }
        return f.reflect().getType();
    }
}

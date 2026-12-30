package framey.member.architecture;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

@AnalyzeClasses(packages = "framey.member", importOptions = ImportOption.DoNotIncludeTests.class)
class MemberLayerArchitectureTest {

    @ArchTest
    static final ArchRule APPLICATION_DOES_NOT_DEPEND_ON_INFRASTRUCTURE = noClasses()
            .that().resideInAPackage("..application..")
            .should().dependOnClassesThat().resideInAPackage("..infrastructure..")
            .because("Application 계층은 Port에만 의존하고 구현(Adapter)은 Infrastructure가 가진다")
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule DOMAIN_DOES_NOT_DEPEND_ON_UPPER_LAYERS = noClasses()
            .that().resideInAPackage("..domain..")
            .should().dependOnClassesThat().resideInAnyPackage("..application..", "..infrastructure..")
            .because("Domain은 바깥 계층을 모른다")
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule OUTPUT_PORTS_ARE_INTERFACES = classes()
            .that().resideInAPackage("..application.port.out..")
            .should().beInterfaces()
            .because("출력 포트는 순수 인터페이스다")
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule OUTPUT_PORT_IMPLEMENTATIONS_LIVE_IN_INFRASTRUCTURE = classes()
            .that().areNotInterfaces()
            .and().implement(com.tngtech.archunit.base.DescribedPredicate.describe(
                    "an output port",
                    type -> type.getPackageName().contains(".application.port.out")))
            .should().resideInAPackage("..infrastructure..")
            .because("출력 포트 구현체(Adapter)는 infrastructure에 둔다")
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule EVENT_PUBLISHERS_IMPLEMENT_PORTS = classes()
            .that().resideInAPackage("..infrastructure.event.publisher..")
            .should().implement(com.tngtech.archunit.base.DescribedPredicate.describe(
                    "an output port",
                    type -> type.getPackageName().contains(".application.port.out")))
            .because("이벤트 발행 구현은 Application 출력 포트를 구현한다")
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule DOMAIN_DOES_NOT_KNOW_HTTP = noClasses()
            .that().resideInAPackage("..domain..")
            .should().dependOnClassesThat()
            .resideInAnyPackage(
                    "..presentation..",
                    "framey.web.advice..",
                    "framey.web.swagger..",
                    "org.springframework..",
                    "framey.messaging..",
                    "framey.redis..",
                    "framey.security..",
                    "java.net.http.."
            )
            .because("Domain은 HTTP 상태를 모르고 오류의 종류만 ErrorCode로 정한다")
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule APPLICATION_DOES_NOT_DEPEND_ON_PRESENTATION = noClasses()
            .that().resideInAPackage("..application..")
            .should().dependOnClassesThat().resideInAPackage("..presentation..")
            .because("Application은 HTTP 계약을 모른다")
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule INTERNAL_CONTROLLERS_ARE_HIDDEN = classes()
            .that().resideInAPackage("..presentation.internal..")
            .and().areAnnotatedWith("org.springframework.web.bind.annotation.RestController")
            .should().beAnnotatedWith("io.swagger.v3.oas.annotations.Hidden")
            .because("서비스 간 내부 API는 외부 문서에 노출하지 않는다");

    @ArchTest
    static final ArchRule VALUE_OBJECTS_DO_NOT_REFERENCE_ENTITIES = noClasses()
            .that().resideInAPackage("..domain.model..vo..")
            .should().dependOnClassesThat().areAnnotatedWith("jakarta.persistence.Entity")
            .because("값 객체는 영속 엔티티에 의존하지 않는다")
            .allowEmptyShould(true);
}

package framey.collage.architecture;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

@AnalyzeClasses(packages = "framey.collage", importOptions = ImportOption.DoNotIncludeTests.class)
class TeamArchitectureRulesTest {

    private static final String REST_CONTROLLER = "org.springframework.web.bind.annotation.RestController";
    private static final String ENTITY = "jakarta.persistence.Entity";

    @ArchTest
    static final ArchRule servicesDoNotDependOnOtherServices = noClasses()
            .that().resideInAPackage("framey.collage..")
            .should().dependOnClassesThat().resideInAnyPackage("framey.member..", "framey.archive..")
            .because("서비스 간 직접 의존은 금지되며 HTTP/RabbitMQ 계약으로만 통신한다")
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule controllersDoNotDependOnInfrastructure = noClasses()
            .that().areAnnotatedWith(REST_CONTROLLER)
            .should().dependOnClassesThat().resideInAPackage("..infrastructure..")
            .because("Controller 는 Application 계층에만 의존한다")
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule controllersDoNotExposeEntities = noClasses()
            .that().areAnnotatedWith(REST_CONTROLLER)
            .should().dependOnClassesThat().areAnnotatedWith(ENTITY)
            .because("Entity 를 응답으로 노출하지 않는다")
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule eventHandlersDoNotDependOnPersistence = noClasses()
            .that().resideInAPackage("..infrastructure.event.handler..")
            .should().dependOnClassesThat().resideInAPackage("..infrastructure.persistence..")
            .because("Handler 는 이벤트 DTO 를 Application DTO 로 바꿔 Service 에 위임만 한다")
            .allowEmptyShould(true);
}

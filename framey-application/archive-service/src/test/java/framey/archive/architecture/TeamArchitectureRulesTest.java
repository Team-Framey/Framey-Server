package framey.archive.architecture;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.methods;

@AnalyzeClasses(packages = "framey.archive", importOptions = ImportOption.DoNotIncludeTests.class)
class TeamArchitectureRulesTest {

    private static final String REST_CONTROLLER = "org.springframework.web.bind.annotation.RestController";
    private static final String ENTITY = "jakarta.persistence.Entity";

    @ArchTest
    static final ArchRule SERVICES_DO_NOT_DEPEND_ON_OTHER_SERVICES = noClasses()
            .that().resideInAPackage("framey.archive..")
            .should().dependOnClassesThat().resideInAnyPackage("framey.member..", "framey.collage..")
            .because("서비스 간 직접 의존은 금지되며 HTTP/RabbitMQ 계약으로만 통신한다")
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule CONTROLLERS_DO_NOT_DEPEND_ON_INFRASTRUCTURE = noClasses()
            .that().areAnnotatedWith(REST_CONTROLLER)
            .should().dependOnClassesThat().resideInAPackage("..infrastructure..")
            .because("Controller 는 Application 계층에만 의존한다")
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule CONTROLLERS_DO_NOT_EXPOSE_ENTITIES = noClasses()
            .that().areAnnotatedWith(REST_CONTROLLER)
            .should().dependOnClassesThat().areAnnotatedWith(ENTITY)
            .because("Entity 를 응답으로 노출하지 않는다")
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule EVENT_HANDLERS_DO_NOT_DEPEND_ON_PERSISTENCE = noClasses()
            .that().resideInAPackage("..infrastructure.event.handler..")
            .should().dependOnClassesThat().resideInAPackage("..infrastructure.persistence..")
            .because("Handler 는 이벤트 DTO 를 Application DTO 로 바꿔 Service 에 위임만 한다")
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule SCHEDULED_METHODS_BELONG_TO_SCHEDULERS = methods()
            .that().areAnnotatedWith("org.springframework.scheduling.annotation.Scheduled")
            .or().areAnnotatedWith("org.springframework.scheduling.annotation.Schedules")
            .should().beDeclaredInClassesThat().resideInAPackage("..infrastructure.scheduler..")
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule APPLICATION_DOES_NOT_DEPEND_ON_PERSISTENCE_OR_MESSAGING_TECHNOLOGY = noClasses()
            .that().resideInAPackage("..application..")
            .should().dependOnClassesThat().resideInAnyPackage(
                    "jakarta.persistence..",
                    "javax.persistence..",
                    "org.hibernate..",
                    "org.springframework.orm.jpa..",
                    "org.springframework.data..",
                    "org.springframework.amqp..",
                    "com.rabbitmq.client.."
            )
            .allowEmptyShould(true);
}

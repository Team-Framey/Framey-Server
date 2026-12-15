package framey.messaging.architecture;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.methods;

@AnalyzeClasses(
        packages = "framey.messaging",
        importOptions = ImportOption.DoNotIncludeTests.class
)
class MessagingArchitectureTest {

    @ArchTest
    static final ArchRule messagingIsIndependentOfServices = noClasses()
            .that().resideInAPackage("framey.messaging..")
            .should().dependOnClassesThat().resideInAnyPackage(
                    "framey.member..",
                    "framey.collage..",
                    "framey.archive..",
                    "framey.web..",
                    "framey.monitoring.."
            )
            .because("Messaging은 개별 서비스에 독립적인 공통 모듈이다.");

    @ArchTest
    static final ArchRule applicationDoesNotDependOnOuterLayers = noClasses()
            .that().resideInAPackage("framey.messaging.application..")
            .should().dependOnClassesThat().resideInAnyPackage(
                    "framey.messaging.infrastructure..",
                    "framey.messaging.config.."
            )
            .because("Application은 Port를 통해 외부 구현체에 접근한다.");

    @ArchTest
    static final ArchRule domainDoesNotDependOnOuterLayers = noClasses()
            .that().resideInAPackage("framey.messaging.domain..")
            .should().dependOnClassesThat().resideInAnyPackage(
                    "framey.messaging.application..",
                    "framey.messaging.infrastructure..",
                    "framey.messaging.config.."
            )
            .because("Domain은 외부 계층에 의존하지 않는다.");

    @ArchTest
    static final ArchRule coreDoesNotDependOnRabbitMq = noClasses()
            .that().resideInAnyPackage(
                    "framey.messaging.domain..",
                    "framey.messaging.application.."
            )
            .should().dependOnClassesThat().resideInAnyPackage(
                    "org.springframework.amqp..",
                    "com.rabbitmq.client.."
            )
            .because("메시지 브로커에 대한 의존성은 Infrastructure에서 관리한다.");

    @ArchTest
    static final ArchRule scheduledMethodsBelongToSchedulers = methods()
            .that().areAnnotatedWith("org.springframework.scheduling.annotation.Scheduled")
            .or().areAnnotatedWith("org.springframework.scheduling.annotation.Schedules")
            .should().beDeclaredInClassesThat().resideInAPackage("..infrastructure.scheduler..")
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule applicationDoesNotDependOnPersistenceOrMessagingTechnology = noClasses()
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

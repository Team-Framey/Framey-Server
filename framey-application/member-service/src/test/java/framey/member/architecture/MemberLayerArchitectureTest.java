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
    static final ArchRule applicationDoesNotDependOnInfrastructure = noClasses()
            .that().resideInAPackage("..application..")
            .should().dependOnClassesThat().resideInAPackage("..infrastructure..")
            .because("Application 계층은 Port에만 의존하고 구현(Adapter)은 Infrastructure가 가진다")
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule domainDoesNotDependOnUpperLayers = noClasses()
            .that().resideInAPackage("..domain..")
            .should().dependOnClassesThat().resideInAnyPackage("..application..", "..infrastructure..")
            .because("Domain은 바깥 계층을 모른다")
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule outputPortsAreInterfaces = classes()
            .that().resideInAPackage("..application.port.out..")
            .should().beInterfaces()
            .because("출력 포트는 순수 인터페이스다")
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule outputPortImplementationsLiveInInfrastructure = classes()
            .that().areNotInterfaces()
            .and().implement(com.tngtech.archunit.base.DescribedPredicate.describe(
                    "an output port",
                    type -> type.getPackageName().contains(".application.port.out")))
            .should().resideInAPackage("..infrastructure..")
            .because("출력 포트 구현체(Adapter)는 infrastructure에 둔다")
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule eventPublishersImplementPorts = classes()
            .that().resideInAPackage("..infrastructure.event.publisher..")
            .should().implement(com.tngtech.archunit.base.DescribedPredicate.describe(
                    "an output port",
                    type -> type.getPackageName().contains(".application.port.out")))
            .because("이벤트 발행 구현은 Application 출력 포트를 구현한다")
            .allowEmptyShould(true);
}

package framey.jpa.architecture;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

@AnalyzeClasses(packages = "framey.jpa", importOptions = ImportOption.DoNotIncludeTests.class)
class JpaArchitectureTest {

    @ArchTest
    static final ArchRule JPA_IS_INDEPENDENT = noClasses()
            .that().resideInAPackage("framey.jpa..")
            .should().dependOnClassesThat().resideInAnyPackage(
                    "framey.member..",
                    "framey.collage..",
                    "framey.archive..",
                    "framey.web..",
                    "framey.monitoring..",
                    "framey.messaging.."
            )
            .because("JPA 공통 모듈은 다른 공통 모듈과 서비스에 독립적이어야 한다");
}
